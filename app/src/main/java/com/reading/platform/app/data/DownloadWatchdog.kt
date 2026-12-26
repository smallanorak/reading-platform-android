package com.reading.platform.app.data

/**
 * 下载「是不是卡住了」的判定：只看距上次收到新字节过去了多少秒。
 * 抽成纯函数，界面和通知都按同一口径说话，也方便单测把阈值钉死。
 */
object DownloadWatchdog {

    /** 超过这个秒数没有新字节，就要在界面上如实说「可能不通」。 */
    const val STUCK_SECONDS = 30

    fun waitedSeconds(nowMs: Long, lastByteAtMs: Long): Int {
        if (nowMs <= lastByteAtMs) return 0
        return ((nowMs - lastByteAtMs) / 1000).toInt()
    }

    fun isStuck(nowMs: Long, lastByteAtMs: Long): Boolean =
        waitedSeconds(nowMs, lastByteAtMs) >= STUCK_SECONDS
}
