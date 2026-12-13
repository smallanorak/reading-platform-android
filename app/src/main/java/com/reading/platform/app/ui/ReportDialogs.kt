package com.reading.platform.app.ui

import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import kotlinx.coroutines.launch

/**
 * 举报入口的统一样式：先选理由，再提交；结果只给一句反馈，不阻断阅读。
 */
object ReportDialogs {

    private val REASONS = listOf(
        "色情低俗" to "PORN",
        "广告导流" to "AD",
        "辱骂攻击" to "ABUSE",
        "侵权盗版" to "COPYRIGHT",
        "其他问题" to "OTHER"
    )

    fun reportReview(activity: AppCompatActivity, reviewId: String) {
        pickReason(activity) { reasonType, reason ->
            Api.report("REVIEW", reviewId, reasonType, reason)
        }
    }

    fun reportChapter(activity: AppCompatActivity, storyId: String, chapterNo: Int) {
        pickReason(activity) { reasonType, reason ->
            Api.reportChapter(storyId, chapterNo, reasonType, reason)
        }
    }

    fun reportBook(activity: AppCompatActivity, bookId: String) {
        pickReason(activity) { reasonType, reason ->
            Api.report("BOOK", bookId, reasonType, reason)
        }
    }

    private fun pickReason(
        activity: AppCompatActivity,
        submit: suspend (reasonType: String, reason: String?) -> Unit
    ) {
        MaterialAlertDialogBuilder(activity)
            .setTitle("举报原因")
            .setItems(REASONS.map { it.first }.toTypedArray()) { _, index ->
                val reasonType = REASONS[index].second
                activity.lifecycleScope.launch {
                    try {
                        submit(reasonType, null)
                        Toast.makeText(activity, "已提交，我们会在 24 小时内处理", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "提交失败，请稍后再试", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}