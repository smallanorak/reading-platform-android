package com.reading.platform.app.reader

import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipFile

/**
 * 本地书籍解析：把 TXT / EPUB / MOBI 拆成「章」，交给内置阅读器排版。
 *
 * 为什么要在客户端解析：服务端只把 EPUB 转成章节，PDF 只有原文件，MOBI/TXT
 * 根本进不来；而用户手里真正想读的往往就是这些本地文件。放在客户端解析，
 * 下载完就能读，不必等后台重新入库。
 */
object LocalBookParser {

    data class LocalChapter(
        val index: Int,
        val title: String,
        /** 已经是可以直接塞进 WebView 的 HTML 片段 */
        val html: String
    )

    private const val MAX_SINGLE_CHAPTER = 6000

    private val CHAPTER_RE = Regex(
        "^\\s*(第\\s*[0-9一二三四五六七八九十百千零两]{1,8}\\s*[章回节卷篇][^\\n]{0,40})$",
        RegexOption.MULTILINE
    )

    /** 按扩展名分派；不认识的格式按纯文本尝试 */
    fun parse(file: File): List<LocalChapter> {
        val ext = file.extension.lowercase()
        return when (ext) {
            "epub" -> parseEpub(file)
            "mobi", "azw", "azw3", "prc" -> parseMobi(file)
            else -> parseTxt(file)
        }
    }

    fun isSupported(fileName: String): Boolean = when (fileName.substringAfterLast('.', "").lowercase()) {
        "txt", "epub", "mobi", "azw", "azw3", "prc" -> true
        else -> false
    }

    // ---------------------------------------------------------------- TXT

    private fun parseTxt(file: File): List<LocalChapter> {
        val bytes = file.readBytes()
        val text = decodeSmart(bytes)
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return splitChapters(normalized) { raw -> toParagraphHtml(raw) }
    }

    /**
     * 纯文本段落化：空行一定断段；否则攒够一段（≥60 字）且正好停在句号/问号/叹号上才断，
     * 这样「一行一句」的排版不会被拆成碎片，硬折行的长段也不会粘成一坨。
     */
    private fun toParagraphHtml(raw: String): String {
        val sb = StringBuilder()
        val buf = StringBuilder()
        fun flush() {
            val t = buf.toString().trim()
            if (t.isNotEmpty()) sb.append("<p>").append(escape(t)).append("</p>")
            buf.setLength(0)
        }
        raw.replace("\r\n", "\n").split('\n').forEach { line ->
            val t = line.trim()
            if (t.isEmpty()) {
                flush()
                return@forEach
            }
            buf.append(t)
            val end = buf.lastOrNull()
            if (buf.length >= 60 && (end == '。' || end == '！' || end == '？' || end == '…')) flush()
        }
        flush()
        return sb.toString()
    }

    /**
     * 中文 TXT 常见 UTF-8 与 GBK 混用：先按 UTF-8 严格解码，失败再回落 GBK，
     * 避免整本书变成乱码方块。
     */
    fun decodeSmart(bytes: ByteArray): String {
        val utf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
        if (utf8 != null && !utf8.contains('\uFFFD')) return utf8
        val gbk = runCatching { String(bytes, Charset.forName("GBK")) }.getOrNull()
        return if (gbk != null && gbk.count { it == '\uFFFD' } < (utf8?.count { it == '\uFFFD' } ?: Int.MAX_VALUE)) gbk
        else utf8 ?: String(bytes, Charsets.UTF_8)
    }

    /** 命中「第X章」就按章切；不足 3 段说明不是章节体，按长度兜底切块 */
    private fun splitChapters(text: String, toHtml: (String) -> String): List<LocalChapter> {
        val matches = CHAPTER_RE.findAll(text).toList()
        if (matches.size >= 3) {
            val chapters = mutableListOf<LocalChapter>()
            matches.forEachIndexed { i, m ->
                val start = m.range.first
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
                val title = m.value.trim()
                val body = text.substring(start + m.value.length, end)
                chapters.add(LocalChapter(i, title, toHtml(body)))
            }
            return chapters.filter { it.html.isNotBlank() || true }
        }
        // 无章节：按段落累积到 6000 字以内切块，保证单页渲染不卡
        val chunks = mutableListOf<String>()
        val sb = StringBuilder()
        text.split('\n').forEach { line ->
            if (sb.length + line.length > MAX_SINGLE_CHAPTER && sb.isNotEmpty()) {
                chunks.add(sb.toString())
                sb.setLength(0)
            }
            sb.append(line).append('\n')
        }
        if (sb.isNotBlank()) chunks.add(sb.toString())
        if (chunks.isEmpty()) return emptyList()
        return chunks.mapIndexed { i, chunk ->
            LocalChapter(i, if (i == 0) "正文" else "续 ${i + 1}", toHtml(chunk))
        }
    }

    // ---------------------------------------------------------------- EPUB

    private fun parseEpub(file: File): List<LocalChapter> {
        ZipFile(file).use { zip ->
            val container = zip.entries().asSequence().firstOrNull { it.name == "META-INF/container.xml" }
                ?: return fallbackPlain(file)
            val containerXml = zip.getInputStream(container).readBytes().toString(Charsets.UTF_8)
            val opfPath = Regex("full-path=\"([^\"]+)\"").find(containerXml)?.groupValues?.get(1)
                ?: return fallbackPlain(file)
            val opfEntry = zip.getEntry(opfPath) ?: return fallbackPlain(file)
            val opf = zip.getInputStream(opfEntry).readBytes().toString(Charsets.UTF_8)

            // manifest: id -> href
            val manifest = HashMap<String, String>()
            Regex("<item\\b[^>]*>").findAll(opf).forEach { m ->
                val tag = m.value
                val id = Regex("id=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@forEach
                val href = Regex("href=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@forEach
                manifest[id] = href
            }
            val baseDir = opfPath.substringBeforeLast('/', "")
            val ordered = Regex("<itemref\\b[^>]*idref=\"([^\"]+)\"").findAll(opf)
                .mapNotNull { manifest[it.groupValues[1]] }
                .toList()
            val hrefs = if (ordered.isNotEmpty()) ordered else manifest.values.toList()

            val chapters = mutableListOf<LocalChapter>()
            hrefs.forEach { href ->
                val full = if (baseDir.isEmpty()) href else "$baseDir/$href"
                val entry = zip.getEntry(full) ?: zip.getEntry(href) ?: return@forEach
                val raw = zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8)
                val title = Regex("<title>([^<]{1,80})</title>", RegexOption.IGNORE_CASE)
                    .find(raw)?.groupValues?.get(1)?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
                    ?: Regex("<h[1-3][^>]*>([^<]{1,60})</h[1-3]>", RegexOption.IGNORE_CASE)
                        .find(raw)?.groupValues?.get(1)?.trim()
                    ?: "第 ${chapters.size + 1} 节"
                val body = extractBody(raw)
                if (body.isBlank()) return@forEach
                chapters.add(LocalChapter(chapters.size, title, body))
            }
            return if (chapters.isEmpty()) fallbackPlain(file) else chapters
        }
    }

    /** 取 <body> 内部；没有 body 就整段给 WebView（xhtml 也能正常渲染） */
    private fun extractBody(xhtml: String): String {
        val bodyMatch = Regex("<body[^>]*>([\\s\\S]*)</body>", RegexOption.IGNORE_CASE).find(xhtml)
        val body = bodyMatch?.groupValues?.get(1) ?: xhtml
        return body
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("xmlns(:\\w+)?=\"[^\"]*\""), "")
            .trim()
    }

    private fun fallbackPlain(file: File): List<LocalChapter> =
        listOf(LocalChapter(0, "正文", "<p>这本书的内容无法解析，可能带加密或使用了不支持的排版格式。</p>"))

    // ---------------------------------------------------------------- MOBI

    private fun parseMobi(file: File): List<LocalChapter> {
        val data = file.readBytes()
        if (data.size < 100) return fallbackPlain(file)
        val recordCount = u16(data, 76)
        if (recordCount <= 1) return fallbackPlain(file)
        val offsets = IntArray(recordCount) { i -> u32(data, 78 + i * 8) }
        val record0Start = offsets[0]
        val record0End = if (recordCount > 1) offsets[1] else data.size
        val r0 = data.copyOfRange(record0Start, minOf(record0End, data.size))
        if (r0.size < 32) return fallbackPlain(file)

        val compression = u16(r0, 0)
        val textLength = u32(r0, 4)
        val textRecordCount = u16(r0, 8)

        // MOBI header：magic 在 record0 偏移 16
        var charset = Charsets.UTF_8
        var extraDataFlags = 0
        if (r0.size > 32 && String(r0, 16, 4, Charsets.US_ASCII) == "MOBI") {
            val encoding = u32(r0, 28)
            charset = when (encoding) {
                1252 -> Charset.forName("windows-1252")
                936 -> Charset.forName("GBK")
                65001 -> Charsets.UTF_8
                else -> Charsets.UTF_8
            }
            // extra data flags 位于 record0 偏移 0xF2（KindleUnpack 同口径）。
            // 早期文件 headerLen 只有 232，但这个字段照样存在，不能用 headerLen 做判断
            if (r0.size > 0xF4) extraDataFlags = u16(r0, 0xF2) and 0x07FF
        }

        val out = java.io.ByteArrayOutputStream(maxOf(textLength, 1024))
        for (i in 1..textRecordCount) {
            if (i >= recordCount) break
            val s = offsets[i]
            val e = if (i + 1 < recordCount) offsets[i + 1] else data.size
            if (s < 0 || e <= s || e > data.size) continue
            var rec = data.copyOfRange(s, e)
            rec = trimTrailingEntries(rec, extraDataFlags)
            val plain: ByteArray = when (compression) {
                1 -> rec
                2 -> try {
                    decompressPalmDoc(rec)
                } catch (t: Throwable) {
                    // 单条记录坏了就跳过，别让整本书打不开
                    continue
                }
                else -> return fallbackPlain(file) // HUFF/CDIC 压缩暂不支持
            }
            out.write(plain)
        }
        val text = String(out.toByteArray(), charset)
        val plainText = htmlToText(text)
        if (plainText.isBlank()) return fallbackPlain(file)
        return splitChapters(plainText) { raw -> toParagraphHtml(raw) }
    }

    private fun u16(b: ByteArray, off: Int): Int =
        if (off + 1 >= b.size) 0 else ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun u32(b: ByteArray, off: Int): Int =
        if (off + 3 >= b.size) 0
        else ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)

    /**
     * 文本记录末尾会带若干「额外数据」（kindle 生成器的多字节重叠等），长度由 extraDataFlags 描述。
     * 算法与 KindleUnpack 的 getSizeOfTrailingDataEntries 一致；裁不干净会出现整段乱码，
     * 所以这里按规范逐位处理，而不是粗略砍尾部。
     */
    private fun trimTrailingEntries(rec: ByteArray, flags: Int): ByteArray {
        if (rec.isEmpty() || flags == 0) return rec
        var num = 0
        var testFlags = flags shr 1
        while (testFlags != 0) {
            if (testFlags and 1 != 0) {
                // 变长整数：从尾部反向读取，遇到高位置 1 的字节结束
                var size = rec.size - num
                var bitpos = 0
                var value = 0
                while (size > 0) {
                    val v = rec[size - 1].toInt() and 0xFF
                    value = value or ((v and 0x7F) shl bitpos)
                    bitpos += 7
                    size--
                    if (v and 0x80 != 0 || bitpos >= 28 || size == 0) break
                }
                num += value
            }
            testFlags = testFlags shr 1
        }
        if (flags and 1 != 0) {
            val idx = rec.size - num - 1
            if (idx in rec.indices) num += (rec[idx].toInt() and 0x3) + 1
        }
        if (num <= 0 || num >= rec.size) return rec
        return rec.copyOfRange(0, rec.size - num)
    }

    /** PalmDOC LZ77 解压 */
    private fun decompressPalmDoc(src: ByteArray): ByteArray {
        var out = ByteArray(maxOf(src.size * 3, 4096))
        var len = 0

        fun ensure(extra: Int) {
            if (len + extra <= out.size) return
            var size = out.size
            while (size < len + extra) size *= 2
            out = out.copyOf(size)
        }

        fun push(byte: Int) {
            ensure(1)
            out[len++] = byte.toByte()
        }

        var i = 0
        while (i < src.size) {
            val c = src[i].toInt() and 0xFF
            i++
            when {
                c == 0 -> push(0)
                c in 0x09..0x7F -> push(c)
                c in 0x01..0x08 -> {
                    repeat(c) { if (i < src.size) push(src[i++].toInt() and 0xFF) }
                }
                c in 0x80..0xBF -> {
                    if (i >= src.size) break
                    val c2 = src[i].toInt() and 0xFF
                    i++
                    // PalmDOC 回溯：距离 11 位、长度 3 位，拼法不能写成 (c shl 8) or c2
                    val distance = ((c and 0x3F) shl 5) or (c2 shr 3)
                    val length = (c2 and 0x07) + 3
                    if (distance <= 0 || distance > len) continue
                    val start = len - distance
                    ensure(length)
                    for (k in 0 until length) {
                        out[len] = out[start + (k % distance)]
                        len++
                    }
                }
                else -> {
                    // 0xC0..0xFF：空格 + (c XOR 0x80)
                    push(' '.code)
                    push(c xor 0x80)
                }
            }
        }
        return out.copyOf(len)
    }

    /** MOBI 正文是 HTML（且常见 GBK 乱码实体），这里粗粒转成带段落的纯文本 */
    private fun htmlToText(html: String): String {
        var s = html
        s = Regex("<(script|style)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE).replace(s, "")
        // 段落标签留空行、换行标签保留单换行：后面的段落化才能识别真实段落边界
        s = Regex("</?(p|div|h[1-6]|li|tr|blockquote)\\b[^>]*>", RegexOption.IGNORE_CASE).replace(s, "\n\n")
        s = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE).replace(s, "\n")
        s = Regex("<[^>]+>").replace(s, "")
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        s = Regex("&[a-zA-Z]{2,8};").replace(s, " ")
        // 折叠 3 个以上空行
        s = Regex("[ \\t]+\\n").replace(s, "\n")
        s = Regex("\\n{3,}").replace(s, "\n\n")
        return s.trim()
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}