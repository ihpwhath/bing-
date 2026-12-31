package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Ported from bilalgursen/liquid-glass physics.ts: PRESS = { omega: 16, zeta: 0.6 } (stiffness = omega^2 = 256)
private const val LIQUID_PRESS_DAMPING = 0.60f
private const val LIQUID_PRESS_STIFFNESS = 256f

/**
 * 方向性光学高光描边（用于降级态或低版本系统时的镜面棱线）。
 */
private fun specularRimBrush(highlightAlpha: Float = 0.42f): Brush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to Color.White.copy(alpha = highlightAlpha),
        0.48f to Color.White.copy(alpha = highlightAlpha * 0.28f),
        1.0f to Color.White.copy(alpha = highlightAlpha * 0.52f),
    ),
)

/**
 * 玻璃内部柔光层（降级态半透明材质使用）。
 */
private fun innerGlassSheenBrush(sheenAlpha: Float = 0.14f): Brush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = sheenAlpha),
        Color.Transparent,
        Color.Black.copy(alpha = 0.08f),
    ),
)

/**
 * 氛围径向柔光画布（用于加载态与错误态背景）。
 */
@Composable
fun AmbientAtmosphereBackground(
    glowColor: Color,
    deepColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawRect(color = deepColor)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(size.width * 0.78f, size.height * 0.18f),
                radius = size.minDimension * 0.92f,
            ),
            radius = size.minDimension * 0.92f,
            center = Offset(size.width * 0.78f, size.height * 0.18f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(size.width * 0.20f, size.height * 0.78f),
                radius = size.minDimension * 0.75f,
            ),
            radius = size.minDimension * 0.75f,
            center = Offset(size.width * 0.20f, size.height * 0.78f),
        )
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
    val baseColor = Color(0xFF0E131D)
    val highlightColor = Color(0xFF1C2436)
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
 * 液态玻璃圆形图标按钮：
 * - Android 13+ 开启实时 AGSL 光学折射、RGB 色散、Glisse 对角亮棱与底部焦散；
 * - 按压触发 physics.ts 同源阻尼弹簧（zeta=0.6, stiffness=256）水滴微胀 + 折射增强 + 触点聚光。
 */
@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    tintColor: Color = Color(0xFF0B101A),
    backdropState: LiquidGlassBackdropState? = null,
    liquidGlassEnabled: Boolean = false,
    invalidationReader: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = spring(
            dampingRatio = LIQUID_PRESS_DAMPING,
            stiffness = LIQUID_PRESS_STIFFNESS,
        ),
        label = "liquid_circle_press",
    )

    // 按压时液滴弹性微胀（Liquid Glass swell），轻盈且有实体透镜反馈
    val scaleX = 1f + 0.06f * pressProgress
    val scaleY = 1f + 0.04f * pressProgress

    LiquidGlassLens(
        backdropState = backdropState,
        enabled = liquidGlassEnabled,
        shape = CircleShape,
        cornerRadius = size / 2,
        tintColor = tintColor,
        tintAlpha = if (enabled) 0.16f else 0.10f,
        frostBlur = 3.5.dp,
        refractStrength = 13.dp,
        bevelWidth = size * 0.44f,
        dispersion = 0.24f,
        magnify = 0.06f,
        pressProgress = pressProgress,
        invalidationReader = invalidationReader,
        modifier = modifier
            .size(size)
            .graphicsLayer(scaleX = scaleX, scaleY = scaleY)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        fallbackBackground = {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(tintColor.copy(alpha = if (enabled) 0.44f else 0.24f))
                    .background(innerGlassSheenBrush(if (enabled) 0.14f else 0.06f))
                    .border(
                        BorderStroke(0.85.dp, specularRimBrush(if (enabled) 0.40f else 0.18f)),
                        CircleShape,
                    ),
            )
        },
    ) {
        Box(
            modifier = Modifier.matchParentSize(),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/**
 * 液态玻璃胶囊容器（顶栏标题胶囊 / 悬浮提示 / 锁屏预演控制条）。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tintColor: Color = Color(0xFF0B101A),
    fillAlpha: Float = 0.44f,
    liquidTintAlpha: Float = 0.18f,
    highlightAlpha: Float = 0.38f,
    backdropState: LiquidGlassBackdropState? = null,
    liquidGlassEnabled: Boolean = false,
    invalidationReader: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    LiquidGlassLens(
        backdropState = backdropState,
        enabled = liquidGlassEnabled,
        shape = shape,
        cornerRadius = cornerRadius,
        tintColor = tintColor,
        tintAlpha = liquidTintAlpha,
        frostBlur = 4.dp,
        refractStrength = 12.dp,
        bevelWidth = 18.dp,
        dispersion = 0.22f,
        magnify = 0.04f,
        invalidationReader = invalidationReader,
        modifier = modifier.clip(shape),
        fallbackBackground = {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(tintColor.copy(alpha = fillAlpha))
                    .background(innerGlassSheenBrush(0.13f))
                    .border(BorderStroke(0.85.dp, specularRimBrush(highlightAlpha)), shape),
            )
        },
        content = content,
    )
}

/**
 * 底部主悬浮液态玻璃操作胶囊：实时折射下方壁纸与边缘棱镜色散。
 */
@Composable
fun GlassActionBar(
    modifier: Modifier = Modifier,
    tintColor: Color = Color(0xFF0B101A),
    backdropState: LiquidGlassBackdropState? = null,
    liquidGlassEnabled: Boolean = false,
    invalidationReader: () -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val cornerRadius = 28.dp
    val shape = RoundedCornerShape(cornerRadius)
    LiquidGlassLens(
        backdropState = backdropState,
        enabled = liquidGlassEnabled,
        shape = shape,
        cornerRadius = cornerRadius,
        tintColor = tintColor,
        tintAlpha = 0.16f,
        frostBlur = 5.dp,
        refractStrength = 16.dp,
        bevelWidth = 22.dp,
        dispersion = 0.26f,
        magnify = 0.04f,
        invalidationReader = invalidationReader,
        modifier = modifier.clip(shape),
        fallbackBackground = {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(tintColor.copy(alpha = 0.42f))
                    .background(innerGlassSheenBrush(0.16f))
                    .border(BorderStroke(0.9.dp, specularRimBrush(0.44f)), shape),
            )
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * 语义微型光学角标（日期、清晰度标签）。
 */
@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    highlightAlpha: Float = 0.34f,
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .background(innerGlassSheenBrush(0.12f))
            .border(BorderStroke(0.65.dp, specularRimBrush(highlightAlpha)), shape)
            .padding(horizontal = 9.dp, vertical = 3.5.dp),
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
