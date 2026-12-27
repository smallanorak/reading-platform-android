package com.reading.platform.app.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.reading.platform.app.R
import com.reading.platform.app.data.Api
import com.reading.platform.app.data.Session
import com.reading.platform.app.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val fragments = mutableMapOf<Int, Fragment>()
    private var current = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ensureGuest()
        checkForRelease()

        binding.bottomNav.setOnItemSelectedListener { item ->
            val index = when (item.itemId) {
                R.id.nav_store -> 0
                R.id.nav_shelf -> 1
                else -> 2
            }
            switchTo(index)
            true
        }
        binding.bottomNav.selectedItemId = R.id.nav_store
        switchTo(0)
    }

    private fun ensureGuest() {
        if (!Session.token().isNullOrBlank()) return
        lifecycleScope.launch {
            try {
                val data = Api.guest() ?: return@launch
                Session.saveLogin(data.token, data.userId, data.userType, data.nickname)
            } catch (_: Exception) {
                toast("网络不可用，请检查连接后重试")
            }
        }
    }

    /** 启动静默检查新版本，有更新才弹窗；失败不打扰 */
    private fun checkForRelease() {
        lifecycleScope.launch { ReleaseNotifier.check(this@MainActivity, manual = false) }
    }

    /** 「我的」退出登录后回调：换回游客身份并回书城，书架的游客文案由各自 onResume 刷新 */
    fun onLoggedOut() {
        ensureGuest()
        binding.bottomNav.selectedItemId = R.id.nav_store
        switchTo(0)
    }

    private fun switchTo(index: Int) {        if (current == index && fragments[index] != null) return
        val tag = "tab-$index"
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        fragments[current]?.let { tx.hide(it) }

        var target = fm.findFragmentByTag(tag)
        if (target == null) {
            target = when (index) {
                0 -> StoreFragment()
                1 -> ShelfFragment()
                else -> MineFragment()
            }
            tx.add(R.id.container, target, tag)
        } else {
            tx.show(target)
        }
        tx.commit()
        fragments[index] = target
        current = index
    }
}