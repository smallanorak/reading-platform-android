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
import com.reading.platform.app.data.ShelfEntry
import com.reading.platform.app.databinding.FragmentShelfBinding
import kotlinx.coroutines.launch

/**
 * 书架：只放用户主动加入的图书与收藏的原创。在架且读过有进度的排前面（最近阅读倒序），
 * 其余按收藏时间倒序。读过但没加架的书不会出现在这里——阅读历史在书城「继续阅读」。
 */
class ShelfFragment : Fragment() {

    private var _binding: FragmentShelfBinding? = null
    private val binding get() = _binding!!
    private val adapter = ShelfEntryAdapter(
        onOpen = { open(it) },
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
            binding.tvEmpty.text = "注册后可加入书架，去「我的」登录"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.swipe.isRefreshing = false
            return
        }
        lifecycleScope.launch {
            try {
                val list = Api.shelfAll()?.items.orEmpty()
                adapter.submit(list)
                binding.tvEmpty.text = "书架还是空的，去书城点「加入书架」"
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun open(item: ShelfEntry) {
        if (item.contentType == "STORY") {
            startActivity(Intent(requireContext(), StoryReaderActivity::class.java).apply {
                putExtra("storyId", item.contentId)
                putExtra("chapterNo", item.chapterNo ?: 1)
                putExtra("chapterCount", item.chapterCount)
            })
            return
        }
        // 没有服务端章节的书（PDF/本地 TXT/MOBI）在线阅读器打不开，转到详情页走「下载并阅读」
        if (item.chapterCount <= 0) {
            startActivity(Intent(requireContext(), BookDetailActivity::class.java).apply {
                putExtra(BookDetailActivity.EXTRA_ID, item.contentId)
                putExtra(BookDetailActivity.EXTRA_TITLE, item.title)
            })
            return
        }
        startActivity(Intent(requireContext(), ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, item.contentId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, item.title)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, item.chapterNo ?: 1)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, item.chapterCount)
            // 点书架就是接着读：章节和章内页码都要恢复
            putExtra(ReaderActivity.EXTRA_RESUME, true)
        })
    }

    private fun confirmRemove(item: ShelfEntry) {
        val isStory = item.contentType == "STORY"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (isStory) "取消收藏" else "移出书架")
            .setMessage(
                if (isStory) {
                    "取消收藏《${item.title}》？阅读进度会保留。"
                } else {
                    "把《${item.title}》移出书架？阅读进度与笔记会保留。"
                }
            )
            .setNegativeButton("取消", null)
            .setPositiveButton(if (isStory) "取消收藏" else "移出") { _, _ ->
                lifecycleScope.launch {
                    try {
                        if (isStory) Api.toggleStoryFavorite(item.contentId) else Api.removeShelf(item.contentId)
                        toast(if (isStory) "已取消收藏" else "已移出书架")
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
