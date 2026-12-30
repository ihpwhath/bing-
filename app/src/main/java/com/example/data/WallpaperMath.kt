package com.example.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin image-crop and scheduling-window math kept independent
 * of Android framework classes so JVM unit tests verify exact behavior.
 */
object WallpaperMath {

    private const val BING_CHINA_TZ_ID = "Asia/Shanghai"

    data class CropRect(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    fun computeCenterCropRect(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): CropRect {
        require(sourceWidth > 0 && sourceHeight > 0) { "Source dimensions must be positive" }
        require(targetWidth > 0 && targetHeight > 0) { "Target dimensions must be positive" }

        val targetRatio = targetWidth.toFloat() / targetHeight.toFloat()
        val sourceRatio = sourceWidth.toFloat() / sourceHeight.toFloat()

        val cropW: Int
        val cropH: Int
        if (sourceRatio > targetRatio) {
            cropH = sourceHeight
            cropW = (sourceHeight * targetRatio).roundToInt().coerceIn(1, sourceWidth)
        } else {
            cropW = sourceWidth
            cropH = (sourceWidth / targetRatio).roundToInt().coerceIn(1, sourceHeight)
        }
        val left = ((sourceWidth - cropW) / 2).coerceAtLeast(0)
        val top = ((sourceHeight - cropH) / 2).coerceAtLeast(0)
        return CropRect(
            left = left,
            top = top,
            right = min(sourceWidth, left + cropW),
            bottom = min(sourceHeight, top + cropH),
        )
    }

    fun computePowerOfTwoSampleSize(
        regionWidth: Int,
        regionHeight: Int,
        maxWidth: Int,
        maxHeight: Int,
    ): Int {
        var sampleSize = 1
        if (regionWidth <= 0 || regionHeight <= 0 || maxWidth <= 0 || maxHeight <= 0) {
            return sampleSize
        }
        while (regionWidth / (sampleSize * 2) >= maxWidth && regionHeight / (sampleSize * 2) >= maxHeight) {
            sampleSize *= 2
        }
        return max(1, sampleSize)
    }

    /**
     * Auto mode (0): tablets and any screen beyond FHD download UHD so large
     * displays are not fed a blurry 1920x1080 image; FHD phones keep the
     * orientation-matched FHD variant. Mode 1 always forces UHD.
     */
    fun selectBingResolutionSuffix(
        resolutionMode: Int,
        screenWidth: Int,
        screenHeight: Int,
        isTablet: Boolean = false,
    ): String {
        if (resolutionMode == 1) return "UHD.jpg"
        val longSide = maxOf(screenWidth, screenHeight)
        val shortSide = minOf(screenWidth, screenHeight)
        if (isTablet || longSide > 1920 || shortSide > 1080) return "UHD.jpg"
        return if (screenWidth >= screenHeight) "1920x1080.jpg" else "1080x1920.jpg"
    }

    fun resolutionKeyFromSuffix(suffix: String): String = when (suffix) {
        "UHD.jpg" -> "uhd"
        "1080x1920.jpg" -> "1080x1920"
        "1920x1080.jpg" -> "1920x1080"
        else -> suffix.removeSuffix(".jpg").lowercase()
    }

    fun sanitizeFileComponent(raw: String, maxLen: Int = 48): String {
        val cleaned = raw
            .replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5_\\-.]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
        val fallback = if (cleaned.isEmpty()) "app" else cleaned
        return if (fallback.length > maxLen) fallback.substring(0, maxLen) else fallback
    }

    /**
     * Computes compact yyyyMMdd date in Asia/Shanghai (UTC+8) to match Bing mkt=zh-CN
     * midnight rotation regardless of device timezone or DST offset shifts.
     */
    fun compactBingChinaDate(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(BING_CHINA_TZ_ID)
        }
        return fmt.format(Date(nowMillis))
    }

    /**
     * Computes initialDelayMillis so WorkManager's periodic trigger aligns with Bing China's
     * 00:00 CST refresh and overnight charging + Wi-Fi window (00:15 CST for 24h; 00:15/12:15
     * CST for 12h), minimizing staleness while maximizing standby/Doze relaxation.
     */
    fun computeNextAlignedWindowDelayMillis(
        nowMillis: Long,
        intervalHours: Int,
        timeZone: TimeZone = TimeZone.getTimeZone(BING_CHINA_TZ_ID),
    ): Long {
        val stepHours = intervalHours.coerceIn(6, 24)
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // Advance in stepHours increments from today's 00:15 CST until strictly > now + 60s
        val minTriggerMillis = nowMillis + 60_000L
        while (cal.timeInMillis < minTriggerMillis) {
            cal.add(Calendar.HOUR_OF_DAY, stepHours)
        }
        return (cal.timeInMillis - nowMillis).coerceAtLeast(60_000L)
    }

}
