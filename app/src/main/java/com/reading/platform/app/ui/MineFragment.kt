package com.reading.platform.app.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.reading.platform.app.BuildConfig
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.FragmentMineBinding
import kotlinx.coroutines.launch

class MineFragment : Fragment() {

    private var _binding: FragmentMineBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        _binding = FragmentMineBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnRegister.setOnClickListener { register() }
        binding.btnOffline.setOnClickListener {
            startActivity(android.content.Intent(requireContext(), OfflineBooksActivity::class.java))
        }
        binding.btnNotes.setOnClickListener {
            startActivity(android.content.Intent(requireContext(), NotesActivity::class.java))
        }
        binding.btnMyReviews.setOnClickListener {
            startActivity(android.content.Intent(requireContext(), MyReviewsActivity::class.java))
        }
        binding.btnMySubmissions.setOnClickListener {
            startActivity(android.content.Intent(requireContext(), SubmissionsActivity::class.java))
        }
        binding.btnMyStories.setOnClickListener {
            startActivity(
                android.content.Intent(requireContext(), StoryListActivity::class.java)
                    .putExtra(StoryListActivity.EXTRA_MODE, StoryListActivity.MODE_MINE)
            )
        }
        binding.btnFavoriteStories.setOnClickListener {
            startActivity(
                android.content.Intent(requireContext(), StoryListActivity::class.java)
                    .putExtra(StoryListActivity.EXTRA_MODE, StoryListActivity.MODE_FAVORITE)
            )
        }
        binding.btnAbout.setOnClickListener { showAbout() }
        binding.btnLogout.setOnClickListener { confirmLogout() }
        binding.tvDevice.text = "设备标识：${Session.deviceId()?.takeLast(8) ?: "-"}"
        binding.tvServer.text = "服务地址：${BuildConfig.API_BASE}"
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val nickname = Session.nickname()
        binding.tvNickname.text = nickname.ifBlank { "书友" }
        binding.tvUserType.text = if (Session.isGuest()) {
            "游客模式（可浏览与试读）"
        } else {
            "注册用户（书架、笔记、下载已开启）"
        }
        binding.btnRegister.text = if (Session.isGuest()) "登录" else "改昵称"
        binding.btnLogout.visibility = if (Session.isGuest()) View.GONE else View.VISIBLE
    }

    /** 退出登录：清本地会话后回游客态，书架变成「登录后可加入书架」 */
    private fun confirmLogout() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("退出登录")
            .setMessage("退出后本地缓存保留，书架与进度保存在账号里，下次登录还在。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出") { _, _ ->
                Session.clearToken()
                toast("已退出登录")
                refresh()
                (activity as? MainActivity)?.onLoggedOut()
            }
            .show()
    }

    private fun register() {
        if (!Session.isGuest()) {
            editNickname()
            return
        }
        // 手机号 + 密码登录，游客数据会在登录时自动并入
        LoginActivity.start(requireContext())
    }

    private fun editNickname() {
        val input = android.widget.EditText(requireContext()).apply {
            setText(Session.nickname())
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("修改昵称")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val nickname = input.text.toString().trim()
                if (nickname.length < 2) {
                    toast("昵称至少 2 个字符")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    // 昵称通过注册接口写回，后端对已注册用户幂等
                    try {
                        val data = Api.register(nickname)
                        if (data != null) {
                            Session.saveLogin(data.token, data.userId, data.userType, data.nickname)
                            Session.saveNickname(nickname)
                            toast("已保存")
                            refresh()
                        }
                    } catch (e: Exception) {
                        toast(e.message ?: "保存失败")
                    }
                }
            }
            .show()
    }

    private fun showAbout() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("关于读书网")
            .setMessage(
                "版本 ${BuildConfig.VERSION_NAME}\n" +
                    "书城浏览与试读无需登录；注册后可加入书架、保存阅读进度、书签、笔记与离线下载。\n" +
                    "阅读设置：字号、夜间模式在阅读器右上角。"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}