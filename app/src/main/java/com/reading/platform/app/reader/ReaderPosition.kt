package com.reading.platform.app.reader

/**
 * 阅读进度的编码/换算，纯计算、不依赖 Android，方便单测。
 *
 * 约定（与后端 reading_progress.position 一致）：`c{章节号}#o{章内CSS像素偏移}`。
 * 偏移 = 页码 × 页宽，恢复时再除以当前页宽换算回页码，
 * 所以换字号、转屏后页宽变化也能近似落回原来的位置。
 */
object ReaderPosition {

    private val PATTERN = Regex("^c(\\d+)#o(\\d+)$")

    fun format(chapterNo: Int, offsetCss: Int): String =
        "c$chapterNo#o${offsetCss.coerceAtLeast(0)}"

    /**
     * 解析章内偏移；格式不认识或章节号对不上时返回 -1（调用方按第 1 页处理）。
     */
    fun parseOffset(position: String?, chapterNo: Int): Int {
        val text = position?.trim().orEmpty()
        if (text.isEmpty()) return -1
        val match = PATTERN.find(text) ?: return -1
        val chapter = match.groupValues[1].toIntOrNull() ?: return -1
        if (chapter != chapterNo) return -1
        return match.groupValues[2].toIntOrNull() ?: -1
    }

    fun offsetOf(pageIndex: Int, pageWidthCss: Int): Int =
        (pageIndex.coerceAtLeast(0) * pageWidthCss.coerceAtLeast(0))

    /**
     * 偏移换算页码，结果夹在 [0, pageCount-1]，避免页数变少时越界。
     */
    fun pageOf(offsetCss: Int, pageWidthCss: Int, pageCount: Int): Int {
        val pages = pageCount.coerceAtLeast(1)
        if (pageWidthCss <= 0 || offsetCss <= 0) return 0
        val raw = Math.round(offsetCss.toFloat() / pageWidthCss)
        return raw.coerceIn(0, pages - 1)
    }

    /**
     * 阅读百分比：按「已读完章节数 + 当前章内的页进度」折算，比只算章节更贴近真实位置。
     */
    fun percent(chapterNo: Int, pageIndex: Int, pageCount: Int, totalChapters: Int): Double {
        if (totalChapters <= 0) return 0.0
        val pagePortion = if (pageCount > 1) pageIndex.toDouble() / pageCount else 0.0
        val done = (chapterNo - 1).coerceAtLeast(0) + pagePortion
        return (done / totalChapters * 100).coerceIn(0.0, 100.0)
    }
}
