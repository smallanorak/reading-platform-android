package com.reading.platform.app.data

import android.content.Context
import com.reading.platform.app.BuildConfig
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 应用内离线下载。
 *
 * 自己拉流写到应用私有目录（系统 DownloadManager 要求明文/权限更复杂，这里不依赖它）。
 * 支持断点续传：中断保留 `.part`，下次带 Range 头续传；服务端不支持续传时重头覆盖。
 */
object Downloader {

    /** 下载链路留痕，和 Service 共用同一个文件，排查用 */
    fun dtrace(ctx: Context, msg: String) {
        if (!BuildConfig.DEBUG) return
        runCatching {
            java.io.File(ctx.filesDir, "dl-trace.txt").appendText("${System.currentTimeMillis()} dl: $msg\n")
        }
    }

    /**
     * 下载目录固定在应用内部存储：外部存储（/sdcard）走 FUSE，实测会卡住写入导致进度永远 0%，
     * 内部存储无需权限也不需要用户授权存储权限，卸载应用即清理，正好符合「离线缓存」的语义。
     */
    fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "Books")
        if (!d.exists()) d.mkdirs()
        return d
    }

    /** 旧版本把书下到外部存储，启动时把残留文件搬到内部目录，避免用户已下载的书“消失” */
    fun migrateLegacy(ctx: Context) {
        val legacy = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
        val old = File(legacy, "Books")
        if (!old.isDirectory) return
        val target = dir(ctx)
        runCatching {
            old.listFiles()?.forEach { f ->
                val to = File(target, f.name)
                if (to.exists()) f.delete() else if (!f.renameTo(to)) {
                    runCatching { f.copyTo(to, overwrite = true); f.delete() }
                }
            }
        }
    }

    fun localFile(ctx: Context, fileName: String): File {
        val safe = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return File(dir(ctx), safe)
    }

    fun partFile(ctx: Context, fileName: String): File {
        val safe = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return File(dir(ctx), "$safe.part")
    }

    fun isDownloaded(ctx: Context, fileName: String): Boolean {
        val f = localFile(ctx, fileName)
        return f.exists() && f.length() > 0
    }

    /**
     * 分块下载：每次只请求 64KB 一段，单独连接、单独超时、失败重试。
     *
     * 之前整篇一次拉流，在部分移动网络下会出现「响应头到了、body 一个字节都读不到」的假死，
     * socket 超时也不触发，界面就永远停在 0%。分段后每块都有明确超时与重试，进度也可预期。
     */
    suspend fun download(
        ctx: Context,
        url: String,
        fileName: String,
        totalSize: Long = 0,
        shouldContinue: () -> Boolean = { true },
        onProgress: (Int, Long, Long) -> Unit = { _, _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        dtrace(ctx, "enter download file=$fileName totalSize=$totalSize")
        val file = localFile(ctx, fileName)
        if (file.exists() && file.length() > 0) {
            onProgress(100, file.length(), file.length())
            return@withContext file
        }
        val part = partFile(ctx, fileName)
        var total = if (totalSize > 0) totalSize else 0L

        java.io.RandomAccessFile(part, "rw").use { raf ->
            // 上一轮残留的 .part 继续用；越过 EOF 的空洞不可能出现，长度即已下载量
            var pos = raf.length().coerceAtMost(if (total > 0) total else Long.MAX_VALUE)
            raf.setLength(pos)
            dtrace(ctx, "resume from pos=$pos")

            while (total <= 0 || pos < total) {
                if (!shouldContinue()) throw DownloadCancelled()
                val end = if (total > 0) (pos + CHUNK - 1).coerceAtMost(total - 1) else pos + CHUNK - 1
                var attempt = 0
                while (true) {
                    if (!shouldContinue()) throw DownloadCancelled()
                    // 注意：HttpURLConnection 的阻塞读不响应协程取消，超时必须靠外部线程 + disconnect 打断
                    val got = runChunkWithTimeout(ctx, url, pos, end, raf)
                    if (got != null) {
                        if (got.first == 200) {
                            // 服务端不支持分段：回到一次性整篇下载
                            dtrace(ctx, "server without range support, fallback")
                            raf.setLength(0)
                            return@withContext downloadWhole(ctx, url, fileName, part, file, shouldContinue, onProgress)
                        }
                        if (total <= 0 && got.second > 0) total = got.second
                        val want = (end - pos + 1).let { if (total > 0) it.coerceAtMost(total - pos) else it }
                        if (got.third >= want) break
                    }
                    attempt++
                    dtrace(ctx, "chunk fail pos=$pos end=$end attempt=$attempt got=${got?.third}")
                    if (attempt >= CHUNK_RETRY) {
                        // 已经收到的部分保留，用户点重试能接着下
                        throw ApiException(-1, "网络断续，连续 $CHUNK_RETRY 次没取到数据，已下载 ${pos / 1024}KB")
                    }
                    delay(500L * attempt)
                }
                pos += (end - pos + 1)
                if (total > 0) {
                    pos = pos.coerceAtMost(total)
                    onProgress(((pos * 100) / total).toInt(), pos, total)
                } else {
                    onProgress(-1, pos, 0)
                }
                if (total > 0 && pos >= total) break
                if (total <= 0) break // 无总长时只取一块，后面走整体下载
            }
        }
        dtrace(ctx, "stream end partLen=${part.length()}")
        if (part.length() <= 0) {
            part.delete()
            throw ApiException(-1, "下载内容为空")
        }
        if (!part.renameTo(file)) {
            part.copyTo(file, overwrite = true)
            part.delete()
        }
        file
    }

    /** 当前在跑的连接，超时/取消时用来强行断开，打断阻塞读 */
    @Volatile private var activeConn: java.net.HttpURLConnection? = null

    /**
     * 在独立线程里取一段，超过 [CHUNK_TIMEOUT_MS] 就 disconnect 掉连接并判失败。
     * 这是唯一能可靠打断 HttpURLConnection 阻塞读的办法（socket 读超时在部分链路不生效）。
     */
    private fun runChunkWithTimeout(
        ctx: Context, url: String, start: Long, end: Long, raf: java.io.RandomAccessFile
    ): Triple<Int, Long, Long>? {
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
        val fut = exec.submit(java.util.concurrent.Callable { fetchChunk(ctx, url, start, end, raf) })
        return try {
            fut.get(CHUNK_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (te: java.util.concurrent.TimeoutException) {
            dtrace(ctx, "chunk timeout pos=$start")
            runCatching { activeConn?.disconnect() }
            fut.cancel(true)
            null
        } catch (e: Exception) {
            dtrace(ctx, "chunk error ${e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName}: ${e.cause?.message ?: e.message}")
            null
        } finally {
            exec.shutdownNow()
        }
    }

    /** 取一段 [start, end] 写进 .part 的对应位置；返回 (HTTP 码, 总长, 实际写入字节) */
    private fun fetchChunk(ctx: Context, url: String, start: Long, end: Long, raf: java.io.RandomAccessFile): Triple<Int, Long, Long> {
        val conn = openConn(url, "bytes=$start-$end")
        activeConn = conn
        try {
            val code = conn.responseCode
            val bodyLen = conn.contentLengthLong
            val total = when {
                code == 206 -> parseTotal(conn.getHeaderField("Content-Range"))
                bodyLen > 0 -> bodyLen
                else -> -1L
            }
            if (code !in 200..299) throw ApiException(code, "HTTP $code")
            var acc = 0L
            val input = conn.inputStream
            input.use { ins ->
                raf.seek(start)
                val buf = ByteArray(32 * 1024)
                val want = end - start + 1
                while (acc < want) {
                    val n = ins.read(buf)
                    if (n <= 0) break
                    val w = if (acc + n > want) (want - acc).toInt() else n
                    raf.write(buf, 0, w)
                    acc += w
                }
            }
            return Triple(code, total, acc)
        } finally {
            activeConn = null
            runCatching { conn.disconnect() }
        }
    }

    /** 服务端不支持 Range 时的退路：一次性整篇拉流 */
    private suspend fun downloadWhole(
        ctx: Context, url: String, fileName: String, part: File, file: File,
        shouldContinue: () -> Boolean, onProgress: (Int, Long, Long) -> Unit
    ): File {
        val conn = openConn(url, null)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw ApiException(code, "HTTP $code")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    while (true) {
                        if (!shouldContinue()) {
                            out.flush()
                            throw DownloadCancelled()
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) onProgress(((read * 100) / total).toInt(), read, total)
                    }
                }
            }
        } finally {
            runCatching { conn.disconnect() }
        }
        if (part.length() <= 0) {
            part.delete()
            throw ApiException(-1, "下载内容为空")
        }
        if (!part.renameTo(file)) {
            part.copyTo(file, overwrite = true)
            part.delete()
        }
        return file
    }

    private fun openConn(url: String, range: String?): java.net.HttpURLConnection =
        (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 15_000
            // 单块读取上限由 withTimeoutOrNull 兜住，这里再给 socket 一层保险
            readTimeout = 15_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Connection", "close")
            if (range != null) setRequestProperty("Range", range)
        }

    private fun parseTotal(contentRange: String?): Long {
        // bytes 0-65535/7328264
        val total = contentRange?.substringAfterLast('/')?.trim()
        return total?.toLongOrNull() ?: -1L
    }

    /** 删除完整文件与残留临时文件 */
    fun clear(ctx: Context, fileName: String) {
        localFile(ctx, fileName).delete()
        partFile(ctx, fileName).delete()
    }

    /** 只清临时文件，保留已下载的完整副本（取消下载时用） */
    fun clearPart(ctx: Context, fileName: String) {
        partFile(ctx, fileName).delete()
    }

    /** 按书号清掉所有残留 .part（取消时格式可能还没确定，只能按前缀找） */
    fun clearPartByBook(ctx: Context, bookId: String) {
        dir(ctx).listFiles()?.forEach { f ->
            if (f.name.startsWith("$bookId.") && f.name.endsWith(".part")) f.delete()
        }
    }
}

/** 用户主动取消下载：与网络失败区分开，不当作错误上报 */
class DownloadCancelled : Exception("已取消下载")

/** 分段大小：单段越小，弱网下越容易一段段啃下来 */
private const val CHUNK = 64 * 1024L
/** 单段最长等待，超时就判这一段失败并重试 */
private const val CHUNK_TIMEOUT_MS = 15_000L
/** 单段最多重试次数 */
private const val CHUNK_RETRY = 4

