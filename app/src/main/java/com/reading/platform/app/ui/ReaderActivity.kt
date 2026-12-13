package com.reading.platform.app.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.Chapter
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityReaderBinding
import com.reading.platform.app.reader.ReaderSettingsDialog
import com.reading.platform.app.reader.ReaderStyle
import com.reading.platform.app.reader.ReaderTheme
import com.reading.platform.app.reader.ReaderTypography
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
        binding.btnPrev.setOnClickListener { loadChapter(chapterNo - 1) }
        binding.btnNext.setOnClickListener { loadChapter(chapterNo + 1) }
        binding.btnToc.setOnClickListener { showToc() }
        binding.btnBookmark.setOnClickListener { addBookmark() }
        binding.btnNote.setOnClickListener { addNote() }
        binding.btnSettings.setOnClickListener { showSettings() }

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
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

        if (intent.getBooleanExtra(EXTRA_RESUME, false) && !Session.isGuest()) {
            lifecycleScope.launch {
                val p = runCatching { Api.progress(bookId) }.getOrNull()
                chapterNo = p?.chapterNo ?: chapterNo
                openCurrent()
            }
        } else {
            openCurrent()
        }
        loadToc()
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
                    promptRegister(this@ReaderActivity, lifecycleScope) { loadChapter(no) }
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
                binding.btnPrev.isEnabled = no > 1
                binding.btnNext.isEnabled = totalChapters == 0 || no < totalChapters
                updateProgressLabel()
                saveProgress()
            } catch (e: ApiException) {
                when (e.code) {
                    40103 -> promptRegister(this@ReaderActivity, lifecycleScope) { loadChapter(no) }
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
        binding.tvProgress.text = if (total > 0) "$chapterNo / $total" else "第 $chapterNo 章"
    }

    private fun applyStyle() {
        // 排版参数统一来自 ReaderTypography，跟本地阅读器保持完全一致的观感
        val t = ReaderTypography.fromSession()
        binding.webView.evaluateJavascript(ReaderStyle.applyJs(t), null)
        binding.webView.setBackgroundColor(t.theme.bg)
        binding.root.setBackgroundColor(t.theme.bg)
        binding.topBar.setBackgroundColor(t.theme.barBg)
        binding.bottomBar.setBackgroundColor(t.theme.barBg)
        listOf(binding.btnBack, binding.btnToc, binding.btnBookmark, binding.btnNote, binding.btnSettings)
            .forEach { it.setColorFilter(t.theme.iconTint) }
        binding.tvChapterTitle.setTextColor(t.theme.fgSecondary)
        binding.btnPrev.setTextColor(t.theme.link)
        binding.btnNext.setTextColor(t.theme.link)
        binding.tvProgress.setTextColor(t.theme.fgSecondary)
        window.statusBarColor = t.theme.barBg
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root)
            .isAppearanceLightStatusBars = !t.theme.isNight
    }

    private fun saveProgress() {
        if (Session.isGuest()) return
        val total = if (totalChapters > 0) totalChapters else chapters.size
        val pct = if (total > 0) ((chapterNo - 1).toDouble() / total * 100).coerceIn(0.0, 100.0) else 0.0
        lifecycleScope.launch {
            runCatching {
                Api.saveProgress(bookId, chapterNo, "c$chapterNo#o0", pct)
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
        MaterialAlertDialogBuilder(this)
            .setTitle("目录")
            .setItems(labels.toTypedArray()) { _, which ->
                val target = chapters[which]
                if (target.locked) {
                    promptRegister(this, lifecycleScope) { loadChapter(target.chapterNo) }
                } else {
                    loadChapter(target.chapterNo)
                }
            }
            .setNegativeButton("关闭", null)
            .show()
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
        saveProgress()
    }

    override fun onDestroy() {
        binding.webView.destroy()
        super.onDestroy()
    }
}
