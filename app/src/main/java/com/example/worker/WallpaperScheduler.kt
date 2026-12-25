package com.example.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.BuildConfig
import com.example.data.PreferencesManager
import com.example.data.WallpaperMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

object WallpaperScheduler {

    const val UNIQUE_DAILY_WORK = "huanyu_daily_wallpaper_periodic"
    const val UNIQUE_IMMEDIATE_WORK = "huanyu_immediate_wallpaper_apply"
    const val TAG_WALLPAPER_WORK = "huanyu_wallpaper_work"

    fun buildConfigSignature(intervalHours: Int, wifiOnly: Boolean): String =
        "v${BuildConfig.VERSION_CODE}_${intervalHours.coerceIn(6, 24)}_$wifiOnly"

    /**
     * Reconciles WorkManager periodic registration ONLY when the saved config signature differs
     * (e.g. app upgrade or user setting change), avoiding Room SQLite init on ordinary cold starts.
     */
    fun ensurePeriodicScheduledIfNeeded(
        context: Context,
        intervalHours: Int = 24,
        wifiOnly: Boolean = true,
        forceUpdate: Boolean = false,
    ) {
        val appContext = context.applicationContext
        val prefs = PreferencesManager(appContext)
        val signature = buildConfigSignature(intervalHours, wifiOnly)
        if (!forceUpdate && prefs.scheduledWorkConfigSignature == signature) {
            return
        }
        ensurePeriodicScheduled(appContext, intervalHours, wifiOnly)
    }

    fun ensurePeriodicScheduled(
        context: Context,
        intervalHours: Int = 24,
        wifiOnly: Boolean = true,
    ) {
        val appContext = context.applicationContext
        val hours = intervalHours.coerceIn(6, 24).toLong()
        val flexHours = (hours / 4L).coerceAtLeast(1L)
        val initialDelayMs = WallpaperMath.computeNextAlignedWindowDelayMillis(
            nowMillis = System.currentTimeMillis(),
            intervalHours = hours.toInt(),
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val input = Data.Builder()
            .putString(DailyWallpaperWorker.KEY_TRIGGER_SOURCE, "periodic_daily")
            .putBoolean(DailyWallpaperWorker.KEY_FORCE_APPLY, false)
            .build()

        val request = PeriodicWorkRequestBuilder<DailyWallpaperWorker>(
            repeatInterval = hours,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
            flexTimeInterval = flexHours,
            flexTimeIntervalUnit = TimeUnit.HOURS,
        )
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(input)
            .addTag(TAG_WALLPAPER_WORK)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            UNIQUE_DAILY_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )

        PreferencesManager(appContext).scheduledWorkConfigSignature = buildConfigSignature(hours.toInt(), wifiOnly)
    }

    fun cancelPeriodic(context: Context) {
        val appContext = context.applicationContext
        WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_DAILY_WORK)
        PreferencesManager(appContext).scheduledWorkConfigSignature = null
    }

    /**
     * Enqueues a one-time wallpaper apply job. User-initiated triggers (widget button,
     * QS tile, manual test) pass [expedited] = true so JobScheduler executes immediately
     * instead of deferring under HyperOS Powerkeeper or Doze.
     */
    fun enqueueImmediateApply(
        context: Context,
        triggerSource: String,
        force: Boolean,
        wifiOnly: Boolean = false,
        expedited: Boolean = false,
    ): UUID {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val input = Data.Builder()
            .putString(DailyWallpaperWorker.KEY_TRIGGER_SOURCE, triggerSource)
            .putBoolean(DailyWallpaperWorker.KEY_FORCE_APPLY, force)
            .build()

        val builder = OneTimeWorkRequestBuilder<DailyWallpaperWorker>()
            .setConstraints(constraints)
            .setInputData(input)
            .addTag(TAG_WALLPAPER_WORK)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)

        if (expedited) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }

        val request = builder.build()
        val policy = if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK,
            policy,
            request,
        )
        return request.id
    }

    suspend fun getPeriodicWorkSnapshot(context: Context): WorkInfo? = withContext(Dispatchers.IO) {
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .getWorkInfosForUniqueWork(UNIQUE_DAILY_WORK)
                .get()
                .firstOrNull()
        }.getOrNull()
    }
}
