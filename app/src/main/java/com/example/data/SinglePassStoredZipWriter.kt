package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.Calendar
import java.util.zip.CRC32
import kotlin.coroutines.coroutineContext

/**
 * Single-pass PKZIP 2.0 STORED archive writer over a seekable FileChannel (ROI #6 / E3).
 * - Cuts Split .apks disk reads strictly in half (1.0x instead of 2.0x) by writing payload
 *   bytes once and seeking back 4 bytes to patch the Local File Header CRC-32.
 * - Uses 1 MB chunks and overlaps CRC-32 + SHA-256 hashing on Dispatchers.Default with
 *   FileChannel writes on the caller IO thread, hiding hash CPU latency behind flash writes
 *   while preserving complete per-split SHA-256 verification inside info.json.
 */
object SinglePassStoredZipWriter {

    private const val CHUNK_SIZE = 1024 * 1024 // 1 MB (16x fewer syscalls vs 64 KB)
    private const val SIG_LOCAL_FILE_HEADER = 0x04034b50
    private const val SIG_CENTRAL_DIR_HEADER = 0x02014b50
    private const val SIG_EOCD = 0x06054b50
    private const val ZIP_VERSION_20 = 20
    private const val FLAG_UTF8 = 0x0800
    private const val METHOD_STORED = 0

    private data class WrittenZipEntry(
        val entryName: String,
        val nameBytes: ByteArray,
        val localHeaderOffset: Long,
        val sizeBytes: Long,
        val crc32: Long,
        val sha256Hex: String,
        val dosTime: Int,
        val dosDate: Int,
        val sourceFile: File?,
    )

    suspend fun writeApksSinglePass(
        app: AppInfo,
        sourceFiles: List<File>,
        outChannel: FileChannel,
    ): Long = coroutineScope {
        val totalPayload = sourceFiles.sumOf { it.length() }
        if (!WallpaperMath.isWithinSafeZip32Limit(totalPayload, sourceFiles.size + 1)) {
            throw IOException("Archive exceeds ZIP32 limit; fallback required")
        }

        // Probe seekability before emitting any bytes
        outChannel.position(0L)

        val usedNames = HashSet<String>(sourceFiles.size + 1)
        val writtenEntries = ArrayList<WrittenZipEntry>(sourceFiles.size + 1)
        val sharedBuffer = ByteArray(CHUNK_SIZE)
        val crcPatchBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)

        for ((index, file) in sourceFiles.withIndex()) {
            coroutineContext.ensureActive()
            val rawName = file.name.ifBlank { if (index == 0) "base.apk" else "split_$index.apk" }
            val uniqueName = if (usedNames.add(rawName)) rawName else "${index}_$rawName"
            val nameBytes = uniqueName.toByteArray(Charsets.UTF_8)
            val expectedSize = file.length()
            val (dosTime, dosDate) = encodeDosDateTime(file.lastModified())
            val localHeaderOffset = outChannel.position()

            writeLocalFileHeader(
                channel = outChannel,
                nameBytes = nameBytes,
                crc32 = 0L,
                size = expectedSize,
                dosTime = dosTime,
                dosDate = dosDate,
            )

            val crc = CRC32()
            val sha256 = MessageDigest.getInstance("SHA-256")
            var writtenForFile = 0L

            FileInputStream(file).use { fis ->
                while (true) {
                    coroutineContext.ensureActive()
                    val read = fis.read(sharedBuffer)
                    if (read == -1) break

                    // Parallel pipeline: hash on Default CPU core while writing to flash on IO thread
                    val hashDeferred = async(Dispatchers.Default) {
                        crc.update(sharedBuffer, 0, read)
                        sha256.update(sharedBuffer, 0, read)
                    }
                    writeFully(outChannel, ByteBuffer.wrap(sharedBuffer, 0, read))
                    hashDeferred.await()
                    writtenForFile += read
                }
            }

            if (writtenForFile != expectedSize) {
                throw IOException("Source split size changed during read: $uniqueName ($writtenForFile != $expectedSize)")
            }

            val endOffset = outChannel.position()
            val finalCrc = crc.value

            // Patch CRC-32 at localHeaderOffset + 14
            crcPatchBuf.clear()
            crcPatchBuf.putInt(finalCrc.toInt())
            crcPatchBuf.flip()
            outChannel.position(localHeaderOffset + 14L)
            writeFully(outChannel, crcPatchBuf)
            outChannel.position(endOffset)

            writtenEntries.add(
                WrittenZipEntry(
                    entryName = uniqueName,
                    nameBytes = nameBytes,
                    localHeaderOffset = localHeaderOffset,
                    sizeBytes = writtenForFile,
                    crc32 = finalCrc,
                    sha256Hex = sha256.digest().toHexString(),
                    dosTime = dosTime,
                    dosDate = dosDate,
                    sourceFile = file,
                )
            )
        }

        // Write verification manifest info.json (STORED)
        val scannedList = writtenEntries.map { item ->
            ScannedSplitEntry(
                file = item.sourceFile ?: File(item.entryName),
                entryName = item.entryName,
                sizeBytes = item.sizeBytes,
                crc32 = item.crc32,
                sha256Hex = item.sha256Hex,
            )
        }
        val infoBytes = ApkStorageExporter.buildInfoJsonManifest(app, scannedList).toByteArray(Charsets.UTF_8)
        val infoNameBytes = "info.json".toByteArray(Charsets.UTF_8)
        val infoCrc = CRC32().apply { update(infoBytes) }.value
        val (infoDosTime, infoDosDate) = encodeDosDateTime(System.currentTimeMillis())
        val infoHeaderOffset = outChannel.position()

        writeLocalFileHeader(
            channel = outChannel,
            nameBytes = infoNameBytes,
            crc32 = infoCrc,
            size = infoBytes.size.toLong(),
            dosTime = infoDosTime,
            dosDate = infoDosDate,
        )
        writeFully(outChannel, ByteBuffer.wrap(infoBytes))

        writtenEntries.add(
            WrittenZipEntry(
                entryName = "info.json",
                nameBytes = infoNameBytes,
                localHeaderOffset = infoHeaderOffset,
                sizeBytes = infoBytes.size.toLong(),
                crc32 = infoCrc,
                sha256Hex = "",
                dosTime = infoDosTime,
                dosDate = infoDosDate,
                sourceFile = null,
            )
        )

        // Central Directory
        val cdStartOffset = outChannel.position()
        for (entry in writtenEntries) {
            coroutineContext.ensureActive()
            writeCentralDirectoryHeader(outChannel, entry)
        }
        val cdEndOffset = outChannel.position()

        // End of Central Directory (EOCD)
        writeEndOfCentralDirectory(
            channel = outChannel,
            entryCount = writtenEntries.size,
            cdSize = cdEndOffset - cdStartOffset,
            cdOffset = cdStartOffset,
        )

        outChannel.position()
    }

    private suspend fun writeLocalFileHeader(
        channel: FileChannel,
        nameBytes: ByteArray,
        crc32: Long,
        size: Long,
        dosTime: Int,
        dosDate: Int,
    ) {
        val buf = ByteBuffer.allocate(30 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(SIG_LOCAL_FILE_HEADER)
        buf.putShort(ZIP_VERSION_20.toShort())
        buf.putShort(FLAG_UTF8.toShort())
        buf.putShort(METHOD_STORED.toShort())
        buf.putShort(dosTime.toShort())
        buf.putShort(dosDate.toShort())
        buf.putInt(crc32.toInt())
        buf.putInt(size.toInt())
        buf.putInt(size.toInt())
        buf.putShort(nameBytes.size.toShort())
        buf.putShort(0)
        buf.put(nameBytes)
        buf.flip()
        writeFully(channel, buf)
    }

    private suspend fun writeCentralDirectoryHeader(
        channel: FileChannel,
        entry: WrittenZipEntry,
    ) {
        val buf = ByteBuffer.allocate(46 + entry.nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(SIG_CENTRAL_DIR_HEADER)
        buf.putShort(ZIP_VERSION_20.toShort()) // version made by
        buf.putShort(ZIP_VERSION_20.toShort()) // version needed
        buf.putShort(FLAG_UTF8.toShort())
        buf.putShort(METHOD_STORED.toShort())
        buf.putShort(entry.dosTime.toShort())
        buf.putShort(entry.dosDate.toShort())
        buf.putInt(entry.crc32.toInt())
        buf.putInt(entry.sizeBytes.toInt())
        buf.putInt(entry.sizeBytes.toInt())
        buf.putShort(entry.nameBytes.size.toShort())
        buf.putShort(0) // extra length
        buf.putShort(0) // comment length
        buf.putShort(0) // disk number start
        buf.putShort(0) // internal file attributes
        buf.putInt(0)   // external file attributes
        buf.putInt(entry.localHeaderOffset.toInt())
        buf.put(entry.nameBytes)
        buf.flip()
        writeFully(channel, buf)
    }

    private suspend fun writeEndOfCentralDirectory(
        channel: FileChannel,
        entryCount: Int,
        cdSize: Long,
        cdOffset: Long,
    ) {
        val buf = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(SIG_EOCD)
        buf.putShort(0) // disk number
        buf.putShort(0) // disk with CD
        buf.putShort(entryCount.toShort())
        buf.putShort(entryCount.toShort())
        buf.putInt(cdSize.toInt())
        buf.putInt(cdOffset.toInt())
        buf.putShort(0) // comment length
        buf.flip()
        writeFully(channel, buf)
    }

    private suspend fun writeFully(channel: FileChannel, buffer: ByteBuffer) {
        while (buffer.hasRemaining()) {
            coroutineContext.ensureActive()
            val written = channel.write(buffer)
            if (written < 0) {
                throw IOException("Unexpected EOF while writing ZIP channel")
            }
        }
    }

    private fun encodeDosDateTime(epochMillis: Long): Pair<Int, Int> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = if (epochMillis > 0L) epochMillis else System.currentTimeMillis()
        }
        val year = cal.get(Calendar.YEAR) - 1980
        if (year < 0) {
            return 0 to ((1 shl 5) or 1)
        }
        val dosDate = ((year.coerceAtMost(127)) shl 9) or
            ((cal.get(Calendar.MONTH) + 1) shl 5) or
            cal.get(Calendar.DAY_OF_MONTH)
        val dosTime = (cal.get(Calendar.HOUR_OF_DAY) shl 11) or
            (cal.get(Calendar.MINUTE) shl 5) or
            (cal.get(Calendar.SECOND) shr 1)
        return dosTime to dosDate
    }

    private fun ByteArray.toHexString(): String =
        joinToString("") { "%02x".format(it) }
}
