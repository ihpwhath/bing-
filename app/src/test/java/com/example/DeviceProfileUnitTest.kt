package com.example

import com.example.data.DeviceProfileResolver
import com.example.data.PreferencesManager
import com.example.data.WallpaperMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tablet definition + resolution selection, co-created with Gemini. */
class DeviceProfileUnitTest {

    @Test
    fun phonePortrait_isPhoneAndSelectsPortraitFhd() {
        val p = DeviceProfileResolver.evaluate(1080, 1920, false, 360, 480)
        assertFalse(p.isTablet)
        assertEquals(
            "1080x1920.jpg",
            WallpaperMath.selectBingResolutionSuffix(0, p.physicalWidthPx, p.physicalHeightPx, p.isTablet),
        )
    }

    @Test
    fun xiaomiPad2880x1800_isTabletBothOrientationsAndSelectsUhd() {
        val land = DeviceProfileResolver.evaluate(2880, 1800, true, 720, 400)
        val port = DeviceProfileResolver.evaluate(2880, 1800, false, 720, 400)
        assertTrue(land.isTablet)
        assertTrue(port.isTablet)
        assertEquals(2880, land.physicalWidthPx)
        assertEquals(1800, port.physicalWidthPx)
        assertEquals(
            "UHD.jpg",
            WallpaperMath.selectBingResolutionSuffix(0, port.physicalWidthPx, port.physicalHeightPx, port.isTablet),
        )
        // Rotation must not change the applied key.
        assertEquals(
            PreferencesManager.buildAppliedKey("20261230", 0, 0, land.formFactorKey, "uhd"),
            PreferencesManager.buildAppliedKey("20261230", 0, 0, port.formFactorKey, "uhd"),
        )
    }

    @Test
    fun foldable_unfoldedTabletFoldedPhone() {
        val unfolded = DeviceProfileResolver.evaluate(2160, 1916, true, 720, 426)
        val folded = DeviceProfileResolver.evaluate(1080, 1920, false, 360, 480)
        assertTrue(unfolded.isTablet)
        assertFalse(folded.isTablet)
        assertNotEquals(unfolded.formFactorKey, folded.formFactorKey)
    }

    @Test
    fun missingSmallestWidth_fallsBackToDensityEstimate() {
        val pad = DeviceProfileResolver.evaluate(2880, 1800, true, 0, 440)
        assertTrue(pad.isSmallestWidthEstimated)
        assertEquals(655, pad.smallestWidthDp)
        assertTrue(pad.isTablet)
        val phone = DeviceProfileResolver.evaluate(1080, 1920, false, 0, 440)
        assertEquals(393, phone.smallestWidthDp)
        assertFalse(phone.isTablet)
    }

    @Test
    fun highResPhone_autoSelectsUhd() {
        val p = DeviceProfileResolver.evaluate(1200, 2670, false, 400, 480)
        assertFalse(p.isTablet)
        assertEquals(
            "UHD.jpg",
            WallpaperMath.selectBingResolutionSuffix(0, p.physicalWidthPx, p.physicalHeightPx, p.isTablet),
        )
    }
}
