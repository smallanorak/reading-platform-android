package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.ShelfItem
import com.reading.platform.app.databinding.FragmentShelfBinding
import kotlinx.coroutines.launch

class ShelfFragment : Fragment() {

    private var _binding: FragmentShelfBinding? = null
    private val binding get() = _binding!!
    private val adapter = ShelfAdapter(
        onOpen = { openReader(it) },
        onLongPress = { confirmRemove(it) }
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentShelfBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.rvShelf.layoutManager = LinearLayoutManager(requireContext())
        binding.rvShelf.adapter = adapter
        binding.swipe.setOnRefreshListener { load() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        if (Session.isGuest()) {
            adapter.submit(emptyList())
            binding.tvEmpty.text = "注册后可加入书架，去「我的」设置昵称"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.swipe.isRefreshing = false
            return
        }
        lifecycleScope.launch {
            try {
                val list = Api.shelf().orEmpty()
                adapter.submit(list)
                binding.tvEmpty.text = "书架还是空的，去书城挑一本"
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun openReader(item: ShelfItem) {
        // 没有服务端章节的书（PDF/本地 TXT/MOBI）在线阅读器打不开，转到详情页走「下载并阅读」
        if (item.chapterCount <= 0) {
            startActivity(Intent(requireContext(), BookDetailActivity::class.java).apply {
                putExtra(BookDetailActivity.EXTRA_ID, item.bookId)
                putExtra(BookDetailActivity.EXTRA_TITLE, item.title)
            })
            return
        }
        startActivity(Intent(requireContext(), ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, item.bookId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, item.title)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, item.lastChapterNo ?: 1)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, item.chapterCount)
            // 点书架就是接着读：章节和章内页码都要恢复
            putExtra(ReaderActivity.EXTRA_RESUME, true)
        })
    }

    private fun confirmRemove(item: ShelfItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("移出书架")
            .setMessage("把《${item.title}》移出书架？阅读进度与笔记会保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton("移出") { _, _ ->
                lifecycleScope.launch {
                    try {
                        Api.removeShelf(item.bookId)
                        toast("已移出书架")
                        load()
                    } catch (e: Exception) {
                        toast(e.message ?: "操作失败")
                    }
                }
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}