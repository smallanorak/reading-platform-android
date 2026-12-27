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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.CategoryNode
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.ShelfEntry
import com.reading.platform.app.data.StoryItem
import com.reading.platform.app.databinding.FragmentStoreBinding
import kotlinx.coroutines.launch

/**
 * 书城：顶部「图书 | 原创」双频道。
 * 图书频道保留分区首屏 + 分类筛选；原创频道按更新状态筛原创作品。
 * 搜索统一走 SearchActivity，一次给出「图书 / 原创」两栏结果。
 */
class StoreFragment : Fragment() {

    private var _binding: FragmentStoreBinding? = null
    private val binding get() = _binding!!

    private val bookAdapter = BookAdapter({ book -> openDetail(book) }, compact = true)
    private val bookListAdapter = BookListAdapter { book -> openDetail(book) }
    private val originAdapter = StoryAdapter { story -> openStory(story) }
    /** 原创网格：两列紧凑卡，与明细卡共用同一份数据 */
    private val originGridAdapter = StoryGridAdapter { story -> openStory(story) }
    private var originList: List<StoryItem> = emptyList()
    /** 继续阅读常驻条：与分类筛选、布局切换无关，单独一份适配器 */
    private val continueAdapter = ContinueRowAdapter { continueReading(it) }
    private val headerAdapter by lazy {
        StoreHeaderAdapter(
            onBook = { openDetail(it) },
            onCategory = { id, _ -> openCategory(id) },
            onToggleExpanded = { expanded -> setPromoExpanded(expanded) }
        ).apply { this.expanded = Session.promoExpanded() }
    }

    private var channel = CHANNEL_BOOK
    private var categoryId: String? = null
    /** 当前选中的年代/题材筛选，与主题分类叠加；null 为全部 */
    private var era: String? = null
    /** 当前选中的一级分类，用来决定二级分类行显示哪些子分类 */
    private var rootId: String? = null
    private var categories: List<CategoryNode> = emptyList()

    /** 书城结果列表布局：LIST 明细列表（默认）/ GRID 四列小图标 */
    private var viewMode: String = Session.listLayout()
    private var headerVisible = true
    private var currentBooks: List<BookItem> = emptyList()
    private var concatAdapter: ConcatAdapter? = null
    private lateinit var grid: GridLayoutManager

    private var bookPage = 1
    private var bookHasMore = false
    private var bookLoading = false

    private var originStatus: String? = null
    private var originPage = 1
    private var originHasMore = false
    private var originLoading = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentStoreBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        grid = GridLayoutManager(requireContext(), GRID_COLUMNS)
        // 首屏分区条目占满整行，书卡固定 1 格；是否占满是「按位置」判断，
        // 不能用全局开关，否则整表会被算成一行一张（大卡）或缓存串位（大小卡混排）
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (isHeaderPosition(position)) GRID_COLUMNS else 1
        }
        binding.rvBooks.layoutManager = grid
        applyViewMode()
        binding.btnToggleLayout.setOnClickListener { toggleViewMode() }
        binding.swipe.setOnRefreshListener { loadBooks(reset = true) }

        binding.rvContinue.layoutManager =
            LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
        binding.rvContinue.adapter = continueAdapter

        binding.rvOrigin.layoutManager = LinearLayoutManager(requireContext())
        binding.rvOrigin.adapter = originAdapter
        binding.swipeOrigin.setOnRefreshListener { loadOrigin(reset = true) }
        applyOriginViewMode()

        binding.tvTabBook.setOnClickListener { switchChannel(CHANNEL_BOOK) }
        binding.tvTabOrigin.setOnClickListener { switchChannel(CHANNEL_ORIGIN) }
        bindSegmentTabs(listOf(binding.tvTabBook, binding.tvTabOrigin), CHANNEL_BOOK)

        binding.tvWriteEntry.setOnClickListener {
            startActivity(
                Intent(requireContext(), StoryListActivity::class.java)
                    .putExtra(StoryListActivity.EXTRA_MODE, StoryListActivity.MODE_MINE)
            )
        }

        // 搜索框不在这里过滤，统一交给搜索页做跨类型结果
        val openSearch = {
            val kw = binding.etSearch.text?.toString()?.trim().orEmpty()
            startActivity(
                Intent(requireContext(), SearchActivity::class.java)
                    .putExtra(SearchActivity.EXTRA_KEYWORD, kw)
            )
            false
        }
        // 书城顶部这个框只当入口：不能聚焦，否则点击只会弹键盘而不进搜索页
        binding.etSearch.isFocusable = false
        binding.etSearch.isCursorVisible = false
        binding.etSearch.setOnClickListener {
            startActivity(Intent(requireContext(), SearchActivity::class.java))
        }
        binding.etSearch.setOnEditorActionListener { _, _, _ -> openSearch() }

        binding.rvBooks.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || bookLoading || !bookHasMore) return
                val last = (rv.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                if (last >= binding.rvBooks.adapter!!.itemCount - 4) loadBooks(reset = false)
            }
        })
        binding.rvOrigin.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || originLoading || !originHasMore) return
                val last = (rv.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                if (last >= originList.size - 3) loadOrigin(reset = false)
            }
        })

        renderOriginChips()
        renderEraChips()
        loadCategories()
        loadBooks(reset = true)
    }

    override fun onResume() {
        super.onResume()
        // 读完一本回到书城时，「继续阅读」需要刷新进度
        refreshHeader()
    }

    // ---------------------------------------------------------------- 频道

    private fun switchChannel(target: Int) {
        if (channel == target) return
        channel = target
        bindSegmentTabs(listOf(binding.tvTabBook, binding.tvTabOrigin), target)
        binding.channelBook.visibility = if (target == CHANNEL_BOOK) View.VISIBLE else View.GONE
        binding.channelOrigin.visibility = if (target == CHANNEL_ORIGIN) View.VISIBLE else View.GONE
        // 两个频道各记各的布局：进原创按原创上次的布局，回图书恢复明细分页
        if (target == CHANNEL_ORIGIN) {
            viewMode = Session.storyLayout()
            applyOriginViewMode()
            if (originList.isEmpty() && !originLoading) loadOrigin(reset = true)
        } else {
            viewMode = Session.listLayout()
            applyViewMode()
        }
    }

    // ---------------------------------------------------------------- 图书频道

    private fun selectCategory(id: String?) {
        categoryId = id
        binding.etSearch.setText("")
        binding.rvBooks.scrollToPosition(0)
        loadBooks(reset = true)
    }

    /** 首页分区标题点进来：同步一级分类选中态与二级分类行 */
    private fun openCategory(id: String?) {
        switchChannel(CHANNEL_BOOK)
        rootId = id
        categoryId = id
        renderRootChips()
        val node = categories.firstOrNull { it.id == id }
        if (node != null) renderChildChips(node) else binding.scrollChildCategory.visibility = View.GONE
        selectCategory(id)
    }

    private fun refreshHeader() {
        if (Session.isGuest()) {
            headerAdapter.submit(null)
            renderContinue(emptyList())
            return
        }
        lifecycleScope.launch {
            runCatching {
                // 继续阅读取最近阅读，不要求已在书架；书架是主动加入，两者数据分开
                val reading = runCatching { Api.recentReading(CONTINUE_LIMIT * 2) }.getOrNull().orEmpty()
                renderContinue(reading)
                val home = runCatching { Api.home() }.getOrNull()
                headerAdapter.submit(home)
            }
        }
    }

    /** 只显示真正读过（有章节）的书，正在读的排在已读完的前面 */
    private fun renderContinue(list: List<ShelfEntry>) {
        val items = list
            .filter { (it.chapterNo ?: 0) > 0 }
            .sortedBy { if (it.finished) 1 else 0 }
            .take(CONTINUE_LIMIT)
        continueAdapter.submit(items)
        binding.continueBar.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        if (items.isEmpty()) return
        // 展开折叠卡会撑高首屏，跨度要跟着重算
        invalidateSpans()
    }

    private fun setPromoExpanded(expanded: Boolean) {
        Session.setPromoExpanded(expanded)
        headerAdapter.expanded = expanded
        if (expanded) {
            // 展开后保证卡在列表里（分类页下没有卡，不会触发）
            showHeader(true)
        }
        invalidateSpans()
    }

    private fun loadCategories() {
        lifecycleScope.launch {
            categories = runCatching { Api.categories() }.getOrNull().orEmpty()
            renderRootChips()
        }
    }

    private fun renderRootChips() {
        binding.chipGroup.removeAllViews()
        addChip(binding.chipGroup, "全部", categoryId == null && rootId == null) {
            rootId = null
            categoryId = null
            binding.scrollChildCategory.visibility = View.GONE
            selectCategory(null)
        }
        categories.forEach { node ->
            addChip(binding.chipGroup, node.name, node.id == rootId) {
                rootId = node.id
                // 先落选中态再画二级行，否则「全部」和子分类的高亮会沿用上一个分类
                categoryId = node.id
                // 一级分类直接查全部（服务端会把子分类的书一起算进来）
                renderChildChips(node)
                selectCategory(node.id)
            }
        }
    }

    /** 二级分类行：子分类为空就不显示，避免占一行空白 */
    private fun renderChildChips(root: CategoryNode) {
        binding.chipGroupChild.removeAllViews()
        if (root.children.isEmpty()) {
            binding.scrollChildCategory.visibility = View.GONE
            return
        }
        binding.scrollChildCategory.visibility = View.VISIBLE
        addChip(binding.chipGroupChild, "全部", categoryId == root.id) {
            selectCategory(root.id)
        }
        root.children.forEach { child ->
            addChip(binding.chipGroupChild, child.name, child.id == categoryId) {
                selectCategory(child.id)
            }
        }
    }

    private fun renderEraChips() {
        binding.chipGroupEra.removeAllViews()
        ERA_OPTIONS.forEach { (value, label) ->
            addChip(binding.chipGroupEra, label, era == value) {
                era = value
                renderEraChips()
                loadBooks(reset = true)
            }
        }
    }

    private fun addChip(
        group: com.google.android.material.chip.ChipGroup,
        label: String,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        val ctx = requireContext()
        val chip = Chip(ctx).apply {
            text = label
            isCheckable = true
            isChecked = selected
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
            setOnClickListener { onClick() }
        }
        group.addView(chip)
    }

    private fun loadBooks(reset: Boolean) {
        if (bookLoading) return
        if (reset) {
            bookPage = 1
            bookHasMore = false
        }
        bookLoading = true
        if (reset) binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val data = Api.books(null, categoryId, bookPage, era = era)
                val list = data?.list.orEmpty()
                currentBooks = if (reset) list else currentBooks + list
                if (reset) activeBookAdapter().submit(list) else activeBookAdapter().append(list)
                bookHasMore = data?.hasMore ?: false
                bookPage += 1
                binding.tvEmpty.visibility =
                    if (activeBookAdapter().count == 0) View.VISIBLE else View.GONE
                showHeader(true)
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                bookLoading = false
                binding.progress.visibility = View.GONE
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun activeBookAdapter(): BookItemsSource =
        if (viewMode == MODE_LIST) bookListAdapter else bookAdapter

    /** 按当前布局模式重建列表适配器；首屏分区仅在全部首页展示 */
    private fun applyViewMode() {
        val isGrid = viewMode == MODE_GRID
        binding.rvBooks.layoutManager = if (isGrid) grid else LinearLayoutManager(requireContext())
        val active = if (viewMode == MODE_LIST) bookListAdapter else bookAdapter
        // 分区条目只在无分类筛选时出现；切布局重建 adapter 也要按当前筛选状态决定，
        // 否则分类页一按切换按钮，首页分区会重新冒出来和结果列表混在一起
        val wantHeader = headerVisible && categoryId == null
        val concat = if (wantHeader) ConcatAdapter(headerAdapter, active) else ConcatAdapter(active)
        concatAdapter = concat
        binding.rvBooks.adapter = concat
        headerVisible = wantHeader
        invalidateSpans()
        active.submit(currentBooks)
        updateToggleIcon()
    }

    private fun toggleViewMode() {
        viewMode = if (viewMode == MODE_GRID) MODE_LIST else MODE_GRID
        Session.setListLayout(viewMode)
        // 图书与原创各自记布局，切换按钮对当前频道生效
        if (channel == CHANNEL_ORIGIN) {
            Session.setStoryLayout(viewMode)
            applyOriginViewMode()
        } else {
            applyViewMode()
        }
    }

    /** 原创频道按布局换适配器：明细单列 / 网格两列 */
    private fun applyOriginViewMode() {
        val mode = if (channel == CHANNEL_ORIGIN) viewMode else Session.storyLayout()
        val grid = mode == MODE_GRID
        binding.rvOrigin.layoutManager = if (grid) {
            GridLayoutManager(requireContext(), ORIGIN_GRID_COLUMNS)
        } else {
            LinearLayoutManager(requireContext())
        }
        val adapter = if (grid) originGridAdapter else originAdapter
        binding.rvOrigin.adapter = adapter
        if (grid) originGridAdapter.submit(originList) else originAdapter.submit(originList)
        updateToggleIcon()
    }

    /** 分区条目增删会改变每一行的起步位置，跨度缓存必须一起失效，否则出现大小卡混排 */
    private fun invalidateSpans() {
        grid.spanSizeLookup.invalidateSpanIndexCache()
        binding.rvBooks.requestLayout()
    }

    /** 网格首行是分区条目时，它占满整行；书卡永远占 1 格 */
    private fun isHeaderPosition(position: Int): Boolean {
        val first = concatAdapter?.adapters?.firstOrNull() ?: return false
        return first === headerAdapter && position < headerAdapter.itemCount
    }

    /** 按钮展示可切换到的另一种布局图标：当前网格显示列表图标，反之亦然 */
    private fun updateToggleIcon() {
        val icon = if (viewMode == MODE_GRID) R.drawable.ic_view_list else R.drawable.ic_view_grid
        binding.btnToggleLayout.setImageResource(icon)
    }

    /** 分类筛选时收起首屏分区，回到纯结果列表 */
    private fun showHeader(visible: Boolean) {
        val on = visible && categoryId == null
        if (on == headerVisible) return
        headerVisible = on
        val adapter = concatAdapter ?: return
        if (on && !adapter.adapters.contains(headerAdapter)) {
            adapter.addAdapter(0, headerAdapter)
        } else if (!on && adapter.adapters.contains(headerAdapter)) {
            adapter.removeAdapter(headerAdapter)
        }
        invalidateSpans()
    }

    // ---------------------------------------------------------------- 原创频道

    private fun renderOriginChips() {
        binding.chipOriginStatus.removeAllViews()
        listOf(
            Triple(null, "全部", originStatus == null),
            Triple("SERIALIZING", "连载中", originStatus == "SERIALIZING"),
            Triple("FINISHED", "已完结", originStatus == "FINISHED")
        ).forEach { (value, label, selected) ->
            addChip(binding.chipOriginStatus, label, selected) {
                originStatus = value
                renderOriginChips()
                loadOrigin(reset = true)
            }
        }
    }

    private fun loadOrigin(reset: Boolean) {
        if (originLoading) return
        if (reset) {
            originPage = 1
            originHasMore = false
        }
        originLoading = true
        if (reset) binding.progressOrigin.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val data = Api.originStories(originPage, 20, null, originStatus, "latest")
                val list = data?.list.orEmpty()
                originList = if (reset) list else originList + list
                if (binding.rvOrigin.adapter === originGridAdapter) {
                    originGridAdapter.submit(originList)
                } else {
                    originAdapter.submit(originList)
                }
                originHasMore = data?.hasMore ?: false
                originPage += 1
                binding.tvEmptyOrigin.visibility =
                    if (originList.isEmpty()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                originLoading = false
                binding.progressOrigin.visibility = View.GONE
                binding.swipeOrigin.isRefreshing = false
            }
        }
    }

    // ---------------------------------------------------------------- 跳转

    private fun openDetail(book: BookItem) {
        startActivity(Intent(requireContext(), BookDetailActivity::class.java).apply {
            putExtra(BookDetailActivity.EXTRA_ID, book.id)
            putExtra(BookDetailActivity.EXTRA_TITLE, book.title)
        })
    }

    private fun openStory(story: StoryItem) {
        startActivity(Intent(requireContext(), StoryDetailActivity::class.java).apply {
            putExtra("storyId", story.id)
        })
    }

    private fun continueReading(item: ShelfEntry) {
        if (item.contentType == "STORY") {
            startActivity(Intent(requireContext(), StoryReaderActivity::class.java).apply {
                putExtra("storyId", item.contentId)
                putExtra("chapterNo", item.chapterNo ?: 1)
                putExtra("chapterCount", item.chapterCount)
            })
            return
        }
        val intent = Intent(requireContext(), ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, item.contentId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, item.title)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, item.chapterNo ?: 1)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, item.chapterCount)
            putExtra(ReaderActivity.EXTRA_RESUME, true)
        }
        startActivity(intent)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val CHANNEL_BOOK = 0
        const val CHANNEL_ORIGIN = 1
        /** 网格模式：四列小图标，不是整行大卡 */
        const val GRID_COLUMNS = 4
        /** 原创无封面，纯文字卡四列会挤成两个字，网格按两列排 */
        const val ORIGIN_GRID_COLUMNS = 2
        /** 继续阅读最多展示条数 */
        const val CONTINUE_LIMIT = 5
        const val MODE_GRID = "GRID"
        const val MODE_LIST = "LIST"
        /** 年代筛选选项：值对应后端 era 枚举，null 为全部 */
        val ERA_OPTIONS = listOf(
            Pair(null, "全部"),
            Pair("CLASSIC", "古籍"),
            Pair("MODERN", "近现代"),
            Pair("TRANSLATED", "译著")
        )
    }
}
