package com.reading.platform.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 单书下载的实时状态，供详情页与离线书架订阅刷新。 */
data class DownloadProgress(
    val bookId: String,
    val title: String,
    val status: String, // QUEUE / RUNNING / DONE / FAILED
    val progress: Int = 0, // -1 表示无总长度
    val taskId: String = "",
    val fileName: String = "",
    val format: String? = null,
    val size: Long = 0,
    val author: String? = null,
    val coverUrl: String? = null,
    /** FAILED 时的可读原因，直接给界面用（网络超时 / 空间不足 / 服务器异常…） */
    val message: String? = null,
    /** 已接收字节与总字节：弱网下百分比长时间不动，界面要能显示「已收 1.2/7.0MB」证明在动 */
    val received: Long = 0,
    val total: Long = 0
)

/**
 * 下载状态总线：Service 写入，界面订阅。内存态即可，进页面时再用台账与本地文件对齐。
 */
object DownloadBus {

    private val _state = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val state: StateFlow<Map<String, DownloadProgress>> = _state.asStateFlow()

    fun update(progress: DownloadProgress) {
        _state.value = _state.value.toMutableMap().apply { put(progress.bookId, progress) }
    }

    fun remove(bookId: String) {
        _state.value = _state.value.toMutableMap().apply { remove(bookId) }
    }

    fun get(bookId: String): DownloadProgress? = _state.value[bookId]
}
