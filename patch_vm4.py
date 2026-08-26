with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "r") as f:
    content = f.read()

# Fix receiveAsFlow import and syntax
content = content.replace("import kotlinx.coroutines.flow.update", "import kotlinx.coroutines.flow.update\nimport kotlinx.coroutines.flow.receiveAsFlow")
content = content.replace("kotlinx.coroutines.flow.receiveAsFlow(_exitAppEvent)", "_exitAppEvent.receiveAsFlow()")

# Fix application -> context
content = content.replace("performAutoChangeOnLaunch(application)", "performAutoChangeOnLaunch(context)")
content = content.replace("loadBingWallpaper(application)", "loadBingWallpaper(context)")

with open("app/src/main/java/com/example/ui/WallpaperViewModel.kt", "w") as f:
    f.write(content)
