package com.reading.platform.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.BuildConfig
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ReleaseCheck
import com.reading.platform.app.data.Session

/**
 * 版本更新提醒：启动时静默检查，有新版则弹窗；「我的 → 关于」可手动检查。
 * P0 只做提醒 + 跳转下载页/扫码，应用内下载安装闭环列入后续迭代。
 */
object ReleaseNotifier {

    /**
     * @param manual true 为用户主动检查（忽略记录不生效、无更新时给提示）；false 为启动静默检查
     */
    suspend fun check(activity: AppCompatActivity, manual: Boolean) {
        val check = runCatching { Api.checkRelease(BuildConfig.VERSION_CODE) }.getOrNull()
        if (check == null) {
            if (manual) activity.toast("检查更新失败，请稍后再试")
            return
        }
        if (!check.hasUpdate) {
            if (manual) activity.toast("已是最新版本")
            return
        }
        // 启动静默检查：已选择「以后再说」的同版本不再重复弹窗；手动检查不受忽略记录限制
        if (!manual && check.latestVersionCode != null
            && check.latestVersionCode == Session.ignoredReleaseCode()) {
            return
        }
        showDialog(activity, check)
    }

    private fun showDialog(activity: AppCompatActivity, check: ReleaseCheck) {
        val versionLabel = check.latestVersionName?.let { " v$it" }.orEmpty()
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle("发现新版本$versionLabel")
            .setMessage(check.releaseNotes?.takeIf { it.isNotBlank() } ?: "新版本已发布，建议更新后体验。")
            .setCancelable(!check.forceUpdate)
            .setPositiveButton(if (check.forceUpdate) "立即更新" else "去下载") { _, _ ->
                openDownload(activity, check)
            }
        if (!check.forceUpdate) {
            builder.setNegativeButton("以后再说") { _, _ ->
                check.latestVersionCode?.let { Session.setIgnoredReleaseCode(it) }
            }
        }
        builder.show()
    }

    private fun openDownload(context: Context, check: ReleaseCheck) {
        val url = check.downloadUrl?.takeIf { it.isNotBlank() } ?: check.qrUrl
        if (url.isNullOrBlank()) {
            context.toast("下载地址暂不可用")
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            context.toast("未找到可打开下载页的应用")
        }
    }
}
