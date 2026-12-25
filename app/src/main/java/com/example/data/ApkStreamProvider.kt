package com.example.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Zero-copy, read-only ContentProvider for sharing single installed APKs directly from
 * their read-only PackageManager sourceDir without copying hundreds of MB to cacheDir.
 * Security: exported="false", strict PackageManager lookup (zero URI path trust).
 */
class ApkStreamProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val resolved = resolveApk(uri)
        val cols = if (projection.isNullOrEmpty()) {
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        } else {
            projection
        }
        val row = Array<Any?>(cols.size) { index ->
            when (cols[index]) {
                OpenableColumns.DISPLAY_NAME -> resolved.displayName
                OpenableColumns.SIZE -> resolved.file.length()
                else -> null
            }
        }
        return MatrixCursor(cols, 1).apply { addRow(row) }
    }

    override fun getType(uri: Uri): String = MIME_APK

    override fun getStreamTypes(uri: Uri, mimeTypeFilter: String): Array<String> = arrayOf(MIME_APK)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw SecurityException("ApkStreamProvider is strictly read-only")
        }
        val resolved = resolveApk(uri)
        return ParcelFileDescriptor.open(resolved.file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only provider")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only provider")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("Read-only provider")

    private data class ResolvedApk(val file: File, val displayName: String)

    private fun resolveApk(uri: Uri): ResolvedApk {
        val ctx = context ?: throw FileNotFoundException("Provider context unavailable")
        val segments = uri.pathSegments
        if (segments.size != 3 || segments[0] != PATH_PREFIX) {
            throw FileNotFoundException("Malformed APK URI")
        }
        val targetPackage = segments[1]
        if (targetPackage.isBlank() || targetPackage.contains('/') || targetPackage.contains("..")) {
            throw FileNotFoundException("Invalid package segment")
        }
        val displayName = segments[2].ifBlank { "$targetPackage.apk" }

        val pm = ctx.packageManager
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(targetPackage, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(targetPackage, 0)
            }
        }.getOrElse { throw FileNotFoundException("Package not installed: $targetPackage") }

        val sourcePath = appInfo.sourceDir
            ?: throw FileNotFoundException("Missing sourceDir for $targetPackage")
        val file = File(sourcePath)
        if (!file.exists() || !file.isFile || !file.canRead()) {
            throw FileNotFoundException("Source APK unreadable: $targetPackage")
        }
        return ResolvedApk(file = file, displayName = displayName)
    }

    companion object {
        private const val PATH_PREFIX = "apk"
        const val MIME_APK = "application/vnd.android.package-archive"

        fun buildUri(context: Context, packageName: String, displayName: String): Uri {
            return Uri.Builder()
                .scheme("content")
                .authority("${context.applicationContext.packageName}.apkprovider")
                .appendPath(PATH_PREFIX)
                .appendPath(packageName)
                .appendPath(displayName)
                .build()
        }
    }
}
