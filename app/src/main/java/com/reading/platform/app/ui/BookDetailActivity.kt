package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.BookDetail
import com.reading.platform.app.data.DownloadBus
import com.reading.platform.app.data.DownloadedBook
import com.reading.platform.app.data.DownloadStore
import com.reading.platform.app.data.Downloader
import com.reading.platform.app.data.ProgressData
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityBookDetailBinding
import com.reading.platform.app.reader.LocalBookParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class BookDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "book_id"
        /** 多少秒没有新数据就把「可能卡住」写出来给用户看 */
        const val STUCK_HINT_SECONDS = com.reading.platform.app.data.DownloadWatchdog.STUCK_SECONDS
        const val EXTRA_TITLE = "book_title"
    }

    private lateinit var binding: ActivityBookDetailBinding
    private var detail: BookDetail? = null
    private var inShelf = false
    private var local: DownloadedBook? = null
    private var reviewCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBookDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val bookId = intent.getStringExtra(EXTRA_ID).orEmpty()
        binding.tvTitle.text = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        binding.btnBack.setOnClickListener { finish() }
        binding.btnMore.setOnClickListener { showMore(bookId) }
        binding.btnRead.setOnClickListener { read(1) }
        binding.btnShelf.setOnClickListener { toggleShelf(bookId) }
        binding.btnDownload.setOnClickListener { onDownloadClick(bookId) }
        binding.btnWriteReview.setOnClickListener { writeReview(bookId) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                DownloadBus.state.collect { map ->
                    val p = map[bookId] ?: return@collect
                    renderDownloadButton(p)
                }
            }
        }
        val openReviews = View.OnClickListener {
            startActivity(Intent(this, ReviewsActivity::class.java).apply {
                putExtra(ReviewsActivity.EXTRA_BOOK_ID, bookId)
                putExtra(ReviewsActivity.EXTRA_BOOK_TITLE, detail?.title)
            })
        }
        binding.tvAllReviews.setOnClickListener(openReviews)
        // 评分行也可点，避免书评条数少时进不去书评页
        binding.tvRating.setOnClickListener(openReviews)

        load(bookId)
        loadReviews(bookId)
    }

    private fun showMore(bookId: String) {
        if (bookId.isBlank()) return
        val items = mutableListOf<String>()
        if (local != null && localFileExists()) items.add("删除离线副本")
        items.add("举报本书")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    "删除离线副本" -> deleteLocalCopy()
                    else -> ReportDialogs.reportBook(this, bookId)
                }
            }
            .show()
    }

    private fun load(bookId: String) {
        lifecycleScope.launch {
            try {
                val data = Api.detail(bookId) ?: return@launch
                detail = data
                binding.tvBookTitle.text = data.title
                binding.tvTitle.text = data.title
                binding.tvBadge.bindBadge(BadgeKind.ofBook(data.sourceType))
                binding.tvAuthor.text = listOfNotNull(data.author, data.publisher).joinToString(" · ")
                binding.tvMeta.text = buildString {
                    append(data.categoryName ?: "未分类")
                    if (data.chapterCount > 0) append(" · ${data.chapterCount} 章")
                    data.wordCount?.takeIf { it > 0 }?.let { append(" · ${it / 10000} 万字") }
                    data.format?.let { append(" · $it") }
                    if (data.chapterCount > 0) {
                        data.trialChapters.takeIf { it > 0 }?.let { append(" · 试读 $it 章") }
                    }
                }
                binding.tvSummary.text = data.summary?.takeIf { it.isNotBlank() } ?: "暂无简介"
                val cover = Api.absolute(data.coverUrl)
                if (cover.isNullOrBlank()) {
                    binding.tvInitial.text = data.title?.take(1).orEmpty()
                    binding.tvInitial.visibility = android.view.View.VISIBLE
                    binding.ivCover.background = coverPlaceholder(
                        data.title.orEmpty(), resources.displayMetrics.density
                    )
                } else {
                    binding.tvInitial.visibility = android.view.View.GONE
                    binding.ivCover.load(cover) {
                        placeholder(R.drawable.ic_cover_placeholder)
                        error(R.drawable.ic_cover_placeholder)
                    }
                }
                // 在架判断走书架清单；进度单独取，读过但没加架的书也能显示「读到第几章」
                renderReadState(data, loadMyProgress(data), loadInShelfState(data))
                binding.btnRead.setOnClickListener { startReading(data.id) }
                syncDownloadState(data.id)
                renderChapters(data.id)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            }
        }
    }

    /**
     * 详情页的「我的状态」：在架、进度提示、主按钮文案。
     * 在架取书架清单，进度取单本进度接口——两者都只读，不影响首屏渲染。
     */
    private fun renderReadState(data: BookDetail, progress: ProgressData?, shelfState: Boolean) {
        val guest = Session.isGuest()
        inShelf = !guest && shelfState
        binding.btnShelf.text = if (inShelf) "已在书架" else "加入书架"

        val chapter = progress?.chapterNo ?: 0
        // 1.6.0 起所有格式都能在 App 内读：有章节走在线阅读，PDF/本地书下载后由内置阅读器渲染
        val onlineReadable = data.chapterCount > 0 && data.format != "PDF"
        binding.btnRead.text = when {
            onlineReadable && chapter > 0 -> "继续阅读 · 第 $chapter 章"
            onlineReadable -> "开始阅读"
            else -> "下载并阅读"
        }
        binding.tvProgressHint.visibility = if (chapter > 0) View.VISIBLE else View.GONE
        binding.tvProgressHint.text = ProgressText.detail(progress?.progressPct, chapter)
    }

    /** 是否已在书架：详情接口带字段就直接用，否则查一次书架清单 */
    private suspend fun loadInShelfState(data: BookDetail): Boolean {
        if (Session.isGuest()) return false
        if (data.inShelf) return true
        val shelf = runCatching { Api.shelf() }.getOrNull().orEmpty()
        return shelf.any { it.bookId == data.id }
    }

    /** 我的阅读进度：详情接口带就直接用（服务端补齐字段后自动生效），否则单独查一次 */
    private suspend fun loadMyProgress(data: BookDetail): ProgressData? {
        if (Session.isGuest()) return null
        data.myProgress?.let { return it }
        return runCatching { Api.progress(data.id) }.getOrNull()
    }

    override fun onResume() {
        super.onResume()
        // 从阅读器返回时进度变了，重新取一次刷新按钮与进度提示，不重画整页
        val current = detail ?: return
        if (Session.isGuest()) return
        lifecycleScope.launch {
            val fresh = runCatching { Api.detail(current.id) }.getOrNull() ?: current
            detail = fresh
            renderReadState(fresh, loadMyProgress(fresh), loadInShelfState(fresh))
        }
    }

    private fun loadReviews(bookId: String) {
        lifecycleScope.launch {
            try {
                val summary = runCatching { Api.ratingSummary(bookId) }.getOrNull()
                val page = runCatching { Api.reviews(bookId, 1, 3) }.getOrNull()
                val list = page?.list.orEmpty()
                reviewCount = (page?.total ?: 0).toInt()
                binding.tvRating.text = if (summary == null || summary.count == 0) {
                    "暂无评分"
                } else {
                    "★ %.1f · %d 条".format(summary.avg, summary.count)
                }
                binding.llReviews.removeAllViews()
                binding.tvEmptyReviews.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                binding.tvAllReviews.visibility = if (reviewCount > list.size) View.VISIBLE else View.GONE
                list.forEach { review -> binding.llReviews.addView(reviewView(review)) }
            } catch (_: Exception) {
                // 书评失败不影响购买/阅读主流程
            }
        }
    }

    private fun reviewView(review: com.reading.platform.app.data.ReviewItem): View {
        val binding = com.reading.platform.app.databinding.ItemReviewBinding.inflate(layoutInflater, binding.llReviews, false)
        binding.tvNickname.text = review.nickname.ifBlank { "读书人" }
        val stars = review.rating.coerceIn(1, 5)
        binding.tvStars.text = "★".repeat(stars) + "☆".repeat(5 - stars)
        binding.tvContent.text = review.content
        binding.tvTime.text = review.createdAt?.replace("T", " ")?.take(16).orEmpty()
        binding.tvBook.visibility = View.GONE
        binding.btnDelete.visibility = if (review.mine) View.VISIBLE else View.GONE
        binding.btnDelete.setOnClickListener { deleteReview(review.id) }
        // 详情页也支持长按举报：书评不足一屏时「查看全部」不显示，不能让举报入口消失
        if (!review.mine) {
            binding.root.setOnLongClickListener {
                ReportDialogs.reportReview(this, review.id)
                true
            }
        }
        return binding.root
    }

    private fun writeReview(bookId: String) {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { writeReview(bookId) }
            return
        }
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val ratingBar = android.widget.RatingBar(this).apply {
            numStars = 5
            stepSize = 1f
            rating = 5f
            progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.brand))
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)
            )
        }
        val input = android.widget.EditText(this).apply {
            hint = "写下你的读书心得（10-2000 字），请勿留联系方式或外部链接"
            minLines = 4
            maxLines = 8
            textSize = 15f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(android.widget.TextView(context).apply {
                text = "打分"
                textSize = 13f
                setTextColor(getColor(R.color.text_secondary))
            })
            addView(ratingBar)
            addView(input, android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) })
        }
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("写书评")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("发布", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val content = input.text.toString().trim()
                if (content.length < 10) {
                    toast("书评至少 10 个字")
                    return@setOnClickListener
                }
                lifecycleScope.launch {
                    try {
                        Api.saveReview(bookId, ratingBar.rating.toInt().coerceIn(1, 5), content)
                        toast("已发布")
                        dialog.dismiss()
                        loadReviews(bookId)
                    } catch (e: ApiException) {
                        // 游客或 token 失效：收口到注册/重新登录，避免只在 toast 里报错
                        if (e.code == 40101 || e.code == 40103) {
                            dialog.dismiss()
                            promptRegister(this@BookDetailActivity, lifecycleScope) { writeReview(bookId) }
                        } else {
                            toast(e.message)
                        }
                    } catch (e: Exception) {
                        toast(e.message ?: "发布失败")
                    }
                }
            }
        }
        dialog.show()
    }

    private fun deleteReview(id: String) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setMessage("删除这条书评？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    try {
                        Api.deleteReview(id)
                        toast("已删除")
                        detail?.id?.let { loadReviews(it) }
                    } catch (e: Exception) {
                        toast(e.message ?: "删除失败")
                    }
                }
            }
            .show()
    }

    private fun renderChapters(bookId: String) {
        lifecycleScope.launch {
            try {
                val chapters = Api.chapters(bookId).orEmpty()
                binding.llChapters.removeAllViews()
                if (chapters.isEmpty()) {
                    binding.llChapters.addView(TextView(this@BookDetailActivity).apply {
                        text = "这类书没有分章目录（PDF / 本地文件），点上方「下载并阅读」，下载完可以直接在 App 里翻页阅读，也能调字号和背景。"
                        textSize = 13f
                        setTextColor(getColor(R.color.text_secondary))
                        setPadding(0, 12, 0, 0)
                    })
                    return@launch
                }
                chapters.take(20).forEach { chapter ->
                    val row = TextView(this@BookDetailActivity).apply {
                        text = chapter.title.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
                            ?: "第 ${chapter.chapterNo} 章"
                        textSize = 15f
                        setPadding(0, 26, 0, 26)
                        gravity = Gravity.START
                        isFocusable = false
                        isFocusableInTouchMode = false
                        setTextColor(getColor(if (chapter.locked) R.color.text_secondary else R.color.text_primary))
                        val typed = android.util.TypedValue()
                        theme.resolveAttribute(android.R.attr.selectableItemBackground, typed, true)
                        setBackgroundResource(typed.resourceId)
                        isClickable = true
                        setOnClickListener { onChapterClick(chapter.chapterNo, chapter.locked) }
                    }
                    binding.llChapters.addView(row)
                }
                if (chapters.size > 20) {
                    binding.llChapters.addView(TextView(this@BookDetailActivity).apply {
                        text = "共 ${chapters.size} 章，阅读器内可查看完整目录"
                        textSize = 12f
                        setTextColor(getColor(R.color.text_secondary))
                        setPadding(0, 20, 0, 0)
                    })
                }
            } catch (e: Exception) {
                toast(e.message ?: "目录加载失败")
            }
        }
    }

    private fun onChapterClick(chapterNo: Int, locked: Boolean) {
        if (locked) {
            promptRegister(this, lifecycleScope) { onChapterClick(chapterNo, false) }
            return
        }
        read(chapterNo)
    }

    /**
     * 「开始阅读」的总入口：先判断能不能在线分章读，不能就先下载再用内置阅读器打开。
     */
    private fun startReading(bookId: String) {
        val book = detail
        if (book != null && book.chapterCount > 0 && book.format != "PDF") {
            // 「开始阅读」按钮同时承担「继续阅读」：恢复上次的章节与章内页码
            read(1, resume = true)
        } else {
            startDownload(bookId)
        }
    }

    private fun read(chapterNo: Int, resume: Boolean = false) {
        val book = detail ?: return
        startActivity(Intent(this, ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, book.id)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, book.title)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, chapterNo)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, book.chapterCount)
            putExtra(ReaderActivity.EXTRA_RESUME, resume)
        })
    }

    private fun toggleShelf(bookId: String) {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { binding.btnShelf.text = "加入书架" }
            return
        }
        lifecycleScope.launch {
            try {
                if (inShelf) {
                    Api.removeShelf(bookId)
                    inShelf = false
                    binding.btnShelf.text = "加入书架"
                    toast("已移出书架")
                } else {
                    Api.addShelf(bookId)
                    inShelf = true
                    binding.btnShelf.text = "已在书架"
                    toast("已加入书架")
                }
            } catch (e: ApiException) {
                if (e.code == 40902) {
                    inShelf = true
                    binding.btnShelf.text = "已在书架"
                } else {
                    toast(e.message)
                }
            } catch (e: Exception) {
                toast(e.message ?: "操作失败")
            }
        }
    }

    /**
     * 下载按钮只有四种语义，点击行为必须可预期：
     * 已下载 → 打开离线副本；下载中 → 取消；失败 → 重试；其余 → 开始下载。
     */
    private fun onDownloadClick(bookId: String) {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { onDownloadClick(bookId) }
            return
        }
        when (DownloadBus.get(bookId)?.status) {
            "RUNNING" -> confirmCancelDownload(bookId)
            "FAILED" -> startDownload(bookId)
            else -> {
                // 下载可能刚在本页完成，缓存里的 local 还是旧的，先按清单现读一次
                if (local == null) local = DownloadStore.get(this, bookId)
                if (local != null && localFileExists()) openLocalBook() else startDownload(bookId)
            }
        }
    }

    private fun confirmCancelDownload(bookId: String) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setMessage("取消这本书的下载？已下载的部分会清除。")
            .setNegativeButton("继续下载", null)
            .setPositiveButton("取消下载") { _, _ ->
                startService(DownloadService.cancelIntent(this, bookId))
                DownloadBus.remove(bookId)
                renderDownloadButton("PENDING", -1)
                showDownloadHint("已取消下载", false)
            }
            .show()
    }

    /** 进入页时用本地清单与服务端台账对齐下载状态；总线进度在订阅回调里刷新按钮。 */
    private fun syncDownloadState(bookId: String) {
        local = DownloadStore.get(this, bookId)
        renderLocalButton()
        if (Session.isGuest()) return
        lifecycleScope.launch {
            val tasks = runCatching { Api.downloads() }.getOrNull().orEmpty()
            val task = tasks.firstOrNull { it.bookId == bookId } ?: return@launch
            when (task.status) {
                "DONE" -> {
                    val entry = DownloadStore.get(this@BookDetailActivity, bookId)
                    if (entry != null && Downloader.isDownloaded(this@BookDetailActivity, entry.fileName)) {
                        local = entry
                    } else {
                        val name = localFileName(bookId, task.format)
                        if (Downloader.isDownloaded(this@BookDetailActivity, name)) {
                            local = DownloadedBook(
                                bookId, task.title, task.author, task.coverUrl, task.format,
                                task.totalSize, name, System.currentTimeMillis(), "DOWNLOADED"
                            )
                        }
                    }
                    renderLocalButton()
                }
                "RUNNING" -> {
                    // 台账挂着 RUNNING 但本机没有活动下载（进程被杀、换机、清过数据）时不能显示「下载中」，
                    // 否则按钮永远停在 0%，用户只能看到一个不会动也不会结束的状态
                    if (DownloadBus.get(bookId)?.status == "RUNNING") {
                        renderDownloadButton("RUNNING", DownloadBus.get(bookId)?.progress ?: 0)
                    } else {
                        renderDownloadButton("PENDING", -1)
                        showDownloadHint("上次下载没有完成，点「下载到本地」可继续", false)
                    }
                }
                "FAILED" -> renderDownloadButton("FAILED", -1)
            }
        }
    }

    private fun localFileName(bookId: String, format: String?): String {
        val ext = (format ?: detail?.format ?: "epub").lowercase()
        return "$bookId.$ext"
    }

    private fun localFileExists(): Boolean {
        val l = local ?: return false
        return Downloader.isDownloaded(this, l.fileName)
    }

    private fun renderLocalButton() {
        val bookId = intent.getStringExtra(EXTRA_ID).orEmpty()
        when {
            local != null && localFileExists() -> renderDownloadButton("DONE", 100)
            DownloadBus.get(bookId)?.status == "RUNNING" -> { /* 总线回调已刷新 */ }
            else -> renderDownloadButton("PENDING", -1)
        }
    }

    private fun renderDownloadButton(status: String, progress: Int) {
        renderDownloadButton(status, progress, null)
    }

    /** 带已接收量的渲染：弱网下百分比不动时，这行字节数就是「还在动」的证据 */
    private fun renderDownloadButton(p: com.reading.platform.app.data.DownloadProgress) {
        when (p.status) {
            "RUNNING" -> {
                val amount = if (p.total > 0) " · ${formatSize(p.received)}/${formatSize(p.total)}" else ""
                val pct = if (p.progress >= 0) " ${p.progress}%" else ""
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = "下载中$pct · 取消"
                showDownloadHint("正在下载$amount，退出页面也会继续，可在通知栏看进度", false)
                scheduleWatchdog()
            }
            "DONE" -> renderDownloadButton("DONE", 100)
            "FAILED" -> renderDownloadButton("FAILED", -1, p.message)
            else -> renderDownloadButton("PENDING", -1)
        }
    }

    /** 进度看门狗：字节数长时间不涨时如实告诉用户「卡住了」，而不是一直显示 0% */
    private fun scheduleWatchdog() {
        if (watchdogJob?.isActive == true) return
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        watchdogJob = lifecycleScope.launch {
            while (true) {
                delay(1_000)
                val p = DownloadBus.get(id) ?: break
                if (p.status != "RUNNING") break
                if (p.received != lastWatchdogProgress) {
                    lastWatchdogProgress = p.received
                    lastProgressChangedAt = System.currentTimeMillis()
                }
                val waited = com.reading.platform.app.data.DownloadWatchdog
                    .waitedSeconds(System.currentTimeMillis(), lastProgressChangedAt)
                if (com.reading.platform.app.data.DownloadWatchdog.isStuck(System.currentTimeMillis(), lastProgressChangedAt)) {
                    showDownloadHint("已经 $waited 秒没收到新数据了，网络可能不通；可以点「取消」后重试", true)
                }
            }
        }
    }



    @Volatile private var lastWatchdogProgress = -1L
    @Volatile private var lastProgressChangedAt = System.currentTimeMillis()
    private var watchdogJob: kotlinx.coroutines.Job? = null

    private fun formatSize(size: Long): String = SizeText.format(size)

    private fun renderDownloadButton(status: String, progress: Int, message: String?) {
        when (status) {
            "RUNNING" -> {
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = if (progress >= 0) "下载中 $progress% · 取消" else "下载中 · 取消"
                showDownloadHint(
                    if (progress >= 0) "正在下载，退出页面也会继续，可在通知栏看进度" else "正在下载，可在通知栏看进度",
                    false
                )
            }
            "DONE" -> {
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = "阅读离线版"
                showDownloadHint("已下载到本机，没网也能读", false)
            }
            "FAILED" -> {
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = "重试下载"
                showDownloadHint(message ?: "下载失败，可重试", true)
            }
            else -> {
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = "下载到本地"
                showDownloadHint(null, false)
            }
        }
    }

    /** 按钮下方的一行说明：失败原因必须写清楚，不能让用户猜 */
    private fun showDownloadHint(text: String?, isError: Boolean) {
        if (text.isNullOrBlank()) {
            binding.tvDownloadHint.visibility = View.GONE
            return
        }
        binding.tvDownloadHint.visibility = View.VISIBLE
        binding.tvDownloadHint.text = text
        binding.tvDownloadHint.setTextColor(
            ContextCompat.getColor(
                this,
                if (isError) android.R.color.holo_red_dark else R.color.text_secondary
            )
        )
    }

    /** 直接把服务拉起来：前台服务自己要保证 5 秒内进前台，界面这边不弹权限、不阻塞 */
    private fun startDownload(bookId: String) {
        binding.btnDownload.text = "准备下载…"
        binding.btnDownload.isEnabled = false
        showDownloadHint("正在准备离线文件…", false)
        val intent = Intent(this, DownloadService::class.java)
            .putExtra(DownloadService.EXTRA_BOOK_ID, bookId)
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (e: Exception) {
            binding.btnDownload.isEnabled = true
            renderDownloadButton("FAILED", -1, e.message ?: "无法启动下载")
        }
    }


    private fun openLocalBook() {
        // 下载刚完成时 local 还停在进页面那一刻的旧值（null），这里现读一次清单，避免点了没反应
        val l = local ?: DownloadStore.get(this, intent.getStringExtra(EXTRA_ID).orEmpty()).also { local = it }
        if (l == null) {
            toast("还没有这本书的离线副本，请重新下载")
            return
        }
        val file = Downloader.localFile(this, l.fileName)
        if (!file.exists()) {
            local = null
            renderLocalButton()
            toast("本地文件已失效，请重新下载")
            return
        }
        openBook(file)
    }

    private fun deleteLocalCopy() {
        val l = local ?: return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setMessage("删除《${l.title}》的离线副本？删除后需要重新下载。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                Downloader.clear(this, l.fileName)
                DownloadStore.remove(this, l.bookId)
                lifecycleScope.launch {
                    runCatching { Api.downloads() }
                        .getOrNull()?.firstOrNull { it.bookId == l.bookId }?.taskId
                        ?.let { runCatching { Api.deleteDownload(it) } }
                }
                local = null
                renderLocalButton()
                toast("已删除离线副本")
            }
            .show()
    }

    /**
     * 打开已下载的书：一律用 App 内置阅读器。
     * 以前未知格式会弹系统「打开书籍」选择器，用户反馈像被带到了别的地方，这里改成明确提示。
     */
    private fun openBook(file: File) {
        val ext = file.extension.lowercase()
        val book = detail
        if (ext == "pdf") {
            startActivity(Intent(this, PdfReaderActivity::class.java).apply {
                putExtra(PdfReaderActivity.EXTRA_BOOK_ID, book?.id ?: "")
                putExtra(PdfReaderActivity.EXTRA_BOOK_TITLE, book?.title ?: file.nameWithoutExtension)
                putExtra(PdfReaderActivity.EXTRA_FILE_PATH, file.absolutePath)
            })
            return
        }
        if (LocalBookParser.isSupported(file.name)) {
            startActivity(Intent(this, LocalReaderActivity::class.java).apply {
                putExtra(LocalReaderActivity.EXTRA_BOOK_ID, book?.id ?: "")
                putExtra(LocalReaderActivity.EXTRA_BOOK_TITLE, book?.title ?: file.nameWithoutExtension)
                putExtra(LocalReaderActivity.EXTRA_FILE_PATH, file.absolutePath)
            })
            return
        }
        toast("这个格式（${ext.ifBlank { "未知" }}）暂不支持离线阅读，可在离线书架长按删除")
    }
}