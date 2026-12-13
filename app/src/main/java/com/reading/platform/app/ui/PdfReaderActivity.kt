package com.reading.platform.app.ui

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityPdfReaderBinding
import com.reading.platform.app.reader.PdfPageView
import com.reading.platform.app.reader.ReaderTheme
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * 内置 PDF 阅读器。
 *
 * 之前 PDF 走的是「下载 → ACTION_VIEW 交给外部应用」，但国产 ROM 常常没有装 PDF 阅读器，
 * 选择器为空就直接打不开。系统 21+ 自带 PdfRenderer，这里自己做单页渲染即可，
 * 既不需要联网也不需要第三方库。
 */
class PdfReaderActivity : AppCompatActivity(), PdfPageView.Listener {

    companion object {
        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_BOOK_TITLE = "book_title"
        const val EXTRA_FILE_PATH = "file_path"
        const val EXTRA_PAGE = "page"
    }

    private lateinit var binding: ActivityPdfReaderBinding
    private var renderer: PdfRenderer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var bookId = ""
    private var title = ""
    private var pageIndex = 0
    private var pageCount = 0
    private var dimNight = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bookId = intent.getStringExtra(EXTRA_BOOK_ID).orEmpty()
        title = intent.getStringExtra(EXTRA_BOOK_TITLE).orEmpty()
        val path = intent.getStringExtra(EXTRA_FILE_PATH).orEmpty()
        val file = File(path)

        binding.tvTitle.text = title
        binding.btnBack.setOnClickListener { finish() }
        binding.btnPrev.setOnClickListener { goTo(pageIndex - 1) }
        binding.btnNext.setOnClickListener { goTo(pageIndex + 1) }
        binding.btnTheme.setOnClickListener { toggleNight() }
        binding.tvPage.setOnClickListener { jumpDialog() }
        binding.pdfView.listener = this
        binding.pdfView.dimmed = ReaderTheme.of(Session.theme()).isNight
        dimNight = binding.pdfView.dimmed
        applyChrome()

        if (path.isBlank() || !file.exists() || file.length() == 0L) {
            fail("本地文件不存在，请回详情页重新下载")
            return
        }
        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd!!)
            pageCount = renderer?.pageCount ?: 0
            if (pageCount <= 0) {
                fail("这份 PDF 没有可显示的页面，可能已损坏或被加密")
                return
            }
        } catch (e: Exception) {
            fail("打开 PDF 失败：${e.message ?: "格式不受支持"}")
            return
        }
        pageIndex = intent.getIntExtra(EXTRA_PAGE, Session.localPage(bookId, pageCount))
            .coerceIn(0, pageCount - 1)
        render()
    }

    private fun render() {
        binding.progress.visibility = View.VISIBLE
        binding.pdfView.post {
            binding.pdfView.bind(renderer, pageIndex, dimNight)
            binding.progress.visibility = View.GONE
            binding.tvPage.text = "${pageIndex + 1} / $pageCount"
            binding.btnPrev.isEnabled = pageIndex > 0
            binding.btnNext.isEnabled = pageIndex < pageCount - 1
            if (bookId.isNotBlank()) Session.setLocalPage(bookId, pageIndex)
        }
    }

    private fun goTo(index: Int) {
        if (index < 0) {
            toast("已经是第一页")
            return
        }
        if (index >= pageCount) {
            toast("已经是最后一页")
            return
        }
        pageIndex = index
        render()
    }

    private fun jumpDialog() {
        val input = android.widget.EditText(this).apply {
            hint = "输入页码（1-$pageCount）"
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("跳转到页码")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("跳转") { _, _ ->
                val target = input.text.toString().trim().toIntOrNull()
                if (target == null || target < 1 || target > pageCount) {
                    toast("请输入 1-$pageCount 之间的页码")
                } else {
                    goTo(target - 1)
                }
            }
            .show()
    }

    private fun toggleNight() {
        dimNight = !dimNight
        // 同步到全局主题，让下次打开其他书也保持夜间
        Session.setTheme(if (dimNight) "NIGHT" else "PAPER")
        binding.pdfView.dimmed = dimNight
        applyChrome()
    }

    private fun applyChrome() {
        val theme = ReaderTheme.of(if (dimNight) "NIGHT" else Session.theme())
        binding.root.setBackgroundColor(theme.bg)
        binding.topBar.setBackgroundColor(theme.barBg)
        binding.bottomBar.setBackgroundColor(theme.barBg)
        binding.btnBack.setColorFilter(theme.iconTint)
        binding.tvTitle.setTextColor(theme.fgSecondary)
        binding.btnTheme.setTextColor(theme.fgSecondary)
        binding.btnTheme.text = if (dimNight) "日间" else "夜间"
        binding.btnPrev.setTextColor(theme.link)
        binding.btnNext.setTextColor(theme.link)
        binding.tvPage.setTextColor(theme.fgSecondary)
        binding.tvHint.visibility = if (dimNight) View.GONE else View.VISIBLE
        window.statusBarColor = theme.barBg
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root)
            .isAppearanceLightStatusBars = !theme.isNight
    }

    private fun fail(msg: String) {
        binding.progress.visibility = View.GONE
        toast(msg)
        finish()
    }

    // ---- PdfPageView.Listener ----
    override fun onTapPrev() = goTo(pageIndex - 1)

    override fun onTapNext() = goTo(pageIndex + 1)

    override fun onTapCenter() {
        val visible = binding.topBar.visibility == View.VISIBLE
        binding.topBar.visibility = if (visible) View.GONE else View.VISIBLE
        binding.bottomBar.visibility = if (visible) View.GONE else View.VISIBLE
        binding.tvHint.visibility = if (visible || dimNight) View.GONE else View.VISIBLE
    }

    override fun onZoomChanged(scale: Float) {
        // 放大后提示文字会挡视线
        binding.tvHint.visibility = if (scale > 1.05f || dimNight) View.GONE else View.VISIBLE
    }

    override fun onDestroy() {
        binding.pdfView.release()
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        super.onDestroy()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}