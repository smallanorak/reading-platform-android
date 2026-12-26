package com.reading.platform.app.data

import com.reading.platform.app.data.ApiException
import com.reading.platform.app.data.DownloadCancelled
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 下载失败的对外说法：一律翻成人能看懂的一句话，别把 SSL/TLS 原样甩给用户。
 * 抽成纯函数，方便单测锁定口径。
 */
object DownloadErrors {

    fun describe(t: Throwable): String = when (t) {
        is DownloadCancelled -> "已取消下载"
        is UnknownHostException -> "网络不可用，请检查网络后重试"
        is SocketTimeoutException -> "网络超时，已保留断点，可重试继续"
        is ConnectException -> "连不上服务器，请检查网络后重试"
        is ApiException -> when {
            t.code == 401 || t.code == 403 -> "登录已失效，请重新登录后再下载"
            t.code == 404 -> "这本书暂不支持下载"
            t.code > 0 -> "服务器异常（${t.code}），请稍后重试"
            else -> t.message ?: "下载失败，请重试"
        }
        is IOException -> "网络中断，已保留断点，可重试继续"
        else -> t.message?.takeIf { it.isNotBlank() } ?: "下载失败，请重试"
    }

    /**
     * 还没开始下载就失败（创建任务这一跳）：此时没有断点可保留，不能照搬 describe 的措辞。
     */
    fun describeCreate(t: Throwable): String = when (t) {
        is DownloadCancelled -> "已取消下载"
        is UnknownHostException -> "网络不可用，请检查网络后重试"
        is SocketTimeoutException -> "连服务器超时，请稍后重试"
        is ConnectException -> "连不上服务器，请检查网络后重试"
        is ApiException -> when {
            t.code == 401 || t.code == 403 -> "登录已失效，请重新登录后再下载"
            t.code == 404 -> "这本书暂不支持下载"
            t.code > 0 -> "服务器异常（${t.code}），请稍后重试"
            else -> t.message ?: "创建下载任务失败，请重试"
        }
        is IOException -> "网络中断，请检查网络后重试"
        else -> t.message?.takeIf { it.isNotBlank() } ?: "创建下载任务失败，请重试"
    }
}
