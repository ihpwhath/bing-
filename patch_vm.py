import re
with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "r") as f:
    content = f.read()

# Replace WallpaperUiState
old_state = """    data class Success(
        val bingImage: BingImage,
        val bitmap: Bitmap?,
        val isSettingWallpaper: Boolean = false,
        val statusMessage: String? = null
    ) : WallpaperUiState()"""

new_state = """    data class Success(
        val bingImage: BingImage,
        val imageFile: java.io.File?,
        val isSettingWallpaper: Boolean = false,
        val statusMessage: String? = null
    ) : WallpaperUiState()"""
content = content.replace(old_state, new_state)

# Replace loadBingWallpaper
old_load = """                val bitmap = if (fileResult.isSuccess) repository.loadCachedBitmap(context) else null
                
                prefs.cachedTitle = bingImage.title
                prefs.cachedCopyright = bingImage.copyright
                prefs.cachedUrl = bingImage.fullUrl
                
                _uiState.value = WallpaperUiState.Success(bingImage = bingImage, bitmap = bitmap)"""

new_load = """                val imageFile = fileResult.getOrNull()
                
                prefs.cachedTitle = bingImage.title
                prefs.cachedCopyright = bingImage.copyright
                prefs.cachedUrl = bingImage.fullUrl
                
                _uiState.value = WallpaperUiState.Success(bingImage = bingImage, imageFile = imageFile)"""
content = content.replace(old_load, new_load)

# Replace applyWallpaperNow
old_apply = """            val currentState = _uiState.value
            if (currentState is WallpaperUiState.Success && currentState.bitmap != null) {
                _uiState.update { 
                    (it as WallpaperUiState.Success).copy(isSettingWallpaper = true, statusMessage = "正在设置壁纸…") 
                }

                val success = repository.applyWallpaper(
                    context = context,
                    bitmap = currentState.bitmap,
                    target = prefs.wallpaperTarget
                )"""

new_apply = """            val currentState = _uiState.value
            if (currentState is WallpaperUiState.Success && currentState.imageFile != null) {
                _uiState.update { 
                    (it as WallpaperUiState.Success).copy(isSettingWallpaper = true, statusMessage = "正在设置壁纸…") 
                }

                val success = repository.applyWallpaper(
                    context = context,
                    file = currentState.imageFile,
                    target = prefs.wallpaperTarget
                )"""
content = content.replace(old_apply, new_apply)

# Replace performAutoChangeOnLaunch
old_auto = """                val bitmap = if (fileResult.isSuccess) repository.loadCachedBitmap(context) else null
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
                }"""

new_auto = """                val imageFile = fileResult.getOrNull()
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
                }"""
content = content.replace(old_auto, new_auto)

# Remove import android.graphics.Bitmap
content = content.replace("import android.graphics.Bitmap\n", "")

with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "w") as f:
    f.write(content)
