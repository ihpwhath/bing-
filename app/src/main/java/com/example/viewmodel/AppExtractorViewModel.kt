package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApkStorageExporter
import com.example.data.AppInfo
import com.example.data.AppRepository
import com.example.data.InstalledAppsPermissionState
import com.example.data.PreferencesManager
import com.example.diagnostics.BackgroundHealthChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class ExtractionProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val currentAppName: String,
    val succeeded: Int,
    val failed: Int,
) {
    val fraction: Float
        get() = if (totalCount <= 0) 0f else (currentIndex.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
}

class AppExtractorViewModel(application: Application) : AndroidViewModel(application) {

    @Immutable
    sealed class UiState {
        object Loading : UiState()

        @Immutable
        data class Success(
            val apps: List<AppInfo>,
            val totalLoadedCount: Int,
            val isScanningMore: Boolean = false,
        ) : UiState()

        @Immutable
        data class Error(val message: String) : UiState()
    }

    enum class AppFilter(val label: String) {
        ALL("全部应用"),
        USER("用户安装"),
        SYSTEM("系统预装"),
        SPLIT_ONLY("仅 Split (APKS)"),
    }

    enum class AppSort(val label: String) {
        NAME("按名称"),
        SIZE_DESC("按体积降序"),
        UPDATED_DESC("按更新时间"),
    }

    private val appContext: Context = application.applicationContext

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _currentFilter = MutableStateFlow(AppFilter.USER)
    val currentFilter: StateFlow<AppFilter> = _currentFilter.asStateFlow()

    private val _currentSort = MutableStateFlow(AppSort.NAME)
    val currentSort: StateFlow<AppSort> = _currentSort.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _extractionProgress = MutableStateFlow<ExtractionProgress?>(null)
    val extractionProgress: StateFlow<ExtractionProgress?> = _extractionProgress.asStateFlow()

    // Initialized asynchronously on IO thread to guarantee zero main-thread Binder IPC (ROI #3)
    private val _permissionState = MutableStateFlow(InstalledAppsPermissionState.NOT_REQUIRED)
    val permissionState: StateFlow<InstalledAppsPermissionState> = _permissionState.asStateFlow()

    private val _isAdvancedProtectionEnabled = MutableStateFlow(false)
    val isAdvancedProtectionEnabled: StateFlow<Boolean> = _isAdvancedProtectionEnabled.asStateFlow()

    private val _customExportUri = MutableStateFlow<String?>(null)
    val customExportUri: StateFlow<String?> = _customExportUri.asStateFlow()

    private val _selectedDetailCertSha256 = MutableStateFlow<String?>(null)
    val selectedDetailCertSha256: StateFlow<String?> = _selectedDetailCertSha256.asStateFlow()

    private val _shareIntentEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 1)
    val shareIntentEvents = _shareIntentEvents.asSharedFlow()

    private var allApps: List<AppInfo> = emptyList()
    private var scanComplete: Boolean = true
    private var totalPackageCount: Int = 0
    private var scanJob: Job? = null
    private var filterJob: Job? = null
    private var batchExtractJob: Job? = null
    private var shareJob: Job? = null
    private var certJob: Job? = null
    private var bannerClearJob: Job? = null

    /**
     * Checks dynamic HyperOS GET_INSTALLED_APPS permission off the main thread.
     * Returns whether caller should request runtime permission BEFORE starting the scan,
     * eliminating the double-scan race condition (ROI #5).
     */
    suspend fun checkInitialEnvironment(): InstalledAppsPermissionState = withContext(Dispatchers.IO) {
        val perm = AppRepository.checkInstalledAppsPermissionState(appContext)
        val aapm = BackgroundHealthChecker.isAdvancedProtectionEnabled(appContext)
        val customUri = PreferencesManager(appContext).customExportTreeUri
        _permissionState.value = perm
        _isAdvancedProtectionEnabled.value = aapm
        _customExportUri.value = customUri
        perm
    }

    fun refreshPermissionAndLoad() {
        viewModelScope.launch {
            checkInitialEnvironment()
            loadApps()
        }
    }

    fun loadApps() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            if (_uiState.value !is UiState.Success) {
                _uiState.value = UiState.Loading
            }
            AppRepository.scanInstalledAppsProgressive(appContext)
                .catch { err ->
                    _uiState.value = UiState.Error(err.localizedMessage ?: "扫描应用列表失败")
                }
                .collect { batch ->
                    allApps = batch.apps
                    scanComplete = batch.isComplete
                    totalPackageCount = batch.totalPackageCount
                    applyFilterAndSortImmediate()
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            delay(100L)
            applyFilterAndSortImmediate()
        }
    }

    fun updateFilter(filter: AppFilter) {
        _currentFilter.value = filter
        applyFilterAndSortImmediate()
    }

    fun updateSort(sort: AppSort) {
        _currentSort.value = sort
        applyFilterAndSortImmediate()
    }

    private fun applyFilterAndSortImmediate() {
        viewModelScope.launch {
            val query = _searchQuery.value.trim().lowercase()
            val filter = _currentFilter.value
            val sort = _currentSort.value
            val sourceSnapshot = allApps
            val stillScanning = !scanComplete
            val loadedCount = totalPackageCount

            val result = withContext(Dispatchers.Default) {
                val filtered = sourceSnapshot.filter { app ->
                    val matchesQuery = query.isEmpty() ||
                        app.name.lowercase().contains(query) ||
                        app.packageName.lowercase().contains(query)
                    val matchesFilter = when (filter) {
                        AppFilter.ALL -> true
                        AppFilter.USER -> !app.isSystemApp || app.isUpdatedSystemApp
                        AppFilter.SYSTEM -> app.isSystemApp
                        AppFilter.SPLIT_ONLY -> app.isSplit
                    }
                    matchesQuery && matchesFilter
                }
                when (sort) {
                    AppSort.NAME -> filtered.sortedBy { it.name.lowercase() }
                    AppSort.SIZE_DESC -> filtered.sortedByDescending { it.totalSizeBytes }
                    AppSort.UPDATED_DESC -> filtered.sortedByDescending { it.lastUpdateTime }
                }
            }
            _uiState.value = UiState.Success(
                apps = result,
                totalLoadedCount = loadedCount,
                isScanningMore = stillScanning,
            )
        }
    }

    fun extractAppsSerial(apps: List<AppInfo>) {
        if (apps.isEmpty()) return
        if (batchExtractJob?.isActive == true) {
            showBanner("已有提取任务正在进行，请稍候或先取消当前任务")
            return
        }

        val treeUri = _customExportUri.value
        batchExtractJob = viewModelScope.launch {
            var succeeded = 0
            var failed = 0
            var lastSuccessLocation = ""
            var lastFailureReason = ""

            try {
                apps.forEachIndexed { index, app ->
                    _extractionProgress.value = ExtractionProgress(
                        currentIndex = index + 1,
                        totalCount = apps.size,
                        currentAppName = app.name,
                        succeeded = succeeded,
                        failed = failed,
                    )
                    val res = ApkStorageExporter.extractApp(appContext, app, treeUri)
                    if (res.isSuccess) {
                        succeeded++
                        lastSuccessLocation = res.getOrThrow().locationLabel
                    } else {
                        failed++
                        lastFailureReason = res.exceptionOrNull()?.localizedMessage ?: "未知错误"
                    }
                }

                val summary = when {
                    apps.size == 1 && succeeded == 1 -> "提取完成：$lastSuccessLocation"
                    apps.size == 1 && failed == 1 -> "提取失败：$lastFailureReason"
                    failed == 0 -> "批量提取完成：共 $succeeded 款应用全部成功"
                    else -> "批量提取完成：成功 $succeeded 款，失败 $failed 款（最后错误：$lastFailureReason）"
                }
                showBanner(summary, durationMs = 5000L)
            } catch (_: CancellationException) {
                showBanner("已取消批量提取（已完成 $succeeded 款，中断文件已回滚清理）", durationMs = 4500L)
            } finally {
                _extractionProgress.value = null
            }
        }
    }

    fun cancelExtraction() {
        batchExtractJob?.cancel()
    }

    fun prepareShare(app: AppInfo) {
        shareJob?.cancel()
        shareJob = viewModelScope.launch {
            if (app.isSplit) {
                showBanner("正在单遍高速打包完整 APKS 以便分享：${app.name}…", durationMs = 15_000L)
            }
            val result = ApkStorageExporter.prepareShareIntent(appContext, app)
            if (result.isSuccess) {
                _statusBanner.value = null
                _shareIntentEvents.tryEmit(result.getOrThrow())
            } else {
                showBanner("分享准备失败：${result.exceptionOrNull()?.localizedMessage ?: "未知错误"}")
            }
        }
    }

    fun inspectCertSha256(packageName: String) {
        certJob?.cancel()
        _selectedDetailCertSha256.value = null
        certJob = viewModelScope.launch {
            _selectedDetailCertSha256.value = AppRepository.loadSigningCertSha256(appContext, packageName)
                ?: "无法读取签名指纹"
        }
    }

    fun setCustomExportTreeUri(uri: Uri?) {
        val value = uri?.toString()
        _customExportUri.value = value
        viewModelScope.launch(Dispatchers.IO) {
            PreferencesManager(appContext).customExportTreeUri = value
        }
        showBanner(if (value != null) "已切换至自定义导出目录" else "已恢复默认导出至 Download/寰宇星图/APK")
    }

    private fun showBanner(message: String, durationMs: Long = 4000L) {
        bannerClearJob?.cancel()
        _statusBanner.value = message
        bannerClearJob = viewModelScope.launch {
            delay(durationMs)
            if (_statusBanner.value == message) {
                _statusBanner.value = null
            }
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        batchExtractJob?.cancel()
        shareJob?.cancel()
        // Async cleanup off the main thread; icon cache is unified in Coil and managed by onTrimMemory
        cleanupScope.launch {
            ApkStorageExporter.cleanupExpiredSharedFiles(appContext)
        }
        super.onCleared()
    }

    companion object {
        private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
