package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Immutable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.pxOrElse
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * Immutable Coil request model for installed application icons (E10 / ROI #5).
 * Unifies app icon loading with Coil's MemoryCache, lifecycle-aware fling cancellation,
 * DPI-accurate target sizing, and onTrimMemory eviction.
 */
@Immutable
data class PackageIconRequest(
    val packageName: String,
    val lastUpdateTime: Long,
)

class PackageIconKeyer : Keyer<PackageIconRequest> {
    override fun key(data: PackageIconRequest, options: Options): String {
        val w = options.size.width.pxOrElse { 144 }
        return "pkg_icon:${data.packageName}:${data.lastUpdateTime}:$w"
    }
}

class PackageIconFetcher(
    private val context: Context,
    private val request: PackageIconRequest,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        coroutineContext.ensureActive()
        val appContext = context.applicationContext
        val drawable = runCatching {
            appContext.packageManager.getApplicationIcon(request.packageName)
        }.getOrNull() ?: return null

        coroutineContext.ensureActive()
        val defaultPx = (48f * appContext.resources.displayMetrics.density).toInt().coerceIn(72, 192)
        val targetSize = options.size.width.pxOrElse { defaultPx }.coerceIn(48, 192)

        val bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, targetSize, targetSize)
        drawable.draw(canvas)

        // Wrap in BitmapDrawable so Coil caches the rendered bitmap directly in MemoryCache
        return DrawableResult(
            drawable = BitmapDrawable(appContext.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<PackageIconRequest> {
        override fun create(
            data: PackageIconRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = PackageIconFetcher(context.applicationContext, data, options)
    }
}
