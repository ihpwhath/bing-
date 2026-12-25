package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.BingWallpaperRepository
import com.example.widget.WallpaperWidgetProvider

class DailyWallpaperWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val triggerSource = inputData.getString(KEY_TRIGGER_SOURCE) ?: "periodic_daily"
        val force = inputData.getBoolean(KEY_FORCE_APPLY, false)

        val applyResult = BingWallpaperRepository.fetchAndApplyToday(
            context = applicationContext,
            triggerSource = triggerSource,
            force = force,
        )

        WallpaperWidgetProvider.updateAllWidgetsSuspend(applicationContext)

        // Complete success OR partial success (e.g. home updated while HyperOS Lockscreen Magazine blocked lock)
        if (applyResult.success || applyResult.partialSuccess) {
            return Result.success()
        }

        // Permanent device/policy restrictions must NOT waste retries and background quota
        if (applyResult.permanentFailure) {
            return Result.failure()
        }

        // Retry transient network errors up to 3 times using exponential backoff
        return if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        const val KEY_TRIGGER_SOURCE = "trigger_source"
        const val KEY_FORCE_APPLY = "force_apply"
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}
