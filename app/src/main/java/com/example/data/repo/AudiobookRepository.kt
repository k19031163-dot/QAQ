package com.example.data.repo

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.db.BookEntity
import com.example.data.db.BookmarkEntity
import com.example.data.db.ChapterEntity
import com.example.data.db.PronunciationRuleEntity
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SettingsStore
import com.example.data.prefs.SleepTimerOption
import com.example.text.SentenceItem
import com.example.text.SentenceSplitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class SearchMatchResult(
    val chapterIndex: Int,
    val chapterTitle: String,
    val sentenceIndex: Int,
    val snippet: String
)

data class RestoreResult(
    val restoredProgressCount: Int,
    val restoredBookmarkCount: Int,
    val restoredRuleCount: Int
)

/**
 * 本地数据仓库：统一管理书籍、章节缓存、书签、读音词典、全文搜索以及本地 JSON 备份恢复。
 */
class AudiobookRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val settingsStore: SettingsStore
) {

    // 简单 LRU 风格章节句列表内存缓存（最多保留最近 3 章）
    private val sentenceCache = ConcurrentHashMap<String, List<SentenceItem>>()

    val allBooks: Flow<List<BookEntity>> = database.bookDao().observeAllBooks()
    val settings: Flow<AppSettings> = settingsStore.settingsFlow
    val allPronunciationRules: Flow<List<PronunciationRuleEntity>> = database.pronunciationDao().observeAllRules()

    fun observeBook(bookId: Long): Flow<BookEntity?> = database.bookDao().observeBook(bookId)
    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>> = database.chapterDao().observeChapters(bookId)
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>> = database.bookmarkDao().observeBookmarksForBook(bookId)

    suspend fun getBookById(bookId: Long): BookEntity? = database.bookDao().getBookById(bookId)
    suspend fun getChaptersOnce(bookId: Long): List<ChapterEntity> = database.chapterDao().getChaptersOnce(bookId)
    suspend fun getChapter(bookId: Long, chapterIndex: Int): ChapterEntity? = database.chapterDao().getChapter(bookId, chapterIndex)
    suspend fun getEnabledPronunciationRules(): List<PronunciationRuleEntity> = database.pronunciationDao().getEnabledRulesOnce()
    suspend fun getSettingsOnce(): AppSettings = settingsStore.getSettingsOnce()

    suspend fun loadChapterSentences(chapter: ChapterEntity): List<SentenceItem> = withContext(Dispatchers.IO) {
        val cacheKey = "${chapter.bookId}_${chapter.chapterIndex}"
        sentenceCache[cacheKey]?.let { return@withContext it }

        val file = File(chapter.contentFilePath)
        if (!file.exists()) return@withContext emptyList()
        val text = file.readText(Charsets.UTF_8)
        val sentences = SentenceSplitter.split(text)

        if (sentenceCache.size >= 4) {
            sentenceCache.clear()
        }
        sentenceCache[cacheKey] = sentences
        sentences
    }

    suspend fun renameBook(bookId: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isNotEmpty()) {
            database.bookDao().renameBook(bookId, trimmed)
        }
    }

    suspend fun deleteBook(book: BookEntity) = withContext(Dispatchers.IO) {
        // 清理数据库记录（外键级联删除章节与书签）
        database.bookDao().deleteBookById(book.id)
        // 删除私有目录下的书籍文件夹
        val sourceFile = File(book.storedFilePath)
        sourceFile.parentFile?.let { folder ->
            if (folder.exists() && folder.absolutePath.startsWith(context.filesDir.absolutePath)) {
                folder.deleteRecursively()
            }
        }
        sentenceCache.keys.removeAll { it.startsWith("${book.id}_") }
        val currentLast = settingsStore.getSettingsOnce().lastBookId
        if (currentLast == book.id) {
            settingsStore.setLastBookId(null)
        }
    }

    suspend fun saveProgress(
        bookId: Long,
        chapterIndex: Int,
        sentenceIndex: Int,
        chapterTitle: String
    ) {
        database.bookDao().updateProgress(
            bookId = bookId,
            chapterIndex = chapterIndex,
            sentenceIndex = sentenceIndex,
            chapterTitle = chapterTitle,
            timestamp = System.currentTimeMillis()
        )
        settingsStore.setLastBookId(bookId)
    }

    suspend fun updateBookSpeechRate(bookId: Long, rate: Float?) {
        database.bookDao().updateBookSpeechRate(bookId, rate)
    }

    suspend fun updateBookVoiceName(bookId: Long, voiceName: String?) {
        database.bookDao().updateBookVoiceName(bookId, voiceName)
    }

    suspend fun addBookmark(
        bookId: Long,
        chapterIndex: Int,
        chapterTitle: String,
        sentenceIndex: Int,
        excerpt: String
    ) {
        database.bookmarkDao().insertBookmark(
            BookmarkEntity(
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                sentenceIndex = sentenceIndex,
                excerpt = excerpt.take(80)
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        database.bookmarkDao().deleteBookmarkById(bookmarkId)
    }

    suspend fun upsertPronunciationRule(id: Long = 0L, originalWord: String, spokenText: String, enabled: Boolean = true) {
        val orig = originalWord.trim()
        val spoken = spokenText.trim()
        if (orig.isEmpty() || spoken.isEmpty()) return
        database.pronunciationDao().upsertRule(
            PronunciationRuleEntity(
                id = id,
                originalWord = orig,
                spokenText = spoken,
                enabled = enabled
            )
        )
    }

    suspend fun deletePronunciationRule(ruleId: Long) {
        database.pronunciationDao().deleteRuleById(ruleId)
    }

    /**
     * 在后台线程对整本书进行全文搜索，返回最多 120 条命中记录及对应章节、句子位置。
     */
    suspend fun searchInBook(
        bookId: Long,
        query: String,
        maxResults: Int = 120
    ): List<SearchMatchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val chapters = database.chapterDao().getChaptersOnce(bookId)
        val matches = ArrayList<SearchMatchResult>()

        for (chapter in chapters) {
            val file = File(chapter.contentFilePath)
            if (!file.exists()) continue
            val raw = file.readText(Charsets.UTF_8)
            if (!raw.contains(trimmed, ignoreCase = true)) continue

            val sentences = SentenceSplitter.split(raw)
            for (sentence in sentences) {
                if (sentence.text.contains(trimmed, ignoreCase = true)) {
                    matches.add(
                        SearchMatchResult(
                            chapterIndex = chapter.chapterIndex,
                            chapterTitle = chapter.title,
                            sentenceIndex = sentence.index,
                            snippet = sentence.text.take(90)
                        )
                    )
                    if (matches.size >= maxResults) return@withContext matches
                }
            }
        }
        matches
    }

    /**
     * 导出本地备份 JSON（包含设置、每本书的听书进度、书签、读音词典），绝不上传云端。
     */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettingsOnce()
        val books = database.bookDao().getAllBooksOnce()
        val bookById = books.associateBy { it.id }
        val bookmarks = database.bookmarkDao().getAllBookmarksOnce()
        val rules = database.pronunciationDao().getAllRulesOnce()

        val root = JSONObject()
        root.put("version", 1)
        root.put("app", "夜里听书")
        root.put("exportedAt", System.currentTimeMillis())

        val settingsObj = JSONObject().apply {
            put("fontSizeSp", settings.fontSizeSp.toDouble())
            put("lineSpacingMultiplier", settings.lineSpacingMultiplier.toDouble())
            put("highlightCurrentSentence", settings.highlightCurrentSentence)
            put("defaultSpeechRate", settings.defaultSpeechRate.toDouble())
            put("pitch", settings.pitch.toDouble())
            put("defaultVoiceName", settings.defaultVoiceName ?: "")
            put("defaultSleepTimer", settings.defaultSleepTimer.name)
        }
        root.put("settings", settingsObj)

        val progressArr = JSONArray()
        for (book in books) {
            progressArr.put(
                JSONObject().apply {
                    put("sourceFileName", book.sourceFileName)
                    put("title", book.title)
                    put("format", book.format)
                    put("currentChapterIndex", book.currentChapterIndex)
                    put("currentSentenceIndex", book.currentSentenceIndex)
                    put("currentChapterTitle", book.currentChapterTitle)
                    put("speechRate", book.speechRate?.toDouble() ?: JSONObject.NULL)
                    put("voiceName", book.voiceName ?: "")
                }
            )
        }
        root.put("bookProgress", progressArr)

        val bookmarksArr = JSONArray()
        for (bm in bookmarks) {
            val owner = bookById[bm.bookId] ?: continue
            bookmarksArr.put(
                JSONObject().apply {
                    put("sourceFileName", owner.sourceFileName)
                    put("title", owner.title)
                    put("chapterIndex", bm.chapterIndex)
                    put("chapterTitle", bm.chapterTitle)
                    put("sentenceIndex", bm.sentenceIndex)
                    put("excerpt", bm.excerpt)
                    put("createdAt", bm.createdAt)
                }
            )
        }
        root.put("bookmarks", bookmarksArr)

        val rulesArr = JSONArray()
        for (rule in rules) {
            rulesArr.put(
                JSONObject().apply {
                    put("originalWord", rule.originalWord)
                    put("spokenText", rule.spokenText)
                    put("enabled", rule.enabled)
                }
            )
        }
        root.put("pronunciationRules", rulesArr)

        root.toString(2)
    }

    /**
     * 从本地备份 JSON 恢复设置、读音词典、书签及同名书籍的听书进度。
     */
    suspend fun restoreBackupJson(jsonString: String): RestoreResult = withContext(Dispatchers.IO) {
        val root = JSONObject(jsonString)

        // 1. 恢复设置
        root.optJSONObject("settings")?.let { s ->
            settingsStore.restoreAll(
                AppSettings(
                    fontSizeSp = s.optDouble("fontSizeSp", 24.0).toFloat(),
                    lineSpacingMultiplier = s.optDouble("lineSpacingMultiplier", 1.75).toFloat(),
                    highlightCurrentSentence = s.optBoolean("highlightCurrentSentence", true),
                    defaultSpeechRate = s.optDouble("defaultSpeechRate", 1.0).toFloat(),
                    pitch = s.optDouble("pitch", 1.0).toFloat(),
                    defaultVoiceName = s.optString("defaultVoiceName").takeIf { it.isNotBlank() },
                    defaultSleepTimer = SleepTimerOption.fromName(s.optString("defaultSleepTimer"))
                )
            )
        }

        // 2. 恢复读音词典
        var restoredRules = 0
        root.optJSONArray("pronunciationRules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val orig = obj.optString("originalWord").trim()
                val spoken = obj.optString("spokenText").trim()
                val enabled = obj.optBoolean("enabled", true)
                if (orig.isNotEmpty() && spoken.isNotEmpty()) {
                    database.pronunciationDao().upsertRule(
                        PronunciationRuleEntity(
                            originalWord = orig,
                            spokenText = spoken,
                            enabled = enabled
                        )
                    )
                    restoredRules++
                }
            }
        }

        val localBooks = database.bookDao().getAllBooksOnce()

        // 3. 恢复书籍进度（按 sourceFileName 或 title 匹配本地已有书籍）
        var restoredProgress = 0
        root.optJSONArray("bookProgress")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = obj.optString("sourceFileName")
                val title = obj.optString("title")
                val target = localBooks.firstOrNull {
                    (src.isNotBlank() && it.sourceFileName == src) || (title.isNotBlank() && it.title == title)
                } ?: continue

                val chIdx = obj.optInt("currentChapterIndex", 0).coerceIn(0, (target.totalChapters - 1).coerceAtLeast(0))
                val sentIdx = obj.optInt("currentSentenceIndex", 0).coerceAtLeast(0)
                val chTitle = obj.optString("currentChapterTitle", target.currentChapterTitle)
                database.bookDao().updateProgress(target.id, chIdx, sentIdx, chTitle)
                if (!obj.isNull("speechRate")) {
                    database.bookDao().updateBookSpeechRate(target.id, obj.optDouble("speechRate").toFloat())
                }
                val vName = obj.optString("voiceName").takeIf { it.isNotBlank() }
                if (vName != null) {
                    database.bookDao().updateBookVoiceName(target.id, vName)
                }
                restoredProgress++
            }
        }

        // 4. 恢复书签（避免重复）
        var restoredBookmarks = 0
        val existingBookmarks = database.bookmarkDao().getAllBookmarksOnce()
        root.optJSONArray("bookmarks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = obj.optString("sourceFileName")
                val title = obj.optString("title")
                val target = localBooks.firstOrNull {
                    (src.isNotBlank() && it.sourceFileName == src) || (title.isNotBlank() && it.title == title)
                } ?: continue
                val chIdx = obj.optInt("chapterIndex", 0)
                val sentIdx = obj.optInt("sentenceIndex", 0)
                val alreadyExists = existingBookmarks.any {
                    it.bookId == target.id && it.chapterIndex == chIdx && it.sentenceIndex == sentIdx
                }
                if (!alreadyExists) {
                    database.bookmarkDao().insertBookmark(
                        BookmarkEntity(
                            bookId = target.id,
                            chapterIndex = chIdx,
                            chapterTitle = obj.optString("chapterTitle", ""),
                            sentenceIndex = sentIdx,
                            excerpt = obj.optString("excerpt", ""),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    restoredBookmarks++
                }
            }
        }

        RestoreResult(restoredProgress, restoredBookmarks, restoredRules)
    }
}
