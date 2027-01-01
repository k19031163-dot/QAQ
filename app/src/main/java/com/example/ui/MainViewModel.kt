package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NightAudiobookApp
import com.example.data.db.BookEntity
import com.example.data.db.BookmarkEntity
import com.example.data.db.ChapterEntity
import com.example.data.db.PronunciationRuleEntity
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SleepTimerOption
import com.example.data.repo.SearchMatchResult
import com.example.importer.ImportProgress
import com.example.service.PlaybackService
import com.example.service.PlaybackUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NightAudiobookApp
    private val repository = app.container.repository
    private val settingsStore = app.container.settingsStore
    private val importer = app.container.importer
    private val stateHolder = app.container.playbackStateHolder

    val books: StateFlow<List<BookEntity>> = repository.allBooks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val playbackState: StateFlow<PlaybackUiState> = stateHolder.state

    val pronunciationRules: StateFlow<List<PronunciationRuleEntity>> = repository.allPronunciationRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeChapters: StateFlow<List<ChapterEntity>> = playbackState
        .map { it.activeBookId }
        .distinctUntilChanged()
        .flatMapLatest { bookId ->
            if (bookId == null) flowOf(emptyList())
            else repository.observeChapters(bookId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeBookmarks: StateFlow<List<BookmarkEntity>> = playbackState
        .map { it.activeBookId }
        .distinctUntilChanged()
        .flatMapLatest { bookId ->
            if (bookId == null) flowOf(emptyList())
            else repository.observeBookmarks(bookId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _importProgress = MutableStateFlow<ImportProgress?>(null)
    val importProgress: StateFlow<ImportProgress?> = _importProgress.asStateFlow()

    private val _messageBanner = MutableStateFlow<String?>(null)
    val messageBanner: StateFlow<String?> = _messageBanner.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SearchMatchResult>>(emptyList())
    val searchResults: StateFlow<List<SearchMatchResult>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private var searchJob: Job? = null
    private var initialRestoreDone = false

    init {
        // 应用启动时确保服务已启动并自动恢复上次听书位置（不自动出声，等待用户点击播放）
        restoreLastBookOnLaunch()
    }

    private fun restoreLastBookOnLaunch() {
        if (initialRestoreDone) return
        initialRestoreDone = true
        viewModelScope.launch {
            val savedSettings = repository.getSettingsOnce()
            val lastId = savedSettings.lastBookId
            if (lastId != null && repository.getBookById(lastId) != null) {
                openBook(lastId, autoPlay = false)
            } else {
                // 即使暂无书籍，也预先启动一次服务以探测手机上的中文 TTS 语音列表
                PlaybackService.sendCommand(app, PlaybackService.ACTION_REFRESH_VOICES)
            }
        }
    }

    fun clearMessage() {
        _messageBanner.value = null
    }

    fun showMessage(msg: String) {
        _messageBanner.value = msg
    }

    fun importBooks(uris: List<Uri>) {
        if (uris.isEmpty() || _importProgress.value != null) return
        viewModelScope.launch {
            _importProgress.value = ImportProgress(1, uris.size, "准备导入…", "正在读取文件信息…", 0)
            val summary = importer.importBooks(uris) { progress ->
                _importProgress.value = progress
            }
            _importProgress.value = null

            val okCount = summary.succeededBooks.size
            val failCount = summary.failures.size
            val msg = when {
                okCount > 0 && failCount == 0 -> "已成功导入 $okCount 本书"
                okCount > 0 && failCount > 0 -> {
                    val firstErr = summary.failures.firstOrNull()?.let { "${it.first}：${it.second}" }.orEmpty()
                    "成功导入 $okCount 本，失败 $failCount 本（$firstErr）"
                }
                failCount > 0 -> {
                    val firstErr = summary.failures.firstOrNull()?.let { "${it.first}：${it.second}" }.orEmpty()
                    "导入失败：$firstErr"
                }
                else -> "未导入任何书籍"
            }
            _messageBanner.value = msg

            // 若当前还没选中任何书籍，自动加载第一本新导入的书
            if (playbackState.value.activeBookId == null && summary.succeededBooks.isNotEmpty()) {
                openBook(summary.succeededBooks.first().id, autoPlay = false)
            }
        }
    }

    fun openBook(bookId: Long, autoPlay: Boolean = false) {
        val extras = Bundle().apply {
            putLong(PlaybackService.EXTRA_BOOK_ID, bookId)
            putBoolean(PlaybackService.EXTRA_AUTO_PLAY, autoPlay)
        }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_OPEN_BOOK, extras, foreground = false)
    }

    fun togglePlayPause() {
        PlaybackService.sendCommand(app, PlaybackService.ACTION_TOGGLE_PLAY, foreground = false)
    }

    fun prevSentence() {
        PlaybackService.sendCommand(app, PlaybackService.ACTION_PREV_SENTENCE, foreground = false)
    }

    fun nextSentence() {
        PlaybackService.sendCommand(app, PlaybackService.ACTION_NEXT_SENTENCE, foreground = false)
    }

    fun prevChapter() {
        PlaybackService.sendCommand(app, PlaybackService.ACTION_PREV_CHAPTER, foreground = false)
    }

    fun nextChapter() {
        PlaybackService.sendCommand(app, PlaybackService.ACTION_NEXT_CHAPTER, foreground = false)
    }

    fun jumpTo(chapterIndex: Int, sentenceIndex: Int, autoPlay: Boolean = true) {
        val extras = Bundle().apply {
            putInt(PlaybackService.EXTRA_CHAPTER_INDEX, chapterIndex)
            putInt(PlaybackService.EXTRA_SENTENCE_INDEX, sentenceIndex)
            putBoolean(PlaybackService.EXTRA_AUTO_PLAY, autoPlay)
        }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_JUMP_TO, extras, foreground = false)
    }

    fun setBookSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.5f)
        val extras = Bundle().apply { putFloat(PlaybackService.EXTRA_RATE, clamped) }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_SET_RATE, extras)
    }

    fun setDefaultSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.5f)
        viewModelScope.launch { settingsStore.setDefaultSpeechRate(clamped) }
        setBookSpeechRate(clamped)
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.6f, 1.6f)
        viewModelScope.launch { settingsStore.setPitch(clamped) }
        val extras = Bundle().apply { putFloat(PlaybackService.EXTRA_PITCH, clamped) }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_SET_PITCH, extras)
    }

    fun setDefaultVoice(voiceName: String?) {
        viewModelScope.launch { settingsStore.setDefaultVoiceName(voiceName) }
        val extras = Bundle().apply { putString(PlaybackService.EXTRA_VOICE_NAME, voiceName) }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_SET_VOICE, extras)
    }

    fun previewSpeak(sampleText: String) {
        val extras = Bundle().apply { putString(PlaybackService.EXTRA_PREVIEW_TEXT, sampleText) }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_PREVIEW_SPEAK, extras)
    }

    fun refreshTtsVoices() {
        PlaybackService.sendCommand(app, PlaybackService.ACTION_REFRESH_VOICES)
    }

    fun setSleepTimer(option: SleepTimerOption) {
        val extras = Bundle().apply { putString(PlaybackService.EXTRA_SLEEP_TIMER_NAME, option.name) }
        PlaybackService.sendCommand(app, PlaybackService.ACTION_SET_SLEEP_TIMER, extras)
    }

    fun cancelSleepTimer() {
        setSleepTimer(SleepTimerOption.OFF)
    }

    fun setDefaultSleepTimer(option: SleepTimerOption) {
        viewModelScope.launch { settingsStore.setDefaultSleepTimer(option) }
    }

    fun setFontSizeSp(size: Float) {
        viewModelScope.launch { settingsStore.setFontSizeSp(size) }
    }

    fun setLineSpacing(multiplier: Float) {
        viewModelScope.launch { settingsStore.setLineSpacing(multiplier) }
    }

    fun setHighlightCurrentSentence(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHighlightCurrentSentence(enabled) }
    }

    fun renameBook(bookId: Long, newTitle: String) {
        viewModelScope.launch {
            repository.renameBook(bookId, newTitle)
            if (playbackState.value.activeBookId == bookId) {
                stateHolder.update { it.copy(bookTitle = newTitle.trim()) }
            }
            _messageBanner.value = "已更新书名"
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch {
            if (playbackState.value.activeBookId == book.id) {
                PlaybackService.sendCommand(app, PlaybackService.ACTION_PAUSE)
                stateHolder.update {
                    it.copy(
                        activeBookId = null,
                        bookTitle = "",
                        bookFormat = "",
                        chapterIndex = 0,
                        chapterTitle = "",
                        totalChapters = 0,
                        sentences = emptyList(),
                        currentSentenceIndex = 0,
                        isPlaying = false
                    )
                }
            }
            repository.deleteBook(book)
            _messageBanner.value = "已删除《${book.title}》"
        }
    }

    fun addCurrentBookmark() {
        val st = playbackState.value
        val bookId = st.activeBookId ?: return
        val excerpt = st.currentSentenceText.ifBlank { st.chapterTitle }
        viewModelScope.launch {
            repository.addBookmark(
                bookId = bookId,
                chapterIndex = st.chapterIndex,
                chapterTitle = st.chapterTitle,
                sentenceIndex = st.currentSentenceIndex,
                excerpt = excerpt
            )
            _messageBanner.value = "已添加书签"
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmarkId)
            _messageBanner.value = "已删除书签"
        }
    }

    fun upsertPronunciationRule(id: Long = 0L, original: String, spoken: String, enabled: Boolean = true) {
        if (original.isBlank() || spoken.isBlank()) {
            _messageBanner.value = "请填写原文词和朗读替换词"
            return
        }
        viewModelScope.launch {
            repository.upsertPronunciationRule(id, original, spoken, enabled)
            _messageBanner.value = "已保存读音规则"
        }
    }

    fun deletePronunciationRule(ruleId: Long) {
        viewModelScope.launch {
            repository.deletePronunciationRule(ruleId)
            _messageBanner.value = "已删除读音规则"
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun performFullTextSearch(query: String) {
        val bookId = playbackState.value.activeBookId ?: return
        _searchQuery.value = query
        searchJob?.cancel()
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _isSearching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            _isSearching.value = true
            val results = repository.searchInBook(bookId, query)
            _searchResults.value = results
            _isSearching.value = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _isSearching.value = false
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val json = repository.exportBackupJson()
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("无法写入目标文件")
                }
                _messageBanner.value = "本地备份已导出"
            } catch (e: Exception) {
                _messageBanner.value = "导出失败：${e.message ?: "未知错误"}"
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { ins ->
                        ins.readBytes().toString(Charsets.UTF_8)
                    } ?: throw IllegalStateException("无法读取备份文件")
                }
                val result = repository.restoreBackupJson(json)
                // 同步刷新当前播放参数（如语速、音调、语音）
                val newSettings = repository.getSettingsOnce()
                setPitch(newSettings.pitch)
                if (!newSettings.defaultVoiceName.isNullOrBlank()) {
                    setDefaultVoice(newSettings.defaultVoiceName)
                }
                _messageBanner.value = "已恢复：进度 ${result.restoredProgressCount} 本、书签 ${result.restoredBookmarkCount} 条、读音规则 ${result.restoredRuleCount} 条"
            } catch (e: Exception) {
                _messageBanner.value = "恢复失败：${e.message ?: "备份文件格式不正确"}"
            }
        }
    }
}
