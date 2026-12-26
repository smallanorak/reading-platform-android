package com.reading.platform.app

import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.DownloadCancelled
import com.reading.platform.app.data.DownloadErrors
import com.reading.platform.app.ui.SizeText
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 下载失败口径与容量口径：界面只允许出现这三类说法，不允许把 SSL/TLS 原文抛给用户。
 */
class DownloadErrorsTest {

    @Test
    fun `断网与连不上是两句不同的话`() {
        assertEquals("网络不可用，请检查网络后重试", DownloadErrors.describe(UnknownHostException("www.nohub.site")))
        assertEquals("连不上服务器，请检查网络后重试", DownloadErrors.describe(ConnectException("refused")))
    }

    @Test
    fun `超时与中断都提示已保留断点`() {
        assertEquals("网络超时，已保留断点，可重试继续", DownloadErrors.describe(SocketTimeoutException("timeout")))
        assertEquals("网络中断，已保留断点，可重试继续", DownloadErrors.describe(IOException("broken pipe")))
    }

    @Test
    fun `登录失效与不支持下载按业务码区分`() {
        assertEquals("登录已失效，请重新登录后再下载", DownloadErrors.describe(ApiException(401, "unauthorized")))
        assertEquals("登录已失效，请重新登录后再下载", DownloadErrors.describe(ApiException(403, "forbidden")))
        assertEquals("这本书暂不支持下载", DownloadErrors.describe(ApiException(404, "not found")))
    }

    @Test
    fun `服务端异常带上业务码`() {
        assertEquals("服务器异常（500），请稍后重试", DownloadErrors.describe(ApiException(500, "boom")))
    }

    @Test
    fun `分段重试失败给出已下载量而不是空话`() {
        val e = ApiException(-1, "网络断续，连续 4 次没取到数据，已下载 1792KB")
        assertEquals("网络断续，连续 4 次没取到数据，已下载 1792KB", DownloadErrors.describe(e))
    }

    @Test
    fun `取消与未知异常兜底`() {
        assertEquals("已取消下载", DownloadErrors.describe(DownloadCancelled()))
        assertEquals("下载失败，请重试", DownloadErrors.describe(RuntimeException("  ")))
    }

    @Test
    fun `还没开始下载时不提保留断点`() {
        assertEquals("连服务器超时，请稍后重试", DownloadErrors.describeCreate(SocketTimeoutException("timeout")))
        assertEquals("网络中断，请检查网络后重试", DownloadErrors.describeCreate(IOException("broken pipe")))
        assertEquals("网络不可用，请检查网络后重试", DownloadErrors.describeCreate(UnknownHostException("host")))
        assertEquals("创建下载任务失败，请重试", DownloadErrors.describeCreate(RuntimeException(" ")))
    }

    @Test
    fun `容量口径从字节到兆`() {
        assertEquals("0B", SizeText.format(0))
        assertEquals("0B", SizeText.format(-1))
        assertEquals("512B", SizeText.format(512))
        assertEquals("5KB", SizeText.format(5_296))
        assertEquals("172KB", SizeText.format(176_761))
        assertEquals("1.6MB", SizeText.format(1_630_835))
        assertEquals("7.0MB", SizeText.format(7_328_264))
    }
}
