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
 * 故事详情：元信息 + 目录 + 加入书架 / 开始阅读。作者本人进入时直接跳到写作页。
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
        binding.btnRead.setOnClickListener { readAction() }
        binding.btnShelf.setOnClickListener { toggleShelf() }
        binding.btnMore.setOnClickListener { openWrite() }
    }

    /** 正常态是开始阅读；加载失败时这个按钮变成「重试加载」，避免用户对着空页面无从下手 */
    private var readAction: () -> Unit = {}

    private fun openFirstChapter() {
        val first = detail?.chapters?.firstOrNull() ?: return
        openReader(first.chapterNo)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private var loadSeq = 0

    private fun load() {
        // onResume 会重复触发加载，只认最后一次请求，避免慢请求回来覆盖新结果
        val seq = ++loadSeq
        lifecycleScope.launch {
            try {
                val d = Api.storyDetail(storyId)
                if (seq != loadSeq) return@launch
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
                    "${d.statusName} · ${d.chapterCount} 章 · ${formatWords(d.wordCount)}字 · ${d.readCount} 阅读$reviewText"
                binding.btnShelf.visibility = View.VISIBLE
                binding.btnShelf.text = if (d.inShelf) "已在书架" else "加入书架"
                binding.btnRead.isEnabled = d.chapters.isNotEmpty()
                binding.btnRead.text = if (d.chapters.isEmpty()) "还没有章节" else "开始阅读"
                readAction = { openFirstChapter() }
                binding.btnMore.visibility = if (d.own) View.VISIBLE else View.GONE
                adapter.submit(d.chapters)
            } catch (e: Exception) {
                if (seq != loadSeq) return@launch
                // 详情拉不到时不要停在空骨架：给出可点重试的失败态，并把网络异常换成中文口径
                val reason = when (e) {
                    is java.net.UnknownHostException,
                    is java.net.ConnectException,
                    is java.net.SocketTimeoutException,
                    is java.io.InterruptedIOException -> "网络异常，请检查网络后重试"
                    else -> e.message ?: "加载失败，请稍后再试"
                }
                binding.tvTitle.text = "加载失败"
                binding.tvAuthor.text = ""
                binding.tvSummary.text = reason
                binding.tvMeta.text = ""
                binding.btnShelf.visibility = View.GONE
                binding.btnRead.isEnabled = true
                binding.btnRead.text = "重试加载"
                readAction = { load() }
                toast(reason)
            }
        }
    }

    private fun toggleShelf() {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { toggleShelf() }
            return
        }
        val d = detail ?: return
        lifecycleScope.launch {
            try {
                if (d.inShelf) {
                    Api.removeStoryFromShelf(storyId)
                    detail = d.copy(inShelf = false)
                    binding.btnShelf.text = "加入书架"
                    toast("已移出书架")
                } else {
                    Api.addStoryToShelf(storyId)
                    detail = d.copy(inShelf = true)
                    binding.btnShelf.text = "已在书架"
                    toast("已加入书架")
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