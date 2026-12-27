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

    // 阅读主题：PAPER / WHITE / GREEN / NIGHT，1.6.0 起取代旧的二值夜间开关
    fun theme(): String = sp.getString(KEY_THEME, null)
        ?: if (sp.getBoolean(KEY_NIGHT, false)) "NIGHT" else "PAPER"
    fun setTheme(key: String) {
        sp.edit().putString(KEY_THEME, key).putBoolean(KEY_NIGHT, key == "NIGHT").apply()
    }

    // 首行缩进（中文长文习惯，默认开启）
    fun indent(): Boolean = sp.getBoolean(KEY_INDENT, true)
    fun setIndent(on: Boolean) = sp.edit().putBoolean(KEY_INDENT, on).apply()

    // 左右边距档位：0 紧凑 1 标准 2 宽松（对应 16/22/30 dp）
    fun marginLevel(): Int = sp.getInt(KEY_MARGIN, 1).coerceIn(0, 2)
    fun setMarginLevel(level: Int) = sp.edit().putInt(KEY_MARGIN, level.coerceIn(0, 2)).apply()

    // 段间距档位：0 紧凑 1 标准 2 宽松
    fun paragraphLevel(): Int = sp.getInt(KEY_PARA, 1).coerceIn(0, 2)
    fun setParagraphLevel(level: Int) = sp.edit().putInt(KEY_PARA, level.coerceIn(0, 2)).apply()

    // 阅读页亮度：-1 表示跟随系统，0.2-1.0 为手动值
    fun brightness(): Float = sp.getFloat(KEY_BRIGHTNESS, -1f)
    fun setBrightness(value: Float) = sp.edit().putFloat(KEY_BRIGHTNESS, value).apply()

    // ---- 本地阅读进度 ----
    // PDF 按页码记，其余按章节记；都只在本地存，避免把本地文件的伪章节写进服务端进度
    fun localPage(bookId: String, total: Int): Int =
        sp.getInt("local_page_$bookId", 0).coerceIn(0, (total - 1).coerceAtLeast(0))

    fun setLocalPage(bookId: String, page: Int) = sp.edit().putInt("local_page_$bookId", page).apply()

    fun localChapter(bookId: String): Int = sp.getInt("local_chapter_$bookId", 0)

    fun setLocalChapter(bookId: String, index: Int) = sp.edit().putInt("local_chapter_$bookId", index).apply()

    fun localOffset(bookId: String): Int = sp.getInt("local_offset_$bookId", 0)

    fun setLocalOffset(bookId: String, offset: Int) = sp.edit().putInt("local_offset_$bookId", offset).apply()

    // 书城结果列表布局：LIST 明细列表（默认）/ GRID 四列小图标
    fun listLayout(): String = sp.getString(KEY_LIST_LAYOUT, "LIST") ?: "LIST"
    fun setListLayout(mode: String) = sp.edit().putString(KEY_LIST_LAYOUT, mode).apply()

    // 「为你精选」折叠卡展开状态：默认折叠，展开状态记住，避免每次进书城重看一遍推荐区
    fun promoExpanded(): Boolean = sp.getBoolean(KEY_PROMO_EXPANDED, false)
    fun setPromoExpanded(expanded: Boolean) = sp.edit().putBoolean(KEY_PROMO_EXPANDED, expanded).apply()

    // 书架排序：RECENT 最近阅读（默认）/ JOINED 最近加入 / TITLE 书名
    fun shelfSort(): String = sp.getString(KEY_SHELF_SORT, SHELF_SORT_RECENT) ?: SHELF_SORT_RECENT
    fun setShelfSort(sort: String) = sp.edit().putString(KEY_SHELF_SORT, sort).apply()

    // 原创频道布局：LIST 明细（默认）/ GRID 网格，与图书频道各记各的
    fun storyLayout(): String = sp.getString(KEY_STORY_LAYOUT, "LIST") ?: "LIST"
    fun setStoryLayout(mode: String) = sp.edit().putString(KEY_STORY_LAYOUT, mode).apply()

    // 已提醒并选择「以后再说」的最新版本号：同版本不再重复弹窗；0 表示无忽略记录
    fun ignoredReleaseCode(): Int = sp.getInt(KEY_IGNORED_RELEASE, 0)
    fun setIgnoredReleaseCode(code: Int) = sp.edit().putInt(KEY_IGNORED_RELEASE, code).apply()

    // ---- 搜索历史 ----
    // 最新在前、去重、最多 10 条。用 \\u0001 分隔，关键词里带逗号空格也不会被拆坏。
    fun searchHistory(): List<String> =
        (sp.getString(KEY_SEARCH_HISTORY, "") ?: "")
            .split(SEARCH_SEP)
            .filter { it.isNotBlank() }
            .take(SEARCH_HISTORY_LIMIT)

    fun pushSearchHistory(keyword: String) {
        val kw = keyword.trim()
        if (kw.isBlank()) return
        val list = (listOf(kw) + searchHistory().filter { it != kw }).take(SEARCH_HISTORY_LIMIT)
        sp.edit().putString(KEY_SEARCH_HISTORY, list.joinToString(SEARCH_SEP)).apply()
    }

    fun removeSearchHistory(keyword: String) {
        val list = searchHistory().filter { it != keyword }
        sp.edit().putString(KEY_SEARCH_HISTORY, list.joinToString(SEARCH_SEP)).apply()
    }

    fun clearSearchHistory() = sp.edit().remove(KEY_SEARCH_HISTORY).apply()

    // ---- 在线书阅读进度本地副本 ----
    // 服务端进度是主数据，但游客没有服务端进度、弱网时接口也可能失败，
    // 这里再存一份本机记录，保证「继续阅读」一定能落到上次的位置。
    // offset 是章内 CSS 像素偏移，等于 pageIndex * 页宽，恢复时再除以当前页宽换算回页码。
    fun readerChapter(bookId: String): Int = sp.getInt("reader_chapter_$bookId", 0)

    fun readerOffset(bookId: String): Int = sp.getInt("reader_offset_$bookId", 0)

    fun setReaderProgress(bookId: String, chapterNo: Int, offset: Int) {
        if (bookId.isBlank()) return
        sp.edit()
            .putInt("reader_chapter_$bookId", chapterNo)
            .putInt("reader_offset_$bookId", offset.coerceAtLeast(0))
            .apply()
    }

    private const val KEY_LINE = "line_height"
    private const val KEY_SEARCH_HISTORY = "search_history"
    private const val KEY_SHELF_SORT = "shelf_sort"
    private const val KEY_STORY_LAYOUT = "story_list_layout"
    private const val KEY_IGNORED_RELEASE = "ignored_release_code"
    private const val SEARCH_SEP = "\u0001"
    private const val SEARCH_HISTORY_LIMIT = 10

    const val SHELF_SORT_RECENT = "RECENT"
    const val SHELF_SORT_JOINED = "JOINED"
    const val SHELF_SORT_TITLE = "TITLE"

    private const val KEY_SERIF = "serif_font"
    private const val KEY_THEME = "reader_theme"
    private const val KEY_INDENT = "reader_indent"
    private const val KEY_MARGIN = "reader_margin"
    private const val KEY_PARA = "reader_para"
    private const val KEY_BRIGHTNESS = "reader_brightness"

    private const val KEY_TOKEN = "token"
    private const val KEY_LIST_LAYOUT = "book_list_layout"
    private const val KEY_PROMO_EXPANDED = "store_promo_expanded"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USER_TYPE = "user_type"
    private const val KEY_NICKNAME = "nickname"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_FONT = "font_size"
    private const val KEY_NIGHT = "night"
}