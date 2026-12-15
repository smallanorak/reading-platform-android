package com.reading.platform.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import coil.load
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.BookDetail
import com.reading.platform.app.data.Downloader
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityBookDetailBinding
import com.reading.platform.app.reader.LocalBookParser
import kotlinx.coroutines.launch
import java.io.File

class BookDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "book_id"
        const val EXTRA_TITLE = "book_title"
    }

    private lateinit var binding: ActivityBookDetailBinding
    private var detail: BookDetail? = null
    private var inShelf = false
    private var downloading = false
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
        binding.btnDownload.setOnClickListener { download(bookId) }
        binding.btnWriteReview.setOnClickListener { writeReview(bookId) }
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
        val items = arrayOf("举报本书")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setItems(items) { _, _ -> ReportDialogs.reportBook(this, bookId) }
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
                if (!Session.isGuest()) {
                    val shelf = runCatching { Api.shelf() }.getOrNull().orEmpty()
                    inShelf = shelf.any { it.bookId == data.id }
                    binding.btnShelf.text = if (inShelf) "已在书架" else "加入书架"
                }
                // 1.6.0 起所有格式都能在 App 内读：有章节走在线阅读，PDF/本地书下载后由内置阅读器渲染
                val onlineReadable = data.chapterCount > 0 && data.format != "PDF"
                binding.btnRead.text = if (onlineReadable) "开始阅读" else "下载并阅读"
                binding.btnRead.setOnClickListener { startReading(data.id) }
                renderChapters(data.id)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            }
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
            download(bookId)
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

    private fun download(bookId: String) {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { download(bookId) }
            return
        }
        if (downloading) {
            toast("正在下载，请稍候")
            return
        }
        lifecycleScope.launch {
            try {
                val info = Api.downloadUrl(bookId)
                val url = Api.absolute(info?.url) ?: run {
                    toast("下载地址无效")
                    return@launch
                }
                val fileName = info?.fileName ?: "$bookId.${info?.format?.lowercase() ?: "epub"}"
                if (Downloader.isDownloaded(this@BookDetailActivity, fileName)) {
                    openBook(Downloader.localFile(this@BookDetailActivity, fileName))
                    return@launch
                }
                downloading = true
                binding.btnDownload.isEnabled = false
                binding.btnDownload.text = "0%"
                toast("开始下载 ${detail?.title ?: fileName}")
                val file = Downloader.download(this@BookDetailActivity, url, fileName) { p ->
                    runOnUiThread {
                        binding.btnDownload.text = if (p >= 0) "$p%" else "下载中"
                    }
                }
                toast("下载完成：${file.name}")
                openBook(file)
            } catch (e: Exception) {
                toast(e.message ?: "下载失败")
            } finally {
                downloading = false
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = "下载"
            }
        }
    }

    /**
     * 打开已下载的书：优先用 App 内置阅读器，只有在格式完全不认识时才交给外部应用。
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
        openFile(file)
    }

    /** 兜底：交给系统选择外部应用（chm 等少见格式） */
    private fun openFile(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val mime = when (file.extension.lowercase()) {
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "txt" -> "text/plain"
            else -> "*/*"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, "打开书籍"))
        } catch (e: Exception) {
            toast("已保存到 ${file.parentFile?.name}/${file.name}，本机暂无可用阅读器")
        }
    }
}