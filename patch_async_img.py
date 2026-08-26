import re
with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "r") as f:
    content = f.read()

# Make AsyncImage use crossfade
old_async = """                                AsyncImage(
                                    model = state.imageFile,
                                    contentDescription = state.bingImage.title,"""

new_async = """                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(LocalContext.current)
                                        .data(state.imageFile)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = state.bingImage.title,"""

content = content.replace(old_async, new_async)

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "w") as f:
    f.write(content)
