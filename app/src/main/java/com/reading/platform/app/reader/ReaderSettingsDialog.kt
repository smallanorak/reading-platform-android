package com.reading.platform.app.reader

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.reading.platform.app.data.Session

/**
 * 阅读设置面板：主题、字号、行距、字体、首行缩进。
 *
 * 改一项立刻落到 [Session] 并回调 [onChange]，让阅读页即时重排，
 * 不用「先调参数、再点应用」的两步操作；关闭按钮只负责收面板。
 */
object ReaderSettingsDialog {

    fun show(activity: Activity, onChange: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        var theme = ReaderTheme.of(Session.theme())
        var fontSize = Session.fontSize()
        var lineHeight = Session.lineHeight()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }

        val labels = mutableListOf<TextView>()
        fun label(text: String): TextView = TextView(activity).apply {
            this.text = text
            textSize = 13f
            setTextColor(0xFF606266.toInt())
            setPadding(0, dp(14), 0, dp(6))
            labels.add(this)
        }

        var applyDialogTheme: (ReaderTheme) -> Unit = {}

        // ---- 主题 ----
        root.addView(label("背景"))
        val themeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val swatches = mutableListOf<TextView>()
        fun refreshSwatches() {
            swatches.forEach { tv ->
                val t = ReaderTheme.of(tv.tag as String)
                val selected = t == theme
                tv.background = GradientDrawable().apply {
                    setColor(t.bg)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(if (selected) 2 else 1), if (selected) 0xFF2A6DF4.toInt() else 0xFFDDDDDD.toInt())
                }
                tv.setTextColor(t.fg)
            }
        }
        ReaderTheme.entries.forEach { t ->
            val tv = TextView(activity).apply {
                tag = t.key
                text = t.label
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    theme = t
                    Session.setTheme(t.key)
                    applyDialogTheme(t)
                    refreshSwatches()
                    onChange()
                }
            }
            swatches.add(tv)
            themeRow.addView(tv)
        }
        refreshSwatches()
        root.addView(themeRow)

        // ---- 字号 ----
        val fontLabel = label("字号：${fontSize}px")
        root.addView(fontLabel)
        root.addView(SeekBar(activity).apply {
            max = 18
            progress = (fontSize - 12).coerceIn(0, 18)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    fontSize = 12 + value
                    fontLabel.text = "字号：${fontSize}px"
                    Session.setFontSize(fontSize)
                    onChange()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        // ---- 行距 ----
        val lineLabel = label("行距：${"%.1f".format(lineHeight)} 倍")
        root.addView(lineLabel)
        root.addView(SeekBar(activity).apply {
            max = 12
            progress = ((lineHeight - 1.2f) / 0.1f).toInt().coerceIn(0, 12)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    lineHeight = 1.2f + value * 0.1f
                    lineLabel.text = "行距：${"%.1f".format(lineHeight)} 倍"
                    Session.setLineHeight(lineHeight)
                    onChange()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        // ---- 边距 / 段间距 ----
        root.addView(label("左右边距"))
        root.addView(segmentRow(activity, ::dp, listOf("紧凑", "标准", "宽松"), Session.marginLevel()) { level ->
            Session.setMarginLevel(level)
            onChange()
        })

        root.addView(label("段间距"))
        root.addView(segmentRow(activity, ::dp, listOf("紧凑", "标准", "宽松"), Session.paragraphLevel()) { level ->
            Session.setParagraphLevel(level)
            onChange()
        })

        // ---- 亮度 ----
        val brightnessLabel = label(
            "阅读亮度：" + if (Session.brightness() < 0f) "跟随系统" else "${(Session.brightness() * 100).toInt()}%"
        )
        root.addView(brightnessLabel)
        root.addView(SeekBar(activity).apply {
            max = 8
            val saved = Session.brightness()
            progress = if (saved < 0f) 0 else ((saved * 8).toInt()).coerceIn(1, 8)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = if (value == 0) -1f else (0.2f + (value - 1) * 0.1f).coerceAtMost(1f)
                    Session.setBrightness(v)
                    brightnessLabel.text = "阅读亮度：" + if (v < 0f) "跟随系统" else "${(v * 100).toInt()}%"
                    onChange()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}

                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        // ---- 字体 / 缩进 ----
        root.addView(MaterialSwitch(activity).apply {
            text = "宋体正文（默认系统黑体）"
            textSize = 14f
            isChecked = Session.serifFont()
            setPadding(0, dp(12), 0, 0)
            setOnCheckedChangeListener { _, checked ->
                Session.setSerifFont(checked)
                onChange()
            }
        })
        root.addView(MaterialSwitch(activity).apply {
            text = "首行缩进两字"
            textSize = 14f
            isChecked = Session.indent()
            setPadding(0, dp(8), 0, 0)
            setOnCheckedChangeListener { _, checked ->
                Session.setIndent(checked)
                onChange()
            }
        })

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("阅读设置")
            .setView(androidx.core.widget.NestedScrollView(activity).apply { addView(root) })
            .setPositiveButton("完成", null)
            .create()
        dialog.show()

        // 面板跟随当前主题上色：夜间切到夜间按钮时整个面板一起变暗，不至于刺眼
        applyDialogTheme = { t ->
            val barBg = if (t.isNight) 0xFF1E1E1E.toInt() else 0xFFFFFFFF.toInt()
            val fg = if (t.isNight) 0xFFC9C9C9.toInt() else 0xFF1F2328.toInt()
            val muted = if (t.isNight) 0xFF8C929C.toInt() else 0xFF606266.toInt()
            dialog.window?.decorView?.let { decor ->
                decor.setBackgroundColor(barBg)
                val content = decor.findViewById<View>(android.R.id.content)
                content?.setBackgroundColor(barBg)
                fun tint(v: View?) {
                    when (v) {
                        null -> Unit
                        is TextView -> v.setTextColor(fg)
                        is ViewGroup -> for (i in 0 until v.childCount) tint(v.getChildAt(i))
                    }
                }
                tint(content)
                labels.forEach { it.setTextColor(muted) }
                refreshSwatches()
            }
        }
        applyDialogTheme(theme)
    }

    /** 三档选择器：紧凑 / 标准 / 宽松，选中的一档高亮 */
    private fun segmentRow(
        activity: Activity,
        dp: (Int) -> Int,
        labels: List<String>,
        selected: Int,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val cells = mutableListOf<TextView>()
        fun refresh(index: Int) {
            cells.forEachIndexed { i, tv ->
                val active = i == index
                tv.background = GradientDrawable().apply {
                    setColor(if (active) 0xFFE8F0FE.toInt() else 0x00000000)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), if (active) 0xFF2A6DF4.toInt() else 0xFFDDDDDD.toInt())
                }
                tv.setTextColor(if (active) 0xFF2A6DF4.toInt() else 0xFF606266.toInt())
            }
        }
        labels.forEachIndexed { index, text ->
            val tv = TextView(activity).apply {
                this.text = text
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(8), dp(6), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(8) }
                setOnClickListener {
                    refresh(index)
                    onPick(index)
                }
            }
            cells.add(tv)
            row.addView(tv)
        }
        refresh(selected)
        return row
    }
}
