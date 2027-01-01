package com.example

import com.example.data.db.PronunciationRuleEntity
import com.example.importer.TextCleaner
import com.example.importer.TextEncodingDetector
import com.example.importer.TxtBookParser
import com.example.text.SentenceSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset

class CoreLogicTest {

    @Test
    fun sentenceSplitter_handlesChinesePunctuationQuotesAndEllipsis() {
        val text = "夜风轻轻吹过。“你听见了吗……”他低声问道。\n第二段开始了！真的吗？"
        val items = SentenceSplitter.split(text)
        assertEquals(4, items.size)
        assertEquals("夜风轻轻吹过。", items[0].text)
        assertFalse(items[0].isParagraphEnd)
        assertEquals("“你听见了吗……”他低声问道。", items[1].text)
        assertTrue(items[1].isParagraphEnd)
        assertEquals("第二段开始了！", items[2].text)
        assertFalse(items[2].isParagraphEnd)
        assertEquals("真的吗？", items[3].text)
        assertTrue(items[3].isParagraphEnd)
    }

    @Test
    fun pronunciationRules_replacesLongestFirstWithoutMutatingDisplay() {
        val original = "重楼在重写一封信，主角叫重楼大人。"
        val rules = listOf(
            PronunciationRuleEntity(id = 1, originalWord = "重楼", spokenText = "虫楼"),
            PronunciationRuleEntity(id = 2, originalWord = "重楼大人", spokenText = "虫楼大仁"),
            PronunciationRuleEntity(id = 3, originalWord = "重写", spokenText = "虫写")
        )
        val spoken = SentenceSplitter.applyPronunciationRules(original, rules)
        assertEquals("虫楼在虫写一封信，主角叫虫楼大仁。", spoken)
        assertEquals("重楼在重写一封信，主角叫重楼大人。", original)
    }

    @Test
    fun textCleaner_removesWatermarkButKeepsDialogue() {
        assertNull(TextCleaner.cleanLine("https://www.example-novel.com"))
        assertNull(TextCleaner.cleanLine("最新章节请访问某书屋"))
        assertEquals("“最新章节请访问这里吗？”她笑着问。", TextCleaner.cleanLine("“最新章节请访问这里吗？”她笑着问。"))
    }

    @Test
    fun encodingDetector_detectsUtf8BomAndGbk() {
        val tmpDir = kotlin.io.path.createTempDirectory("night_enc_test").toFile()
        try {
            val bomFile = File(tmpDir, "utf8bom.txt")
            val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "第一章 测试".toByteArray(Charsets.UTF_8)
            bomFile.writeBytes(bomBytes)
            val bomResult = TextEncodingDetector.detect(bomFile)
            assertEquals("UTF-8 BOM", bomResult.displayName)
            assertEquals(3, bomResult.skipBomBytes)

            val gbkFile = File(tmpDir, "gbk.txt")
            val gbkCharset = Charset.forName("GB18030")
            gbkFile.writeBytes("第一章 夜雨\n窗外下着细雨。".toByteArray(gbkCharset))
            val gbkResult = TextEncodingDetector.detect(gbkFile)
            assertTrue(gbkResult.displayName == "GBK" || gbkResult.displayName == "GB18030")
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun txtBookParser_splitsChineseHeadingsAndFallsBackWhenNone() {
        val tmpDir = kotlin.io.path.createTempDirectory("night_txt_test").toFile()
        try {
            val headed = File(tmpDir, "headed.txt")
            headed.writeText(
                """
                序章 启程
                故事从这里开始。一切都很安静。
                第一章 山间夜色
                天色慢慢暗了下来。远处亮起了灯火。
                Chapter 2 The Moon
                月亮升起来了。
                """.trimIndent(),
                Charsets.UTF_8
            )
            val chaptersDir = File(tmpDir, "ch1")
            val parsed = TxtBookParser.parse(headed, "测试书", chaptersDir) { _, _ -> }
            assertEquals(3, parsed.chapters.size)
            assertEquals("序章 启程", parsed.chapters[0].title)
            assertEquals("第一章 山间夜色", parsed.chapters[1].title)
            assertEquals("Chapter 2 The Moon", parsed.chapters[2].title)

            val noHeading = File(tmpDir, "plain.txt")
            val longPara = "这是一个没有章节标题的长段落，用于测试自动分段功能。".repeat(220)
            noHeading.writeText(longPara.chunked(80).joinToString("\n"), Charsets.UTF_8)
            val parsedPlain = TxtBookParser.parse(noHeading, "无标题书", File(tmpDir, "ch2")) { _, _ -> }
            assertTrue("Expected multiple fallback chapters, got ${parsedPlain.chapters.size}", parsedPlain.chapters.size >= 2)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
