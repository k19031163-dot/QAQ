package com.example.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.db.AppDatabase
import com.example.data.db.BookEntity
import com.example.data.db.ChapterEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ImportProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val fileName: String,
    val stage: String,
    val percent: Int
)

data class ImportSummary(
    val succeededBooks: List<BookEntity>,
    val failures: List<Pair<String, String>>
)

/**
 * 书籍导入器：
 * 1. 从系统文件选择器 Uri 复制原文件到 App 私有目录，之后原文件删除/移动不受影响。
 * 2. 在后台线程完成解析与章节落盘，并持续回调进度。
 */
class BookImporter(
    private val context: Context,
    private val database: AppDatabase
) {

    private val booksRootDir: File
        get() = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }

    suspend fun importBooks(
        uris: List<Uri>,
        onProgress: (ImportProgress) -> Unit
    ): ImportSummary = withContext(Dispatchers.IO) {
        val succeeded = ArrayList<BookEntity>()
        val failures = ArrayList<Pair<String, String>>()

        uris.forEachIndexed { index, uri ->
            val displayName = queryDisplayName(uri) ?: "未命名书籍_${index + 1}"
            val bookFolder = File(booksRootDir, UUID.randomUUID().toString())
            try {
                onProgress(ImportProgress(index + 1, uris.size, displayName, "正在复制到本地私有目录…", 5))
                if (!bookFolder.exists()) bookFolder.mkdirs()

                val ext = detectFormat(uri, displayName)
                val storedFile = File(bookFolder, "source.${ext.lowercase()}")
                copyUriToFile(uri, storedFile)

                val confirmedFormat = verifyFormatByMagicBytes(storedFile, ext)
                val baseTitle = displayName
                    .substringBeforeLast('.')
                    .trim()
                    .ifBlank { displayName }

                val chaptersDir = File(bookFolder, "chapters")
                val parsed = when (confirmedFormat) {
                    "EPUB" -> EpubBookParser.parse(storedFile, baseTitle, chaptersDir) { stage, pct ->
                        onProgress(ImportProgress(index + 1, uris.size, displayName, stage, pct))
                    }
                    else -> TxtBookParser.parse(storedFile, baseTitle, chaptersDir) { stage, pct ->
                        onProgress(ImportProgress(index + 1, uris.size, displayName, stage, pct))
                    }
                }

                onProgress(ImportProgress(index + 1, uris.size, displayName, "正在写入书架数据库…", 99))

                val firstChapterTitle = parsed.chapters.firstOrNull()?.title.orEmpty()
                val bookEntity = BookEntity(
                    title = parsed.title.ifBlank { baseTitle },
                    author = parsed.author,
                    format = parsed.format,
                    sourceFileName = displayName,
                    storedFilePath = storedFile.absolutePath,
                    totalChapters = parsed.chapters.size,
                    totalChars = parsed.totalChars,
                    currentChapterIndex = 0,
                    currentSentenceIndex = 0,
                    currentChapterTitle = firstChapterTitle
                )
                val bookId = database.bookDao().insertBook(bookEntity)

                val chapterEntities = parsed.chapters.map {
                    ChapterEntity(
                        bookId = bookId,
                        chapterIndex = it.chapterIndex,
                        title = it.title,
                        contentFilePath = it.contentFilePath,
                        charCount = it.charCount,
                        sentenceCount = it.sentenceCount
                    )
                }
                database.chapterDao().insertChapters(chapterEntities)

                succeeded.add(bookEntity.copy(id = bookId))
            } catch (e: Exception) {
                bookFolder.deleteRecursively()
                failures.add(displayName to (e.message ?: "无法解析该文件"))
            }
        }

        ImportSummary(succeeded, failures)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun detectFormat(uri: Uri, displayName: String): String {
        val lowerName = displayName.lowercase()
        if (lowerName.endsWith(".epub")) return "EPUB"
        if (lowerName.endsWith(".txt")) return "TXT"
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        return if (mime.contains("epub")) "EPUB" else "TXT"
    }

    /**
     * 通过 ZIP 魔数 (PK\x03\x04) 二次确认 EPUB，避免无后缀或误命名文件解析失败。
     */
    private fun verifyFormatByMagicBytes(file: File, guessed: String): String {
        if (file.length() < 4) return guessed
        val header = ByteArray(4)
        file.inputStream().use { it.read(header) }
        val isZip = header[0] == 'P'.code.toByte() &&
            header[1] == 'K'.code.toByte() &&
            header[2] == 3.toByte() &&
            header[3] == 4.toByte()
        return if (isZip) "EPUB" else "TXT"
    }

    private fun copyUriToFile(uri: Uri, target: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取所选文件")
        input.use { ins ->
            FileOutputStream(target).use { out ->
                ins.copyTo(out, bufferSize = 32 * 1024)
            }
        }
    }
}
