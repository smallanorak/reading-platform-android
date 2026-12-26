package com.reading.platform.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * 本机已下载书籍的本地索引（JSON 文件）。
 * 只记录元数据与落盘文件名；文件是否有效以磁盘存在且非空为准。
 */
object DownloadStore {

    private const val FILE_NAME = "downloads.json"
    private val gson = Gson()
    private val listType = TypeToken.getParameterized(List::class.java, DownloadedBook::class.java).type

    private fun file(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    fun all(ctx: Context): List<DownloadedBook> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            gson.fromJson<List<DownloadedBook>>(f.readText(), listType).orEmpty()
        }.getOrDefault(emptyList())
    }

    fun get(ctx: Context, bookId: String): DownloadedBook? =
        all(ctx).firstOrNull { it.bookId == bookId }

    fun put(ctx: Context, book: DownloadedBook) {
        val list = all(ctx).toMutableList()
        list.removeAll { it.bookId == book.bookId }
        list.add(book)
        file(ctx).writeText(gson.toJson(list))
    }

    fun remove(ctx: Context, bookId: String) {
        val list = all(ctx).filterNot { it.bookId == bookId }
        file(ctx).writeText(gson.toJson(list))
    }

    /** 本地文件已不存在的条目视为失效，剔除后回写 */
    fun pruneMissing(ctx: Context, localFile: (String) -> File?) {
        val kept = all(ctx).filter { entry ->
            localFile(entry.fileName)?.let { it.exists() && it.length() > 0 } ?: false
        }
        if (kept.size != all(ctx).size) {
            file(ctx).writeText(gson.toJson(kept))
        }
    }
}
