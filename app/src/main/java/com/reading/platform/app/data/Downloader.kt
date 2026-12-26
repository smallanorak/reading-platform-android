package com.reading.platform.app.data

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 应用内离线下载。
 *
 * 自己拉流写到应用私有目录（系统 DownloadManager 在明文站点会被拒）。
 * 支持断点续传：中断保留 `.part`，下次带 Range 头续传；服务端不支持续传时重头覆盖。
 */
object Downloader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(10, TimeUnit.MINUTES)
        .build()

    fun dir(ctx: Context): File {
        val base = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir
        val d = File(base, "Books")
        if (!d.exists()) d.mkdirs()
        return d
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

    /** 已存在完整文件直接复用；否则从 .part 断点续传，完成后改名落盘。 */
    suspend fun download(
        ctx: Context,
        url: String,
        fileName: String,
        totalSize: Long = 0,
        onProgress: (Int) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val file = localFile(ctx, fileName)
        if (file.exists() && file.length() > 0) {
            onProgress(100)
            return@withContext file
        }
        val part = partFile(ctx, fileName)
        val existing = if (part.exists()) part.length() else 0L

        val builder = Request.Builder().url(url)
        if (existing > 0) builder.header("Range", "bytes=$existing-")

        client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) throw ApiException(resp.code, "HTTP ${resp.code}")
            val body = resp.body ?: throw ApiException(-1, "响应为空")
            val append = resp.code == 206 && existing > 0
            val bodyLen = body.contentLength()
            val total = when {
                bodyLen > 0 -> if (append) existing + bodyLen else bodyLen
                totalSize > 0 -> totalSize
                else -> -1
            }
            body.byteStream().use { input ->
                (if (append) java.io.FileOutputStream(part, true) else part.outputStream()).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = existing
                    var last = -2
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                        val p = if (total > 0) ((read * 100) / total).toInt() else -1
                        if (p != last) {
                            last = p
                            onProgress(p)
                        }
                    }
                }
            }
            if (part.length() <= 0) {
                part.delete()
                throw ApiException(-1, "下载内容为空")
            }
            if (!part.renameTo(file)) {
                part.copyTo(file, overwrite = true)
                part.delete()
            }
        }
        file
    }

    /** 删除完整文件与残留临时文件 */
    fun clear(ctx: Context, fileName: String) {
        localFile(ctx, fileName).delete()
        partFile(ctx, fileName).delete()
    }
}
