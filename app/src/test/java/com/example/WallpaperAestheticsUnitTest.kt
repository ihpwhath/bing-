package com.example

import com.example.ui.WallpaperAesthetics
import com.example.ui.WallpaperPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperAestheticsUnitTest {

    @Test
    fun parseBingCopyright_splitsHalfWidthParens() {
        val parsed = WallpaperAesthetics.parseBingCopyright(
            "跨年夜午夜的大本钟，伦敦，英格兰 (© oversnap/Getty Images)"
        )
        assertEquals("跨年夜午夜的大本钟，伦敦，英格兰", parsed.story)
        assertEquals("© oversnap/Getty Images", parsed.credit)
    }

    @Test
    fun parseBingCopyright_splitsFullWidthChineseParens() {
        val parsed = WallpaperAesthetics.parseBingCopyright(
            "冰岛极光下的雪山湖泊（© John Doe/Shutterstock）"
        )
        assertEquals("冰岛极光下的雪山湖泊", parsed.story)
        assertEquals("© John Doe/Shutterstock", parsed.credit)
    }

    @Test
    fun parseBingCopyright_preservesPlainDescriptionWithoutCredit() {
        val parsed = WallpaperAesthetics.parseBingCopyright("阿尔卑斯山清晨日出")
        assertEquals("阿尔卑斯山清晨日出", parsed.story)
        assertEquals("", parsed.credit)
    }

    @Test
    fun extractPalette_detectsLightTopAndGuaranteesWcagContrast() {
        val w = 24
        val h = 24
        val pixels = IntArray(w * h) { idx ->
            val row = idx / w
            if (row < 8) {
                // Bright snowy sky at top
                0xFFF5F8FF.toInt()
            } else {
                // Bright sunlit yellow-gold foreground (hardest case for white text contrast)
                0xFFFFE033.toInt()
            }
        }
        val palette = WallpaperAesthetics.extractPaletteFromPixels(pixels, w, h)
        assertTrue("Expected bright sky top to set isTopRegionLight=true", palette.isTopRegionLight)
        val contrast = WallpaperAesthetics.contrastRatioWithWhite(palette.accentColor)
        assertTrue("Expected white contrast >= 4.5, got $contrast", contrast >= 4.5f)
    }

    @Test
    fun extractPalette_extractsWarmAccentFromDarkCrimsonPhoto() {
        val w = 24
        val h = 24
        val pixels = IntArray(w * h) { idx ->
            val row = idx / w
            if (row < 8) {
                0xFF1A0A10.toInt() // dark night sky
            } else {
                0xFFD93850.toInt() // warm crimson fireworks
            }
        }
        val palette = WallpaperAesthetics.extractPaletteFromPixels(pixels, w, h)
        assertFalse("Expected dark night sky to set isTopRegionLight=false", palette.isTopRegionLight)
        // Red channel should dominate blue channel for a warm crimson accent
        assertTrue(
            "Expected warm accent (R > B), got ${palette.accentColor}",
            palette.accentColor.red > palette.accentColor.blue + 0.15f,
        )
        val contrast = WallpaperAesthetics.contrastRatioWithWhite(palette.accentColor)
        assertTrue("Expected white contrast >= 4.5, got $contrast", contrast >= 4.5f)
    }

    @Test
    fun extractPalette_fallsBackGracefullyOnNeutralGray() {
        val pixels = IntArray(24 * 24) { 0xFF808080.toInt() }
        val palette = WallpaperAesthetics.extractPaletteFromPixels(pixels, 24, 24)
        assertEquals(WallpaperPalette.Default.accentColor, palette.accentColor)
    }
}
