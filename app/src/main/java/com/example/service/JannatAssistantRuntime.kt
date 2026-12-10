package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.JannatAiRepository
import com.example.control.DeviceController
import com.example.control.DeviceStatusSnapshot
import com.example.control.InstalledAppInfo
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JannatDatabase
import com.example.data.local.VoiceShortcutEntity
import com.example.data.prefs.AppThemeStyle
import com.example.data.prefs.AssistantPreferences
import com.example.data.prefs.GirlVoiceProfile
import com.example.data.prefs.JannatSettings
import com.example.data.prefs.VoiceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

private const val TAG = "JannatRuntime"

enum class JannatVoiceState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

class JannatAssistantRuntime private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val database = JannatDatabase.getInstance(appContext)
    private val chatDao = database.chatMessageDao()
    private val shortcutDao = database.voiceShortcutDao()

    val preferences = AssistantPreferences(appContext)
    val deviceController = DeviceController(appContext)
    private val aiRepository = JannatAiRepository()

    val settings: StateFlow<JannatSettings> = preferences.settingsFlow
        .stateIn(scope, SharingStarted.Eagerly, JannatSettings())

    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAllMessages()
    val shortcuts: Flow<List<VoiceShortcutEntity>> = shortcutDao.observeAllShortcuts()

    private val _voiceState = MutableStateFlow(JannatVoiceState.IDLE)
    val voiceState: StateFlow<JannatVoiceState> = _voiceState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceRmsDb = MutableStateFlow(0f)
    val voiceRmsDb: StateFlow<Float> = _voiceRmsDb.asStateFlow()

    private val _isBackgroundServiceRunning = MutableStateFlow(false)
    val isBackgroundServiceRunning: StateFlow<Boolean> = _isBackgroundServiceRunning.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _deviceStatus = MutableStateFlow(deviceController.getDeviceStatusSnapshot())
    val deviceStatus: StateFlow<DeviceStatusSnapshot> = _deviceStatus.asStateFlow()

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var speechJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var activeCommandJob: Job? = null
    private var resumeLoopJob: Job? = null
    private var currentListenFromContinuousLoop = false
    private var suppressAutoResumeOnce = false

    init {
        initTts()
        refreshDeviceState()
        scope.launch {
            settings.collect { current ->
                applyTtsSettings(current)
            }
        }
    }

    private fun initTts() {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                applyTtsSettings(settings.value)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            _voiceState.value = JannatVoiceState.SPEAKING
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            if (_voiceState.value == JannatVoiceState.SPEAKING) {
                                _voiceState.value = JannatVoiceState.IDLE
                            }
                            maybeResumeBackgroundListening()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            if (_voiceState.value == JannatVoiceState.SPEAKING) {
                                _voiceState.value = JannatVoiceState.IDLE
                            }
                        }
                    }
                })
            } else {
                Log.w(TAG, "Android TextToSpeech init status=$status")
            }
        }
    }

    private fun applyTtsSettings(current: JannatSettings) {
        if (!isTtsReady) return
        val engine = tts ?: return

        val candidateLocales = listOf(
            Locale.forLanguageTag(current.language.tag),
            Locale("en", "IN"),
            Locale.US,
            Locale.getDefault()
        )
        for (loc in candidateLocales) {
            val res = engine.setLanguage(loc)
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                break
            }
        }

        // Prefer a female voice from device TTS voices if available
        try {
            val femaleMarkers = listOf("female", "hia", "hie", "sfg", "ene", "enc", "tpf", "iob", "wba", "woman", "girl")
            val voices = engine.voices
            val currentLocLang = engine.voice?.locale?.language ?: current.language.tag.substringBefore("-")
            val bestFemaleVoice = voices
                ?.filter { !it.isNetworkConnectionRequired }
                ?.firstOrNull { voice ->
                    val nameLower = voice.name.lowercase(Locale.US)
                    voice.locale.language == currentLocLang && femaleMarkers.any { it in nameLower }
                }
                ?: voices?.firstOrNull { voice ->
                    val nameLower = voice.name.lowercase(Locale.US)
                    femaleMarkers.any { it in nameLower }
                }
            if (bestFemaleVoice != null) {
                engine.voice = bestFemaleVoice
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to inspect TTS voices", e)
        }

        engine.setPitch(current.girlVoice.defaultPitch)
        engine.setSpeechRate(current.speechRate)
    }

    fun refreshDeviceState() {
        scope.launch(Dispatchers.IO) {
            val apps = deviceController.getInstalledLauncherApps()
            val status = deviceController.getDeviceStatusSnapshot()
            _installedApps.value = apps
            _deviceStatus.value = status
        }
    }

    fun setBackgroundServiceRunning(running: Boolean) {
        _isBackgroundServiceRunning.value = running
        if (!running) {
            resumeLoopJob?.cancel()
            if (_voiceState.value == JannatVoiceState.LISTENING) {
                stopListeningInternal()
            }
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startListening(fromContinuousLoop: Boolean = false) {
        if (!hasRecordAudioPermission()) {
            _lastError.value = "Microphone permission is required to hear voice commands."
            _voiceState.value = JannatVoiceState.IDLE
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _lastError.value = "Speech recognition service is not available on this device. You can type commands below."
            _voiceState.value = JannatVoiceState.IDLE
            return
        }

        mainHandler.post {
            resumeLoopJob?.cancel()
            suppressAutoResumeOnce = false
            currentListenFromContinuousLoop = fromContinuousLoop

            stopActiveAudioPlayback()
            destroySpeechRecognizer()

            try {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                speechRecognizer = recognizer
                recognizer.setRecognitionListener(createRecognitionListener())

                val langTag = settings.value.language.tag
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }

                _partialTranscript.value = ""
                _lastError.value = null
                _voiceState.value = JannatVoiceState.LISTENING
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                _voiceState.value = JannatVoiceState.IDLE
                _lastError.value = "Could not start voice listener: ${e.localizedMessage}"
            }
        }
    }

    fun stopListeningAndSpeaking() {
        suppressAutoResumeOnce = true
        resumeLoopJob?.cancel()
        speechJob?.cancel()
        mainHandler.post {
            stopListeningInternal()
            stopActiveAudioPlayback()
            _voiceState.value = JannatVoiceState.IDLE
            _partialTranscript.value = ""
            _voiceRmsDb.value = 0f
        }
    }

    private fun stopActiveAudioPlayback() {
        try {
            tts?.stop()
        } catch (_: Exception) {}
        try {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null
    }

    private fun stopListeningInternal() {
        destroySpeechRecognizer()
        if (_voiceState.value == JannatVoiceState.LISTENING) {
            _voiceState.value = JannatVoiceState.IDLE
        }
        _voiceRmsDb.value = 0f
    }

    private fun destroySpeechRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying SpeechRecognizer", e)
        } finally {
            speechRecognizer = null
        }
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _voiceState.value = JannatVoiceState.LISTENING
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _voiceRmsDb.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _voiceRmsDb.value = 0f
        }

        override fun onError(error: Int) {
            _voiceRmsDb.value = 0f
            destroySpeechRecognizer()

            val isTimeoutOrNoMatch =
                error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

            if (_voiceState.value == JannatVoiceState.LISTENING) {
                _voiceState.value = JannatVoiceState.IDLE
            }

            if (isTimeoutOrNoMatch &&
                _isBackgroundServiceRunning.value &&
                settings.value.continuousListening &&
                !suppressAutoResumeOnce
            ) {
                scheduleContinuousListening(1000L)
                return
            }

            if (!isTimeoutOrNoMatch) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed."
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Voice recognition network unavailable."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice recognizer is busy, please try again."
                    else -> "Voice recognition interrupted (code $error)."
                }
                _lastError.value = msg
            }
        }

        override fun onResults(results: Bundle?) {
            _voiceRmsDb.value = 0f
            destroySpeechRecognizer()
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val transcript = matches?.firstOrNull()?.trim().orEmpty()
            _partialTranscript.value = ""

            if (transcript.isBlank()) {
                _voiceState.value = JannatVoiceState.IDLE
                maybeResumeBackgroundListening()
                return
            }

            handleSpokenTranscript(transcript)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _partialTranscript.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun handleSpokenTranscript(transcript: String) {
        val currentSettings = settings.value
        val needsWakeWord = currentListenFromContinuousLoop && currentSettings.wakeWordOnly

        if (needsWakeWord) {
            val lower = transcript.lowercase(Locale.getDefault())
            val customName = currentSettings.assistantName.lowercase(Locale.getDefault())
            val wakeMatches = listOf(customName, "jannat", "janat", "hey $customName", "ok $customName")
            val matchedWake = wakeMatches.firstOrNull { it.isNotBlank() && lower.contains(it) }
            if (matchedWake == null) {
                _voiceState.value = JannatVoiceState.IDLE
                maybeResumeBackgroundListening()
                return
            }
            val escapedName = Regex.escape(customName)
            val cleaned = transcript
                .replace(Regex("(?i)\\b(hey|ok|sun|hello)?\\s*(?:$escapedName|jann?at)\\b[,\\s]*"), "")
                .trim()
            if (cleaned.isEmpty()) {
                speakOut("Ji boliye, main sun rahi hoon.")
                return
            }
            submitCommand(cleaned, fromVoice = true)
            return
        }

        submitCommand(transcript, fromVoice = true)
    }

    fun submitCommand(rawInput: String, fromVoice: Boolean = false) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        activeCommandJob?.cancel()
        activeCommandJob = scope.launch {
            _lastError.value = null
            _voiceState.value = JannatVoiceState.THINKING

            try {
                val allShortcuts = shortcutDao.getAllShortcuts()
                val matchedShortcut = allShortcuts.firstOrNull {
                    it.triggerPhrase.trim().equals(trimmed, ignoreCase = true)
                }
                val effectivePrompt = matchedShortcut?.commandPrompt ?: trimmed

                chatDao.insertMessage(
                    ChatMessageEntity(
                        role = "user",
                        text = trimmed
                    )
                )

                val apps = deviceController.getInstalledLauncherApps()
                _installedApps.value = apps
                val status = deviceController.getDeviceStatusSnapshot()
                _deviceStatus.value = status
                val recentHistory = chatDao.getRecentMessages(limit = 8).reversed()
                val currentSettings = settings.value

                val plan = aiRepository.interpretAndRespond(
                    assistantName = currentSettings.assistantName,
                    userMessage = effectivePrompt,
                    installedApps = apps.map { it.label },
                    deviceStatus = status,
                    recentHistory = recentHistory,
                    preferredLanguage = currentSettings.language
                )

                val execResult = if (plan.actionType != "NONE") {
                    deviceController.executeAction(
                        actionType = plan.actionType,
                        target = plan.target,
                        messageBody = plan.messageBody,
                        hour = plan.hour,
                        minute = plan.minute,
                        durationSeconds = plan.durationSeconds,
                        allowAllApps = currentSettings.allowAllApps,
                        blockedPackages = currentSettings.blockedPackages
                    )
                } else {
                    null
                }

                _deviceStatus.value = deviceController.getDeviceStatusSnapshot()

                val finalReply = if (execResult != null && !execResult.executed && execResult.detailMessage.isNotBlank()) {
                    "${plan.reply} (${execResult.detailMessage})"
                } else {
                    plan.reply
                }

                chatDao.insertMessage(
                    ChatMessageEntity(
                        role = "jannat",
                        text = finalReply,
                        actionLabel = execResult?.actionLabel?.takeIf { it.isNotBlank() },
                        actionSuccess = execResult?.executed ?: true
                    )
                )

                val shouldSpeak = currentSettings.autoSpeakReplies ||
                    fromVoice ||
                    _isBackgroundServiceRunning.value

                if (shouldSpeak) {
                    speakOut(finalReply)
                } else {
                    _voiceState.value = JannatVoiceState.IDLE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Command processing failed", e)
                val msg = e.localizedMessage ?: "Could not connect to AI assistant."
                _lastError.value = msg
                _voiceState.value = JannatVoiceState.IDLE
                maybeResumeBackgroundListening()
            }
        }
    }

    fun executeDirectQuickAction(actionType: String, target: String? = null, spokenConfirm: String? = null) {
        scope.launch {
            val currentSettings = settings.value
            val result = deviceController.executeAction(
                actionType = actionType,
                target = target,
                allowAllApps = currentSettings.allowAllApps,
                blockedPackages = currentSettings.blockedPackages
            )
            _deviceStatus.value = deviceController.getDeviceStatusSnapshot()
            val message = spokenConfirm ?: result.detailMessage.ifBlank { result.actionLabel }
            chatDao.insertMessage(
                ChatMessageEntity(
                    role = "jannat",
                    text = message,
                    actionLabel = result.actionLabel,
                    actionSuccess = result.executed
                )
            )
            if (currentSettings.autoSpeakReplies) {
                speakOut(message)
            }
        }
    }

    fun launchInstalledApp(app: InstalledAppInfo) {
        scope.launch {
            val currentSettings = settings.value
            if (!currentSettings.allowAllApps && app.packageName in currentSettings.blockedPackages) {
                val blockedMsg = "${app.label} abhi blocked hai. Apps tab me allow karein."
                _lastError.value = blockedMsg
                if (currentSettings.autoSpeakReplies) {
                    speakOut(blockedMsg)
                }
                return@launch
            }
            val result = deviceController.launchPackage(app)
            val reply = if (result.executed) "${app.label} khol rahi hoon." else result.detailMessage
            chatDao.insertMessage(
                ChatMessageEntity(
                    role = "jannat",
                    text = reply,
                    actionLabel = result.actionLabel,
                    actionSuccess = result.executed
                )
            )
            if (currentSettings.autoSpeakReplies) {
                speakOut(reply)
            }
        }
    }

    fun speakOut(text: String) {
        if (text.isBlank()) return
        speechJob?.cancel()
        stopActiveAudioPlayback()
        deviceController.ensureAudibleMediaVolumeIfZero()

        val currentSettings = settings.value
        _voiceState.value = JannatVoiceState.SPEAKING

        speechJob = scope.launch {
            if (currentSettings.useCloudGirlVoice) {
                val wavBytes = withContext(Dispatchers.IO) {
                    aiRepository.synthesizeGirlSpeechWav(
                        text = text,
                        voiceProfile = currentSettings.girlVoice
                    )
                }
                if (wavBytes != null && wavBytes.isNotEmpty()) {
                    val played = playWavBytes(wavBytes)
                    if (played) {
                        return@launch
                    }
                }
            }

            // Fallback to Android device TTS with female voice & pitch
            speakWithAndroidTts(text)
        }
    }

    private suspend fun playWavBytes(wavBytes: ByteArray): Boolean {
        return try {
            val tempFile = withContext(Dispatchers.IO) {
                File.createTempFile("jannat_voice_", ".wav", appContext.cacheDir).apply {
                    writeBytes(wavBytes)
                }
            }
            withContext(Dispatchers.Main.immediate) {
                stopActiveAudioPlayback()
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(tempFile.absolutePath)
                    setOnCompletionListener { mp ->
                        mp.release()
                        if (mediaPlayer === mp) mediaPlayer = null
                        tempFile.delete()
                        if (_voiceState.value == JannatVoiceState.SPEAKING) {
                            _voiceState.value = JannatVoiceState.IDLE
                        }
                        maybeResumeBackgroundListening()
                    }
                    setOnErrorListener { mp, what, extra ->
                        Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                        mp.release()
                        if (mediaPlayer === mp) mediaPlayer = null
                        tempFile.delete()
                        if (_voiceState.value == JannatVoiceState.SPEAKING) {
                            _voiceState.value = JannatVoiceState.IDLE
                        }
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = player
                _voiceState.value = JannatVoiceState.SPEAKING
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play Gemini girl WAV audio", e)
            false
        }
    }

    private fun speakWithAndroidTts(text: String) {
        if (!isTtsReady) {
            _voiceState.value = JannatVoiceState.IDLE
            _lastError.value = "Voice engine is still initializing or unavailable on this device."
            maybeResumeBackgroundListening()
            return
        }
        mainHandler.post {
            _voiceState.value = JannatVoiceState.SPEAKING
            val utteranceId = UUID.randomUUID().toString()
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                Log.w(TAG, "Android TTS speak returned error=$result")
                _voiceState.value = JannatVoiceState.IDLE
                maybeResumeBackgroundListening()
            }
        }
    }

    private fun maybeResumeBackgroundListening() {
        if (_isBackgroundServiceRunning.value &&
            settings.value.continuousListening &&
            !suppressAutoResumeOnce &&
            hasRecordAudioPermission()
        ) {
            scheduleContinuousListening(600L)
        }
    }

    private fun scheduleContinuousListening(delayMs: Long) {
        resumeLoopJob?.cancel()
        resumeLoopJob = scope.launch {
            delay(delayMs)
            if (_isBackgroundServiceRunning.value &&
                settings.value.continuousListening &&
                _voiceState.value == JannatVoiceState.IDLE
            ) {
                startListening(fromContinuousLoop = true)
            }
        }
    }

    fun clearHistory() {
        scope.launch(Dispatchers.IO) {
            chatDao.clearAll()
        }
    }

    fun addShortcut(triggerPhrase: String, commandPrompt: String, description: String) {
        scope.launch(Dispatchers.IO) {
            shortcutDao.insertShortcut(
                VoiceShortcutEntity(
                    triggerPhrase = triggerPhrase.trim(),
                    commandPrompt = commandPrompt.trim(),
                    description = description.trim()
                )
            )
        }
    }

    fun deleteShortcut(id: Long) {
        scope.launch(Dispatchers.IO) {
            shortcutDao.deleteShortcut(id)
        }
    }

    fun updateAssistantName(name: String) {
        scope.launch { preferences.setAssistantName(name) }
    }

    fun updateLanguage(language: VoiceLanguage) {
        scope.launch { preferences.setLanguage(language) }
    }

    fun updateGirlVoice(profile: GirlVoiceProfile) {
        scope.launch { preferences.setGirlVoice(profile) }
    }

    fun updateThemeStyle(theme: AppThemeStyle) {
        scope.launch { preferences.setThemeStyle(theme) }
    }

    fun updateAutoSpeak(enabled: Boolean) {
        scope.launch { preferences.setAutoSpeak(enabled) }
    }

    fun updateUseCloudGirlVoice(enabled: Boolean) {
        scope.launch { preferences.setUseCloudGirlVoice(enabled) }
    }

    fun updateContinuousListening(enabled: Boolean) {
        scope.launch { preferences.setContinuousListening(enabled) }
    }

    fun updateWakeWordOnly(enabled: Boolean) {
        scope.launch { preferences.setWakeWordOnly(enabled) }
    }

    fun updateSpeechRate(rate: Float) {
        scope.launch { preferences.setSpeechRate(rate) }
    }

    fun setBackgroundPreference(enabled: Boolean) {
        scope.launch { preferences.setBackgroundEnabled(enabled) }
    }

    fun setAllowAllApps(allowAll: Boolean) {
        scope.launch { preferences.setAllowAllApps(allowAll) }
    }

    fun setPackageAllowed(packageName: String, allowed: Boolean) {
        scope.launch { preferences.setPackageAllowed(packageName, allowed) }
    }

    companion object {
        @Volatile
        private var INSTANCE: JannatAssistantRuntime? = null

        fun getInstance(context: Context): JannatAssistantRuntime {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: JannatAssistantRuntime(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }
}
