package com.example.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var autoChangeOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHANGE_ON_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CHANGE_ON_LAUNCH, value).apply()

    var dailyAutoUpdateEnabled: Boolean
        get() = prefs.getBoolean(KEY_DAILY_AUTO_UPDATE, false)
        set(value) = prefs.edit().putBoolean(KEY_DAILY_AUTO_UPDATE, value).apply()

    var dailyUpdateWifiOnly: Boolean
        get() = prefs.getBoolean(KEY_DAILY_WIFI_ONLY, true)
        set(value) = prefs.edit().putBoolean(KEY_DAILY_WIFI_ONLY, value).apply()

    var dailyUpdateIntervalHours: Int
        get() = prefs.getInt(KEY_DAILY_INTERVAL_HOURS, 24).coerceIn(6, 24)
        set(value) = prefs.edit().putInt(KEY_DAILY_INTERVAL_HOURS, value.coerceIn(6, 24)).apply()

    // 0: 官方自适应高清 (1080x1920 竖屏 / 1920x1080 横屏), 1: UHD 4K 区域无损裁剪
    var resolutionMode: Int
        get() = prefs.getInt(KEY_RESOLUTION_MODE, 0)
        set(value) = prefs.edit().putInt(KEY_RESOLUTION_MODE, value).apply()

    // 0: 全部 (桌面+锁屏), 1: 仅桌面, 2: 仅锁屏
    var wallpaperTarget: Int
        get() = prefs.getInt(KEY_WALLPAPER_TARGET, 0)
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_TARGET, value).apply()

    var lastUpdateTimestamp: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_TIMESTAMP, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_TIMESTAMP, value).apply()

    var lastAppliedKey: String?
        get() = prefs.getString(KEY_LAST_APPLIED_KEY, null)
        set(value) = prefs.edit().putString(KEY_LAST_APPLIED_KEY, value).apply()

    var lastAppliedDate: String?
        get() = prefs.getString(KEY_LAST_APPLIED_DATE, null)
        set(value) = prefs.edit().putString(KEY_LAST_APPLIED_DATE, value).apply()

    var cachedTitle: String?
        get() = prefs.getString(KEY_CACHED_TITLE, null)
        set(value) = prefs.edit().putString(KEY_CACHED_TITLE, value).apply()

    var cachedCopyright: String?
        get() = prefs.getString(KEY_CACHED_COPYRIGHT, null)
        set(value) = prefs.edit().putString(KEY_CACHED_COPYRIGHT, value).apply()

    var cachedFeedJson: String?
        get() = prefs.getString(KEY_CACHED_FEED_JSON, null)
        set(value) = prefs.edit().putString(KEY_CACHED_FEED_JSON, value).apply()

    var lastCachedImagePath: String?
        get() = prefs.getString(KEY_LAST_CACHED_IMAGE_PATH, null)
        set(value) = prefs.edit().putString(KEY_LAST_CACHED_IMAGE_PATH, value).apply()

    var customExportTreeUri: String?
        get() = prefs.getString(KEY_CUSTOM_EXPORT_TREE_URI, null)
        set(value) = prefs.edit().putString(KEY_CUSTOM_EXPORT_TREE_URI, value).apply()

    var preferredBingHost: String?
        get() = prefs.getString(KEY_PREFERRED_BING_HOST, null)
        set(value) = prefs.edit().putString(KEY_PREFERRED_BING_HOST, value).apply()

    var scheduledWorkConfigSignature: String?
        get() = prefs.getString(KEY_SCHEDULED_WORK_SIGNATURE, null)
        set(value) = prefs.edit().putString(KEY_SCHEDULED_WORK_SIGNATURE, value).apply()

    var lastWidgetFingerprint: String?
        get() = prefs.getString(KEY_LAST_WIDGET_FINGERPRINT, null)
        set(value) = prefs.edit().putString(KEY_LAST_WIDGET_FINGERPRINT, value).apply()

    var perfLoggingEnabled: Boolean
        get() = prefs.getBoolean(KEY_PERF_LOGGING_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_PERF_LOGGING_ENABLED, value).apply()

    var hazeBlurEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAZE_BLUR, true)
        set(value) = prefs.edit().putBoolean(KEY_HAZE_BLUR, value).apply()

    @Synchronized
    fun appendWorkerLog(log: WorkerRunLog) {
        val current = getWorkerLogs().toMutableList()
        current.add(0, log)
        val trimmed = current.take(MAX_LOG_ENTRIES)
        val array = JSONArray()
        trimmed.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("ts", item.timestampMillis)
                    put("src", item.triggerSource)
                    put("ok", item.success)
                    put("skip", item.skipped)
                    put("ms", item.durationMs)
                    put("msg", item.message)
                }
            )
        }
        prefs.edit().putString(KEY_WORKER_LOGS, array.toString()).apply()
    }

    @Synchronized
    fun getWorkerLogs(): List<WorkerRunLog> {
        val raw = prefs.getString(KEY_WORKER_LOGS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        WorkerRunLog(
                            timestampMillis = obj.optLong("ts", 0L),
                            triggerSource = obj.optString("src", "unknown"),
                            success = obj.optBoolean("ok", false),
                            skipped = obj.optBoolean("skip", false),
                            durationMs = obj.optLong("ms", 0L),
                            message = obj.optString("msg", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun clearWorkerLogs() {
        prefs.edit().remove(KEY_WORKER_LOGS).apply()
    }

    companion object {
        private const val PREFS_NAME = "bing_wallpaper_prefs"
        private const val KEY_AUTO_CHANGE_ON_LAUNCH = "auto_change_on_launch"
        private const val KEY_DAILY_AUTO_UPDATE = "daily_auto_update"
        private const val KEY_DAILY_WIFI_ONLY = "daily_wifi_only"
        private const val KEY_DAILY_INTERVAL_HOURS = "daily_interval_hours"
        private const val KEY_RESOLUTION_MODE = "resolution_mode"
        private const val KEY_WALLPAPER_TARGET = "wallpaper_target"
        private const val KEY_LAST_UPDATE_TIMESTAMP = "last_update_timestamp"
        private const val KEY_LAST_APPLIED_KEY = "last_applied_key"
        private const val KEY_LAST_APPLIED_DATE = "last_applied_date"
        private const val KEY_CACHED_TITLE = "cached_title"
        private const val KEY_CACHED_COPYRIGHT = "cached_copyright"
        private const val KEY_CACHED_FEED_JSON = "cached_feed_json"
        private const val KEY_LAST_CACHED_IMAGE_PATH = "last_cached_image_path"
        private const val KEY_CUSTOM_EXPORT_TREE_URI = "custom_export_tree_uri"
        private const val KEY_PREFERRED_BING_HOST = "preferred_bing_host"
        private const val KEY_SCHEDULED_WORK_SIGNATURE = "scheduled_work_signature"
        private const val KEY_LAST_WIDGET_FINGERPRINT = "last_widget_fingerprint"
        private const val KEY_PERF_LOGGING_ENABLED = "perf_logging_enabled"
        private const val KEY_HAZE_BLUR = "enable_haze_blur"
        private const val KEY_WORKER_LOGS = "worker_logs_v1"
        private const val MAX_LOG_ENTRIES = 10

        /**
         * v2 key carries form factor and resolution so a tablet (or a foldable
         * changing posture) never hits a phone-era "already applied" record,
         * and pre-upgrade keys never match, forcing one fresh UHD apply.
         * Tablet keys omit orientation: rotation must not re-apply.
         */
        fun buildAppliedKey(
            endDate: String,
            resolutionMode: Int,
            target: Int,
            formFactorKey: String,
            resolutionKey: String,
        ): String = "v2_${endDate}_m${resolutionMode}_t${target}_${formFactorKey}_${resolutionKey}"
    }
}
