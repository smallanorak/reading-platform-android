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
 * 之前用系统 DownloadManager，在 http 明文站点下会被系统直接拒绝（文件永远为空），
 * 这里改为自己拉流写到应用私有目录，顺便支持进度回调和下载后打开。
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

    fun isDownloaded(ctx: Context, fileName: String): Boolean {
        val f = localFile(ctx, fileName)
        return f.exists() && f.length() > 0
    }

    /**
     * 下载到应用目录，返回落地文件。已存在同名文件时直接复用。
     * [onProgress] 传 -1 表示服务端没给长度。
     */
    suspend fun download(
        ctx: Context,
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val file = localFile(ctx, fileName)
        if (file.exists() && file.length() > 0) {
            onProgress(100)
            return@withContext file
        }
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw ApiException(resp.code, "HTTP ${resp.code}")
            val body = resp.body ?: throw ApiException(-1, "响应为空")
            val total = body.contentLength()
            val tmp = File(file.parentFile, "${file.name}.part")
            body.byteStream().use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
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
            if (tmp.length() <= 0) {
                tmp.delete()
                throw ApiException(-1, "下载内容为空")
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
        file
    }
}