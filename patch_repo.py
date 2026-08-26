import re

# 1. PreferencesManager
with open("app/src/main/java/com/example/data/PreferencesManager.kt", "r") as f:
    content = f.read()

pref_code = """
    var resolutionMode: Int
        get() = prefs.getInt("resolution_mode", 1) // 1: UHD crop, 0: 1080x1920
        set(value) = prefs.edit().putInt("resolution_mode", value).apply()

    var wallpaperTarget: Int"""

if "resolutionMode: Int" not in content:
    content = content.replace("    var wallpaperTarget: Int", pref_code)
with open("app/src/main/java/com/example/data/PreferencesManager.kt", "w") as f:
    f.write(content)

# 2. BingWallpaperRepository
with open("app/src/main/java/com/example/data/BingWallpaperRepository.kt", "r") as f:
    content = f.read()

content = content.replace("suspend fun fetchBingImageInfo(context: Context): Result<BingImage>", "suspend fun fetchBingImageInfo(context: Context, resolutionMode: Int): Result<BingImage>")

url_old = """                    val fullUrl = "https://www.bing.com${baseUri}_UHD.jpg\""""
url_new = """                    val resString = if (resolutionMode == 0) "1080x1920.jpg" else "UHD.jpg"
                    val fullUrl = "https://www.bing.com${baseUri}_$resString\""""
content = content.replace(url_old, url_new)

crop_old = """                // Crop to vertical high-def
                try {"""
crop_new = """                // Crop to vertical high-def
                if (imageUrl.endsWith("UHD.jpg")) {
                    try {"""
content = content.replace(crop_old, crop_new)

catch_old = """                } catch (e: Exception) {
                    e.printStackTrace()
                }"""
catch_new = """                } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }"""
content = content.replace(catch_old, catch_new)

with open("app/src/main/java/com/example/data/BingWallpaperRepository.kt", "w") as f:
    f.write(content)

# 3. WallpaperViewModel
with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "r") as f:
    content = f.read()

vm_code = """    private var autoExitJob: Job? = null
    
    private val _resolutionMode = MutableStateFlow(1)
    val resolutionMode: StateFlow<Int> = _resolutionMode.asStateFlow()"""
if "_resolutionMode" not in content:
    content = content.replace("    private var autoExitJob: Job? = null", vm_code)

content = content.replace("        _wallpaperTarget.value = prefs.wallpaperTarget", "        _resolutionMode.value = prefs.resolutionMode\n        _wallpaperTarget.value = prefs.wallpaperTarget")

content = content.replace("repository.fetchBingImageInfo(context)", "repository.fetchBingImageInfo(context, prefs.resolutionMode)")

set_res_code = """    fun setResolutionMode(context: Context, mode: Int) {
        cancelAutoExit()
        prefs.resolutionMode = mode
        _resolutionMode.value = mode
        loadBingWallpaper(context) // Reload with new resolution
    }

    fun setWallpaperTarget(target: Int) {"""
if "fun setResolutionMode" not in content:
    content = content.replace("    fun setWallpaperTarget(target: Int) {", set_res_code)

with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "w") as f:
    f.write(content)

# 4. WallpaperScreen
with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "r") as f:
    content = f.read()

if "val resolutionMode by viewModel.resolutionMode.collectAsState()" not in content:
    content = content.replace("    val autoExitCountdown by viewModel.autoExitCountdown.collectAsState()", "    val autoExitCountdown by viewModel.autoExitCountdown.collectAsState()\n    val resolutionMode by viewModel.resolutionMode.collectAsState()")

ui_code = """                    Spacer(modifier = Modifier.height(16.dp))
                    Text("应用位置", style = MaterialTheme.typography.bodyMedium)"""
ui_new = """                    Spacer(modifier = Modifier.height(16.dp))
                    Text("壁纸版本", style = MaterialTheme.typography.bodyMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        FilterChip(selected = resolutionMode == 1, onClick = { viewModel.setResolutionMode(context, 1) }, label = { Text("UHD竖版(高清裁剪)") })
                        FilterChip(selected = resolutionMode == 0, onClick = { viewModel.setResolutionMode(context, 0) }, label = { Text("官方原版竖版") })
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Text("应用位置", style = MaterialTheme.typography.bodyMedium)"""

if "Text(\"壁纸版本\"" not in content:
    content = content.replace(ui_code, ui_new)

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "w") as f:
    f.write(content)
