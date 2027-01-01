package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as MediaPlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NightAudiobookApp
import com.example.R
import com.example.data.db.PronunciationRuleEntity
import com.example.data.prefs.SleepTimerOption
import com.example.text.SentenceSplitter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * 后台听书前台服务：
 * - 持有系统 TextToSpeech 引擎，按句朗读并支持读音词典替换（不影响屏幕原文）
 * - 支持锁屏与后台继续播放（mediaPlayback 前台服务 + Partial WakeLock）
 * - 集成 MediaSession 与媒体通知，支持通知栏、耳机线控及蓝牙播放/暂停/上下句
 * - 处理音频焦点与耳机拔出自动暂停，外部音频结束后不擅自大声恢复
 * - 睡眠定时最后 30 秒通过 TTS KEY_PARAM_VOLUME 渐弱音量，绝不修改系统媒体总音量
 */
class PlaybackService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_ID = "night_audiobook_playback"
        const val NOTIFICATION_ID = 10086
        const val EXTRA_OPEN_READER = "extra_open_reader"

        const val ACTION_OPEN_BOOK = "com.example.action.OPEN_BOOK"
        const val ACTION_PLAY = "com.example.action.PLAY"
        const val ACTION_PAUSE = "com.example.action.PAUSE"
        const val ACTION_TOGGLE_PLAY = "com.example.action.TOGGLE_PLAY"
        const val ACTION_PREV_SENTENCE = "com.example.action.PREV_SENTENCE"
        const val ACTION_NEXT_SENTENCE = "com.example.action.NEXT_SENTENCE"
        const val ACTION_PREV_CHAPTER = "com.example.action.PREV_CHAPTER"
        const val ACTION_NEXT_CHAPTER = "com.example.action.NEXT_CHAPTER"
        const val ACTION_JUMP_TO = "com.example.action.JUMP_TO"
        const val ACTION_SET_RATE = "com.example.action.SET_RATE"
        const val ACTION_SET_PITCH = "com.example.action.SET_PITCH"
        const val ACTION_SET_VOICE = "com.example.action.SET_VOICE"
        const val ACTION_PREVIEW_SPEAK = "com.example.action.PREVIEW_SPEAK"
        const val ACTION_SET_SLEEP_TIMER = "com.example.action.SET_SLEEP_TIMER"
        const val ACTION_REFRESH_VOICES = "com.example.action.REFRESH_VOICES"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"

        const val EXTRA_BOOK_ID = "extra_book_id"
        const val EXTRA_CHAPTER_INDEX = "extra_chapter_index"
        const val EXTRA_SENTENCE_INDEX = "extra_sentence_index"
        const val EXTRA_AUTO_PLAY = "extra_auto_play"
        const val EXTRA_RATE = "extra_rate"
        const val EXTRA_PITCH = "extra_pitch"
        const val EXTRA_VOICE_NAME = "extra_voice_name"
        const val EXTRA_PREVIEW_TEXT = "extra_preview_text"
        const val EXTRA_SLEEP_TIMER_NAME = "extra_sleep_timer_name"

        private const val FADE_OUT_WINDOW_SECONDS = 30
        private const val SENTENCE_PAUSE_MS = 200L
        private const val PARAGRAPH_PAUSE_MS = 420L

        fun sendCommand(context: Context, action: String, extras: Bundle? = null, foreground: Boolean = false) {
            val intent = Intent(context, PlaybackService::class.java).apply {
                this.action = action
                if (extras != null) putExtras(extras)
            }
            if (foreground) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val app by lazy { application as NightAudiobookApp }
    private val repository by lazy { app.container.repository }
    private val stateHolder by lazy { app.container.playbackStateHolder }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var pendingAutoPlayAfterInit = false

    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var utteranceSequence = AtomicLong(0L)
    @Volatile
    private var currentUtteranceId: String = ""
    @Volatile
    private var currentVolumeFactor: Float = 1.0f

    private var nextSentenceJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var cachedRules: List<PronunciationRuleEntity> = emptyList()
    private var rulesCollectorJob: Job? = null
    private var hasAudioFocus = false
    private var isDucking = false
    private var noisyReceiverRegistered = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (stateHolder.current.isPlaying) {
                    pausePlayback(save = true)
                }
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                isDucking = false
                // 来电或其他应用抢占音频焦点时立即暂停，结束后绝不擅自大声恢复
                if (stateHolder.current.isPlaying) {
                    pausePlayback(save = true)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // 提示音/导航短暂压低 TTS 朗读参数音量，不改动系统媒体音量
                isDucking = true
                currentVolumeFactor = 0.25f
                stateHolder.update { it.copy(currentVolumeFactor = currentVolumeFactor) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (isDucking) {
                    isDucking = false
                    // 若之前仅压低音量，保守恢复到正常水平（暂停状态绝不自动恢复播放）
                    currentVolumeFactor = if (stateHolder.current.isFadingOut) currentVolumeFactor else 1.0f
                    stateHolder.update { it.copy(currentVolumeFactor = currentVolumeFactor) }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        audioManager = getSystemService(AudioManager::class.java)
        initWakeLock()
        initMediaSession()
        registerNoisyReceiver()
        observePronunciationRules()
        initTts()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_OPEN_BOOK -> {
                val bookId = intent.getLongExtra(EXTRA_BOOK_ID, -1L)
                val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, false)
                if (bookId > 0L) {
                    serviceScope.launch { openBookInternal(bookId, autoPlay) }
                }
            }
            ACTION_PLAY -> startOrResumePlayback()
            ACTION_PAUSE -> pausePlayback(save = true)
            ACTION_TOGGLE_PLAY -> {
                if (stateHolder.current.isPlaying) pausePlayback(save = true)
                else startOrResumePlayback()
            }
            ACTION_PREV_SENTENCE -> skipSentence(-1)
            ACTION_NEXT_SENTENCE -> skipSentence(+1)
            ACTION_PREV_CHAPTER -> skipChapter(-1)
            ACTION_NEXT_CHAPTER -> skipChapter(+1)
            ACTION_JUMP_TO -> {
                val chIdx = intent.getIntExtra(EXTRA_CHAPTER_INDEX, stateHolder.current.chapterIndex)
                val sentIdx = intent.getIntExtra(EXTRA_SENTENCE_INDEX, 0)
                val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, true)
                serviceScope.launch { jumpToInternal(chIdx, sentIdx, autoPlay) }
            }
            ACTION_SET_RATE -> {
                val rate = intent.getFloatExtra(EXTRA_RATE, 1.0f).coerceIn(0.5f, 2.5f)
                applySpeechRate(rate)
            }
            ACTION_SET_PITCH -> {
                val pitch = intent.getFloatExtra(EXTRA_PITCH, 1.0f).coerceIn(0.6f, 1.6f)
                applyPitch(pitch)
            }
            ACTION_SET_VOICE -> {
                val voiceName = intent.getStringExtra(EXTRA_VOICE_NAME)
                applyVoice(voiceName)
            }
            ACTION_PREVIEW_SPEAK -> {
                val text = intent.getStringExtra(EXTRA_PREVIEW_TEXT).orEmpty()
                if (text.isNotBlank()) speakPreview(text)
            }
            ACTION_SET_SLEEP_TIMER -> {
                val name = intent.getStringExtra(EXTRA_SLEEP_TIMER_NAME)
                setSleepTimer(SleepTimerOption.fromName(name))
            }
            ACTION_REFRESH_VOICES -> {
                if (isTtsReady) {
                    inspectChineseVoices()
                } else {
                    initTts()
                }
            }
            ACTION_STOP_SERVICE -> {
                pausePlayback(save = true)
                cancelSleepTimer()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        persistCurrentProgressAsync()
        nextSentenceJob?.cancel()
        sleepTimerJob?.cancel()
        rulesCollectorJob?.cancel()
        releaseWakeLock()
        abandonAudioFocus()
        unregisterNoisyReceiver()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun initWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NightAudiobook::TtsWakeLock")
            ?.apply { setReferenceCounted(false) }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == false) {
                // 最长单次 3 小时，避免异常常驻耗电
                wakeLock?.acquire(3 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun initMediaSession() {
        val session = MediaSession(this, "NightAudiobookSession")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                startOrResumePlayback()
            }

            override fun onPause() {
                pausePlayback(save = true)
            }

            override fun onSkipToNext() {
                skipSentence(+1)
            }

            override fun onSkipToPrevious() {
                skipSentence(-1)
            }

            override fun onStop() {
                pausePlayback(save = true)
            }
        })
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_READER, true)
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        session.setSessionActivity(pi)
        session.isActive = true
        mediaSession = session
    }

    private fun registerNoisyReceiver() {
        if (!noisyReceiverRegistered) {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(this, becomingNoisyReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    private fun observePronunciationRules() {
        rulesCollectorJob?.cancel()
        rulesCollectorJob = serviceScope.launch {
            repository.allPronunciationRules.collect { rules ->
                cachedRules = rules
            }
        }
    }

    private fun initTts() {
        stateHolder.update { it.copy(ttsStatus = TtsStatus.INITIALIZING, ttsErrorMessage = "") }
        tts?.stop()
        tts?.shutdown()
        isTtsReady = false
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            isTtsReady = false
            stateHolder.update {
                it.copy(
                    ttsStatus = TtsStatus.NO_CHINESE_VOICE,
                    ttsErrorMessage = "系统文字转语音引擎初始化失败，请检查系统语音设置。"
                )
            }
            return
        }

        val engine = tts ?: return
        isTtsReady = true
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId == null || utteranceId != currentUtteranceId) return
                serviceScope.launch { handleUtteranceCompleted() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == null || utteranceId != currentUtteranceId) return
                serviceScope.launch {
                    pausePlayback(save = true)
                    stateHolder.update {
                        it.copy(ttsErrorMessage = "朗读当前句子出错，请尝试切换中文语音或检查系统 TTS 设置。")
                    }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == null || utteranceId != currentUtteranceId) return
                serviceScope.launch {
                    pausePlayback(save = true)
                    stateHolder.update {
                        it.copy(ttsErrorMessage = "朗读失败（错误码 $errorCode），请检查系统中文语音。")
                    }
                }
            }
        })

        inspectChineseVoices()

        // 应用已加载的语速、音调和语音
        val st = stateHolder.current
        engine.setSpeechRate(st.speechRate)
        engine.setPitch(st.pitch)
        if (!st.voiceName.isNullOrBlank()) {
            applyVoiceToEngine(st.voiceName)
        }

        if (pendingAutoPlayAfterInit) {
            pendingAutoPlayAfterInit = false
            startOrResumePlayback()
        }
    }

    /**
     * 扫描手机上已安装的中文 TTS 语音，优先选择简体中文与本地离线语音。
     */
    private fun inspectChineseVoices() {
        val engine = tts ?: return
        val zhVoices = runCatching {
            engine.voices.orEmpty()
                .filter { v ->
                    val lang = v.locale?.language.orEmpty()
                    lang.equals("zh", ignoreCase = true)
                }
                .sortedWith(
                    compareByDescending<Voice> { it.locale?.country.equals("CN", ignoreCase = true) }
                        .thenBy { it.isNetworkConnectionRequired }
                        .thenByDescending { it.quality }
                        .thenBy { it.name }
                )
        }.getOrDefault(emptyList())

        val voiceInfos = zhVoices.mapIndexed { idx, v ->
            val region = when (v.locale?.country?.uppercase(Locale.ROOT)) {
                "CN" -> "简体中文"
                "TW" -> "繁体台湾"
                "HK" -> "粤语/香港"
                else -> "中文"
            }
            val mode = if (v.isNetworkConnectionRequired) "在线" else "离线"
            val shortName = v.name.substringAfterLast('-').substringAfterLast('.').ifBlank { "语音 ${idx + 1}" }
            TtsVoiceInfo(
                name = v.name,
                displayLabel = "$region · $shortName（$mode）",
                localeTag = v.locale?.toLanguageTag().orEmpty(),
                isOffline = !v.isNetworkConnectionRequired
            )
        }

        // 若无 voices 列表，再通过 isLanguageAvailable 确认是否有中文引擎支持
        val langCheck = runCatching {
            val sc = engine.isLanguageAvailable(Locale.SIMPLIFIED_CHINESE)
            val zh = engine.isLanguageAvailable(Locale.CHINESE)
            val tw = engine.isLanguageAvailable(Locale.TRADITIONAL_CHINESE)
            maxOf(sc, zh, tw)
        }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)

        val hasChinese = voiceInfos.isNotEmpty() || langCheck >= TextToSpeech.LANG_AVAILABLE

        if (!hasChinese) {
            stateHolder.update {
                it.copy(
                    availableVoices = emptyList(),
                    ttsStatus = TtsStatus.NO_CHINESE_VOICE,
                    ttsErrorMessage = "未检测到可用的中文语音，请在系统设置中安装或启用中文 TTS 语音包。"
                )
            }
            return
        }

        val currentDesired = stateHolder.current.voiceName
        val selectedVoice = when {
            !currentDesired.isNullOrBlank() && voiceInfos.any { it.name == currentDesired } -> {
                applyVoiceToEngine(currentDesired)
                currentDesired
            }
            voiceInfos.isNotEmpty() -> {
                val best = voiceInfos.first().name
                applyVoiceToEngine(best)
                best
            }
            else -> {
                engine.language = Locale.SIMPLIFIED_CHINESE
                null
            }
        }

        stateHolder.update {
            it.copy(
                availableVoices = voiceInfos,
                voiceName = selectedVoice,
                ttsStatus = TtsStatus.READY,
                ttsErrorMessage = ""
            )
        }
    }

    private fun applyVoiceToEngine(voiceName: String?) {
        val engine = tts ?: return
        if (voiceName.isNullOrBlank()) {
            engine.language = Locale.SIMPLIFIED_CHINESE
            return
        }
        val match = runCatching { engine.voices?.firstOrNull { it.name == voiceName } }.getOrNull()
        if (match != null) {
            engine.voice = match
        } else {
            engine.language = Locale.SIMPLIFIED_CHINESE
        }
    }

    private suspend fun openBookInternal(bookId: Long, autoPlay: Boolean) {
        val book = repository.getBookById(bookId) ?: return
        val settings = repository.getSettingsOnce()
        val targetCh = book.currentChapterIndex.coerceIn(0, (book.totalChapters - 1).coerceAtLeast(0))
        val chapter = repository.getChapter(bookId, targetCh)

        val isSameBook = stateHolder.current.activeBookId == bookId
        val wasPlaying = stateHolder.current.isPlaying

        stateHolder.update {
            it.copy(
                activeBookId = book.id,
                bookTitle = book.title,
                bookFormat = book.format,
                chapterIndex = targetCh,
                chapterTitle = chapter?.title ?: book.currentChapterTitle,
                totalChapters = book.totalChapters,
                isLoadingChapter = true,
                speechRate = (book.speechRate ?: settings.defaultSpeechRate).coerceIn(0.5f, 2.5f),
                pitch = settings.pitch.coerceIn(0.6f, 1.6f),
                voiceName = book.voiceName ?: settings.defaultVoiceName ?: it.voiceName
            )
        }

        if (isTtsReady) {
            tts?.setSpeechRate(stateHolder.current.speechRate)
            tts?.setPitch(stateHolder.current.pitch)
            applyVoiceToEngine(stateHolder.current.voiceName)
        }

        val sentences = if (chapter != null) repository.loadChapterSentences(chapter) else emptyList()
        val clampedSent = book.currentSentenceIndex.coerceIn(0, (sentences.size - 1).coerceAtLeast(0))

        stateHolder.update {
            it.copy(
                sentences = sentences,
                currentSentenceIndex = clampedSent,
                isLoadingChapter = false,
                scrollRequestNonce = it.scrollRequestNonce + 1
            )
        }

        // 若未开启睡眠定时，新打开书籍时可选用全局默认定时时长（仅在用户尚未开启时）
        if (!isSameBook && stateHolder.current.sleepTimerOption == SleepTimerOption.OFF &&
            settings.defaultSleepTimer != SleepTimerOption.OFF
        ) {
            // 默认定时在开始播放时激活，避免仅仅浏览目录时就倒计时
        }

        updateMediaMetadata()
        if (autoPlay) {
            startOrResumePlayback()
        } else if (!isSameBook && wasPlaying) {
            pausePlayback(save = true)
        } else {
            updateMediaPlaybackState(false)
            updateNotification(asForeground = false)
        }
    }

    private suspend fun jumpToInternal(chapterIndex: Int, sentenceIndex: Int, autoPlay: Boolean) {
        val st = stateHolder.current
        val bookId = st.activeBookId ?: return
        val targetCh = chapterIndex.coerceIn(0, (st.totalChapters - 1).coerceAtLeast(0))

        val sentences = if (targetCh == st.chapterIndex && st.sentences.isNotEmpty()) {
            st.sentences
        } else {
            stateHolder.update { it.copy(isLoadingChapter = true) }
            val ch = repository.getChapter(bookId, targetCh) ?: run {
                stateHolder.update { it.copy(isLoadingChapter = false) }
                return
            }
            val loaded = repository.loadChapterSentences(ch)
            stateHolder.update {
                it.copy(
                    chapterIndex = targetCh,
                    chapterTitle = ch.title,
                    sentences = loaded,
                    isLoadingChapter = false
                )
            }
            loaded
        }

        val clampedSent = sentenceIndex.coerceIn(0, (sentences.size - 1).coerceAtLeast(0))
        nextSentenceJob?.cancel()
        stateHolder.update {
            it.copy(
                currentSentenceIndex = clampedSent,
                scrollRequestNonce = it.scrollRequestNonce + 1
            )
        }
        persistCurrentProgressAsync()
        updateMediaMetadata()

        if (autoPlay) {
            startOrResumePlayback()
        } else if (stateHolder.current.isPlaying) {
            speakCurrentSentence()
        } else {
            updateNotification(asForeground = false)
        }
    }

    private fun startOrResumePlayback() {
        val st = stateHolder.current
        if (st.activeBookId == null || st.sentences.isEmpty()) return

        if (st.ttsStatus == TtsStatus.INITIALIZING) {
            pendingAutoPlayAfterInit = true
            return
        }
        if (st.ttsStatus == TtsStatus.NO_CHINESE_VOICE || !isTtsReady) {
            stateHolder.update { it.copy(isPlaying = false) }
            return
        }

        if (!requestAudioFocus()) {
            return
        }

        // 若尚未开启睡眠定时且用户设置了默认定时，在播放开始时自动激活
        serviceScope.launch {
            val defaultTimer = repository.getSettingsOnce().defaultSleepTimer
            if (stateHolder.current.sleepTimerOption == SleepTimerOption.OFF &&
                defaultTimer != SleepTimerOption.OFF &&
                sleepTimerJob == null
            ) {
                setSleepTimer(defaultTimer)
            }
        }

        // 恢复正常朗读参数音量（除非正在睡眠定时最后 30 秒渐弱阶段）
        if (!stateHolder.current.isFadingOut) {
            currentVolumeFactor = 1.0f
        }
        stateHolder.update { it.copy(isPlaying = true, currentVolumeFactor = currentVolumeFactor, ttsErrorMessage = "") }
        acquireWakeLock()
        updateMediaMetadata()
        updateMediaPlaybackState(true)
        updateNotification(asForeground = true)
        speakCurrentSentence()
    }

    private fun pausePlayback(save: Boolean) {
        nextSentenceJob?.cancel()
        currentUtteranceId = ""
        tts?.stop()
        releaseWakeLock()

        stateHolder.update {
            it.copy(isPlaying = false)
        }
        updateMediaPlaybackState(false)
        updateNotification(asForeground = false)
        if (save) {
            persistCurrentProgressAsync()
        }
    }

    private fun speakCurrentSentence() {
        val engine = tts ?: return
        val st = stateHolder.current
        if (!st.isPlaying || st.sentences.isEmpty()) return

        val sentIdx = st.currentSentenceIndex.coerceIn(0, st.sentences.lastIndex)
        val rawSentence = st.sentences[sentIdx].text
        // 仅在送入 TTS 朗读前应用读音词典替换，绝不改变屏幕显示的原文
        val spokenText = SentenceSplitter.applyPronunciationRules(rawSentence, cachedRules)
            .ifBlank { rawSentence }

        val uttId = "utt_${utteranceSequence.incrementAndGet()}_${st.chapterIndex}_$sentIdx"
        currentUtteranceId = uttId

        val params = Bundle().apply {
            // 通过 TTS 朗读参数音量（KEY_PARAM_VOLUME）控制渐弱/闪避，不改动系统媒体总音量
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolumeFactor.coerceIn(0.05f, 1.0f))
        }

        engine.setSpeechRate(st.speechRate)
        engine.setPitch(st.pitch)
        val code = engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, params, uttId)
        if (code != TextToSpeech.SUCCESS) {
            pausePlayback(save = true)
            stateHolder.update { it.copy(ttsErrorMessage = "语音朗读调用失败，请确认手机已安装中文语音。") }
        } else {
            persistCurrentProgressAsync()
        }
    }

    private suspend fun handleUtteranceCompleted() {
        val st = stateHolder.current
        if (!st.isPlaying) return

        val currentItem = st.sentences.getOrNull(st.currentSentenceIndex)
        val nextIndex = st.currentSentenceIndex + 1

        if (nextIndex < st.sentences.size) {
            val pauseMs = if (currentItem?.isParagraphEnd == true) PARAGRAPH_PAUSE_MS else SENTENCE_PAUSE_MS
            nextSentenceJob?.cancel()
            nextSentenceJob = serviceScope.launch {
                delay(pauseMs)
                if (!stateHolder.current.isPlaying) return@launch
                stateHolder.update {
                    it.copy(
                        currentSentenceIndex = nextIndex,
                        scrollRequestNonce = it.scrollRequestNonce + 1
                    )
                }
                speakCurrentSentence()
            }
        } else {
            // 本章已读完
            if (st.sleepTimerOption == SleepTimerOption.END_OF_CHAPTER) {
                // 若有下一章则预先定位到下一章开头，方便下次直接续听，但立即暂停
                val nextCh = st.chapterIndex + 1
                if (nextCh < st.totalChapters && st.activeBookId != null) {
                    val ch = repository.getChapter(st.activeBookId, nextCh)
                    if (ch != null) {
                        val loaded = repository.loadChapterSentences(ch)
                        stateHolder.update {
                            it.copy(
                                chapterIndex = nextCh,
                                chapterTitle = ch.title,
                                sentences = loaded,
                                currentSentenceIndex = 0,
                                scrollRequestNonce = it.scrollRequestNonce + 1
                            )
                        }
                    }
                }
                cancelSleepTimer()
                pausePlayback(save = true)
                return
            }

            val nextCh = st.chapterIndex + 1
            if (nextCh < st.totalChapters) {
                jumpToInternal(nextCh, 0, autoPlay = true)
            } else {
                // 全书朗读完毕
                pausePlayback(save = true)
            }
        }
    }

    private fun skipSentence(delta: Int) {
        val st = stateHolder.current
        if (st.activeBookId == null) return
        val target = st.currentSentenceIndex + delta
        when {
            target < 0 -> {
                if (st.chapterIndex > 0) {
                    serviceScope.launch {
                        val prevCh = repository.getChapter(st.activeBookId, st.chapterIndex - 1) ?: return@launch
                        val loaded = repository.loadChapterSentences(prevCh)
                        stateHolder.update {
                            it.copy(
                                chapterIndex = prevCh.chapterIndex,
                                chapterTitle = prevCh.title,
                                sentences = loaded,
                                currentSentenceIndex = (loaded.size - 1).coerceAtLeast(0),
                                scrollRequestNonce = it.scrollRequestNonce + 1
                            )
                        }
                        persistCurrentProgressAsync()
                        updateMediaMetadata()
                        if (stateHolder.current.isPlaying) speakCurrentSentence() else updateNotification(false)
                    }
                }
            }
            target >= st.sentences.size -> {
                if (st.chapterIndex + 1 < st.totalChapters) {
                    serviceScope.launch { jumpToInternal(st.chapterIndex + 1, 0, autoPlay = st.isPlaying) }
                }
            }
            else -> {
                nextSentenceJob?.cancel()
                stateHolder.update {
                    it.copy(
                        currentSentenceIndex = target,
                        scrollRequestNonce = it.scrollRequestNonce + 1
                    )
                }
                persistCurrentProgressAsync()
                if (stateHolder.current.isPlaying) speakCurrentSentence() else updateNotification(false)
            }
        }
    }

    private fun skipChapter(delta: Int) {
        val st = stateHolder.current
        val targetCh = (st.chapterIndex + delta).coerceIn(0, (st.totalChapters - 1).coerceAtLeast(0))
        if (targetCh == st.chapterIndex && st.currentSentenceIndex == 0) return
        serviceScope.launch { jumpToInternal(targetCh, 0, autoPlay = st.isPlaying) }
    }

    private fun applySpeechRate(rate: Float) {
        stateHolder.update { it.copy(speechRate = rate) }
        tts?.setSpeechRate(rate)
        val bookId = stateHolder.current.activeBookId
        if (bookId != null) {
            serviceScope.launch { repository.updateBookSpeechRate(bookId, rate) }
        }
        if (stateHolder.current.isPlaying) {
            // 立即用新语速重读当前句，体验更直接
            speakCurrentSentence()
        }
    }

    private fun applyPitch(pitch: Float) {
        stateHolder.update { it.copy(pitch = pitch) }
        tts?.setPitch(pitch)
        if (stateHolder.current.isPlaying) {
            speakCurrentSentence()
        }
    }

    private fun applyVoice(voiceName: String?) {
        stateHolder.update { it.copy(voiceName = voiceName) }
        applyVoiceToEngine(voiceName)
        val bookId = stateHolder.current.activeBookId
        if (bookId != null) {
            serviceScope.launch { repository.updateBookVoiceName(bookId, voiceName) }
        }
        if (stateHolder.current.isPlaying) {
            speakCurrentSentence()
        }
    }

    private fun speakPreview(text: String) {
        val engine = tts ?: return
        if (!isTtsReady || stateHolder.current.ttsStatus != TtsStatus.READY) return
        val spoken = SentenceSplitter.applyPronunciationRules(text, cachedRules).ifBlank { text }
        val st = stateHolder.current
        engine.setSpeechRate(st.speechRate)
        engine.setPitch(st.pitch)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        currentUtteranceId = "preview_${utteranceSequence.incrementAndGet()}"
        if (st.isPlaying) pausePlayback(save = true)
        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, currentUtteranceId)
    }

    /**
     * 设置或取消睡眠定时。最后 30 秒通过 KEY_PARAM_VOLUME 平滑渐弱音量，然后暂停。
     */
    private fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        currentVolumeFactor = 1.0f

        if (option == SleepTimerOption.OFF) {
            cancelSleepTimer()
            return
        }

        if (option == SleepTimerOption.END_OF_CHAPTER) {
            stateHolder.update {
                it.copy(
                    sleepTimerOption = option,
                    sleepTimerRemainingSec = 0,
                    isFadingOut = false,
                    currentVolumeFactor = 1.0f
                )
            }
            updateNotification(asForeground = stateHolder.current.isPlaying)
            return
        }

        val totalSeconds = (option.minutes ?: return) * 60
        stateHolder.update {
            it.copy(
                sleepTimerOption = option,
                sleepTimerRemainingSec = totalSeconds,
                isFadingOut = false,
                currentVolumeFactor = 1.0f
            )
        }
        updateNotification(asForeground = stateHolder.current.isPlaying)

        sleepTimerJob = serviceScope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1000L)
                remaining--

                val fading = remaining <= FADE_OUT_WINDOW_SECONDS
                if (fading) {
                    // 仅通过 TTS KEY_PARAM_VOLUME 从 1.0 线性渐弱至 0.05，绝不动系统总音量
                    val factor = (remaining.toFloat() / FADE_OUT_WINDOW_SECONDS).coerceIn(0.05f, 1.0f)
                    currentVolumeFactor = factor
                } else {
                    currentVolumeFactor = 1.0f
                }

                stateHolder.update {
                    it.copy(
                        sleepTimerRemainingSec = remaining,
                        isFadingOut = fading,
                        currentVolumeFactor = currentVolumeFactor
                    )
                }

                // 定期刷新通知栏上的倒计时文本
                if (remaining % 15 == 0 || (fading && remaining % 5 == 0) || remaining <= 3) {
                    updateNotification(asForeground = stateHolder.current.isPlaying)
                }
            }

            // 倒计时结束：先停止并暂停，再重置音量因子以便下次正常收听
            currentVolumeFactor = 1.0f
            stateHolder.update {
                it.copy(
                    sleepTimerOption = SleepTimerOption.OFF,
                    sleepTimerRemainingSec = 0,
                    isFadingOut = false,
                    currentVolumeFactor = 1.0f
                )
            }
            pausePlayback(save = true)
        }
    }

    private fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        currentVolumeFactor = 1.0f
        stateHolder.update {
            it.copy(
                sleepTimerOption = SleepTimerOption.OFF,
                sleepTimerRemainingSec = 0,
                isFadingOut = false,
                currentVolumeFactor = 1.0f
            )
        }
        updateNotification(asForeground = stateHolder.current.isPlaying)
    }

    private fun persistCurrentProgressAsync() {
        val st = stateHolder.current
        val bookId = st.activeBookId ?: return
        val chIdx = st.chapterIndex
        val sentIdx = st.currentSentenceIndex
        val chTitle = st.chapterTitle
        serviceScope.launch(Dispatchers.IO) {
            repository.saveProgress(bookId, chIdx, sentIdx, chTitle)
        }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(audioFocusListener)
        }
        hasAudioFocus = false
    }

    private fun updateMediaMetadata() {
        val st = stateHolder.current
        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, st.bookTitle.ifBlank { getString(R.string.app_name) })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, st.chapterTitle.ifBlank { "准备就绪" })
            .putString(MediaMetadata.METADATA_KEY_ALBUM, getString(R.string.app_name))
            .build()
        mediaSession?.setMetadata(meta)
    }

    private fun updateMediaPlaybackState(playing: Boolean) {
        val actions = MediaPlaybackState.ACTION_PLAY or
            MediaPlaybackState.ACTION_PAUSE or
            MediaPlaybackState.ACTION_PLAY_PAUSE or
            MediaPlaybackState.ACTION_SKIP_TO_PREVIOUS or
            MediaPlaybackState.ACTION_SKIP_TO_NEXT or
            MediaPlaybackState.ACTION_STOP
        val state = MediaPlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (playing) MediaPlaybackState.STATE_PLAYING else MediaPlaybackState.STATE_PAUSED,
                0L,
                stateHolder.current.speechRate
            )
            .build()
        mediaSession?.setPlaybackState(state)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val st = stateHolder.current
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_READER, true)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPi = serviceActionPendingIntent(ACTION_PREV_SENTENCE, 11)
        val togglePi = serviceActionPendingIntent(ACTION_TOGGLE_PLAY, 12)
        val nextPi = serviceActionPendingIntent(ACTION_NEXT_SENTENCE, 13)

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            getString(R.string.action_prev_sentence),
            prevPi
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            ),
            if (st.isPlaying) getString(R.string.action_pause) else getString(R.string.action_play),
            togglePi
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            getString(R.string.action_next_sentence),
            nextPi
        ).build()

        val subtitleParts = buildList {
            if (st.chapterTitle.isNotBlank()) add(st.chapterTitle)
            if (st.sleepTimerDisplayText.isNotBlank()) add(st.sleepTimerDisplayText)
        }
        val contentText = subtitleParts.joinToString(" · ").ifBlank { "准备就绪" }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { mediaStyle.setMediaSession(it) }

        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(st.bookTitle.ifBlank { getString(R.string.app_name) })
            .setContentText(contentText)
            .setContentIntent(contentPi)
            .setOngoing(st.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(mediaStyle)
            .build()
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateNotification(asForeground: Boolean) {
        if (stateHolder.current.activeBookId == null) return
        val notification = buildNotification()
        val manager = getSystemService(NotificationManager::class.java)
        if (asForeground) {
            try {
                val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            } catch (_: Exception) {
                manager?.notify(NOTIFICATION_ID, notification)
            }
        } else {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            manager?.notify(NOTIFICATION_ID, notification)
        }
    }
}
