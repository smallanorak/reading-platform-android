package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.StoryChapterItem
import com.reading.platform.app.data.StoryDetail
import com.reading.platform.app.databinding.ActivityStoryDetailBinding
import kotlinx.coroutines.launch

/**
 * 故事详情：元信息 + 目录 + 收藏 / 开始阅读。作者本人进入时直接跳到写作页。
 */
class StoryDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStoryDetailBinding
    private lateinit var storyId: String
    private var detail: StoryDetail? = null
    private val adapter = StoryChapterAdapter(onClick = { openReader(it.chapterNo) })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStoryDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        storyId = intent.getStringExtra("storyId") ?: ""
        if (storyId.isBlank()) {
            finish()
            return
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.rvChapters.layoutManager = LinearLayoutManager(this)
        binding.rvChapters.adapter = adapter
        binding.btnRead.setOnClickListener {
            val first = detail?.chapters?.firstOrNull() ?: return@setOnClickListener
            openReader(first.chapterNo)
        }
        binding.btnFavorite.setOnClickListener { toggleFavorite() }
        binding.btnMore.setOnClickListener { openWrite() }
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
                binding.tvTitle.text = d.title
                binding.tvStoryTitle.text = d.title
                binding.tvBadge.bindBadge(BadgeKind.ORIGIN)
                binding.tvAuthor.text = "作者：" + (d.authorNickname ?: "佚名")
                binding.tvSummary.text = d.summary.orEmpty().ifBlank { "作者还没写简介" }
                val reviewText = when (d.reviewStatus) {
                    "PENDING" -> " · 有章节审核中"
                    "REJECTED" -> " · 审核未通过"
                    else -> ""
                }
                binding.tvMeta.text =
                    "${d.statusName} · ${d.chapterCount} 章 · ${formatWords(d.wordCount)}字 · ${d.readCount} 阅读 · ${d.favoriteCount} 收藏$reviewText"
                binding.btnFavorite.text = if (d.favorited) "已收藏" else "收藏"
                binding.btnRead.isEnabled = d.chapters.isNotEmpty()
                binding.btnRead.text = if (d.chapters.isEmpty()) "还没有章节" else "开始阅读"
                binding.btnMore.visibility = if (d.own) View.VISIBLE else View.GONE
                adapter.submit(d.chapters)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            }
        }
    }

    private fun toggleFavorite() {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { toggleFavorite() }
            return
        }
        lifecycleScope.launch {
            try {
                val r = Api.toggleStoryFavorite(storyId)
                if (r != null) {
                    binding.btnFavorite.text = if (r.favorited) "已收藏" else "收藏"
                    toast(if (r.favorited) "已收藏" else "已取消收藏")
                }
            } catch (e: Exception) {
                toast(e.message ?: "操作失败")
            }
        }
    }

    private fun openReader(no: Int) {
        startActivity(
            Intent(this, StoryReaderActivity::class.java)
                .putExtra("storyId", storyId)
                .putExtra("chapterNo", no)
                .putExtra("chapterCount", detail?.chapterCount ?: 0)
        )
    }

    private fun openWrite() {
        startActivity(
            Intent(this, StoryEditActivity::class.java).putExtra("storyId", storyId)
        )
    }
}