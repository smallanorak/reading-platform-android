package com.reading.platform.app.ui

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun Context.toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

fun androidx.fragment.app.Fragment.toast(message: String) = requireContext().toast(message)

private fun inputDialog(
    context: Context,
    title: String,
    hint: String,
    value: String = "",
    multiline: Boolean = false
): EditText {
    val input = EditText(context).apply {
        this.hint = hint
        setText(value)
        setPadding(48, 32, 48, 32)
        if (multiline) {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
        }
    }
    val wrapper = FrameLayout(context).apply { addView(input) }
    return input.also { it.tag = wrapper }
}

/**
 * 游客点击需登录的操作时弹登录引导；登录成功后由调用方在 onResume 里重试。
 * （原先是「设置昵称即注册」，1.7.1 起账号体系改为手机号+密码，统一走登录页）
 */
fun promptRegister(activity: Activity, scope: CoroutineScope, onSuccess: () -> Unit) {
    MaterialAlertDialogBuilder(activity)
        .setTitle("登录后继续")
        .setMessage("当前为游客模式，登录后可阅读完整章节、同步书架、书签与笔记。")
        .setNegativeButton("取消", null)
        .setPositiveButton("去登录 / 注册") { _, _ ->
            LoginActivity.start(activity)
            onSuccess()
        }
        .show()
}

fun AlertDialog.Builder.simpleList(title: String, items: List<String>, onClick: (Int) -> Unit) {
    setTitle(title)
    setItems(items.toTypedArray()) { _, which -> onClick(which) }
    setNegativeButton("关闭", null)
    show()
}

/**
 * 内容类型角标：位置（频道/分栏）之外的第二层标识，第三层是卡片形态与详情版式。
 */
enum class BadgeKind(val label: String) {
    ORIGIN("原创"),
    UPLOAD("用户上传"),
    NONE("");

    companion object {
        fun of(raw: String?): BadgeKind = when (raw?.trim()?.uppercase()) {
            "ORIGIN" -> ORIGIN
            "UPLOAD" -> UPLOAD
            else -> NONE
        }

        fun ofBook(sourceType: Int?): BadgeKind = if (sourceType == 1) UPLOAD else NONE
    }
}

fun android.widget.TextView.bindBadge(kind: BadgeKind) {
    if (kind == BadgeKind.NONE) {
        visibility = android.view.View.GONE
        return
    }
    visibility = android.view.View.VISIBLE
    text = kind.label
    background = androidx.core.content.ContextCompat.getDrawable(
        context,
        if (kind == BadgeKind.ORIGIN) R.drawable.bg_badge_origin else R.drawable.bg_badge_upload
    )
    setTextColor(
        androidx.core.content.ContextCompat.getColor(
            context,
            if (kind == BadgeKind.ORIGIN) R.color.badge_text else R.color.badge_upload
        )
    )
}

/** 频道/分段切换：选中项实心品牌蓝，其余透明，靠形状与颜色一起给反馈 */
fun bindSegmentTabs(tabs: List<android.widget.TextView>, selected: Int) {
    tabs.forEachIndexed { index, tab ->
        val on = index == selected
        tab.isSelected = on
        tab.background = if (on) {
            androidx.core.content.ContextCompat.getDrawable(tab.context, R.drawable.bg_segment_on)
        } else {
            null
        }
        tab.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                tab.context,
                if (on) R.color.white else R.color.text_secondary
            )
        )
        tab.setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }
}

/**
 * 无封面书籍的占位封面：按书名稳定取深色渐变 + 圆角，保证白字对比度。
 */
fun coverPlaceholder(seed: String, density: Float): android.graphics.drawable.GradientDrawable {
    val palette = arrayOf(
        intArrayOf(0xFF23405E.toInt(), 0xFF4A7196.toInt()),
        intArrayOf(0xFF3E3A52.toInt(), 0xFF6C6288.toInt()),
        intArrayOf(0xFF2F4A3E.toInt(), 0xFF527A62.toInt()),
        intArrayOf(0xFF53372C.toInt(), 0xFF8A5E44.toInt()),
        intArrayOf(0xFF3D4A55.toInt(), 0xFF647C88.toInt()),
        intArrayOf(0xFF4B2F3E.toInt(), 0xFF7D5069.toInt())
    )
    val hash = seed.hashCode().let { if (it == Int.MIN_VALUE) 0 else Math.abs(it) }
    val pair = palette[hash % palette.size]
    return android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, pair
    ).apply { cornerRadius = 8 * density }
}