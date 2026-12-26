package com.reading.platform.app

import com.reading.platform.app.data.DownloadWatchdog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「卡住」的判定口径：30 秒没有新字节才提示，之前不能吓人。
 */
class DownloadWatchdogTest {

    @Test
    fun `刚刚收到数据时不算卡住`() {
        val now = 1_000_000L
        assertFalse(DownloadWatchdog.isStuck(now, now))
        assertFalse(DownloadWatchdog.isStuck(now, now - 29_000))
        assertEquals(0, DownloadWatchdog.waitedSeconds(now, now))
    }

    @Test
    fun `满三十秒开始提示`() {
        val now = 1_000_000L
        assertTrue(DownloadWatchdog.isStuck(now, now - 30_000))
        assertTrue(DownloadWatchdog.isStuck(now, now - 95_000))
        assertEquals(30, DownloadWatchdog.waitedSeconds(now, now - 30_000))
        assertEquals(95, DownloadWatchdog.waitedSeconds(now, now - 95_000))
    }

    @Test
    fun `时钟回拨不产生负数`() {
        assertEquals(0, DownloadWatchdog.waitedSeconds(1_000L, 5_000L))
        assertFalse(DownloadWatchdog.isStuck(1_000L, 5_000L))
    }
}
