package com.reading.platform.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.data.StoryItem
import com.reading.platform.app.databinding.ActivityStoriesBinding
import kotlinx.coroutines.launch

/**
 * 故事列表。三种模式共用一套界面：
 * MODE_PUBLIC 书城故事、MODE_MINE 我的故事、MODE_FAVORITE 我的收藏。
 */
class StoryListActivity : AppCompatActivity() {

    companion object {
        const val MODE_PUBLIC = "public"
        const val MODE_MINE = "mine"
        const val MODE_FAVORITE = "favorite"
        const val EXTRA_MODE = "mode"
    }

    private lateinit var binding: ActivityStoriesBinding
    private lateinit var mode: String
    private val adapter = StoryAdapter { openStory(it) }
    private var page = 1
    private var hasMore = false
    private var loading = false
    /** 创作中心分栏：null=全部，其余是服务端状态名 */
    private var statusFilter: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStoriesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_PUBLIC

        binding.btnBack.setOnClickListener { finish() }
        binding.tvTitle.text = when (mode) {
            MODE_MINE -> "创作中心"
            MODE_FAVORITE -> "原创收藏"
            else -> "原创"
        }
        binding.btnAction.text = "写故事"
        binding.btnAction.setOnClickListener {
            if (Session.isGuest()) {
                promptRegister(this, lifecycleScope) { startWrite(null) }
            } else {
                startWrite(null)
            }
        }

        val tabs = listOf(binding.tabAll, binding.tabSerial, binding.tabFinished, binding.tabDraft)
        if (mode == MODE_MINE) {
            binding.statusBar.visibility = View.VISIBLE
            bindSegmentTabs(tabs, 0)
            val statuses = listOf(null, "SERIALIZING", "FINISHED", "DRAFT")
            tabs.forEachIndexed { index, tab ->
                tab.setOnClickListener {
                    statusFilter = statuses[index]
                    bindSegmentTabs(tabs, index)
                    load(reset = true)
                }
            }
        } else {
            binding.statusBar.visibility = View.GONE
        }

        val lm = LinearLayoutManager(this)
        binding.rvStories.layoutManager = lm
        binding.rvStories.adapter = adapter
        binding.swipe.setOnRefreshListener { load(reset = true) }
        binding.rvStories.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || !hasMore) return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 3) load(reset = false)
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (mode != MODE_PUBLIC && Session.isGuest()) {
            binding.tvEmpty.text = "登录后可以写故事、管理章节"
            binding.tvEmpty.visibility = View.VISIBLE
            binding.progress.visibility = View.GONE
            adapter.submit(emptyList())
            return
        }
        load(reset = true)
    }

    private fun load(reset: Boolean) {
        if (loading) return
        if (reset) {
            page = 1
            hasMore = false
        }
        loading = true
        if (reset) binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val data = when (mode) {
                    MODE_MINE -> Api.myStories(page, 20, statusFilter)
                    MODE_FAVORITE -> Api.favoriteStories(page, 20)
                    else -> Api.stories(page, 20)
                }
                val list = data?.list.orEmpty()
                if (reset) adapter.submit(list) else adapter.append(list)
                hasMore = data?.hasMore ?: false
                page += 1
                binding.tvEmpty.visibility =
                    if (adapter.itemCount == 0) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                toast(e.message ?: "加载失败")
            } finally {
                loading = false
                binding.progress.visibility = View.GONE
                binding.swipe.isRefreshing = false
            }
        }
    }

    private fun openStory(item: StoryItem) {
        if (item.status == "DRAFT") {
            startActivity(Intent(this, StoryEditActivity::class.java).putExtra("storyId", item.id))
            return
        }
        startActivity(Intent(this, StoryDetailActivity::class.java).putExtra("storyId", item.id))
    }

    private fun startWrite(storyId: String?) {
        if (storyId != null) {
            startActivity(Intent(this, StoryEditActivity::class.java).putExtra("storyId", storyId))
            return
        }
        showCreateDialog()
    }

    private fun showCreateDialog() {
        val view = layoutInflater.inflate(com.reading.platform.app.R.layout.dialog_story_create, null)
        val etTitle = view.findViewById<android.widget.EditText>(com.reading.platform.app.R.id.etTitle)
        val etSummary = view.findViewById<android.widget.EditText>(com.reading.platform.app.R.id.etSummary)
        MaterialAlertDialogBuilder(this)
            .setTitle("新建故事")
            .setView(view)
            .setNegativeButton("取消", null)
            .setPositiveButton("开始写") { _, _ ->
                val title = etTitle.text.toString().trim()
                val summary = etSummary.text.toString().trim()
                if (title.length < 2) {
                    toast("标题至少 2 个字")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    try {
                        val id = Api.createStory(title, summary.ifBlank { null }, null)
                        if (id != null) {
                            startActivity(
                                Intent(this@StoryListActivity, StoryEditActivity::class.java)
                                    .putExtra("storyId", id)
                            )
                        }
                    } catch (e: Exception) {
                        toast(e.message ?: "创建失败")
                    }
                }
            }
            .show()
    }
}