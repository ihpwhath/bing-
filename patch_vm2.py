import re

with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "r") as f:
    content = f.read()

# Fix the duplicated block by just matching from 'fun performAutoChangeOnLaunch' to 'fun cancelAutoExit'
def replace_perform(match):
    return """    fun performAutoChangeOnLaunch(context: Context) {
        viewModelScope.launch {
            _uiState.value = WallpaperUiState.Loading
            val infoResult = repository.fetchBingImageInfo(context, prefs.resolutionMode)
            if (infoResult.isSuccess) {
                val bingImage = infoResult.getOrNull()!!
                val fileResult = repository.downloadImageToCache(context, bingImage.fullUrl)
                val bitmap = if (fileResult.isSuccess) repository.loadCachedBitmap(context) else null
                if (bitmap != null) {
                    val applied = repository.applyWallpaper(context, bitmap, prefs.wallpaperTarget)
                    if (applied) {
                        prefs.lastUpdateTimestamp = System.currentTimeMillis()
                        prefs.cachedTitle = bingImage.title
                        prefs.cachedCopyright = bingImage.copyright
                        prefs.cachedUrl = bingImage.fullUrl
                        _uiState.value = WallpaperUiState.Success(
                            bingImage = bingImage,
                            bitmap = bitmap,
                            statusMessage = "已自动完成更换"
                        )
                    }
                }
            }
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

"""

content = re.sub(r'fun performAutoChangeOnLaunch.*?fun cancelAutoExit', replace_perform + "    fun cancelAutoExit", content, flags=re.DOTALL)

with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "w") as f:
    f.write(content)
