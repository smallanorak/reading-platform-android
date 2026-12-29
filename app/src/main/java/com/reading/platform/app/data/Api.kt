package com.reading.platform.app.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.reading.platform.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.lang.reflect.Type
import java.net.URI
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, override val message: String) : IOException(message)

/**
 * 读书网 C 端接口。所有方法返回可空 data，业务错误抛 [ApiException]。
 */
object Api {

    private val gson = Gson()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val baseUrl: String = BuildConfig.API_BASE.trimEnd('/')
    private val host: String = runCatching {
        val uri = URI(baseUrl)
        "${uri.scheme}://${uri.authority}"
    }.getOrDefault("https://www.nohub.site")

    /** 后端返回的封面/正文地址可能是相对路径，这里补全为绝对地址 */
    fun absolute(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return if (url.startsWith("http")) url else host + url
    }

    private fun envelopeType(type: Type): Type =
        TypeToken.getParameterized(Envelope::class.java, type).type

    private suspend fun <T> call(method: String, path: String, body: Any?, dataType: Type): T? =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(if (path.startsWith("http")) path else baseUrl + path)
            Session.token()?.let { builder.header("Authorization", "Bearer $it") }
            val payload = body?.let { gson.toJson(it).toRequestBody(jsonType) }
            when (method) {
                "GET" -> builder.get()
                "POST" -> builder.post(payload ?: ByteArray(0).toRequestBody(jsonType))
                "PUT" -> builder.put(payload ?: ByteArray(0).toRequestBody(jsonType))
                "PATCH" -> builder.patch(payload ?: ByteArray(0).toRequestBody(jsonType))
                "DELETE" -> builder.delete()
                else -> error("unsupported method $method")
            }
            client.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) {
                    if (resp.isSuccessful) return@withContext null
                    throw ApiException(resp.code, "HTTP ${resp.code}")
                }
                val env: Envelope<T> = gson.fromJson(text, envelopeType(dataType))
                if (env == null) throw ApiException(resp.code, "响应解析失败")
                if (env.code != 0) throw ApiException(env.code, env.message ?: "请求失败")
                env.data
            }
        }

    private suspend fun postVoid(path: String, body: Any? = null) {
        call<Any>("POST", path, body, Any::class.java)
    }

    // ---------- 账号 ----------

    suspend fun guest(): AuthData? = call(
        "POST", "/app/auth/guest",
        mapOf("deviceId" to Session.deviceId(), "os" to "android", "appVersion" to BuildConfig.VERSION_NAME),
        AuthData::class.java
    )

    suspend fun register(nickname: String): AuthData? = call(
        "POST", "/app/auth/register",
        mapOf("nickname" to nickname, "deviceId" to Session.deviceId()),
        AuthData::class.java
    )

    /** 手机号 + 密码注册，成功后立刻拿到 token */
    suspend fun registerByPhone(phone: String, password: String, nickname: String?): AuthData? = call(
        "POST", "/app/auth/register-phone",
        buildMap {
            put("phone", phone)
            put("password", password)
            put("deviceId", Session.deviceId())
            if (!nickname.isNullOrBlank()) put("nickname", nickname)
        },
        AuthData::class.java
    )

    /** 手机号 + 密码登录 */
    suspend fun loginByPhone(phone: String, password: String): AuthData? = call(
        "POST", "/app/auth/login",
        mapOf("phone" to phone, "password" to password, "deviceId" to Session.deviceId()),
        AuthData::class.java
    )

    /** 修改密码 */
    suspend fun changePassword(oldPassword: String, newPassword: String) {
        postVoid("/app/auth/password", mapOf("oldPassword" to oldPassword, "newPassword" to newPassword))
    }

    // ---------- 书城 ----------

    suspend fun books(keyword: String?, categoryId: String?, page: Int, size: Int = 20, era: String? = null): PageData<BookItem>? {
        val sb = StringBuilder("/app/books?page=$page&size=$size")
        if (!keyword.isNullOrBlank()) sb.append("&keyword=").append(java.net.URLEncoder.encode(keyword, "UTF-8"))
        if (!categoryId.isNullOrBlank()) sb.append("&categoryId=").append(categoryId)
        if (!era.isNullOrBlank()) sb.append("&era=").append(java.net.URLEncoder.encode(era, "UTF-8"))
        return call("GET", sb.toString(), null, TypeToken.getParameterized(PageData::class.java, BookItem::class.java).type)
    }

    /** 版本检查：current 传本地 versionCode，服务端比对最新已发布版本 */
    suspend fun checkRelease(current: Int): ReleaseCheck? =
        call("GET", "/app/release/latest?current=$current&os=android", null, ReleaseCheck::class.java)

    suspend fun categories(): List<CategoryNode>? =
        call("GET", "/app/categories", null, TypeToken.getParameterized(List::class.java, CategoryNode::class.java).type)

    suspend fun detail(id: String): BookDetail? = call("GET", "/app/books/$id", null, BookDetail::class.java)

    suspend fun chapters(id: String): List<Chapter>? =
        call("GET", "/app/books/$id/chapters", null, TypeToken.getParameterized(List::class.java, Chapter::class.java).type)

    suspend fun chapter(id: String, no: Int): ChapterContent? =
        call("GET", "/app/books/$id/chapters/$no", null, ChapterContent::class.java)

    // ---------- 离线下载台账 ----------

    suspend fun createDownload(bookId: String): DownloadTask? =
        call("POST", "/app/downloads", mapOf("bookId" to bookId), DownloadTask::class.java)

    suspend fun downloads(): List<DownloadTask>? =
        call("GET", "/app/downloads", null, TypeToken.getParameterized(List::class.java, DownloadTask::class.java).type)

    suspend fun reportDownload(taskId: String, status: String?, downloadedSize: Long?) =
        call<Any>("PATCH", "/app/downloads/$taskId",
            mapOf("status" to status, "downloadedSize" to downloadedSize), Any::class.java)

    suspend fun deleteDownload(taskId: String) =
        call<Any>("DELETE", "/app/downloads/$taskId", null, Any::class.java)

    suspend fun home(): HomeData? = call("GET", "/app/home", null, HomeData::class.java)

    // ---------- 书评 / 读书心得 ----------

    suspend fun reviews(bookId: String, page: Int = 1, size: Int = 10, sort: String = "latest"): PageData<ReviewItem>? = call(
        "GET", "/app/books/$bookId/reviews?page=$page&size=$size&sort=$sort", null,
        TypeToken.getParameterized(PageData::class.java, ReviewItem::class.java).type
    )

    suspend fun ratingSummary(bookId: String): RatingSummary? =
        call("GET", "/app/books/$bookId/reviews/summary", null, RatingSummary::class.java)

    suspend fun saveReview(bookId: String, rating: Int, content: String): String? = call(
        "POST", "/app/books/$bookId/reviews", mapOf("rating" to rating, "content" to content),
        String::class.java
    )

    suspend fun myReviews(page: Int = 1, size: Int = 20): PageData<ReviewItem>? = call(
        "GET", "/app/reviews/mine?page=$page&size=$size", null,
        TypeToken.getParameterized(PageData::class.java, ReviewItem::class.java).type
    )

    suspend fun deleteReview(id: String) {
        call<Any>("DELETE", "/app/reviews/$id", null, Any::class.java)
    }

    // ---------- 内容举报 ----------

    suspend fun report(targetType: String, targetId: String, reasonType: String, reason: String? = null) {
        call<Any>(
            "POST", "/app/reports",
            mapOf("targetType" to targetType, "targetId" to targetId,
                "reasonType" to reasonType, "reason" to reason),
            Any::class.java
        )
    }

    suspend fun reportChapter(storyId: String, chapterNo: Int, reasonType: String, reason: String? = null) {
        call<Any>(
            "POST", "/app/reports/chapter",
            mapOf("storyId" to storyId, "chapterNo" to chapterNo,
                "reasonType" to reasonType, "reason" to reason),
            Any::class.java
        )
    }

    // ---------- 用户投稿 ----------

    private val uploadClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    /**
     * 上传投稿文件（multipart），返回临时 fileKey。大文件走独立超时的 client。
     */
    suspend fun uploadSubmissionFile(fileName: String, bytes: ByteArray): TempUpload? =
        withContext(Dispatchers.IO) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val builder = Request.Builder().url(baseUrl + "/app/submissions/upload").post(body)
            Session.token()?.let { builder.header("Authorization", "Bearer $it") }
            uploadClient.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) throw ApiException(resp.code, "HTTP ${resp.code}")
                val env: Envelope<TempUpload> = gson.fromJson(text, envelopeType(TempUpload::class.java))
                if (env == null) throw ApiException(resp.code, "响应解析失败")
                if (env.code != 0) throw ApiException(env.code, env.message ?: "上传失败")
                env.data
            }
        }

    suspend fun createSubmission(
        fileKey: String,
        title: String,
        author: String,
        categoryId: String,
        summary: String?,
        contact: String?
    ): String? = call("POST", "/app/submissions", mapOf(
        "fileKey" to fileKey,
        "title" to title,
        "author" to author,
        "categoryId" to categoryId,
        "summary" to summary,
        "contact" to contact,
        "copyrightOk" to true
    ), String::class.java)

    suspend fun mySubmissions(page: Int = 1, size: Int = 20): PageData<SubmissionItem>? = call(
        "GET", "/app/submissions/mine?page=$page&size=$size", null,
        TypeToken.getParameterized(PageData::class.java, SubmissionItem::class.java).type
    )

    suspend fun submissionDetail(id: String): SubmissionItem? =
        call("GET", "/app/submissions/$id", null, SubmissionItem::class.java)

    suspend fun resubmitSubmission(
        id: String,
        fileKey: String,
        title: String,
        author: String,
        categoryId: String,
        summary: String?,
        contact: String?
    ): String? = call("PUT", "/app/submissions/$id/resubmit", mapOf(
        "fileKey" to fileKey,
        "title" to title,
        "author" to author,
        "categoryId" to categoryId,
        "summary" to summary,
        "contact" to contact,
        "copyrightOk" to true
    ), String::class.java)

    suspend fun cancelSubmission(id: String) {
        call<Any>("DELETE", "/app/submissions/$id", null, Any::class.java)
    }

    // ---------- 个人书库 ----------

    suspend fun shelf(): List<ShelfItem>? =
        call("GET", "/app/shelf", null, TypeToken.getParameterized(List::class.java, ShelfItem::class.java).type)

    /** 1.8.0 书架聚合：图书 + 原创一列返回 */
    suspend fun shelfAll(): ShelfAll? = call("GET", "/app/shelf/all", null, ShelfAll::class.java)

    /** 最近阅读（不限是否已在书架）；书架只展示主动加入的内容，阅读历史走这里 */
    suspend fun recentReading(limit: Int = 10): List<ShelfEntry>? =
        call(
            "GET", "/app/reading/recent?limit=$limit", null,
            TypeToken.getParameterized(List::class.java, ShelfEntry::class.java).type
        )

    suspend fun addShelf(bookId: String) = postVoid("/app/shelf/$bookId")

    suspend fun removeShelf(bookId: String) {
        call<Any>("DELETE", "/app/shelf/$bookId", null, Any::class.java)
    }

    suspend fun progress(bookId: String): ProgressData? =
        call("GET", "/app/books/$bookId/progress", null, ProgressData::class.java)

    suspend fun saveProgress(bookId: String, chapterNo: Int, position: String, pct: Double): ProgressData? = call(
        "PUT", "/app/books/$bookId/progress",
        mapOf("chapterNo" to chapterNo, "position" to position, "progressPct" to String.format("%.2f", pct)),
        ProgressData::class.java
    )

    /** 通用进度读取，contentType = BOOK / STORY */
    suspend fun contentProgress(contentType: String, contentId: String): ProgressData? =
        call("GET", "/app/progress?contentType=$contentType&contentId=$contentId", null, ProgressData::class.java)

    /** 通用进度写入：原创只报 chapterNo，百分比由服务端按章节算 */
    suspend fun saveContentProgress(
        contentType: String,
        contentId: String,
        chapterNo: Int,
        pct: Double = 0.0
    ): ProgressData? = call(
        "PUT", "/app/progress",
        mapOf(
            "contentType" to contentType,
            "contentId" to contentId,
            "chapterNo" to chapterNo,
            "progressPct" to String.format("%.2f", pct)
        ),
        ProgressData::class.java
    )

    suspend fun bookmarks(bookId: String): List<BookmarkItem>? = call(
        "GET", "/app/bookmarks?bookId=$bookId", null,
        TypeToken.getParameterized(List::class.java, BookmarkItem::class.java).type
    )

    suspend fun addBookmark(bookId: String, chapterNo: Int, position: String, title: String?): String? =
        call("POST", "/app/bookmarks", mapOf(
            "bookId" to bookId,
            "chapterNo" to chapterNo,
            "position" to position,
            "title" to title
        ), String::class.java)

    suspend fun notes(bookId: String? = null): List<NoteItem>? {
        val path = if (bookId.isNullOrBlank()) "/app/notes" else "/app/notes?bookId=$bookId"
        return call("GET", path, null, TypeToken.getParameterized(List::class.java, NoteItem::class.java).type)
    }

    suspend fun addNote(
        bookId: String,
        chapterNo: Int,
        anchor: String,
        highlightText: String,
        comment: String?
    ): String? = call("POST", "/app/notes", mapOf(
        "bookId" to bookId,
        "chapterNo" to chapterNo,
        "anchor" to anchor,
        "highlightText" to highlightText.take(2000),
        "comment" to comment,
        "color" to "yellow"
    ), String::class.java)
    // ---------------- 原创故事（v1.3） ----------------

    suspend fun stories(page: Int, size: Int, categoryId: String? = null, keyword: String? = null): PageData<StoryItem>? {
        val q = StringBuilder("/app/stories?page=$page&size=$size")
        if (!categoryId.isNullOrBlank()) q.append("&categoryId=$categoryId")
        if (!keyword.isNullOrBlank()) q.append("&keyword=${java.net.URLEncoder.encode(keyword, "UTF-8")}")
        return call("GET", q.toString(), null, TypeToken.getParameterized(PageData::class.java, StoryItem::class.java).type)
    }

    /** 原创频道列表：genre 体裁、status SERIALIZING/FINISHED、sort latest/hot */
    suspend fun originStories(
        page: Int,
        size: Int = 20,
        genre: String? = null,
        status: String? = null,
        sort: String? = "latest"
    ): PageData<StoryItem>? {
        val q = StringBuilder("/app/stories?page=$page&size=$size")
        if (!genre.isNullOrBlank()) q.append("&genre=").append(genre)
        if (!status.isNullOrBlank()) q.append("&status=").append(status)
        if (!sort.isNullOrBlank()) q.append("&sort=").append(sort)
        return call("GET", q.toString(), null, TypeToken.getParameterized(PageData::class.java, StoryItem::class.java).type)
    }

    /** 跨类型搜索：图书与原创分两段返回 */
    suspend fun search(keyword: String, bookSize: Int = 12, storySize: Int = 3): SearchResult? {
        val kw = java.net.URLEncoder.encode(keyword, "UTF-8")
        return call("GET", "/app/search?keyword=$kw&bookSize=$bookSize&storySize=$storySize", null, SearchResult::class.java)
    }

    suspend fun storyDetail(id: String): StoryDetail? = call("GET", "/app/stories/$id", null, StoryDetail::class.java)

    suspend fun storyChapter(id: String, no: Int): StoryChapterContent? =
        call("GET", "/app/stories/$id/chapters/$no", null, StoryChapterContent::class.java)

    suspend fun myStories(page: Int, size: Int, status: String? = null): PageData<StoryItem>? {
        val q = StringBuilder("/app/stories/mine?page=$page&size=$size")
        if (!status.isNullOrBlank()) q.append("&status=").append(status)
        return call("GET", q.toString(), null,
            TypeToken.getParameterized(PageData::class.java, StoryItem::class.java).type)
    }

    suspend fun createStory(title: String, summary: String?, categoryId: String?): String? =
        call("POST", "/app/stories", mapOf("title" to title, "summary" to summary, "categoryId" to categoryId), String::class.java)

    suspend fun updateStory(id: String, title: String, summary: String?, categoryId: String?): Any? =
        call("PUT", "/app/stories/$id", mapOf("title" to title, "summary" to summary, "categoryId" to categoryId), Any::class.java)

    suspend fun deleteStory(id: String): Any? = call("DELETE", "/app/stories/$id", null, Any::class.java)

    suspend fun finishStory(id: String): Any? = call("POST", "/app/stories/$id/finish", null, Any::class.java)

    suspend fun saveNewChapter(storyId: String, title: String, content: String): Int? =
        call("POST", "/app/stories/$storyId/chapters", mapOf("title" to title, "content" to content), Integer::class.java)

    suspend fun saveChapter(storyId: String, no: Int, title: String, content: String): Int? =
        call("PUT", "/app/stories/$storyId/chapters/$no", mapOf("title" to title, "content" to content), Integer::class.java)

    suspend fun publishChapter(storyId: String, no: Int): PublishResult? =
        call("POST", "/app/stories/$storyId/chapters/$no/publish", null, PublishResult::class.java)

    suspend fun deleteChapter(storyId: String, no: Int): Any? =
        call("DELETE", "/app/stories/$storyId/chapters/$no", null, Any::class.java)

    /** 原创加入书架：与图书同一语义，只有用户主动加入才进书架 */
    suspend fun addStoryToShelf(id: String): Any? =
        call("POST", "/app/shelf/stories/$id", null, Any::class.java)

    suspend fun removeStoryFromShelf(id: String): Any? =
        call("DELETE", "/app/shelf/stories/$id", null, Any::class.java)
}
