package com.reading.platform.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import coil.load
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.DownloadBus
import com.reading.platform.app.data.DownloadedBook
import com.reading.platform.app.data.DownloadStore
import com.reading.platform.app.data.Downloader
import com.reading.platform.app.databinding.ActivityOfflineBinding
import com.reading.platform.app.databinding.ItemShelfBinding
import com.reading.platform.app.reader.LocalBookParser
import kotlinx.coroutines.launch
import java.io.File

/** 离线书架：本机已下载书籍聚合，支持打开与删除；下载中 / 失败项在此展示状态。 */
class OfflineBooksActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOfflineBinding
    private val adapter = Adapter(
        onOpen = { open(it) },
        onRemove = { confirmRemove(it) }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOfflineBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.rvBooks.layoutManager = LinearLayoutManager(this)
        binding.rvBooks.adapter = adapter
        binding.swipe.setOnRefreshListener { load() }
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val local = DownloadStore.all(this@OfflineBooksActivity).filter {
                Downloader.isDownloaded(this@OfflineBooksActivity, it.fileName)
            }
            DownloadStore.pruneMissing(this@OfflineBooksActivity) { name ->
                Downloader.localFile(this@OfflineBooksActivity, name)
            }
            val running = DownloadBus.state.value.values
                .filter { it.status == "RUNNING" || it.status == "FAILED" }
                .map {
                    DownloadedBook(
                        bookId = it.bookId, title = it.title, author = it.author,
                        coverUrl = it.coverUrl, format = it.format, size = it.size,
                        fileName = it.fileName, savedAt = 0,
                        status = if (it.status == "RUNNING") "RUNNING" else "FAILED"
                    )
                }
            val list = (local + running).distinctBy { it.bookId }
            adapter.submit(list)
            binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            binding.swipe.isRefreshing = false
        }
    }

    private fun open(item: DownloadedBook) {
        when (item.status) {
            "RUNNING" -> toast("正在下载，请稍候")
            "FAILED" -> {
                val intent = Intent(this, DownloadService::class.java)
                    .putExtra(DownloadService.EXTRA_BOOK_ID, item.bookId)
                androidx.core.content.ContextCompat.startForegroundService(this, intent)
                toast("已重新开始下载")
            }
            else -> {
                val file = Downloader.localFile(this, item.fileName)
                if (!file.exists()) {
                    toast("本地文件已失效，请重新下载")
                    load()
                    return
                }
                openBook(file, item)
            }
        }
    }

    private fun confirmRemove(item: DownloadedBook) {
        if (item.status == "RUNNING") {
            toast("下载中，暂不可删除")
            return
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setMessage("删除《${item.title}》的离线副本？删除后需要重新下载。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                Downloader.clear(this, item.fileName)
                DownloadStore.remove(this, item.bookId)
                DownloadBus.remove(item.bookId)
                lifecycleScope.launch {
                    runCatching { Api.downloads() }
                        .getOrNull()?.firstOrNull { it.bookId == item.bookId }?.taskId
                        ?.let { runCatching { Api.deleteDownload(it) } }
                }
                toast("已删除离线副本")
                load()
            }
            .show()
    }

    private fun openBook(file: File, item: DownloadedBook) {
        val ext = file.extension.lowercase()
        if (ext == "pdf") {
            startActivity(Intent(this, PdfReaderActivity::class.java).apply {
                putExtra(PdfReaderActivity.EXTRA_BOOK_ID, item.bookId)
                putExtra(PdfReaderActivity.EXTRA_BOOK_TITLE, item.title)
                putExtra(PdfReaderActivity.EXTRA_FILE_PATH, file.absolutePath)
            })
            return
        }
        if (LocalBookParser.isSupported(file.name)) {
            startActivity(Intent(this, LocalReaderActivity::class.java).apply {
                putExtra(LocalReaderActivity.EXTRA_BOOK_ID, item.bookId)
                putExtra(LocalReaderActivity.EXTRA_BOOK_TITLE, item.title)
                putExtra(LocalReaderActivity.EXTRA_FILE_PATH, file.absolutePath)
            })
            return
        }
        openFile(file)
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

    private class Adapter(
        val onOpen: (DownloadedBook) -> Unit,
        val onRemove: (DownloadedBook) -> Unit
    ) : RecyclerView.Adapter<Adapter.VH>() {

        private val items = mutableListOf<DownloadedBook>()

        fun submit(list: List<DownloadedBook>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemShelfBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return VH(binding)
        }

        override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class VH(val binding: ItemShelfBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: DownloadedBook) {
                binding.tvTitle.text = item.title
                binding.tvAuthor.text = listOfNotNull(item.author).firstOrNull().orEmpty()
                binding.tvProgress.text = when (item.status) {
                    "RUNNING" -> "下载中…"
                    "FAILED" -> "下载失败，点击重试"
                    else -> listOfNotNull(item.format, formatSize(item.size)).filter { it.isNotBlank() }.joinToString(" · ")
                }
                binding.ivCover.load(Api.absolute(item.coverUrl)) {
                    placeholder(R.drawable.ic_cover_placeholder)
                    error(R.drawable.ic_cover_placeholder)
                }
                binding.tvInitial.visibility =
                    if (item.coverUrl.isNullOrBlank()) View.VISIBLE else View.GONE
                binding.tvInitial.text = item.title.take(1)
                binding.btnContinue.text = when (item.status) {
                    "RUNNING" -> "等待"
                    "FAILED" -> "重试"
                    else -> "打开"
                }
                binding.btnContinue.setOnClickListener { onOpen(item) }
                binding.root.setOnLongClickListener {
                    onRemove(item)
                    true
                }
            }
        }

        private fun formatSize(size: Long): String = when {
            size <= 0 -> ""
            size < 1024 -> "${size}B"
            size < 1024 * 1024 -> "${size / 1024}KB"
            else -> String.format("%.1fMB", size / (1024.0 * 1024.0))
        }
    }
}
