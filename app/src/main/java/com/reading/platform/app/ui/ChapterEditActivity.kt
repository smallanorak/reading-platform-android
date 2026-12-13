package com.reading.platform.app.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.databinding.ActivityChapterEditBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 章节写作：纯文本、自动保存草稿（停止输入 3 秒）、发布走机审。
 * chapterNo=0 表示新章，首次保存成功后回写真实章节号。
 */
class ChapterEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChapterEditBinding
    private lateinit var storyId: String
    private var chapterNo = 0
    private var saving = false
    private var dirty = false
    private var autoSaveJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityChapterEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        storyId = intent.getStringExtra("storyId") ?: ""
        chapterNo = intent.getIntExtra("chapterNo", 0)
        intent.getStringExtra("chapterTitle")?.let { binding.etTitle.setText(it) }
        if (storyId.isBlank()) {
            finish()
            return
        }

        binding.btnBack.setOnClickListener { saveThenExit() }
        binding.btnSave.setOnClickListener { save(silent = false) }
        binding.btnPublish.setOnClickListener { publish() }

        binding.etContent.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                dirty = true
                updateCount()
                scheduleAutoSave()
            }
        })
        binding.etTitle.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                dirty = true
                scheduleAutoSave()
            }
        })

        if (chapterNo > 0) {
            loadChapter()
        } else {
            binding.tvSaveState.text = "新章节 · 未保存"
        }
        updateCount()
    }

    private fun loadChapter() {
        lifecycleScope.launch {
            try {
                val c = Api.storyChapter(storyId, chapterNo)
                if (c != null) {
                    binding.etTitle.setText(c.title)
                    binding.etContent.setText(c.content)
                    dirty = false
                    binding.tvSaveState.text = when (c.status) {
                        "已发布" -> "已发布"
                        "已隐藏" -> "已隐藏"
                        else -> "草稿"
                    }
                    updateCount()
                }
            } catch (e: Exception) {
                toast(e.message ?: "打开章节失败")
            }
        }
    }

    private fun updateCount() {
        val chars = binding.etContent.text.toString().replace(Regex("\\s"), "").length
        binding.tvCount.text = "$chars 字（发布至少 50 字）"
    }

    private fun scheduleAutoSave() {
        binding.tvSaveState.text = "编辑中…"
        autoSaveJob?.cancel()
        autoSaveJob = lifecycleScope.launch {
            delay(3000)
            save(silent = true)
        }
    }

    private fun save(silent: Boolean, onDone: (() -> Unit)? = null) {
        if (saving) return
        val title = binding.etTitle.text.toString().trim()
        val content = binding.etContent.text.toString()
        if (title.isBlank() || content.replace(Regex("\\s"), "").isEmpty()) {
            if (!silent) toast("标题和正文都要写哦")
            onDone?.invoke()
            return
        }
        saving = true
        binding.tvSaveState.text = "保存中…"
        lifecycleScope.launch {
            try {
                chapterNo = if (chapterNo > 0) {
                    Api.saveChapter(storyId, chapterNo, title, content) ?: chapterNo
                } else {
                    Api.saveNewChapter(storyId, title, content) ?: 0
                }
                dirty = false
                binding.tvSaveState.text = "已保存"
                if (!silent) toast("已保存草稿")
            } catch (e: Exception) {
                binding.tvSaveState.text = "保存失败"
                if (!silent) toast(e.message ?: "保存失败")
            } finally {
                saving = false
                onDone?.invoke()
            }
        }
    }

    private fun saveThenExit() {
        if (dirty && binding.etContent.text.toString().isNotBlank()) {
            save(silent = true) { finish() }
        } else {
            finish()
        }
    }

    private fun publish() {
        val chars = binding.etContent.text.toString().replace(Regex("\\s"), "").length
        if (chars < 50) {
            toast("正文至少 50 字才能发布")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("发布章节")
            .setMessage("发布后读者可见；若命中审核规则会先进入人工审核。")
            .setNegativeButton("再改改", null)
            .setPositiveButton("发布") { _, _ ->
                save(silent = true) {
                    if (chapterNo <= 0) {
                        toast("保存失败，请重试")
                        return@save
                    }
                    lifecycleScope.launch {
                        try {
                            val r = Api.publishChapter(storyId, chapterNo)
                            val msg = r?.message ?: "已发布"
                            toast(msg)
                            binding.tvSaveState.text = if (r?.status == "PUBLISHED") "已发布" else "审核中"
                            dirty = false
                        } catch (e: Exception) {
                            toast(e.message ?: "发布失败")
                        }
                    }
                }
            }
            .show()
    }
}