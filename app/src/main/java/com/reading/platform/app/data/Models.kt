package com.reading.platform.app.data

/** 统一响应外壳 {code, message, data, traceId} */
data class Envelope<T>(
    val code: Int = -1,
    val message: String? = null,
    val data: T? = null,
    val traceId: String? = null
)

data class PageData<T>(
    val list: List<T> = emptyList(),
    val total: Long = 0,
    val page: Long = 1,
    val size: Long = 20,
    val hasMore: Boolean = false
)

data class AuthData(
    val token: String = "",
    val expiresIn: Long = 0,
    val userId: String? = null,
    val userType: String? = null,
    val nickname: String? = null
)

data class BookItem(
    val id: String = "",
    val title: String = "",
    val author: String = "",
    val coverUrl: String? = null,
    val categoryId: String? = null,
    val categoryName: String? = null,
    val format: String? = null,
    val wordCount: Int? = null,
    val chapterCount: Int = 0,
    val readCount: Int? = null,
    /** 0 官方书库，1 用户上传（审核通过） */
    val sourceType: Int? = null,
    /** 年代/题材：CLASSIC 古籍 / MODERN 近现代中文 / TRANSLATED 译著，可空 */
    val era: String? = null,
    /** 列表用简介（截断），明细列表展示 */
    val summary: String? = null
)

data class CategoryNode(
    val id: String = "",
    val name: String = "",
    val parentId: String = "0",
    val children: List<CategoryNode> = emptyList()
)

data class BookDetail(
    val id: String = "",
    val title: String = "",
    val author: String = "",
    val coverUrl: String? = null,
    val categoryName: String? = null,
    val summary: String? = null,
    val publisher: String? = null,
    val copyrightSource: String? = null,
    val format: String? = null,
    val fileSize: Long? = null,
    val wordCount: Int? = null,
    val chapterCount: Int = 0,
    val trialChapters: Int = 0,
    val readCount: Int? = null,
    val sourceType: Int? = null,
    val updatedAt: String? = null,
    /** 是否已在书架，由详情接口直接返回，客户端不再拉全量书架判断 */
    val inShelf: Boolean = false,
    /** 我的阅读进度，未读过为 null */
    val myProgress: ProgressData? = null
)

data class Chapter(
    val chapterNo: Int = 0,
    val title: String = "",
    val charCount: Int? = null,
    val locked: Boolean = false
)

data class ChapterContent(
    val bookId: String = "",
    val chapterNo: Int = 0,
    val title: String = "",
    val contentUrl: String? = null,
    val expireSeconds: Long = 0,
    val charCount: Int? = null,
    val locked: Boolean = false
)

data class ShelfItem(
    val shelfId: String = "",
    val bookId: String = "",
    val title: String = "",
    val author: String = "",
    val coverUrl: String? = null,
    val format: String? = null,
    val chapterCount: Int = 0,
    val lastChapterNo: Int? = null,
    val lastPosition: String? = null,
    val progressPct: String? = null,
    val lastReadAt: String? = null,
    val addedAt: String? = null
)

data class ProgressData(
    val bookId: String? = null,
    val contentType: String? = null,
    val contentId: String? = null,
    val chapterNo: Int? = null,
    val position: String? = null,
    val progressPct: String? = null,
    val lastReadAt: String? = null
)

/** 书架聚合条目：图书与原创同构，badge = ORIGIN / UPLOAD / NONE */
data class ShelfEntry(
    val contentType: String = "BOOK",
    val contentId: String = "",
    val title: String = "",
    val author: String? = null,
    val coverUrl: String? = null,
    val badge: String = "NONE",
    val genre: String? = null,
    val genreName: String? = null,
    val format: String? = null,
    val chapterNo: Int? = null,
    val chapterCount: Int = 0,
    val progressPct: String? = null,
    val finished: Boolean = false,
    val lastReadAt: String? = null,
    /** 加入书架的时间（服务端 addedAt），书架「最近加入」排序用 */
    val addedAt: String? = null
)

data class ShelfAll(
    val total: Int = 0,
    val items: List<ShelfEntry> = emptyList()
)

data class BookmarkItem(
    val id: String = "",
    val bookId: String = "",
    val bookTitle: String? = null,
    val chapterNo: Int = 0,
    val position: String? = null,
    val title: String? = null,
    val createdAt: String? = null
)

data class NoteItem(
    val id: String = "",
    val bookId: String = "",
    val bookTitle: String? = null,
    val chapterNo: Int = 0,
    val anchor: String? = null,
    val highlightText: String? = null,
    val comment: String? = null,
    val color: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

/** 服务端下载台账任务 */
data class DownloadTask(
    val taskId: String = "",
    val bookId: String = "",
    val title: String = "",
    val author: String? = null,
    val coverUrl: String? = null,
    val format: String? = null,
    val status: String = "RUNNING",
    val totalSize: Long = 0,
    val downloadedSize: Long = 0,
    val url: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

/** 本机已下载书籍清单条目（本地索引） */
data class DownloadedBook(
    val bookId: String = "",
    val title: String = "",
    val author: String? = null,
    val coverUrl: String? = null,
    val format: String? = null,
    val size: Long = 0,
    val fileName: String = "",
    val savedAt: Long = 0,
    val status: String = "DOWNLOADED"
)

data class HomeSection(
    val categoryId: String = "",
    val categoryName: String = "",
    val books: List<BookItem> = emptyList()
)

/** 书城「原创」分区：key = latest / short */
data class OriginSection(
    val key: String = "",
    val name: String = "",
    val items: List<StoryItem> = emptyList()
)

data class HomeData(
    val recommended: List<BookItem> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val originSections: List<OriginSection> = emptyList()
)

data class ReviewItem(
    val id: String = "",
    val bookId: String = "",
    val bookTitle: String? = null,
    val bookCover: String? = null,
    val nickname: String = "",
    val rating: Int = 5,
    val content: String = "",
    val likeCount: Int = 0,
    val mine: Boolean = false,
    val createdAt: String? = null
)

data class RatingSummary(
    val avg: Float = 0f,
    val count: Int = 0,
    /** 5→1 星各自条数 */
    val stars: List<Int> = emptyList()
)

/** 投稿临时上传结果 */
data class TempUpload(
    val fileKey: String = "",
    val fileName: String? = null,
    val fileSize: Long? = null,
    val format: String? = null,
    val fileHash: String? = null
)

/** 投稿列表项 */
data class SubmissionItem(
    val id: String = "",
    val title: String = "",
    val author: String = "",
    val categoryId: String? = null,
    val categoryName: String? = null,
    val format: String? = null,
    val fileSize: Long = 0,
    val wordCount: Int = 0,
    val chapterCount: Int = 0,
    val status: String = "",
    val statusName: String = "",
    /** BOOK_UPLOAD 上传整本图书，后续扩展写作投稿 */
    val kind: String? = null,
    val rejectReason: String? = null,
    val bookId: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)
// ---------------- 原创故事（v1.3） ----------------

data class StoryItem(
    val id: String = "",
    val title: String = "",
    val summary: String? = null,
    val categoryName: String? = null,
    val status: String = "",
    val statusName: String = "",
    /** SHORT/SERIAL/ESSAY/POETRY/SCRIPT */
    val genre: String? = null,
    val genreName: String? = null,
    /** SINGLE 单篇 / MULTI 多章 */
    val form: String? = null,
    /** 原创固定 ORIGIN */
    val badge: String? = null,
    val chapterCount: Int = 0,
    val wordCount: Int = 0,
    val readCount: Int = 0,
    /** 当前用户是否已加入书架 */
    val inShelf: Boolean = false,
    val lastChapterAt: String? = null,
    val createdAt: String? = null
)

data class StoryChapterItem(
    val id: String = "",
    val chapterNo: Int = 0,
    val title: String = "",
    val charCount: Int = 0,
    val status: String = "",
    val statusName: String = "",
    val updatedAt: String? = null
)

data class StoryDetail(
    val id: String = "",
    val title: String = "",
    val summary: String? = null,
    val categoryName: String? = null,
    val status: String = "",
    val statusName: String = "",
    val reviewStatus: String = "",
    val chapterCount: Int = 0,
    val wordCount: Int = 0,
    val readCount: Int = 0,
    /** 当前用户是否已加入书架 */
    val inShelf: Boolean = false,
    val own: Boolean = false,
    val authorNickname: String? = null,
    val lastChapterAt: String? = null,
    val createdAt: String? = null,
    val chapters: List<StoryChapterItem> = emptyList()
)

data class StoryChapterContent(
    val storyId: String = "",
    val chapterNo: String = "",
    val title: String = "",
    val content: String = "",
    val charCount: Int = 0,
    val status: String? = null,
    val prevChapterNo: String? = null,
    val nextChapterNo: String? = null
)

data class PublishResult(
    val status: String = "",
    val message: String? = null,
    val riskHits: List<String> = emptyList()
)

/** 跨类型搜索的一段结果 */
data class SearchBlock<T>(
    val total: Long = 0,
    val list: List<T> = emptyList()
)

data class SearchResult(
    val books: SearchBlock<BookItem> = SearchBlock(),
    val stories: SearchBlock<StoryItem> = SearchBlock()
)

/** 版本检查结果：hasUpdate=false 时其余展示字段可为空 */
data class ReleaseCheck(
    val hasUpdate: Boolean = false,
    val latestVersionCode: Int? = null,
    val latestVersionName: String? = null,
    val downloadUrl: String? = null,
    val releaseNotes: String? = null,
    val forceUpdate: Boolean = false,
    val qrUrl: String? = null
)
