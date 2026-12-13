package com.reading.platform.app.reader

import com.reading.platform.app.data.Session

/**
 * 阅读主题与排版：一套参数同时服务在线阅读器、本地阅读器和 PDF 阅读器的界面配色。
 *
 * 这里只做「怎么画」的决策，不持有状态；用户选择存 [Session]，
 * 各阅读页在 onResume/设置变更时读一次重新上色。
 */
enum class ReaderTheme(val key: String, val label: String) {
    PAPER("PAPER", "纸张"),
    WHITE("WHITE", "白色"),
    GREEN("GREEN", "护眼"),
    NIGHT("NIGHT", "夜间");

    val isNight: Boolean get() = this == NIGHT

    /** 正文背景 */
    val bg: Int
        get() = when (this) {
            PAPER -> 0xFFFAF7F0.toInt()
            WHITE -> 0xFFFFFFFF.toInt()
            GREEN -> 0xFFCCE8CF.toInt()
            NIGHT -> 0xFF121212.toInt()
        }

    /** 正文前景 */
    val fg: Int
        get() = when (this) {
            PAPER, WHITE, GREEN -> 0xFF1F2328.toInt()
            NIGHT -> 0xFFC9C9C9.toInt()
        }

    /** 正文二级文字（作者、时间、进度） */
    val fgSecondary: Int
        get() = if (isNight) 0xFF8C929C.toInt() else 0xFF5C6370.toInt()

    /** 顶栏/底栏底色 */
    val barBg: Int
        get() = if (isNight) 0xFF1A1A1A.toInt() else 0xFFFFFFFF.toInt()

    /** 顶栏图标颜色 */
    val iconTint: Int
        get() = if (isNight) 0xFFC9C9C9.toInt() else 0xFF1F2328.toInt()

    /** 链接色 */
    val link: Int
        get() = if (isNight) 0xFF7FA9E0.toInt() else 0xFF1E5AA8.toInt()

    companion object {
        fun of(key: String?): ReaderTheme = entries.firstOrNull { it.key == key } ?: PAPER
    }
}

/**
 * 用户排版偏好的一次快照，避免渲染时到处读 SharedPreferences。
 */
data class ReaderTypography(
    val theme: ReaderTheme,
    val fontSize: Int,
    val lineHeight: Float,
    val serif: Boolean,
    val indent: Boolean,
    val marginLevel: Int = 1,
    val paragraphLevel: Int = 1
) {
    /** 左右边距（dp）：紧凑 16 / 标准 22 / 宽松 30 */
    val marginDp: Int
        get() = when (marginLevel) {
            0 -> 16
            2 -> 30
            else -> 22
        }

    /** 段间距（em）：紧凑 0.5 / 标准 0.9 / 宽松 1.3 */
    val paragraphEm: Float
        get() = when (paragraphLevel) {
            0 -> 0.5f
            2 -> 1.3f
            else -> 0.9f
        }

    companion object {
        fun fromSession() = ReaderTypography(
            theme = ReaderTheme.of(Session.theme()),
            fontSize = Session.fontSize(),
            lineHeight = Session.lineHeight(),
            serif = Session.serifFont(),
            indent = Session.indent(),
            marginLevel = Session.marginLevel(),
            paragraphLevel = Session.paragraphLevel()
        )
    }
}

object ReaderStyle {

    private fun fontFamily(serif: Boolean): String =
        if (serif) "\"Songti SC\",\"Noto Serif CJK SC\",\"Source Han Serif SC\",serif"
        else "system-ui,-apple-system,\"Helvetica Neue\",sans-serif"

    /** 注入 WebView 的样式表；在线阅读与本地阅读共用，保证观感一致 */
    fun css(t: ReaderTypography, paged: Boolean = false): String {
        val bg = hex(t.theme.bg)
        val fg = hex(t.theme.fg)
        val muted = hex(t.theme.fgSecondary)
        val indent = if (t.indent) "2em" else "0"
        // 分页模式由 #rp-root 自己控制留白，body 不再加内边距，否则列宽会被挤超屏
        val padding = if (paged) "0" else "16px ${t.marginDp}px 40px"
        // 分页时分栏容器内用 padding 代替 margin 做段距：段的 margin 会溢出列底，
        // 表现为屏幕最底部总有一条被切掉半截的行
        val paraBox = if (paged) {
            "margin:0 !important;padding-bottom:${t.paragraphEm}em !important;"
        } else {
            "margin:0 0 ${t.paragraphEm}em !important;"
        }
        return """
            html{background:$bg !important;color-scheme:light;}
            body{font-family:${fontFamily(t.serif)} !important;
              font-size:${t.fontSize}px !important;line-height:${t.lineHeight} !important;
              letter-spacing:0.02em !important;text-align:justify !important;
              color:$fg !important;background:$bg !important;
              margin:0 !important;padding:$padding !important;word-wrap:break-word;overflow-wrap:break-word;}
            p,div,span,li,td{color:$fg !important;}
            p{text-indent:$indent !important;$paraBox}
            li{text-indent:0 !important;margin:0.3em 0 !important;}
            blockquote{margin:0.8em 0;padding:0.2em 0 0.2em 0.9em;border-left:3px solid $muted;}
            img{max-width:100% !important;height:auto !important;max-height:calc(100vh - 24px) !important;object-fit:contain;border-radius:4px;}
            a{color:${hex(t.theme.link)} !important;}
            h1,h2,h3{font-size:${t.fontSize + 4}px !important;line-height:1.5 !important;
              margin:1em 0 0.6em !important;color:$fg !important;text-indent:0 !important;}
            hr{border:0;border-top:1px solid $muted;opacity:0.4;}
            table{max-width:100% !important;border-collapse:collapse;}
        """.trimIndent()
    }

    /**
     * 在任意 WebView 里应用样式：注入 <style>、设置 body 背景、折叠 docx 导入产生的空段落。
     * 反复调用是幂等的。
     */
    fun applyJs(t: ReaderTypography, paged: Boolean = false): String {
        val css = org.json.JSONObject.quote(css(t, paged))
        val bg = hex(t.theme.bg)
        val viewport = if (paged) {
            // 章节页来自 EPUB 转换，自带 viewport 可能与屏幕不一致，统一改成设备宽度
            "var vm=document.querySelector('meta[name=viewport]');" +
                "if(!vm){vm=document.createElement('meta');vm.name='viewport';" +
                "(document.head||document.documentElement).appendChild(vm);}" +
                "vm.content='width=device-width,initial-scale=1.0,maximum-scale=1.0,user-scalable=no';"
        } else ""
        return "(function(){" + viewport +
            "var s=document.getElementById('reading-style');" +
            "if(!s){s=document.createElement('style');s.id='reading-style';(document.head||document.documentElement).appendChild(s);}" +
            "s.innerHTML=$css;" +
            "document.documentElement.style.background='$bg';" +
            "if(document.body){document.body.style.background='$bg';" +
            "var ns=document.querySelectorAll('p,div');" +
            "for(var i=0;i<ns.length;i++){var n=ns[i];" +
            "if(!n.querySelector('img')&&!n.children.length&&" +
            "n.textContent.replace(/[\\u00a0\\s]/g,'')===''){n.style.display='none';}}}" +
            "})()"
    }

    fun hex(color: Int): String = String.format("#%06X", 0xFFFFFF and color)
}


