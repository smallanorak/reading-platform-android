package com.reading.platform.app.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityReaderBinding
import com.reading.platform.app.reader.LocalBookParser
import com.reading.platform.app.reader.ReaderSettingsDialog
import com.reading.platform.app.reader.ReaderStyle
import com.reading.platform.app.reader.ReaderTheme
import com.reading.platform.app.reader.ReaderTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地书籍阅读器：TXT / EPUB / MOBI 等没有服务端章节的书，下载到本机后在这里读。
 *
 * 与 [ReaderActivity] 的区别：
 * - 内容来自本地文件、由 [LocalBookParser] 现场解析，不需要登录也不需要网络；
 * - 书签/笔记属于服务端能力，本地书隐藏这两个按钮，避免点了报错；
 * - 进度只存本机（[Session.localChapter]），不回写服务端。
 */
class LocalReaderActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_BOOK_TITLE = "book_title"
        const val EXTRA_FILE_PATH = "file_path"
        const val EXTRA_CHAPTER_INDEX = "chapter_index"
    }

    private lateinit var binding: ActivityReaderBinding
    private var bookId = ""
    private var bookTitle = ""
    private var chapterIndex = 0
    private var loading = true
    private var chapters: List<LocalBookParser.LocalChapter> = emptyList()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bookId = intent.getStringExtra(EXTRA_BOOK_ID).orEmpty()
        bookTitle = intent.getStringExtra(EXTRA_BOOK_TITLE).orEmpty()
        val path = intent.getStringExtra(EXTRA_FILE_PATH).orEmpty()
        chapterIndex = intent.getIntExtra(EXTRA_CHAPTER_INDEX, Session.localChapter(bookId))

        val theme = ReaderTheme.of(Session.theme())
        binding.root.setBackgroundColor(theme.bg)
        binding.tvChapterTitle.text = "正在解析…"
        binding.tvProgress.text = bookTitle

        // 本地书没有服务端书签/笔记
        binding.btnBookmark.visibility = View.GONE
        binding.btnNote.visibility = View.GONE

        binding.btnBack.setOnClickListener { finish() }
        binding.btnPrev.isEnabled = false
        binding.btnNext.isEnabled = false
        binding.btnPrev.setOnClickListener { openChapter(chapterIndex - 1) }
        binding.btnNext.setOnClickListener { openChapter(chapterIndex + 1) }
        binding.btnToc.setOnClickListener { showToc() }
        binding.btnSettings.setOnClickListener { ReaderSettingsDialog.show(this) { applyStyle() } }

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            binding.webView.settings.isAlgorithmicDarkeningAllowed = false
        }
        binding.webView.setBackgroundColor(theme.bg)
        binding.webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                applyStyle()
            }
        }
        applyChrome()

        val file = File(path)
        if (path.isBlank() || !file.exists() || file.length() == 0L) {
            loading = false
            binding.tvChapterTitle.text = bookTitle
            showPlain("<p>本地文件不存在或已损坏，请回详情页重新下载。</p>")
            return
        }
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching { LocalBookParser.parse(file) }.getOrElse { e ->
                    android.util.Log.w("LocalReader", "解析失败 ${file.name}", e)
                    emptyList()
                }
            }
            loading = false
            chapters = parsed
            if (chapters.isEmpty()) {
                binding.tvChapterTitle.text = bookTitle
                showPlain("<p>这本书暂时无法解析。如果是加密或带 DRM 的电子书，请换用 EPUB / TXT 版本。</p>")
                return@launch
            }
            openChapter(chapterIndex.coerceIn(0, chapters.size - 1))
        }
    }

    private fun openChapter(index: Int) {
        if (loading) {
            toast("正在解析书籍，请稍候")
            return
        }
        if (chapters.isEmpty()) return
        if (index < 0) {
            toast("已经是第一节")
            return
        }
        if (index >= chapters.size) {
            toast("已经是最后一节")
            return
        }
        chapterIndex = index
        val c = chapters[index]
        val html = "<html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head><body>" +
            c.html + "</body></html>"
        binding.webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        binding.tvChapterTitle.text = c.title.take(30)
        binding.tvProgress.text = "${index + 1} / ${chapters.size}"
        binding.btnPrev.isEnabled = index > 0
        binding.btnNext.isEnabled = index < chapters.size - 1
        if (bookId.isNotBlank()) Session.setLocalChapter(bookId, index)
    }

    private fun showPlain(html: String) {
        binding.webView.loadDataWithBaseURL(
            null,
            "<html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head><body>$html</body></html>",
            "text/html", "utf-8", null
        )
    }

    private fun showToc() {
        if (chapters.isEmpty()) {
            toast(if (loading) "正在解析书籍，请稍候" else "没有可用的目录")
            return
        }
        val labels = chapters.map { "${it.index + 1}. ${it.title}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("目录（${chapters.size} 节）")
            .setItems(labels) { _, which -> openChapter(which) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun applyChrome() {
        val t = ReaderTypography.fromSession()
        binding.root.setBackgroundColor(t.theme.bg)
        binding.topBar.setBackgroundColor(t.theme.barBg)
        binding.bottomBar.setBackgroundColor(t.theme.barBg)
        listOf(binding.btnBack, binding.btnToc, binding.btnSettings)
            .forEach { it.setColorFilter(t.theme.iconTint) }
        binding.tvChapterTitle.setTextColor(t.theme.fgSecondary)
        binding.btnPrev.setTextColor(t.theme.link)
        binding.btnNext.setTextColor(t.theme.link)
        binding.tvProgress.setTextColor(t.theme.fgSecondary)
        window.statusBarColor = t.theme.barBg
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root)
            .isAppearanceLightStatusBars = !t.theme.isNight
    }

    private fun applyStyle() {
        val t = ReaderTypography.fromSession()
        binding.webView.evaluateJavascript(ReaderStyle.applyJs(t), null)
        binding.webView.setBackgroundColor(t.theme.bg)
        applyChrome()
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        binding.webView.destroy()
        super.onDestroy()
    }
}