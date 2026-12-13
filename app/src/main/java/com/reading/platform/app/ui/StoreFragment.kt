package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.ShelfItem
import com.reading.platform.app.databinding.FragmentStoreBinding
import kotlinx.coroutines.launch

class StoreFragment : Fragment() {

    private var _binding: FragmentStoreBinding? = null
    private val binding get() = _binding!!
    private val bookAdapter = BookAdapter { book -> openDetail(book) }
    private val headerAdapter by lazy {
        StoreHeaderAdapter(
            onBook = { openDetail(it) },
            onContinue = { continueReading(it) },
            onCategory = { id, _ -> selectCategory(id) }
        )
    }
    private var keyword: String? = null
    private var categoryId: String? = null
    private var page = 1
    private var hasMore = false
    private var loading = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentStoreBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val grid = GridLayoutManager(requireContext(), 3)
        // 首屏分区条目占满整行，其余书卡按三列排
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (position < headerAdapter.itemCount) 3 else 1
        }
        binding.rvBooks.layoutManager = grid
        binding.rvBooks.adapter = ConcatAdapter(headerAdapter, bookAdapter)
        binding.swipe.setOnRefreshListener { load(reset = true) }
        binding.btnSearch.setOnClickListener { search() }
        binding.tvStoryEntry.setOnClickListener {
            startActivity(
                android.content.Intent(requireContext(), StoryListActivity::class.java)
                    .putExtra(StoryListActivity.EXTRA_MODE, StoryListActivity.MODE_PUBLIC)
            )
        }
        binding.etSearch.setOnEditorActionListener { _, _, _ ->
            search()
            true
        }
        binding.rvBooks.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || !hasMore) return
                val last = grid.findLastVisibleItemPosition()
                if (last >= binding.rvBooks.adapter!!.itemCount - 4) load(reset = false)
            }
        })
        loadCategories()
        load(reset = true)
    }

    override fun onResume() {
        super.onResume()
        // 读完一本书回到书城时，「继续阅读」需要刷新进度
        refreshHeader()
    }

    private fun search() {
        keyword = binding.etSearch.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
        categoryId = null
        load(reset = true)
    }

    private fun selectCategory(id: String) {
        categoryId = id
        keyword = null
        binding.etSearch.setText("")
        binding.rvBooks.scrollToPosition(0)
        load(reset = true)
    }

    private fun refreshHeader() {
        lifecycleScope.launch {
            try {
                val home = runCatching { Api.home() }.getOrNull()
                val shelf = if (Session.isGuest()) emptyList() else {
                    runCatching { Api.shelf() }.getOrNull().orEmpty()
                }
                val reading = shelf.filter { (it.progressPct?.toDoubleOrNull() ?: 0.0) > 0.0 }
                    .sortedByDescending { it.lastReadAt.orEmpty() }
                    .take(10)
                headerAdapter.submit(home, reading)
                showHeader(home != null || reading.isNotEmpty())
            } catch (_: Exception) {
                showHeader(false)
            }
        }
    }

    /** 搜索或筛选分类时收起首屏分区，回到纯结果列表 */
    private fun showHeader(visible: Boolean) {
        val on = visible && keyword == null && categoryId == null
        val adapter = binding.rvBooks.adapter as? ConcatAdapter ?: return
        if (on && !adapter.adapters.contains(headerAdapter)) {
            adapter.addAdapter(0, headerAdapter)
        } else if (!on && adapter.adapters.contains(headerAdapter)) {
            adapter.removeAdapter(headerAdapter)
        }
        binding.chipGroup.visibility = View.VISIBLE
    }

    private fun loadCategories() {
        lifecycleScope.launch {
            try {
                val tree = Api.categories().orEmpty()
                binding.chipGroup.removeAllViews()
                addChip("全部", null)
                tree.filter { it.parentId == "0" || it.parentId.isEmpty() }.forEach { node ->
                    addChip(node.name, node.id)
                }
            } catch (_: Exception) {
                // 分类失败不阻塞书城
            }
        }
    }

    private fun addChip(label: String, id: String?) {
        val ctx = requireContext()
        val chip = Chip(ctx).apply {
            text = label
            isCheckable = true
            isChecked = id == categoryId
            // 覆盖 Material 默认紫色胶囊：未选=白底细边，选中=浅蓝底深蓝字
            setTextColor(androidx.core.content.ContextCompat.getColorStateList(ctx, R.color.chip_text))
            chipBackgroundColor =
                androidx.core.content.ContextCompat.getColorStateList(ctx, R.color.chip_bg)
            chipStrokeColor =
                androidx.core.content.ContextCompat.getColorStateList(ctx, R.color.chip_stroke)
            chipStrokeWidth = resources.displayMetrics.density
            chipMinHeight = 30 * resources.displayMetrics.density
            chipCornerRadius = 15 * resources.displayMetrics.density
            textSize = 13f
            isChipIconVisible = false
            setEnsureMinTouchTargetSize(false)
            setOnClickListener {
                categoryId = id
                load(reset = true)
            }
        }
        binding.chipGroup.addView(chip)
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
                val data = Api.books(keyword, categoryId, page)
                val list = data?.list.orEmpty()
                if (reset) bookAdapter.submit(list) else bookAdapter.append(list)
                hasMore = data?.hasMore ?: false
                page += 1
                binding.tvEmpty.visibility =
                    if (bookAdapter.itemCount == 0) View.VISIBLE else View.GONE
                showHeader(true)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                loading = false
                binding.progress.visibility = View.GONE
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun openDetail(book: BookItem) {
        startActivity(Intent(requireContext(), BookDetailActivity::class.java).apply {
            putExtra(BookDetailActivity.EXTRA_ID, book.id)
            putExtra(BookDetailActivity.EXTRA_TITLE, book.title)
        })
    }

    private fun continueReading(item: ShelfItem) {
        val intent = Intent(requireContext(), ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, item.bookId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, item.title)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, item.lastChapterNo ?: 1)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, item.chapterCount)
        }
        startActivity(intent)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}