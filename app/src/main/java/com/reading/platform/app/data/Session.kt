package com.reading.platform.app.data

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

/**
 * 本地会话：token、游客/注册身份、设备标识、阅读偏好。
 */
object Session {

    private const val PREF = "reading_session"
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (deviceId().isNullOrBlank()) {
            val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            val id = (androidId ?: "").ifBlank { "unknown-device" }
            sp.edit().putString(KEY_DEVICE, "dev-$id".take(64)).apply()
        }
    }

    fun token(): String? = sp.getString(KEY_TOKEN, null)
    fun userId(): String? = sp.getString(KEY_USER_ID, null)
    fun userType(): String = sp.getString(KEY_USER_TYPE, "GUEST") ?: "GUEST"
    fun nickname(): String = sp.getString(KEY_NICKNAME, "") ?: ""

    fun deviceId(): String? = sp.getString(KEY_DEVICE, null)

    fun isGuest(): Boolean = userType() != "USER"

    fun saveLogin(token: String, userId: String?, userType: String?, nickname: String?) {
        sp.edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USER_TYPE, userType ?: "GUEST")
            .putString(KEY_NICKNAME, nickname ?: "")
            .apply()
    }

    fun saveNickname(nickname: String) {
        sp.edit().putString(KEY_NICKNAME, nickname).putString(KEY_USER_TYPE, "USER").apply()
    }

    fun clearToken() {
        sp.edit().remove(KEY_TOKEN).remove(KEY_USER_ID).remove(KEY_USER_TYPE).remove(KEY_NICKNAME).apply()
    }

    // ---- 阅读偏好 ----
    fun fontSize(): Int = sp.getInt(KEY_FONT, 18)
    fun setFontSize(size: Int) = sp.edit().putInt(KEY_FONT, size).apply()
    fun nightMode(): Boolean = sp.getBoolean(KEY_NIGHT, false)
    fun setNightMode(on: Boolean) = sp.edit().putBoolean(KEY_NIGHT, on).apply()
    // 行距倍率，默认 1.8
    fun lineHeight(): Float = sp.getFloat(KEY_LINE, 1.8f)
    fun setLineHeight(v: Float) = sp.edit().putFloat(KEY_LINE, v).apply()
    // 正文是否用衬线（宋体）字体
    fun serifFont(): Boolean = sp.getBoolean(KEY_SERIF, false)
    fun setSerifFont(on: Boolean) = sp.edit().putBoolean(KEY_SERIF, on).apply()

    private const val KEY_LINE = "line_height"
    private const val KEY_SERIF = "serif_font"

    private const val KEY_TOKEN = "token"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USER_TYPE = "user_type"
    private const val KEY_NICKNAME = "nickname"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_FONT = "font_size"
    private const val KEY_NIGHT = "night"
}