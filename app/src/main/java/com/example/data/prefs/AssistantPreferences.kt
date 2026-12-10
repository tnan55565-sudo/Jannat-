package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jannatDataStore: DataStore<Preferences> by preferencesDataStore(name = "jannat_prefs")

enum class VoiceLanguage(val tag: String, val label: String, val subtitle: String) {
    HINGLISH("hi-IN", "Hinglish / Hindi", "Understands Hindi, Hinglish & English"),
    ENGLISH_IN("en-IN", "English (India)", "Indian English recognition & voice"),
    ENGLISH_US("en-US", "English (Global)", "International English voice")
}

enum class GirlVoiceProfile(
    val voiceName: String,
    val displayName: String,
    val description: String,
    val defaultPitch: Float,
    val styleHint: String
) {
    AOEDE(
        voiceName = "Aoede",
        displayName = "Aoede (Sweet Girl)",
        description = "Soft, warm, natural girl voice",
        defaultPitch = 1.15f,
        styleHint = "warm, sweet, friendly young woman"
    ),
    KORE(
        voiceName = "Kore",
        displayName = "Kore (Clear & Calm)",
        description = "Clear, confident, expressive voice",
        defaultPitch = 1.10f,
        styleHint = "clear, calm, confident woman"
    ),
    LEDA(
        voiceName = "Leda",
        displayName = "Leda (Youthful & Cute)",
        description = "Bright, youthful, lively girl voice",
        defaultPitch = 1.22f,
        styleHint = "youthful, lively, cheerful girl"
    ),
    ZEPHYR(
        voiceName = "Zephyr",
        displayName = "Zephyr (Bright & Happy)",
        description = "Upbeat, energetic assistant voice",
        defaultPitch = 1.18f,
        styleHint = "bright, upbeat, helpful young woman"
    )
}

enum class AppThemeStyle(
    val label: String,
    val subtitle: String,
    val isDark: Boolean
) {
    AURORA_EMERALD("Aurora Emerald", "Obsidian dark with glowing emerald", true),
    ROSE_BLOSSOM("Rose Blossom", "Deep velvet pink & bridal gold", true),
    ROYAL_AMETHYST("Royal Amethyst", "Midnight violet & neon sky", true),
    SHAHI_GOLD("Shahi Gold", "Rich warm obsidian & royal gold", true),
    PEARL_LIGHT("Pearl Light", "Crisp daylight white & emerald", false)
}

data class JannatSettings(
    val assistantName: String = "Jannat",
    val language: VoiceLanguage = VoiceLanguage.HINGLISH,
    val girlVoice: GirlVoiceProfile = GirlVoiceProfile.AOEDE,
    val themeStyle: AppThemeStyle = AppThemeStyle.AURORA_EMERALD,
    val autoSpeakReplies: Boolean = true,
    val useCloudGirlVoice: Boolean = true,
    val continuousListening: Boolean = true,
    val wakeWordOnly: Boolean = false,
    val speechRate: Float = 1.0f,
    val backgroundEnabled: Boolean = false,
    val allowAllApps: Boolean = true,
    val blockedPackages: Set<String> = emptySet()
)

class AssistantPreferences(private val context: Context) {
    private object Keys {
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val LANGUAGE = stringPreferencesKey("voice_language")
        val GIRL_VOICE = stringPreferencesKey("girl_voice_profile")
        val THEME_STYLE = stringPreferencesKey("app_theme_style")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_replies")
        val CLOUD_GIRL_VOICE = booleanPreferencesKey("use_cloud_girl_voice")
        val CONTINUOUS_LISTENING = booleanPreferencesKey("continuous_listening")
        val WAKE_WORD_ONLY = booleanPreferencesKey("wake_word_only")
        val SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val BACKGROUND_ENABLED = booleanPreferencesKey("background_enabled")
        val ALLOW_ALL_APPS = booleanPreferencesKey("allow_all_apps")
        val BLOCKED_PACKAGES = stringSetPreferencesKey("blocked_packages")
    }

    val settingsFlow: Flow<JannatSettings> = context.jannatDataStore.data.map { prefs ->
        val name = prefs[Keys.ASSISTANT_NAME]?.trim().takeUnless { it.isNullOrEmpty() } ?: "Jannat"
        val langTag = prefs[Keys.LANGUAGE] ?: VoiceLanguage.HINGLISH.tag
        val lang = VoiceLanguage.entries.firstOrNull { it.tag == langTag } ?: VoiceLanguage.HINGLISH
        val voiceKey = prefs[Keys.GIRL_VOICE] ?: GirlVoiceProfile.AOEDE.name
        val voice = GirlVoiceProfile.entries.firstOrNull { it.name == voiceKey } ?: GirlVoiceProfile.AOEDE
        val themeKey = prefs[Keys.THEME_STYLE] ?: AppThemeStyle.AURORA_EMERALD.name
        val theme = AppThemeStyle.entries.firstOrNull { it.name == themeKey } ?: AppThemeStyle.AURORA_EMERALD

        JannatSettings(
            assistantName = name,
            language = lang,
            girlVoice = voice,
            themeStyle = theme,
            autoSpeakReplies = prefs[Keys.AUTO_SPEAK] ?: true,
            useCloudGirlVoice = prefs[Keys.CLOUD_GIRL_VOICE] ?: true,
            continuousListening = prefs[Keys.CONTINUOUS_LISTENING] ?: true,
            wakeWordOnly = prefs[Keys.WAKE_WORD_ONLY] ?: false,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            backgroundEnabled = prefs[Keys.BACKGROUND_ENABLED] ?: false,
            allowAllApps = prefs[Keys.ALLOW_ALL_APPS] ?: true,
            blockedPackages = prefs[Keys.BLOCKED_PACKAGES] ?: emptySet()
        )
    }

    suspend fun setAssistantName(name: String) {
        val clean = name.trim().take(24).ifEmpty { "Jannat" }
        context.jannatDataStore.edit { it[Keys.ASSISTANT_NAME] = clean }
    }

    suspend fun setLanguage(language: VoiceLanguage) {
        context.jannatDataStore.edit { it[Keys.LANGUAGE] = language.tag }
    }

    suspend fun setGirlVoice(voice: GirlVoiceProfile) {
        context.jannatDataStore.edit { it[Keys.GIRL_VOICE] = voice.name }
    }

    suspend fun setThemeStyle(theme: AppThemeStyle) {
        context.jannatDataStore.edit { it[Keys.THEME_STYLE] = theme.name }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.jannatDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setUseCloudGirlVoice(enabled: Boolean) {
        context.jannatDataStore.edit { it[Keys.CLOUD_GIRL_VOICE] = enabled }
    }

    suspend fun setContinuousListening(enabled: Boolean) {
        context.jannatDataStore.edit { it[Keys.CONTINUOUS_LISTENING] = enabled }
    }

    suspend fun setWakeWordOnly(enabled: Boolean) {
        context.jannatDataStore.edit { it[Keys.WAKE_WORD_ONLY] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.jannatDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setBackgroundEnabled(enabled: Boolean) {
        context.jannatDataStore.edit { it[Keys.BACKGROUND_ENABLED] = enabled }
    }

    suspend fun setAllowAllApps(allowAll: Boolean) {
        context.jannatDataStore.edit { prefs ->
            prefs[Keys.ALLOW_ALL_APPS] = allowAll
            if (allowAll) {
                prefs[Keys.BLOCKED_PACKAGES] = emptySet()
            }
        }
    }

    suspend fun setPackageAllowed(packageName: String, allowed: Boolean) {
        context.jannatDataStore.edit { prefs ->
            val current = (prefs[Keys.BLOCKED_PACKAGES] ?: emptySet()).toMutableSet()
            if (allowed) {
                current.remove(packageName)
            } else {
                current.add(packageName)
                prefs[Keys.ALLOW_ALL_APPS] = false
            }
            prefs[Keys.BLOCKED_PACKAGES] = current
        }
    }
}
