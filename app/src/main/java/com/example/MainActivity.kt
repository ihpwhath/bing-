package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.data.BingWallpaperRepository
import com.example.data.PreferencesManager
import com.example.diagnostics.PerfTracer
import com.example.ui.AppExtractorScreen
import com.example.ui.WallpaperScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.widget.WallpaperWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Navigation-free single-activity host (E9 & E11):
 * - Replaces androidx.navigation:navigation-compose with lightweight saved route state + BackHandler
 *   for the app's 2 screens.
 * - Eliminates the double-Activity jump when autoChangeOnLaunch is enabled: runs inline and finishes
 *   immediately on CST idempotent hit or success, falling seamlessly into the home UI on failure.
 */
class MainActivity : ComponentActivity() {

    private var pendingRoute by mutableStateOf<String?>(null)
    private var contentRendered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialRoute = intent?.getStringExtra(EXTRA_START_ROUTE) ?: ROUTE_WALLPAPER
        val skipAutoApply = intent?.getBooleanExtra(EXTRA_SKIP_AUTO_APPLY, false) == true

        if (savedInstanceState == null && initialRoute == ROUTE_WALLPAPER && !skipAutoApply) {
            lifecycleScope.launch {
                val startMs = PerfTracer.nowMs()
                val shouldAutoChange = withContext(Dispatchers.IO) {
                    PreferencesManager(applicationContext).autoChangeOnLaunch
                }
                if (!shouldAutoChange) {
                    renderUi(initialRoute)
                    return@launch
                }

                // Inline silent apply without spawning a second QuickApplyActivity (E11)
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
                    renderUi(ROUTE_WALLPAPER)
                }
            }
            return
        }

        renderUi(initialRoute)
    }

    private fun renderUi(initialRoute: String) {
        if (contentRendered) return
        contentRendered = true
        val startScreen = if (initialRoute == ROUTE_EXTRACTOR) ROUTE_EXTRACTOR else ROUTE_WALLPAPER

        setContent {
            MyApplicationTheme {
                var currentRoute by rememberSaveable { mutableStateOf(startScreen) }
                val targetRoute = pendingRoute

                LaunchedEffect(targetRoute) {
                    if (targetRoute != null) {
                        currentRoute = if (targetRoute == ROUTE_EXTRACTOR) ROUTE_EXTRACTOR else ROUTE_WALLPAPER
                        pendingRoute = null
                    }
                }

                BackHandler(enabled = currentRoute == ROUTE_EXTRACTOR) {
                    currentRoute = ROUTE_WALLPAPER
                }

                when (currentRoute) {
                    ROUTE_EXTRACTOR -> AppExtractorScreen(
                        onNavigateBack = { currentRoute = ROUTE_WALLPAPER },
                    )

                    else -> WallpaperScreen(
                        onNavigateToExtractor = { currentRoute = ROUTE_EXTRACTOR },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = intent.getStringExtra(EXTRA_START_ROUTE)
        if (!route.isNullOrBlank()) {
            if (!contentRendered) {
                renderUi(route)
            } else {
                pendingRoute = route
            }
        }
    }

    companion object {
        const val EXTRA_START_ROUTE = "start_route"
        const val EXTRA_SKIP_AUTO_APPLY = "skip_auto_apply"
        const val ROUTE_WALLPAPER = "wallpaper"
        const val ROUTE_EXTRACTOR = "extractor"
    }
}
