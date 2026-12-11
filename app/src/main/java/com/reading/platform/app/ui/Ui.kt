package com.reading.platform.app.ui

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
 * 游客点击需登录的操作时弹注册框；成功后回调。
 */
fun promptRegister(activity: Activity, scope: CoroutineScope, onSuccess: () -> Unit) {
    val input = inputDialog(activity, "设置昵称", "2-20 个字符，注册后可同步书架与笔记")
    val wrapper = input.tag as FrameLayout
    MaterialAlertDialogBuilder(activity)
        .setTitle("注册读书网")
        .setMessage("当前为游客模式，设置昵称即可完成注册。")
        .setView(wrapper)
        .setNegativeButton("取消", null)
        .setPositiveButton("注册") { _, _ ->
            val nickname = input.text.toString().trim()
            if (nickname.length < 2) {
                activity.toast("昵称至少 2 个字符")
                return@setPositiveButton
            }
            scope.launch {
                try {
                    val data = Api.register(nickname)
                    if (data != null) {
                        Session.saveLogin(data.token, data.userId, data.userType, data.nickname)
                        Session.saveNickname(nickname)
                        activity.toast("注册成功")
                        onSuccess()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { activity.toast(e.message ?: "注册失败") }
                }
            }
        }
        .show()
}

fun AlertDialog.Builder.simpleList(title: String, items: List<String>, onClick: (Int) -> Unit) {
    setTitle(title)
    setItems(items.toTypedArray()) { _, which -> onClick(which) }
    setNegativeButton("关闭", null)
    show()
}