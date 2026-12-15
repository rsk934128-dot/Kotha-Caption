package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.cloud.CloudSyncWorker

private const val TAG = "AlwaysOnGuardService"
private const val GUARD_NOTIFICATION_ID = 4101

class AlwaysOnGuardService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val startedOk = runCatching {
                    val notification = buildGuardNotification()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            GUARD_NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(GUARD_NOTIFICATION_ID, notification)
                    }
                }.onFailure { err ->
                    Log.e(TAG, "Unable to enter foreground guard safely: ${err.message}", err)
                    stopSelf()
                }.isSuccess
                if (!startedOk) return START_NOT_STICKY
                requestCallListenerRebind(this)
                CloudSyncWorker.ensurePeriodicSync(this)
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // App swiped from Recents: keep notification listener bound and offline sync scheduled
        requestCallListenerRebind(this)
        CloudSyncWorker.enqueueWhenOnline(this)
        CloudSyncWorker.ensurePeriodicSync(this)
        Log.d(TAG, "Task removed — background guard & sync preserved")
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync 6h window reached: gracefully yield without crashing;
        // NotificationListenerService + WorkManager remain active and keep call detection alive.
        Log.w(TAG, "dataSync FGS timeout reached; yielding to NotificationListener + WorkManager")
        requestCallListenerRebind(this)
        CloudSyncWorker.ensurePeriodicSync(this)
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        requestCallListenerRebind(this)
        CloudSyncWorker.ensurePeriodicSync(this)
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                getString(R.string.always_on_channel_id),
                getString(R.string.always_on_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.always_on_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildGuardNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            12,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenerOk = CallNotificationListenerService.isEnabled(this)
        val statusLine = if (listenerOk) {
            "WhatsApp ও imo কল অটো-রেকর্ড এবং ওয়েবসাইট সিঙ্ক সচল আছে"
        } else {
            "অটো-কল রেকর্ডের জন্য Settings থেকে Notification Access দিন"
        }

        return NotificationCompat.Builder(this, getString(R.string.always_on_channel_id))
            .setSmallIcon(R.drawable.ic_stat_kotha)
            .setContentTitle("Kotha Caption • 24/7 Active")
            .setContentText(statusLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.audio.action.START_GUARD"
        const val ACTION_STOP = "com.example.audio.action.STOP_GUARD"

        fun syncState(context: Context, enabled: Boolean) {
            val appCtx = context.applicationContext
            if (enabled) {
                runCatching {
                    val intent = Intent(appCtx, AlwaysOnGuardService::class.java).apply {
                        action = ACTION_START
                    }
                    ContextCompat.startForegroundService(appCtx, intent)
                }.onFailure { err ->
                    Log.w(TAG, "Unable to start AlwaysOnGuardService from current state: ${err.message}")
                }
                requestCallListenerRebind(appCtx)
            } else {
                runCatching {
                    appCtx.stopService(Intent(appCtx, AlwaysOnGuardService::class.java))
                }
            }
        }

        fun requestCallListenerRebind(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                CallNotificationListenerService.isEnabled(context)
            ) {
                runCatching {
                    NotificationListenerService.requestRebind(
                        ComponentName(context, CallNotificationListenerService::class.java)
                    )
                }.onFailure { err ->
                    Log.w(TAG, "NotificationListener rebind skipped: ${err.message}")
                }
            }
        }

        fun isBatteryOptimizationIgnored(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
            val pm = context.getSystemService(PowerManager::class.java) ?: return true
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }
    }
}
