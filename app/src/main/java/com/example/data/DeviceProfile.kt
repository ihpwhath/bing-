package com.example.data

import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import kotlin.math.roundToInt

/**
 * Device form-factor profile resolved from system-reported display data.
 *
 * Tablet definition: smallestScreenWidthDp >= 600 (the same threshold the UI
 * uses for the expanded two-pane layout). Foldables report their current
 * posture through the live display configuration, so unfolded reads as a
 * tablet and folded reads as a phone.
 *
 * Co-created with Gemini (see README credits).
 */
data class DeviceProfile(
    val isTablet: Boolean,
    val smallestWidthDp: Int,
    val isSmallestWidthEstimated: Boolean,
    val physicalWidthPx: Int,
    val physicalHeightPx: Int,
    val longSidePx: Int,
    val shortSidePx: Int,
    val densityDpi: Int,
    val isLandscape: Boolean,
) {
    val formFactorKey: String get() = if (isTablet) "tablet" else "phone"
    val orientationTag: String get() = if (isLandscape) "land" else "port"
}

object DeviceProfileResolver {

    const val TABLET_MIN_SMALLEST_WIDTH_DP = 600

    /**
     * Reads the live display configuration via createDisplayContext so
     * background callers (WorkManager, widgets, shortcuts) and foldables see
     * the current posture instead of a stale process-level Configuration.
     */
    fun resolve(context: Context): DeviceProfile {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val defaultDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val liveContext = if (defaultDisplay != null) {
            runCatching { context.createDisplayContext(defaultDisplay) }.getOrDefault(context)
        } else {
            context
        }
        val liveConfig = liveContext.resources.configuration
        val liveMetrics = liveContext.resources.displayMetrics

        val mode = defaultDisplay?.mode
        val rawWidthPx = if (mode != null && mode.physicalWidth > 0) {
            mode.physicalWidth
        } else {
            liveMetrics.widthPixels.coerceAtLeast(1)
        }
        val rawHeightPx = if (mode != null && mode.physicalHeight > 0) {
            mode.physicalHeight
        } else {
            liveMetrics.heightPixels.coerceAtLeast(1)
        }
        val isLandscape = when (liveConfig.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> true
            Configuration.ORIENTATION_PORTRAIT -> false
            else -> liveMetrics.widthPixels > liveMetrics.heightPixels
        }
        val densityDpi = when {
            liveConfig.densityDpi != Configuration.DENSITY_DPI_UNDEFINED &&
                liveConfig.densityDpi > 0 -> liveConfig.densityDpi
            liveMetrics.densityDpi > 0 -> liveMetrics.densityDpi
            else -> DisplayMetrics.DENSITY_DEFAULT
        }
        return evaluate(
            rawWidthPx = rawWidthPx,
            rawHeightPx = rawHeightPx,
            isLandscape = isLandscape,
            reportedSmallestWidthDp = liveConfig.smallestScreenWidthDp,
            densityDpi = densityDpi,
        )
    }

    /** Pure decision logic, unit-testable without Android framework state. */
    fun evaluate(
        rawWidthPx: Int,
        rawHeightPx: Int,
        isLandscape: Boolean,
        reportedSmallestWidthDp: Int,
        densityDpi: Int,
    ): DeviceProfile {
        val safeW = rawWidthPx.coerceAtLeast(1)
        val safeH = rawHeightPx.coerceAtLeast(1)
        val longSide = maxOf(safeW, safeH)
        val shortSide = minOf(safeW, safeH)
        val safeDensity = if (densityDpi > 0) densityDpi else DisplayMetrics.DENSITY_DEFAULT
        val hasReported = reportedSmallestWidthDp != Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED &&
            reportedSmallestWidthDp > 0
        val effectiveSwDp = if (hasReported) {
            reportedSmallestWidthDp
        } else {
            (shortSide * 160f / safeDensity).roundToInt()
        }
        return DeviceProfile(
            isTablet = effectiveSwDp >= TABLET_MIN_SMALLEST_WIDTH_DP,
            smallestWidthDp = effectiveSwDp,
            isSmallestWidthEstimated = !hasReported,
            physicalWidthPx = if (isLandscape) longSide else shortSide,
            physicalHeightPx = if (isLandscape) shortSide else longSide,
            longSidePx = longSide,
            shortSidePx = shortSide,
            densityDpi = safeDensity,
            isLandscape = isLandscape,
        )
    }
}
