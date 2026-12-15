package com.reading.platform.app.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityStoryReaderBinding
import kotlinx.coroutines.launch

/**
 * 故事阅读器：单章纯文本，上一章 / 下一章切换，字号与字体沿用阅读偏好。
 */
class StoryReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStoryReaderBinding
    private lateinit var storyId: String
    private var chapterNo = 1
    private var chapterCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStoryReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        storyId = intent.getStringExtra("storyId") ?: ""
        chapterNo = intent.getIntExtra("chapterNo", 1)
        chapterCount = intent.getIntExtra("chapterCount", 0)
        if (storyId.isBlank()) {
            finish()
            return
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.tvContent.textSize = Session.fontSize().toFloat()
        if (Session.serifFont()) {
            binding.tvContent.typeface =
                android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL)
        }
        binding.btnPrev.setOnClickListener {
            load(binding.btnPrev.tag as? Int ?: return@setOnClickListener)
        }
        binding.btnNext.setOnClickListener {
            load(binding.btnNext.tag as? Int ?: return@setOnClickListener)
        }

        // 长按正文举报本章：不加入常驻按钮，避免干扰阅读
        binding.tvContent.setOnLongClickListener {
            if (storyId.isNotBlank()) {
                ReportDialogs.reportChapter(this, storyId, chapterNo)
            }
            true
        }
    }

    override fun onResume() {
        super.onResume()
        load(chapterNo)
    }

    private fun load(no: Int) {
        lifecycleScope.launch {
            try {
                val c = Api.storyChapter(storyId, no)
                if (c == null) {
                    toast("章节不存在")
                    return@launch
                }
                chapterNo = no
                binding.tvTitle.text = "第 $no 章 · " + c.title
                binding.tvProgress.text = if (chapterCount > 0) {
                    "第 $no 章 / 共 $chapterCount 章"
                } else {
                    "${c.charCount} 字"
                }
                binding.tvContent.text = c.content
                binding.scroll.scrollTo(0, 0)

                // 原创与图书共用一套进度：只报读到第几章，百分比由服务端按章节推算
                if (!Session.isGuest()) {
                    runCatching { Api.saveContentProgress("STORY", storyId, no) }
                }

                val prev = c.prevChapterNo?.toIntOrNull()
                val next = c.nextChapterNo?.toIntOrNull()
                binding.btnPrev.isEnabled = prev != null
                binding.btnPrev.alpha = if (prev != null) 1f else 0.4f
                binding.btnPrev.tag = prev
                binding.btnNext.isEnabled = next != null
                binding.btnNext.alpha = if (next != null) 1f else 0.4f
                binding.btnNext.tag = next
                binding.btnNext.text = if (next == null) "已是最后一章" else "下一章"
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            }
        }
    }
}