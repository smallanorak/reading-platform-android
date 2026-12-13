package com.reading.platform.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.BookItem
import com.reading.platform.app.data.NoteItem
import com.reading.platform.app.data.ShelfItem
import com.reading.platform.app.databinding.ItemBookBinding
import com.reading.platform.app.databinding.ItemNoteBinding
import com.reading.platform.app.databinding.ItemShelfBinding

class BookAdapter(private val onClick: (BookItem) -> Unit) :
    RecyclerView.Adapter<BookAdapter.Holder>() {

    private val items = mutableListOf<BookItem>()

    fun submit(list: List<BookItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<BookItem>) {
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

class ShelfAdapter(
    private val onOpen: (ShelfItem) -> Unit,
    private val onLongPress: (ShelfItem) -> Unit
) : RecyclerView.Adapter<ShelfAdapter.Holder>() {

    private val items = mutableListOf<ShelfItem>()

    fun submit(list: List<ShelfItem>) {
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
        holder.binding.tvTitle.text = item.title
        holder.binding.tvAuthor.text = item.author
        val pct = item.progressPct?.toDoubleOrNull() ?: 0.0
        holder.binding.tvProgress.text = if (pct <= 0.0) {
            "还没开始读 · 共 ${item.chapterCount} 章"
        } else {
            "已读 ${String.format("%.1f", pct)}% · 第 ${item.lastChapterNo ?: 1} 章"
        }
        val coverUrl = Api.absolute(item.coverUrl)
        if (coverUrl.isNullOrBlank()) {
            holder.binding.ivCover.setImageDrawable(null)
            holder.binding.coverBox.background = coverPlaceholder(
                item.title.orEmpty(), holder.binding.root.resources.displayMetrics.density
            )
            holder.binding.tvInitial.text = item.title?.take(1).orEmpty()
            holder.binding.tvInitial.visibility = android.view.View.VISIBLE
        } else {
            holder.binding.tvInitial.visibility = android.view.View.GONE
            holder.binding.ivCover.load(coverUrl) {
                placeholder(R.drawable.ic_cover_placeholder)
                error(R.drawable.ic_cover_placeholder)
            }
        }
        holder.binding.btnContinue.setOnClickListener { onOpen(item) }
        holder.binding.root.setOnClickListener { onOpen(item) }
        holder.binding.root.setOnLongClickListener {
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