package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ReviewItem
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityReviewsBinding
import kotlinx.coroutines.launch

/**
 * 我的书评：包含已发布的书评，可跳回书籍详情或删除。
 */
class MyReviewsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReviewsBinding
    private val adapter = ReviewAdapter(showBook = true) { delete(it) }
    private var page = 1
    private var hasMore = false
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReviewsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.tvTitle.text = "我的书评"
        binding.btnBack.setOnClickListener { finish() }
        binding.btnWrite.visibility = View.GONE

        if (Session.isGuest()) {
            binding.tvEmpty.text = "注册后可发表书评"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.progress.visibility = View.GONE
            return
        }

        val lm = LinearLayoutManager(this)
        binding.rvReviews.layoutManager = lm
        binding.rvReviews.adapter = adapter
        binding.swipe.setOnRefreshListener { load(reset = true) }
        binding.rvReviews.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || !hasMore) return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 3) load(reset = false)
            }
        })
        adapter.onClick = { openBook(it) }
        // 长按编辑：一人一书一条，改完直接覆盖
        adapter.onLongClick = { edit(it) }
        load(reset = true)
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
                val data = Api.myReviews(page, 20)
                val list = data?.list.orEmpty()
                if (reset) adapter.submit(list) else adapter.append(list)
                hasMore = data?.hasMore ?: false
                page += 1
                binding.tvEmpty.text = "还没有写过书评，去书籍详情页写一条吧"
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

    private fun openBook(item: ReviewItem) {
        startActivity(Intent(this, BookDetailActivity::class.java).apply {
            putExtra(BookDetailActivity.EXTRA_ID, item.bookId)
            putExtra(BookDetailActivity.EXTRA_TITLE, item.bookTitle)
        })
    }

    private fun edit(item: ReviewItem) {
        var rating = item.rating.coerceIn(1, 5)
        MaterialAlertDialogBuilder(this)
            .setTitle("修改评分")
            .setSingleChoiceItems(arrayOf("5 星", "4 星", "3 星", "2 星", "1 星"), 5 - rating) { _, which ->
                rating = 5 - which
            }
            .setNegativeButton("取消", null)
            .setPositiveButton("下一步") { _, _ -> editContent(item, rating) }
            .show()
    }

    private fun editContent(item: ReviewItem, rating: Int) {
        val input = android.widget.EditText(this).apply {
            setText(item.content)
            minLines = 4
            gravity = android.view.Gravity.TOP
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("修改书评")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val text = input.text.toString().trim()
                if (text.length < 10) {
                    toast("书评至少 10 个字")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    try {
                        Api.saveReview(item.bookId, rating, text)
                        toast("已保存")
                        load(reset = true)
                    } catch (e: Exception) {
                        toast(e.message ?: "保存失败")
                    }
                }
            }
            .show()
    }

    private fun delete(item: ReviewItem) {
        MaterialAlertDialogBuilder(this)
            .setMessage("删除这条书评？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    try {
                        Api.deleteReview(item.id)
                        toast("已删除")
                        load(reset = true)
                    } catch (e: Exception) {
                        toast(e.message ?: "删除失败")
                    }
                }
            }
            .show()
    }
}