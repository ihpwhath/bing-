package com.example.data

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("bing_wallpaper_prefs", Context.MODE_PRIVATE)

    var autoChangeOnLaunch: Boolean
        get() = prefs.getBoolean("auto_change_on_launch", false)
        set(value) = prefs.edit().putBoolean("auto_change_on_launch", value).apply()



    var resolutionMode: Int
        get() = prefs.getInt("resolution_mode", 0) // 0: 官方原版 (1080x1920), 1: UHD crop
        set(value) = prefs.edit().putInt("resolution_mode", value).apply()

    var wallpaperTarget: Int
        get() = prefs.getInt("wallpaper_target", 0) // 0: Both, 1: Home, 2: Lock
        set(value) = prefs.edit().putInt("wallpaper_target", value).apply()

    var lastUpdateTimestamp: Long
        get() = prefs.getLong("last_update_timestamp", 0L)
        set(value) = prefs.edit().putLong("last_update_timestamp", value).apply()
        
    var cachedTitle: String?
        get() = prefs.getString("cached_title", null)
        set(value) = prefs.edit().putString("cached_title", value).apply()
        
    var cachedCopyright: String?
        get() = prefs.getString("cached_copyright", null)
        set(value) = prefs.edit().putString("cached_copyright", value).apply()
        
    var cachedUrl: String?
        get() = prefs.getString("cached_url", null)
        set(value) = prefs.edit().putString("cached_url", value).apply()
}
