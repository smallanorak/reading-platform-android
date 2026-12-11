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
    private var night = false
    private var fontSize = 18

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
        night = Session.nightMode()
        fontSize = Session.fontSize()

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
        binding.webView.setBackgroundColor(if (night) 0xFF121212.toInt() else 0xFFFAF7F0.toInt())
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
        parseDeepLink(intent)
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
                binding.tvChapterTitle.text = content.title.ifBlank { bookTitle }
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
                    40401 -> toast("本书暂无可在线阅读的章节，可回详情页下载后阅读")
                    else -> toast(e.message)
                }
            } catch (e: Exception) {
                toast(e.message ?: "章节加载失败")
            }
        }
    }

    private fun updateProgressLabel() {
        val total = if (totalChapters > 0) totalChapters else chapters.size
        binding.tvProgress.text = if (total > 0) "$chapterNo / $total" else "第 $chapterNo 章"
    }

    private fun applyStyle() {
        val fg = if (night) "#D8D8D8" else "#2B2B2B"
        val bg = if (night) "#121212" else "#FAF7F0"
        val css = "body{font-size:${fontSize}px !important;line-height:1.8 !important;" +
            "color:$fg !important;background:$bg !important;padding:12px 6px !important;" +
            "word-wrap:break-word;}img{max-width:100% !important;height:auto !important;}" +
            "a{color:#4A90D9 !important;} p{color:$fg !important;}"
        val js = "(function(){var s=document.getElementById('reading-style');" +
            "if(!s){s=document.createElement('style');s.id='reading-style';document.head.appendChild(s);}" +
            "s.innerHTML=${org.json.JSONObject.quote(css)};document.body.style.background='$bg';})()"
        binding.webView.evaluateJavascript(js, null)
        binding.webView.setBackgroundColor(if (night) 0xFF121212.toInt() else 0xFFFAF7F0.toInt())
        binding.root.setBackgroundColor(if (night) 0xFF121212.toInt() else 0xFFFAF7F0.toInt())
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
        val context = this
        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(56, 32, 56, 8)
        }
        val label = android.widget.TextView(context).apply {
            text = "正文字号：${fontSize}sp"
            textSize = 14f
        }
        val seek = android.widget.SeekBar(context).apply {
            max = 16
            progress = fontSize - 12
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    fontSize = 12 + value
                    label.text = "正文字号：${fontSize}sp"
                }

                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
            })
        }
        val nightSwitch = android.widget.Switch(context).apply {
            text = "夜间模式"
            isChecked = night
        }
        layout.addView(label)
        layout.addView(seek)
        layout.addView(nightSwitch)

        MaterialAlertDialogBuilder(context)
            .setTitle("阅读设置")
            .setView(layout)
            .setNegativeButton("取消", null)
            .setPositiveButton("应用") { _, _ ->
                night = nightSwitch.isChecked
                Session.setFontSize(fontSize)
                Session.setNightMode(night)
                applyStyle()
            }
            .show()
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