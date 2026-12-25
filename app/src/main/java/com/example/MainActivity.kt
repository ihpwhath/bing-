package com.example

import android.content.Intent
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
 * - Eliminates the double-Activity jump when autoChangeOnLaunch is enabled: runs inline and finishes
 *   immediately on CST idempotent hit or success, falling seamlessly into the home UI on failure.
 */
class MainActivity : ComponentActivity() {

    private var contentRendered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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
                Toast.makeText(applicationContext, result.summaryMessage, Toast.LENGTH_SHORT).show()

                if (result.success || result.partialSuccess) {
                    finish()
                } else {
                    renderUi()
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
