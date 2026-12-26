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
import java.text.Collator
import java.util.Locale

/**
 * 书架：只放用户主动加入的图书与收藏的原创。
 * 排序三档（最近阅读 / 最近加入 / 书名）本地记住；长按可移出书架或查看详情。
 */
class ShelfFragment : Fragment() {

    private var _binding: FragmentShelfBinding? = null
    private val binding get() = _binding!!
    private val adapter = ShelfEntryAdapter(
        onOpen = { open(it) },
        onLongPress = { showActions(it) }
    )

    /** 服务端返回的原始清单，排序只改展示顺序，不重新请求 */
    private var rawList: List<ShelfEntry> = emptyList()
    private var sort = Session.SHELF_SORT_RECENT

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentShelfBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.rvShelf.layoutManager = LinearLayoutManager(requireContext())
        binding.rvShelf.adapter = adapter
        binding.swipe.setOnRefreshListener { load() }

        val tabs = listOf(binding.tvSortRecent, binding.tvSortJoined, binding.tvSortTitle)
        sort = Session.shelfSort()
        bindSortTabs(tabs)
        binding.tvSortRecent.setOnClickListener { changeSort(Session.SHELF_SORT_RECENT) }
        binding.tvSortJoined.setOnClickListener { changeSort(Session.SHELF_SORT_JOINED) }
        binding.tvSortTitle.setOnClickListener { changeSort(Session.SHELF_SORT_TITLE) }

        binding.btnEmptyAction.setOnClickListener {
            LoginActivity.start(requireContext())
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun bindSortTabs(tabs: List<android.widget.TextView>) {
        val index = when (sort) {
            Session.SHELF_SORT_JOINED -> 1
            Session.SHELF_SORT_TITLE -> 2
            else -> 0
        }
        bindSegmentTabs(tabs, index)
    }

    private fun changeSort(target: String) {
        if (sort == target) return
        sort = target
        Session.setShelfSort(target)
        bindSortTabs(listOf(binding.tvSortRecent, binding.tvSortJoined, binding.tvSortTitle))
        render()
    }

    private fun load() {
        if (Session.isGuest()) {
            rawList = emptyList()
            adapter.submit(emptyList())
            binding.tvEmpty.text = "登录后可加入书架，进度跟着账号走"
            binding.btnEmptyAction.visibility = View.VISIBLE
            binding.emptyBox.visibility = View.VISIBLE
            binding.segSort.visibility = View.GONE
            binding.swipe.isRefreshing = false
            return
        }
        binding.segSort.visibility = View.VISIBLE
        binding.btnEmptyAction.visibility = View.GONE
        binding.tvEmpty.text = "书架还是空的，去书城点「加入书架」"
        lifecycleScope.launch {
            try {
                rawList = Api.shelfAll()?.items.orEmpty()
                render()
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                binding.swipe.isRefreshing = false
            }
        }
    }

    /** 排序：最近阅读 > 最近加入 > 书名；没读过的按加入时间垫在阅读过的后面 */
    private fun render() {
        val sorted = when (sort) {
            Session.SHELF_SORT_JOINED -> rawList.sortedByDescending { timeOf(it) }
            Session.SHELF_SORT_TITLE -> rawList.sortedWith(
                compareBy(Collator.getInstance(Locale.CHINA)) { it.title.orEmpty() }
            )
            else -> rawList.sortedWith(
                compareByDescending<ShelfEntry> { it.lastReadAt != null }
                    .thenByDescending { it.lastReadAt.orEmpty() }
                    .thenByDescending { timeOf(it) }
            )
        }
        adapter.submit(sorted)
        binding.emptyBox.visibility = if (sorted.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun timeOf(item: ShelfEntry): Long {
        val raw = item.addedAt ?: return 0L
        return try {
            // 服务端返回 LocalDateTime 字符串（可能带纳秒），失败就当没时间，排到末尾
            java.time.LocalDateTime.parse(raw)
                .atZone(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } catch (_: Exception) {
            0L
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
            openDetail(item)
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

    private fun openDetail(item: ShelfEntry) {
        if (item.contentType == "STORY") {
            startActivity(Intent(requireContext(), StoryDetailActivity::class.java).putExtra("storyId", item.contentId))
            return
        }
        startActivity(Intent(requireContext(), BookDetailActivity::class.java).apply {
            putExtra(BookDetailActivity.EXTRA_ID, item.contentId)
            putExtra(BookDetailActivity.EXTRA_TITLE, item.title)
        })
    }

    /** 长按菜单：查看详情、移出书架（原创为取消收藏） */
    private fun showActions(item: ShelfEntry) {
        val isStory = item.contentType == "STORY"
        val actions = arrayOf("查看详情", if (isStory) "取消收藏" else "移出书架")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(item.title.orEmpty())
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> openDetail(item)
                    else -> confirmRemove(item)
                }
            }
            .show()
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
