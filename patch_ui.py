import re
with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "r") as f:
    content = f.read()

# Replace import
content = content.replace("import androidx.compose.ui.graphics.asImageBitmap\n", "import coil.compose.AsyncImage\n")

# Replace Image component
old_img = """                            if (state.bitmap != null) {
                                Image(
                                    bitmap = state.bitmap.asImageBitmap(),
                                    contentDescription = state.bingImage.title,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(9f/16f),
                                    contentScale = ContentScale.Crop
                                )
                            }"""

new_img = """                            if (state.imageFile != null) {
                                AsyncImage(
                                    model = state.imageFile,
                                    contentDescription = state.bingImage.title,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(9f/16f),
                                    contentScale = ContentScale.Crop
                                )
                            }"""
content = content.replace(old_img, new_img)

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "w") as f:
    f.write(content)
