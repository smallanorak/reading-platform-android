package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.reading.platform.app.data.Api
import com.reading.platform.app.databinding.ActivitySearchBinding
import kotlinx.coroutines.launch

/**
 * 跨类型搜索：一次请求返回图书与原创两段，分栏展示。
 * 图书前 12 条、原创前 3 条，更多内容去各自频道翻页。
 */
class SearchActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_KEYWORD = "keyword"
    }

    private lateinit var binding: ActivitySearchBinding
    private val bookAdapter = BookAdapter({ book ->
        startActivity(Intent(this, BookDetailActivity::class.java).apply {
            putExtra(BookDetailActivity.EXTRA_ID, book.id)
            putExtra(BookDetailActivity.EXTRA_TITLE, book.title)
        })
    }, compact = true)
    private val storyAdapter = StoryAdapter { story ->
        startActivity(Intent(this, StoryDetailActivity::class.java).putExtra("storyId", story.id))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.rvBooks.layoutManager = GridLayoutManager(this, 4)
        binding.rvBooks.adapter = bookAdapter
        binding.rvStories.layoutManager = LinearLayoutManager(this)
        binding.rvStories.adapter = storyAdapter

        binding.btnSearch.setOnClickListener { search() }
        binding.etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                search()
                true
            } else {
                false
            }
        }

        val initial = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        binding.etSearch.setText(initial)
        binding.etSearch.setSelection(binding.etSearch.text.length)
        if (initial.isNotBlank()) search()
    }

    private fun search() {
        val keyword = binding.etSearch.text?.toString()?.trim().orEmpty()
        if (keyword.isBlank()) {
            toast("请输入关键词")
            return
        }
        binding.progress.visibility = View.VISIBLE
        binding.tvHint.visibility = View.GONE
        lifecycleScope.launch {
            try {
                val data = Api.search(keyword)
                val books = data?.books?.list.orEmpty()
                val stories = data?.stories?.list.orEmpty()
                bookAdapter.submit(books)
                storyAdapter.submit(stories)

                val bookTotal = data?.books?.total ?: 0
                val storyTotal = data?.stories?.total ?: 0
                binding.tvBookHeader.text = "图书 $bookTotal"
                binding.tvStoryHeader.text = "原创 $storyTotal"
                binding.tvBookEmpty.visibility = if (books.isEmpty()) View.VISIBLE else View.GONE
                binding.tvStoryEmpty.visibility = if (stories.isEmpty()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "搜索失败")
            } finally {
                binding.progress.visibility = View.GONE
            }
        }
    }
}
