import re

# 1. PreferencesManager
with open("app/src/main/java/com/example/data/PreferencesManager.kt", "r") as f:
    content = f.read()
content = re.sub(r'    var resolutionMode: Int.*?putInt\("resolution_mode", value\)\.apply\(\)\n', '', content, flags=re.DOTALL)
with open("app/src/main/java/com/example/data/PreferencesManager.kt", "w") as f:
    f.write(content)

# 2. BingWallpaperRepository
with open("app/src/main/java/com/example/data/BingWallpaperRepository.kt", "r") as f:
    content = f.read()

content = content.replace("suspend fun fetchBingImageInfo(context: Context, resolutionMode: Int): Result<BingImage>", "suspend fun fetchBingImageInfo(context: Context): Result<BingImage>")

url_logic_old = """                    val resString = if (resolutionMode == 0) "1080x1920.jpg" else "UHD.jpg"
                    val fullUrl = "https://www.bing.com${baseUri}_$resString\""""
url_logic_new = """                    val fullUrl = "https://www.bing.com${baseUri}_UHD.jpg\""""
content = content.replace(url_logic_old, url_logic_new)

download_old = """                val file = File(context.cacheDir, "bing_wallpaper.jpg")
                connection.inputStream.use { input ->
                    FileOutputStream(file).use { output ->
                        input.copyTo(output)
                    }
                }
                Result.success(file)"""
download_new = """                val file = File(context.cacheDir, "bing_wallpaper.jpg")
                connection.inputStream.use { input ->
                    FileOutputStream(file).use { output ->
                        input.copyTo(output)
                    }
                }
                
                // Crop to vertical high-def
                try {
                    val bitmap = BitmapFactory.decodeFile(file.absolutePath)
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
                            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
                        }
                        bitmap.recycle()
                        croppedBitmap.recycle()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                
                Result.success(file)"""
content = content.replace(download_old, download_new)
with open("app/src/main/java/com/example/data/BingWallpaperRepository.kt", "w") as f:
    f.write(content)

# 3. WallpaperViewModel
with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "r") as f:
    content = f.read()

content = re.sub(r'    private val _resolutionMode.*?asStateFlow\(\)\n', '', content, flags=re.DOTALL)
content = content.replace("        _resolutionMode.value = prefs.resolutionMode\n", "")
content = content.replace("repository.fetchBingImageInfo(context, prefs.resolutionMode)", "repository.fetchBingImageInfo(context)")
content = re.sub(r'    fun setResolutionMode.*?// Reload with new resolution\n    }\n', '', content, flags=re.DOTALL)

with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "w") as f:
    f.write(content)

# 4. WallpaperScreen
with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "r") as f:
    content = f.read()

content = content.replace("    val resolutionMode by viewModel.resolutionMode.collectAsState()\n", "")
ui_old = """                    Spacer(modifier = Modifier.height(16.dp))
                    Text("分辨率", style = MaterialTheme.typography.bodyMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        FilterChip(selected = resolutionMode == 0, onClick = { viewModel.setResolutionMode(context, 0) }, label = { Text("1080x1920") })
                        FilterChip(selected = resolutionMode == 1, onClick = { viewModel.setResolutionMode(context, 1) }, label = { Text("UHD") })
                    }"""
content = content.replace(ui_old, "")

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "w") as f:
    f.write(content)
