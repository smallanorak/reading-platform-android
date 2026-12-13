package com.reading.platform.app.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.ReviewItem
import com.reading.platform.app.databinding.ActivityReviewsBinding
import kotlinx.coroutines.launch

/**
 * 某本书的全部书评。
 */
class ReviewsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_BOOK_TITLE = "book_title"
    }

    private lateinit var binding: ActivityReviewsBinding
    private val adapter = ReviewAdapter(showBook = false) { delete(it) }
    private val bookId: String by lazy { intent.getStringExtra(EXTRA_BOOK_ID).orEmpty() }
    private var page = 1
    private var hasMore = false
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReviewsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val title = intent.getStringExtra(EXTRA_BOOK_TITLE).orEmpty()
        binding.tvTitle.text = if (title.isBlank()) "书评" else "$title · 书评"
        binding.btnBack.setOnClickListener { finish() }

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
        load(reset = true)
        adapter.onLongClick = { item ->
            if (item.mine) {
                toast("这是你自己的书评")
            } else {
                ReportDialogs.reportReview(this, item.id)
            }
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
                val data = Api.reviews(bookId, page, 15)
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