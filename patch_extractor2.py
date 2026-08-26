import re
with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "r") as f:
    content = f.read()

old_icon_code = """    var iconDrawable by remember { mutableStateOf<Drawable?>(com.example.data.AppRepository.getAppIcon(context, app.packageName)) }

    LaunchedEffect(app.packageName) {
        if (iconDrawable == null) {
            withContext(Dispatchers.IO) {
                iconDrawable = com.example.data.AppRepository.getAppIcon(context, app.packageName)
            }
        }
    }"""

new_icon_code = """    var iconDrawable by remember { mutableStateOf<Drawable?>(com.example.data.AppRepository.getCachedIcon(app.packageName)) }

    LaunchedEffect(app.packageName) {
        if (iconDrawable == null) {
            withContext(Dispatchers.IO) {
                iconDrawable = com.example.data.AppRepository.loadAndCacheIcon(context, app.packageName)
            }
        }
    }"""

content = content.replace(old_icon_code, new_icon_code)

with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "w") as f:
    f.write(content)
