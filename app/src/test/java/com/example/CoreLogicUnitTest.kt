package com.example

import com.example.data.ApkStorageExporter
import com.example.data.AppInfo
import com.example.data.PreferencesManager
import com.example.data.SinglePassStoredZipWriter
import com.example.data.WallpaperMath
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

class CoreLogicUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
        assertEquals(4, WallpaperMath.computePowerOfTwoSampleSize(4000, 4000, 500, 500))
    }

    @Test
    fun selectBingResolutionSuffix_adaptsToOrientationAndMode() {
        assertEquals("1080x1920.jpg", WallpaperMath.selectBingResolutionSuffix(0, 1080, 2400))
        assertEquals("1920x1080.jpg", WallpaperMath.selectBingResolutionSuffix(0, 2560, 1600))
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
    fun zip32LimitGuard_rejectsOversizedArchives() {
        assertTrue(WallpaperMath.isWithinSafeZip32Limit(500L * 1024L * 1024L, 10))
        assertFalse(WallpaperMath.isWithinSafeZip32Limit(5L * 1024L * 1024L * 1024L, 5))
        assertFalse(WallpaperMath.isWithinSafeZip32Limit(1024L, 0))
    }

    @Test
    fun idempotentAppliedKey_distinguishesDateModeAndTarget() {
        val k1 = PreferencesManager.buildAppliedKey("20261224", 0, 0)
        val k2 = PreferencesManager.buildAppliedKey("20261224", 1, 0)
        val k3 = PreferencesManager.buildAppliedKey("20261225", 0, 0)
        assertTrue(k1 != k2)
        assertTrue(k1 != k3)
    }

    @Test
    fun sanitizeFileComponent_stripsUnsafeChars() {
        assertEquals("Test_App_v1.2", WallpaperMath.sanitizeFileComponent("Test/App:v1.2?*"))
        assertEquals("寰宇星图", WallpaperMath.sanitizeFileComponent("寰宇星图"))
    }

    @Test
    fun singlePassStoredZipWriter_producesValidZipVerifiedByZipFileAndZipInputStream() = runBlocking {
        val basePayload = ByteArray(128 * 1024) { i -> (i * 31 and 0xFF).toByte() }
        val splitPayload = ByteArray(64 * 1024 + 777) { i -> (i * 17 and 0xFF).toByte() }

        val baseFile = tempFolder.newFile("base.apk").apply { writeBytes(basePayload) }
        val splitFile = tempFolder.newFile("split_config.arm64_v8a.apk").apply { writeBytes(splitPayload) }
        val outApks = tempFolder.newFile("demo_single_pass.apks")

        val appInfo = AppInfo(
            name = "寰宇测试应用",
            packageName = "com.demo.singlepass",
            versionName = "5.0.0",
            versionCode = 500000L,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            sourceDirs = listOf(baseFile.absolutePath, splitFile.absolutePath),
            splitNames = listOf("config.arm64_v8a"),
            isSplit = true,
            totalSizeBytes = baseFile.length() + splitFile.length(),
            lastUpdateTime = 0L,
            minSdk = 24,
            targetSdk = 37,
        )

        val totalWritten = FileOutputStream(outApks).use { fos ->
            SinglePassStoredZipWriter.writeApksSinglePass(
                app = appInfo,
                sourceFiles = listOf(baseFile, splitFile),
                outChannel = fos.channel,
            )
        }
        assertEquals(outApks.length(), totalWritten)

        val expectedBaseSha = MessageDigest.getInstance("SHA-256").digest(basePayload)
            .joinToString("") { "%02x".format(it) }
        val expectedSplitSha = MessageDigest.getInstance("SHA-256").digest(splitPayload)
            .joinToString("") { "%02x".format(it) }

        // 1. Verify Central Directory, EOCD, CRC-32, and exact bytes via java.util.zip.ZipFile
        ZipFile(outApks).use { zf ->
            val baseEntry = zf.getEntry("base.apk")
            val splitEntry = zf.getEntry("split_config.arm64_v8a.apk")
            val infoEntry = zf.getEntry("info.json")

            assertEquals(ZipEntry.STORED, baseEntry.method)
            assertEquals(ZipEntry.STORED, splitEntry.method)
            assertEquals(ZipEntry.STORED, infoEntry.method)
            assertArrayEquals(basePayload, zf.getInputStream(baseEntry).readBytes())
            assertArrayEquals(splitPayload, zf.getInputStream(splitEntry).readBytes())

            val infoJson = zf.getInputStream(infoEntry).readBytes().toString(Charsets.UTF_8)
            assertTrue(infoJson.contains("寰宇星图 v5.0.0"))
            assertTrue(infoJson.contains("com.demo.singlepass"))
            assertTrue(infoJson.contains(expectedBaseSha))
            assertTrue(infoJson.contains(expectedSplitSha))
        }

        // 2. Verify Local File Headers and patched CRC-32 via streaming ZipInputStream
        val streamEntries = HashMap<String, ByteArray>()
        ZipInputStream(FileInputStream(outApks)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                assertEquals(ZipEntry.STORED, entry.method)
                streamEntries[entry.name] = zis.readBytes()
                zis.closeEntry()
            }
        }
        assertArrayEquals(basePayload, streamEntries["base.apk"])
        assertArrayEquals(splitPayload, streamEntries["split_config.arm64_v8a.apk"])
        assertTrue(streamEntries.containsKey("info.json"))
    }

    @Test
    fun writeStoredApksArchive_fallbackTwoPassStillValid() = runBlocking {
        val baseFile: File = tempFolder.newFile("fallback_base.apk").apply {
            writeBytes("PK-MOCK-BASE-APK-DATA-1234567890".toByteArray())
        }
        val splitFile: File = tempFolder.newFile("fallback_split.apk").apply {
            writeBytes("PK-MOCK-SPLIT-ARM64-DATA-0987654321".toByteArray())
        }

        val appInfo = AppInfo(
            name = "Demo App",
            packageName = "com.demo.split",
            versionName = "5.0.0",
            versionCode = 500000L,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            sourceDirs = listOf(baseFile.absolutePath, splitFile.absolutePath),
            splitNames = listOf("config.arm64_v8a"),
            isSplit = true,
            totalSizeBytes = baseFile.length() + splitFile.length(),
            lastUpdateTime = 0L,
            minSdk = 24,
            targetSdk = 37,
        )

        val baos = ByteArrayOutputStream()
        val (bytesWritten, primarySha256) = ApkStorageExporter.writeStoredApksArchive(
            app = appInfo,
            sourceFiles = listOf(baseFile, splitFile),
            output = baos,
        )

        assertTrue(bytesWritten > 0L)
        assertEquals(64, primarySha256.length)

        val entries = mutableMapOf<String, Int>()
        var infoJsonContent = ""
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = entry.method
                if (entry.name == "info.json") {
                    infoJsonContent = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
            }
        }

        assertEquals(ZipEntry.STORED, entries["fallback_base.apk"])
        assertEquals(ZipEntry.STORED, entries["fallback_split.apk"])
        assertTrue(entries.containsKey("info.json"))
        assertTrue(infoJsonContent.contains("com.demo.split"))
        assertTrue(infoJsonContent.contains(primarySha256))
    }
}

