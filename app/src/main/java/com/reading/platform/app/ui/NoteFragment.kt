package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.FragmentNoteBinding
import kotlinx.coroutines.launch

class NoteFragment : Fragment() {

    private var _binding: FragmentNoteBinding? = null
    private val binding get() = _binding!!
    private val adapter = NoteAdapter { note ->
        startActivity(Intent(requireContext(), ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_BOOK_ID, note.bookId)
            putExtra(ReaderActivity.EXTRA_BOOK_TITLE, note.bookTitle)
            putExtra(ReaderActivity.EXTRA_CHAPTER_NO, note.chapterNo)
            putExtra(ReaderActivity.EXTRA_CHAPTER_COUNT, 0)
        })
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentNoteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.rvNotes.layoutManager = LinearLayoutManager(requireContext())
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
            binding.tvEmpty.text = "注册后可保存笔记，去「我的」设置昵称"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.swipe.isRefreshing = false
            return
        }
        lifecycleScope.launch {
            try {
                val list = Api.notes().orEmpty()
                adapter.submit(list)
                binding.tvEmpty.text = "还没有笔记，阅读时长按选中文字即可记笔记"
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                binding.swipe.isRefreshing = false
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}