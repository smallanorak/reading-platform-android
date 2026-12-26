package com.reading.platform.app.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.DownloadBus
import com.reading.platform.app.data.DownloadProgress
import com.reading.platform.app.data.DownloadTask
import com.reading.platform.app.data.DownloadedBook
import com.reading.platform.app.data.DownloadStore
import com.reading.platform.app.data.Downloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 前台下载服务：退出页面后继续拉流，通知栏展示进度，断点续传。
 * 单任务队列串行执行；无任务时自动停止。
 */
class DownloadService : Service() {

    private lateinit var scope: CoroutineScope
    private val queue = ConcurrentLinkedQueue<String>()
    @Volatile private var running = false

    override fun onCreate() {
        super.onCreate()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val bookId = intent?.getStringExtra(EXTRA_BOOK_ID)
        if (bookId.isNullOrBlank()) return START_NOT_STICKY
        queue.add(bookId)
        if (!running) {
            running = true
            scope.launch { drain() }
        }
        return START_NOT_STICKY
    }

    private suspend fun drain() {
        while (queue.isNotEmpty()) {
            val bookId = queue.poll() ?: break
            runCatching { downloadOne(bookId) }
        }
        running = false
        stopSelf()
    }

    private suspend fun downloadOne(bookId: String) {
        val task = Api.createDownload(bookId) ?: return
        val fileName = "$bookId.${task.format?.lowercase() ?: "epub"}"
        startForeground(notifyId(bookId), progressNotification(task, 0))
        if (Downloader.isDownloaded(this, fileName)) {
            finishLocal(task)
            return
        }

        DownloadBus.update(
            DownloadProgress(task.bookId, task.title, "RUNNING", 0, task.taskId,
                fileName, task.format, task.totalSize, task.author, task.coverUrl)
        )
        startForeground(notifyId(bookId), progressNotification(task, 0))

        val file = runCatching {
            Downloader.download(this, requireUrl(task), fileName, task.totalSize) { p ->
                DownloadBus.update(task.progress(p))
                notify(notifyId(bookId), progressNotification(task, p))
            }
        }.getOrElse {
            runCatching { Api.reportDownload(task.taskId, "FAILED", null) }
            DownloadBus.update(task.failed())
            notify(notifyId(bookId), statusNotification(task, false))
            return
        }

        DownloadStore.put(this, DownloadedBook(
            bookId = task.bookId, title = task.title, author = task.author,
            coverUrl = task.coverUrl, format = task.format, size = file.length(),
            fileName = fileName, savedAt = System.currentTimeMillis(), status = "DOWNLOADED"
        ))
        runCatching { Api.reportDownload(task.taskId, "DONE", file.length()) }
        DownloadBus.update(task.done())
        notify(notifyId(bookId), statusNotification(task, true))
    }

    private fun finishLocal(task: DownloadTask) {
        DownloadBus.update(task.done())
        notify(notifyId(task.bookId), statusNotification(task, true))
    }

    private fun requireUrl(task: DownloadTask): String =
        task.url ?: throw IllegalStateException("下载地址为空")

    private fun createChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID, "书籍下载", NotificationManager.IMPORTANCE_LOW
        ).apply { description = "离线下载书籍进度通知" }
        mgr.createNotificationChannel(channel)
    }

    private fun progressNotification(task: DownloadTask, progress: Int): Notification {
        val open = openIntent(task)
        val body = if (progress >= 0) "下载中 $progress%" else "下载中"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cover_placeholder)
            .setContentTitle(task.title)
            .setContentText(body)
            .setProgress(100, progress.coerceIn(0, 100), progress < 0)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun statusNotification(task: DownloadTask, ok: Boolean): Notification {
        val body = if (ok) "下载完成，可在离线书架阅读" else "下载失败，可重试"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cover_placeholder)
            .setContentTitle(task.title)
            .setContentText(body)
            .setContentIntent(openIntent(task))
            .setAutoCancel(true)
            .build()
    }

    private fun openIntent(task: DownloadTask): PendingIntent {
        val intent = Intent(this, BookDetailActivity::class.java).apply {
            putExtra(BookDetailActivity.EXTRA_ID, task.bookId)
            putExtra(BookDetailActivity.EXTRA_TITLE, task.title)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(this, task.bookId.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun notify(id: Int, notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    private fun notifyId(bookId: String): Int = bookId.hashCode() and 0x7FFFFFFF

    companion object {
        const val EXTRA_BOOK_ID = "book_id"
        private const val CHANNEL_ID = "download_channel"
    }
}

/** 下载任务状态小扩展，保持 Service 与总线一致 */
private fun DownloadTask.progress(p: Int) = DownloadProgress(
    bookId, title, "RUNNING", p, taskId, "", format, totalSize, author, coverUrl
)

private fun DownloadTask.done() = DownloadProgress(
    bookId, title, "DONE", 100, taskId, "", format, totalSize, author, coverUrl
)

private fun DownloadTask.failed() = DownloadProgress(
    bookId, title, "FAILED", -1, taskId, "", format, totalSize, author, coverUrl
)
