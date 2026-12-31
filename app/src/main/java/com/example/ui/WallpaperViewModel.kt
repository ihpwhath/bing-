package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.example.QuickApplyActivity
import com.example.R
import com.example.data.BingImage
import com.example.data.BingWallpaperRepository
import com.example.data.PreferencesManager
import com.example.diagnostics.BackgroundHealthChecker
import com.example.diagnostics.BackgroundHealthReport
import com.example.diagnostics.BackgroundHealthSummary
import com.example.diagnostics.PerfTracer
import com.example.tile.WallpaperTileService
import com.example.widget.WallpaperWidgetProvider
import com.example.worker.WallpaperScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
sealed class WallpaperUiState {
    object Loading : WallpaperUiState()

    @Immutable
    data class Success(
        val archive: List<BingImage>,
        val selectedIndex: Int,
        val imageFile: File?,
        val cachedFiles: Map<String, File> = emptyMap(),
        val palettes: Map<String, WallpaperPalette> = emptyMap(),
        val isDownloadingSelected: Boolean = false,
        val isSettingWallpaper: Boolean = false,
        val isSavingToGallery: Boolean = false,
        val statusMessage: String? = null,
    ) : WallpaperUiState() {
        val currentImage: BingImage get() = archive[selectedIndex.coerceIn(0, archive.lastIndex)]
        val currentPalette: WallpaperPalette get() = palettes[currentImage.stableId] ?: WallpaperPalette.Default
    }

    @Immutable
    data class Error(val message: String) : WallpaperUiState()
}

@Immutable
data class WallpaperSettingsState(
    val resolutionMode: Int = 0,
    val wallpaperTarget: Int = 0,
    val autoChangeOnLaunch: Boolean = false,
    val dailyAutoUpdateEnabled: Boolean = false,
    val dailyWifiOnly: Boolean = true,
    val dailyIntervalHours: Int = 24,
    val cacheSize: String = "…",
    val perfLoggingEnabled: Boolean = false,
    val hazeBlurEnabled: Boolean = true,
)

class WallpaperViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext

    private val _uiState = MutableStateFlow<WallpaperUiState>(WallpaperUiState.Loading)
    val uiState: StateFlow<WallpaperUiState> = _uiState.asStateFlow()

    private val _settings = MutableStateFlow(WallpaperSettingsState())
    val settings: StateFlow<WallpaperSettingsState> = _settings.asStateFlow()

    private val _healthSummary = MutableStateFlow<BackgroundHealthSummary?>(null)
    val healthSummary: StateFlow<BackgroundHealthSummary?> = _healthSummary.asStateFlow()

    private val _healthReport = MutableStateFlow<BackgroundHealthReport?>(null)
    val healthReport: StateFlow<BackgroundHealthReport?> = _healthReport.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var loadJob: Job? = null
    private var applyJob: Job? = null
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            val loadedSettings = withContext(Dispatchers.IO) {
                val prefs = PreferencesManager(appContext)
                WallpaperSettingsState(
                    resolutionMode = prefs.resolutionMode,
                    wallpaperTarget = prefs.wallpaperTarget,
                    autoChangeOnLaunch = prefs.autoChangeOnLaunch,
                    dailyAutoUpdateEnabled = prefs.dailyAutoUpdateEnabled,
                    dailyWifiOnly = prefs.dailyUpdateWifiOnly,
                    dailyIntervalHours = prefs.dailyUpdateIntervalHours,
                    cacheSize = BingWallpaperRepository.getCacheSizeString(appContext),
                    perfLoggingEnabled = prefs.perfLoggingEnabled,
                    hazeBlurEnabled = prefs.hazeBlurEnabled,
                )
            }
            _settings.value = loadedSettings
            loadArchive(forceRefreshImage = false)
            // Lightweight collapsed summary ONLY (zero WorkManager / Room SQLite init on cold start, E5)
            _healthSummary.value = BackgroundHealthChecker.inspectLightweightSummary(appContext)
        }
    }

    /**
     * Stale-While-Revalidate archive loading (ROI #4):
     * 1. Immediately renders cached feed & cached image from local disk (<80ms).
     * 2. If non-forced and local cache already holds today's Bing China date with valid image,
     *    skips cold-start network requests completely (0 bytes).
     * 3. Otherwise fetches fresh archive in background while keeping cached image visible.
     */
    fun loadArchive(forceRefreshImage: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val startMs = PerfTracer.nowMs()
            _isRefreshing.value = true
            val resMode = _settings.value.resolutionMode

            val snapshot = BingWallpaperRepository.loadCachedArchiveSnapshot(appContext, resMode)
            if (snapshot != null) {
                val diskMap = scanCachedFilesMap(snapshot.archive)
                val todayImg = snapshot.archive.first()
                val existingPalettes = (_uiState.value as? WallpaperUiState.Success)?.palettes.orEmpty()
                val initialPalettes = if (snapshot.todayFile != null && todayImg.stableId !in existingPalettes) {
                    existingPalettes + (todayImg.stableId to WallpaperAesthetics.extractPaletteFromFile(snapshot.todayFile))
                } else {
                    existingPalettes
                }
                _uiState.value = WallpaperUiState.Success(
                    archive = snapshot.archive,
                    selectedIndex = 0,
                    imageFile = snapshot.todayFile,
                    cachedFiles = diskMap,
                    palettes = initialPalettes,
                    isDownloadingSelected = snapshot.todayFile == null || forceRefreshImage,
                )
                extractRemainingPalettesAsync(diskMap)
                PerfTracer.record("wallpaper_cache_first_frame", startMs) {
                    "upToDate=${snapshot.isUpToDateForToday} hasFile=${snapshot.todayFile != null}"
                }

                // Same-day local cache hit: zero network requests on ordinary cold starts
                if (!forceRefreshImage && snapshot.isUpToDateForToday && snapshot.todayFile != null) {
                    _isRefreshing.value = false
                    refreshCacheSizeAsync()
                    return@launch
                }
            } else if (_uiState.value !is WallpaperUiState.Success) {
                _uiState.value = WallpaperUiState.Loading
            }

            val archiveResult = BingWallpaperRepository.fetchBingArchive(
                context = appContext,
                resolutionMode = resMode,
                count = 8,
                allowOfflineFallback = true,
            )
            if (archiveResult.isFailure) {
                if (_uiState.value !is WallpaperUiState.Success) {
                    _uiState.value = WallpaperUiState.Error(
                        archiveResult.exceptionOrNull()?.localizedMessage ?: "无法加载 Bing 壁纸，请检查网络"
                    )
                } else {
                    postStatus(archiveResult.exceptionOrNull()?.localizedMessage ?: "刷新失败，已保留本地缓存")
                }
                _isRefreshing.value = false
                refreshCacheSizeAsync()
                return@launch
            }

            val list = archiveResult.getOrThrow()
            val selectedImage = list.first()
            val diskMap = scanCachedFilesMap(list)
            val cached = diskMap[selectedImage.stableId]
            val existingPalettes = (_uiState.value as? WallpaperUiState.Success)?.palettes.orEmpty()
            _uiState.value = WallpaperUiState.Success(
                archive = list,
                selectedIndex = 0,
                imageFile = cached,
                cachedFiles = diskMap,
                palettes = existingPalettes,
                isDownloadingSelected = cached == null || forceRefreshImage,
            )
            if (cached != null) {
                ensurePaletteExtractedAsync(selectedImage.stableId, cached)
            }
            extractRemainingPalettesAsync(diskMap)

            val fileResult = BingWallpaperRepository.downloadImageToCache(
                context = appContext,
                image = selectedImage,
                forceRefresh = forceRefreshImage,
            )
            val downloadedFile = fileResult.getOrNull()
            val extractedPalette = if (downloadedFile != null) {
                WallpaperAesthetics.extractPaletteFromFile(downloadedFile)
            } else {
                null
            }
            _uiState.update { state ->
                if (state is WallpaperUiState.Success && state.selectedIndex == 0) {
                    val updatedMap = if (downloadedFile != null) {
                        state.cachedFiles + (selectedImage.stableId to downloadedFile)
                    } else {
                        state.cachedFiles
                    }
                    val updatedPalettes = if (extractedPalette != null) {
                        state.palettes + (selectedImage.stableId to extractedPalette)
                    } else {
                        state.palettes
                    }
                    state.copy(
                        imageFile = downloadedFile ?: state.imageFile,
                        cachedFiles = updatedMap,
                        palettes = updatedPalettes,
                        isDownloadingSelected = false,
                        statusMessage = if (downloadedFile == null) {
                            fileResult.exceptionOrNull()?.localizedMessage ?: "图片下载失败"
                        } else {
                            null
                        },
                    )
                } else {
                    state
                }
            }
            WallpaperWidgetProvider.updateAllWidgetsAsync(appContext)
            refreshCacheSizeAsync()
            _isRefreshing.value = false
        }
    }

    fun selectArchiveIndex(index: Int) {
        val current = _uiState.value as? WallpaperUiState.Success ?: return
        if (index !in current.archive.indices || index == current.selectedIndex) return

        loadJob?.cancel()
        val chosen = current.archive[index]

        loadJob = viewModelScope.launch {
            val cached = current.cachedFiles[chosen.stableId]?.takeIf { it.exists() }
                ?: withContext(Dispatchers.IO) {
                    BingWallpaperRepository.getCachedFileIfValid(appContext, chosen)
                }
            _uiState.update { state ->
                if (state is WallpaperUiState.Success) {
                    val updatedMap = if (cached != null) {
                        state.cachedFiles + (chosen.stableId to cached)
                    } else {
                        state.cachedFiles
                    }
                    state.copy(
                        selectedIndex = index,
                        imageFile = cached,
                        cachedFiles = updatedMap,
                        isDownloadingSelected = cached == null,
                        statusMessage = null,
                    )
                } else {
                    state
                }
            }
            if (cached != null) {
                ensurePaletteExtractedAsync(chosen.stableId, cached)
                return@launch
            }

            val fileResult = BingWallpaperRepository.downloadImageToCache(appContext, chosen, forceRefresh = false)
            val downloaded = fileResult.getOrNull()
            val extractedPalette = if (downloaded != null) {
                WallpaperAesthetics.extractPaletteFromFile(downloaded)
            } else {
                null
            }
            _uiState.update { state ->
                if (state is WallpaperUiState.Success && state.selectedIndex == index) {
                    val updatedMap = if (downloaded != null) {
                        state.cachedFiles + (chosen.stableId to downloaded)
                    } else {
                        state.cachedFiles
                    }
                    val updatedPalettes = if (extractedPalette != null) {
                        state.palettes + (chosen.stableId to extractedPalette)
                    } else {
                        state.palettes
                    }
                    state.copy(
                        imageFile = downloaded,
                        cachedFiles = updatedMap,
                        palettes = updatedPalettes,
                        isDownloadingSelected = false,
                        statusMessage = if (fileResult.isFailure) {
                            fileResult.exceptionOrNull()?.localizedMessage ?: "图片下载失败"
                        } else {
                            null
                        },
                    )
                } else {
                    state
                }
            }
            refreshCacheSizeAsync()
        }
    }

    fun applyWallpaperNow() {
        val current = _uiState.value as? WallpaperUiState.Success ?: return
        val file = current.imageFile ?: return

        applyJob?.cancel()
        applyJob = viewModelScope.launch {
            _uiState.update { state ->
                (state as? WallpaperUiState.Success)?.copy(
                    isSettingWallpaper = true,
                    statusMessage = "正在应用壁纸…",
                ) ?: state
            }

            val result = BingWallpaperRepository.applyWallpaper(
                context = appContext,
                file = file,
                target = _settings.value.wallpaperTarget,
                image = current.currentImage,
            )

            _uiState.update { state ->
                (state as? WallpaperUiState.Success)?.copy(
                    isSettingWallpaper = false,
                    statusMessage = result.summaryMessage,
                ) ?: state
            }

            WallpaperWidgetProvider.updateAllWidgetsAsync(appContext)
            if (_healthReport.value != null) {
                refreshFullHealthReport()
            }
        }
    }

    fun saveCurrentToGallery() {
        val current = _uiState.value as? WallpaperUiState.Success ?: return
        val file = current.imageFile ?: return

        viewModelScope.launch {
            _uiState.update { state ->
                (state as? WallpaperUiState.Success)?.copy(
                    isSavingToGallery = true,
                    statusMessage = "正在保存到系统相册…",
                ) ?: state
            }
            val result = BingWallpaperRepository.saveWallpaperToGallery(appContext, file, current.currentImage)
            _uiState.update { state ->
                (state as? WallpaperUiState.Success)?.copy(
                    isSavingToGallery = false,
                    statusMessage = if (result.isSuccess) {
                        "已保存至相册：${result.getOrNull()}"
                    } else {
                        "保存失败：${result.exceptionOrNull()?.localizedMessage ?: "未知错误"}"
                    },
                ) ?: state
            }
        }
    }

    fun setAutoChangeOnLaunch(enabled: Boolean) {
        _settings.update { it.copy(autoChangeOnLaunch = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            PreferencesManager(appContext).autoChangeOnLaunch = enabled
        }
    }

    fun setDailyAutoUpdate(enabled: Boolean) {
        val currentSettings = _settings.value
        _settings.update { it.copy(dailyAutoUpdateEnabled = enabled) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PreferencesManager(appContext).dailyAutoUpdateEnabled = enabled
                if (enabled) {
                    WallpaperScheduler.ensurePeriodicScheduled(
                        context = appContext,
                        intervalHours = currentSettings.dailyIntervalHours,
                        wifiOnly = currentSettings.dailyWifiOnly,
                    )
                } else {
                    WallpaperScheduler.cancelPeriodic(appContext)
                }
            }
            postStatus(
                if (enabled) "已启用每日后台自动更换（已对齐 00:15 CST 充电/Wi-Fi 窗口，零常驻）"
                else "已关闭每日后台自动更换"
            )
            _healthSummary.value = BackgroundHealthChecker.inspectLightweightSummary(appContext)
            if (_healthReport.value != null) {
                refreshFullHealthReport()
            }
        }
    }

    fun setDailyWifiOnly(wifiOnly: Boolean) {
        val currentSettings = _settings.value
        _settings.update { it.copy(dailyWifiOnly = wifiOnly) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PreferencesManager(appContext).dailyUpdateWifiOnly = wifiOnly
                if (currentSettings.dailyAutoUpdateEnabled) {
                    WallpaperScheduler.ensurePeriodicScheduled(
                        context = appContext,
                        intervalHours = currentSettings.dailyIntervalHours,
                        wifiOnly = wifiOnly,
                    )
                }
            }
            if (_healthReport.value != null) {
                refreshFullHealthReport()
            }
        }
    }

    fun setDailyIntervalHours(hours: Int) {
        val currentSettings = _settings.value
        _settings.update { it.copy(dailyIntervalHours = hours) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PreferencesManager(appContext).dailyUpdateIntervalHours = hours
                if (currentSettings.dailyAutoUpdateEnabled) {
                    WallpaperScheduler.ensurePeriodicScheduled(
                        context = appContext,
                        intervalHours = hours,
                        wifiOnly = currentSettings.dailyWifiOnly,
                    )
                }
            }
            if (_healthReport.value != null) {
                refreshFullHealthReport()
            }
        }
    }

    fun setResolutionMode(mode: Int) {
        if (_settings.value.resolutionMode == mode) return
        _settings.update { it.copy(resolutionMode = mode) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PreferencesManager(appContext).resolutionMode = mode
            }
            loadArchive(forceRefreshImage = false)
        }
    }

    fun setWallpaperTarget(target: Int) {
        _settings.update { it.copy(wallpaperTarget = target) }
        viewModelScope.launch(Dispatchers.IO) {
            PreferencesManager(appContext).wallpaperTarget = target
        }
    }

    fun setHazeBlurEnabled(enabled: Boolean) {
        _settings.update { it.copy(hazeBlurEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            PreferencesManager(appContext).hazeBlurEnabled = enabled
        }
    }

    fun setPerfLoggingEnabled(enabled: Boolean) {
        PerfTracer.enabled = enabled
        _settings.update { it.copy(perfLoggingEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            PreferencesManager(appContext).perfLoggingEnabled = enabled
        }
        postStatus(
            if (enabled) "已开启性能基准日志（使用 adb logcat -s HuanyuPerf 查看）"
            else "已关闭性能基准日志"
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    fun clearCache() {
        viewModelScope.launch {
            BingWallpaperRepository.clearCacheSuspend(appContext)
            withContext(Dispatchers.IO) {
                try {
                    Coil.imageLoader(appContext).diskCache?.clear()
                } catch (_: Throwable) {
                }
                try {
                    Coil.imageLoader(appContext).memoryCache?.clear()
                } catch (_: Throwable) {
                }
            }
            _uiState.update { state ->
                (state as? WallpaperUiState.Success)?.copy(
                    cachedFiles = emptyMap(),
                    palettes = emptyMap(),
                ) ?: state
            }
            refreshCacheSizeAsync()
            postStatus("壁纸缓存已清理")
        }
    }

    fun triggerBackgroundTestNow() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                WallpaperScheduler.enqueueImmediateApply(
                    context = appContext,
                    triggerSource = "manual_bg_test",
                    force = true,
                    wifiOnly = false,
                    expedited = true,
                )
            }
            postStatus("已提交加急后台 WorkManager 测试任务，稍后点击刷新查看日志")
            refreshFullHealthReport()
        }
    }

    /**
     * Triggered lazily ONLY when user expands the Diagnostics card or taps Refresh.
     */
    fun refreshFullHealthReport() {
        viewModelScope.launch {
            _healthSummary.value = BackgroundHealthChecker.inspectLightweightSummary(appContext)
            _healthReport.value = BackgroundHealthChecker.inspect(appContext)
        }
    }

    fun requestPinWidget(activityContext: Context) {
        val supported = WallpaperWidgetProvider.requestPinWidget(activityContext)
        postStatus(
            if (supported) {
                "已向桌面发起添加小部件请求（若未弹窗请从桌面小部件中心搜索「寰宇星图」）"
            } else {
                "请长按桌面空白处 → 小部件 → 搜索「安卓小部件 / 寰宇星图」手动添加"
            }
        )
    }

    fun requestAddQsTile(activityContext: Context) {
        WallpaperTileService.requestAddTile(activityContext) { msg ->
            postStatus(msg)
        }
    }

    fun requestPinQuickApplyShortcut(activityContext: Context) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(activityContext)) {
            postStatus("当前桌面不支持固定快捷方式，可长按应用图标使用快捷菜单")
            return
        }
        val intent = Intent(activityContext, QuickApplyActivity::class.java).apply {
            action = "com.aistudio.huanyuxingtu.action.QUICK_APPLY"
            putExtra(QuickApplyActivity.EXTRA_TRIGGER_SOURCE, "pinned_shortcut")
        }
        val shortcut = ShortcutInfoCompat.Builder(activityContext, "pinned_quick_apply_v5")
            .setShortLabel("一键换壁纸")
            .setLongLabel("寰宇星图 · 一键换今日壁纸")
            .setIcon(IconCompat.createWithResource(activityContext, R.drawable.ic_wallpaper))
            .setIntent(intent)
            .build()
        val ok = ShortcutManagerCompat.requestPinShortcut(activityContext, shortcut, null)
        postStatus(
            if (ok) "已发起创建桌面「一键换壁纸」快捷方式（澎湃 OS 请确认已允许桌面快捷方式权限）"
            else "创建桌面快捷方式被桌面拒绝"
        )
    }

    private fun refreshCacheSizeAsync() {
        viewModelScope.launch {
            val formatted = BingWallpaperRepository.getCacheSizeStringSuspend(appContext)
            _settings.update { it.copy(cacheSize = formatted) }
        }
    }

    private fun ensurePaletteExtractedAsync(stableId: String, file: File) {
        val current = _uiState.value as? WallpaperUiState.Success ?: return
        if (stableId in current.palettes) return
        viewModelScope.launch {
            val palette = WallpaperAesthetics.extractPaletteFromFile(file)
            _uiState.update { state ->
                if (state is WallpaperUiState.Success && stableId !in state.palettes) {
                    state.copy(palettes = state.palettes + (stableId to palette))
                } else {
                    state
                }
            }
        }
    }

    private fun extractRemainingPalettesAsync(diskMap: Map<String, File>) {
        if (diskMap.isEmpty()) return
        viewModelScope.launch {
            val existing = (_uiState.value as? WallpaperUiState.Success)?.palettes.orEmpty()
            val newlyExtracted = buildMap {
                for ((id, file) in diskMap) {
                    if (id !in existing) {
                        put(id, WallpaperAesthetics.extractPaletteFromFile(file))
                    }
                }
            }
            if (newlyExtracted.isNotEmpty()) {
                _uiState.update { state ->
                    if (state is WallpaperUiState.Success) {
                        state.copy(palettes = state.palettes + newlyExtracted)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private suspend fun scanCachedFilesMap(archive: List<BingImage>): Map<String, File> =
        withContext(Dispatchers.IO) {
            buildMap(archive.size) {
                for (item in archive) {
                    val f = BingWallpaperRepository.getCachedFileIfValid(appContext, item)
                    if (f != null) put(item.stableId, f)
                }
            }
        }

    private fun postStatus(message: String) {
        _uiState.update { state ->
            (state as? WallpaperUiState.Success)?.copy(statusMessage = message) ?: state
        }
    }
}
