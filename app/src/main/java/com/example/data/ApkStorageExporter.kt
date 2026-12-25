package com.example.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.FileUtils
import android.os.OperationCanceledException
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.diagnostics.PerfTracer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

data class ExportResult(
    val displayName: String,
    val locationLabel: String,
    val totalBytes: Long,
    val isApks: Boolean,
)

data class ScannedSplitEntry(
    val file: File,
    val entryName: String,
    val sizeBytes: Long,
    val crc32: Long,
    val sha256Hex: String,
)

object ApkStorageExporter {

    private const val SHARED_APK_CACHE_DIR = "shared_apk"
    private const val MIN_FREE_SPACE_HEADROOM = 16L * 1024L * 1024L // 16 MB safety margin
    private const val FALLBACK_IO_BUFFER_SIZE = 512 * 1024 // 512 KB for fallback streams
    private const val CHANNEL_TRANSFER_CHUNK = 16L * 1024L * 1024L

    fun buildExportFileName(app: AppInfo): String {
        val safeName = WallpaperMath.sanitizeFileComponent(app.name, 36)
        val safePkg = WallpaperMath.sanitizeFileComponent(app.packageName, 48)
        val safeVer = WallpaperMath.sanitizeFileComponent(app.versionName, 20)
        val ext = if (app.isSplit) "apks" else "apk"
        return "${safeName}_${safePkg}_v${safeVer}(${app.versionCode}).$ext"
    }

    suspend fun extractApp(
        context: Context,
        app: AppInfo,
        customTreeUri: String? = null,
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = PerfTracer.nowMs()
            val appContext = context.applicationContext
            val sourceFiles = validateReadableSources(app)
            val totalInputBytes = sourceFiles.sumOf { it.length() }

            val fileName = buildExportFileName(app)
            val mimeType = if (app.isSplit) "application/zip" else ApkStreamProvider.MIME_APK

            val result = if (!customTreeUri.isNullOrBlank()) {
                exportToSafTree(
                    context = appContext,
                    app = app,
                    sourceFiles = sourceFiles,
                    fileName = fileName,
                    mimeType = mimeType,
                    treeUri = Uri.parse(customTreeUri),
                )
            } else {
                ensureSufficientDiskSpace(appContext, totalInputBytes)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    exportToMediaStoreDownloads(
                        context = appContext,
                        app = app,
                        sourceFiles = sourceFiles,
                        fileName = fileName,
                        mimeType = mimeType,
                    )
                } else {
                    exportToLegacyDownloads(
                        app = app,
                        sourceFiles = sourceFiles,
                        fileName = fileName,
                    )
                }
            }

            PerfTracer.record(
                event = if (app.isSplit) "apk_extract_split" else "apk_extract_single",
                startMs = startMs,
            ) {
                val elapsed = (PerfTracer.nowMs() - startMs).coerceAtLeast(1L)
                "pkg=${app.packageName} bytes=${result.totalBytes} mbps=${PerfTracer.formatThroughputMbPerSec(result.totalBytes, elapsed)}"
            }
            result
        }
    }

    /**
     * - Single APK (ROI #2 / E1 / E2): Zero-copy read-only ApkStreamProvider URI (<5ms, 0 bytes written).
     * - Split APKS (ROI #6): Single-pass seekable STORED archive with cache reuse keyed by
     *   (packageName, versionCode, lastUpdateTime).
     * - Always sets explicit ClipData + FLAG_GRANT_READ_URI_PERMISSION for Android 17 StrictMode compliance.
     */
    suspend fun prepareShareIntent(context: Context, app: AppInfo): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = PerfTracer.nowMs()
            val appContext = context.applicationContext
            val sourceFiles = validateReadableSources(app)
            val fileName = buildExportFileName(app)

            if (!app.isSplit || sourceFiles.size <= 1) {
                val uri = ApkStreamProvider.buildUri(appContext, app.packageName, fileName)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = ApkStreamProvider.MIME_APK
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "${app.name} v${app.versionName}")
                    clipData = ClipData.newRawUri(fileName, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                PerfTracer.record("apk_share_single_zerocopy", startMs) {
                    "pkg=${app.packageName} bytes=${sourceFiles.first().length()}"
                }
                return@runCatching Intent.createChooser(sendIntent, "分享 ${app.name} (APK)")
            }

            // Split APKS share: reuse cached archive for identical package+version+lastUpdateTime
            cleanupExpiredSharedFiles(appContext)
            val shareDir = File(appContext.cacheDir, SHARED_APK_CACHE_DIR).apply {
                if (!exists()) mkdirs()
            }
            val cacheTag = "${app.versionCode}_${app.lastUpdateTime}"
            val cachedName = "${WallpaperMath.sanitizeFileComponent(app.packageName, 48)}_${cacheTag}.apks"
            val targetFile = File(shareDir, cachedName)

            val cacheHit = targetFile.exists() && targetFile.length() >= sourceFiles.sumOf { it.length() }
            if (!cacheHit) {
                ensureSufficientDiskSpace(appContext, sourceFiles.sumOf { it.length() })
                val tempFile = File(shareDir, "$cachedName.tmp")
                try {
                    writeSplitArchiveToLocalFile(app, sourceFiles, tempFile)
                    if (targetFile.exists()) targetFile.delete()
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                } catch (e: Throwable) {
                    tempFile.delete()
                    throw e
                }
            } else {
                targetFile.setLastModified(System.currentTimeMillis())
            }

            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                targetFile,
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${app.name} v${app.versionName}")
                clipData = ClipData.newRawUri(fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            PerfTracer.record("apk_share_split", startMs) {
                "pkg=${app.packageName} cacheHit=$cacheHit bytes=${targetFile.length()}"
            }
            Intent.createChooser(sendIntent, "分享 ${app.name} (完整 APKS)")
        }
    }

    fun cleanupExpiredSharedFiles(context: Context, maxAgeMs: Long = 3600_000L) {
        val shareDir = File(context.applicationContext.cacheDir, SHARED_APK_CACHE_DIR)
        if (!shareDir.exists()) return
        val cutoff = System.currentTimeMillis() - maxAgeMs
        shareDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.lastModified() < cutoff || file.name.endsWith(".tmp"))) {
                file.delete()
            }
        }
    }

    private fun validateReadableSources(app: AppInfo): List<File> {
        val files = app.sourceDirs.map { File(it) }
        if (files.isEmpty()) throw IOException("未找到该应用的安装源文件")
        for (file in files) {
            if (!file.exists()) throw IOException("源文件不存在：${file.name}")
            if (!file.canRead()) throw IOException("系统受限，无读取权限：${file.name}")
        }
        return files
    }

    private fun ensureSufficientDiskSpace(context: Context, requiredBytes: Long) {
        val statPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.cacheDir.absolutePath
        } else {
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        }
        val available = runCatching { StatFs(statPath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (available < requiredBytes + MIN_FREE_SPACE_HEADROOM) {
            throw IOException(
                "存储空间不足：需要 ${BingWallpaperRepository.formatBytes(requiredBytes + MIN_FREE_SPACE_HEADROOM)}，可用 ${BingWallpaperRepository.formatBytes(available)}"
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun exportToMediaStoreDownloads(
        context: Context,
        app: AppInfo,
        sourceFiles: List<File>,
        fileName: String,
        mimeType: String,
    ): ExportResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/寰宇星图/APK")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法在 Download 目录创建目标文件")

        return try {
            val writtenBytes = writePayloadToContentUri(context, app, sourceFiles, uri)
            val commitValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, commitValues, null, null)

            ExportResult(
                displayName = fileName,
                locationLabel = "Download/寰宇星图/APK/$fileName",
                totalBytes = writtenBytes,
                isApks = app.isSplit,
            )
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private suspend fun exportToSafTree(
        context: Context,
        app: AppInfo,
        sourceFiles: List<File>,
        fileName: String,
        mimeType: String,
        treeUri: Uri,
    ): ExportResult {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("自定义导出目录已失效，请重新选择目录")
        val uniqueName = resolveUniqueSafName(rootDoc, fileName)
        val targetDoc = rootDoc.createFile(mimeType, uniqueName)
            ?: throw IOException("无法在自定义目录创建文件")

        return try {
            val writtenBytes = writePayloadToContentUri(context, app, sourceFiles, targetDoc.uri)
            ExportResult(
                displayName = uniqueName,
                locationLabel = "${rootDoc.name ?: "自定义目录"}/$uniqueName",
                totalBytes = writtenBytes,
                isApks = app.isSplit,
            )
        } catch (e: Throwable) {
            runCatching { targetDoc.delete() }
            throw e
        }
    }

    private suspend fun writePayloadToContentUri(
        context: Context,
        app: AppInfo,
        sourceFiles: List<File>,
        destUri: Uri,
    ): Long {
        val resolver = context.contentResolver
        if (!app.isSplit || sourceFiles.size <= 1) {
            val source = sourceFiles.first()
            // Fast path: kernel zero-copy via ParcelFileDescriptor + FileUtils.copy (API 29+)
            val pfd = runCatching { resolver.openFileDescriptor(destUri, "w") }.getOrNull()
            if (pfd != null) {
                pfd.use { outPfd ->
                    return copySingleApkFast(source, outPfd.fileDescriptor)
                }
            }
            return resolver.openOutputStream(destUri)?.use { os ->
                copySingleApkStream(source, os)
            } ?: throw IOException("无法打开目标文件输出流")
        }

        // Split APKS: try single-pass seekable FileChannel first (1.0x disk reads), fallback to 2-pass if non-seekable
        val rwPfd = runCatching { resolver.openFileDescriptor(destUri, "rw") }.getOrNull()
        if (rwPfd != null) {
            val singlePassAttempt = runCatching {
                rwPfd.use { pfd ->
                    FileOutputStream(pfd.fileDescriptor).use { fos ->
                        SinglePassStoredZipWriter.writeApksSinglePass(app, sourceFiles, fos.channel)
                    }
                }
            }
            if (singlePassAttempt.isSuccess) {
                return singlePassAttempt.getOrThrow()
            }
            val err = singlePassAttempt.exceptionOrNull()
            if (err is CancellationException) throw err
            // Non-seekable provider or >4GB ZIP64 case: fall back cleanly to ZipOutputStream
        }

        return resolver.openOutputStream(destUri)?.use { os ->
            writeStoredApksArchive(app, sourceFiles, os).first
        } ?: throw IOException("无法打开目标文件输出流")
    }

    private fun resolveUniqueSafName(root: DocumentFile, baseName: String): String {
        if (root.findFile(baseName) == null) return baseName
        val dotIdx = baseName.lastIndexOf('.')
        val stem = if (dotIdx > 0) baseName.substring(0, dotIdx) else baseName
        val ext = if (dotIdx > 0) baseName.substring(dotIdx) else ""
        for (i in 1..99) {
            val candidate = "${stem}_$i$ext"
            if (root.findFile(candidate) == null) return candidate
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    private suspend fun exportToLegacyDownloads(
        app: AppInfo,
        sourceFiles: List<File>,
        fileName: String,
    ): ExportResult {
        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "寰宇星图/APK",
        )
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("无法创建导出目录，请授予存储写入权限")
        }

        val target = resolveUniqueLegacyFile(dir, fileName)
        val temp = File(dir, "${target.name}.tmp")
        return try {
            val writtenBytes = if (app.isSplit && sourceFiles.size > 1) {
                writeSplitArchiveToLocalFile(app, sourceFiles, temp)
            } else {
                FileOutputStream(temp).use { fos ->
                    copySingleApkFast(sourceFiles.first(), fos.fd)
                }
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            ExportResult(
                displayName = target.name,
                locationLabel = target.absolutePath,
                totalBytes = writtenBytes,
                isApks = app.isSplit,
            )
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    private suspend fun writeSplitArchiveToLocalFile(
        app: AppInfo,
        sourceFiles: List<File>,
        targetFile: File,
    ): Long {
        val totalPayload = sourceFiles.sumOf { it.length() }
        return if (WallpaperMath.isWithinSafeZip32Limit(totalPayload, sourceFiles.size + 1)) {
            FileOutputStream(targetFile).use { fos ->
                SinglePassStoredZipWriter.writeApksSinglePass(app, sourceFiles, fos.channel)
            }
        } else {
            FileOutputStream(targetFile).use { fos ->
                writeStoredApksArchive(app, sourceFiles, fos).first
            }
        }
    }

    private fun resolveUniqueLegacyFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dotIdx = fileName.lastIndexOf('.')
        val stem = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
        val ext = if (dotIdx > 0) fileName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_$counter$ext")
            counter++
        }
        return candidate
    }

    /**
     * Kernel zero-copy transfer for single APKs (ROI #2 / E1):
     * - API 29+: android.os.FileUtils.copy(FileDescriptor, FileDescriptor, CancellationSignal, ...)
     * - API 24-28: FileChannel.transferTo loop with responsive cancellation.
     */
    private suspend fun copySingleApkFast(source: File, destFd: FileDescriptor): Long {
        coroutineContext.ensureActive()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cancelSignal = CancellationSignal()
            val handle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause is CancellationException) cancelSignal.cancel()
            }
            return try {
                FileInputStream(source).use { fis ->
                    FileUtils.copy(fis.fd, destFd, cancelSignal, null, null)
                }
            } catch (e: OperationCanceledException) {
                throw CancellationException("APK export canceled", e)
            } finally {
                handle?.dispose()
            }
        }

        FileInputStream(source).use { fis ->
            FileOutputStream(destFd).use { fos ->
                val inChannel = fis.channel
                val outChannel = fos.channel
                val size = inChannel.size()
                var position = 0L
                while (position < size) {
                    coroutineContext.ensureActive()
                    val transferred = inChannel.transferTo(
                        position,
                        minOf(CHANNEL_TRANSFER_CHUNK, size - position),
                        outChannel,
                    )
                    if (transferred <= 0L) break
                    position += transferred
                }
                return position
            }
        }
    }

    private suspend fun copySingleApkStream(source: File, output: OutputStream): Long {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cancelSignal = CancellationSignal()
            val handle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause is CancellationException) cancelSignal.cancel()
            }
            return try {
                FileInputStream(source).use { fis ->
                    FileUtils.copy(fis, output, cancelSignal, null, null)
                }
            } catch (e: OperationCanceledException) {
                throw CancellationException("APK export canceled", e)
            } finally {
                handle?.dispose()
            }
        }

        val buffer = ByteArray(FALLBACK_IO_BUFFER_SIZE)
        var total = 0L
        FileInputStream(source).use { fis ->
            while (true) {
                coroutineContext.ensureActive()
                val read = fis.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                total += read
            }
        }
        output.flush()
        return total
    }

    /**
     * Fallback 2-pass ZipOutputStream writer used ONLY when destination is non-seekable
     * (e.g. cloud SAF provider) or archive exceeds ZIP32 4GB limit.
     */
    suspend fun writeStoredApksArchive(
        app: AppInfo,
        sourceFiles: List<File>,
        output: OutputStream,
    ): Pair<Long, String> {
        val usedNames = HashSet<String>()
        val scannedEntries = sourceFiles.mapIndexed { index, file ->
            coroutineContext.ensureActive()
            val rawName = file.name.ifBlank { if (index == 0) "base.apk" else "split_$index.apk" }
            val uniqueEntryName = if (usedNames.add(rawName)) rawName else "${index}_$rawName"
            scanFileCrcAndSha256(file, uniqueEntryName)
        }

        val manifestBytes = buildInfoJsonManifest(app, scannedEntries).toByteArray(Charsets.UTF_8)
        val buffer = ByteArray(FALLBACK_IO_BUFFER_SIZE)
        var totalBytes = 0L

        ZipOutputStream(BufferedOutputStream(output, FALLBACK_IO_BUFFER_SIZE)).use { zos ->
            for (scanned in scannedEntries) {
                coroutineContext.ensureActive()
                val entry = ZipEntry(scanned.entryName).apply {
                    method = ZipEntry.STORED
                    size = scanned.sizeBytes
                    compressedSize = scanned.sizeBytes
                    crc = scanned.crc32
                    time = scanned.file.lastModified()
                }
                zos.putNextEntry(entry)
                FileInputStream(scanned.file).use { fis ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = fis.read(buffer)
                        if (read == -1) break
                        zos.write(buffer, 0, read)
                        totalBytes += read
                    }
                }
                zos.closeEntry()
            }

            val infoEntry = ZipEntry("info.json").apply {
                method = ZipEntry.DEFLATED
                time = System.currentTimeMillis()
            }
            zos.putNextEntry(infoEntry)
            zos.write(manifestBytes)
            zos.closeEntry()
            totalBytes += manifestBytes.size
        }

        val primarySha = scannedEntries.firstOrNull()?.sha256Hex ?: ""
        return totalBytes to primarySha
    }

    suspend fun scanFileCrcAndSha256(file: File, entryName: String): ScannedSplitEntry {
        val crc = CRC32()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(FALLBACK_IO_BUFFER_SIZE)
        var total = 0L
        FileInputStream(file).use { fis ->
            while (true) {
                coroutineContext.ensureActive()
                val read = fis.read(buffer)
                if (read == -1) break
                crc.update(buffer, 0, read)
                digest.update(buffer, 0, read)
                total += read
            }
        }
        return ScannedSplitEntry(
            file = file,
            entryName = entryName,
            sizeBytes = total,
            crc32 = crc.value,
            sha256Hex = digest.digest().toHexString(),
        )
    }

    fun buildInfoJsonManifest(app: AppInfo, entries: List<ScannedSplitEntry>): String {
        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date())
        fun esc(s: String): String = s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

        val splitsJson = entries.joinToString(",\n") { item ->
            """    { "file": "${esc(item.entryName)}", "size": ${item.sizeBytes}, "sha256": "${item.sha256Hex}" }"""
        }

        return """
            |{
            |  "exporter": "寰宇星图 v5.0.0",
            |  "exported_at": "$exportedAt",
            |  "package_name": "${esc(app.packageName)}",
            |  "app_name": "${esc(app.name)}",
            |  "version_name": "${esc(app.versionName)}",
            |  "version_code": ${app.versionCode},
            |  "min_sdk": ${app.minSdk},
            |  "target_sdk": ${app.targetSdk},
            |  "split_count": ${entries.size},
            |  "splits": [
            |$splitsJson
            |  ]
            |}
        """.trimMargin()
    }

    private fun ByteArray.toHexString(): String =
        joinToString("") { "%02x".format(it) }
}
