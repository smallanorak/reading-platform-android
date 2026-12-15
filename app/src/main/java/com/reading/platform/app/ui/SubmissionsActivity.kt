package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.SubmissionItem
import com.reading.platform.app.databinding.ActivitySubmissionsBinding
import kotlinx.coroutines.launch

/**
 * 我的上传：上传整本图书（EPUB/TXT/PDF）后的审核进度与处置。
 * 与「创作中心」的写作投稿分开：这里只管上传文件，写作在创作中心。
 */
class SubmissionsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySubmissionsBinding
    private val adapter = SubmissionAdapter { showDetail(it) }
    private var page = 1
    private var hasMore = false
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySubmissionsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnNew.setOnClickListener { startCreate(null) }

        val lm = LinearLayoutManager(this)
        binding.rvSubmissions.layoutManager = lm
        binding.rvSubmissions.adapter = adapter
        binding.swipe.setOnRefreshListener { load(reset = true) }
        binding.rvSubmissions.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || !hasMore) return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 3) load(reset = false)
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (Session.isGuest()) {
            binding.tvEmpty.text = "登录后可上传自己的电子书"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.progress.visibility = View.GONE
            adapter.submit(emptyList())
        } else {
            load(reset = true)
        }
    }

    private fun load(reset: Boolean) {
        if (loading) return
        if (reset) {
            page = 1
            hasMore = false
        }
        loading = true
        if (reset) binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val data = Api.mySubmissions(page, 20)
                val list = data?.list.orEmpty()
                if (reset) adapter.submit(list) else adapter.append(list)
                hasMore = data?.hasMore ?: false
                page += 1
                binding.tvEmpty.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                loading = false
                binding.progress.visibility = View.GONE
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun showDetail(item: SubmissionItem) {
        val detail = StringBuilder()
        detail.append("类型：上传图书\n")
        detail.append("分类：").append(item.categoryName ?: "未分类").append('\n')
        detail.append("格式：").append(item.format ?: "-").append(" · ").append(item.chapterCount).append(" 章\n")
        detail.append("状态：").append(item.statusName.ifBlank { item.status }).append('\n')
        detail.append("提交时间：").append((item.createdAt ?: "").replace("T", " ").take(16))
        if (!item.rejectReason.isNullOrBlank()) {
            detail.append("\n\n驳回原因：").append(item.rejectReason)
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(item.title)
            .setMessage(detail.toString())
            .setNegativeButton("关闭", null)

        when (item.status) {
            "PENDING" -> builder.setPositiveButton("撤回投稿") { _, _ -> cancel(item) }
            "REJECTED" -> builder.setPositiveButton("重新投稿") { _, _ -> startCreate(item) }
            "APPROVED" -> if (!item.bookId.isNullOrBlank()) {
                builder.setPositiveButton("去看看") { _, _ ->
                    startActivity(Intent(this, BookDetailActivity::class.java).apply {
                        putExtra(BookDetailActivity.EXTRA_ID, item.bookId)
                        putExtra(BookDetailActivity.EXTRA_TITLE, item.title)
                    })
                }
            }
        }
        builder.show()
    }

    private fun cancel(item: SubmissionItem) {
        lifecycleScope.launch {
            try {
                Api.cancelSubmission(item.id)
                toast("已撤回")
                load(reset = true)
            } catch (e: Exception) {
                toast(e.message ?: "撤回失败")
            }
        }
    }

    private fun startCreate(source: SubmissionItem?) {
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { load(reset = true) }
            return
        }
        val intent = Intent(this, SubmissionCreateActivity::class.java)
        if (source != null) {
            intent.putExtra(SubmissionCreateActivity.EXTRA_RESUBMIT_ID, source.id)
            intent.putExtra(SubmissionCreateActivity.EXTRA_TITLE, source.title)
            intent.putExtra(SubmissionCreateActivity.EXTRA_AUTHOR, source.author)
            intent.putExtra(SubmissionCreateActivity.EXTRA_CATEGORY_ID, source.categoryId)
            intent.putExtra(SubmissionCreateActivity.EXTRA_CATEGORY_NAME, source.categoryName)
        }
        startActivity(intent)
    }
}