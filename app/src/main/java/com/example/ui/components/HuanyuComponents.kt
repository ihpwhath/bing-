package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StarfieldDotDark
import com.example.ui.theme.StarfieldDotLight
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
private data class StarPoint(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val alpha: Float,
)

private val StaticStarfield: List<StarPoint> = listOf(
    StarPoint(0.08f, 0.06f, 1.3f, 0.35f),
    StarPoint(0.22f, 0.12f, 1.8f, 0.45f),
    StarPoint(0.37f, 0.05f, 1.1f, 0.28f),
    StarPoint(0.54f, 0.10f, 1.6f, 0.40f),
    StarPoint(0.71f, 0.07f, 1.2f, 0.32f),
    StarPoint(0.89f, 0.14f, 2.0f, 0.48f),
    StarPoint(0.14f, 0.24f, 1.4f, 0.30f),
    StarPoint(0.31f, 0.21f, 1.0f, 0.24f),
    StarPoint(0.63f, 0.22f, 1.7f, 0.38f),
    StarPoint(0.83f, 0.28f, 1.2f, 0.30f),
    StarPoint(0.06f, 0.42f, 1.5f, 0.26f),
    StarPoint(0.26f, 0.39f, 1.1f, 0.22f),
    StarPoint(0.49f, 0.35f, 1.9f, 0.34f),
    StarPoint(0.76f, 0.44f, 1.3f, 0.28f),
    StarPoint(0.93f, 0.40f, 1.5f, 0.32f),
    StarPoint(0.18f, 0.61f, 1.2f, 0.22f),
    StarPoint(0.44f, 0.58f, 1.6f, 0.26f),
    StarPoint(0.68f, 0.64f, 1.1f, 0.20f),
    StarPoint(0.86f, 0.60f, 1.8f, 0.30f),
    StarPoint(0.11f, 0.80f, 1.4f, 0.22f),
    StarPoint(0.35f, 0.84f, 1.7f, 0.25f),
    StarPoint(0.59f, 0.78f, 1.2f, 0.20f),
    StarPoint(0.79f, 0.86f, 1.5f, 0.26f),
    StarPoint(0.92f, 0.77f, 1.1f, 0.22f),
)

/**
 * 星空画布（用于加载态/错误态背景装饰）
 */
@Composable
fun StarfieldCanvas(
    modifier: Modifier = Modifier,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val primaryColor = MiuixTheme.colorScheme.primary
    val starColor = if (isDark) StarfieldDotDark else StarfieldDotLight
    val glowAlpha = if (isDark) 0.16f else 0.10f

    Canvas(modifier = modifier) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = glowAlpha), Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.14f),
                radius = size.minDimension * 0.8f,
            ),
            radius = size.minDimension * 0.8f,
            center = Offset(size.width * 0.82f, size.height * 0.14f),
        )
        for (star in StaticStarfield) {
            drawCircle(
                color = starColor.copy(alpha = star.alpha.coerceIn(0f, 1f)),
                radius = star.radiusDp.dp.toPx(),
                center = Offset(size.width * star.xFraction, size.height * star.yFraction),
            )
        }
    }
}

/**
 * 微光占位骨架屏
 */
@Composable
fun ShimmerPlaceholder(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 0.dp,
) {
    val baseColor = Color(0xFF141822)
    val highlightColor = Color(0xFF232A3B)
    val transition = rememberInfiniteTransition(label = "shimmer_transition")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_shift",
    )

    val brush = Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(shift, 0f),
        end = Offset(shift + 380f, 260f),
    )

    val shape = if (cornerRadius > 0.dp) RoundedCornerShape(cornerRadius) else RoundedCornerShape(0.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush),
    )
}

/**
 * 悬浮玻璃态圆形图标按钮（用于全屏壁纸 HUD 顶栏/底栏）
 */
@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    surfaceModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(surfaceModifier)
            .background(Color.Black.copy(alpha = if (enabled) 0.34f else 0.20f))
            .border(BorderStroke(0.75.dp, Color.White.copy(alpha = 0.24f)), CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * 悬浮玻璃态胶囊容器（用于顶栏标题胶囊、底栏操作条、提示横幅）
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    containerColor: Color = Color.Black.copy(alpha = 0.38f),
    borderColor: Color = Color.White.copy(alpha = 0.22f),
    surfaceModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .then(surfaceModifier)
            .background(containerColor)
            .border(BorderStroke(0.75.dp, borderColor), shape),
        content = content,
    )
}

/**
 * 悬浮玻璃态操作按钮行（底栏胶囊内部）
 */
@Composable
fun GlassActionBar(
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .then(surfaceModifier)
            .background(Color.Black.copy(alpha = 0.42f))
            .border(BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)), shape)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * 语义微型角标（用于日期、清晰度标签等）
 */
@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    borderColor: Color = Color.White.copy(alpha = 0.18f),
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .border(BorderStroke(0.5.dp, borderColor), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
    }
}
