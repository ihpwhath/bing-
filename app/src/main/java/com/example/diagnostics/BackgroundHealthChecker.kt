package com.example.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.job.JobScheduler
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.security.advancedprotection.AdvancedProtectionManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import androidx.work.WorkInfo
import com.example.data.PreferencesManager
import com.example.data.WorkerRunLog
import com.example.widget.WallpaperWidgetProvider
import com.example.worker.WallpaperScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Immutable
data class BackgroundHealthSummary(
    val isBackgroundRestricted: Boolean,
    val dailyAutoUpdateEnabled: Boolean,
    val activeWidgetCount: Int,
)

@Immutable
data class BackgroundHealthReport(
    val isXiaomiDevice: Boolean,
    val isBackgroundRestricted: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val isAdvancedProtectionEnabled: Boolean,
    val appStandbyBucketLabel: String,
    val activeWidgetCount: Int,
    val periodicWorkState: String,
    val lastWorkStopReason: String?,
    val pendingJobDiagnostics: List<String>,
    val lastMemoryLimiterExit: String?,
    val recentLogs: List<WorkerRunLog>,
)

object BackgroundHealthChecker {

    private const val REASON_MEMORY_LIMITER_API37_2 = 17
    private const val STANDBY_BUCKET_RESTRICTED_VALUE = 45

    fun isXiaomiOrHyperOs(): Boolean {
        val brand = Build.BRAND.lowercase(Locale.US)
        val manufacturer = Build.MANUFACTURER.lowercase(Locale.US)
        return brand.contains("xiaomi") ||
            brand.contains("redmi") ||
            brand.contains("poco") ||
            manufacturer.contains("xiaomi")
    }

    fun isAdvancedProtectionEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        return runCatching {
            val manager = context.applicationContext.getSystemService(AdvancedProtectionManager::class.java)
            manager?.isAdvancedProtectionEnabled == true
        }.getOrDefault(false)
    }

    /**
     * Ultra-lightweight collapsed summary (ROI #3 / E5):
     * NEVER initializes WorkManager or Room SQLite, NEVER queries JobScheduler/ExitInfo.
     */
    suspend fun inspectLightweightSummary(context: Context): BackgroundHealthSummary = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(ActivityManager::class.java)
        val prefs = PreferencesManager(appContext)
        val bgRestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { am?.isBackgroundRestricted == true }.getOrDefault(false)
        } else {
            false
        }
        BackgroundHealthSummary(
            isBackgroundRestricted = bgRestricted,
            dailyAutoUpdateEnabled = prefs.dailyAutoUpdateEnabled,
            activeWidgetCount = WallpaperWidgetProvider.getActiveWidgetCount(appContext),
        )
    }

    /**
     * Full system diagnostics executed lazily ONLY when the user expands the Diagnostics card.
     */
    suspend fun inspect(context: Context): BackgroundHealthReport = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(ActivityManager::class.java)
        val pm = appContext.getSystemService(PowerManager::class.java)
        val prefs = PreferencesManager(appContext)

        val bgRestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { am?.isBackgroundRestricted == true }.getOrDefault(false)
        } else {
            false
        }

        val ignoringBattery = runCatching {
            pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        }.getOrDefault(false)

        val workInfo = if (prefs.dailyAutoUpdateEnabled || prefs.scheduledWorkConfigSignature != null) {
            WallpaperScheduler.getPeriodicWorkSnapshot(appContext)
        } else {
            null
        }
        val workState = when (workInfo?.state) {
            WorkInfo.State.ENQUEUED -> "已排队等待窗口"
            WorkInfo.State.RUNNING -> "正在执行"
            WorkInfo.State.SUCCEEDED -> "已完成"
            WorkInfo.State.BLOCKED -> "等待前置约束"
            WorkInfo.State.FAILED -> "上次执行失败"
            WorkInfo.State.CANCELLED -> "已取消"
            null -> if (prefs.dailyAutoUpdateEnabled) "尚未注册" else "未开启"
        }

        val stopReasonText = workInfo?.let { info ->
            if (info.stopReason != WorkInfo.STOP_REASON_NOT_STOPPED) {
                formatWorkStopReason(info.stopReason)
            } else {
                null
            }
        }

        val jobDiagnostics = collectJobDiagnostics(appContext)
        val memoryExit = collectMemoryLimiterExit(am)
        val standbyLabel = readAppStandbyBucketLabel(appContext)
        val widgetCount = WallpaperWidgetProvider.getActiveWidgetCount(appContext)

        BackgroundHealthReport(
            isXiaomiDevice = isXiaomiOrHyperOs(),
            isBackgroundRestricted = bgRestricted,
            isIgnoringBatteryOptimizations = ignoringBattery,
            isAdvancedProtectionEnabled = isAdvancedProtectionEnabled(appContext),
            appStandbyBucketLabel = standbyLabel,
            activeWidgetCount = widgetCount,
            periodicWorkState = workState,
            lastWorkStopReason = stopReasonText,
            pendingJobDiagnostics = jobDiagnostics,
            lastMemoryLimiterExit = memoryExit,
            recentLogs = prefs.getWorkerLogs(),
        )
    }

    private fun readAppStandbyBucketLabel(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "系统无待机分桶 (API < 28)"
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return "未知"
        val bucket = runCatching { usm.appStandbyBucket }.getOrDefault(-1)
        return when {
            bucket in 0 until UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "豁免 / 极活跃 ($bucket)"
            bucket == UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "ACTIVE 活跃 (10)"
            bucket == UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "WORKING_SET 常用 (20)"
            bucket == UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "FREQUENT 频繁 (30)"
            bucket == UsageStatsManager.STANDBY_BUCKET_RARE -> "RARE 极少 (40)"
            bucket >= STANDBY_BUCKET_RESTRICTED_VALUE -> "RESTRICTED 受限 ($bucket，建议添加桌面小部件豁免)"
            else -> "未知 ($bucket)"
        }
    }

    private fun collectJobDiagnostics(context: Context): List<String> {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return emptyList()
        val jobs = runCatching { scheduler.allPendingJobs }.getOrDefault(emptyList())
        if (jobs.isEmpty()) return emptyList()

        return buildList {
            for (job in jobs.take(3)) {
                val jobId = job.id
                if (Build.VERSION.SDK_INT >= 37) {
                    val statsText = collectApi37JobStats(scheduler, jobId)
                    if (statsText != null) {
                        add(statsText)
                        continue
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    val reasons = runCatching { scheduler.getPendingJobReasons(jobId) }.getOrNull()
                    if (reasons != null && reasons.isNotEmpty()) {
                        add("Job#$jobId 待执行原因: ${reasons.joinToString { formatPendingJobReason(it) }}")
                        continue
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val reason = runCatching { scheduler.getPendingJobReason(jobId) }.getOrNull()
                    if (reason != null && reason != JobScheduler.PENDING_JOB_REASON_UNDEFINED) {
                        add("Job#$jobId 等待中: ${formatPendingJobReason(reason)}")
                    }
                }
            }
        }
    }

    @RequiresApi(37)
    private fun collectApi37JobStats(scheduler: JobScheduler, jobId: Int): String? {
        return runCatching {
            val stats = scheduler.getPendingJobReasonStats(jobId)
            if (stats.isEmpty()) return null
            val parts = stats.entries
                .sortedByDescending { it.value.toMillis() }
                .take(3)
                .map { (reason, duration) ->
                    val mins = duration.toMinutes()
                    val durLabel = if (mins > 0) "${mins}分" else "${duration.seconds}秒"
                    "${formatPendingJobReason(reason)}($durLabel)"
                }
            "Job#$jobId 累计等待(API37): ${parts.joinToString(" / ")}"
        }.getOrNull()
    }

    private fun collectMemoryLimiterExit(am: ActivityManager?): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || am == null) return null
        return runCatching {
            val exits = am.getHistoricalProcessExitReasons(null, 0, 10)
            val memExit = exits.firstOrNull { info ->
                info.reason == REASON_MEMORY_LIMITER_API37_2 ||
                    info.reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                    (info.description?.contains("MemoryLimiter", ignoreCase = true) == true)
            } ?: return null

            when {
                memExit.reason == REASON_MEMORY_LIMITER_API37_2 ||
                    memExit.description?.contains("MemoryLimiter", ignoreCase = true) == true ->
                    "检测到 Android 17 MemoryLimiter 内存限额退出"
                else -> "近期发生过低内存查杀（RSS ${memExit.rss / 1024} MB）"
            }
        }.getOrNull()
    }

    private fun formatPendingJobReason(reason: Int): String = when (reason) {
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CONNECTIVITY -> "等待网络连接"
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CHARGING -> "等待充电"
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_BATTERY_NOT_LOW -> "等待电量充足"
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_DEVICE_IDLE -> "等待设备空闲"
        JobScheduler.PENDING_JOB_REASON_CONSTRAINT_MINIMUM_LATENCY -> "等待计划时间窗口"
        JobScheduler.PENDING_JOB_REASON_QUOTA -> "系统后台配额节流"
        JobScheduler.PENDING_JOB_REASON_BACKGROUND_RESTRICTION -> "后台受限(省电拦截)"
        JobScheduler.PENDING_JOB_REASON_APP_STANDBY -> "应用待机分组延迟"
        JobScheduler.PENDING_JOB_REASON_DEVICE_STATE -> "Doze/低电耗模式延迟"
        JobScheduler.PENDING_JOB_REASON_USER -> "用户或系统限制"
        else -> "系统调度等待(code=$reason)"
    }

    private fun formatWorkStopReason(stopReason: Int): String = when (stopReason) {
        WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY -> "网络断开中断"
        WorkInfo.STOP_REASON_QUOTA -> "后台执行配额耗尽"
        WorkInfo.STOP_REASON_APP_STANDBY -> "待机分组限制中断"
        WorkInfo.STOP_REASON_BACKGROUND_RESTRICTION -> "省电策略限制后台"
        WorkInfo.STOP_REASON_SYSTEM_PROCESSING -> "系统资源回收中断"
        WorkInfo.STOP_REASON_TIMEOUT -> "单次执行超时"
        WorkInfo.STOP_REASON_CANCELLED_BY_APP -> "已手动取消"
        else -> "中断代码 $stopReason"
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { openAppDetailsSettings(context) }
    }
}
