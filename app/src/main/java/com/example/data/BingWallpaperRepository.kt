package com.example.data

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Display
import com.example.diagnostics.PerfTracer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

object BingWallpaperRepository {

    private const val ARCHIVE_DIR_NAME = "bing_wallpapers"
    private const val MAX_CACHE_BYTES = 10L * 1024L * 1024L // 10 MB rolling budget for up to 8 days
    private const val HOST_CN = "https://cn.bing.com"
    private const val HOST_GLOBAL = "https://www.bing.com"
    private val downloadMutex = Mutex()

    data class ScreenSize(
        val width: Int,
        val height: Int,
        val isTablet: Boolean = false,
        val smallestWidthDp: Int = 0,
    ) {
        val orientationTag: String get() = if (width >= height) "land" else "port"
        val formFactorKey: String get() = if (isTablet) "tablet" else "phone"
    }

    /** v2 applied key for the current device profile (see PreferencesManager). */
    fun appliedKeyFor(context: Context, endDate: String, resolutionMode: Int, target: Int): String {
        val screen = resolveScreenSize(context)
        val suffix = WallpaperMath.selectBingResolutionSuffix(
            resolutionMode, screen.width, screen.height, screen.isTablet,
        )
        return PreferencesManager.buildAppliedKey(
            endDate = endDate,
            resolutionMode = resolutionMode,
            target = target,
            formFactorKey = screen.formFactorKey,
            resolutionKey = WallpaperMath.resolutionKeyFromSuffix(suffix),
        )
    }

    data class CachedArchiveSnapshot(
        val archive: List<BingImage>,
        val todayFile: File?,
    ) {
        val isUpToDateForToday: Boolean
            get() {
                val topDate = archive.firstOrNull()?.endDate ?: return false
                return topDate >= todayCompactDate()
            }
    }

    fun resolveScreenSize(context: Context): ScreenSize {
        val profile = DeviceProfileResolver.resolve(context)
        return ScreenSize(
            width = profile.physicalWidthPx,
            height = profile.physicalHeightPx,
            isTablet = profile.isTablet,
            smallestWidthDp = profile.smallestWidthDp,
        )
    }

    private fun orderedHosts(prefs: PreferencesManager): List<String> {
        val remembered = prefs.preferredBingHost
        val defaultOrder = if (Locale.getDefault().language.equals("zh", ignoreCase = true)) {
            listOf(HOST_CN, HOST_GLOBAL)
        } else {
            listOf(HOST_GLOBAL, HOST_CN)
        }
        return if (remembered == HOST_CN || remembered == HOST_GLOBAL) {
            listOf(remembered) + defaultOrder.filterNot { it == remembered }
        } else {
            defaultOrder
        }
    }

    /**
     * Reads locally cached archive JSON + cached image file for instant Stale-While-Revalidate
     * rendering on cold start without touching the network.
     */
    suspend fun loadCachedArchiveSnapshot(
        context: Context,
        resolutionMode: Int,
    ): CachedArchiveSnapshot? = withContext(Dispatchers.IO) {
        val startMs = PerfTracer.nowMs()
        val appContext = context.applicationContext
        val prefs = PreferencesManager(appContext)
        val cachedJson = prefs.cachedFeedJson ?: return@withContext null
        val host = orderedHosts(prefs).first()
        val screen = resolveScreenSize(appContext)
        val archive = runCatching {
            parseArchiveJson(cachedJson, host, resolutionMode, screen)
        }.getOrNull()
        if (archive.isNullOrEmpty()) return@withContext null
        val todayFile = getCachedFileIfValid(appContext, archive.first())
        PerfTracer.record("wallpaper_cache_snapshot", startMs) {
            "count=${archive.size} hasFile=${todayFile != null} topDate=${archive.first().endDate}"
        }
        CachedArchiveSnapshot(archive = archive, todayFile = todayFile)
    }

    /**
     * Fetches the Bing archive. Set [allowOfflineFallback] = false for background updates
     * so stale cached JSON NEVER masquerades as a successful fresh fetch and suppresses retries.
     */
    suspend fun fetchBingArchive(
        context: Context,
        resolutionMode: Int,
        count: Int = 8,
        allowOfflineFallback: Boolean = true,
    ): Result<List<BingImage>> = withContext(Dispatchers.IO) {
        val startMs = PerfTracer.nowMs()
        val appContext = context.applicationContext
        HttpClientProvider.initCacheDir(appContext)
        val prefs = PreferencesManager(appContext)
        val screen = resolveScreenSize(appContext)
        val hosts = orderedHosts(prefs)
        var lastError: Throwable? = null

        for (host in hosts) {
            val apiUrl = "$host/HPImageArchive.aspx?format=js&idx=0&n=$count&mkt=zh-CN"
            val result = runCatching {
                val request = Request.Builder()
                    .url(apiUrl)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                HttpClientProvider.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code} from $host")
                    }
                    val body = response.body?.string() ?: throw IOException("Empty Bing response")
                    val parsed = parseArchiveJson(body, host, resolutionMode, screen)
                    if (parsed.isEmpty()) throw IOException("Bing 返回列表为空")
                    prefs.cachedFeedJson = body
                    if (prefs.preferredBingHost != host) {
                        prefs.preferredBingHost = host
                    }
                    PerfTracer.record("wallpaper_archive_network", startMs) {
                        "host=$host count=${parsed.size} cached=${response.cacheResponse != null}"
                    }
                    parsed
                }
            }
            if (result.isSuccess) return@withContext result
            lastError = result.exceptionOrNull()
        }

        if (allowOfflineFallback) {
            val cachedJson = prefs.cachedFeedJson
            if (!cachedJson.isNullOrBlank()) {
                val fallback = runCatching {
                    parseArchiveJson(cachedJson, hosts.first(), resolutionMode, screen)
                }.getOrNull()
                if (!fallback.isNullOrEmpty()) {
                    PerfTracer.record("wallpaper_archive_offline_fallback", startMs) {
                        "count=${fallback.size}"
                    }
                    return@withContext Result.success(fallback)
                }
            }
        }

        Result.failure(lastError ?: IOException("无法连接 Bing 服务器"))
    }

    fun parseArchiveJson(
        rawJson: String,
        host: String,
        resolutionMode: Int,
        screen: ScreenSize,
    ): List<BingImage> {
        val jsonObject = JSONObject(rawJson)
        val imagesArray = jsonObject.optJSONArray("images") ?: return emptyList()
        val suffix = WallpaperMath.selectBingResolutionSuffix(resolutionMode, screen.width, screen.height, screen.isTablet)

        return buildList(imagesArray.length()) {
            for (i in 0 until imagesArray.length()) {
                val obj = imagesArray.getJSONObject(i)
                val urlBase = obj.optString("urlbase", "")
                if (urlBase.isBlank()) continue
                val relativeUrl = obj.optString("url", "")
                val fullUrl = "$host${urlBase}_$suffix"
                val fallbackUrl = if (relativeUrl.startsWith("http")) relativeUrl else "$host$relativeUrl"
                add(
                    BingImage(
                        urlBase = urlBase,
                        relativeUrl = relativeUrl,
                        fullUrl = fullUrl,
                        fallbackUrl = fallbackUrl,
                        title = obj.optString("title", "今日壁纸").ifBlank { "今日壁纸" },
                        copyright = obj.optString("copyright", ""),
                        copyrightLink = obj.optString("copyrightlink", ""),
                        startDate = obj.optString("startdate", ""),
                        endDate = obj.optString("enddate", todayCompactDate()),
                        resolutionMode = resolutionMode,
                    )
                )
            }
        }
    }

    fun getWallpaperCacheDir(context: Context): File {
        val dir = File(context.applicationContext.cacheDir, ARCHIVE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getCachedFileIfValid(context: Context, image: BingImage): File? {
        val screen = resolveScreenSize(context)
        val target = buildCacheFile(context, image, screen)
        return if (readImageDimensions(target) != null) target else null
    }

    private fun buildCacheFile(context: Context, image: BingImage, screen: ScreenSize): File {
        val safeDate = WallpaperMath.sanitizeFileComponent(image.endDate.ifBlank { todayCompactDate() }, 16)
        val suffix = WallpaperMath.selectBingResolutionSuffix(
            image.resolutionMode, screen.width, screen.height, screen.isTablet,
        )
        val resKey = WallpaperMath.resolutionKeyFromSuffix(suffix)
        // Tablets share one rotation-safe file; phones keep orientation split.
        val layoutTag = if (screen.isTablet) "rot" else screen.orientationTag
        val fileName = "bing_${safeDate}_m${image.resolutionMode}_${screen.formFactorKey}_${resKey}_${layoutTag}.jpg"
        return File(getWallpaperCacheDir(context), fileName)
    }

    suspend fun downloadImageToCache(
        context: Context,
        image: BingImage,
        forceRefresh: Boolean = false,
    ): Result<File> = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            val startMs = PerfTracer.nowMs()
            val appContext = context.applicationContext
            HttpClientProvider.initCacheDir(appContext)
            val screen = resolveScreenSize(appContext)
            val targetFile = buildCacheFile(appContext, image, screen)

            if (!forceRefresh && readImageDimensions(targetFile) != null) {
                PerfTracer.record("wallpaper_download_cache_hit", startMs) { "file=${targetFile.name}" }
                return@withLock Result.success(targetFile)
            }

            val candidateUrls = listOf(image.fullUrl, image.fallbackUrl).distinct().filter { it.isNotBlank() }
            var lastError: Throwable? = null

            for (candidateUrl in candidateUrls) {
                val rawTemp = File(getWallpaperCacheDir(appContext), "${targetFile.name}.download.tmp")
                val finalTemp = File(getWallpaperCacheDir(appContext), "${targetFile.name}.final.tmp")
                val attempt = runCatching {
                    val request = Request.Builder().url(candidateUrl).get().build()
                    HttpClientProvider.client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("图片下载失败 HTTP ${response.code}")
                        }
                        val body = response.body ?: throw IOException("空图片响应")
                        body.byteStream().use { input ->
                            FileOutputStream(rawTemp).use { output ->
                                input.copyTo(output, bufferSize = 64 * 1024)
                            }
                        }
                    }

                    // Single header decode pass reused directly by cropUhdWithRegionDecoder (E7)
                    val dims = readImageDimensions(rawTemp)
                        ?: throw IOException("下载的图片数据损坏或格式无效")

                    if (candidateUrl.endsWith("UHD.jpg", ignoreCase = true) && !screen.isTablet) {
                        cropUhdWithRegionDecoder(rawTemp, finalTemp, dims.first, dims.second, screen)
                        rawTemp.delete()
                        if (!finalTemp.exists() || finalTemp.length() < 1024L) {
                            throw IOException("裁剪后的图片校验失败")
                        }
                    } else {
                        if (finalTemp.exists()) finalTemp.delete()
                        if (!rawTemp.renameTo(finalTemp)) {
                            rawTemp.copyTo(finalTemp, overwrite = true)
                            rawTemp.delete()
                        }
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!finalTemp.renameTo(targetFile)) {
                        finalTemp.copyTo(targetFile, overwrite = true)
                        finalTemp.delete()
                    }

                    PreferencesManager(appContext).apply {
                        cachedTitle = image.title
                        cachedCopyright = image.copyright
                        lastCachedImagePath = targetFile.absolutePath
                    }
                    pruneCacheIfNeeded(appContext, keepFile = targetFile)
                    PerfTracer.record("wallpaper_download", startMs) {
                        "bytes=${targetFile.length()} uhd=${candidateUrl.endsWith("UHD.jpg", true)}"
                    }
                    targetFile
                }

                rawTemp.delete()
                finalTemp.delete()

                if (attempt.isSuccess) {
                    return@withLock attempt
                }
                lastError = attempt.exceptionOrNull()
            }

            Result.failure(lastError ?: IOException("壁纸下载失败"))
        }
    }

    /**
     * Memory-safe regional decode for 4K UHD images:
     * reuses already-decoded bounds to decode ONLY the center crop region at screen-matched
     * power-of-two sample size, keeping peak heap well below 10 MB (Android 17 compliant).
     */
    private fun cropUhdWithRegionDecoder(
        sourceFile: File,
        outputFile: File,
        srcW: Int,
        srcH: Int,
        screen: ScreenSize,
    ) {
        if (srcW <= 0 || srcH <= 0) {
            sourceFile.copyTo(outputFile, overwrite = true)
            return
        }

        val crop = WallpaperMath.computeCenterCropRect(srcW, srcH, screen.width, screen.height)
        val sampleSize = WallpaperMath.computePowerOfTwoSampleSize(
            regionWidth = crop.width,
            regionHeight = crop.height,
            maxWidth = screen.width,
            maxHeight = screen.height,
        )

        val decoder = FileInputStream(sourceFile).use { fis ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(fis)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(fis, false)
            }
        } ?: run {
            sourceFile.copyTo(outputFile, overwrite = true)
            return
        }

        try {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val cropped = decoder.decodeRegion(
                Rect(crop.left, crop.top, crop.right, crop.bottom),
                decodeOpts,
            )
            if (cropped != null) {
                try {
                    FileOutputStream(outputFile).use { out ->
                        cropped.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                } finally {
                    cropped.recycle()
                }
            } else {
                sourceFile.copyTo(outputFile, overwrite = true)
            }
        } finally {
            decoder.recycle()
        }
    }

    private fun readImageDimensions(file: File): Pair<Int, Int>? {
        if (!file.exists() || file.length() < 1024L) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) {
            opts.outWidth to opts.outHeight
        } else {
            null
        }
    }

    private fun pruneCacheIfNeeded(context: Context, keepFile: File) {
        val files = getWallpaperCacheDir(context)
            .listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedByDescending { it.lastModified() }
            ?: return

        var totalBytes = 0L
        for (file in files) {
            if (file.absolutePath == keepFile.absolutePath) {
                totalBytes += file.length()
                continue
            }
            if (totalBytes + file.length() > MAX_CACHE_BYTES) {
                file.delete()
            } else {
                totalBytes += file.length()
            }
        }
    }

    suspend fun applyWallpaper(
        context: Context,
        file: File,
        target: Int,
        image: BingImage? = null,
    ): WallpaperApplyResult = withContext(Dispatchers.IO) {
        val startMs = PerfTracer.nowMs()
        val appContext = context.applicationContext
        val wm = WallpaperManager.getInstance(appContext)
        if (!wm.isWallpaperSupported) {
            return@withContext WallpaperApplyResult(
                success = false,
                homeApplied = false,
                lockApplied = false,
                permanentFailure = true,
                summaryMessage = "当前设备不支持设置壁纸",
                image = image,
                imageFile = file,
            )
        }
        if (!wm.isSetWallpaperAllowed) {
            return@withContext WallpaperApplyResult(
                success = false,
                homeApplied = false,
                lockApplied = false,
                permanentFailure = true,
                summaryMessage = "系统策略禁止当前应用更改壁纸",
                image = image,
                imageFile = file,
            )
        }
        if (readImageDimensions(file) == null) {
            return@withContext WallpaperApplyResult(
                success = false,
                homeApplied = false,
                lockApplied = false,
                summaryMessage = "壁纸文件无效，请重新刷新",
                image = image,
                imageFile = file,
            )
        }

        val setHome = target == 0 || target == 1
        val setLock = target == 0 || target == 2
        var homeOk = !setHome
        var lockOk = !setLock
        var lastErr: String? = null

        if (setHome && setLock) {
            // Single atomic FLAG_SYSTEM | FLAG_LOCK call halves WallpaperManagerService work (E8)
            val prevHomeId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
            val prevLockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(-1)
            val combinedResult = runCatching {
                file.inputStream().use { stream ->
                    wm.setStream(stream, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                }
            }
            if (combinedResult.isSuccess) {
                val returnedId = combinedResult.getOrDefault(0)
                val newHomeId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(returnedId)
                val newLockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(returnedId)
                homeOk = returnedId > 0 || (newHomeId > 0 && newHomeId != prevHomeId)
                // Some OEM ROMs (e.g., HyperOS with Lockscreen Magazine) may silently ignore lock updates
                lockOk = returnedId > 0 && (newLockId != prevLockId || newLockId == newHomeId || prevLockId <= 0)
                if (!homeOk && !lockOk) {
                    lastErr = "WallpaperManager.setStream 返回 0"
                }
            } else {
                // Fallback to separate home-only call if combined flag is rejected by OEM ROM
                lastErr = combinedResult.exceptionOrNull()?.localizedMessage
                runCatching {
                    file.inputStream().use { stream ->
                        wm.setStream(stream, null, true, WallpaperManager.FLAG_SYSTEM)
                    }
                }.onSuccess { id ->
                    homeOk = id > 0
                    if (!homeOk) lastErr = "桌面壁纸设置返回 0"
                }.onFailure {
                    homeOk = false
                    lastErr = it.localizedMessage ?: "桌面壁纸设置失败"
                }
                lockOk = false
            }
        } else if (setHome) {
            runCatching {
                file.inputStream().use { stream ->
                    wm.setStream(stream, null, true, WallpaperManager.FLAG_SYSTEM)
                }
            }.onSuccess { id ->
                homeOk = id > 0
                if (!homeOk) lastErr = "桌面壁纸设置返回 0"
            }.onFailure { lastErr = it.localizedMessage ?: "桌面壁纸设置失败" }
        } else if (setLock) {
            val prevLockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(-1)
            runCatching {
                file.inputStream().use { stream ->
                    wm.setStream(stream, null, true, WallpaperManager.FLAG_LOCK)
                }
            }.onSuccess { id ->
                val newLockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(id)
                lockOk = id > 0 && (newLockId != prevLockId || prevLockId <= 0)
                if (!lockOk) lastErr = "锁屏壁纸未生效（如使用澎湃 OS 请检查是否开启锁屏画报）"
            }.onFailure { lastErr = it.localizedMessage ?: "锁屏壁纸设置失败" }
        }

        val overallSuccess = homeOk && lockOk
        val partialSuccess = !overallSuccess && ((setHome && homeOk) || (setLock && lockOk))
        val summary = when {
            overallSuccess && target == 0 -> "桌面与锁屏壁纸已更新"
            overallSuccess && target == 1 -> "桌面壁纸已更新"
            overallSuccess && target == 2 -> "锁屏壁纸已更新"
            setHome && homeOk && setLock && !lockOk -> "桌面已更新，但锁屏设置受限（澎湃 OS 请检查是否开启锁屏画报）"
            setLock && lockOk && setHome && !homeOk -> "锁屏已更新，但桌面设置失败：${lastErr ?: "未知错误"}"
            else -> "壁纸设置失败：${lastErr ?: "未知错误"}"
        }

        if (overallSuccess || partialSuccess) {
            val prefs = PreferencesManager(appContext)
            prefs.lastUpdateTimestamp = System.currentTimeMillis()
            if (image != null) {
                prefs.lastAppliedDate = image.endDate
                prefs.lastAppliedKey = appliedKeyFor(appContext, image.endDate, image.resolutionMode, target)
            }
        }

        PerfTracer.record("wallpaper_apply", startMs) {
            "target=$target ok=$overallSuccess partial=$partialSuccess"
        }

        WallpaperApplyResult(
            success = overallSuccess,
            homeApplied = setHome && homeOk,
            lockApplied = setLock && lockOk,
            partialSuccess = partialSuccess,
            summaryMessage = summary,
            image = image,
            imageFile = file,
        )
    }

    /**
     * Fast local check before hitting the network (zero sockets, <1ms).
     */
    suspend fun isTodayAlreadyAppliedLocally(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = PreferencesManager(appContext)
        val expectedKey = appliedKeyFor(appContext, todayCompactDate(), prefs.resolutionMode, prefs.wallpaperTarget)
        if (prefs.lastAppliedKey != expectedKey) return@withContext false
        val cachedPath = prefs.lastCachedImagePath ?: return@withContext false
        val cachedFile = File(cachedPath)
        cachedFile.exists() && cachedFile.length() >= 1024L
    }

    /**
     * Unified idempotent entry point shared by DailyWallpaperWorker, WallpaperTileService,
     * WallpaperWidgetProvider, QuickApplyActivity, and MainActivity auto-change-on-launch.
     */
    suspend fun fetchAndApplyToday(
        context: Context,
        triggerSource: String,
        force: Boolean = false,
    ): WallpaperApplyResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val perfStart = PerfTracer.nowMs()
        val appContext = context.applicationContext
        val prefs = PreferencesManager(appContext)
        val resMode = prefs.resolutionMode
        val target = prefs.wallpaperTarget
        val todayCst = todayCompactDate()
        val expectedTodayKey = appliedKeyFor(appContext, todayCst, resMode, target)

        // Early local CST idempotency gate BEFORE any network call (E6 / ROI #1)
        if (!force && prefs.lastAppliedKey == expectedTodayKey) {
            val cachedPath = prefs.lastCachedImagePath
            val cachedFile = cachedPath?.let { File(it) }?.takeIf { it.exists() && it.length() >= 1024L }
            if (cachedFile != null) {
                val title = prefs.cachedTitle?.ifBlank { "今日壁纸" } ?: "今日壁纸"
                val msg = "今日壁纸已应用（$title），无需重复更换"
                val duration = System.currentTimeMillis() - startMs
                prefs.appendWorkerLog(
                    WorkerRunLog(
                        timestampMillis = System.currentTimeMillis(),
                        triggerSource = triggerSource,
                        success = true,
                        skipped = true,
                        durationMs = duration,
                        message = msg,
                    )
                )
                PerfTracer.record("bg_idempotent_short_circuit", perfStart) {
                    "src=$triggerSource key=$expectedTodayKey"
                }
                return@withContext WallpaperApplyResult(
                    success = true,
                    homeApplied = target == 0 || target == 1,
                    lockApplied = target == 0 || target == 2,
                    skippedAlreadyApplied = true,
                    summaryMessage = msg,
                    imageFile = cachedFile,
                )
            }
        }

        // Background updates MUST NOT silently fall back to yesterday's cachedFeedJson (ROI #1)
        val archiveResult = fetchBingArchive(
            context = appContext,
            resolutionMode = resMode,
            count = 8,
            allowOfflineFallback = false,
        )
        if (archiveResult.isFailure) {
            val msg = "拉取壁纸信息失败：${archiveResult.exceptionOrNull()?.localizedMessage ?: "网络异常"}"
            prefs.appendWorkerLog(
                WorkerRunLog(
                    timestampMillis = System.currentTimeMillis(),
                    triggerSource = triggerSource,
                    success = false,
                    skipped = false,
                    durationMs = System.currentTimeMillis() - startMs,
                    message = msg,
                )
            )
            return@withContext WallpaperApplyResult(
                success = false,
                homeApplied = false,
                lockApplied = false,
                summaryMessage = msg,
            )
        }

        val todayImage = archiveResult.getOrThrow().first()
        val expectedKey = appliedKeyFor(appContext, todayImage.endDate, resMode, target)
        val existingFile = getCachedFileIfValid(appContext, todayImage)

        if (!force && prefs.lastAppliedKey == expectedKey && existingFile != null) {
            val msg = "今日壁纸已应用（${todayImage.title}），无需重复更换"
            prefs.appendWorkerLog(
                WorkerRunLog(
                    timestampMillis = System.currentTimeMillis(),
                    triggerSource = triggerSource,
                    success = true,
                    skipped = true,
                    durationMs = System.currentTimeMillis() - startMs,
                    message = msg,
                )
            )
            return@withContext WallpaperApplyResult(
                success = true,
                homeApplied = target == 0 || target == 1,
                lockApplied = target == 0 || target == 2,
                skippedAlreadyApplied = true,
                summaryMessage = msg,
                image = todayImage,
                imageFile = existingFile,
            )
        }

        val downloadResult = downloadImageToCache(appContext, todayImage, forceRefresh = false)
        val file = downloadResult.getOrNull()
        if (file == null) {
            val msg = "下载壁纸失败：${downloadResult.exceptionOrNull()?.localizedMessage ?: "网络异常"}"
            prefs.appendWorkerLog(
                WorkerRunLog(
                    timestampMillis = System.currentTimeMillis(),
                    triggerSource = triggerSource,
                    success = false,
                    skipped = false,
                    durationMs = System.currentTimeMillis() - startMs,
                    message = msg,
                )
            )
            return@withContext WallpaperApplyResult(
                success = false,
                homeApplied = false,
                lockApplied = false,
                summaryMessage = msg,
                image = todayImage,
            )
        }

        val applyResult = applyWallpaper(appContext, file, target, todayImage)
        prefs.appendWorkerLog(
            WorkerRunLog(
                timestampMillis = System.currentTimeMillis(),
                triggerSource = triggerSource,
                success = applyResult.success || applyResult.partialSuccess,
                skipped = false,
                durationMs = System.currentTimeMillis() - startMs,
                message = "${todayImage.title} · ${applyResult.summaryMessage}",
            )
        )
        PerfTracer.record("bg_fetch_apply_total", perfStart) {
            "src=$triggerSource ok=${applyResult.success} partial=${applyResult.partialSuccess}"
        }
        applyResult
    }

    suspend fun saveWallpaperToGallery(
        context: Context,
        file: File,
        image: BingImage,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            if (readImageDimensions(file) == null) throw IOException("壁纸文件不可用")
            val safeTitle = WallpaperMath.sanitizeFileComponent(image.title, 32)
            val fileName = "Huanyu_${image.endDate}_${safeTitle}.jpg"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/寰宇星图")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("无法在系统相册创建文件")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                    } ?: throw IOException("无法打开相册输出流")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Throwable) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                "Pictures/寰宇星图/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val picturesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "寰宇星图",
                )
                if (!picturesDir.exists() && !picturesDir.mkdirs()) {
                    throw IOException("无法创建相册目录（请确认存储权限）")
                }
                val dest = File(picturesDir, fileName)
                file.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(appContext, arrayOf(dest.absolutePath), arrayOf("image/jpeg"), null)
                dest.absolutePath
            }
        }
    }

    suspend fun getCacheSizeStringSuspend(context: Context): String = withContext(Dispatchers.IO) {
        getCacheSizeString(context)
    }

    fun getCacheSizeString(context: Context): String {
        val dir = getWallpaperCacheDir(context)
        val bytes = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        return formatBytes(bytes)
    }

    suspend fun clearCacheSuspend(context: Context) = withContext(Dispatchers.IO) {
        getWallpaperCacheDir(context).listFiles()?.forEach { it.delete() }
        val prefs = PreferencesManager(context)
        prefs.lastCachedImagePath = null
        prefs.cachedFeedJson = null
        prefs.lastWidgetFingerprint = null
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    /**
     * Returns today's compact date in Bing China timezone (Asia/Shanghai, UTC+8).
     */
    fun todayCompactDate(): String = WallpaperMath.compactBingChinaDate()
}
