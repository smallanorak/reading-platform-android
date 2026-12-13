package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.CategoryNode
import com.reading.platform.app.databinding.FragmentStoreBinding
import kotlinx.coroutines.launch

class StoreFragment : Fragment() {

    private var _binding: FragmentStoreBinding? = null
    private val binding get() = _binding!!
    private val adapter = BookAdapter { book -> openDetail(book) }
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
        val layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvBooks.layoutManager = layoutManager
        binding.rvBooks.adapter = adapter
        binding.swipe.setOnRefreshListener { load(reset = true) }
        binding.btnSearch.setOnClickListener { search() }
        binding.etSearch.setOnEditorActionListener { _, _, _ ->
            search()
            true
        }
        binding.rvBooks.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || !hasMore) return
                val last = layoutManager.findLastVisibleItemPosition()
                if (last >= adapter.itemCount - 4) load(reset = false)
            }
        })
        loadCategories()
        load(reset = true)
    }

    private fun search() {
        keyword = binding.etSearch.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
        load(reset = true)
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
                if (reset) adapter.submit(list) else adapter.append(list)
                hasMore = data?.hasMore ?: false
                page += 1
                binding.tvEmpty.visibility =
                    if (adapter.itemCount == 0) View.VISIBLE else View.GONE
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

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}