package com.example.importer

import com.example.text.SentenceSplitter
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader

data class ParsedChapterInfo(
    val chapterIndex: Int,
    val title: String,
    val contentFilePath: String,
    val charCount: Int,
    val sentenceCount: Int
)

data class ParsedBookResult(
    val title: String,
    val author: String,
    val format: String,
    val chapters: List<ParsedChapterInfo>,
    val totalChars: Long
)

/**
 * 大文件友好的流式 TXT 解析器：
 * 自动识别编码、智能匹配中英文章节标题；无章节标题时按固定字数在段落边界自动分段。
 */
object TxtBookParser {

    private const val FALLBACK_CHAPTER_CHARS = 3200
    private const val MAX_HEADING_LENGTH = 60

    // 匹配常见中英文章节标题
    private val CHAPTER_HEADING_REGEX = Regex(
        pattern = """^(第[零一二三四五六七八九十百千万两〇0-9]{1,8}[章节回卷集部篇话][^\n]{0,40}|Chapter\s+[0-9IVXLCDMivxlcdm]+[^\n]{0,40}|(?:序章|序言|序幕|楔子|引子|前言|自序|内容简介|尾声|后记|终章|结语|大结局|番外[零一二三四五六七八九十百千万0-9\s]{0,12})(?:[\s:：\-—·][^\n]{0,30})?)$""",
        option = RegexOption.IGNORE_CASE
    )

    private val PURE_NUMBER_SECTION_REGEX = Regex("""^[0-9]{1,4}[.、．]\s*\S{1,24}$""")

    fun parse(
        sourceFile: File,
        fallbackTitle: String,
        chaptersDir: File,
        onProgress: (stage: String, percent: Int) -> Unit
    ): ParsedBookResult {
        if (!chaptersDir.exists()) chaptersDir.mkdirs()

        onProgress("正在识别文本编码…", 10)
        val detection = TextEncodingDetector.detect(sourceFile)
        val totalBytes = sourceFile.length().coerceAtLeast(1L)

        onProgress("正在按章节拆分（${detection.displayName}）…", 20)

        val chapterDrafts = ArrayList<Pair<String, MutableList<String>>>()
        var currentTitle = "正文"
        var currentLines = ArrayList<String>()
        var headingMatchedCount = 0

        FileInputStream(sourceFile).use { fis ->
            if (detection.skipBomBytes > 0) {
                var skipped = 0L
                while (skipped < detection.skipBomBytes) {
                    val s = fis.skip(detection.skipBomBytes - skipped)
                    if (s <= 0) break
                    skipped += s
                }
            }

            BufferedReader(InputStreamReader(fis, detection.charset), 32 * 1024).use { reader ->
                var approxReadBytes = 0L
                var lineIndex = 0

                while (true) {
                    val rawLine = reader.readLine() ?: break
                    lineIndex++
                    approxReadBytes += (rawLine.length + 2).toLong()

                    if (lineIndex % 800 == 0) {
                        val pct = 20 + ((approxReadBytes.toFloat() / totalBytes) * 45f).toInt().coerceIn(0, 45)
                        onProgress("正在分析章节（${detection.displayName}）…", pct)
                    }

                    val cleaned = TextCleaner.cleanLine(rawLine) ?: continue

                    if (cleaned.isNotEmpty() && isChapterHeading(cleaned)) {
                        // 仅在上一章已有正文时才归档
                        if (currentLines.any { it.isNotEmpty() }) {
                            chapterDrafts.add(currentTitle to currentLines)
                        } else if (chapterDrafts.isEmpty() && currentLines.isEmpty()) {
                            // 跳过开头空章节
                        }
                        currentTitle = cleaned.take(80)
                        currentLines = ArrayList()
                        headingMatchedCount++
                    } else {
                        currentLines.add(cleaned)
                    }
                }
            }
        }

        if (currentLines.any { it.isNotEmpty() }) {
            chapterDrafts.add(currentTitle to currentLines)
        }

        // 如果未识别到足够章节标题（<= 1 个），按固定字数在段落边界自动分章
        val finalDrafts: List<Pair<String, MutableList<String>>> =
            if (headingMatchedCount < 1 && chapterDrafts.size <= 1) {
                onProgress("未检测到章节标题，正在按字数分段…", 68)
                splitByFixedLength(chapterDrafts.firstOrNull()?.second ?: mutableListOf())
            } else if (chapterDrafts.size == 1 && chapterDrafts[0].second.sumOf { it.length } > FALLBACK_CHAPTER_CHARS * 3) {
                onProgress("未检测到更多章节，正在按字数分段…", 68)
                splitByFixedLength(chapterDrafts[0].second)
            } else {
                // 如果存在单个超大章节（超过 4 万字无标题），顺便拆分防卡顿
                val normalized = ArrayList<Pair<String, MutableList<String>>>()
                for ((title, lines) in chapterDrafts) {
                    val totalLen = lines.sumOf { it.length }
                    if (totalLen > 40_000) {
                        val subParts = splitByFixedLength(lines, baseTitle = title)
                        normalized.addAll(subParts)
                    } else {
                        normalized.add(title to lines)
                    }
                }
                normalized
            }

        // 清理跨章节高频重复短水印
        if (finalDrafts.size >= 4) {
            TextCleaner.removeRepeatedBoilerplate(finalDrafts.map { it.second })
        }

        onProgress("正在写入章节文件（共 ${finalDrafts.size} 章）…", 75)
        val chapterInfos = ArrayList<ParsedChapterInfo>(finalDrafts.size)
        var totalChars = 0L

        for ((index, draft) in finalDrafts.withIndex()) {
            val (title, lines) = draft
            val body = TextCleaner.joinCleanedParagraphs(lines)
            if (body.isEmpty()) continue

            val chIndex = chapterInfos.size
            val chFile = File(chaptersDir, "ch_%05d.txt".format(chIndex))
            chFile.writeText(body, Charsets.UTF_8)

            val sentenceCount = SentenceSplitter.split(body).size.coerceAtLeast(1)
            val charCount = body.length
            totalChars += charCount

            chapterInfos.add(
                ParsedChapterInfo(
                    chapterIndex = chIndex,
                    title = title.ifBlank { "第 ${chIndex + 1} 章" },
                    contentFilePath = chFile.absolutePath,
                    charCount = charCount,
                    sentenceCount = sentenceCount
                )
            )

            if (index % 20 == 0 || index == finalDrafts.lastIndex) {
                val pct = 75 + (((index + 1).toFloat() / finalDrafts.size.coerceAtLeast(1)) * 22f).toInt()
                onProgress("正在保存第 ${index + 1}/${finalDrafts.size} 章…", pct.coerceIn(75, 97))
            }
        }

        // 防止完全空文件
        if (chapterInfos.isEmpty()) {
            throw IllegalArgumentException("文件内容为空，未能提取到可朗读的文字")
        }

        return ParsedBookResult(
            title = fallbackTitle,
            author = "",
            format = "TXT",
            chapters = chapterInfos,
            totalChars = totalChars
        )
    }

    private fun isChapterHeading(line: String): Boolean {
        if (line.length > MAX_HEADING_LENGTH) return false
        // 避免将对话误判为标题
        if (line.startsWith("“") || line.startsWith("\"") || line.startsWith("「")) return false
        // 若句中出现明显正文标点如句号且较长，大概率不是标题
        if (line.contains('。') || line.contains('，') && line.length > 25) return false

        if (CHAPTER_HEADING_REGEX.matches(line)) return true
        // 兼容极短的“1. xxx”式章节但仅当不带句号
        if (line.length <= 20 && PURE_NUMBER_SECTION_REGEX.matches(line) && !line.contains('！') && !line.contains('？')) {
            return false // 保守处理避免正文编号列表被误切为章节
        }
        return false
    }

    private fun splitByFixedLength(
        lines: MutableList<String>,
        baseTitle: String? = null
    ): List<Pair<String, MutableList<String>>> {
        val result = ArrayList<Pair<String, MutableList<String>>>()
        var current = ArrayList<String>()
        var currentLen = 0

        for (line in lines) {
            current.add(line)
            currentLen += line.length
            if (currentLen >= FALLBACK_CHAPTER_CHARS && line.isNotEmpty()) {
                val partNo = result.size + 1
                val title = if (baseTitle.isNullOrBlank()) "第 $partNo 章" else "$baseTitle（$partNo）"
                result.add(title to current)
                current = ArrayList()
                currentLen = 0
            }
        }
        if (current.any { it.isNotEmpty() }) {
            val partNo = result.size + 1
            val title = if (baseTitle.isNullOrBlank()) "第 $partNo 章" else "$baseTitle（$partNo）"
            result.add(title to current)
        }
        return result
    }
}
