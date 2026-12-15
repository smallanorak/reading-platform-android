package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityNotesBinding
import kotlinx.coroutines.launch

/**
 * 笔记与书签：从「我 → 我的阅读」进入。点一条回到原书原章节继续读。
 */
class NotesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNotesBinding
    private val adapter = NoteAdapter { note ->
        startActivity(Intent(this, ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, note.bookId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, note.bookTitle)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, note.chapterNo)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, 0)
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNotesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.rvNotes.layoutManager = LinearLayoutManager(this)
        binding.rvNotes.adapter = adapter
        binding.swipe.setOnRefreshListener { load() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        if (Session.isGuest()) {
            adapter.submit(emptyList())
            binding.tvCount.text = ""
            binding.tvEmpty.text = "登录后可保存笔记与书签"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.swipe.isRefreshing = false
            return
        }
        lifecycleScope.launch {
            try {
                val list = Api.notes().orEmpty()
                adapter.submit(list)
                binding.tvCount.text = "共 ${list.size} 条"
                binding.tvEmpty.text = "还没有笔记，阅读时长按选中文字即可记笔记"
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                binding.swipe.isRefreshing = false
            }
        }
    }
}
