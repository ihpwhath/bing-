package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.BingWallpaperRepository
import com.example.data.PreferencesManager
import com.example.worker.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lightweight system event receiver that never launches Foreground Services (compliant with
 * Android 15+ BOOT_COMPLETED restrictions and HyperOS Powerkeeper policies). Uses goAsync()
 * to keep SharedPreferences and WorkManager operations completely off the main thread.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        receiverScope.launch {
            try {
                val prefs = PreferencesManager(appContext)
                if (!prefs.dailyAutoUpdateEnabled) return@launch

                val forceReschedule = action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                    action == Intent.ACTION_TIME_CHANGED ||
                    action == Intent.ACTION_TIMEZONE_CHANGED ||
                    action == ACTION_TIMEZONE_OFFSET_CHANGED

                WallpaperScheduler.ensurePeriodicScheduledIfNeeded(
                    context = appContext,
                    intervalHours = prefs.dailyUpdateIntervalHours,
                    wifiOnly = prefs.dailyUpdateWifiOnly,
                    forceUpdate = forceReschedule,
                )

                val todayCst = BingWallpaperRepository.todayCompactDate()
                if (prefs.lastAppliedDate != todayCst) {
                    val trigger = when (action) {
                        Intent.ACTION_BOOT_COMPLETED -> "boot_catchup"
                        Intent.ACTION_MY_PACKAGE_REPLACED -> "upgrade_catchup"
                        ACTION_TIMEZONE_OFFSET_CHANGED -> "tz_offset_catchup"
                        else -> "time_catchup"
                    }
                    WallpaperScheduler.enqueueImmediateApply(
                        context = appContext,
                        triggerSource = trigger,
                        force = false,
                        wifiOnly = prefs.dailyUpdateWifiOnly,
                        expedited = false,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        // Android 17 (API 37) Intent.ACTION_TIMEZONE_OFFSET_CHANGED
        private const val ACTION_TIMEZONE_OFFSET_CHANGED = "android.intent.action.TIMEZONE_OFFSET_CHANGED"

        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            ACTION_TIMEZONE_OFFSET_CHANGED,
        )
    }
}
