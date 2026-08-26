import re
with open("app/src/main/java/com/example/data/AppRepository.kt", "r") as f:
    content = f.read()

# Add icon caching
if "iconCache" not in content:
    cache_code = """
    private val iconCache = android.util.LruCache<String, android.graphics.drawable.Drawable>(100)

    fun getAppIcon(context: Context, packageName: String): android.graphics.drawable.Drawable? {
        iconCache.get(packageName)?.let { return it }
        return try {
            val icon = context.packageManager.getApplicationIcon(packageName)
            iconCache.put(packageName, icon)
            icon
        } catch (e: Exception) {
            null
        }
    }
"""
    content = content.replace("object AppRepository {", "object AppRepository {" + cache_code)
    
    with open("app/src/main/java/com/example/data/AppRepository.kt", "w") as f:
        f.write(content)
