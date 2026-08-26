package com.example.data

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class BingWallpaperRepository {
    suspend fun fetchBingImageInfo(context: Context, resolutionMode: Int): Result<BingImage> = withContext(Dispatchers.IO) {
        try {
            val url = URL("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=zh-CN")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val jsonObject = JSONObject(response)
                val imagesArray = jsonObject.getJSONArray("images")
                if (imagesArray.length() > 0) {
                    val imageObj = imagesArray.getJSONObject(0)
                    val baseUri = imageObj.getString("urlbase")
                    val title = imageObj.optString("title", "")
                    val copyright = imageObj.optString("copyright", "")
                    
                    val resString = if (resolutionMode == 0) "1080x1920.jpg" else "UHD.jpg"
                    val fullUrl = "https://www.bing.com${baseUri}_$resString"
                    
                    Result.success(BingImage(url = baseUri, fullUrl = fullUrl, title = title, copyright = copyright, copyrightLink = "", startDate = ""))
                } else {
                    Result.failure(Exception("No image found in response"))
                }
            } else {
                Result.failure(Exception("HTTP Error ${connection.responseCode}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadImageToCache(context: Context, imageUrl: String): Result<File> = withContext(Dispatchers.IO) {
        try {
            val url = URL(imageUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 10000
            
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val file = File(context.cacheDir, "bing_wallpaper.jpg")
                connection.inputStream.use { input ->
                    FileOutputStream(file).use { output ->
                        input.copyTo(output)
                    }
                }
                
                // Crop to vertical high-def with memory optimization
                if (imageUrl.endsWith("UHD.jpg")) {
                    try {
                        val options = BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
                        if (bitmap != null) {
                            val metrics = context.resources.displayMetrics
                            val screenWidth = Math.min(metrics.widthPixels, metrics.heightPixels)
                            val screenHeight = Math.max(metrics.widthPixels, metrics.heightPixels)
                            
                            val targetRatio = screenWidth.toFloat() / screenHeight.toFloat()
                            val sourceRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
                            
                            var cropWidth = bitmap.width
                            var cropHeight = bitmap.height
                            
                            if (sourceRatio > targetRatio) {
                                cropWidth = (bitmap.height * targetRatio).toInt()
                            } else {
                                cropHeight = (bitmap.width / targetRatio).toInt()
                            }
                            
                            val x = (bitmap.width - cropWidth) / 2
                            val y = (bitmap.height - cropHeight) / 2
                            
                            val croppedBitmap = Bitmap.createBitmap(bitmap, x, y, cropWidth, cropHeight)
                            FileOutputStream(file).use { out ->
                                croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                            }
                            bitmap.recycle()
                            croppedBitmap.recycle()
                            System.gc()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                
                Result.success(file)
            } else {
                Result.failure(Exception("HTTP Error ${connection.responseCode}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun loadCachedBitmap(context: Context): Bitmap? {
        val file = File(context.cacheDir, "bing_wallpaper.jpg")
        return if (file.exists()) {
            BitmapFactory.decodeFile(file.absolutePath)
        } else {
            null
        }
    }

    fun getCacheSizeString(context: Context): String {
        val file = File(context.cacheDir, "bing_wallpaper.jpg")
        if (!file.exists()) return "0 B"
        val kb = file.length() / 1024.0
        return if (kb > 1024) {
            String.format("%.2f MB", kb / 1024.0)
        } else {
            String.format("%.2f KB", kb)
        }
    }

    fun clearCache(context: Context) {
        val file = File(context.cacheDir, "bing_wallpaper.jpg")
        if (file.exists()) {
            file.delete()
        }
    }

    suspend fun applyWallpaper(context: Context, file: File, target: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val wallpaperManager = WallpaperManager.getInstance(context)
            val flag = when (target) {
                1 -> WallpaperManager.FLAG_SYSTEM
                2 -> WallpaperManager.FLAG_LOCK
                else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
            }
            file.inputStream().use {
                wallpaperManager.setStream(it, null, true, flag)
            }
            System.gc()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
