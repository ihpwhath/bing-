import re
with open("app/src/main/java/com/example/data/AppRepository.kt", "r") as f:
    content = f.read()

old_cache = """    fun getAppIcon(context: Context, packageName: String): android.graphics.drawable.Drawable? {
        iconCache.get(packageName)?.let { return it }
        return try {
            val icon = context.packageManager.getApplicationIcon(packageName)
            iconCache.put(packageName, icon)
            icon
        } catch (e: Exception) {
            null
        }
    }"""

new_cache = """    fun getCachedIcon(packageName: String): android.graphics.drawable.Drawable? {
        return iconCache.get(packageName)
    }

    fun loadAndCacheIcon(context: Context, packageName: String): android.graphics.drawable.Drawable? {
        iconCache.get(packageName)?.let { return it }
        return try {
            val icon = context.packageManager.getApplicationIcon(packageName)
            iconCache.put(packageName, icon)
            icon
        } catch (e: Exception) {
            null
        }
    }"""

content = content.replace(old_cache, new_cache)

with open("app/src/main/java/com/example/data/AppRepository.kt", "w") as f:
    f.write(content)
