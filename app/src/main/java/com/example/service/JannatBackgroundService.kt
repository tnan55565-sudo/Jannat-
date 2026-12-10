package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class JannatBackgroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var runtime: JannatAssistantRuntime
    private var observerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        runtime = JannatAssistantRuntime.getInstance(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val assistantName = runtime.settings.value.assistantName
        when (intent?.action) {
            ACTION_STOP -> {
                runtime.stopListeningAndSpeaking()
                runtime.setBackgroundServiceRunning(false)
                runtime.setBackgroundPreference(false)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NOW -> {
                if (!hasMicPermission()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithNotification(
                    buildNotification(
                        title = "$assistantName AI Assistant",
                        body = "$assistantName sun rahi hai…"
                    )
                )
                runtime.setBackgroundServiceRunning(true)
                runtime.startListening(fromContinuousLoop = false)
            }
            else -> {
                if (!hasMicPermission()) {
                    runtime.setBackgroundServiceRunning(false)
                    runtime.setBackgroundPreference(false)
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithNotification(
                    buildNotification(
                        title = "$assistantName AI Assistant",
                        body = "Ready in background — tap Listen anytime"
                    )
                )
                runtime.setBackgroundServiceRunning(true)
                runtime.setBackgroundPreference(true)
                observeRuntimeForNotification()
                if (runtime.settings.value.continuousListening) {
                    runtime.startListening(fromContinuousLoop = true)
                }
            }
        }
        return START_STICKY
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startForegroundWithNotification(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun observeRuntimeForNotification() {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            combine(
                runtime.voiceState,
                runtime.partialTranscript,
                runtime.settings
            ) { state, partial, settings ->
                Triple(state, partial, settings.assistantName)
            }.collect { (state, partial, name) ->
                val statusText = when (state) {
                    JannatVoiceState.LISTENING ->
                        if (partial.isNotBlank()) "\"$partial\"" else "$name sun rahi hai…"
                    JannatVoiceState.THINKING -> "$name soch rahi hai…"
                    JannatVoiceState.SPEAKING -> "$name bol rahi hai…"
                    JannatVoiceState.IDLE -> "Background voice active — tap Listen"
                }
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(
                    NOTIFICATION_ID,
                    buildNotification(
                        title = "$name AI Assistant",
                        body = statusText
                    )
                )
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenIntent = Intent(this, JannatBackgroundService::class.java).apply {
            action = ACTION_LISTEN_NOW
        }
        val listenPendingIntent = PendingIntent.getService(
            this,
            1,
            listenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, JannatBackgroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                android.R.drawable.ic_btn_speak_now,
                getString(R.string.notification_action_listen),
                listenPendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notification_action_stop),
                stopPendingIntent
            )
            .build()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        runtime.setBackgroundServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "jannat_background_voice"
        private const val NOTIFICATION_ID = 4041
        const val ACTION_START = "com.example.action.JANNAT_START"
        const val ACTION_LISTEN_NOW = "com.example.action.JANNAT_LISTEN"
        const val ACTION_STOP = "com.example.action.JANNAT_STOP"

        fun start(context: Context) {
            val intent = Intent(context, JannatBackgroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, JannatBackgroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
