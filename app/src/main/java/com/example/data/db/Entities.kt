package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 书籍元数据实体，正文按章节保存在应用私有目录文件中，避免大文件导致 SQLite 行过大或 OOM。
 */
@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val author: String = "",
    val format: String, // "TXT" 或 "EPUB"
    val sourceFileName: String,
    val storedFilePath: String, // 私有目录中原始文件备份路径
    val totalChapters: Int,
    val totalChars: Long,
    val currentChapterIndex: Int = 0,
    val currentSentenceIndex: Int = 0,
    val currentChapterTitle: String = "",
    val speechRate: Float? = null, // 为空时使用全局默认语速
    val voiceName: String? = null, // 为空时使用全局默认中文语音
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0L
)

/**
 * 章节索引实体：contentFilePath 指向私有目录中该章的 UTF-8 纯文本文件。
 */
@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "chapterIndex"], unique = true)
    ]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bookId: Long,
    val chapterIndex: Int,
    val title: String,
    val contentFilePath: String,
    val charCount: Int,
    val sentenceCount: Int
)

/**
 * 书签实体：记录章节、句子索引与一小段原文摘要。
 */
@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"])]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bookId: Long,
    val chapterIndex: Int,
    val chapterTitle: String,
    val sentenceIndex: Int,
    val excerpt: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 读音词典规则：仅在送入 TTS 朗读前做替换，不修改屏幕显示的原文。
 */
@Entity(
    tableName = "pronunciation_rules",
    indices = [Index(value = ["originalWord"], unique = true)]
)
data class PronunciationRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val originalWord: String,
    val spokenText: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
