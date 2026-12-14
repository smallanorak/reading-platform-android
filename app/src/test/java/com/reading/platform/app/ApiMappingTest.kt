package com.reading.platform.app

import com.google.gson.Gson
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.Chapter
import com.reading.platform.app.data.Envelope
import com.reading.platform.app.data.PageData
import com.reading.platform.app.data.ShelfItem
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯 JVM 单测：地址补全与后端 JSON 字段映射。
 */
class ApiMappingTest {

    private val gson = Gson()

    @Test
    fun relativeCoverUrlBecomesAbsolute() {
        assertEquals(
            "https://www.nohub.site/reading/api/files/cover/1.jpg",
            Api.absolute("/reading/api/files/cover/1.jpg")
        )
    }

    @Test
    fun absoluteUrlIsKept() {
        assertEquals("https://cdn.example.com/a.png", Api.absolute("https://cdn.example.com/a.png"))
    }

    @Test
    fun blankUrlBecomesNull() {
        assertNull(Api.absolute(null))
        assertNull(Api.absolute(""))
    }

    @Test
    fun envelopeAndBookListParse() {
        val json = """
            {"code":0,"message":"ok","data":{"list":[
              {"id":"101","title":"长夜","author":"阿来","coverUrl":"/reading/api/files/c.jpg",
               "categoryId":"1","categoryName":"文学","format":"EPUB","wordCount":120000,
               "chapterCount":32,"readCount":7}
            ],"total":1,"page":1,"size":20,"hasMore":false},"traceId":"t-1"}
        """.trimIndent()
        val type = TypeToken.getParameterized(Envelope::class.java,
            TypeToken.getParameterized(PageData::class.java, BookItem::class.java).type).type
        val env: Envelope<PageData<BookItem>> = gson.fromJson(json, type)
        assertEquals(0, env.code)
        val page = env.data!!
        val book = page.list.first()
        assertEquals("101", book.id)
        assertEquals("文学", book.categoryName)
        assertEquals(32, book.chapterCount)
        assertTrue(!page.hasMore)
    }

    @Test
    fun chapterListAndShelfParse() {
        val chapters = gson.fromJson(
            """[{"chapterNo":1,"title":"第一章","charCount":1200,"locked":false},
                {"chapterNo":2,"title":"第二章","charCount":900,"locked":true}]""",
            TypeToken.getParameterized(List::class.java, Chapter::class.java).type
        ) as List<Chapter>
        assertEquals(2, chapters.size)
        assertTrue(chapters[1].locked)

        val shelf = gson.fromJson(
            """{"shelfId":"9","bookId":"101","title":"长夜","author":"阿来",
                "chapterCount":32,"lastChapterNo":3,"progressPct":12.5,"lastReadAt":"2026-12-12T10:00:00"}""",
            ShelfItem::class.java
        )
        assertEquals("12.5", shelf.progressPct)
        assertEquals(3, shelf.lastChapterNo)
    }
}