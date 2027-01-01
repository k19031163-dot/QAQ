package com.example.service

import com.example.data.prefs.SleepTimerOption
import com.example.text.SentenceItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TtsStatus {
    INITIALIZING,
    READY,
    NO_CHINESE_VOICE,
    ERROR
}

data class TtsVoiceInfo(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean
)

data class PlaybackUiState(
    val activeBookId: Long? = null,
    val bookTitle: String = "",
    val bookFormat: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val totalChapters: Int = 0,
    val sentences: List<SentenceItem> = emptyList(),
    val currentSentenceIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isLoadingChapter: Boolean = false,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val voiceName: String? = null,
    val availableVoices: List<TtsVoiceInfo> = emptyList(),
    val ttsStatus: TtsStatus = TtsStatus.INITIALIZING,
    val ttsErrorMessage: String = "",
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSec: Int = 0,
    val isFadingOut: Boolean = false,
    val currentVolumeFactor: Float = 1.0f,
    val scrollRequestNonce: Long = 0L // 仅在显式跳转/切章时递增以触发居中滚动
) {
    val currentSentenceText: String
        get() = sentences.getOrNull(currentSentenceIndex)?.text.orEmpty()

    val sleepTimerDisplayText: String
        get() = when (sleepTimerOption) {
            SleepTimerOption.OFF -> ""
            SleepTimerOption.END_OF_CHAPTER -> "听完本章停止"
            else -> {
                val mins = sleepTimerRemainingSec / 60
                val secs = sleepTimerRemainingSec % 60
                val prefix = if (isFadingOut) "渐弱 " else "定时 "
                "%s%02d:%02d".format(prefix, mins, secs)
            }
        }
}

/**
 * 进程内共享的播放状态容器：PlaybackService 负责写入真实状态，Compose UI 响应式订阅。
 */
class PlaybackStateHolder {
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun update(transform: (PlaybackUiState) -> PlaybackUiState) {
        _state.update(transform)
    }

    val current: PlaybackUiState
        get() = _state.value
}
