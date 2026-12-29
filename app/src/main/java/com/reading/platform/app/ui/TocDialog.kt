package com.reading.platform.app.ui

import android.graphics.Typeface
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.R

/**
 * 阅读器通用目录弹窗：打开时定位到当前章节并高亮，长目录不用从头翻找。
 * 在线阅读器与本地阅读器共用，保证两边的目录交互一致。
 */
object TocDialog {

    fun show(
        host: AppCompatActivity,
        title: String,
        entries: List<String>,
        currentIndex: Int,
        onPick: (Int) -> Unit
    ) {
        if (entries.isEmpty()) return
        val highlight = currentIndex.takeIf { it in entries.indices } ?: -1
        val currentColor = ContextCompat.getColor(host, R.color.brand)
        val normalColor = ContextCompat.getColor(host, R.color.text_secondary)

        val adapter = object : ArrayAdapter<String>(host, android.R.layout.simple_list_item_1, entries) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val tv = view as TextView
                val current = position == highlight
                tv.text = if (current) "●  ${entries[position]}" else "    ${entries[position]}"
                tv.setTextColor(if (current) currentColor else normalColor)
                tv.setTypeface(null, if (current) Typeface.BOLD else Typeface.NORMAL)
                tv.textSize = 15f
                tv.maxLines = 2
                tv.ellipsize = TextUtils.TruncateAt.END
                return view
            }
        }

        val dialog: AlertDialog = MaterialAlertDialogBuilder(host)
            .setTitle(title)
            .setAdapter(adapter) { _, which -> onPick(which) }
            .setNegativeButton("关闭", null)
            .create()

        dialog.setOnShowListener {
            val list: ListView = dialog.listView
            list.choiceMode = ListView.CHOICE_MODE_NONE
            if (highlight >= 0) {
                list.post { list.setSelection(highlight) }
            }
        }
        dialog.show()
    }
}