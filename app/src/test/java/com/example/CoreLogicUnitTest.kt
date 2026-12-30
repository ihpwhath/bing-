package com.example

import com.example.data.PreferencesManager
import com.example.data.WallpaperMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CoreLogicUnitTest {

    @Test
    fun centerCropRect_for4kLandscapeToPortraitPhone_hasExactAspect() {
        val rect = WallpaperMath.computeCenterCropRect(
            sourceWidth = 3840,
            sourceHeight = 2160,
            targetWidth = 1080,
            targetHeight = 2400,
        )
        assertEquals(2160, rect.height)
        assertEquals(972, rect.width)
        assertEquals(0, rect.top)
        assertEquals(1434, rect.left)
    }

    @Test
    fun centerCropRect_for4kToTabletLandscape_usesFullWidthOrHeightCleanly() {
        val rect = WallpaperMath.computeCenterCropRect(
            sourceWidth = 3840,
            sourceHeight = 2160,
            targetWidth = 2560,
            targetHeight = 1600,
        )
        assertEquals(2160, rect.height)
        assertEquals(3456, rect.width)
    }

    @Test
    fun sampleSize_staysPowerOfTwoAndRespectsBounds() {
        assertEquals(1, WallpaperMath.computePowerOfTwoSampleSize(1080, 2400, 1080, 2400))
        assertEquals(2, WallpaperMath.computePowerOfTwoSampleSize(2400, 4800, 1080, 2400))
        assertEquals(8, WallpaperMath.computePowerOfTwoSampleSize(4000, 4000, 500, 500))
    }

    @Test
    fun selectBingResolutionSuffix_adaptsToOrientationAndMode() {
        assertEquals("1080x1920.jpg", WallpaperMath.selectBingResolutionSuffix(0, 1080, 1920))
        assertEquals("UHD.jpg", WallpaperMath.selectBingResolutionSuffix(0, 1080, 2400))
        assertEquals("UHD.jpg", WallpaperMath.selectBingResolutionSuffix(0, 2560, 1600))
        assertEquals("1920x1080.jpg", WallpaperMath.selectBingResolutionSuffix(0, 1920, 1080))
        assertEquals("UHD.jpg", WallpaperMath.selectBingResolutionSuffix(1, 1080, 2400))
    }

    @Test
    fun compactBingChinaDate_followsUtcPlus8Rollover() {
        val utc = TimeZone.getTimeZone("UTC")
        val beforeCstMidnight = Calendar.getInstance(utc).apply {
            set(2026, Calendar.DECEMBER, 24, 15, 59, 50)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterCstMidnight = Calendar.getInstance(utc).apply {
            set(2026, Calendar.DECEMBER, 24, 16, 0, 10)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals("20261224", WallpaperMath.compactBingChinaDate(beforeCstMidnight))
        assertEquals("20261225", WallpaperMath.compactBingChinaDate(afterCstMidnight))
    }

    @Test
    fun alignedWindowDelay_targets0015CstFor24hAnd1215For12h() {
        val cst = TimeZone.getTimeZone("Asia/Shanghai")
        val atTenPm = Calendar.getInstance(cst).apply {
            set(2026, Calendar.DECEMBER, 24, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val delay24h = WallpaperMath.computeNextAlignedWindowDelayMillis(atTenPm, 24, cst)
        assertEquals(135L * 60_000L, delay24h) // 2h 15m -> 00:15 CST

        val atNineAm = Calendar.getInstance(cst).apply {
            set(2026, Calendar.DECEMBER, 25, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val delay12h = WallpaperMath.computeNextAlignedWindowDelayMillis(atNineAm, 12, cst)
        assertEquals(195L * 60_000L, delay12h) // 3h 15m -> 12:15 CST
    }

    @Test
    fun idempotentAppliedKey_distinguishesDateModeAndTarget() {
        val k1 = PreferencesManager.buildAppliedKey("20261224", 0, 0, "phone", "1080x1920")
        val k2 = PreferencesManager.buildAppliedKey("20261224", 1, 0, "phone", "uhd")
        val k3 = PreferencesManager.buildAppliedKey("20261225", 0, 0, "tablet", "uhd")
        assertTrue(k1 != k2)
        assertTrue(k1 != k3)
    }

    @Test
    fun sanitizeFileComponent_stripsUnsafeChars() {
        assertEquals("Test_App_v1.2", WallpaperMath.sanitizeFileComponent("Test/App:v1.2?*"))
        assertEquals("寰宇星图", WallpaperMath.sanitizeFileComponent("寰宇星图"))
    }

}
