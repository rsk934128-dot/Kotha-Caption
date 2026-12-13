package com.example.audio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.CallAppSource
import com.example.data.CaptureMode
import com.example.data.UserSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "CallNotifyWatcher"
private const val PROMPT_NOTIFICATION_ID = 4208
private const val PROMPT_CHANNEL_ID = "kotha_call_detect_channel"

class CallNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeCallKey: String? = null
    private var autoStartedByWatcher = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "NotificationListener connected — 24/7 WhatsApp & imo call detection active")
        com.example.cloud.CloudSyncWorker.enqueueWhenOnline(applicationContext)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.w(TAG, "NotificationListener disconnected — requesting immediate rebind")
        AlwaysOnGuardService.requestCallListenerRebind(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        val source = when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> CallAppSource.WHATSAPP
            "com.imo.android.imoim", "com.imo.android.imoimbeta" -> CallAppSource.IMO
            else -> return
        }

        val notification = sbn.notification ?: return
        val isOngoingCall = isCallNotification(notification)
        if (!isOngoingCall) return
        if (activeCallKey == sbn.key) return

        activeCallKey = sbn.key
        scope.launch {
            val settings = UserSettingsRepository(applicationContext).settingsFlow.first()
            if (!settings.autoRecordCallsEnabled) return@launch
            if (CallRecordingBus.state.value.isRecording) return@launch

            val hasMic = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasMic) {
                postTapToRecordPrompt(source)
                return@launch
            }

            try {
                val startIntent = Intent(applicationContext, CallCaptionService::class.java).apply {
                    action = CallCaptionService.ACTION_START
                    putExtra(CallCaptionService.EXTRA_SOURCE, source.name)
                    putExtra(CallCaptionService.EXTRA_MODE, CaptureMode.MIC_SPEAKER.name)
                    putExtra(CallCaptionService.EXTRA_LANGUAGE, settings.captionLanguage.name)
                    putExtra(CallCaptionService.EXTRA_LIVE_CHUNKS, settings.liveChunkCaptionsEnabled)
                }
                ContextCompat.startForegroundService(applicationContext, startIntent)
                autoStartedByWatcher = true
                Log.d(TAG, "Auto-started recording for ${source.displayLabel} call")
            } catch (e: Exception) {
                Log.w(TAG, "Background mic FGS blocked by OS; posting 1-tap notification", e)
                autoStartedByWatcher = false
                postTapToRecordPrompt(source)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        if (key == activeCallKey) {
            activeCallKey = null
            cancelTapToRecordPrompt()
            if (autoStartedByWatcher && CallRecordingBus.state.value.isRecording) {
                autoStartedByWatcher = false
                runCatching {
                    val stopIntent = Intent(applicationContext, CallCaptionService::class.java).apply {
                        action = CallCaptionService.ACTION_STOP
                    }
                    applicationContext.startService(stopIntent)
                }
            }
        }
    }

    private fun isCallNotification(notification: Notification): Boolean {
        if (notification.category == Notification.CATEGORY_CALL) return true
        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().lowercase()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().lowercase()
        val combined = "$title $text"
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        return isOngoing && (
            "ongoing" in combined ||
                "call" in combined ||
                "voice call" in combined ||
                "video call" in combined ||
                "ringing" in combined ||
                "কল" in combined
            )
    }

    private fun postTapToRecordPrompt(source: CallAppSource) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PROMPT_CHANNEL_ID,
                "Call Detection Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }
        val startServiceIntent = Intent(this, CallCaptionService::class.java).apply {
            action = CallCaptionService.ACTION_START
            putExtra(CallCaptionService.EXTRA_SOURCE, source.name)
            putExtra(CallCaptionService.EXTRA_MODE, CaptureMode.MIC_SPEAKER.name)
        }
        val recordIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                this,
                91,
                startServiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                this,
                91,
                startServiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val notification = NotificationCompat.Builder(this, PROMPT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_kotha)
            .setContentTitle("${source.displayLabel} কল শনাক্ত হয়েছে")
            .setContentText("রেকর্ড ও ক্যাপশন শুরু করতে ট্যাপ করুন")
            .setAutoCancel(true)
            .setContentIntent(recordIntent)
            .build()
        runCatching { nm.notify(PROMPT_NOTIFICATION_ID, notification) }
    }

    private fun cancelTapToRecordPrompt() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(PROMPT_NOTIFICATION_ID)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, CallNotificationListenerService::class.java).flattenToString()
            return flat.split(':').any { it.equals(target, ignoreCase = true) }
        }
    }
}
