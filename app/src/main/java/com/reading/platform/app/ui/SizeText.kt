package com.reading.platform.app.ui

/** 下载进度里的容量口径：不足 1KB 显示字节，1MB 以上保留一位小数。 */
object SizeText {

    fun format(size: Long): String = when {
        size <= 0 -> "0B"
        size < 1024 -> "${size}B"
        size < 1024 * 1024 -> "${size / 1024}KB"
        else -> String.format("%.1fMB", size / (1024.0 * 1024.0))
    }
}
