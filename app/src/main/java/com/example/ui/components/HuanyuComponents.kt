package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.PackageIconRequest
import com.example.ui.theme.StarfieldDotDark
import com.example.ui.theme.StarfieldDotLight
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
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
 * 1. 自绘组件：星空画布（StarfieldCanvas）
 * 单遍 Canvas 静态坐标绘制，零帧重排开销，自适应 Miuix 深浅色与莫奈主色光晕。
 */
@Composable
fun StarfieldCanvas(
    modifier: Modifier = Modifier,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val primaryColor = MiuixTheme.colorScheme.primary
    val starColor = if (isDark) StarfieldDotDark else StarfieldDotLight
    val glowAlpha = if (isDark) 0.14f else 0.08f
    val starMultiplier = if (isDark) 1.0f else 0.65f

    Canvas(modifier = modifier) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = glowAlpha), Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.10f),
                radius = size.minDimension * 0.75f,
            ),
            radius = size.minDimension * 0.75f,
            center = Offset(size.width * 0.82f, size.height * 0.10f),
        )

        // Subtle constellation lines connecting top-right anchor stars
        val lineColor = starColor.copy(alpha = if (isDark) 0.14f else 0.09f)
        val p1 = Offset(size.width * 0.54f, size.height * 0.10f)
        val p2 = Offset(size.width * 0.71f, size.height * 0.07f)
        val p3 = Offset(size.width * 0.89f, size.height * 0.14f)
        val p4 = Offset(size.width * 0.63f, size.height * 0.22f)
        drawLine(lineColor, p1, p2, strokeWidth = 1.dp.toPx())
        drawLine(lineColor, p2, p3, strokeWidth = 1.dp.toPx())
        drawLine(lineColor, p1, p4, strokeWidth = 1.dp.toPx())

        for (star in StaticStarfield) {
            drawCircle(
                color = starColor.copy(alpha = (star.alpha * starMultiplier).coerceIn(0f, 1f)),
                radius = star.radiusDp.dp.toPx(),
                center = Offset(size.width * star.xFraction, size.height * star.yFraction),
            )
        }
    }
}

/**
 * 2. 自绘组件：微光占位（ShimmerPlaceholder）
 * 使用单组 LinearGradient 位移动画提供流畅骨架屏加载体验，避免骨架与转圈混用。
 */
@Composable
fun ShimmerPlaceholder(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
) {
    val baseColor = MiuixTheme.colorScheme.surfaceContainer
    val highlightColor = MiuixTheme.colorScheme.surfaceContainerHigh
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

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush),
    )
}

/**
 * 3. 自绘组件：悬浮底栏（FloatingBottomBar）
 * HyperOS 风格圆角悬浮操作胶囊，自带导航栏安全区避让与明暗主题层次描边。
 */
@Composable
fun FloatingBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val containerColor = MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.96f else 0.98f)
    val borderColor = MiuixTheme.colorScheme.outline.copy(alpha = if (isDark) 0.45f else 0.22f)
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (isDark) 12.dp else 8.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.25f),
                )
                .clip(shape)
                .background(containerColor)
                .border(BorderStroke(0.75.dp, borderColor), shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * 4. 自绘组件：多选圆圈（SelectionCircle）
 * HyperOS 风格圆形选中指示器，支持平滑色值过渡与自绘对勾路径。
 */
@Composable
fun SelectionCircle(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val primary = MiuixTheme.colorScheme.primary
    val onPrimary = MiuixTheme.colorScheme.onPrimary
    val outline = MiuixTheme.colorScheme.outline

    val fillColor by animateColorAsState(
        targetValue = if (selected) primary else Color.Transparent,
        animationSpec = tween(160),
        label = "selection_circle_fill",
    )
    val strokeColor by animateColorAsState(
        targetValue = if (selected) primary else outline,
        animationSpec = tween(160),
        label = "selection_circle_stroke",
    )

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = (this.size.minDimension / 2f) - 1.5.dp.toPx()
            drawCircle(color = fillColor, radius = radius)
            drawCircle(
                color = strokeColor,
                radius = radius,
                style = Stroke(width = 1.6.dp.toPx()),
            )
            if (selected) {
                val w = this.size.width
                val h = this.size.height
                val pStart = Offset(w * 0.28f, h * 0.52f)
                val pMid = Offset(w * 0.44f, h * 0.68f)
                val pEnd = Offset(w * 0.74f, h * 0.34f)
                val stroke = 2.1.dp.toPx()
                drawLine(onPrimary, pStart, pMid, strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(onPrimary, pMid, pEnd, strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}

/**
 * 5. 自绘组件：应用图标加载（AppIconImage）
 * 统一接入 Coil PackageIconFetcher（支持快滑自动取消、DPI 匹配与退后台内存释放）。
 */
@Composable
fun AppIconImage(
    packageName: String,
    lastUpdateTime: Long,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    cornerRadius: Dp = 12.dp,
) {
    val context = LocalContext.current
    val request = remember(packageName, lastUpdateTime) {
        ImageRequest.Builder(context)
            .data(PackageIconRequest(packageName = packageName, lastUpdateTime = lastUpdateTime))
            .crossfade(true)
            .build()
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

/**
 * 紧凑型 HyperOS 搜索胶囊（读取 Miuix 语义配色，规避大号浮动 Label 占位过高的体验问题）。
 */
@Composable
fun MiuixSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val textColor = MiuixTheme.colorScheme.onSurface
    val hintColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val containerColor = MiuixTheme.colorScheme.surfaceContainer

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(containerColor)
            .border(BorderStroke(0.5.dp, MiuixTheme.colorScheme.dividerLine), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = "搜索",
            tint = hintColor,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MiuixTheme.textStyles.body2,
                    color = hintColor,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body2.copy(color = textColor),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "清空",
                    tint = hintColor,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * 确定进度条（Miuix 语义配色 + 平滑动画）。
 */
@Composable
fun MiuixProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val animatedFraction by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(220),
        label = "progress_bar_fraction",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.secondaryContainer),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedFraction)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary),
        )
    }
}

/**
 * 语义微型角标（用于 APK / APKS 分包数量与状态提示）。
 */
@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.Bold,
            color = contentColor,
        )
    }
}
