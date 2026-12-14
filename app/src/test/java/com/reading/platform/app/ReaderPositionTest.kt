package com.reading.platform.app

import com.reading.platform.app.reader.ReaderPosition
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 阅读进度编码/换算：第 12 章第 3 页（页宽 360 CSS px）存成 c12#o720，回来还是第 3 页。
 */
class ReaderPositionTest {

    @Test
    fun formatAndParseRoundTrip() {
        val position = ReaderPosition.format(12, 720)
        assertEquals("c12#o720", position)
        assertEquals(720, ReaderPosition.parseOffset(position, 12))
    }

    @Test
    fun parseRejectsOtherChapterOrBadFormat() {
        // 章节号对不上（比如换书或章节被重排）就当作没有章内进度
        assertEquals(-1, ReaderPosition.parseOffset("c13#o720", 12))
        assertEquals(-1, ReaderPosition.parseOffset(null, 12))
        assertEquals(-1, ReaderPosition.parseOffset("", 12))
        assertEquals(-1, ReaderPosition.parseOffset("12-720", 12))
        assertEquals(-1, ReaderPosition.parseOffset("c12#p37", 12))
        // 章节开头是合法的 0
        assertEquals(0, ReaderPosition.parseOffset("c12#o0", 12))
    }

    @Test
    fun pageComesBackFromOffset() {
        val offset = ReaderPosition.offsetOf(pageIndex = 3, pageWidthCss = 360)
        assertEquals(1080, offset)
        assertEquals(3, ReaderPosition.pageOf(offset, 360, 20))
    }

    @Test
    fun pageIsClampedAfterFontOrScreenChange() {
        // 换字号后一章只剩 5 页，原来第 9 页的偏移不能把页码顶出界
        assertEquals(4, ReaderPosition.pageOf(9 * 300, 300, 5))
        // 转屏后页宽变大，同一个偏移换算成更小的页码（2700/600=4.5，四舍五入到第 5 页），仍在界内
        assertEquals(5, ReaderPosition.pageOf(9 * 300, 600, 20))
        assertEquals(0, ReaderPosition.pageOf(0, 360, 20))
        assertEquals(0, ReaderPosition.pageOf(500, 0, 20))
    }

    @Test
    fun percentCountsPageProgressInsideChapter() {
        assertEquals(0.0, ReaderPosition.percent(1, 0, 10, 10), 0.001)
        assertEquals(10.0, ReaderPosition.percent(2, 0, 1, 10), 0.001)
        assertEquals(5.0, ReaderPosition.percent(1, 5, 10, 10), 0.001)
        // 最后一章最后一页的页首是 99%，读完才算 100%
        assertEquals(99.0, ReaderPosition.percent(10, 9, 10, 10), 0.001)
        assertEquals(0.0, ReaderPosition.percent(3, 2, 10, 0), 0.001)
    }
}
