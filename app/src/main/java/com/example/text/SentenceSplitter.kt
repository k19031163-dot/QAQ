package com.example.text

import com.example.data.db.PronunciationRuleEntity

/**
 * 切分后的单句数据结构。
 * isParagraphEnd 为 true 时，朗读后会适当增加一点段落停顿。
 */
data class SentenceItem(
    val index: Int,
    val text: String,
    val isParagraphEnd: Boolean = false
)

object SentenceSplitter {

    private const val MAX_SENTENCE_LENGTH = 140
    private const val SOFT_SPLIT_MIN = 45

    private val CLOSING_QUOTES_AND_BRACKETS = setOf(
        '”', '’', '」', '』', '》', '）', ')', '】', '〕', '］', ']', '"', '\''
    )

    private val HARD_PUNCTUATION = setOf('。', '！', '？', '!', '?', '；', ';', '…')
    private val SOFT_PUNCTUATION = setOf('，', '、', ',', '：', ':')

    /**
     * 将整章纯文本切分为适合逐句朗读与高亮定位的句子列表。
     * 正确处理中文标点、连续省略号、引号收尾以及段落停顿。
     */
    fun split(chapterText: String): List<SentenceItem> {
        if (chapterText.isBlank()) return emptyList()

        val result = ArrayList<SentenceItem>()
        val paragraphs = chapterText.split('\n')

        for (rawParagraph in paragraphs) {
            val paragraph = rawParagraph.trim()
            if (paragraph.isEmpty()) continue

            val parts = splitParagraph(paragraph)
            for (i in parts.indices) {
                val sentenceText = parts[i].trim()
                if (sentenceText.isEmpty() || !hasReadableContent(sentenceText)) continue
                result.add(
                    SentenceItem(
                        index = result.size,
                        text = sentenceText,
                        isParagraphEnd = (i == parts.lastIndex)
                    )
                )
            }
        }

        // 若整章没有标点但有字符，兜底保留
        if (result.isEmpty() && chapterText.isNotBlank()) {
            result.add(SentenceItem(index = 0, text = chapterText.trim(), isParagraphEnd = true))
        }

        return result
    }

    private fun splitParagraph(paragraph: String): List<String> {
        val sentences = ArrayList<String>()
        val buffer = StringBuilder()
        val len = paragraph.length
        var i = 0

        while (i < len) {
            val ch = paragraph[i]
            buffer.append(ch)

            val isHardBreak = ch in HARD_PUNCTUATION
            val isAsciiPeriodBreak = ch == '.' && (
                (i + 1 < len && paragraph[i + 1].isWhitespace()) ||
                    i == len - 1 ||
                    (i > 0 && !paragraph[i - 1].isDigit() && !(i + 1 < len && paragraph[i + 1].isDigit()))
                )

            if (isHardBreak || isAsciiPeriodBreak) {
                // 吞并连续的终止标点（如“……”“？！”“。。。”）
                while (i + 1 < len && (paragraph[i + 1] in HARD_PUNCTUATION || paragraph[i + 1] == '.')) {
                    i++
                    buffer.append(paragraph[i])
                }
                // 把紧随其后的右引号/右括号归到同一句，避免下句以“””开头
                var consumedClosingQuote = false
                while (i + 1 < len && paragraph[i + 1] in CLOSING_QUOTES_AND_BRACKETS) {
                    val next = paragraph[i + 1]
                    if (next == '”' || next == '’' || next == '」' || next == '』' || next == '"') {
                        consumedClosingQuote = true
                    }
                    i++
                    buffer.append(next)
                }
                // 若右引号后紧跟简短对话提示语（如“他低声问道。”“她说道。”），合并为同一句以保证朗读语调连贯
                if (consumedClosingQuote && shouldMergeTrailingDialogueTag(paragraph, i + 1, buffer.length)) {
                    i++
                    continue
                }
                flushBuffer(buffer, sentences)
            } else if (buffer.length >= MAX_SENTENCE_LENGTH && ch in SOFT_PUNCTUATION) {
                // 超长无句号段落按逗号等软停顿拆分，防止 TTS 长时间不回调
                flushBuffer(buffer, sentences)
            } else if (buffer.length >= MAX_SENTENCE_LENGTH + 40) {
                // 实在没有任何标点时在合理长度强切
                flushBuffer(buffer, sentences)
            } else if (buffer.length >= SOFT_SPLIT_MIN && ch == '—' && i + 1 < len && paragraph[i + 1] == '—') {
                // 长句中的破折号可作为停顿参考
                buffer.append(paragraph[i + 1])
                i++
                if (buffer.length >= 90) {
                    flushBuffer(buffer, sentences)
                }
            }

            i++
        }

        flushBuffer(buffer, sentences)
        return sentences
    }

    private fun shouldMergeTrailingDialogueTag(paragraph: String, startIdx: Int, currentLen: Int): Boolean {
        if (currentLen >= MAX_SENTENCE_LENGTH) return false
        if (startIdx >= paragraph.length) return false
        var pos = startIdx
        while (pos < paragraph.length && paragraph[pos].isWhitespace()) pos++
        if (pos >= paragraph.length) return false
        // 如果紧接着是另一段引号，则不合并
        val first = paragraph[pos]
        if (first == '“' || first == '「' || first == '『' || first == '"') return false
        var scanned = 0
        while (pos < paragraph.length && scanned <= 18) {
            val c = paragraph[pos]
            if (c == '“' || c == '「' || c == '『' || c == '"') return false
            if (c in HARD_PUNCTUATION) return true
            pos++
            scanned++
        }
        return false
    }

    private fun flushBuffer(buffer: StringBuilder, out: MutableList<String>) {
        if (buffer.isNotEmpty()) {
            val text = buffer.toString().trim()
            if (text.isNotEmpty()) {
                out.add(text)
            }
            buffer.setLength(0)
        }
    }

    private fun hasReadableContent(text: String): Boolean {
        for (ch in text) {
            if (ch.isLetterOrDigit()) return true
        }
        return false
    }

    /**
     * 仅在送入 TTS 朗读前应用读音词典替换，绝不改变屏幕上显示的原文。
     * 按原词长度从长到短替换，确保长词优先匹配。
     */
    fun applyPronunciationRules(
        rawText: String,
        rules: List<PronunciationRuleEntity>
    ): String {
        if (rules.isEmpty() || rawText.isEmpty()) return rawText
        var result = rawText
        val sortedRules = rules
            .filter { it.enabled && it.originalWord.isNotEmpty() && it.spokenText.isNotEmpty() }
            .sortedByDescending { it.originalWord.length }
        for (rule in sortedRules) {
            if (result.contains(rule.originalWord)) {
                result = result.replace(rule.originalWord, rule.spokenText)
            }
        }
        return result
    }
}
