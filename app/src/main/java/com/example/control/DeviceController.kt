package com.example.control

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "DeviceController"

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class DeviceStatusSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val volumePercent: Int,
    val isMuted: Boolean,
    val networkLabel: String,
    val isTorchOn: Boolean,
    val currentTime: String,
    val currentDate: String
)

data class ActionExecutionResult(
    val executed: Boolean,
    val actionLabel: String,
    val detailMessage: String
)

class DeviceController(private val context: Context) {

    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isTorchOn = MutableStateFlow(false)
    val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            _isTorchOn.value = enabled
        }
    }

    init {
        try {
            cameraManager?.registerTorchCallback(
                torchCallback,
                Handler(Looper.getMainLooper())
            )
        } catch (e: Exception) {
            Log.w(TAG, "Torch callback registration unavailable", e)
        }
    }

    fun getInstalledLauncherApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val selfPackage = context.packageName
        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == selfPackage) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isEmpty()) return@mapNotNull null
                InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    fun getDeviceStatusSnapshot(): DeviceStatusSnapshot {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val currVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val volPct = if (maxVol > 0) (currVol * 100) / maxVol else 0

        val networkLabel = getNetworkLabel()
        val now = Date()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())

        return DeviceStatusSnapshot(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            volumePercent = volPct,
            isMuted = currVol == 0,
            networkLabel = networkLabel,
            isTorchOn = _isTorchOn.value,
            currentTime = timeFmt.format(now),
            currentDate = dateFmt.format(now)
        )
    }

    fun ensureAudibleMediaVolumeIfZero() {
        val am = audioManager ?: return
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (current == 0) {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (max * 0.7f).toInt().coerceAtLeast(1)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    private fun getNetworkLabel(): String {
        val cm = connectivityManager ?: return "Unknown"
        val activeNetwork = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
    }

    fun executeAction(
        actionType: String,
        target: String? = null,
        messageBody: String? = null,
        hour: Int? = null,
        minute: Int? = null,
        durationSeconds: Int? = null,
        allowAllApps: Boolean = true,
        blockedPackages: Set<String> = emptySet()
    ): ActionExecutionResult {
        return when (actionType.uppercase(Locale.US)) {
            "NONE" -> ActionExecutionResult(true, "Conversation", "")
            "OPEN_APP" -> openApp(target.orEmpty(), allowAllApps, blockedPackages)
            "FLASHLIGHT_ON" -> setFlashlight(true)
            "FLASHLIGHT_OFF" -> setFlashlight(false)
            "FLASHLIGHT_TOGGLE" -> setFlashlight(!_isTorchOn.value)
            "VOLUME_UP" -> adjustVolume(AudioManager.ADJUST_RAISE, "Volume Up")
            "VOLUME_DOWN" -> adjustVolume(AudioManager.ADJUST_LOWER, "Volume Down")
            "VOLUME_MUTE" -> setExactVolumePercent(0, "Volume Muted")
            "VOLUME_MAX" -> setExactVolumePercent(100, "Volume Max")
            "MEDIA_PLAY_PAUSE" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Media Play/Pause")
            "MEDIA_NEXT" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next Track")
            "MEDIA_PREVIOUS" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous Track")
            "OPEN_WIFI_SETTINGS" -> openWifiPanel()
            "OPEN_BLUETOOTH_SETTINGS" -> openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth Settings")
            "OPEN_DISPLAY_SETTINGS" -> openSystemSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display Settings")
            "OPEN_SOUND_SETTINGS" -> openSystemSettings(Settings.ACTION_SOUND_SETTINGS, "Sound Settings")
            "OPEN_BATTERY_SETTINGS" -> openSystemSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery Settings")
            "OPEN_DEVICE_SETTINGS" -> openSystemSettings(Settings.ACTION_SETTINGS, "Device Settings")
            "SET_ALARM" -> setAlarm(hour ?: 7, minute ?: 0, target)
            "SET_TIMER" -> setTimer(durationSeconds ?: 60, target)
            "DIAL_PHONE" -> dialPhone(target.orEmpty())
            "SEND_SMS" -> sendSms(target.orEmpty(), messageBody.orEmpty())
            "WHATSAPP_MESSAGE" -> sendWhatsAppMessage(target.orEmpty(), messageBody.orEmpty())
            "WEB_SEARCH" -> openWebUrl(
                "https://www.google.com/search?q=${encodeQuery(target.orEmpty())}",
                "Google Search: ${target.orEmpty()}"
            )
            "YOUTUBE_SEARCH" -> openWebUrl(
                "https://www.youtube.com/results?search_query=${encodeQuery(target.orEmpty())}",
                "YouTube Search: ${target.orEmpty()}"
            )
            "OPEN_URL" -> openWebUrl(normalizeUrl(target.orEmpty()), "Opened Link")
            "CHECK_BATTERY" -> {
                val status = getDeviceStatusSnapshot()
                val chargingText = if (status.isCharging) "charging" else "not charging"
                ActionExecutionResult(
                    true,
                    "Battery ${status.batteryPercent}%",
                    "Battery is ${status.batteryPercent}% ($chargingText)"
                )
            }
            "CHECK_TIME_DATE" -> {
                val status = getDeviceStatusSnapshot()
                ActionExecutionResult(
                    true,
                    status.currentTime,
                    "${status.currentTime}, ${status.currentDate}"
                )
            }
            "CHECK_NETWORK" -> {
                val status = getDeviceStatusSnapshot()
                ActionExecutionResult(true, status.networkLabel, "Network: ${status.networkLabel}")
            }
            else -> ActionExecutionResult(false, "Unknown Action", "Unsupported action: $actionType")
        }
    }

    fun openApp(
        rawQuery: String,
        allowAllApps: Boolean = true,
        blockedPackages: Set<String> = emptySet()
    ): ActionExecutionResult {
        val query = rawQuery.trim().lowercase(Locale.getDefault())
        if (query.isEmpty()) {
            return ActionExecutionResult(false, "Open App", "No app name specified")
        }

        val apps = getInstalledLauncherApps()
        val aliasMap = mapOf(
            "yt" to listOf("youtube"),
            "youtube" to listOf("youtube"),
            "wa" to listOf("whatsapp"),
            "whatsapp" to listOf("whatsapp"),
            "insta" to listOf("instagram"),
            "instagram" to listOf("instagram"),
            "fb" to listOf("facebook"),
            "facebook" to listOf("facebook"),
            "browser" to listOf("chrome", "browser", "firefox", "edge"),
            "photos" to listOf("photos", "gallery"),
            "gallery" to listOf("gallery", "photos"),
            "music" to listOf("yt music", "youtube music", "spotify", "music"),
            "phone" to listOf("phone", "dialer", "contacts"),
            "dialer" to listOf("phone", "dialer"),
            "messages" to listOf("messages", "messaging"),
            "sms" to listOf("messages", "messaging"),
            "clock" to listOf("clock", "alarm"),
            "alarm" to listOf("clock"),
            "mail" to listOf("gmail", "mail", "email"),
            "play store" to listOf("play store", "google play")
        )

        val candidates = listOf(query) + (aliasMap[query] ?: emptyList())

        var matchedApp: InstalledAppInfo? = null
        for (candidate in candidates) {
            matchedApp = apps.firstOrNull { it.label.lowercase(Locale.getDefault()) == candidate }
                ?: apps.firstOrNull { it.label.lowercase(Locale.getDefault()).contains(candidate) }
                ?: apps.firstOrNull { it.packageName.lowercase(Locale.getDefault()).contains(candidate) }
            if (matchedApp != null) break
        }

        if (matchedApp != null) {
            if (!allowAllApps && matchedApp.packageName in blockedPackages) {
                return ActionExecutionResult(
                    false,
                    "App Blocked",
                    "${matchedApp.label} is blocked in Apps permissions. Allow it in the Apps tab."
                )
            }
            return launchPackage(matchedApp)
        }

        // Standard system & web Intent fallbacks when native app isn't present
        return when {
            query.contains("camera") -> launchIntent(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                "Camera"
            )
            query.contains("phone") || query.contains("dial") -> launchIntent(
                Intent(Intent.ACTION_DIAL),
                "Phone Dialer"
            )
            query.contains("setting") -> openSystemSettings(Settings.ACTION_SETTINGS, "Settings")
            query.contains("alarm") || query.contains("clock") -> launchIntent(
                Intent(AlarmClock.ACTION_SHOW_ALARMS),
                "Clock & Alarms"
            )
            query.contains("youtube") || query == "yt" -> openWebUrl("https://www.youtube.com", "YouTube")
            query.contains("facebook") || query == "fb" -> openWebUrl("https://www.facebook.com", "Facebook")
            query.contains("instagram") || query == "insta" -> openWebUrl("https://www.instagram.com", "Instagram")
            query.contains("whatsapp") || query == "wa" -> openWebUrl("https://web.whatsapp.com", "WhatsApp")
            query.contains("google") || query.contains("chrome") -> openWebUrl("https://www.google.com", "Google")
            query.contains("map") -> launchIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")),
                "Maps"
            )
            else -> ActionExecutionResult(
                false,
                "App Not Found",
                "Could not find '$rawQuery' installed on this device"
            )
        }
    }

    fun launchPackage(app: InstalledAppInfo): ActionExecutionResult {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
            ?: return ActionExecutionResult(false, app.label, "Cannot launch ${app.label}")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(launchIntent)
            ActionExecutionResult(true, "Opened ${app.label}", "Launched ${app.label}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch ${app.packageName}", e)
            ActionExecutionResult(false, app.label, "Failed to open ${app.label}: ${e.localizedMessage}")
        }
    }

    fun setFlashlight(enable: Boolean): ActionExecutionResult {
        val manager = cameraManager
            ?: return ActionExecutionResult(false, "Flashlight", "Camera service unavailable")
        return try {
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionExecutionResult(false, "Flashlight", "No flashlight hardware found")

            manager.setTorchMode(cameraId, enable)
            _isTorchOn.value = enable
            val stateLabel = if (enable) "Flashlight On" else "Flashlight Off"
            ActionExecutionResult(true, stateLabel, stateLabel)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set torch mode", e)
            ActionExecutionResult(
                false,
                "Flashlight Unavailable",
                "Flashlight error: ${e.localizedMessage ?: "Not supported on this device"}"
            )
        }
    }

    private fun adjustVolume(direction: Int, label: String): ActionExecutionResult {
        val am = audioManager
            ?: return ActionExecutionResult(false, label, "Audio service unavailable")
        am.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
        val pct = getDeviceStatusSnapshot().volumePercent
        return ActionExecutionResult(true, "$label ($pct%)", "Media volume is now $pct%")
    }

    private fun setExactVolumePercent(percent: Int, label: String): ActionExecutionResult {
        val am = audioManager
            ?: return ActionExecutionResult(false, label, "Audio service unavailable")
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((percent.coerceIn(0, 100) / 100f) * maxVol).toInt()
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        return ActionExecutionResult(true, label, "$label ($percent%)")
    }

    private fun dispatchMediaKey(keyCode: Int, label: String): ActionExecutionResult {
        val am = audioManager
            ?: return ActionExecutionResult(false, label, "Audio service unavailable")
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return ActionExecutionResult(true, label, "Sent $label command")
    }

    private fun openWifiPanel(): ActionExecutionResult {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        return launchIntent(intent, "Wi-Fi Panel")
    }

    private fun openSystemSettings(action: String, label: String): ActionExecutionResult {
        return launchIntent(Intent(action), label)
    }

    private fun setAlarm(hour: Int, minute: Int, label: String?): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        val formattedTime = String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return launchIntent(intent, "Alarm $formattedTime")
    }

    private fun setTimer(seconds: Int, label: String?): ActionExecutionResult {
        val safeSec = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent, "Timer ${safeSec}s")
    }

    private fun resolvePhoneTarget(rawTarget: String): Pair<String, String?> {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) return "" to null
        val digitsOnly = trimmed.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (digitsOnly.length >= 3 && digitsOnly.count { it.isDigit() } >= 3) {
            return digitsOnly to null
        }

        // Look up contact by display name if READ_CONTACTS is granted
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                val projection = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                )
                val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
                val selectionArgs = arrayOf("%$trimmed%")
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        val number = cursor.getString(1)?.filter { it.isDigit() || it == '+' } ?: ""
                        if (number.isNotEmpty()) {
                            return number to name
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Contact lookup failed", e)
            }
        }
        return "" to null
    }

    private fun dialPhone(target: String): ActionExecutionResult {
        val (number, contactName) = resolvePhoneTarget(target)
        val uri = if (number.isNotEmpty()) Uri.parse("tel:$number") else Uri.parse("tel:")
        val label = when {
            contactName != null -> "Dial $contactName"
            number.isNotEmpty() -> "Dial $number"
            else -> "Phone Dialer"
        }
        return launchIntent(Intent(Intent.ACTION_DIAL, uri), label)
    }

    private fun sendSms(target: String, body: String): ActionExecutionResult {
        val (number, contactName) = resolvePhoneTarget(target)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
            if (body.isNotBlank()) {
                putExtra("sms_body", body)
            }
        }
        val label = if (contactName != null) "SMS to $contactName" else "Compose SMS"
        return launchIntent(intent, label)
    }

    private fun sendWhatsAppMessage(target: String, body: String): ActionExecutionResult {
        val (number, contactName) = resolvePhoneTarget(target)
        val cleanDigits = number.filter { it.isDigit() }
        if (cleanDigits.isNotEmpty()) {
            val encodedText = if (body.isNotBlank()) "?text=${encodeQuery(body)}" else ""
            val url = "https://wa.me/$cleanDigits$encodedText"
            val label = if (contactName != null) "WhatsApp $contactName" else "WhatsApp Chat"
            return openWebUrl(url, label)
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
            setPackage("com.whatsapp")
        }
        val res = launchIntent(shareIntent, "WhatsApp Message")
        return if (res.executed) res else sendSms(target, body)
    }

    private fun openWebUrl(url: String, label: String): ActionExecutionResult {
        return launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)), label)
    }

    private fun launchIntent(intent: Intent, label: String): ActionExecutionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            ActionExecutionResult(true, label, "Opened $label")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start activity for $label", e)
            ActionExecutionResult(false, label, "No app found to handle $label")
        }
    }

    private fun encodeQuery(q: String): String =
        URLEncoder.encode(q, "UTF-8")

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        return "https://$trimmed"
    }
}
