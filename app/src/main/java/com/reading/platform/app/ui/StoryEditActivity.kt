package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.StoryChapterItem
import com.reading.platform.app.data.StoryDetail
import com.reading.platform.app.databinding.ActivityStoryEditBinding
import kotlinx.coroutines.launch

/**
 * 我的故事后台：看章节、开新章、改简介、完结。
 */
class StoryEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStoryEditBinding
    private lateinit var storyId: String
    private var detail: StoryDetail? = null
    private val adapter = StoryChapterAdapter(
        onClick = { openChapter(it) },
        onLongClick = { confirmDelete(it) }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStoryEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        storyId = intent.getStringExtra("storyId") ?: ""
        if (storyId.isBlank()) {
            finish()
            return
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.rvChapters.layoutManager = LinearLayoutManager(this)
        binding.rvChapters.adapter = adapter
        binding.swipe.setOnRefreshListener { load() }

        binding.btnAdd.setOnClickListener { openChapter(null) }
        binding.btnEditInfo.setOnClickListener { editInfo() }
        binding.btnFinish.setOnClickListener { finishStory() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            try {
                val d = Api.storyDetail(storyId)
                if (d == null) {
                    toast("故事不存在")
                    finish()
                    return@launch
                }
                detail = d
                binding.tvTitle.text = "连载章节"
                binding.tvStoryTitle.text = d.title
                val reviewText = when (d.reviewStatus) {
                    "PENDING" -> " · 有章节审核中"
                    "REJECTED" -> " · 审核未通过"
                    else -> ""
                }
                binding.tvMeta.text =
                    "${d.statusName} · ${d.chapterCount} 章 · ${formatWords(d.wordCount)}字 · ${d.readCount} 阅读 · ${d.favoriteCount} 收藏$reviewText"
                binding.tvEmpty.visibility =
                    if (d.chapters.isEmpty()) View.VISIBLE else View.GONE
                adapter.submit(d.chapters)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun openChapter(chapter: StoryChapterItem?) {
        startActivity(
            Intent(this, ChapterEditActivity::class.java)
                .putExtra("storyId", storyId)
                .putExtra("chapterNo", chapter?.chapterNo ?: 0)
                .putExtra("chapterTitle", chapter?.title)
        )
    }

    private fun confirmDelete(chapter: StoryChapterItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle("删除章节")
            .setMessage("删除「第 ${chapter.chapterNo} 章 ${chapter.title}」后不可恢复，确认？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    try {
                        Api.deleteChapter(storyId, chapter.chapterNo)
                        toast("已删除")
                        load()
                    } catch (e: Exception) {
                        toast(e.message ?: "删除失败")
                    }
                }
            }
            .show()
    }

    private fun editInfo() {
        val d = detail ?: return
        val view = layoutInflater.inflate(R.layout.dialog_story_create, null)
        val etTitle = view.findViewById<EditText>(R.id.etTitle)
        val etSummary = view.findViewById<EditText>(R.id.etSummary)
        etTitle.setText(d.title)
        etSummary.setText(d.summary.orEmpty())
        MaterialAlertDialogBuilder(this)
            .setTitle("修改故事信息")
            .setView(view)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val title = etTitle.text.toString().trim()
                if (title.length < 2) {
                    toast("标题至少 2 个字")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    try {
                        Api.updateStory(storyId, title, etSummary.text.toString().trim().ifBlank { null }, null)
                        toast("已保存")
                        load()
                    } catch (e: Exception) {
                        toast(e.message ?: "保存失败")
                    }
                }
            }
            .show()
    }

    private fun finishStory() {
        MaterialAlertDialogBuilder(this)
            .setTitle("标记完结")
            .setMessage("完结后故事仍可阅读，但不再显示为连载中。确认完结？")
            .setNegativeButton("取消", null)
            .setPositiveButton("完结") { _, _ ->
                lifecycleScope.launch {
                    try {
                        Api.finishStory(storyId)
                        toast("已标记完结")
                        load()
                    } catch (e: Exception) {
                        toast(e.message ?: "操作失败")
                    }
                }
            }
            .show()
    }
}