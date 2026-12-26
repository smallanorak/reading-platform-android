package com.reading.platform.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.HomeData
import com.reading.platform.app.data.HomeSection
import com.reading.platform.app.data.NoteItem
import com.reading.platform.app.data.ReviewItem
import com.reading.platform.app.data.ShelfEntry
import com.reading.platform.app.data.ShelfItem
import com.reading.platform.app.data.StoryChapterItem
import com.reading.platform.app.data.StoryItem
import com.reading.platform.app.data.SubmissionItem
import com.reading.platform.app.databinding.ItemBookBinding
import com.reading.platform.app.databinding.ItemBookListBinding
import com.reading.platform.app.databinding.ItemBookRowBinding
import com.reading.platform.app.databinding.ItemContinueBinding
import com.reading.platform.app.databinding.ItemNoteBinding
import com.reading.platform.app.databinding.ItemPromoCardBinding
import com.reading.platform.app.databinding.ItemReviewBinding
import com.reading.platform.app.databinding.ItemShelfBinding
import com.reading.platform.app.databinding.ItemStoreSectionsBinding
import com.reading.platform.app.databinding.ItemStoryBinding
import com.reading.platform.app.databinding.ItemStoryChapterBinding
import com.reading.platform.app.databinding.ItemStoryGridBinding
import com.reading.platform.app.databinding.ItemSubmissionBinding

/** 网格/明细两种书列表适配器共用的更新入口，便于在 Fragment 里按布局切换调用 */
interface BookItemsSource {
    fun submit(list: List<BookItem>)
    fun append(list: List<BookItem>)
    val count: Int
}

/**
 * 书城网格：四列缩略图 + 单行书名。[compact] 为紧凑模式，去掉作者行、标题压到一行，
 * 避免四列宽度下文字挤成两行参差。
 */
class BookAdapter(
    private val onClick: (BookItem) -> Unit,
    private val compact: Boolean = false
) :
    RecyclerView.Adapter<BookAdapter.Holder>(), BookItemsSource {

    private val items = mutableListOf<BookItem>()

    override val count: Int get() = items.size

    override fun submit(list: List<BookItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun append(list: List<BookItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemBookBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val book = items[position]
        holder.binding.tvTitle.text = book.title
        holder.binding.tvAuthor.text = book.author
        if (compact) {
            // 四列时作者行只会挤成省略号，直接不显示；标题单行，字号压到 12sp
            holder.binding.tvAuthor.visibility = android.view.View.GONE
            holder.binding.tvTitle.maxLines = 1
            holder.binding.tvTitle.textSize = 12f
        } else {
            holder.binding.tvAuthor.visibility = android.view.View.VISIBLE
            holder.binding.tvTitle.maxLines = 2
        }
        holder.binding.tvBadge.bindBadge(BadgeKind.ofBook(book.sourceType))
        holder.binding.root.setOnClickListener { onClick(book) }
        val cover = Api.absolute(book.coverUrl)
        if (cover.isNullOrBlank()) {
            // 导入书籍没有封面：按书名取稳定的深色渐变 + 首字，避免整屏同色灰块
            holder.binding.ivCover.setImageDrawable(null)
            holder.binding.coverBox.background = coverPlaceholder(
                book.title.orEmpty(), holder.binding.root.resources.displayMetrics.density
            )
            holder.binding.tvInitial.text = book.title?.take(1).orEmpty()
            holder.binding.tvInitial.visibility = android.view.View.VISIBLE
            holder.binding.ivCover.contentDescription = book.title
        } else {
            holder.binding.coverBox.setBackgroundResource(R.drawable.bg_cover)
            holder.binding.tvInitial.visibility = android.view.View.GONE
            holder.binding.ivCover.load(cover) {
                placeholder(R.drawable.ic_cover_placeholder)
                error(R.drawable.ic_cover_placeholder)
            }
        }
    }

    class Holder(val binding: ItemBookBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 书城明细列表：横排小封面 + 书名 + 作者/分类 + 简介 + 元信息，与网格卡片可切换。
 */
class BookListAdapter(private val onClick: (BookItem) -> Unit) :
    RecyclerView.Adapter<BookListAdapter.Holder>(), BookItemsSource {

    private val items = mutableListOf<BookItem>()

    override val count: Int get() = items.size

    override fun submit(list: List<BookItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun append(list: List<BookItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemBookListBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val book = items[position]
        val b = holder.binding
        b.tvTitle.text = book.title
        b.tvAuthor.text = listOf(book.author, book.categoryName)
            .filter { !it.isNullOrBlank() }
            .joinToString(" · ")
        val summary = book.summary.orEmpty()
        if (summary.isBlank()) {
            b.tvSummary.visibility = android.view.View.GONE
        } else {
            b.tvSummary.text = summary
            b.tvSummary.visibility = android.view.View.VISIBLE
        }
        b.tvMeta.text = bookMetaText(book)
        bindCover(b.coverBox, b.ivCover, b.tvInitial, book.title, Api.absolute(book.coverUrl))
        b.tvBadge.bindBadge(BadgeKind.ofBook(book.sourceType))
        b.root.setOnClickListener { onClick(book) }
    }

    class Holder(val binding: ItemBookListBinding) : RecyclerView.ViewHolder(binding.root)
}

/** 明细列表元信息：章节数 / 字数 / 阅读量，缺省不展示 */
private fun bookMetaText(book: BookItem): String {
    val parts = mutableListOf<String>()
    if (book.chapterCount > 0) parts.add("共 ${book.chapterCount} 章")
    val words = book.wordCount ?: 0
    if (words > 0) parts.add(
        when {
            words >= 10000 -> String.format("%.1f 万字", words / 10000.0)
            words >= 1000 -> String.format("%.1f 千字", words / 1000.0)
            else -> "$words 字"
        }
    )
    val reads = book.readCount ?: 0
    if (reads > 0) parts.add("$reads 人读过")
    return parts.joinToString(" · ")
}

/**
 * 书架单列表：图书与原创同构。进度文案按类型分开写，读完的沉下去用灰字。
 */
class ShelfEntryAdapter(
    private val onOpen: (ShelfEntry) -> Unit,
    private val onLongPress: (ShelfEntry) -> Unit
) : RecyclerView.Adapter<ShelfEntryAdapter.Holder>() {

    private val items = mutableListOf<ShelfEntry>()

    fun submit(list: List<ShelfEntry>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemShelfBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        val ctx = b.root.context
        b.tvTitle.text = item.title
        b.tvBadge.bindBadge(BadgeKind.of(item.badge))

        val story = item.contentType == "STORY"
        b.tvAuthor.text = when {
            story -> listOfNotNull(item.genreName ?: "原创", "${item.chapterCount} 章").joinToString(" · ")
            else -> item.author.orEmpty().ifBlank { "佚名" }
        }

        val pct = item.progressPct?.toDoubleOrNull() ?: 0.0
        when {
            item.finished -> {
                b.tvProgress.text = "已读完"
                b.tvProgress.setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
            }
            story -> {
                b.tvProgress.text = if ((item.chapterNo ?: 0) > 0) {
                    "更新至第 ${item.chapterCount} 章 · 读到第 ${item.chapterNo} 章"
                } else {
                    "共 ${item.chapterCount} 章 · 还没开始读"
                }
                b.tvProgress.setTextColor(ContextCompat.getColor(ctx, R.color.brand))
            }
            pct > 0.0 -> {
                b.tvProgress.text = ProgressText.chapter(item.progressPct, item.chapterNo)
                b.tvProgress.setTextColor(ContextCompat.getColor(ctx, R.color.brand))
            }
            else -> {
                b.tvProgress.text = "还没开始读 · 共 ${item.chapterCount} 章"
                b.tvProgress.setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
            }
        }
        b.btnContinue.text = when {
            item.finished -> "重读"
            pct > 0.0 || (item.chapterNo ?: 0) > 0 -> "继续读"
            else -> "开始读"
        }

        val coverUrl = Api.absolute(item.coverUrl)
        if (coverUrl.isNullOrBlank()) {
            b.ivCover.setImageDrawable(null)
            b.coverBox.background = coverPlaceholder(
                item.title.orEmpty(), b.root.resources.displayMetrics.density
            )
            b.tvInitial.text = item.title.take(1)
            b.tvInitial.visibility = View.VISIBLE
        } else {
            b.coverBox.setBackgroundResource(R.drawable.bg_cover)
            b.tvInitial.visibility = View.GONE
            b.ivCover.load(coverUrl) {
                placeholder(R.drawable.ic_cover_placeholder)
                error(R.drawable.ic_cover_placeholder)
            }
        }
        b.btnContinue.setOnClickListener { onOpen(item) }
        b.root.setOnClickListener { onOpen(item) }
        b.root.setOnLongClickListener {
            onLongPress(item)
            true
        }
    }

    class Holder(val binding: ItemShelfBinding) : RecyclerView.ViewHolder(binding.root)
}

class NoteAdapter(private val onOpen: (NoteItem) -> Unit) :
    RecyclerView.Adapter<NoteAdapter.Holder>() {

    private val items = mutableListOf<NoteItem>()

    fun submit(list: List<NoteItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val note = items[position]
        holder.binding.tvHeader.text = "${note.bookTitle ?: "未知书籍"} · 第 ${note.chapterNo} 章"
        holder.binding.tvHighlight.text = note.highlightText?.takeIf { it.isNotBlank() } ?: "（无划线文本）"
        val comment = note.comment?.takeIf { it.isNotBlank() }
        holder.binding.tvComment.visibility = if (comment == null) android.view.View.GONE else android.view.View.VISIBLE
        holder.binding.tvComment.text = comment
        holder.binding.root.setOnClickListener { onOpen(note) }
    }

    class Holder(val binding: ItemNoteBinding) : RecyclerView.ViewHolder(binding.root)
}
/**
 * 分区横滑小书卡，用于「猜你喜欢 / 分类精选」。
 */
class BookRowAdapter(private val onClick: (BookItem) -> Unit) :
    RecyclerView.Adapter<BookRowAdapter.Holder>() {

    private val items = mutableListOf<BookItem>()

    fun submit(list: List<BookItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemBookRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val book = items[position]
        val b = holder.binding
        b.tvTitle.text = book.title
        b.tvMeta.text = book.author.takeIf { it.isNotBlank() } ?: "佚名"
        bindCover(b.coverBox, b.ivCover, b.tvInitial, book.title, Api.absolute(book.coverUrl))
        b.root.setOnClickListener { onClick(book) }
    }

    class Holder(val binding: ItemBookRowBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 「继续阅读」常驻条：紧凑横排卡（小封面 + 书名 + 进度），点击直接跳到上次章节。
 */
class ContinueRowAdapter(private val onClick: (ShelfEntry) -> Unit) :
    RecyclerView.Adapter<ContinueRowAdapter.Holder>() {

    private val items = mutableListOf<ShelfEntry>()

    fun submit(list: List<ShelfEntry>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemContinueBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        b.tvTitle.text = item.title
        b.tvMeta.text = if (item.contentType == "STORY") {
            "第 ${item.chapterNo ?: 1} 章 · 共 ${item.chapterCount} 章"
        } else {
            ProgressText.chapter(item.progressPct, item.chapterNo)
        }
        bindCover(b.coverBox, b.ivCover, b.tvInitial, item.title, Api.absolute(item.coverUrl))
        b.root.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemContinueBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 书城首屏「为你精选」折叠卡：默认折一行，让明细列表在首屏就能看到书；
 * 展开后露出猜你喜欢横滑与分类快捷入口。
 * 「继续阅读」已抽成独立常驻条（不随分类筛选消失），不再由这里渲染。
 */
class StoreHeaderAdapter(
    private val onBook: (BookItem) -> Unit,
    private val onCategory: (String, String) -> Unit,
    private val onToggleExpanded: (Boolean) -> Unit
) : RecyclerView.Adapter<StoreHeaderAdapter.Holder>() {

    private var home: HomeData? = null

    var expanded: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!isEmpty()) notifyItemChanged(0)
        }

    fun submit(home: HomeData?) {
        this.home = home
        notifyDataSetChanged()
    }

    fun isEmpty(): Boolean = home?.recommended.isNullOrEmpty() && home?.sections.isNullOrEmpty()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemPromoCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = if (isEmpty()) 0 else 1

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val b = holder.binding
        val recommended = home?.recommended.orEmpty()
        val sections = home?.sections.orEmpty()

        b.tvPromoSummary.text = buildList {
            if (recommended.isNotEmpty()) add("猜你喜欢")
            if (sections.isNotEmpty()) add("${sections.size} 个分类精选")
        }.joinToString(" · ")

        b.btnPromoToggle.text = if (expanded) "收起" else "展开"
        b.btnPromoToggle.setOnClickListener { onToggleExpanded(!expanded) }
        b.root.setOnClickListener { if (!expanded) onToggleExpanded(true) }

        if (expanded) {
            b.llSections.visibility = View.VISIBLE
            render(b.llSections)
        } else {
            b.llSections.removeAllViews()
            b.llSections.visibility = View.GONE
        }
    }

    private fun render(container: android.widget.LinearLayout) {
        container.removeAllViews()
        val recommended = home?.recommended.orEmpty()
        if (recommended.isNotEmpty()) {
            addSection(container, "猜你喜欢", null, BookRowAdapter(onBook).apply { submit(recommended) })
        }
        val sections = home?.sections.orEmpty()
        if (sections.isNotEmpty()) {
            addCategoryChips(container, sections)
        }
    }

    /** 展开区的分类快捷入口：点一下等于选中该分类，比逐排横滑更省高度 */
    private fun addCategoryChips(
        container: android.widget.LinearLayout,
        sections: List<HomeSection>
    ) {
        val ctx = container.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        container.addView(android.widget.TextView(ctx).apply {
            text = "分类精选"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ctx.getColor(R.color.text_primary))
            setPadding(dp(7), dp(14), dp(7), dp(6))
        })

        val group = com.google.android.material.chip.ChipGroup(ctx).apply {
            isSingleLine = false
            setPadding(dp(4), 0, dp(4), dp(4))
        }
        sections.forEach { section ->
            val chip = com.google.android.material.chip.Chip(ctx).apply {
                text = section.categoryName
                isCheckable = false
                isClickable = true
                textSize = 13f
                setOnClickListener { onCategory(section.categoryId, section.categoryName) }
            }
            group.addView(chip)
        }
        container.addView(group)
    }

    private fun addSection(
        container: android.widget.LinearLayout,
        title: String,
        onMore: (() -> Unit)?,
        adapter: RecyclerView.Adapter<*>
    ) {
        val ctx = container.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val head = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(12), dp(7), dp(8))
        }
        head.addView(android.widget.TextView(ctx).apply {
            text = title
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ctx.getColor(R.color.text_primary))
            layoutParams = android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (onMore != null) {
            head.addView(android.widget.TextView(ctx).apply {
                text = "查看全部 ›"
                textSize = 12f
                setTextColor(ctx.getColor(R.color.brand))
                setPadding(dp(8), dp(4), 0, dp(4))
                setOnClickListener { onMore() }
            })
        }
        container.addView(head)

        val rv = RecyclerView(ctx).apply {
            layoutManager = androidx.recyclerview.widget.LinearLayoutManager(ctx, RecyclerView.HORIZONTAL, false)
            this.adapter = adapter
            clipToPadding = false
            setPadding(dp(7), 0, dp(7), 0)
            isNestedScrollingEnabled = false
        }
        container.addView(rv, android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    class Holder(val binding: ItemPromoCardBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 三处书架/分区/网格共用的封面绑定逻辑：有封面就 Coil 加载，没有就渐变 + 首字。
 */
fun bindCover(
    coverBox: android.view.View,
    ivCover: android.widget.ImageView,
    tvInitial: android.widget.TextView,
    title: String?,
    coverUrl: String?
) {
    val density = ivCover.resources.displayMetrics.density
    if (coverUrl.isNullOrBlank()) {
        ivCover.setImageDrawable(null)
        coverBox.background = coverPlaceholder(title.orEmpty(), density)
        tvInitial.text = title?.take(1).orEmpty()
        tvInitial.visibility = android.view.View.VISIBLE
    } else {
        coverBox.setBackgroundResource(R.drawable.bg_cover)
        tvInitial.visibility = android.view.View.GONE
        ivCover.load(coverUrl) {
            placeholder(R.drawable.ic_cover_placeholder)
            error(R.drawable.ic_cover_placeholder)
        }
    }
}

/**
 * 书评列表：详情页与「我的书评」共用，showBook 控制是否展示所属书名。
 */
class ReviewAdapter(
    private val showBook: Boolean,
    private val onDelete: (ReviewItem) -> Unit
) : RecyclerView.Adapter<ReviewAdapter.Holder>() {

    private val items = mutableListOf<ReviewItem>()

    /** 可选：点击整条书评的回调（我的书评用于跳回书籍详情） */
    var onClick: ((ReviewItem) -> Unit)? = null

    /** 可选：长按整条书评的回调（书评页用于举报） */
    var onLongClick: ((ReviewItem) -> Unit)? = null

    fun submit(list: List<ReviewItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<ReviewItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemReviewBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        b.tvNickname.text = item.nickname.ifBlank { "读书人" }
        b.tvStars.text = "★".repeat(item.rating.coerceIn(1, 5)) + "☆".repeat(5 - item.rating.coerceIn(1, 5))
        b.tvContent.text = item.content
        b.tvTime.text = formatTime(item.createdAt)
        if (showBook) {
            b.tvBook.visibility = View.VISIBLE
            b.tvBook.text = item.bookTitle ?: "未知书籍"
        } else {
            b.tvBook.visibility = View.GONE
        }
        b.btnDelete.visibility = if (item.mine) View.VISIBLE else View.GONE
        b.btnDelete.setOnClickListener { onDelete(item) }
        b.root.setOnClickListener { onClick?.invoke(item) }
        b.root.setOnLongClickListener {
            onLongClick?.invoke(item)
            onLongClick != null
        }
    }

    private fun formatTime(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        // 后端返回 ISO 时间，截到分钟即可
        return raw.replace("T", " ").take(16)
    }

    class Holder(val binding: ItemReviewBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 我的投稿列表：状态用浅底标签区分，驳回原因直接展示在卡片里。
 */
class SubmissionAdapter(private val onClick: (SubmissionItem) -> Unit) :
    RecyclerView.Adapter<SubmissionAdapter.Holder>() {

    private val items = mutableListOf<SubmissionItem>()

    fun submit(list: List<SubmissionItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<SubmissionItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemSubmissionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        val ctx = b.root.context
        b.tvTitle.text = item.title
        b.tvStatus.text = item.statusName.ifBlank { "待审核" }

        val (bgRes, fgRes) = when (item.status) {
            "APPROVED" -> R.color.success_light to R.color.success
            "REJECTED" -> R.color.danger_light to R.color.danger
            else -> R.color.warn_light to R.color.warn
        }
        b.tvStatus.backgroundTintList = android.content.res.ColorStateList.valueOf(
            androidx.core.content.ContextCompat.getColor(ctx, bgRes)
        )
        b.tvStatus.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, fgRes))

        val size = when {
            item.fileSize <= 0 -> "-"
            item.fileSize < 1024 * 1024 -> "${item.fileSize / 1024} KB"
            else -> String.format("%.1f MB", item.fileSize / 1024f / 1024f)
        }
        val category = item.categoryName ?: "未分类"
        b.tvMeta.text = "$category · ${item.format ?: ""} · $size · ${item.chapterCount} 章"

        if (item.status == "REJECTED" && !item.rejectReason.isNullOrBlank()) {
            b.tvReject.visibility = View.VISIBLE
            b.tvReject.text = "驳回原因：${item.rejectReason}"
        } else {
            b.tvReject.visibility = View.GONE
        }
        b.tvTime.text = "提交于 " + (item.createdAt ?: "").replace("T", " ").take(16)
        b.root.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemSubmissionBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 故事卡片（公开列表 / 我的故事 / 收藏共用）。状态 chip 配色按故事状态区分。
 */
class StoryAdapter(private val onClick: (StoryItem) -> Unit) :
    RecyclerView.Adapter<StoryAdapter.Holder>() {

    private val items = mutableListOf<StoryItem>()

    fun submit(list: List<StoryItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<StoryItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemStoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        val ctx = b.root.context
        b.tvTitle.text = item.title
        b.tvSummary.text = item.summary.orEmpty().ifBlank { "作者还没写简介" }
        b.tvBadge.bindBadge(BadgeKind.of(item.badge ?: "ORIGIN"))
        b.tvStatus.text = item.statusName.ifBlank { "连载中" }
        b.tvFaved.visibility = if (item.favorited) View.VISIBLE else View.GONE
        when (item.status) {
            "DRAFT" -> {
                b.tvStatus.setTextColor(ContextCompat.getColor(ctx, R.color.warn))
                b.tvStatus.setBackgroundResource(R.drawable.bg_status_chip)
            }
            "OFFLINE" -> b.tvStatus.setTextColor(ContextCompat.getColor(ctx, R.color.danger))
            "FINISHED" -> b.tvStatus.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            else -> b.tvStatus.setTextColor(ContextCompat.getColor(ctx, R.color.success))
        }
        val parts = mutableListOf<String>()
        item.genreName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
            ?: item.categoryName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        if (item.form == "SINGLE") {
            parts.add("单篇")
        } else if (item.status == "FINISHED") {
            parts.add("共 ${item.chapterCount} 章")
        } else {
            parts.add("更新至第 ${item.chapterCount} 章")
        }
        parts.add("${formatWords(item.wordCount)}字")
        if (item.readCount > 0) parts.add("${item.readCount} 阅读")
        if (item.favoriteCount > 0) parts.add("${item.favoriteCount} 收藏")
        item.lastChapterAt?.takeIf { it.isNotBlank() }?.let { parts.add("更新 " + it.take(10)) }
        b.tvMeta.text = parts.joinToString(" · ")
        b.root.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemStoryBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 原创网格卡：原创没有封面，四列会把标题挤成两个字，因此按两列紧凑卡排。
 * 卡片只说三件事：标题、「更新至第 N 章 · 连载中」、收藏/阅读数，收藏过的右上角标「已收藏」。
 */
class StoryGridAdapter(private val onClick: (StoryItem) -> Unit) :
    RecyclerView.Adapter<StoryGridAdapter.Holder>() {

    private val items = mutableListOf<StoryItem>()

    fun submit(list: List<StoryItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<StoryItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemStoryGridBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        val ctx = b.root.context
        b.tvTitle.text = item.title
        b.tvStatus.text = item.statusName.ifBlank { "连载中" }
        b.tvStatus.setTextColor(
            ContextCompat.getColor(
                ctx,
                when (item.status) {
                    "DRAFT" -> R.color.warn
                    "OFFLINE" -> R.color.danger
                    "FINISHED" -> R.color.text_secondary
                    else -> R.color.success
                }
            )
        )
        val parts = mutableListOf<String>()
        if (item.form == "SINGLE") {
            parts.add("单篇")
        } else if (item.status == "FINISHED") {
            parts.add("共 ${item.chapterCount} 章")
        } else {
            parts.add("更新至第 ${item.chapterCount} 章")
        }
        if (item.readCount > 0) parts.add("${item.readCount} 阅读")
        if (item.favoriteCount > 0) parts.add("${item.favoriteCount} 收藏")
        b.tvMeta.text = parts.joinToString(" · ")
        b.tvFaved.visibility = if (item.favorited) View.VISIBLE else View.GONE
        b.root.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemStoryGridBinding) : RecyclerView.ViewHolder(binding.root)
}

/**
 * 章节目录：detail 页只读；编辑页支持点击进入写作、长按删除。
 */
class StoryChapterAdapter(
    private val onClick: (StoryChapterItem) -> Unit,
    private val onLongClick: ((StoryChapterItem) -> Unit)? = null
) : RecyclerView.Adapter<StoryChapterAdapter.Holder>() {

    private val items = mutableListOf<StoryChapterItem>()

    fun submit(list: List<StoryChapterItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemStoryChapterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val b = holder.binding
        b.tvNo.text = "第 ${item.chapterNo} 章"
        b.tvTitle.text = item.title
        val status = when (item.status) {
            "PUBLISHED" -> "${item.charCount} 字"
            "HIDDEN" -> "已隐藏"
            else -> "草稿 · ${item.charCount} 字"
        }
        b.tvStatus.text = status
        b.root.setOnClickListener { onClick(item) }
        b.root.setOnLongClickListener {
            if (onLongClick != null) {
                onLongClick.invoke(item)
                true
            } else false
        }
    }

    class Holder(val binding: ItemStoryChapterBinding) : RecyclerView.ViewHolder(binding.root)
}

internal fun formatWords(words: Int): String =
    if (words >= 10000) String.format("%.1f万", words / 10000.0) else words.toString()

