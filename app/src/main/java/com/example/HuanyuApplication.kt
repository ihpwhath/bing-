package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import androidx.work.Configuration
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.example.data.ApkStorageExporter
import com.example.data.HttpClientProvider
import com.example.data.PackageIconFetcher
import com.example.data.PackageIconKeyer
import com.example.data.PreferencesManager
import com.example.diagnostics.PerfTracer
import com.example.worker.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Zero-main-thread-I/O Application (ROI #3 / #8 / E4 / E10):
 * - Implements WorkManager Configuration.Provider for on-demand initialization.
 * - Unifies wallpaper & installed-app icon caching inside one Coil ImageLoader.
 * - Releases decoded bitmap caches immediately on TRIM_MEMORY_UI_HIDDEN / onLowMemory to keep
 *   background RSS minimal under Android 17 MemoryLimiter and HyperOS Powerkeeper.
 */
class HuanyuApplication : Application(), ImageLoaderFactory, Configuration.Provider {

    private val appIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.INFO else Log.ERROR)
            .build()

    override fun onCreate() {
        super.onCreate()
        HttpClientProvider.initCacheDir(this)

        appIoScope.launch {
            val prefs = PreferencesManager(this@HuanyuApplication)
            PerfTracer.enabled = prefs.perfLoggingEnabled
            val startMs = PerfTracer.nowMs()

            if (prefs.dailyAutoUpdateEnabled) {
                WallpaperScheduler.ensurePeriodicScheduledIfNeeded(
                    context = this@HuanyuApplication,
                    intervalHours = prefs.dailyUpdateIntervalHours,
                    wifiOnly = prefs.dailyUpdateWifiOnly,
                )
            }
            ApkStorageExporter.cleanupExpiredSharedFiles(this@HuanyuApplication)
            PerfTracer.record("cold_start_bg_housekeeping", startMs)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { HttpClientProvider.client }
            .components {
                add(PackageIconKeyer())
                add(PackageIconFetcher.Factory(this@HuanyuApplication))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            trimDecodedMemoryCaches("trim_$level")
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimDecodedMemoryCaches("low_memory")
    }

    private fun trimDecodedMemoryCaches(reason: String) {
        val startMs = PerfTracer.nowMs()
        runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        PerfTracer.record("memory_cache_trimmed", startMs) { "reason=$reason" }
    }
}
