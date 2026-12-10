package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.control.DeviceStatusSnapshot
import com.example.control.InstalledAppInfo
import com.example.data.local.ChatMessageEntity
import com.example.data.local.VoiceShortcutEntity
import com.example.data.prefs.AppThemeStyle
import com.example.data.prefs.GirlVoiceProfile
import com.example.data.prefs.JannatSettings
import com.example.data.prefs.VoiceLanguage
import com.example.service.JannatAssistantRuntime
import com.example.service.JannatBackgroundService
import com.example.service.JannatVoiceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class JannatViewModel(application: Application) : AndroidViewModel(application) {

    private val runtime = JannatAssistantRuntime.getInstance(application)

    val voiceState: StateFlow<JannatVoiceState> = runtime.voiceState
    val partialTranscript: StateFlow<String> = runtime.partialTranscript
    val voiceRmsDb: StateFlow<Float> = runtime.voiceRmsDb
    val isBackgroundRunning: StateFlow<Boolean> = runtime.isBackgroundServiceRunning
    val lastError: StateFlow<String?> = runtime.lastError
    val deviceStatus: StateFlow<DeviceStatusSnapshot> = runtime.deviceStatus
    val settings: StateFlow<JannatSettings> = runtime.settings

    val messages: StateFlow<List<ChatMessageEntity>> = runtime.messages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val shortcuts: StateFlow<List<VoiceShortcutEntity>> = runtime.shortcuts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    val filteredApps: StateFlow<List<InstalledAppInfo>> = combine(
        runtime.installedApps,
        _appSearchQuery
    ) { apps, query ->
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) apps
        else apps.filter {
            it.label.lowercase().contains(trimmed) ||
                it.packageName.lowercase().contains(trimmed)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val totalInstalledAppsCount: StateFlow<Int> = runtime.installedApps
        .combine(_appSearchQuery) { apps, _ -> apps.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun updateAppSearchQuery(query: String) {
        _appSearchQuery.value = query
    }

    fun sendTextCommand() {
        val text = _inputText.value.trim()
        if (text.isEmpty()) return
        _inputText.value = ""
        runtime.submitCommand(text, fromVoice = false)
    }

    fun sendQuickCommand(prompt: String) {
        runtime.submitCommand(prompt, fromVoice = false)
    }

    fun onOrbOrMicTapped() {
        when (voiceState.value) {
            JannatVoiceState.LISTENING, JannatVoiceState.SPEAKING -> {
                runtime.stopListeningAndSpeaking()
            }
            JannatVoiceState.THINKING -> Unit
            JannatVoiceState.IDLE -> {
                runtime.startListening(fromContinuousLoop = false)
            }
        }
    }

    fun startVoiceListening() {
        runtime.startListening(fromContinuousLoop = false)
    }

    fun speakReply(text: String) {
        runtime.speakOut(text)
    }

    fun hasRecordAudioPermission(): Boolean = runtime.hasRecordAudioPermission()

    fun hasContactsPermission(): Boolean = runtime.hasContactsPermission()

    fun setBackgroundServiceEnabled(context: Context, enabled: Boolean) {
        if (enabled) {
            JannatBackgroundService.start(context)
        } else {
            JannatBackgroundService.stop(context)
        }
    }

    fun executeQuickControl(actionType: String, target: String? = null, spokenConfirm: String? = null) {
        runtime.executeDirectQuickAction(actionType, target, spokenConfirm)
    }

    fun launchInstalledApp(app: InstalledAppInfo) {
        runtime.launchInstalledApp(app)
    }

    fun refreshDeviceState() {
        runtime.refreshDeviceState()
    }

    fun clearError() {
        runtime.clearError()
    }

    fun clearHistory() {
        runtime.clearHistory()
    }

    fun addShortcut(triggerPhrase: String, commandPrompt: String, description: String) {
        if (triggerPhrase.isBlank() || commandPrompt.isBlank()) return
        runtime.addShortcut(triggerPhrase, commandPrompt, description)
    }

    fun deleteShortcut(id: Long) {
        runtime.deleteShortcut(id)
    }

    fun updateAssistantName(name: String) {
        runtime.updateAssistantName(name)
    }

    fun updateLanguage(language: VoiceLanguage) {
        runtime.updateLanguage(language)
    }

    fun updateGirlVoice(profile: GirlVoiceProfile) {
        runtime.updateGirlVoice(profile)
    }

    fun updateThemeStyle(theme: AppThemeStyle) {
        runtime.updateThemeStyle(theme)
    }

    fun updateAutoSpeak(enabled: Boolean) {
        runtime.updateAutoSpeak(enabled)
    }

    fun updateUseCloudGirlVoice(enabled: Boolean) {
        runtime.updateUseCloudGirlVoice(enabled)
    }

    fun updateContinuousListening(enabled: Boolean) {
        runtime.updateContinuousListening(enabled)
    }

    fun updateWakeWordOnly(enabled: Boolean) {
        runtime.updateWakeWordOnly(enabled)
    }

    fun updateSpeechRate(rate: Float) {
        runtime.updateSpeechRate(rate)
    }

    fun setAllowAllApps(allowAll: Boolean) {
        runtime.setAllowAllApps(allowAll)
    }

    fun setPackageAllowed(packageName: String, allowed: Boolean) {
        runtime.setPackageAllowed(packageName, allowed)
    }

    fun testVoice() {
        val current = settings.value
        val name = current.assistantName
        val sample = when (current.language) {
            VoiceLanguage.HINGLISH -> "Namaste! Main $name hoon, aapki personal AI assistant. Boliye kya madad karoon?"
            VoiceLanguage.ENGLISH_IN -> "Hello! I am $name, your personal AI assistant. Tell me what to open or control."
            VoiceLanguage.ENGLISH_US -> "Hi there! I am $name, ready to control your phone and talk anytime."
        }
        runtime.speakOut(sample)
    }
}
