package com.example.importer

import com.example.text.SentenceSplitter
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * EPUB 解析器（使用 ZipFile 随机读取，低内存支持大文件）：
 * 正确解析 container.xml -> OPF manifest/spine -> NCX/Nav 目录，
 * 并清理 HTML 标签、脚本、样式、图片说明与页眉页脚。
 */
object EpubBookParser {

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String
    )

    private val REMOVE_BLOCK_TAGS_REGEX = Regex(
        """<(script|style|head|svg|noscript|figure|figcaption|nav|header|footer|aside)\b[^>]*>.*?</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val HTML_COMMENT_REGEX = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val SELF_CLOSING_NOISE_REGEX = Regex("""<(img|image|video|audio|source|iframe|object|embed)\b[^>]*/?>""", RegexOption.IGNORE_CASE)
    private val TITLE_TAG_REGEX = Regex("""<title\b[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val HEADING_TAG_REGEX = Regex("""<h[1-3]\b[^>]*>(.*?)</h[1-3]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BLOCK_BREAK_REGEX = Regex("""</?(p|div|br|h[1-6]|li|tr|blockquote|section|article|hr)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ANY_TAG_REGEX = Regex("""<[^>]+>""")
    private val NUMERIC_ENTITY_DEC = Regex("""&#(\d+);""")
    private val NUMERIC_ENTITY_HEX = Regex("""&#[xX]([0-9a-fA-F]+);""")

    fun parse(
        epubFile: File,
        fallbackTitle: String,
        chaptersDir: File,
        onProgress: (stage: String, percent: Int) -> Unit
    ): ParsedBookResult {
        if (!chaptersDir.exists()) chaptersDir.mkdirs()

        onProgress("正在打开 EPUB 文件…", 10)
        ZipFile(epubFile).use { zip ->
            val entryMap = buildSafeEntryMap(zip)

            val containerEntry = findEntry(entryMap, "META-INF/container.xml")
                ?: throw IllegalArgumentException("无效的 EPUB 文件：缺少 META-INF/container.xml")

            val opfPath = zip.getInputStream(containerEntry).use { parseContainerOpfPath(it) }
                ?: throw IllegalArgumentException("无效的 EPUB 文件：无法定位 OPF 目录文件")

            val opfEntry = findEntry(entryMap, opfPath)
                ?: throw IllegalArgumentException("无效的 EPUB 文件：缺少 $opfPath")

            val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")

            onProgress("正在读取书籍目录结构…", 22)
            val opfData = zip.getInputStream(opfEntry).use { parseOpf(it) }

            val bookTitle = opfData.title.ifBlank { fallbackTitle }
            val bookAuthor = opfData.author

            // 解析目录标题映射（href 归一化 -> 标题）
            val tocTitleMap = HashMap<String, String>()
            // 1. 尝试 EPUB3 nav
            val navItem = opfData.manifest.values.firstOrNull {
                it.properties.contains("nav", ignoreCase = true)
            }
            if (navItem != null) {
                val navPath = resolveRelativePath(opfDir, navItem.href)
                findEntry(entryMap, navPath)?.let { entry ->
                    val navDir = navPath.substringBeforeLast('/', missingDelimiterValue = "")
                    val navHtml = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    parseNavTitles(navHtml, navDir, tocTitleMap)
                }
            }
            // 2. 尝试 NCX 目录
            val ncxItem = opfData.ncxId?.let { opfData.manifest[it] }
                ?: opfData.manifest.values.firstOrNull {
                    it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) ||
                        it.href.endsWith(".ncx", ignoreCase = true)
                }
            if (ncxItem != null) {
                val ncxPath = resolveRelativePath(opfDir, ncxItem.href)
                findEntry(entryMap, ncxPath)?.let { entry ->
                    val ncxDir = ncxPath.substringBeforeLast('/', missingDelimiterValue = "")
                    zip.getInputStream(entry).use { parseNcxTitles(it, ncxDir, tocTitleMap) }
                }
            }

            // 按 spine 顺序读取正文
            val spineIds = if (opfData.spineIds.isNotEmpty()) opfData.spineIds else {
                opfData.manifest.values
                    .filter { it.mediaType.contains("html", ignoreCase = true) }
                    .map { it.id }
            }

            if (spineIds.isEmpty()) {
                throw IllegalArgumentException("未能从 EPUB 中读取到章节内容")
            }

            val draftChapters = ArrayList<Pair<String, MutableList<String>>>()
            for ((idx, idref) in spineIds.withIndex()) {
                val item = opfData.manifest[idref] ?: continue
                if (!item.mediaType.contains("html", ignoreCase = true) &&
                    !item.href.endsWith(".xhtml", ignoreCase = true) &&
                    !item.href.endsWith(".html", ignoreCase = true) &&
                    !item.href.endsWith(".htm", ignoreCase = true)
                ) {
                    continue
                }
                if (item.properties.contains("nav", ignoreCase = true)) {
                    // 跳过导航目录本身页，避免朗读目录列表
                    continue
                }

                val pct = 30 + (((idx + 1).toFloat() / spineIds.size) * 45f).toInt()
                if (idx % 5 == 0 || idx == spineIds.lastIndex) {
                    onProgress("正在解析第 ${idx + 1}/${spineIds.size} 个章节…", pct.coerceIn(30, 75))
                }

                val chapterZipPath = resolveRelativePath(opfDir, item.href)
                val chapterEntry = findEntry(entryMap, chapterZipPath) ?: continue
                val rawBytes = zip.getInputStream(chapterEntry).use { it.readBytes() }
                val rawHtml = decodeHtmlBytes(rawBytes)

                val htmlTitle = extractTitleFromHtml(rawHtml)
                val cleanedLines = htmlToCleanedLines(rawHtml)
                if (cleanedLines.none { it.isNotEmpty() }) continue

                val normalizedKey = normalizePathKey(chapterZipPath)
                val resolvedTitle = tocTitleMap[normalizedKey]
                    ?: htmlTitle
                    ?: cleanedLines.firstOrNull { it.isNotEmpty() && it.length <= 40 }
                    ?: "第 ${draftChapters.size + 1} 章"

                draftChapters.add(resolvedTitle.trim().take(80) to cleanedLines)
            }

            if (draftChapters.isEmpty()) {
                throw IllegalArgumentException("EPUB 文件中未找到可朗读的正文文字")
            }

            if (draftChapters.size >= 4) {
                TextCleaner.removeRepeatedBoilerplate(draftChapters.map { it.second })
            }

            onProgress("正在保存章节（共 ${draftChapters.size} 章）…", 80)
            val chapterInfos = ArrayList<ParsedChapterInfo>(draftChapters.size)
            var totalChars = 0L

            for ((index, pair) in draftChapters.withIndex()) {
                val (title, lines) = pair
                val body = TextCleaner.joinCleanedParagraphs(lines)
                if (body.isEmpty()) continue

                val chIndex = chapterInfos.size
                val chFile = File(chaptersDir, "ch_%05d.txt".format(chIndex))
                chFile.writeText(body, Charsets.UTF_8)

                val sentenceCount = SentenceSplitter.split(body).size.coerceAtLeast(1)
                totalChars += body.length

                chapterInfos.add(
                    ParsedChapterInfo(
                        chapterIndex = chIndex,
                        title = title.ifBlank { "第 ${chIndex + 1} 章" },
                        contentFilePath = chFile.absolutePath,
                        charCount = body.length,
                        sentenceCount = sentenceCount
                    )
                )

                if (index % 10 == 0 || index == draftChapters.lastIndex) {
                    val pct = 80 + (((index + 1).toFloat() / draftChapters.size) * 18f).toInt()
                    onProgress("正在保存第 ${index + 1}/${draftChapters.size} 章…", pct.coerceIn(80, 98))
                }
            }

            return ParsedBookResult(
                title = bookTitle,
                author = bookAuthor,
                format = "EPUB",
                chapters = chapterInfos,
                totalChars = totalChars
            )
        }
    }

    /**
     * 安全构建 ZIP 路径映射，忽略含 `..` 的非法路径（防止路径遍历）。
     */
    private fun buildSafeEntryMap(zip: ZipFile): Map<String, ZipEntry> {
        val map = HashMap<String, ZipEntry>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            val name = entry.name.replace('\\', '/').trimStart('/')
            if (name.contains("../") || name == "..") continue
            map[normalizePathKey(name)] = entry
        }
        return map
    }

    private fun findEntry(entryMap: Map<String, ZipEntry>, path: String): ZipEntry? {
        val key = normalizePathKey(path)
        entryMap[key]?.let { return it }
        val decoded = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
        entryMap[decoded]?.let { return it }
        // 大小写不敏感兜底
        return entryMap.entries.firstOrNull { it.key.equals(key, ignoreCase = true) || it.key.equals(decoded, ignoreCase = true) }?.value
    }

    private fun normalizePathKey(rawPath: String): String {
        val withoutFragment = rawPath.substringBefore('#').substringBefore('?')
        val cleaned = withoutFragment.replace('\\', '/').trimStart('/')
        val parts = ArrayList<String>()
        for (segment in cleaned.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return parts.joinToString("/")
    }

    private fun resolveRelativePath(baseDir: String, href: String): String {
        val decodedHref = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
            .substringBefore('#')
            .substringBefore('?')
        return if (baseDir.isEmpty() || decodedHref.startsWith("/")) {
            normalizePathKey(decodedHref)
        } else {
            normalizePathKey("$baseDir/$decodedHref")
        }
    }

    private fun parseContainerOpfPath(input: InputStream): String? {
        val parser = newPullParser(input)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.substringAfterLast(':') == "rootfile") {
                val fullPath = parser.getAttributeValue(null, "full-path")
                if (!fullPath.isNullOrBlank()) return normalizePathKey(fullPath)
            }
            event = parser.next()
        }
        return null
    }

    private data class OpfData(
        val title: String,
        val author: String,
        val manifest: Map<String, ManifestItem>,
        val spineIds: List<String>,
        val ncxId: String?
    )

    private fun parseOpf(input: InputStream): OpfData {
        val parser = newPullParser(input)
        var title = ""
        var author = ""
        val manifest = LinkedHashMap<String, ManifestItem>()
        val spineIds = ArrayList<String>()
        var ncxId: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name.substringAfterLast(':').lowercase()
                when (tag) {
                    "title" -> if (title.isBlank()) title = runCatching { parser.nextText().trim() }.getOrDefault("")
                    "creator" -> if (author.isBlank()) author = runCatching { parser.nextText().trim() }.getOrDefault("")
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        val href = parser.getAttributeValue(null, "href").orEmpty()
                        val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                        val properties = parser.getAttributeValue(null, "properties").orEmpty()
                        if (id.isNotBlank() && href.isNotBlank()) {
                            manifest[id] = ManifestItem(id, href, mediaType, properties)
                        }
                    }
                    "spine" -> {
                        ncxId = parser.getAttributeValue(null, "toc")
                    }
                    "itemref" -> {
                        val idref = parser.getAttributeValue(null, "idref").orEmpty()
                        if (idref.isNotBlank()) spineIds.add(idref)
                    }
                }
            }
            event = parser.next()
        }
        return OpfData(title, author, manifest, spineIds, ncxId)
    }

    private fun parseNcxTitles(input: InputStream, ncxDir: String, out: MutableMap<String, String>) {
        runCatching {
            val parser = newPullParser(input)
            var inNavLabel = false
            var currentLabel = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfterLast(':').lowercase()
                        when (tag) {
                            "navlabel" -> inNavLabel = true
                            "text" -> if (inNavLabel) {
                                currentLabel = runCatching { parser.nextText().trim() }.getOrDefault("")
                            }
                            "content" -> {
                                val src = parser.getAttributeValue(null, "src").orEmpty()
                                if (src.isNotBlank() && currentLabel.isNotBlank()) {
                                    val key = resolveRelativePath(ncxDir, src)
                                    out.putIfAbsent(key, currentLabel)
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfterLast(':').lowercase()
                        if (tag == "navlabel") inNavLabel = false
                        if (tag == "navpoint") currentLabel = ""
                    }
                }
                event = parser.next()
            }
        }
    }

    private fun parseNavTitles(navHtml: String, navDir: String, out: MutableMap<String, String>) {
        val anchorRegex = Regex("""<a\b[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (match in anchorRegex.findAll(navHtml)) {
            val href = match.groupValues[1]
            val rawLabel = match.groupValues[2].replace(ANY_TAG_REGEX, "")
            val label = decodeHtmlEntities(rawLabel).trim()
            if (href.isNotBlank() && label.isNotBlank()) {
                val key = resolveRelativePath(navDir, href)
                out.putIfAbsent(key, label)
            }
        }
    }

    private fun decodeHtmlBytes(bytes: ByteArray): String {
        val textUtf8 = bytes.toString(Charsets.UTF_8)
        // 检查声明是否为 GBK/GB2312/GB18030
        val head = textUtf8.take(400)
        if (head.contains("charset=gb", ignoreCase = true) || head.contains("encoding=\"gb", ignoreCase = true)) {
            runCatching { return String(bytes, charset("GB18030")) }
        }
        return textUtf8
    }

    private fun extractTitleFromHtml(rawHtml: String): String? {
        val h = HEADING_TAG_REGEX.find(rawHtml)?.groupValues?.get(1)
        if (!h.isNullOrBlank()) {
            val clean = decodeHtmlEntities(h.replace(ANY_TAG_REGEX, "")).trim()
            if (clean.isNotEmpty() && clean.length <= 60) return clean
        }
        val t = TITLE_TAG_REGEX.find(rawHtml)?.groupValues?.get(1)
        if (!t.isNullOrBlank()) {
            val clean = decodeHtmlEntities(t.replace(ANY_TAG_REGEX, "")).trim()
            if (clean.isNotEmpty() && clean.length <= 60 && !clean.equals("unknown", true)) return clean
        }
        return null
    }

    private fun htmlToCleanedLines(rawHtml: String): MutableList<String> {
        var text = rawHtml
        text = text.replace(HTML_COMMENT_REGEX, " ")
        text = text.replace(REMOVE_BLOCK_TAGS_REGEX, "\n")
        text = text.replace(SELF_CLOSING_NOISE_REGEX, "")
        text = text.replace(BLOCK_BREAK_REGEX, "\n")
        text = text.replace(ANY_TAG_REGEX, "")
        text = decodeHtmlEntities(text)

        val result = ArrayList<String>()
        for (line in text.split('\n')) {
            val cleaned = TextCleaner.cleanLine(line) ?: continue
            result.add(cleaned)
        }
        return result
    }

    private fun decodeHtmlEntities(input: String): String {
        var s = input
            .replace("&nbsp;", " ")
            .replace("&ensp;", " ")
            .replace("&emsp;", " ")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&hellip;", "…")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")

        s = NUMERIC_ENTITY_DEC.replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else ""
        }
        s = NUMERIC_ENTITY_HEX.replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else ""
        }
        return s
    }

    private fun newPullParser(input: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newPullParser().apply {
            setInput(input, null)
        }
    }
}
