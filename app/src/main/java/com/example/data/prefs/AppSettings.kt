package com.example.data.prefs

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("不定时", null),
    MIN_15("15 分钟", 15),
    MIN_30("30 分钟", 30),
    MIN_45("45 分钟", 45),
    MIN_60("60 分钟", 60),
    MIN_90("90 分钟", 90),
    END_OF_CHAPTER("听完本章停止", -1);

    companion object {
        fun fromName(name: String?): SleepTimerOption {
            return entries.firstOrNull { it.name == name } ?: OFF
        }
    }
}

data class AppSettings(
    val fontSizeSp: Float = 24f,            // 18sp ~ 34sp
    val lineSpacingMultiplier: Float = 1.75f, // 1.4 ~ 2.2
    val highlightCurrentSentence: Boolean = true,
    val defaultSpeechRate: Float = 1.0f,    // 0.5 ~ 2.5
    val pitch: Float = 1.0f,                // 0.6 ~ 1.6
    val defaultVoiceName: String? = null,
    val defaultSleepTimer: SleepTimerOption = SleepTimerOption.OFF,
    val lastBookId: Long? = null
)
