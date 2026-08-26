package com.example.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class AppInfo(
    val name: String,
    val packageName: String,
    val isSystemApp: Boolean,
    val sourceDirs: List<String>,
    val isSplit: Boolean
)

object AppRepository {
    // Cache downscaled 96x96 ImageBitmaps directly (~36KB per icon vs 1MB+ high-res drawables)
    private val iconCache = android.util.LruCache<String, ImageBitmap>(120)

    fun getCachedIcon(packageName: String): ImageBitmap? {
        return iconCache.get(packageName)
    }

    fun loadAndCacheIcon(context: Context, packageName: String): ImageBitmap? {
        iconCache.get(packageName)?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            // Downscale to 96x96 px for low-end device smoothness & minimal RAM usage
            val targetSize = 96
            val bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, targetSize, targetSize)
            drawable.draw(canvas)
            val imageBitmap = bitmap.asImageBitmap()
            iconCache.put(packageName, imageBitmap)
            imageBitmap
        } catch (e: Exception) {
            null
        }
    }

    fun clearIconCache() {
        iconCache.evictAll()
        System.gc()
    }

    suspend fun getInstalledApps(context: Context): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        
        packages.map { appInfo ->
            val name = appInfo.loadLabel(pm).toString()
            val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            
            val sourceDirs = mutableListOf<String>()
            appInfo.sourceDir?.let { sourceDirs.add(it) }
            appInfo.splitSourceDirs?.let { sourceDirs.addAll(it) }
            
            val isSplit = appInfo.splitSourceDirs?.isNotEmpty() == true
            
            AppInfo(
                name = name,
                packageName = appInfo.packageName,
                isSystemApp = isSystemApp,
                sourceDirs = sourceDirs.
                    distinct().filter { File(it).exists() }, // Ensure distinct and exist
                isSplit = isSplit
            )
        }.filter { it.sourceDirs.isNotEmpty() }.sortedBy { it.name.lowercase() }
    }

    suspend fun extractApp(context: Context, app: AppInfo): Result<String> = withContext(Dispatchers.IO) {
        try {
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadDir.exists()) {
                downloadDir.mkdirs()
            }
            
            val safeName = app.name.replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5_\\-]"), "_")
            
            if (app.isSplit && app.sourceDirs.size > 1) {
                // Create APKS
                val outputFile = File(downloadDir, "${safeName}_${app.packageName}.apks")
                ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
                    app.sourceDirs.forEach { sourceDir ->
                        val file = File(sourceDir)
                        if (file.exists()) {
                            val entry = ZipEntry(file.name)
                            zos.putNextEntry(entry)
                            FileInputStream(file).use { fis ->
                                fis.copyTo(zos)
                            }
                            zos.closeEntry()
                        }
                    }
                }
                Result.success(outputFile.absolutePath)
            } else {
                // Single APK
                val outputFile = File(downloadDir, "${safeName}_${app.packageName}.apk")
                val sourceFile = File(app.sourceDirs.first())
                FileInputStream(sourceFile).use { fis ->
                    FileOutputStream(outputFile).use { fos ->
                        fis.copyTo(fos)
                    }
                }
                Result.success(outputFile.absolutePath)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
