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
    private var lineHeight = 1.8f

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
        lineHeight = Session.lineHeight()
        binding.root.setBackgroundColor(if (night) 0xFF121212.toInt() else 0xFFFAF7F0.toInt())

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
        // 夜间用 #C9C9C9 降低纯白刺眼，日间正文提深提高对比度
        val fg = if (night) "#C9C9C9" else "#1F2328"
        val bg = if (night) "#121212" else "#FAF7F0"
        val serif = Session.serifFont()
        // 中文长文：首行缩进 2em、两端对齐、行高可调、字距微调
        val fontFamily = if (serif) "\"Songti SC\",\"Noto Serif CJK SC\",serif" else "system-ui,sans-serif"
        val css = "html{background:$bg !important;color-scheme:light;}" +
            "body{font-family:$fontFamily !important;" +
            "font-size:${fontSize}px !important;line-height:${lineHeight} !important;" +
            "letter-spacing:0.02em !important;text-align:justify !important;" +
            "color:$fg !important;background:$bg !important;padding:16px 18px 32px !important;" +
            "word-wrap:break-word;}" +
            "p,div,span,td{color:$fg !important;}" +
            "p{text-indent:2em !important;margin:0 0 0.9em !important;}" +
            "img{max-width:100% !important;height:auto !important;}" +
            "a{color:#1E5AA8 !important;}" +
            "h1,h2,h3{font-size:${fontSize + 4}px !important;line-height:1.5 !important;" +
            "margin:1em 0 0.6em !important;color:$fg !important;text-indent:0 !important;}"
        val js = "(function(){var s=document.getElementById('reading-style');" +
            "if(!s){s=document.createElement('style');s.id='reading-style';document.head.appendChild(s);}" +
            "s.innerHTML=${org.json.JSONObject.quote(css)};document.body.style.background='$bg';" +
            // 折叠 docx 导入产生的空段落（只含 &nbsp;），避免正文出现大片空白
            "var ns=document.querySelectorAll('p,div');" +
            "for(var i=0;i<ns.length;i++){var n=ns[i];" +
            "if(!n.querySelector('img')&&!n.children.length&&" +
            "n.textContent.replace(/[\\u00a0\\s]/g,'')===''){n.style.display='none';}}})()"
        binding.webView.evaluateJavascript(js, null)
        val bgColor = if (night) 0xFF121212.toInt() else 0xFFFAF7F0.toInt()
        binding.webView.setBackgroundColor(bgColor)
        binding.root.setBackgroundColor(bgColor)
        // 夜间模式下顶底栏跟随变暗，避免白条刺眼
        val barBg = if (night) 0xFF1A1A1A.toInt() else 0xFFFFFFFF.toInt()
        val iconTint = if (night) 0xFFC9C9C9.toInt() else 0xFF1F2328.toInt()
        binding.topBar.setBackgroundColor(barBg)
        binding.bottomBar.setBackgroundColor(barBg)
        listOf(binding.btnBack, binding.btnToc, binding.btnBookmark, binding.btnNote, binding.btnSettings)
            .forEach { it.setColorFilter(iconTint) }
        binding.tvChapterTitle.setTextColor(if (night) 0xFFB4B4B4.toInt() else 0xFF5C6370.toInt())
        val linkColor = if (night) 0xFF7FA9E0.toInt() else 0xFF1E5AA8.toInt()
        binding.btnPrev.setTextColor(linkColor)
        binding.btnNext.setTextColor(linkColor)
        binding.tvProgress.setTextColor(if (night) 0xFF8C929C.toInt() else 0xFF8C929C.toInt())
        window.statusBarColor = if (night) 0xFF1A1A1A.toInt() else 0xFFFFFFFF.toInt()
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root)
            .isAppearanceLightStatusBars = !night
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
        val nightSwitch = com.google.android.material.materialswitch.MaterialSwitch(context).apply {
            text = "夜间模式"
            isChecked = night
        }
        val lineLabel = android.widget.TextView(context).apply {
            // 注意：TextView 自带 lineHeight(Int) 属性，这里必须显式取外层字段
            text = "行距：${String.format("%.1f", this@ReaderActivity.lineHeight)} 倍"
            textSize = 14f
            setPadding(0, 24, 0, 0)
        }
        val lineSeek = android.widget.SeekBar(context).apply {
            max = 8
            progress = ((lineHeight - 1.4f) / 0.1f).toInt().coerceIn(0, 8)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    lineHeight = 1.4f + value * 0.1f
                    lineLabel.text = "行距：${String.format("%.1f", lineHeight)} 倍"
                }

                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
            })
        }
        val serifSwitch = com.google.android.material.materialswitch.MaterialSwitch(context).apply {
            text = "宋体正文（默认系统黑体）"
            textSize = 14f
            isChecked = Session.serifFont()
            setPadding(0, 16, 0, 0)
        }
        layout.addView(label)
        layout.addView(seek)
        layout.addView(lineLabel)
        layout.addView(lineSeek)
        layout.addView(serifSwitch)
        layout.addView(nightSwitch)

        MaterialAlertDialogBuilder(context)
            .setTitle("阅读设置")
            .setView(androidx.core.widget.NestedScrollView(context).apply { addView(layout) })
            .setNegativeButton("取消", null)
            .setPositiveButton("应用") { _, _ ->
                night = nightSwitch.isChecked
                val serif = serifSwitch.isChecked
                Session.setFontSize(fontSize)
                Session.setNightMode(night)
                Session.setLineHeight(lineHeight)
                Session.setSerifFont(serif)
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
