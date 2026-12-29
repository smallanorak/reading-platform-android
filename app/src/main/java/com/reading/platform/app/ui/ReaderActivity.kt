package com.reading.platform.app.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.Chapter
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityReaderBinding
import com.reading.platform.app.reader.ReaderPaging
import com.reading.platform.app.reader.ReaderPosition
import com.reading.platform.app.reader.ReaderSettingsDialog
import com.reading.platform.app.reader.ReaderStyle
import com.reading.platform.app.reader.ReaderTheme
import com.reading.platform.app.reader.ReaderTypography
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONTokener

class ReaderActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_BOOK_TITLE = "book_title"
        const val EXTRA_CHAPTER_NO = "chapter_no"
        const val EXTRA_CHAPTER_COUNT = "chapter_count"
        const val EXTRA_RESUME = "resume"
    }

    private lateinit var binding: ActivityReaderBinding
    private var bookId = ""
    private var bookTitle = ""
    private var chapterNo = 1
    private var totalChapters = 0
    private var chapters: List<Chapter> = emptyList()

    // 整屏分页状态：pageIndex 从 0 开始，pageCount 为当前章总页数
    private var pageIndex = 0
    private var pageCount = 1
    /** 最近一次分页用的 CSS 像素页宽，用来把页码换算成章内偏移（页码 × 页宽） */
    private var pageWidthCss = 0
    /** 待恢复的章内偏移，>=0 时下一轮分页按它定位页码，用完置 -1 */
    private var resumeOffset = -1
    /** 进度上报防抖，翻页时不至于每翻一页就发一次请求 */
    private var saveJob: Job? = null
    private var pendingLastPage = false
    private var barsVisible = true
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    /** 锁章时引导去登录，登录回来后自动重试当前章 */
    private var pendingAuthRetry = false

    /** 新章节刚加载完，分页需要从第 0 页重新初始化 */
    private var freshChapter = true

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bookId = intent.getStringExtra(EXTRA_BOOK_ID).orEmpty()
        bookTitle = intent.getStringExtra(EXTRA_BOOK_TITLE).orEmpty()
        chapterNo = intent.getIntExtra(EXTRA_CHAPTER_NO, 1).coerceAtLeast(1)
        totalChapters = intent.getIntExtra(EXTRA_CHAPTER_COUNT, 0)
        parseDeepLink(intent)
        val theme = ReaderTheme.of(Session.theme())
        binding.root.setBackgroundColor(theme.bg)

        binding.tvChapterTitle.text = bookTitle
        binding.btnBack.setOnClickListener { finish() }
        binding.btnPrev.setOnClickListener { prevPage() }
        binding.btnNext.setOnClickListener { nextPage() }
        binding.btnToc.setOnClickListener { showToc() }
        binding.btnBookmark.setOnClickListener { addBookmark() }
        binding.btnNote.setOnClickListener { addNote() }
        binding.btnSettings.setOnClickListener { showSettings() }

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // 关掉宽视口，让 CSS 像素宽度等于屏幕宽度，分页列宽才好算
            loadWithOverviewMode = false
            useWideViewPort = false
            textZoom = 100
        }
        // 关闭 WebView 强制暗色反色，否则米黄底会被反成黑底白字（布局里另有 forceDarkAllowed=false）
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            binding.webView.settings.isAlgorithmicDarkeningAllowed = false
        }
        binding.webView.setBackgroundColor(theme.bg)
        binding.webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                applyStyle()
            }
        }
        setupPageGestures()

        if (intent.getBooleanExtra(EXTRA_RESUME, false)) {
            // 继续阅读：章节 + 章内页码都要恢复，缺一个就会「回到这一章的第 1 页」
            lifecycleScope.launch {
                val remote = if (Session.isGuest() || bookId.isBlank()) {
                    null
                } else {
                    runCatching { Api.progress(bookId) }.getOrNull()
                }
                val localChapter = Session.readerChapter(bookId)
                val localOffset = Session.readerOffset(bookId)
                val remoteChapter = remote?.chapterNo ?: 0
                when {
                    // 本地记的章节更靠后，说明上一次进度还没同步到服务端，以本地为准
                    localChapter > remoteChapter -> {
                        chapterNo = localChapter
                        resumeOffset = localOffset
                    }

                    remoteChapter > 0 -> {
                        chapterNo = remoteChapter
                        resumeOffset = parsePositionOffset(remote?.position, remoteChapter)
                    }

                    localChapter > 0 -> {
                        chapterNo = localChapter
                        resumeOffset = localOffset
                    }
                }
                openCurrent()
            }
        } else {
            openCurrent()
        }
        loadToc()
    }

    /**
     * 解析服务端 position 里的章内偏移，格式 c{chapterNo}#o{offsetCssPx}。
     * 章节号对不上或格式不认识时返回 -1，交给分页逻辑回到第 1 页。
     */
    private fun parsePositionOffset(position: String?, chapter: Int): Int =
        ReaderPosition.parseOffset(position, chapter)

    override fun onResume() {
        super.onResume()
        if (pendingAuthRetry && !Session.isGuest()) {
            pendingAuthRetry = false
            loadChapter(chapterNo)
        }
    }

    private fun openCurrent() {
        loadChapter(chapterNo)
    }

    /**
     * 支持 reading://book/{id}?chapter=2&title=xxx 深链，供分享与外部打开。
     */
    private fun parseDeepLink(intent: android.content.Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "reading" || data.host != "book") return
        data.pathSegments.lastOrNull()?.let { if (it.isNotBlank()) bookId = it }
        data.getQueryParameter("chapter")?.toIntOrNull()?.let { chapterNo = it.coerceAtLeast(1) }
        data.getQueryParameter("title")?.let { if (it.isNotBlank()) bookTitle = it }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val previousBook = bookId
        parseDeepLink(intent)
        if (bookId != previousBook) {
            // 深链切到另一本书：章节列表与总数都变了，先清干净再加载
            chapterNo = 1
            totalChapters = 0
            chapters = emptyList()
            binding.tvChapterTitle.text = bookTitle
            binding.webView.loadUrl("about:blank")
            lifecycleScope.launch {
                chapters = runCatching { Api.chapters(bookId) }.getOrNull().orEmpty()
                if (totalChapters == 0) {
                    totalChapters = chapters.size
                }
                if (chapters.isEmpty()) {
                    toast("这本书暂无可阅读章节，请去详情页下载")
                    return@launch
                }
                loadChapter(chapterNo)
            }
            return
        }
        loadChapter(chapterNo)
    }

    private fun loadChapter(no: Int) {
        if (no < 1) {
            toast("已经是第一章")
            return
        }
        if (totalChapters > 0 && no > totalChapters) {
            toast("已经是最后一章")
            return
        }
        lifecycleScope.launch {
            try {
                val content = Api.chapter(bookId, no)
                if (content == null) {
                    toast("章节不存在")
                    return@launch
                }
                if (content.locked || content.contentUrl.isNullOrBlank()) {
                    promptRegister(this@ReaderActivity, lifecycleScope) { pendingAuthRetry = true }
                    return@launch
                }
                chapterNo = no
                binding.tvChapterTitle.text =
                    content.title.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
                        ?: bookTitle
                val url = Api.absolute(content.contentUrl)
                if (url == null) {
                    toast("章节地址无效")
                    return@launch
                }
                binding.webView.loadUrl(url)
                // 新章节：分页状态归零，上一章落最后一页的标记在这里消费
                freshChapter = true
                pageCount = 1
                pageIndex = if (pendingLastPage) 0 else 0
                binding.btnPrev.isEnabled = no > 1
                binding.btnNext.isEnabled = totalChapters == 0 || no < totalChapters
                updateProgressLabel()
                // 真实页码要等分页算完才知道，这里只做一次延迟上报，setupPaging 里会覆盖成准确值
                scheduleSaveProgress()
            } catch (e: ApiException) {
                when (e.code) {
                    40103 -> promptRegister(this@ReaderActivity, lifecycleScope) { pendingAuthRetry = true }
                    40401 -> offerDownload(e.message)
                    else -> toast(e.message)
                }
            } catch (e: Exception) {
                toast(e.message ?: "章节加载失败")
            }
        }
    }

    /**
     * 这本书没有可分章的正文（PDF / 本地书）：引导去详情页下载后用内置阅读器打开。
     */
    private fun offerDownload(message: String?) {
        MaterialAlertDialogBuilder(this)
            .setTitle("这本书需要下载后阅读")
            .setMessage(message ?: "PDF、TXT、MOBI 这类整本文件不支持在线分章阅读，下载到本机后即可在 App 内阅读。")
            .setNegativeButton("取消", null)
            .setPositiveButton("去下载") { _, _ ->
                startActivity(android.content.Intent(this, BookDetailActivity::class.java).apply {
                    putExtra(BookDetailActivity.EXTRA_ID, bookId)
                    putExtra(BookDetailActivity.EXTRA_TITLE, bookTitle)
                })
                finish()
            }
            .show()
    }

    private fun updateProgressLabel() {
        val total = if (totalChapters > 0) totalChapters else chapters.size
        binding.tvProgress.text = buildString {
            if (total > 0) append("$chapterNo/$total 章") else append("第 $chapterNo 章")
            if (pageCount > 1) append(" · ${pageIndex + 1}/$pageCount 页")
        }
    }

    private fun applyStyle() {
        // 排版参数统一来自 ReaderTypography，跟本地阅读器保持完全一致的观感
        val t = ReaderTypography.fromSession()
        binding.webView.evaluateJavascript(ReaderStyle.applyJs(t, paged = true), null)
        binding.webView.setBackgroundColor(t.theme.bg)
        binding.root.setBackgroundColor(t.theme.bg)
        binding.topBar.setBackgroundColor(t.theme.barBg)
        binding.bottomBar.setBackgroundColor(t.theme.barBg)
        listOf(binding.btnBack, binding.btnBookmark, binding.btnNote, binding.btnSettings)
            .forEach { it.setColorFilter(t.theme.iconTint) }
        binding.tvChapterTitle.setTextColor(t.theme.fgSecondary)
        binding.btnToc.setTextColor(t.theme.link)
        binding.btnPrev.setTextColor(t.theme.link)
        binding.btnNext.setTextColor(t.theme.link)
        binding.tvProgress.setTextColor(t.theme.fgSecondary)
        window.statusBarColor = t.theme.barBg
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root)
            .isAppearanceLightStatusBars = !t.theme.isNight
        applyBrightness()
        // 样式注入完成后立刻重排分页，字号/边距变化后页数与当前页都会修正
        binding.webView.post {
            setupPaging(keepPage = !freshChapter)
            freshChapter = false
        }
    }

    /** 初始化整屏分页，并恢复翻页位置 */
    private fun setupPaging(keepPage: Boolean) {
        val t = ReaderTypography.fromSession()
        val density = resources.displayMetrics.density
        // WebView 给的是物理像素，分页要按 CSS 像素算，否则列宽列高都不对；
        // 用 getGlobalVisibleRect 而不是 width/height，避免被系统栏或底栏盖住的部分算进去，
        // 否则最后一页会多排两行、被裁掉半行字
        val rect = android.graphics.Rect()
        binding.webView.getGlobalVisibleRect(rect)
        val w = (rect.width() / density).toInt()
        val h = (rect.height() / density).toInt()
        if (w <= 0 || h <= 0) return
        pageWidthCss = w
        val previous = if (keepPage) pageIndex else 0
        val js = if (keepPage) {
            ReaderPaging.recountJs(t, w, h)
        } else {
            ReaderPaging.initJs(t, w, h)
        }
        binding.webView.evaluateJavascript(js) { raw ->
            val count = raw?.trim()?.toIntOrNull() ?: 0
            if (count > 0) {
                pageCount = count
            } else if (!keepPage) {
                pageCount = 1
            }
            when {
                pendingLastPage -> {
                    pendingLastPage = false
                    pageIndex = pageCount - 1
                }
                keepPage -> pageIndex = previous.coerceIn(0, pageCount - 1)
                resumeOffset >= 0 -> {
                    // 章内偏移换算回页码：偏移就是「第几页 × 页宽」，字号/换行变化后也能近似落回原位
                    pageIndex = ReaderPosition.pageOf(resumeOffset, w, pageCount)
                    resumeOffset = -1
                }
                else -> pageIndex = 0
            }
            binding.webView.evaluateJavascript(ReaderPaging.gotoJs(pageIndex), null)
            updateProgressLabel()
            // 分页完成才知道总页数，此时的页码才是准确进度
            scheduleSaveProgress()
        }
    }

    private fun nextPage() {
        if (pageIndex < pageCount - 1) {
            pageIndex++
            binding.webView.evaluateJavascript(ReaderPaging.gotoJs(pageIndex), null)
            updateProgressLabel()
            scheduleSaveProgress()
        } else {
            loadChapter(chapterNo + 1)
        }
    }

    private fun prevPage() {
        if (pageIndex > 0) {
            pageIndex--
            binding.webView.evaluateJavascript(ReaderPaging.gotoJs(pageIndex), null)
            updateProgressLabel()
            scheduleSaveProgress()
        } else {
            // 回上一章时落在最后一页，衔接更自然
            pendingLastPage = true
            loadChapter(chapterNo - 1)
        }
    }

    /**
     * 点击与滑动翻页。返回 false 让 WebView 继续处理事件，长按选词、记笔记不受影响。
     */
    private fun setupPageGestures() {
        binding.webView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    downAt = System.currentTimeMillis()
                }

                android.view.MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val elapsed = System.currentTimeMillis() - downAt
                    val density = resources.displayMetrics.density
                    val swipe = dp(48, density)
                    val tap = dp(10, density)
                    if (kotlin.math.abs(dx) > swipe && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5) {
                        if (dx < 0) nextPage() else prevPage()
                    } else if (elapsed < 300 && kotlin.math.abs(dx) < tap && kotlin.math.abs(dy) < tap) {
                        val zone = binding.webView.width / 3f
                        when {
                            event.x < zone -> prevPage()
                            event.x > zone * 2 -> nextPage()
                            else -> toggleBars()
                        }
                    }
                }
            }
            false
        }
    }

    private fun dp(value: Int, density: Float) = (value * density).toInt()

    /** 点中间区域收起/展开上下栏，正文区域变大连贯 */
    private fun toggleBars() {
        barsVisible = !barsVisible
        val visibility = if (barsVisible) View.VISIBLE else View.GONE
        binding.topBar.visibility = visibility
        binding.bottomBar.visibility = visibility
        if (barsVisible) {
            binding.webView.post { setupPaging(keepPage = true) }
        }
    }

    private fun applyBrightness() {
        val saved = Session.brightness()
        window.attributes = window.attributes.apply {
            screenBrightness = if (saved < 0f) {
                android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                saved.coerceIn(0.2f, 1f)
            }
        }
    }

    /** 翻页时把进度落库延迟一下，连续翻页只发最后一次 */
    private fun scheduleSaveProgress() {
        saveJob?.cancel()
        saveJob = lifecycleScope.launch {
            delay(600)
            saveProgress()
        }
    }

    /**
     * 进度上报：position 记 c{章节}#o{章内像素偏移}，偏移 = 当前页码 × 页宽，
     * 恢复时再除以页宽换算回页码。之前固定写 o0，才导致「继续阅读」总是回到这一章第 1 页。
     */
    private fun saveProgress() {
        if (bookId.isBlank()) return
        val offset = ReaderPosition.offsetOf(pageIndex, pageWidthCss)
        Session.setReaderProgress(bookId, chapterNo, offset)
        if (Session.isGuest()) return
        val total = if (totalChapters > 0) totalChapters else chapters.size
        val pct = ReaderPosition.percent(chapterNo, pageIndex, pageCount, total)
        lifecycleScope.launch {
            runCatching {
                Api.saveProgress(bookId, chapterNo, ReaderPosition.format(chapterNo, offset), pct)
            }
        }
    }

    private fun loadToc() {
        if (chapters.isNotEmpty()) return
        lifecycleScope.launch {
            chapters = runCatching { Api.chapters(bookId) }.getOrNull().orEmpty()
            if (totalChapters == 0) {
                totalChapters = chapters.size
                updateProgressLabel()
            }
        }
    }

    private fun showToc() {
        if (chapters.isEmpty()) {
            toast("目录加载中，请稍候")
            loadToc()
            return
        }
        val labels = chapters.map { "${it.chapterNo}. ${it.title}${if (it.locked) "（需注册）" else ""}" }
        val currentIndex = chapters.indexOfFirst { it.chapterNo == chapterNo }
        TocDialog.show(
            host = this,
            title = "目录 · 第 $chapterNo 章 / 共 ${chapters.size} 章",
            entries = labels,
            currentIndex = currentIndex
        ) { which ->
            val target = chapters[which]
            // 目录是主动跳章，不要拿上次的章内偏移去定位
            resumeOffset = -1
            if (target.locked) {
                promptRegister(this, lifecycleScope) { loadChapter(target.chapterNo) }
            } else {
                loadChapter(target.chapterNo)
            }
        }
    }

    private fun addBookmark() {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { addBookmark() }
            return
        }
        val input = android.widget.EditText(this).apply {
            hint = "书签备注（可不填）"
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("添加书签 · 第 $chapterNo 章")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                lifecycleScope.launch {
                    try {
                        val title = input.text.toString().trim().ifBlank { "第 $chapterNo 章书签" }
                        Api.addBookmark(bookId, chapterNo, "c$chapterNo#o0", title)
                        toast("书签已保存")
                    } catch (e: Exception) {
                        toast(e.message ?: "保存失败")
                    }
                }
            }
            .show()
    }

    private fun addNote() {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { addNote() }
            return
        }
        binding.webView.evaluateJavascript("(function(){return String(window.getSelection())})()") { raw ->
            val selected = runCatching {
                val value = JSONTokener(raw).nextValue()
                value as? String ?: ""
            }.getOrDefault("")
            showNoteDialog(selected)
        }
    }

    private fun showNoteDialog(selected: String) {
        val context = this
        val highlight = android.widget.EditText(context).apply {
            hint = "划线原文（可手动补充）"
            setText(selected.take(2000))
            setPadding(48, 24, 48, 24)
        }
        val comment = android.widget.EditText(context).apply {
            hint = "写点批注（可不填）"
            setPadding(48, 24, 48, 24)
            minLines = 3
        }
        val wrapper = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(highlight)
            addView(comment)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("记笔记 · 第 $chapterNo 章")
            .setMessage("在正文里长按选中文字，再点笔记按钮可自动带入原文")
            .setView(wrapper)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val text = highlight.text.toString().trim()
                if (text.isBlank()) {
                    toast("划线原文不能为空")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    try {
                        Api.addNote(
                            bookId, chapterNo, "c$chapterNo#o0", text,
                            comment.text.toString().trim().ifBlank { null }
                        )
                        toast("笔记已保存")
                    } catch (e: Exception) {
                        toast(e.message ?: "保存失败")
                    }
                }
            }
            .show()
    }

    private fun showSettings() {
        ReaderSettingsDialog.show(this) { applyStyle() }
    }

    override fun onStop() {
        super.onStop()
        saveJob?.cancel()
        saveProgress()
    }

    override fun onDestroy() {
        binding.webView.destroy()
        super.onDestroy()
    }
}









