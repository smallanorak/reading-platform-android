package com.reading.platform.app.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.StatFs
import androidx.core.app.NotificationCompat
import com.reading.platform.app.BuildConfig
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.DownloadBus
import com.reading.platform.app.data.DownloadCancelled
import com.reading.platform.app.data.DownloadErrors
import com.reading.platform.app.data.DownloadProgress
import com.reading.platform.app.data.DownloadTask
import com.reading.platform.app.data.DownloadedBook
import com.reading.platform.app.data.DownloadStore
import com.reading.platform.app.data.Downloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 前台下载服务：退出页面后继续拉流，通知栏展示进度，断点续传。
 *
 * 启动顺序是硬约束：onStartCommand 里**先** startForeground 再发网络请求。
 * 早期版本把创建任务的请求放在进前台之前，弱网下超过 5 秒就被系统以
 * ForegroundServiceDidNotStartInTimeException 杀掉进程，用户看到的是「点下载 App 就跳走了」。
 */
class DownloadService : Service() {

    private lateinit var scope: CoroutineScope
    private val queue = ConcurrentLinkedQueue<String>()
    @Volatile private var running = false
    @Volatile private var activeBookId: String? = null
    private val cancelled: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    override fun onCreate() {
        super.onCreate()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        createChannel()
        runCatching { Downloader.migrateLegacy(this) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val bookId = intent?.getStringExtra(EXTRA_BOOK_ID).orEmpty()
        if (intent?.action == ACTION_CANCEL) {
            if (bookId.isNotBlank()) cancelDownload(bookId)
            return START_NOT_STICKY
        }
        if (bookId.isBlank()) {
            stopIfIdle()
            return START_NOT_STICKY
        }
        // 先占住前台，再去请求创建下载任务
        startForeground(PREPARE_NOTIFY_ID, preparingNotification())
        cancelled.remove(bookId)
        if (cancelled.contains(bookId) || queue.contains(bookId) || activeBookId == bookId) {
            // 重复点击不重复排队，否则前一次失败后会被后一次覆盖成「下载中 0%」
            if (!running) stopIfIdle()
            return START_NOT_STICKY
        }
        queue.add(bookId)
        if (!running) {
            running = true
            scope.launch { drain() }
        }
        return START_NOT_STICKY
    }

    private suspend fun drain() {
        while (true) {
            val bookId = queue.poll() ?: break
            activeBookId = bookId
            trace("drain begin bookId=" + bookId)
            val r = runCatching { downloadOne(bookId) }
            trace("drain end bookId=" + bookId + " ok=" + r.isSuccess + " err=" + r.exceptionOrNull())
            cancelled.remove(bookId)
            activeBookId = null
        }
        running = false
        cancelled.clear()
        stopIfIdle()
    }

    private fun stopIfIdle() {
        trace("stopIfIdle queue=" + queue.size)
        if (queue.isNotEmpty()) return
        getSystemService(NotificationManager::class.java).cancel(PREPARE_NOTIFY_ID)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun cancelDownload(bookId: String) {
        cancelled.add(bookId)
        queue.remove(bookId)
        Downloader.clearPartByBook(this, bookId)
        DownloadBus.update(
            DownloadProgress(bookId, DownloadBus.get(bookId)?.title.orEmpty(), "FAILED", -1, message = "已取消下载")
        )
        DownloadBus.remove(bookId)
        getSystemService(NotificationManager::class.java).cancel(notifyId(bookId))
        stopIfIdle()
    }

    private suspend fun downloadOne(bookId: String) {
        val titleHint = ""
        val task = try {
            Api.createDownload(bookId)
        } catch (t: Throwable) {
            fail(bookId, titleHint, "无法创建下载任务：" + DownloadErrors.describeCreate(t))
            return
        } ?: run {
            fail(bookId, titleHint, "无法创建下载任务：服务器没有返回任务信息")
            return
        }

        val fileName = "$bookId.${task.format?.lowercase() ?: "epub"}"
        getSystemService(NotificationManager::class.java).cancel(PREPARE_NOTIFY_ID)
        startForeground(notifyId(bookId), progressNotification(task, 0))

        if (cancelled.contains(bookId)) {
            notify(notifyId(bookId), statusNotification(task, Status.CANCELLED))
            DownloadBus.remove(bookId)
            return
        }
        if (Downloader.isDownloaded(this, fileName)) {
            finishLocal(task)
            return
        }
        if (task.totalSize > 0 && !hasEnoughSpace(task.totalSize)) {
            reportFailed(task)
            fail(
                bookId, task.title,
                "存储空间不足：需要 ${formatSize(task.totalSize)}，可用 ${formatSize(availableBytes())}"
            )
            notify(notifyId(bookId), statusNotification(task, Status.FAILED))
            return
        }

        DownloadBus.update(
            DownloadProgress(task.bookId, task.title, "RUNNING", 0, task.taskId,
                fileName, task.format, task.totalSize, task.author, task.coverUrl,
                total = task.totalSize)
        )

        // 服务端下发的是相对路径（/reading/api/files/...），这里必须拼成绝对地址，否则 OkHttp 直接抛参数异常
        val url = Api.absolute(task.url)
        if (url.isNullOrBlank()) {
            reportFailed(task)
            fail(bookId, task.title, "下载地址为空，请联系客服")
            notify(notifyId(bookId), statusNotification(task, Status.FAILED))
            return
        }

        trace("start bookId=$bookId url=$url total=${task.totalSize}")
        val file = try {
            Downloader.download(this, url, fileName, task.totalSize, { !cancelled.contains(bookId) }) { p, read, total ->
                DownloadBus.update(task.progress(p, read, total))
                notify(notifyId(bookId), progressNotification(task, p, read, total))
            }
        } catch (c: DownloadCancelled) {
            Downloader.clearPart(this, fileName)
            reportFailed(task)
            DownloadBus.remove(bookId)
            notify(notifyId(bookId), statusNotification(task, Status.CANCELLED))
            return
        } catch (t: Throwable) {
            trace("throw ${t.javaClass.simpleName}: ${t.message}")
            reportFailed(task)
            fail(bookId, task.title, describe(t))
            notify(notifyId(bookId), statusNotification(task, Status.FAILED, describe(t)))
            return
        }

        DownloadStore.put(this, DownloadedBook(
            bookId = task.bookId, title = task.title, author = task.author,
            coverUrl = task.coverUrl, format = task.format, size = file.length(),
            fileName = fileName, savedAt = System.currentTimeMillis(), status = "DOWNLOADED"
        ))
        runCatching { Api.reportDownload(task.taskId, "DONE", file.length()) }
        trace("done bookId=$bookId size=${file.length()}")
        DownloadBus.update(task.done())
        notify(notifyId(bookId), statusNotification(task, Status.DONE))
    }

    private fun finishLocal(task: DownloadTask) {
        DownloadBus.update(task.done())
        notify(notifyId(task.bookId), statusNotification(task, Status.DONE))
    }

    /** 下载链路留痕：logcat 会被刷掉，排查时直接看 files/dl-trace.txt */
    private fun trace(msg: String) {
        if (!BuildConfig.DEBUG) return
        runCatching {
            java.io.File(filesDir, "dl-trace.txt")
                .appendText("${System.currentTimeMillis()} $msg\n")
        }
    }

    private fun fail(bookId: String, title: String, message: String) {
        trace("fail bookId=$bookId msg=$message")
        val keepTitle = title.ifBlank { DownloadBus.get(bookId)?.title.orEmpty() }
        DownloadBus.update(
            DownloadProgress(bookId, keepTitle, "FAILED", -1, message = message)
        )
    }

    private suspend fun reportFailed(task: DownloadTask) {
        runCatching { Api.reportDownload(task.taskId, "FAILED", null) }
    }

    private fun describe(t: Throwable): String = DownloadErrors.describe(t)

    private fun availableBytes(): Long = runCatching {
        StatFs(Downloader.dir(this).absolutePath).availableBytes
    }.getOrDefault(0L)

    private fun hasEnoughSpace(need: Long): Boolean {
        val available = availableBytes()
        return available <= 0 || available > need * 11 / 10
    }

    private fun formatSize(size: Long): String = when {
        size <= 0 -> "0B"
        size < 1024 -> "${size}B"
        size < 1024 * 1024 -> "${size / 1024}KB"
        else -> String.format("%.1fMB", size / (1024.0 * 1024.0))
    }

    private fun createChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID, "书籍下载", NotificationManager.IMPORTANCE_LOW
        ).apply { description = "离线下载书籍进度通知" }
        mgr.createNotificationChannel(channel)
    }

    private fun preparingNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cover_placeholder)
            .setContentTitle("准备下载")
            .setContentText("正在准备离线文件…")
            .setProgress(100, 0, true)
            .setOngoing(true)
            .build()

    private fun progressNotification(
        task: DownloadTask, progress: Int, received: Long = 0, total: Long = 0
    ): Notification {
        val pct = if (progress >= 0) "$progress%" else ""
        val amount = if (total > 0) " · ${formatSize(received)}/${formatSize(total)}" else ""
        val body = "下载中 $pct$amount".trim()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cover_placeholder)
            .setContentTitle(task.title)
            .setContentText(body)
            .setProgress(100, progress.coerceIn(0, 100), progress < 0)
            .setContentIntent(openIntent(task))
            .setOngoing(true)
            .build()
    }

    private fun statusNotification(task: DownloadTask, status: Status, detail: String? = null): Notification {
        val body = when (status) {
            Status.DONE -> "下载完成，可在离线书架阅读"
            Status.CANCELLED -> "已取消下载"
            Status.FAILED -> detail ?: "下载失败，可重试"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cover_placeholder)
            .setContentTitle(task.title)
            .setContentText(body)
            .setContentIntent(openIntent(task))
            .setAutoCancel(true)
            .build()
    }

    private enum class Status { DONE, FAILED, CANCELLED }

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
        const val ACTION_CANCEL = "com.reading.platform.app.action.CANCEL_DOWNLOAD"
        private const val CHANNEL_ID = "download_channel"
        private const val PREPARE_NOTIFY_ID = 990001

        /** 供界面发起取消，统一走服务动作，避免界面各写一套清理逻辑 */
        fun cancelIntent(ctx: android.content.Context, bookId: String): Intent =
            Intent(ctx, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_BOOK_ID, bookId)
    }
}

/** 下载任务状态小扩展，保持 Service 与总线一致 */
private fun DownloadTask.progress(p: Int, received: Long = 0, total: Long = 0) = DownloadProgress(
    bookId, title, "RUNNING", p, taskId, "", format, totalSize, author, coverUrl,
    received = received, total = if (total > 0) total else totalSize
)

private fun DownloadTask.done() = DownloadProgress(
    bookId, title, "DONE", 100, taskId, "", format, totalSize, author, coverUrl
)

