package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nightSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "night_audiobook_settings"
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_SPACING = floatPreferencesKey("line_spacing_multiplier")
        val HIGHLIGHT_SENTENCE = booleanPreferencesKey("highlight_current_sentence")
        val DEFAULT_SPEECH_RATE = floatPreferencesKey("default_speech_rate")
        val PITCH = floatPreferencesKey("pitch")
        val DEFAULT_VOICE_NAME = stringPreferencesKey("default_voice_name")
        val DEFAULT_SLEEP_TIMER = stringPreferencesKey("default_sleep_timer")
        val LAST_BOOK_ID = longPreferencesKey("last_book_id")
    }

    val settingsFlow: Flow<AppSettings> = context.nightSettingsDataStore.data.map { prefs ->
        AppSettings(
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 24f).coerceIn(18f, 34f),
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.75f).coerceIn(1.4f, 2.2f),
            highlightCurrentSentence = prefs[Keys.HIGHLIGHT_SENTENCE] ?: true,
            defaultSpeechRate = (prefs[Keys.DEFAULT_SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 2.5f),
            pitch = (prefs[Keys.PITCH] ?: 1.0f).coerceIn(0.6f, 1.6f),
            defaultVoiceName = prefs[Keys.DEFAULT_VOICE_NAME]?.takeIf { it.isNotBlank() },
            defaultSleepTimer = SleepTimerOption.fromName(prefs[Keys.DEFAULT_SLEEP_TIMER]),
            lastBookId = prefs[Keys.LAST_BOOK_ID]?.takeIf { it > 0L }
        )
    }

    suspend fun getSettingsOnce(): AppSettings = settingsFlow.first()

    suspend fun setFontSizeSp(value: Float) {
        context.nightSettingsDataStore.edit { it[Keys.FONT_SIZE_SP] = value.coerceIn(18f, 34f) }
    }

    suspend fun setLineSpacing(value: Float) {
        context.nightSettingsDataStore.edit { it[Keys.LINE_SPACING] = value.coerceIn(1.4f, 2.2f) }
    }

    suspend fun setHighlightCurrentSentence(enabled: Boolean) {
        context.nightSettingsDataStore.edit { it[Keys.HIGHLIGHT_SENTENCE] = enabled }
    }

    suspend fun setDefaultSpeechRate(value: Float) {
        context.nightSettingsDataStore.edit { it[Keys.DEFAULT_SPEECH_RATE] = value.coerceIn(0.5f, 2.5f) }
    }

    suspend fun setPitch(value: Float) {
        context.nightSettingsDataStore.edit { it[Keys.PITCH] = value.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setDefaultVoiceName(voiceName: String?) {
        context.nightSettingsDataStore.edit {
            if (voiceName.isNullOrBlank()) it.remove(Keys.DEFAULT_VOICE_NAME)
            else it[Keys.DEFAULT_VOICE_NAME] = voiceName
        }
    }

    suspend fun setDefaultSleepTimer(option: SleepTimerOption) {
        context.nightSettingsDataStore.edit { it[Keys.DEFAULT_SLEEP_TIMER] = option.name }
    }

    suspend fun setLastBookId(bookId: Long?) {
        context.nightSettingsDataStore.edit {
            if (bookId == null || bookId <= 0L) it.remove(Keys.LAST_BOOK_ID)
            else it[Keys.LAST_BOOK_ID] = bookId
        }
    }

    suspend fun restoreAll(settings: AppSettings) {
        context.nightSettingsDataStore.edit { prefs ->
            prefs[Keys.FONT_SIZE_SP] = settings.fontSizeSp.coerceIn(18f, 34f)
            prefs[Keys.LINE_SPACING] = settings.lineSpacingMultiplier.coerceIn(1.4f, 2.2f)
            prefs[Keys.HIGHLIGHT_SENTENCE] = settings.highlightCurrentSentence
            prefs[Keys.DEFAULT_SPEECH_RATE] = settings.defaultSpeechRate.coerceIn(0.5f, 2.5f)
            prefs[Keys.PITCH] = settings.pitch.coerceIn(0.6f, 1.6f)
            if (settings.defaultVoiceName.isNullOrBlank()) prefs.remove(Keys.DEFAULT_VOICE_NAME)
            else prefs[Keys.DEFAULT_VOICE_NAME] = settings.defaultVoiceName
            prefs[Keys.DEFAULT_SLEEP_TIMER] = settings.defaultSleepTimer.name
        }
    }
}
