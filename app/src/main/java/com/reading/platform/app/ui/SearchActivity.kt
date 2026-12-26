package com.reading.platform.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.StoryItem
import com.reading.platform.app.databinding.ActivitySearchBinding
import kotlinx.coroutines.launch

/**
 * 跨类型搜索：一次请求返回图书与原创，结果可分「全部 / 图书 / 原创」三段看。
 * 空查询时给「最近搜索」（本地最多 10 条，可单条删、可清空），让第二次搜索更省事。
 */
class SearchActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_KEYWORD = "keyword"

        private const val SEG_ALL = 0
        private const val SEG_BOOKS = 1
        private const val SEG_STORIES = 2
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

    private var seg = SEG_ALL
    private var books: List<BookItem> = emptyList()
    private var stories: List<StoryItem> = emptyList()
    private var bookTotal = 0
    private var storyTotal = 0
    /** 已经出过结果，用来区分「还没搜」与「搜了没结果」 */
    private var hasSearched = false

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

        val segTabs = listOf(binding.tvSegAll, binding.tvSegBooks, binding.tvSegStories)
        binding.tvSegAll.setOnClickListener { switchSeg(SEG_ALL, segTabs) }
        binding.tvSegBooks.setOnClickListener { switchSeg(SEG_BOOKS, segTabs) }
        binding.tvSegStories.setOnClickListener { switchSeg(SEG_STORIES, segTabs) }

        binding.btnClearHistory.setOnClickListener {
            Session.clearSearchHistory()
            renderHistory()
        }
        binding.btnClearKeyword.setOnClickListener {
            binding.etSearch.setText("")
            hasSearched = false
            renderHistory()
        }

        renderHistory()

        val initial = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        binding.etSearch.setText(initial)
        binding.etSearch.setSelection(binding.etSearch.text.length)
        // 进来就聚焦并弹键盘：少一次点击
        binding.etSearch.requestFocus()
        binding.etSearch.post {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.etSearch, InputMethodManager.SHOW_IMPLICIT)
        }
        if (initial.isNotBlank()) search()
    }

    /** 空查询展示最近搜索；有搜索词时收起 */
    private fun renderHistory() {
        val keyword = binding.etSearch.text?.toString()?.trim().orEmpty()
        val showHistory = keyword.isBlank() && !hasSearched
        binding.historyBox.visibility =
            if (showHistory && Session.searchHistory().isNotEmpty()) View.VISIBLE else View.GONE
        binding.tvHistoryEmpty.visibility =
            if (showHistory && Session.searchHistory().isEmpty()) View.VISIBLE else View.GONE
        if (keyword.isBlank()) {
            // 还没搜过时把结果区收起来，别让空的「图书 / 原创」标题挂在页面上
            binding.segResult.visibility = View.GONE
            binding.bookSection.visibility = View.GONE
            binding.storySection.visibility = View.GONE
            binding.sectionGap.visibility = View.GONE
            binding.resultEmptyBox.visibility = View.GONE
        }
        if (!showHistory) return

        val history = Session.searchHistory()
        binding.chipHistory.removeAllViews()
        history.forEach { word ->
            // 自制胶囊：关闭图标单独吃点击，避免 Material Chip 里点 × 反被判成整颗点击
            val item = layoutInflater.inflate(R.layout.item_search_history, binding.chipHistory, false)
            val tvWord = item.findViewById<TextView>(R.id.tvWord)
            tvWord.text = word
            tvWord.setOnClickListener {
                binding.etSearch.setText(word)
                binding.etSearch.setSelection(word.length)
                search()
            }
            item.findViewById<ImageView>(R.id.btnRemove).setOnClickListener {
                Session.removeSearchHistory(word)
                renderHistory()
            }
            binding.chipHistory.addView(item)
        }
    }

    private fun switchSeg(target: Int, tabs: List<android.widget.TextView>) {
        seg = target
        bindSegmentTabs(tabs, target)
        renderResults()
    }

    private fun search() {
        val keyword = binding.etSearch.text?.toString()?.trim().orEmpty()
        if (keyword.isBlank()) {
            toast("请输入关键词")
            return
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etSearch.windowToken, 0)

        hasSearched = true
        binding.historyBox.visibility = View.GONE
        binding.tvHistoryEmpty.visibility = View.GONE
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val data = Api.search(keyword)
                books = data?.books?.list.orEmpty()
                stories = data?.stories?.list.orEmpty()
                bookTotal = (data?.books?.total ?: 0L).toInt()
                storyTotal = (data?.stories?.total ?: 0L).toInt()
                bookAdapter.submit(books)
                storyAdapter.submit(stories)
                Session.pushSearchHistory(keyword)
                seg = SEG_ALL
                bindSegmentTabs(
                    listOf(binding.tvSegAll, binding.tvSegBooks, binding.tvSegStories), SEG_ALL
                )
                renderResults()
            } catch (e: Exception) {
                toast(e.message ?: "搜索失败")
            } finally {
                binding.progress.visibility = View.GONE
            }
        }
    }

    /** 按当前分段展示：全部两段都出，图书只出书网格，原创只出故事列表 */
    private fun renderResults() {
        if (!hasSearched) {
            binding.segResult.visibility = View.GONE
            binding.bookSection.visibility = View.GONE
            binding.storySection.visibility = View.GONE
            binding.sectionGap.visibility = View.GONE
            binding.resultEmptyBox.visibility = View.GONE
            return
        }
        binding.segResult.visibility = View.VISIBLE
        binding.tvSegBooks.text = "图书 $bookTotal"
        binding.tvSegStories.text = "原创 $storyTotal"

        val showBooks = seg == SEG_ALL || seg == SEG_BOOKS
        val showStories = seg == SEG_ALL || seg == SEG_STORIES

        val nothing = when (seg) {
            SEG_BOOKS -> books.isEmpty()
            SEG_STORIES -> stories.isEmpty()
            else -> books.isEmpty() && stories.isEmpty()
        }
        // 一条都没搜到就只留一句总空态，别把两个空分段标题一起堆上去
        binding.bookSection.visibility = if (showBooks && !nothing) View.VISIBLE else View.GONE
        binding.storySection.visibility = if (showStories && !nothing) View.VISIBLE else View.GONE
        binding.sectionGap.visibility =
            if (showBooks && showStories && !nothing && books.isNotEmpty() && stories.isNotEmpty())
                View.VISIBLE else View.GONE

        binding.tvBookHeader.text = "图书 · $bookTotal"
        binding.tvStoryHeader.text = "原创 · $storyTotal"
        binding.tvBookEmpty.visibility = if (books.isEmpty()) View.VISIBLE else View.GONE
        binding.tvStoryEmpty.visibility = if (stories.isEmpty()) View.VISIBLE else View.GONE

        binding.resultEmptyBox.visibility = if (nothing) View.VISIBLE else View.GONE
        if (nothing) {
            binding.tvResultEmpty.text = "没有找到「${binding.etSearch.text?.toString()?.trim().orEmpty()}」"
        }
    }
}
