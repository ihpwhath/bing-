package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit,
) {
    val controller = remember {
        ThemeController(
            colorSchemeMode = ColorSchemeMode.MonetSystem,
            keyColor = StarlightSeed,
        )
    }

    MiuixTheme(controller = controller) {
        SyncSystemBars(forceLightIcons = false)
        content()
    }
}

/**
 * Synchronizes status bar and navigation bar icon contrast.
 * Pass [forceLightIcons] = true when displaying a full-bleed dark-scrimmed wallpaper canvas
 * so clock, battery, and gesture pill stay crisp white regardless of system light/dark mode.
 */
@Composable
fun SyncSystemBars(forceLightIcons: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val isDarkTheme = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val useLightIcons = forceLightIcons || isDarkTheme

    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !useLightIcons
            isAppearanceLightNavigationBars = !useLightIcons
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
