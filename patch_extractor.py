import re
with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "r") as f:
    content = f.read()

old_icon_code = """    var iconDrawable by remember { mutableStateOf<Drawable?>(null) }

    LaunchedEffect(app.packageName) {
        withContext(Dispatchers.IO) {
            try {
                iconDrawable = context.packageManager.getApplicationIcon(app.packageName)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }"""

new_icon_code = """    var iconDrawable by remember { mutableStateOf<Drawable?>(com.example.data.AppRepository.getAppIcon(context, app.packageName)) }

    LaunchedEffect(app.packageName) {
        if (iconDrawable == null) {
            withContext(Dispatchers.IO) {
                iconDrawable = com.example.data.AppRepository.getAppIcon(context, app.packageName)
            }
        }
    }"""

content = content.replace(old_icon_code, new_icon_code)

with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "w") as f:
    f.write(content)
