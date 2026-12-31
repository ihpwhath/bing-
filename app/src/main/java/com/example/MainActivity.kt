package com.example

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.example.data.BingWallpaperRepository
import com.example.data.PreferencesManager
import com.example.diagnostics.PerfTracer
import com.example.ui.WallpaperScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.widget.WallpaperWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single-activity wallpaper host:
 * - When autoChangeOnLaunch is enabled, runs inline: a genuinely new wallpaper applies silently
 *   and finishes; if today's wallpaper is already applied (idempotent hit) or applying fails,
 *   falls through into the home UI so the user can always reach the settings.
 */
class MainActivity : ComponentActivity() {

    private var contentRendered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            resources.configuration.isScreenWideColorGamut
        ) {
            window.colorMode = ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
        }

        val skipAutoApply = intent?.getBooleanExtra(EXTRA_SKIP_AUTO_APPLY, false) == true

        if (savedInstanceState == null && !skipAutoApply) {
            lifecycleScope.launch {
                val startMs = PerfTracer.nowMs()
                val shouldAutoChange = withContext(Dispatchers.IO) {
                    PreferencesManager(applicationContext).autoChangeOnLaunch
                }
                if (!shouldAutoChange) {
                    renderUi()
                    return@launch
                }

                // Inline silent apply without spawning a second QuickApplyActivity
                val result = BingWallpaperRepository.fetchAndApplyToday(
                    context = applicationContext,
                    triggerSource = "launch_auto",
                    force = false,
                )
                WallpaperWidgetProvider.updateAllWidgetsAsync(applicationContext)
                PerfTracer.record("launch_auto_inline", startMs) {
                    "ok=${result.success} skipped=${result.skippedAlreadyApplied}"
                }
                if (result.skippedAlreadyApplied) {
                    // Already applied today: open the UI normally instead of flashing a toast and exiting.
                    renderUi()
                } else {
                    Toast.makeText(applicationContext, result.summaryMessage, Toast.LENGTH_SHORT).show()
                    if (result.success || result.partialSuccess) {
                        finish()
                    } else {
                        renderUi()
                    }
                }
            }
            return
        }

        renderUi()
    }

    private fun renderUi() {
        if (contentRendered) return
        contentRendered = true

        setContent {
            MyApplicationTheme {
                WallpaperScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    companion object {
        const val EXTRA_SKIP_AUTO_APPLY = "skip_auto_apply"
    }
}
