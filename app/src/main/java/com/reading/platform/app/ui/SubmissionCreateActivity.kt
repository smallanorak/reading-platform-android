package com.reading.platform.app.ui

import android.app.ProgressDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.CategoryNode
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivitySubmissionCreateBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 投稿表单：选文件 → 填写元信息 → 勾选版权承诺 → 上传并提交。
 * 被驳回的稿件带 EXTRA_RESUBMIT_ID 进来，走重新提交接口，沿用同一投稿单。
 */
class SubmissionCreateActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESUBMIT_ID = "resubmit_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_AUTHOR = "author"
        const val EXTRA_CATEGORY_ID = "category_id"
        const val EXTRA_CATEGORY_NAME = "category_name"
        private const val MAX_SIZE = 200L * 1024 * 1024
    }

    private lateinit var binding: ActivitySubmissionCreateBinding
    private var fileUri: Uri? = null
    private var fileName: String = ""
    private var fileSize: Long = 0

    private val resubmitId: String? by lazy { intent.getStringExtra(EXTRA_RESUBMIT_ID) }

    private val categories = mutableListOf<Pair<String, String>>() // id to "父 / 子"
    private var selectedCategoryId: String? = null
    private var submitting = false

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onFilePicked(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySubmissionCreateBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.cardFile.setOnClickListener { pickFile.launch(arrayOf("*/*")) }
        binding.btnSubmit.setOnClickListener { submit() }

        if (resubmitId != null) {
            binding.etTitle.setText(intent.getStringExtra(EXTRA_TITLE).orEmpty())
            binding.etAuthor.setText(intent.getStringExtra(EXTRA_AUTHOR).orEmpty())
            intent.getStringExtra(EXTRA_CATEGORY_NAME)?.let { name ->
                binding.actCategory.setText(name, false)
                selectedCategoryId = intent.getStringExtra(EXTRA_CATEGORY_ID)
            }
            binding.btnSubmit.text = "重新提交审核"
        }

        binding.actCategory.setOnItemClickListener { _, _, position, _ ->
            selectedCategoryId = categories.getOrNull(position)?.first
        }

        loadCategories()
    }

    private fun loadCategories() {
        lifecycleScope.launch {
            try {
                val tree = Api.categories().orEmpty()
                categories.clear()
                val flat = mutableListOf<Pair<String, String>>()
                fun walk(nodes: List<CategoryNode>, prefix: String) {
                    nodes.forEach { node ->
                        flat.add(node.id to (prefix + node.name))
                        walk(node.children, prefix + node.name + " / ")
                    }
                }
                walk(tree, "")
                categories.addAll(flat)
                binding.actCategory.setSimpleItems(flat.map { it.second }.toTypedArray())
            } catch (e: Exception) {
                toast(e.message ?: "分类加载失败")
            }
        }
    }

    private fun onFilePicked(uri: Uri) {
        val name = queryName(uri) ?: "book"
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext != "epub" && ext != "txt") {
            toast("只支持 EPUB / TXT，PDF 请先转成 EPUB 再上传")
            return
        }
        val size = querySize(uri)
        if (size > MAX_SIZE) {
            toast("文件不能超过 200MB")
            return
        }
        fileUri = uri
        fileName = name
        fileSize = size
        binding.tvFileTitle.text = name
        binding.tvFileMeta.text = formatSize(size) + " · 已选择，点击可更换"
    }

    private fun submit() {
        if (submitting) return
        if (Session.isGuest()) {
            promptRegister(this, lifecycleScope) { }
            return
        }
        val uri = fileUri
        if (uri == null) {
            toast("请先选择书籍文件")
            return
        }
        val title = binding.etTitle.text?.toString()?.trim().orEmpty()
        val author = binding.etAuthor.text?.toString()?.trim().orEmpty()
        val categoryId = selectedCategoryId
        if (title.length < 2) {
            toast("书名至少 2 个字")
            return
        }
        if (author.length < 2) {
            toast("作者至少 2 个字")
            return
        }
        if (categoryId.isNullOrBlank()) {
            toast("请选择分类")
            return
        }
        if (!binding.cbCopyright.isChecked) {
            toast("请先勾选版权承诺")
            return
        }
        val summary = binding.etSummary.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val contact = binding.etContact.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        val dialog = ProgressDialog(this).apply {
            setMessage("正在上传…")
            setCancelable(false)
            show()
        }
        submitting = true
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } ?: throw IllegalStateException("无法读取文件")
                dialog.setMessage("正在上传（${fileName}）…")
                val upload = Api.uploadSubmissionFile(fileName, bytes)
                    ?: throw IllegalStateException("上传失败")
                dialog.setMessage("正在提交审核…")
                if (resubmitId != null) {
                    Api.resubmitSubmission(resubmitId!!, upload.fileKey, title, author, categoryId, summary, contact)
                } else {
                    Api.createSubmission(upload.fileKey, title, author, categoryId, summary, contact)
                }
                dialog.dismiss()
                toast(if (resubmitId != null) "已重新提交，等待审核" else "提交成功，等待审核")
                finish()
            } catch (e: Exception) {
                dialog.dismiss()
                toast(e.message ?: "提交失败")
            } finally {
                submitting = false
            }
        }
    }

    private fun queryName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment
    }

    private fun querySize(uri: Uri): Long {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
        }
        return 0
    }

    private fun formatSize(bytes: Long): String = when {
        bytes <= 0 -> "大小未知"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format("%.1f MB", bytes / 1024f / 1024f)
    }
}
