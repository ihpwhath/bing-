with open("app/src/main/java/com/example/data/PreferencesManager.kt", "r") as f:
    content = f.read()

new_props = """
    var resolutionMode: Int
        get() = prefs.getInt(KEY_RESOLUTION_MODE, RESOLUTION_PORTRAIT)
        set(value) = prefs.edit().putInt(KEY_RESOLUTION_MODE, value).apply()
"""
if "var resolutionMode: Int" not in content:
    content = content.replace("    companion object {", new_props + "\n    companion object {\n        const val RESOLUTION_PORTRAIT = 0\n        const val RESOLUTION_LANDSCAPE = 1")
    content = content.replace('private const val KEY_CACHED_URL = "cached_url"', 'private const val KEY_CACHED_URL = "cached_url"\n        private const val KEY_RESOLUTION_MODE = "resolution_mode"')

    with open("app/src/main/java/com/example/data/PreferencesManager.kt", "w") as f:
        f.write(content)
