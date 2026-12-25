package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Semantic typography helpers delegating exclusively to MiuixTheme.textStyles.
 * Retained as a Material3-free module so existing package layout stays clean.
 */
object HuanyuTypography {
    val sectionTitle: TextStyle
        @Composable get() = MiuixTheme.textStyles.subtitle

    val cardHeadline: TextStyle
        @Composable get() = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.SemiBold)

    val bodyPrimary: TextStyle
        @Composable get() = MiuixTheme.textStyles.body2

    val caption: TextStyle
        @Composable get() = MiuixTheme.textStyles.footnote1

    val badge: TextStyle
        @Composable get() = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.SemiBold)
}
