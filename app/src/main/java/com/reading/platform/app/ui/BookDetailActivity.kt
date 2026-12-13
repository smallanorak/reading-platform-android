package com.reading.platform.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBookDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val bookId = intent.getStringExtra(EXTRA_ID).orEmpty()
        binding.tvTitle.text = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        binding.btnBack.setOnClickListener { finish() }
        binding.btnRead.setOnClickListener { read(1) }
        binding.btnShelf.setOnClickListener { toggleShelf(bookId) }
        binding.btnDownload.setOnClickListener { download(bookId) }

        load(bookId)
    }

    private fun load(bookId: String) {
        lifecycleScope.launch {
            try {
                val data = Api.detail(bookId) ?: return@launch
                detail = data
                binding.tvBookTitle.text = data.title
                binding.tvTitle.text = data.title
                binding.tvAuthor.text = listOfNotNull(data.author, data.publisher).joinToString(" · ")
                binding.tvMeta.text = buildString {
                    append(data.categoryName ?: "未分类")
                    if (data.chapterCount > 0) append(" · ${data.chapterCount} 章")
                    data.wordCount?.takeIf { it > 0 }?.let { append(" · ${it / 10000} 万字") }
                    data.format?.let { append(" · $it") }
                    data.trialChapters.takeIf { it > 0 }?.let { append(" · 试读 $it 章") }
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
                // PDF 与未解析出章节的书不支持在线分章阅读，引导下载
                val readable = data.format != "PDF" && data.chapterCount > 0
                if (!readable) {
                    binding.btnRead.text = "下载阅读"
                    binding.btnRead.setOnClickListener { download(data.id) }
                }
                renderChapters(data.id)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            }
        }
    }

    private fun renderChapters(bookId: String) {
        lifecycleScope.launch {
            try {
                val chapters = Api.chapters(bookId).orEmpty()
                binding.llChapters.removeAllViews()
                if (chapters.isEmpty()) {
                    binding.llChapters.addView(TextView(this@BookDetailActivity).apply {
                        text = "本书为 PDF，暂无在线章节；点上方「下载阅读」保存文件后用阅读器打开。"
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

    private fun read(chapterNo: Int) {
        val book = detail ?: return
        startActivity(Intent(this, ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, book.id)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, book.title)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, chapterNo)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, book.chapterCount)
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
                    openFile(Downloader.localFile(this@BookDetailActivity, fileName))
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
                openFile(file)
            } catch (e: Exception) {
                toast(e.message ?: "下载失败")
            } finally {
                downloading = false
                binding.btnDownload.isEnabled = true
                binding.btnDownload.text = "下载"
            }
        }
    }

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