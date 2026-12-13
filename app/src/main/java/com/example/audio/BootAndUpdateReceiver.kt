package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.cloud.CloudSyncWorker
import com.example.data.UserSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "BootAndUpdateReceiver"

class BootAndUpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        Log.d(TAG, "Restoring always-active background guard & offline sync on $action")
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = UserSettingsRepository(appContext).settingsFlow.first()
                AlwaysOnGuardService.requestCallListenerRebind(appContext)
                CloudSyncWorker.enqueueWhenOnline(appContext)
                CloudSyncWorker.ensurePeriodicSync(appContext)
                if (settings.alwaysActiveGuardEnabled) {
                    AlwaysOnGuardService.syncState(appContext, true)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Boot/update restore encountered an issue", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
