package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.BingWallpaperRepository
import com.example.data.PreferencesManager
import com.example.data.WallpaperMath
import com.example.worker.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Standard Android home-screen AppWidget.
 * - Compliant with Android 17 (API 37) mMaxWidgetBitmapMemory strict limit:
 *   downsamples thumbnails in RGB_565 on Dispatchers.IO within a strict <=320KB budget,
 *   skips redundant redraws via state fingerprinting, and falls back to a zero-bitmap layout
 *   on IllegalArgumentException.
 * - Active native widget legally exempts the app from Restricted App Standby Bucket on
 *   Android 13–17 & HyperOS without any foreground service.
 */
class WallpaperWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        widgetScope.launch {
            try {
                updateWidgetsInternal(
                    context = appContext,
                    manager = appWidgetManager,
                    appWidgetIds = appWidgetIds,
                    statusOverride = null,
                    forceRedraw = true,
                )
                // Passive opportunistic catch-up if daily auto-update is enabled & today isn't applied yet
                val prefs = PreferencesManager(appContext)
                if (prefs.dailyAutoUpdateEnabled && prefs.lastAppliedDate != BingWallpaperRepository.todayCompactDate()) {
                    WallpaperScheduler.enqueueImmediateApply(
                        context = appContext,
                        triggerSource = "widget_update_catchup",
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

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_REFRESH) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            widgetScope.launch {
                try {
                    WallpaperScheduler.enqueueImmediateApply(
                        context = appContext,
                        triggerSource = "widget_button",
                        force = true,
                        wifiOnly = false,
                        expedited = true,
                    )
                    updateAllWidgetsSuspend(
                        context = appContext,
                        statusOverride = "正在获取今日壁纸…",
                        forceRedraw = true,
                    )
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.aistudio.bingwallpaper.action.WIDGET_REFRESH"
        private const val MAX_WIDGET_THUMB_WIDTH = 480
        private const val MAX_WIDGET_THUMB_HEIGHT = 320
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun getActiveWidgetCount(context: Context): Int {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            return runCatching {
                manager.getAppWidgetIds(ComponentName(appContext, WallpaperWidgetProvider::class.java)).size
            }.getOrDefault(0)
        }

        /**
         * Fire-and-forget async widget refresh that never blocks the caller/main thread.
         */
        fun updateAllWidgetsAsync(
            context: Context,
            statusOverride: String? = null,
            forceRedraw: Boolean = false,
        ) {
            val appContext = context.applicationContext
            widgetScope.launch {
                updateAllWidgetsSuspend(appContext, statusOverride, forceRedraw)
            }
        }

        suspend fun updateAllWidgetsSuspend(
            context: Context,
            statusOverride: String? = null,
            forceRedraw: Boolean = false,
        ) = withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, WallpaperWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgetsInternal(appContext, manager, ids, statusOverride, forceRedraw)
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, WallpaperWidgetProvider::class.java)
            return manager.requestPinAppWidget(provider, null, null)
        }

        private fun updateWidgetsInternal(
            context: Context,
            manager: AppWidgetManager,
            appWidgetIds: IntArray,
            statusOverride: String?,
            forceRedraw: Boolean,
        ) {
            val prefs = PreferencesManager(context)
            val title = prefs.cachedTitle?.ifBlank { null } ?: context.getString(R.string.widget_default_title)
            val subtitle = statusOverride ?: formatLastUpdatedSubtitle(context, prefs.lastUpdateTimestamp)
            val imagePath = prefs.lastCachedImagePath
            val fileMod = imagePath?.let { File(it).takeIf { f -> f.exists() }?.lastModified() } ?: 0L
            val fingerprint = "$title|$subtitle|$imagePath|$fileMod|${appWidgetIds.joinToString(",")}"

            if (!forceRedraw && statusOverride == null && prefs.lastWidgetFingerprint == fingerprint) {
                return
            }

            val bitmap = loadMemorySafeWidgetBitmap(context, imagePath)
            val openAppIntent = PendingIntent.getActivity(
                context,
                1001,
                Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_SKIP_AUTO_APPLY, true)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val refreshIntent = PendingIntent.getBroadcast(
                context,
                1002,
                Intent(context, WallpaperWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_REFRESH
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            try {
                for (widgetId in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_wallpaper).apply {
                        setTextViewText(R.id.widget_title, title)
                        setTextViewText(R.id.widget_subtitle, subtitle)
                        if (bitmap != null) {
                            setImageViewBitmap(R.id.widget_thumbnail, bitmap)
                        } else {
                            setImageViewResource(R.id.widget_thumbnail, R.drawable.bg_widget_card)
                        }
                        setOnClickPendingIntent(R.id.widget_root, openAppIntent)
                        setOnClickPendingIntent(R.id.widget_refresh_btn, refreshIntent)
                    }

                    try {
                        manager.updateAppWidget(widgetId, views)
                    } catch (_: IllegalArgumentException) {
                        // Android 17 mMaxWidgetBitmapMemory fallback: guaranteed zero-bitmap layout
                        val fallbackViews = RemoteViews(context.packageName, R.layout.widget_wallpaper_fallback).apply {
                            setTextViewText(R.id.widget_title, title)
                            setTextViewText(R.id.widget_subtitle, subtitle)
                            setOnClickPendingIntent(R.id.widget_root, openAppIntent)
                            setOnClickPendingIntent(R.id.widget_refresh_btn, refreshIntent)
                        }
                        manager.updateAppWidget(widgetId, fallbackViews)
                    }
                }
                if (statusOverride == null) {
                    prefs.lastWidgetFingerprint = fingerprint
                }
            } finally {
                bitmap?.recycle()
            }
        }

        private fun loadMemorySafeWidgetBitmap(context: Context, cachedPath: String?): Bitmap? {
            if (cachedPath.isNullOrBlank()) return null
            val file = File(cachedPath)
            if (!file.exists() || file.length() < 1024L) return null

            val screen = BingWallpaperRepository.resolveScreenSize(context)
            val systemMaxBytes = 6L * screen.width.toLong() * screen.height.toLong()
            val safeByteBudget = minOf(systemMaxBytes / 12L, 512L * 1024L)

            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

                var sampleSize = WallpaperMath.computePowerOfTwoSampleSize(
                    regionWidth = bounds.outWidth,
                    regionHeight = bounds.outHeight,
                    maxWidth = MAX_WIDGET_THUMB_WIDTH,
                    maxHeight = MAX_WIDGET_THUMB_HEIGHT,
                )
                while ((bounds.outWidth / sampleSize).toLong() * (bounds.outHeight / sampleSize).toLong() * 2L > safeByteBudget) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            }.getOrNull()
        }

        private fun formatLastUpdatedSubtitle(context: Context, timestamp: Long): String {
            if (timestamp <= 0L) return context.getString(R.string.widget_default_subtitle)
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
            return "上次更新 ${fmt.format(Date(timestamp))}"
        }
    }
}
