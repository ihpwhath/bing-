package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BingImage
import com.example.data.BingWallpaperRepository
import com.example.data.PreferencesManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed class WallpaperUiState {
    object Loading : WallpaperUiState()
    data class Success(
        val bingImage: BingImage,
        val imageFile: java.io.File?,
        val isSettingWallpaper: Boolean = false,
        val statusMessage: String? = null
    ) : WallpaperUiState()
    data class Error(val message: String) : WallpaperUiState()
}

class WallpaperViewModel : ViewModel() {
    private val repository = BingWallpaperRepository()
    private lateinit var prefs: PreferencesManager

    private val _uiState = MutableStateFlow<WallpaperUiState>(WallpaperUiState.Loading)
    val uiState: StateFlow<WallpaperUiState> = _uiState.asStateFlow()

    private val _autoExitCountdown = MutableStateFlow<Int?>(null)
    val autoExitCountdown: StateFlow<Int?> = _autoExitCountdown.asStateFlow()

    private val _exitAppEvent = Channel<Unit>(Channel.CONFLATED)
    val exitAppEvent = _exitAppEvent.receiveAsFlow()

    private var autoExitJob: Job? = null
    
    private val _resolutionMode = MutableStateFlow(1)
    val resolutionMode: StateFlow<Int> = _resolutionMode.asStateFlow()
    

    private val _wallpaperTarget = MutableStateFlow(0)
    val wallpaperTarget: StateFlow<Int> = _wallpaperTarget.asStateFlow()
    
    private val _autoChangeOnLaunch = MutableStateFlow(false)
    val autoChangeOnLaunch: StateFlow<Boolean> = _autoChangeOnLaunch.asStateFlow()
    
    private val _cacheSize = MutableStateFlow("0 B")
    val cacheSize: StateFlow<String> = _cacheSize.asStateFlow()

    fun init(context: Context) {
        prefs = PreferencesManager(context)
        _resolutionMode.value = prefs.resolutionMode
        _wallpaperTarget.value = prefs.wallpaperTarget
        _autoChangeOnLaunch.value = prefs.autoChangeOnLaunch
        _cacheSize.value = repository.getCacheSizeString(context)
        
        if (prefs.autoChangeOnLaunch) {
            performAutoChangeOnLaunch(context)
        } else {
            loadBingWallpaper(context)
        }
    }

    fun loadBingWallpaper(context: Context) {
        viewModelScope.launch {
            _uiState.value = WallpaperUiState.Loading
            val infoResult = repository.fetchBingImageInfo(context, prefs.resolutionMode)
            if (infoResult.isSuccess) {
                val bingImage = infoResult.getOrNull()!!
                val fileResult = repository.downloadImageToCache(context, bingImage.fullUrl)
                val imageFile = fileResult.getOrNull()
                
                prefs.cachedTitle = bingImage.title
                prefs.cachedCopyright = bingImage.copyright
                prefs.cachedUrl = bingImage.fullUrl
                
                _uiState.value = WallpaperUiState.Success(bingImage = bingImage, imageFile = imageFile)
            } else {
                _uiState.value = WallpaperUiState.Error(infoResult.exceptionOrNull()?.localizedMessage ?: "Network Error")
            }
            _cacheSize.value = repository.getCacheSizeString(context)
        }
    }

    fun applyWallpaperNow(context: Context, onResult: (Boolean) -> Unit = {}) {
        cancelAutoExit()
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState is WallpaperUiState.Success && currentState.imageFile != null) {
                _uiState.update { 
                    (it as WallpaperUiState.Success).copy(isSettingWallpaper = true, statusMessage = "正在设置壁纸…") 
                }

                val success = repository.applyWallpaper(
                    context = context,
                    file = currentState.imageFile,
                    target = prefs.wallpaperTarget
                )

                if (success) {
                    prefs.lastUpdateTimestamp = System.currentTimeMillis()
                    _uiState.update { 
                        (it as WallpaperUiState.Success).copy(isSettingWallpaper = false, statusMessage = "设置成功") 
                    }
                    onResult(true)
                } else {
                    _uiState.update { 
                        (it as WallpaperUiState.Success).copy(isSettingWallpaper = false, statusMessage = "设置失败") 
                    }
                    onResult(false)
                }
            }
        }
    }

    fun performAutoChangeOnLaunch(context: Context) {
        viewModelScope.launch {
            _uiState.value = WallpaperUiState.Loading
            val infoResult = repository.fetchBingImageInfo(context, prefs.resolutionMode)
            if (infoResult.isSuccess) {
                val bingImage = infoResult.getOrNull()!!
                val fileResult = repository.downloadImageToCache(context, bingImage.fullUrl)
                val imageFile = fileResult.getOrNull()
                if (imageFile != null) {
                    val applied = repository.applyWallpaper(context, imageFile, prefs.wallpaperTarget)
                    if (applied) {
                        prefs.lastUpdateTimestamp = System.currentTimeMillis()
                        prefs.cachedTitle = bingImage.title
                        prefs.cachedCopyright = bingImage.copyright
                        prefs.cachedUrl = bingImage.fullUrl
                        _uiState.value = WallpaperUiState.Success(
                            bingImage = bingImage,
                            imageFile = imageFile,
                            statusMessage = "已自动完成更换"
                        )
                    }
                }
            }
            _cacheSize.value = repository.getCacheSizeString(context)
            // Start auto exit countdown (3 seconds) so user can cancel if desired
            autoExitJob?.cancel()
            autoExitJob = viewModelScope.launch {
                for (seconds in 3 downTo 1) {
                    _autoExitCountdown.value = seconds
                    delay(1000L)
                }
                _autoExitCountdown.value = null
                _exitAppEvent.trySend(Unit)
            }
        }
    }

    fun cancelAutoExit() {
        autoExitJob?.cancel()
        autoExitJob = null
        _autoExitCountdown.value = null
    }

    fun setAutoChangeOnLaunch(enabled: Boolean) {
        cancelAutoExit()
        prefs.autoChangeOnLaunch = enabled
        _autoChangeOnLaunch.value = enabled
    }


    fun setResolutionMode(context: Context, mode: Int) {
        cancelAutoExit()
        prefs.resolutionMode = mode
        _resolutionMode.value = mode
        loadBingWallpaper(context) // Reload with new resolution
    }

    fun setWallpaperTarget(target: Int) {
        cancelAutoExit()
        prefs.wallpaperTarget = target
        _wallpaperTarget.value = target
    }
}
