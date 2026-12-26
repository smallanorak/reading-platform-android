package com.reading.platform.app.ui

import java.util.Locale

/**
 * 阅读进度的统一文案。书架、书城「继续阅读」、详情页共用一套口径，
 * 避免各处自己 `%.0f` 取整把 0.2% 显示成 0%。
 *
 * 口径：
 * - 无进度 / 0        → 未开始
 * - 0 < pct < 1       → 刚开始读
 * - 1 ≤ pct < 10      → 已读 3.4%（保留一位小数）
 * - 10 ≤ pct < 100    → 已读 42%
 * - pct ≥ 100         → 已读完
 */
object ProgressText {

    fun percent(raw: String?): String = percentOf(raw?.toDoubleOrNull())

    fun percentOf(pct: Double?): String {
        if (pct == null || pct.isNaN() || pct <= 0.0) return "未开始"
        if (pct >= 100.0) return "已读完"
        if (pct < 1.0) return "刚开始读"
        return if (pct < 10.0) {
            "已读 " + String.format(Locale.CHINA, "%.1f", pct) + "%"
        } else {
            "已读 " + String.format(Locale.CHINA, "%.0f", pct) + "%"
        }
    }

    /** 书架与「继续阅读」卡片：第 N 章 · 进度 */
    fun chapter(raw: String?, chapterNo: Int?): String {
        val text = percent(raw)
        return if (chapterNo != null && chapterNo > 0) "第 $chapterNo 章 · $text" else text
    }

    /** 详情页提示行：读到第 N 章 · 0.2%，保留小数便于看出刚开读 */
    fun detail(raw: String?, chapterNo: Int?): String {
        val pct = raw?.toDoubleOrNull()
        val pctText = when {
            pct == null || pct.isNaN() || pct <= 0.0 -> "0%"
            pct >= 100.0 -> "100%"
            pct < 10.0 -> String.format(Locale.CHINA, "%.1f%%", pct)
            else -> String.format(Locale.CHINA, "%.0f%%", pct)
        }
        return if (chapterNo != null && chapterNo > 0) "读到第 $chapterNo 章 · $pctText" else "已读 $pctText"
    }
}
