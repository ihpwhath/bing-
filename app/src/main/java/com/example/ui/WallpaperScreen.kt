package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.BuildConfig
import com.example.R
import com.example.diagnostics.BackgroundHealthChecker
import com.example.diagnostics.BackgroundHealthReport
import com.example.data.DeviceProfileResolver
import com.example.data.WallpaperMath
import com.example.diagnostics.BackgroundHealthSummary
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.example.ui.components.FloatingBottomBar
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StarfieldCanvas
import com.example.ui.components.StatusBadge
import com.example.ui.theme.SemanticErrorBgDark
import com.example.ui.theme.SemanticErrorBgLight
import com.example.ui.theme.SemanticErrorDark
import com.example.ui.theme.SemanticErrorLight
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

@Composable
fun WallpaperScreen(
    viewModel: WallpaperViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val healthSummary by viewModel.healthSummary.collectAsState()
    val healthReport by viewModel.healthReport.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showFullscreenPreview by remember { mutableStateOf(false) }

    // 预测性返回（Android 14+ 有手势进度预览；旧系统/按键返回直接完成）：
    // 全屏预览打开时跟手驱动预览层缩放/位移/渐隐，取消手势复位，完成才关闭。
    // 无条件调用、enabled 控制开关，符合 PredictiveBackHandler 的用法要求；
    // 预览未打开时不拦截，返回键走系统默认（回桌面，带系统预测性动画）。
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backSwipeEdge by remember { mutableStateOf(BackEventCompat.EDGE_LEFT) }
    PredictiveBackHandler(enabled = showFullscreenPreview) { progress ->
        try {
            progress.collect { event ->
                backProgress = event.progress
                backSwipeEdge = event.swipeEdge
            }
            backProgress = 0f
            showFullscreenPreview = false
        } catch (e: CancellationException) {
            backProgress = 0f
            throw e
        }
    }

    val legacyGalleryPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.saveCurrentToGallery()
    }

    val requestSaveToGallery: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.saveCurrentToGallery()
        } else {
            legacyGalleryPermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.ensureInitialized()
    }

    val refreshRotation = if (isRefreshing) {
        val transition = rememberInfiniteTransition(label = "refresh_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_angle",
        )
        angle
    } else {
        0f
    }

    // 顶栏/底栏滚动联动：三处滚动容器共用一个隐藏进度（0=全显，1=全隐）。
    // 向下滚跟手隐藏、向上滚跟手显示，回到顶部必显；停手后吸附到最近一端。
    val barsController = remember { BarsScrollController() }
    val expandedPreviewScrollState = rememberScrollState()
    val expandedSettingsScrollState = rememberScrollState()
    val compactScrollState = rememberScrollState()
    BarsScrollEffect(expandedPreviewScrollState, barsController)
    BarsScrollEffect(expandedSettingsScrollState, barsController)
    BarsScrollEffect(compactScrollState, barsController)
    val anyBarScrollInProgress = expandedPreviewScrollState.isScrollInProgress ||
        expandedSettingsScrollState.isScrollInProgress ||
        compactScrollState.isScrollInProgress
    LaunchedEffect(anyBarScrollInProgress) {
        if (!anyBarScrollInProgress) {
            delay(140)
            val current = barsController.fraction
            if (current > 0.01f && current < 0.99f) {
                animate(
                    initialValue = current,
                    targetValue = if (current < 0.5f) 0f else 1f,
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                ) { value, _ -> barsController.fraction = value }
            }
        }
    }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val hazeState = rememberHazeState()
    val hazeEnabled = settings.hazeBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val barsFraction = barsController.fraction
    val barsInteractive = barsFraction < 0.5f

    // 根布局用 Box 叠放：主页内容与悬浮顶/底栏在下，全屏预览覆盖层在上（同窗口）。
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeEnabled) Modifier.hazeSource(hazeState) else Modifier)
                // 设置区使用干净底色：浅色纯白，深色保留主题 surface，避免白底白字。
                // 星点效果只放在壁纸预览区内，不再铺满整个页面。
                .background(
                    if (MiuixTheme.colorScheme.surface.luminance() < 0.5f) {
                        MiuixTheme.colorScheme.surface
                    } else {
                        Color.White
                    },
                ),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (topBarHeightPx > 0) with(density) { topBarHeightPx.toDp() } else 56.dp,
                        bottom = if (uiState is WallpaperUiState.Success && bottomBarHeightPx > 0) {
                            with(density) { bottomBarHeightPx.toDp() }
                        } else {
                            0.dp
                        },
                    ),
            ) {
                val isExpandedWidth = maxWidth >= 600.dp

                if (isExpandedWidth) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight()
                                .verticalScroll(expandedPreviewScrollState),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            WallpaperPreviewSection(
                                uiState = uiState,
                                isExpandedWidth = true,
                                onRetry = { viewModel.loadArchive(forceRefreshImage = true) },
                                onSelectArchiveIndex = { viewModel.selectArchiveIndex(it) },
                                onOpenFullscreen = { showFullscreenPreview = true },
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                                .verticalScroll(expandedSettingsScrollState),
                        ) {
                            SettingsAndHealthSection(
                                settings = settings,
                                healthSummary = healthSummary,
                                healthReport = healthReport,
                                onSetAutoChangeOnLaunch = viewModel::setAutoChangeOnLaunch,
                                onSetDailyAutoUpdate = viewModel::setDailyAutoUpdate,
                                onSetDailyWifiOnly = viewModel::setDailyWifiOnly,
                                onSetDailyIntervalHours = viewModel::setDailyIntervalHours,
                                onSetResolutionMode = viewModel::setResolutionMode,
                                onSetWallpaperTarget = viewModel::setWallpaperTarget,
                                onSetPerfLoggingEnabled = viewModel::setPerfLoggingEnabled,
                            onSetHazeBlurEnabled = viewModel::setHazeBlurEnabled,
                                onClearCache = viewModel::clearCache,
                                onPinWidget = { viewModel.requestPinWidget(context) },
                                onAddTile = { viewModel.requestAddQsTile(context) },
                                onPinShortcut = { viewModel.requestPinQuickApplyShortcut(context) },
                                onTestBackground = viewModel::triggerBackgroundTestNow,
                                onRefreshHealth = viewModel::refreshFullHealthReport,
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(compactScrollState)
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        WallpaperPreviewSection(
                            uiState = uiState,
                            isExpandedWidth = false,
                            onRetry = { viewModel.loadArchive(forceRefreshImage = true) },
                            onSelectArchiveIndex = { viewModel.selectArchiveIndex(it) },
                            onOpenFullscreen = { showFullscreenPreview = true },
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        SettingsAndHealthSection(
                            settings = settings,
                            healthSummary = healthSummary,
                            healthReport = healthReport,
                            onSetAutoChangeOnLaunch = viewModel::setAutoChangeOnLaunch,
                            onSetDailyAutoUpdate = viewModel::setDailyAutoUpdate,
                            onSetDailyWifiOnly = viewModel::setDailyWifiOnly,
                            onSetDailyIntervalHours = viewModel::setDailyIntervalHours,
                            onSetResolutionMode = viewModel::setResolutionMode,
                            onSetWallpaperTarget = viewModel::setWallpaperTarget,
                            onSetPerfLoggingEnabled = viewModel::setPerfLoggingEnabled,
                            onSetHazeBlurEnabled = viewModel::setHazeBlurEnabled,
                            onClearCache = viewModel::clearCache,
                            onPinWidget = { viewModel.requestPinWidget(context) },
                            onAddTile = { viewModel.requestAddQsTile(context) },
                            onPinShortcut = { viewModel.requestPinQuickApplyShortcut(context) },
                            onTestBackground = viewModel::triggerBackgroundTestNow,
                            onRefreshHealth = viewModel::refreshFullHealthReport,
                        )

                        Spacer(modifier = Modifier.height(28.dp))
                    }
                }
            }
        }

        // 悬浮顶栏：随滚动进度上滑隐藏（内容在下方全幅滚动，无布局跳动）。
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { topBarHeightPx = it.height }
                .graphicsLayer {
                    translationY = -topBarHeightPx * barsFraction
                    alpha = 1f - barsFraction
                }
                .then(
                    if (hazeEnabled) {
                        Modifier.hazeBlur(HazeInput.Sources(hazeState), HazeMaterials.thin())
                    } else {
                        Modifier
                    },
                ),
        ) {
            SmallTopAppBar(
                title = "寰宇星图",
                actions = {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadArchive(forceRefreshImage = true)
                        },
                        enabled = !isRefreshing && barsInteractive,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "刷新壁纸",
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(22.dp)
                                .rotate(refreshRotation),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                },
            )
        }

        // 悬浮底栏：随滚动进度下滑隐藏；隐藏过半后按钮禁用，避免隐形误触。
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { if (it.height > 0) bottomBarHeightPx = it.height }
                .graphicsLayer {
                    translationY = bottomBarHeightPx * barsFraction
                    alpha = 1f - barsFraction
                }
                .then(
                    if (hazeEnabled) {
                        Modifier.hazeBlur(HazeInput.Sources(hazeState), HazeMaterials.thin())
                    } else {
                        Modifier
                    },
                ),
        ) {
            val state = uiState as? WallpaperUiState.Success
            if (state != null) {
                FloatingBottomBar {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            requestSaveToGallery()
                        },
                        enabled = barsInteractive && state.imageFile != null && !state.isSavingToGallery && !state.isDownloadingSelected,
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_save_gallery),
                            contentDescription = "保存到相册",
                            tint = MiuixTheme.colorScheme.onSecondaryVariant,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isSavingToGallery) "保存中…" else "存相册",
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSecondaryVariant,
                        )
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.applyWallpaperNow()
                        },
                        enabled = barsInteractive && state.imageFile != null && !state.isSettingWallpaper && !state.isDownloadingSelected,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        if (state.isSettingWallpaper) {
                            InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "正在设置壁纸…",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_wallpaper),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "设为壁纸",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }

    val successState = uiState as? WallpaperUiState.Success
    val previewFile = successState?.imageFile
    // 全屏预览改为同窗口覆盖层（而非 Dialog 窗口）：进出场走原生感淡入缩放，
    // 且 Android 14+ 预测性返回手势可以直接驱动预览层跟手缩放/位移。
    AnimatedVisibility(
        visible = showFullscreenPreview && previewFile != null,
        enter = fadeIn(tween(280, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(280, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(220, easing = FastOutSlowInEasing)),
    ) {
        if (previewFile != null && successState != null) {
            FullscreenWallpaperOverlay(
                imageFile = previewFile,
                title = successState.currentImage.title,
                backProgress = backProgress,
                backSwipeEdge = backSwipeEdge,
                onDismiss = { showFullscreenPreview = false },
                onApply = {
                    showFullscreenPreview = false
                    viewModel.applyWallpaperNow()
                },
            )
        }
    }
    }
}

@Composable
private fun WallpaperPreviewSection(
    uiState: WallpaperUiState,
    isExpandedWidth: Boolean,
    onRetry: () -> Unit,
    onSelectArchiveIndex: (Int) -> Unit,
    onOpenFullscreen: () -> Unit,
) {
    val previewAspect = if (isExpandedWidth) 16f / 10f else 9f / 14.5f
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val haptic = LocalHapticFeedback.current

    // 星点效果只保留在壁纸预览区，设置区保持干净底色。
    Box(modifier = Modifier.fillMaxWidth()) {
        StarfieldCanvas(modifier = Modifier.matchParentSize())

    AnimatedContent(
        targetState = uiState,
        // 只在状态类别/选中图片变化时转场；保存中、设置中等标志位变化不重播动画。
        contentKey = { state ->
            when (state) {
                is WallpaperUiState.Loading -> "loading"
                is WallpaperUiState.Error -> "error"
                is WallpaperUiState.Success -> "success_${state.selectedIndex}"
            }
        },
        transitionSpec = {
            (fadeIn(tween(300, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.985f, animationSpec = tween(300, easing = FastOutSlowInEasing))) togetherWith
                (fadeOut(tween(220, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(220, easing = FastOutSlowInEasing)))
        },
        label = "wallpaper_state",
    ) { state ->
        when (state) {
            is WallpaperUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(previewAspect),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    ShimmerPlaceholder(
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 22.dp,
                    )
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "正在拉取 Bing 每日高清壁纸…",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            is WallpaperUiState.Error -> {
                val errBg = if (isDark) SemanticErrorBgDark else SemanticErrorBgLight
                val errFg = if (isDark) SemanticErrorDark else SemanticErrorLight
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(previewAspect)
                        .clip(RoundedCornerShape(22.dp))
                        .background(errBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_warning),
                            contentDescription = null,
                            tint = errFg,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = state.message,
                            style = MiuixTheme.textStyles.body2,
                            color = errFg,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        TextButton(
                            text = "重新拉取",
                            onClick = onRetry,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }

            is WallpaperUiState.Success -> {
                val currentImage = state.currentImage
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(previewAspect)
                            .clip(RoundedCornerShape(22.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .clickable(enabled = state.imageFile != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenFullscreen()
                            },
                    ) {
                        if (state.imageFile != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(state.imageFile)
                                    .memoryCacheKey("${state.imageFile.absolutePath}_${state.imageFile.lastModified()}")
                                    .crossfade(true)
                                    .build(),
                                contentDescription = currentImage.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            ShimmerPlaceholder(
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 22.dp,
                            )
                        }

                        if (state.isDownloadingSelected && state.imageFile != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                InfiniteProgressIndicator(modifier = Modifier.size(28.dp))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.45f)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f)),
                                    )
                                ),
                        )

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(18.dp),
                        ) {
                            StatusBadge(
                                text = formatCompactDate(currentImage.endDate),
                                containerColor = Color.Black.copy(alpha = 0.48f),
                                contentColor = Color.White,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = currentImage.title,
                                style = MiuixTheme.textStyles.title3,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (currentImage.copyright.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = currentImage.copyright,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (!state.statusMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = state.statusMessage,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }

                    if (state.archive.size > 1) {
                        Spacer(modifier = Modifier.height(10.dp))
                        SmallTitle(text = "近 8 天星图画廊")
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                        ) {
                            itemsIndexed(state.archive, key = { _, item -> item.stableId }) { index, item ->
                                val selected = index == state.selectedIndex
                                val cardShape = RoundedCornerShape(14.dp)
                                val cardBackground by animateColorAsState(
                                    targetValue = if (selected) {
                                        MiuixTheme.colorScheme.primaryContainer
                                    } else {
                                        MiuixTheme.colorScheme.surfaceContainer
                                    },
                                    animationSpec = tween(220),
                                    label = "gallery_card_background",
                                )
                                val cardBorderColor by animateColorAsState(
                                    targetValue = if (selected) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        Color.Transparent
                                    },
                                    animationSpec = tween(220),
                                    label = "gallery_card_border",
                                )
                                val dateColor by animateColorAsState(
                                    targetValue = if (selected) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    },
                                    animationSpec = tween(220),
                                    label = "gallery_date_color",
                                )
                                val cardScale by animateFloatAsState(
                                    targetValue = if (selected) 1.03f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                    label = "gallery_card_scale",
                                )
                                Column(
                                    modifier = Modifier
                                        .width(128.dp)
                                        .graphicsLayer(scaleX = cardScale, scaleY = cardScale)
                                        .clip(cardShape)
                                        .background(cardBackground)
                                        .border(
                                            BorderStroke(1.25.dp, cardBorderColor),
                                            cardShape,
                                        )
                                        .clickable {
                                            if (!selected) {
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.TextHandleMove,
                                                )
                                            }
                                            onSelectArchiveIndex(index)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = if (index == 0) "今日" else formatCompactDate(item.endDate),
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = dateColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = item.title,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun SettingsAndHealthSection(
    settings: WallpaperSettingsState,
    healthSummary: BackgroundHealthSummary?,
    healthReport: BackgroundHealthReport?,
    onSetAutoChangeOnLaunch: (Boolean) -> Unit,
    onSetDailyAutoUpdate: (Boolean) -> Unit,
    onSetDailyWifiOnly: (Boolean) -> Unit,
    onSetDailyIntervalHours: (Int) -> Unit,
    onSetResolutionMode: (Int) -> Unit,
    onSetWallpaperTarget: (Int) -> Unit,
    onSetPerfLoggingEnabled: (Boolean) -> Unit,
    onSetHazeBlurEnabled: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onPinWidget: () -> Unit,
    onAddTile: () -> Unit,
    onPinShortcut: () -> Unit,
    onTestBackground: () -> Unit,
    onRefreshHealth: () -> Unit,
) {
    val context = LocalContext.current
    val intervalItems = remember { listOf("每 12 小时检查", "每 24 小时检查") }
    val resolutionItems = remember { listOf("官方自适应高清", "UHD 4K 区域裁剪") }
    val targetItems = remember { listOf("桌面 + 锁屏", "仅桌面", "仅锁屏") }

    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(text = "壁纸与定时设置")

        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "启动时静默自动更换",
                summary = "打开应用即秒换今日壁纸并退出（同日 CST 幂等零流量短路）",
                checked = settings.autoChangeOnLaunch,
                onCheckedChange = onSetAutoChangeOnLaunch,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            SwitchPreference(
                title = "每日后台自动更换",
                summary = "零常驻 WorkManager 调度，窗口对齐 00:15 CST 充电/Wi-Fi 时段",
                checked = settings.dailyAutoUpdateEnabled,
                onCheckedChange = onSetDailyAutoUpdate,
            )

            AnimatedVisibility(visible = settings.dailyAutoUpdateEnabled) {
                Column {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "仅在 Wi-Fi 下自动更新",
                        summary = "关闭后允许移动网络后台拉取壁纸",
                        checked = settings.dailyWifiOnly,
                        onCheckedChange = onSetDailyWifiOnly,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    OverlayDropdownPreference(
                        title = "后台检查周期",
                        summary = "对齐 Bing 中国区零点更新，降低早晨视觉滞后",
                        items = intervalItems,
                        selectedIndex = if (settings.dailyIntervalHours <= 12) 0 else 1,
                        onSelectedIndexChange = { idx ->
                            onSetDailyIntervalHours(if (idx == 0) 12 else 24)
                        },
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            OverlayDropdownPreference(
                title = "壁纸清晰度",
                summary = "UHD 模式采用 BitmapRegionDecoder 局部解码，峰值堆 <10MB",
                items = resolutionItems,
                selectedIndex = settings.resolutionMode.coerceIn(0, 1),
                onSelectedIndexChange = onSetResolutionMode,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            OverlayDropdownPreference(
                title = "应用位置",
                summary = "双设采用单次原子 setStream，减少系统取色重绘",
                items = targetItems,
                selectedIndex = settings.wallpaperTarget.coerceIn(0, 2),
                onSelectedIndexChange = onSetWallpaperTarget,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            ArrowPreference(
                title = "本地壁纸缓存",
                summary = "自动滚动清理（10 MB 上限），当前占用 ${settings.cacheSize}，点击立即清理",
                onClick = onClearCache,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            SwitchPreference(
                title = "界面毛玻璃效果",
                summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    "顶栏与底栏实时毛玻璃（Haze），中低端设备可关闭省电"
                } else {
                    "当前系统低于 Android 12，已自动降级为半透明背景"
                },
                checked = settings.hazeBlurEnabled &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                onCheckedChange = onSetHazeBlurEnabled,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            val deviceProfile = remember(context) { DeviceProfileResolver.resolve(context) }
            val deviceSuffix = WallpaperMath.selectBingResolutionSuffix(
                settings.resolutionMode,
                deviceProfile.physicalWidthPx,
                deviceProfile.physicalHeightPx,
                deviceProfile.isTablet,
            )
            BasicComponent(
                title = "屏幕形态与选图策略",
                summary = "${if (deviceProfile.isTablet) "平板" else "手机"}" +
                    "（系统 sw${deviceProfile.smallestWidthDp}dp）· " +
                    "${deviceProfile.physicalWidthPx}×${deviceProfile.physicalHeightPx} · " +
                    "自动选 ${deviceSuffix.removeSuffix(".jpg")}",
                onClick = null,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        SmallTitle(text = "系统快捷入口与工具")

        Card(modifier = Modifier.fillMaxWidth()) {
            ArrowPreference(
                title = "添加桌面小部件",
                summary = "合规豁免 Android 13–17 与澎湃 OS 受限待机分组",
                onClick = onPinWidget,
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            ArrowPreference(
                title = "添加到控制中心磁贴",
                summary = "主动模式零常驻，点击即托管加急 WorkManager 换图",
                onClick = onAddTile,
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            ArrowPreference(
                title = "创建桌面「一键换壁纸」快捷方式",
                summary = "无闪烁快速更换今日壁纸",
                onClick = onPinShortcut,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        BackgroundHealthCard(
            summary = healthSummary,
            report = healthReport,
            perfLoggingEnabled = settings.perfLoggingEnabled,
            onSetPerfLoggingEnabled = onSetPerfLoggingEnabled,
            onExpandOrRefresh = onRefreshHealth,
            onTestBackground = onTestBackground,
            onOpenAppSettings = { BackgroundHealthChecker.openAppDetailsSettings(context) },
            onOpenBatterySettings = { BackgroundHealthChecker.openBatteryOptimizationSettings(context) },
        )

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "寰宇星图 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 纯净无广告",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BackgroundHealthCard(
    summary: BackgroundHealthSummary?,
    report: BackgroundHealthReport?,
    perfLoggingEnabled: Boolean,
    onSetPerfLoggingEnabled: (Boolean) -> Unit,
    onExpandOrRefresh: () -> Unit,
    onTestBackground: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    SmallTitle(text = "后台运行与系统诊断")

    Card(modifier = Modifier.fillMaxWidth()) {
        val collapsedSummary = when {
            summary == null -> "点此展开按需采集系统调度与内存诊断"
            summary.isBackgroundRestricted -> "检测到系统省电限制，点此展开查看优化建议"
            summary.dailyAutoUpdateEnabled ->
                "每日更新已启用 · 桌面小部件 ${summary.activeWidgetCount} 个（点此展开详情）"
            else -> "每日更新未开启 · 桌面小部件 ${summary.activeWidgetCount} 个（点此展开）"
        }

        BasicComponent(
            title = "系统调度健康体检",
            summary = collapsedSummary,
            onClick = {
                val next = !expanded
                expanded = next
                if (next && report == null) {
                    onExpandOrRefresh()
                }
            },
            endActions = {
                Text(
                    text = if (expanded) "收起" else "展开",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            },
        )

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                if (report == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                        Text(
                            text = "正在按需采集 WorkManager / JobScheduler / 待机分桶状态…",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        HealthKeyValueRow("定时任务状态", report.periodicWorkState)
                        HealthKeyValueRow(
                            "后台省电管控",
                            if (report.isBackgroundRestricted) "已被系统限制" else "正常放行",
                        )
                        HealthKeyValueRow(
                            "电池优化豁免",
                            if (report.isIgnoringBatteryOptimizations) "已设为无限制" else "受系统智能省电管控",
                        )
                        HealthKeyValueRow("应用待机分桶", report.appStandbyBucketLabel)
                        HealthKeyValueRow(
                            "活跃桌面小部件",
                            if (report.activeWidgetCount > 0) "${report.activeWidgetCount} 个（已豁免受限桶）"
                            else "0 个（建议添加以豁免受限桶）",
                        )
                        report.lastWorkStopReason?.let { HealthKeyValueRow("上次中断原因", it) }
                        report.lastMemoryLimiterExit?.let { HealthKeyValueRow("内存限额记录", it) }

                        for (diag in report.pendingJobDiagnostics) {
                            Text(
                                text = "• $diag",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }

                        if (report.isXiaomiDevice) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.primaryContainer)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = "澎湃 OS 建议：1) 添加本应用桌面小部件可合法豁免待机冻结；2) 如需极高定时准点率，可在应用详情将省电策略设为「无限制」并允许「自启动」；3) 如锁屏壁纸未变化，请检查是否开启了「锁屏画报」。",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onOpenAppSettings,
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "应用详情/省电",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSecondaryVariant,
                                    maxLines = 1,
                                )
                            }
                            Button(
                                onClick = onOpenBatterySettings,
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "电池优化页",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSecondaryVariant,
                                    maxLines = 1,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onTestBackground,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "触发后台测试",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                )
                            }
                            Button(
                                onClick = onExpandOrRefresh,
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(0.65f),
                            ) {
                                Text(
                                    text = "刷新诊断",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSecondaryVariant,
                                    maxLines = 1,
                                )
                            }
                        }

                        if (report.recentLogs.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "最近执行记录（${report.recentLogs.size} 条）",
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
                            report.recentLogs.take(5).forEach { log ->
                                val statusTag = when {
                                    log.skipped -> "幂等跳过"
                                    log.success -> "成功"
                                    else -> "失败"
                                }
                                Text(
                                    text = "${fmt.format(Date(log.timestampMillis))} [$statusTag · ${log.triggerSource} · ${log.durationMs}ms] ${log.message}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "性能基准日志（Logcat HuanyuPerf）",
                        summary = "默认关闭；开启后输出冷启/扫描/提取吞吐耗时，供真机实测",
                        checked = perfLoggingEnabled,
                        onCheckedChange = onSetPerfLoggingEnabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FullscreenWallpaperOverlay(
    imageFile: File,
    title: String,
    backProgress: Float,
    backSwipeEdge: Int,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var showOverlay by remember { mutableStateOf(true) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    // Pull-down-to-dismiss drag distance (px), only used at scale ~1.
    var dismissY by remember { mutableFloatStateOf(0f) }
    var dismissThresholdHit by remember { mutableStateOf(false) }
    var gestureActive by remember { mutableStateOf(false) }
    var panVelocity by remember { mutableStateOf(Offset.Zero) }
    var lastPanTimeMs by remember { mutableLongStateOf(0L) }
    var animationJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    fun maxOffset(forScale: Float): Offset {
        val extra = (forScale - 1f).coerceAtLeast(0f)
        return Offset(
            x = boxSize.width * extra / 2f,
            y = boxSize.height * extra / 2f,
        )
    }

    fun clampOffset(value: Offset, forScale: Float): Offset {
        val max = maxOffset(forScale)
        return Offset(
            x = value.x.coerceIn(-max.x, max.x),
            y = value.y.coerceIn(-max.y, max.y),
        )
    }

    // Rubber-band resistance past the bounds; springs back on release.
    fun resist(value: Float, max: Float): Float = when {
        value > max -> max + (value - max) * 0.35f
        value < -max -> -max + (value + max) * 0.35f
        else -> value
    }

    fun resistOffset(value: Offset, forScale: Float): Offset {
        val max = maxOffset(forScale)
        return Offset(x = resist(value.x, max.x), y = resist(value.y, max.y))
    }

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    fun animateTransform(
        targetScale: Float,
        targetOffset: Offset,
        targetDismissY: Float = 0f,
    ) {
        cancelAnimation()
        val spec = spring<Float>(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow,
        )
        animationJob = scope.launch {
            launch {
                animate(scale, targetScale, animationSpec = spec) { value, _ ->
                    scale = value
                }
            }
            launch {
                animate(offset.x, targetOffset.x, animationSpec = spec) { value, _ ->
                    offset = Offset(value, offset.y)
                }
            }
            launch {
                animate(offset.y, targetOffset.y, animationSpec = spec) { value, _ ->
                    offset = Offset(offset.x, value)
                }
            }
            launch {
                animate(dismissY, targetDismissY, animationSpec = spec) { value, _ ->
                    dismissY = value
                }
            }
        }
    }

    fun handleGestureEnd() {
        if (!gestureActive) return
        gestureActive = false
        if (dismissY > 240f) {
            dismissThresholdHit = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            currentOnDismiss()
            return
        }
        val settledScale = scale.coerceIn(1f, 3.5f)
        val settledOffset = clampOffset(offset, settledScale)
        when {
            // Pinched past the limits or dragged past the edge: spring back.
            settledScale != scale || settledOffset != offset || dismissY > 0f -> {
                animateTransform(settledScale, settledOffset)
            }
            // Fling: project the release velocity and settle with a spring.
            scale > 1.02f && panVelocity.getDistance() > 120f -> {
                val projected = clampOffset(offset + panVelocity * 0.16f, scale)
                if (projected != offset) {
                    animateTransform(scale, projected)
                }
            }
        }
        panVelocity = Offset.Zero
    }

    val dismissProgress = (dismissY / 700f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = backProgress.coerceIn(0f, 1f)
                val direction = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                scaleX = 1f - 0.08f * p
                scaleY = 1f - 0.08f * p
                translationX = direction * size.width * 0.12f * p
                alpha = 1f - 0.35f * p
            }
            .background(Color.Black.copy(alpha = 1f - dismissProgress * 0.65f))
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showOverlay = !showOverlay },
                    onDoubleTap = { tapOffset ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (scale > 1.1f) {
                            animateTransform(1f, Offset.Zero)
                        } else {
                            val targetScale = 2.2f
                            val center = Offset(
                                boxSize.width / 2f,
                                boxSize.height / 2f,
                            )
                            val focal = tapOffset - center
                            val contentPoint = (focal - offset) / scale
                            val targetOffset = clampOffset(
                                focal - contentPoint * targetScale,
                                targetScale,
                            )
                            animateTransform(targetScale, targetOffset)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val isPinching = abs(zoom - 1f) > 0.001f
                    if (abs(pan.x) + abs(pan.y) > 0.5f || isPinching) {
                        if (!gestureActive) {
                            gestureActive = true
                            cancelAnimation()
                        }
                    }

                    // Track pan velocity for the release fling.
                    val nowMs = System.nanoTime() / 1_000_000L
                    if (!isPinching && scale > 1.02f) {
                        val dtMs = nowMs - lastPanTimeMs
                        if (dtMs in 1L..100L) {
                            val instant = pan * (1000f / dtMs.toFloat())
                            var smoothed = panVelocity * 0.65f + instant * 0.35f
                            val speed = smoothed.getDistance()
                            if (speed > 4500f) {
                                smoothed *= 4500f / speed
                            }
                            panVelocity = smoothed
                        }
                    } else if (isPinching) {
                        panVelocity = Offset.Zero
                    }
                    lastPanTimeMs = nowMs

                    if (!isPinching && scale <= 1.02f &&
                        (dismissY > 0f || (pan.y > 0f && pan.y > abs(pan.x)))
                    ) {
                        // Pull down to dismiss, following the finger.
                        dismissY = (dismissY + pan.y).coerceAtLeast(0f)
                        if (dismissY > 240f && !dismissThresholdHit) {
                            dismissThresholdHit = true
                            haptic.performHapticFeedback(
                                HapticFeedbackType.TextHandleMove,
                            )
                        } else if (dismissY <= 240f) {
                            dismissThresholdHit = false
                        }
                    } else {
                        if (isPinching) {
                            dismissY = 0f
                            dismissThresholdHit = false
                        }
                        val rawScale = scale * zoom
                        val newScale = when {
                            rawScale < 1f ->
                                (1f - (1f - rawScale) * 0.4f).coerceAtLeast(0.82f)
                            rawScale > 3.5f ->
                                (3.5f + (rawScale - 3.5f) * 0.25f).coerceAtMost(3.9f)
                            else -> rawScale
                        }
                        // Keep the content under the pinch centroid anchored
                        // to the fingers instead of scaling around the center.
                        val center = Offset(
                            boxSize.width / 2f,
                            boxSize.height / 2f,
                        )
                        val focal = centroid - center
                        val contentPoint = (focal - offset) / scale
                        val newOffset = focal + pan - contentPoint * newScale
                        scale = newScale
                        offset = resistOffset(newOffset, newScale)
                    }
                }
            }
            .pointerInput(Unit) {
                // Observe finger release without consuming events, so the
                // transform can spring back / fling when the gesture ends.
                awaitPointerEventScope {
                    var wasPressed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val anyPressed = event.changes.any { it.pressed }
                        if (anyPressed) {
                            wasPressed = true
                        } else if (wasPressed) {
                            wasPressed = false
                            handleGestureEnd()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(imageFile)
                .memoryCacheKey("${imageFile.absolutePath}_${imageFile.lastModified()}")
                .crossfade(true)
                .build(),
            contentDescription = title,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale * (1f - dismissProgress * 0.08f),
                    scaleY = scale * (1f - dismissProgress * 0.08f),
                    translationX = offset.x,
                    translationY = offset.y + dismissY,
                ),
            contentScale = ContentScale.Fit,
        )

        AnimatedVisibility(
            visible = showOverlay,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer(alpha = 1f - dismissProgress),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "关闭",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.headline2,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    textAlign = TextAlign.Center,
                )
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        animateTransform(1f, Offset.Zero)
                    }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_zoom_reset),
                        contentDescription = "重置缩放",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showOverlay,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer(alpha = 1f - dismissProgress),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onApply()
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_wallpaper),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "设为当前壁纸",
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun formatCompactDate(raw: String): String {
    if (raw.length != 8) return raw.ifBlank { "今日" }
    return "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}"
}

/**
 * 顶栏/底栏滚动联动进度：0 = 全显，1 = 全隐。
 * 由滚动增量直接驱动（跟手），不走固定时长动画，避免与手势脱节。
 */
private class BarsScrollController {
    var fraction by mutableFloatStateOf(0f)

    fun onScrollDelta(deltaPx: Int, atTop: Boolean, thresholdPx: Float) {
        fraction = if (atTop) {
            0f
        } else {
            (fraction + deltaPx / thresholdPx).coerceIn(0f, 1f)
        }
    }

    fun show() {
        fraction = 0f
    }
}

/**
 * 把一个滚动容器的增量喂给 [BarsScrollController]：
 * 向下滚（value 增大）隐藏顶/底栏，向上滚显示，回到顶部必显。
 * 容器离开组合（如横竖屏/宽窄布局切换）时恢复显示，避免栏停在半隐状态。
 */
@Composable
private fun BarsScrollEffect(
    scrollState: ScrollState,
    controller: BarsScrollController,
) {
    val thresholdPx = with(LocalDensity.current) { 144.dp.toPx() }
    LaunchedEffect(scrollState, controller, thresholdPx) {
        var lastValue = scrollState.value
        try {
            snapshotFlow { scrollState.value }.collect { value ->
                val delta = value - lastValue
                lastValue = value
                if (delta != 0) {
                    controller.onScrollDelta(
                        deltaPx = delta,
                        atTop = value == 0,
                        thresholdPx = thresholdPx,
                    )
                }
            }
        } finally {
            controller.show()
        }
    }
}
