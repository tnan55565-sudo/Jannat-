package com.example.ai

import android.util.Log
import com.example.control.DeviceStatusSnapshot
import com.example.data.local.ChatMessageEntity
import com.example.data.prefs.GirlVoiceProfile
import com.example.data.prefs.VoiceLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "JannatAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val TTS_TIMEOUT_MS = 18_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class JannatCommandPlan(
    val reply: String,
    val actionType: String,
    val target: String? = null,
    val messageBody: String? = null,
    val hour: Int? = null,
    val minute: Int? = null,
    val durationSeconds: Int? = null
)

class JannatAiRepository {

    private val supportedActions = listOf(
        "NONE",
        "OPEN_APP",
        "FLASHLIGHT_ON",
        "FLASHLIGHT_OFF",
        "FLASHLIGHT_TOGGLE",
        "VOLUME_UP",
        "VOLUME_DOWN",
        "VOLUME_MUTE",
        "VOLUME_MAX",
        "MEDIA_PLAY_PAUSE",
        "MEDIA_NEXT",
        "MEDIA_PREVIOUS",
        "OPEN_WIFI_SETTINGS",
        "OPEN_BLUETOOTH_SETTINGS",
        "OPEN_DISPLAY_SETTINGS",
        "OPEN_SOUND_SETTINGS",
        "OPEN_BATTERY_SETTINGS",
        "OPEN_DEVICE_SETTINGS",
        "SET_ALARM",
        "SET_TIMER",
        "DIAL_PHONE",
        "SEND_SMS",
        "WHATSAPP_MESSAGE",
        "WEB_SEARCH",
        "YOUTUBE_SEARCH",
        "OPEN_URL",
        "CHECK_BATTERY",
        "CHECK_TIME_DATE",
        "CHECK_NETWORK"
    )

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Warm, concise spoken reply from the female AI assistant in the user's language (Hinglish, Hindi, or English). 1 to 3 sentences."
            ),
            "actionType" to Schema.enumeration(
                values = supportedActions,
                description = "Exact Android device control action to execute, or NONE if purely conversational."
            ),
            "target" to Schema.string(
                description = "Parameter for actionType: app name for OPEN_APP, phone number or contact name for DIAL_PHONE/SEND_SMS/WHATSAPP_MESSAGE, query for WEB_SEARCH/YOUTUBE_SEARCH, URL for OPEN_URL, or label for SET_ALARM/SET_TIMER.",
                nullable = true
            ),
            "messageBody" to Schema.string(
                description = "Message body when actionType is SEND_SMS or WHATSAPP_MESSAGE.",
                nullable = true
            ),
            "hour" to Schema.integer(
                description = "Hour (0-23) when actionType is SET_ALARM.",
                nullable = true
            ),
            "minute" to Schema.integer(
                description = "Minute (0-59) when actionType is SET_ALARM.",
                nullable = true
            ),
            "durationSeconds" to Schema.integer(
                description = "Duration in seconds when actionType is SET_TIMER.",
                nullable = true
            )
        ),
        optionalProperties = listOf("target", "messageBody", "hour", "minute", "durationSeconds")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = commandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        assistantName: String
    ): GenerativeModel {
        val instruction = content {
            text(
                """
                You are $assistantName, a loyal, warm, sweet-voiced female personal AI assistant living inside the user's Android mobile phone.
                Language & Persona:
                - Always use feminine grammar in Hindi/Hinglish (e.g. "Main $assistantName hoon", "khol rahi hoon", "kar diya hai", "bata rahi hoon").
                - Match the user's language seamlessly: Hinglish, Hindi, or English. Keep spoken replies concise, warm, and natural (1-3 crisp sentences).
                - If the user asks to open any app (YouTube, Facebook, WhatsApp, Instagram, Chrome, Camera, etc.), pick OPEN_APP and put the app name into "target".
                - If the user asks to play/search a video or song on YouTube, use YOUTUBE_SEARCH with the query in "target".
                - If the user asks to call someone (e.g., "Mom ko call karo" or "9876543210 par call lagao"), use DIAL_PHONE with the contact name or number in "target".
                - If the user asks to send an SMS message, use SEND_SMS with recipient in "target" and text in "messageBody". If they mention WhatsApp message, use WHATSAPP_MESSAGE.
                - For battery, time, date, or network questions, use the live Device Status provided and pick CHECK_BATTERY / CHECK_TIME_DATE / CHECK_NETWORK.
                - For Wi-Fi or Bluetooth, use OPEN_WIFI_SETTINGS or OPEN_BLUETOOTH_SETTINGS and explain clearly.
                """.trimIndent()
            )
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildConfig(level),
            systemInstruction = instruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun interpretAndRespond(
        assistantName: String,
        userMessage: String,
        installedApps: List<String>,
        deviceStatus: DeviceStatusSnapshot,
        recentHistory: List<ChatMessageEntity>,
        preferredLanguage: VoiceLanguage
    ): JannatCommandPlan {
        val primary = createModel("gemini-4-hydrogen", ThinkingLevel.LOW, assistantName)
        val fallback = createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, assistantName)

        val appsSummary = installedApps.take(80).joinToString(", ")
        val historyBlock = if (recentHistory.isEmpty()) {
            "None"
        } else {
            recentHistory.takeLast(6).joinToString("\n") { msg ->
                val speaker = if (msg.role == "user") "User" else assistantName
                "$speaker: ${msg.text}"
            }
        }

        val prompt = """
            Assistant Name: $assistantName
            Preferred voice language setting: ${preferredLanguage.label} (${preferredLanguage.tag})
            Live Device Status:
            - Time: ${deviceStatus.currentTime}, Date: ${deviceStatus.currentDate}
            - Battery: ${deviceStatus.batteryPercent}% (Charging: ${deviceStatus.isCharging})
            - Media Volume: ${deviceStatus.volumePercent}% (Muted: ${deviceStatus.isMuted})
            - Flashlight On: ${deviceStatus.isTorchOn}
            - Network: ${deviceStatus.networkLabel}
            
            Installed Apps on Device:
            $appsSummary
            
            Recent Conversation:
            $historyBlock
            
            Current User Input:
            $userMessage
        """.trimIndent()

        val rawJson = runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("$assistantName AI returned an empty response.")
        }

        val json = JSONObject(rawJson)
        val reply = json.optString("reply").ifBlank { "Ji, samajh gayi." }
        val actionType = json.optString("actionType", "NONE")
        val target = if (json.isNull("target")) null else json.optString("target").takeIf { it.isNotBlank() }
        val messageBody = if (json.isNull("messageBody")) null else json.optString("messageBody").takeIf { it.isNotBlank() }
        val hour = if (json.isNull("hour")) null else json.optInt("hour")
        val minute = if (json.isNull("minute")) null else json.optInt("minute")
        val durationSeconds = if (json.isNull("durationSeconds")) null else json.optInt("durationSeconds")

        return JannatCommandPlan(
            reply = reply,
            actionType = actionType,
            target = target,
            messageBody = messageBody,
            hour = hour,
            minute = minute,
            durationSeconds = durationSeconds
        )
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun synthesizeGirlSpeechWav(
        text: String,
        voiceProfile: GirlVoiceProfile
    ): ByteArray? {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return null

        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                voice = Voice(voiceProfile.voiceName)
            )
        }

        val prompt = content {
            text(
                text = cleanText,
                speechMetadata = SpeechMetadata(style = voiceProfile.styleHint)
            )
        }

        suspend fun requestModel(modelName: String): ByteArray? {
            val ttsModel = Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config
            )
            val response = withTimeout(TTS_TIMEOUT_MS) {
                ttsModel.generateContent(prompt)
            }
            val part = response.candidates.firstOrNull()?.content?.parts?.firstOrNull()
            return (part as? InlineDataPart)?.inlineData
        }

        return try {
            requestModel("gemini-3.8-flash-lite-tts")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "flash-lite-tts failed, trying gemini-3.8-flash-tts", e)
            try {
                requestModel("gemini-3.8-flash-tts")
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                Log.w(TAG, "Cloud girl TTS failed, will fall back to device TTS", e2)
                null
            }
        }
    }
}
