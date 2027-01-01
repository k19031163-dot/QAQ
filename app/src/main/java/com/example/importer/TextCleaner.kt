package com.example.importer

/**
 * 文本清理工具：
 * 清理多余空行、不可见控制字符、明显广告/网址水印行及乱码替换符，
 * 但严格避免删改小说正常正文和人物对话。
 */
object TextCleaner {

    private val AD_KEYWORDS = listOf(
        "请记住本站域名",
        "最新章节请访问",
        "最新网址：",
        "手机版阅读网址",
        "天才一秒记住",
        "本文由",
        "版权归原作者",
        "本书由",
        "下载免费小说",
        "更多精彩小说请访问",
        "求月票",
        "求推荐票",
        "投推荐票",
        "上一章",
        "下一章",
        "加入书签",
        "返回目录",
        "章节错误,点此举报"
    )

    private val URL_ONLY_REGEX = Regex("""^(https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)
    private val GARBLED_RUN_REGEX = Regex("""\uFFFD{2,}""")
    private val CONTROL_CHAR_REGEX = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\uFEFF]""")

    /**
     * 清理单行文本；若判定为明显广告水印行或无效乱码行则返回 null 表示跳过。
     */
    fun cleanLine(rawLine: String): String? {
        var line = rawLine
            .replace(CONTROL_CHAR_REGEX, "")
            .replace('\u00A0', ' ') // 不间断空格
            .replace('\u3000', ' ') // 全角空格统一
            .trim()

        if (line.isEmpty()) return ""

        // 移除连续乱码替换符
        line = line.replace(GARBLED_RUN_REGEX, "").replace("\uFFFD", "").trim()
        if (line.isEmpty()) return ""

        // 跳过纯 URL 行
        if (URL_ONLY_REGEX.matches(line)) return null

        // 仅针对短的、非对话行进行明显站点广告识别，绝不误伤人物对话或正文长句
        val looksLikeDialogue = line.contains('“') || line.contains('”') || line.contains('"') || line.contains('「')
        if (!looksLikeDialogue && line.length <= 56) {
            for (keyword in AD_KEYWORDS) {
                if (line.contains(keyword, ignoreCase = true)) {
                    return null
                }
            }
            // 仅含括号包住的网址或“xx小说网”
            if ((line.startsWith("(") || line.startsWith("（") || line.startsWith("[") || line.startsWith("【")) &&
                (line.contains(".com", true) || line.contains(".net", true) || line.contains(".org", true) || line.contains(".cc", true) || line.contains(".cn", true))
            ) {
                return null
            }
        }

        // 跳过全是分隔符号的无意义装饰行（如 ============ 或 ------------）
        if (line.length >= 6 && line.all { it == '-' || it == '=' || it == '*' || it == '_' || it == '~' || it == '·' }) {
            return null
        }

        return line
    }

    /**
     * 将清理后的行列表合并为规范化章节正文，压缩多余空行。
     */
    fun joinCleanedParagraphs(lines: List<String>): String {
        val sb = StringBuilder()
        var lastWasBlank = true
        for (line in lines) {
            if (line.isEmpty()) {
                if (!lastWasBlank) {
                    sb.append('\n')
                    lastWasBlank = true
                }
            } else {
                sb.append(line).append('\n')
                lastWasBlank = false
            }
        }
        return sb.toString().trim()
    }

    /**
     * 检测并剔除跨章节高频重复出现的短水印行（如出现 >= 4 章且非对话的完全相同短行）。
     */
    fun removeRepeatedBoilerplate(chapterLinesList: List<MutableList<String>>): Int {
        if (chapterLinesList.size < 4) return 0

        val chapterOccurrence = HashMap<String, Int>()
        for (lines in chapterLinesList) {
            val seenInChapter = HashSet<String>()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.length in 4..48 &&
                    !trimmed.contains('“') &&
                    !trimmed.contains('”') &&
                    !trimmed.contains('"') &&
                    !trimmed.contains('。') &&
                    seenInChapter.add(trimmed)
                ) {
                    chapterOccurrence[trimmed] = (chapterOccurrence[trimmed] ?: 0) + 1
                }
            }
        }

        val threshold = maxOf(4, (chapterLinesList.size * 0.4).toInt())
        val boilerplate = chapterOccurrence
            .filterValues { it >= threshold }
            .keys

        if (boilerplate.isEmpty()) return 0

        var removed = 0
        for (lines in chapterLinesList) {
            val before = lines.size
            lines.removeAll { it.trim() in boilerplate }
            removed += before - lines.size
        }
        return removed
    }
}
