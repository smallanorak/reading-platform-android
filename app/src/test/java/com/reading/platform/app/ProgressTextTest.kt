package com.reading.platform.app

import com.reading.platform.app.ui.ProgressText
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 进度文案口径：书架、继续阅读、详情页共用一套，<1% 不能再被取整成 0%。
 */
class ProgressTextTest {

    @Test
    fun `低于百分之一显示刚开始读`() {
        assertEquals("刚开始读", ProgressText.percent("0.22"))
        assertEquals("刚开始读", ProgressText.percent("0.99"))
    }

    @Test
    fun `百分之一到十之间保留一位小数`() {
        assertEquals("已读 1.0%", ProgressText.percent("1"))
        assertEquals("已读 3.4%", ProgressText.percent("3.4"))
        assertEquals("已读 9.9%", ProgressText.percent("9.9"))
    }

    @Test
    fun `百分之十及以上显示整数`() {
        assertEquals("已读 10%", ProgressText.percent("10"))
        assertEquals("已读 42%", ProgressText.percent("42.35"))
        assertEquals("已读 99%", ProgressText.percent("99.4"))
    }

    @Test
    fun `满一百显示已读完`() {
        assertEquals("已读完", ProgressText.percent("100"))
        assertEquals("已读完", ProgressText.percent("100.00"))
    }

    @Test
    fun `无进度与零进度都显示未开始`() {
        assertEquals("未开始", ProgressText.percent(null))
        assertEquals("未开始", ProgressText.percent("0"))
        assertEquals("未开始", ProgressText.percent(""))
        assertEquals("未开始", ProgressText.percent("abc"))
    }

    @Test
    fun `书架与继续阅读卡片带章节号`() {
        assertEquals("第 1 章 · 刚开始读", ProgressText.chapter("0.22", 1))
        assertEquals("第 4 章 · 已读 42%", ProgressText.chapter("42.35", 4))
        assertEquals("刚开始读", ProgressText.chapter("0.22", 0))
    }

    @Test
    fun `详情页提示保留一位小数`() {
        assertEquals("读到第 1 章 · 0.2%", ProgressText.detail("0.22", 1))
        assertEquals("读到第 3 章 · 42%", ProgressText.detail("42.35", 3))
        assertEquals("读到第 2 章 · 100%", ProgressText.detail("100", 2))
        assertEquals("已读 0%", ProgressText.detail(null, 0))
    }
}
