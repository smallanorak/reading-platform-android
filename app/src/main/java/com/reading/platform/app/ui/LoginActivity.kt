package com.reading.platform.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.AuthData
import com.reading.platform.app.data.Session
import kotlinx.coroutines.launch

/**
 * 手机号 + 密码的登录 / 注册页。
 *
 * 注册与登录都会把本机游客的书架、进度、书签、笔记并入账号（后端按 deviceId 合并），
 * 所以用户从游客切到正式账号不会丢数据。
 */
class LoginActivity : AppCompatActivity() {

    companion object {
        private const val MODE_LOGIN = 0
        private const val MODE_REGISTER = 1

        fun start(context: Context) {
            context.startActivity(Intent(context, LoginActivity::class.java))
        }
    }

    private var mode = MODE_LOGIN
    private lateinit var tabLogin: TextView
    private lateinit var tabRegister: TextView
    private lateinit var etPhone: EditText
    private lateinit var etPassword: EditText
    private lateinit var etNickname: EditText
    private lateinit var btnSubmit: Button
    private lateinit var tvHint: TextView

    private val density by lazy { resources.displayMetrics.density }

    private fun dp(v: Int) = (v * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "登录读书网"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val headline = TextView(this).apply {
            text = "读书网账号"
            textSize = 22f
            setTextColor(0xFF1F2328.toInt())
            setPadding(0, dp(8), 0, dp(4))
        }
        val sub = TextView(this).apply {
            text = "登录后可同步书架、阅读进度、书签与笔记"
            textSize = 13f
            setTextColor(0xFF6B7280.toInt())
            setPadding(0, 0, 0, dp(16))
        }
        root.addView(headline)
        root.addView(sub)

        // 登录 / 注册 切换
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabLogin = tabView("登录", MODE_LOGIN)
        tabRegister = tabView("注册", MODE_REGISTER)
        tabs.addView(tabLogin, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(8) })
        tabs.addView(tabRegister, LinearLayout.LayoutParams(0, dp(40), 1f))
        root.addView(tabs)

        etPhone = input("手机号", InputType.TYPE_CLASS_PHONE)
        etPassword = input("密码（8-20 位，含字母和数字）", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        etNickname = input("昵称（选填）", InputType.TYPE_CLASS_TEXT)
        root.addView(etPhone)
        root.addView(etPassword)
        root.addView(etNickname)

        btnSubmit = Button(this).apply {
            text = "登录"
            setBackgroundColor(0xFF1E5AA8.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
        }
        root.addView(btnSubmit, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
            topMargin = dp(16)
        })

        tvHint = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(14), 0, 0)
        }
        root.addView(tvHint)

        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        tabLogin.setOnClickListener { switchMode(MODE_LOGIN) }
        tabRegister.setOnClickListener { switchMode(MODE_REGISTER) }
        btnSubmit.setOnClickListener { submit() }
        switchMode(MODE_LOGIN)
    }

    private fun tabView(text: String, target: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        gravity = Gravity.CENTER
        setOnClickListener { switchMode(target) }
    }

    private fun switchMode(target: Int) {
        mode = target
        val active = 0xFF1E5AA8.toInt()
        val idle = 0xFF6B7280.toInt()
        listOf(tabLogin to MODE_LOGIN, tabRegister to MODE_REGISTER).forEach { (view, m) ->
            val selected = m == mode
            view.setTextColor(if (selected) active else idle)
            view.background = GradientDrawable().apply {
                setColor(if (selected) 0xFFE8F0FE.toInt() else 0x00000000)
                cornerRadius = dp(8).toFloat()
            }
        }
        etNickname.visibility = if (mode == MODE_REGISTER) View.VISIBLE else View.GONE
        btnSubmit.text = if (mode == MODE_REGISTER) "注册并登录" else "登录"
        tvHint.text = if (mode == MODE_REGISTER) {
            "注册后本机游客书架的书籍、进度和笔记会自动并入账号"
        } else {
            "忘记密码请联系管理员重置；密码连续输错 5 次会锁定 15 分钟"
        }
    }

    private fun input(hintText: String, inputType: Int): EditText = EditText(this).apply {
        hint = hintText
        this.inputType = inputType
        textSize = 15f
        setSingleLine(true)
        setPadding(dp(14), dp(14), dp(14), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
        background = GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), 0xFFE5E7EB.toInt())
        }
    }

    private fun submit() {
        val phone = etPhone.text?.toString()?.trim().orEmpty()
        val password = etPassword.text?.toString().orEmpty()
        if (!phone.matches(Regex("^1[3-9]\\d{9}$"))) {
            toast("请输入正确的手机号")
            return
        }
        if (password.length < 8) {
            toast("密码至少 8 位")
            return
        }
        if (!password.any { it.isLetter() } || !password.any { it.isDigit() }) {
            toast("密码需同时包含字母和数字")
            return
        }
        btnSubmit.isEnabled = false
        lifecycleScope.launch {
            try {
                val data: AuthData? = if (mode == MODE_REGISTER) {
                    Api.registerByPhone(phone, password, etNickname.text?.toString()?.trim().orEmpty())
                } else {
                    Api.loginByPhone(phone, password)
                }
                if (data == null) {
                    toast("操作失败，请稍后重试")
                    return@launch
                }
                Session.saveLogin(data.token, data.userId, data.userType, data.nickname)
                toast(if (mode == MODE_REGISTER) "注册成功" else "登录成功")
                setResult(Activity.RESULT_OK)
                finish()
            } catch (e: Exception) {
                toast(e.message ?: "操作失败")
            } finally {
                btnSubmit.isEnabled = true
            }
        }
    }
}