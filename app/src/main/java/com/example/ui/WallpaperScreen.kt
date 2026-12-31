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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.BingImage
import com.example.ui.components.AmbientAtmosphereBackground
import com.example.ui.components.GlassActionBar
import com.example.ui.components.GlassCircleButton
import com.example.ui.components.GlassSurface
import com.example.ui.components.LiquidGlassBackdropState
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusBadge
import com.example.ui.components.liquidGlassBackdrop
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.theme.SemanticErrorDark
import com.example.ui.theme.SyncSystemBars
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

private enum class PreviewMode {
    GALLERY,
    PURE,
    LOCKSCREEN,
}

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
    val scope = rememberCoroutineScope()

    var showSettings by remember { mutableStateOf(false) }
    var showZoomViewer by remember { mutableStateOf(false) }
    var previewMode by remember { mutableStateOf(PreviewMode.GALLERY) }
    var lockClockStyle by remember { mutableIntStateOf(0) } // 0 = 居中大时钟, 1 = 左上杂志时钟

    val successState = uiState as? WallpaperUiState.Success
    val targetPalette = successState?.currentPalette ?: WallpaperPalette.Default

    // 动态感知取色平滑过渡（420ms 丝滑液体渐变）
    val accentColor by animateColorAsState(
        targetValue = targetPalette.accentColor,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "palette_accent",
    )
    val scrimTint by animateColorAsState(
        targetValue = targetPalette.scrimTintColor,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "palette_scrim",
    )
    val glowColor by animateColorAsState(
        targetValue = targetPalette.ambientGlowColor,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "palette_glow",
    )

    // 锁屏预演且壁纸顶部为亮天空/白雪时自动切换深色系统栏图标；其余壁纸态保持纯净白色图标
    val useDarkStatusInLockPreview = previewMode == PreviewMode.LOCKSCREEN && targetPalette.isTopRegionLight
    SyncSystemBars(forceLightIcons = !showSettings && !useDarkStatusInLockPreview)

    // 预测性返回：全屏缩放查看器
    var zoomBackProgress by remember { mutableFloatStateOf(0f) }
    var zoomBackEdge by remember { mutableStateOf(BackEventCompat.EDGE_LEFT) }
    PredictiveBackHandler(enabled = showZoomViewer) { progress ->
        try {
            progress.collect { event ->
                zoomBackProgress = event.progress
                zoomBackEdge = event.swipeEdge
            }
            zoomBackProgress = 0f
            showZoomViewer = false
        } catch (e: CancellationException) {
            zoomBackProgress = 0f
            throw e
        }
    }

    // 预测性返回：设置页
    var settingsBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = showSettings && !showZoomViewer) { progress ->
        try {
            progress.collect { event ->
                settingsBackProgress = event.progress
            }
            settingsBackProgress = 0f
            showSettings = false
        } catch (e: CancellationException) {
            settingsBackProgress = 0f
            throw e
        }
    }

    // 预测性返回：退出纯画布或锁屏预演态回到画廊主界面
    PredictiveBackHandler(enabled = !showSettings && !showZoomViewer && previewMode != PreviewMode.GALLERY) { progress ->
        try {
            progress.collect { /* system gesture progress */ }
            previewMode = PreviewMode.GALLERY
        } catch (e: CancellationException) {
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

    // 实时 AGSL 液态玻璃背景捕获层（零第三方模糊库，单 GPU 纹理供所有悬浮玻璃透镜折射）
    val backdropState = rememberLiquidGlassBackdropState()
    val liquidGlassEnabled = settings.hazeBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var activePagerInvalidator by remember { mutableStateOf<() -> Unit>({}) }

    // 自动消隐悬浮提示胶囊
    var activeToast by remember { mutableStateOf<String?>(null) }
    val rawStatus = successState?.statusMessage
    val isBusy = successState?.isSettingWallpaper == true || successState?.isSavingToGallery == true
    LaunchedEffect(rawStatus, isBusy) {
        if (!rawStatus.isNullOrBlank()) {
            activeToast = rawStatus
            if (!isBusy) {
                delay(3200)
                activeToast = null
            }
        } else {
            activeToast = null
        }
    }

    val isGalleryHudVisible = previewMode == PreviewMode.GALLERY

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D14)),
    ) {
        // 1. 全屏沉浸式壁纸画布（零开销 GPU 视差景深 + 轻点切纯画布 + 双击原图缩放）
        when (val state = uiState) {
            is WallpaperUiState.Loading -> {
                FullScreenLoadingState(glowColor = glowColor, deepColor = scrimTint)
            }

            is WallpaperUiState.Error -> {
                FullScreenErrorState(
                    message = state.message,
                    glowColor = glowColor,
                    deepColor = scrimTint,
                    onRetry = { viewModel.loadArchive(forceRefreshImage = true) },
                )
            }

            is WallpaperUiState.Success -> {
                val pagerState = rememberPagerState(
                    initialPage = state.selectedIndex.coerceIn(0, (state.archive.size - 1).coerceAtLeast(0)),
                    pageCount = { state.archive.size },
                )

                LaunchedEffect(pagerState) {
                    snapshotFlow { pagerState.settledPage }
                        .distinctUntilChanged()
                        .collect { page ->
                            viewModel.selectArchiveIndex(page)
                        }
                }

                LaunchedEffect(state.selectedIndex, state.archive.size) {
                    val target = state.selectedIndex.coerceIn(0, (state.archive.size - 1).coerceAtLeast(0))
                    if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
                        pagerState.animateScrollToPage(target)
                    }
                }

                val pagerInvalidator: () -> Unit = remember(pagerState) {
                    {
                        @Suppress("UNUSED_EXPRESSION")
                        pagerState.currentPage
                        @Suppress("UNUSED_EXPRESSION")
                        pagerState.currentPageOffsetFraction
                    }
                }
                LaunchedEffect(pagerInvalidator) {
                    activePagerInvalidator = pagerInvalidator
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassBackdrop(backdropState, enabled = liquidGlassEnabled)
                        .pointerInput(previewMode) {
                            detectTapGestures(
                                onTap = {
                                    previewMode = when (previewMode) {
                                        PreviewMode.GALLERY -> PreviewMode.PURE
                                        PreviewMode.PURE -> PreviewMode.GALLERY
                                        PreviewMode.LOCKSCREEN -> PreviewMode.GALLERY
                                    }
                                },
                                onDoubleTap = {
                                    if (state.imageFile != null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showZoomViewer = true
                                    }
                                },
                            )
                        },
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 0,
                        key = { index -> state.archive[index].stableId },
                    ) { pageIndex ->
                        val item = state.archive[pageIndex]
                        val localFile = state.cachedFiles[item.stableId]
                            ?: if (pageIndex == state.selectedIndex) state.imageFile else null

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(0.dp)),
                        ) {
                            // 仅在 draw 阶段通过 graphicsLayer 读取 pageOffset，滑动时零重组 120Hz 视差
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(localFile ?: item.thumbnailUrl)
                                    .memoryCacheKey(
                                        if (localFile != null) {
                                            "${localFile.absolutePath}_${localFile.lastModified()}"
                                        } else {
                                            "thumb_${item.stableId}"
                                        },
                                    )
                                    .crossfade(true)
                                    .build(),
                                contentDescription = item.title,
                                onSuccess = { backdropState.invalidate() },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val pageOffset = (pagerState.currentPage - pageIndex) +
                                            pagerState.currentPageOffsetFraction
                                        val clamped = pageOffset.coerceIn(-1f, 1f)
                                        val absOffset = abs(clamped)
                                        translationX = clamped * size.width * 0.28f
                                        val s = 1f + absOffset * 0.04f
                                        scaleX = s
                                        scaleY = s
                                        alpha = 1f - absOffset * 0.24f
                                    },
                                contentScale = ContentScale.Crop,
                            )

                            if (pageIndex == state.selectedIndex && state.isDownloadingSelected) {
                                GlassSurface(
                                    cornerRadius = 18.dp,
                                    tintColor = scrimTint,
                                    fillAlpha = 0.56f,
                                    modifier = Modifier.align(Alignment.Center),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "正在加载高清原图…",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 顶部轻量化同源暗角（仅 115dp，保护状态栏和顶栏按钮清晰度）
                    AnimatedVisibility(
                        visible = isGalleryHudVisible,
                        enter = fadeIn(tween(240)),
                        exit = fadeOut(tween(180)),
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(115.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to scrimTint.copy(alpha = 0.52f),
                                            0.55f to scrimTint.copy(alpha = 0.16f),
                                            1.0f to Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                    }

                    // 底部 44% 屏高非线性大气渐晕（使用壁纸提取深影色替代死黑，保留中段画面通透度）
                    AnimatedVisibility(
                        visible = isGalleryHudVisible,
                        enter = fadeIn(tween(260)),
                        exit = fadeOut(tween(200)),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.45f)
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Transparent,
                                            0.26f to scrimTint.copy(alpha = 0.16f),
                                            0.54f to scrimTint.copy(alpha = 0.50f),
                                            0.80f to scrimTint.copy(alpha = 0.78f),
                                            1.0f to scrimTint.copy(alpha = 0.90f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }

                // 2. 画册级底部信息层 + 8 天缩略图画廊 + 动态同源色玻璃操作底栏
                AnimatedVisibility(
                    visible = isGalleryHudVisible,
                    enter = fadeIn(tween(240)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 4 },
                    exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 4 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    val activeIndex = pagerState.currentPage.coerceIn(0, state.archive.lastIndex)
                    val currentImage = state.archive[activeIndex]
                    val resolutionLabel = if (settings.resolutionMode == 1) "4K UHD" else "高清"

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            // 排版分层与平滑文字转场
                            AnimatedContent(
                                targetState = Pair(activeIndex, currentImage),
                                contentKey = { (_, img) -> img.stableId },
                                transitionSpec = {
                                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                                        slideInVertically(tween(260, easing = FastOutSlowInEasing)) { 14 }) togetherWith
                                        (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -10 })
                                },
                                label = "editorial_caption_transition",
                            ) { (idx, img) ->
                                val parsed = remember(img.copyright) {
                                    WallpaperAesthetics.parseBingCopyright(img.copyright)
                                }
                                val titleShadow = remember {
                                    Shadow(
                                        color = Color.Black.copy(alpha = 0.48f),
                                        offset = Offset(0f, 2f),
                                        blurRadius = 12f,
                                    )
                                }
                                val bodyShadow = remember {
                                    Shadow(
                                        color = Color.Black.copy(alpha = 0.42f),
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 8f,
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        StatusBadge(
                                            text = if (idx == 0) {
                                                "今日 · ${formatCompactDate(img.endDate)}"
                                            } else {
                                                formatCompactDate(img.endDate)
                                            },
                                            containerColor = scrimTint.copy(alpha = 0.48f),
                                            contentColor = Color.White,
                                        )
                                        StatusBadge(
                                            text = resolutionLabel,
                                            containerColor = accentColor.copy(alpha = 0.90f),
                                            contentColor = Color.White,
                                            highlightAlpha = 0.48f,
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = img.title,
                                        style = MiuixTheme.textStyles.title2.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.4).sp,
                                            shadow = titleShadow,
                                        ),
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )

                                    if (parsed.story.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Text(
                                            text = parsed.story,
                                            style = MiuixTheme.textStyles.footnote1.copy(
                                                lineHeight = 19.sp,
                                                shadow = bodyShadow,
                                            ),
                                            color = Color.White.copy(alpha = 0.90f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    if (parsed.credit.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = parsed.credit,
                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                fontSize = 11.sp,
                                                letterSpacing = 0.2.sp,
                                            ),
                                            color = Color.White.copy(alpha = 0.58f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            // 近 8 天实图缩略图画廊条（选中态带动态同源主色外晕与高光白框）
                            if (state.archive.size > 1) {
                                Spacer(modifier = Modifier.height(14.dp))
                                ArchiveThumbnailStrip(
                                    archive = state.archive,
                                    cachedFiles = state.cachedFiles,
                                    selectedIndex = activeIndex,
                                    accentColor = accentColor,
                                    onSelect = { index ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                        viewModel.selectArchiveIndex(index)
                                    },
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // 实时 AGSL 液态玻璃主操作底栏（折射下方壁纸 + 边缘 RGB 色散 + Glisse 高光棱线）
                            GlassActionBar(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                tintColor = scrimTint,
                                backdropState = backdropState,
                                liquidGlassEnabled = liquidGlassEnabled,
                                invalidationReader = pagerInvalidator,
                            ) {
                                // 查看原图缩放
                                GlassCircleButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showZoomViewer = true
                                    },
                                    enabled = state.imageFile != null,
                                    size = 46.dp,
                                    tintColor = scrimTint,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_zoom_reset),
                                        contentDescription = "原图缩放查看",
                                        tint = Color.White.copy(alpha = if (state.imageFile != null) 0.95f else 0.4f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                // 存相册
                                SpecularSecondaryPillButton(
                                    enabled = state.imageFile != null && !state.isSavingToGallery && !state.isDownloadingSelected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        requestSaveToGallery()
                                    },
                                ) {
                                    if (state.isSavingToGallery) {
                                        InfiniteProgressIndicator(modifier = Modifier.size(16.dp))
                                    } else {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_save_gallery),
                                            contentDescription = "保存到相册",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (state.isSavingToGallery) "保存中" else "存相册",
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }

                                // 动态同源色「设为壁纸」光学主按钮
                                SpecularPrimaryButton(
                                    accentColor = accentColor,
                                    enabled = state.imageFile != null && !state.isSettingWallpaper && !state.isDownloadingSelected,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.applyWallpaperNow()
                                    },
                                ) {
                                    if (state.isSettingWallpaper) {
                                        InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "正在应用…",
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_wallpaper),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "设为壁纸",
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. 锁屏时钟实景预演层（所见即所得，自动适配顶部亮暗反色，支持双风格切换）
                AnimatedVisibility(
                    visible = previewMode == PreviewMode.LOCKSCREEN,
                    enter = fadeIn(tween(280, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LockScreenLivePreviewOverlay(
                        isTopRegionLight = targetPalette.isTopRegionLight,
                        accentColor = accentColor,
                        scrimTint = scrimTint,
                        glowColor = glowColor,
                        clockStyle = lockClockStyle,
                        canApply = state.imageFile != null && !state.isSettingWallpaper && !state.isDownloadingSelected,
                        isApplying = state.isSettingWallpaper,
                        backdropState = backdropState,
                        liquidGlassEnabled = liquidGlassEnabled,
                        invalidationReader = pagerInvalidator,
                        onToggleStyle = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lockClockStyle = (lockClockStyle + 1) % 2
                        },
                        onApply = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.applyWallpaperNow()
                        },
                        onExit = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            previewMode = PreviewMode.GALLERY
                        },
                    )
                }
            }
        }

        // 4. 悬浮液态玻璃极简顶栏（实时折射顶部壁纸，按压呈现水滴微胀与触点高光）
        AnimatedVisibility(
            visible = isGalleryHudVisible || uiState !is WallpaperUiState.Success,
            enter = fadeIn(tween(220)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassSurface(
                    cornerRadius = 22.dp,
                    tintColor = scrimTint,
                    backdropState = backdropState,
                    liquidGlassEnabled = liquidGlassEnabled,
                    invalidationReader = activePagerInvalidator,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "寰宇星图",
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        if (successState != null && successState.archive.size > 1) {
                            Text(
                                text = "${successState.selectedIndex + 1}/${successState.archive.size}",
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (successState != null) {
                        GlassCircleButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                previewMode = PreviewMode.LOCKSCREEN
                            },
                            tintColor = scrimTint,
                            backdropState = backdropState,
                            liquidGlassEnabled = liquidGlassEnabled,
                            invalidationReader = activePagerInvalidator,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lock_preview),
                                contentDescription = "锁屏实景预演",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    GlassCircleButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadArchive(forceRefreshImage = true)
                        },
                        enabled = !isRefreshing,
                        tintColor = scrimTint,
                        backdropState = backdropState,
                        liquidGlassEnabled = liquidGlassEnabled,
                        invalidationReader = activePagerInvalidator,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "刷新壁纸",
                            tint = Color.White,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(refreshRotation),
                        )
                    }

                    GlassCircleButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showSettings = true
                        },
                        tintColor = scrimTint,
                        backdropState = backdropState,
                        liquidGlassEnabled = liquidGlassEnabled,
                        invalidationReader = activePagerInvalidator,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tune),
                            contentDescription = "打开设置",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // 5. 悬浮液态玻璃状态提示胶囊
        AnimatedVisibility(
            visible = !activeToast.isNullOrBlank() && !showSettings,
            enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it / 2 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 20.dp, end = 20.dp),
        ) {
            GlassSurface(
                cornerRadius = 18.dp,
                tintColor = scrimTint,
                fillAlpha = 0.72f,
                liquidTintAlpha = 0.34f,
                backdropState = backdropState,
                liquidGlassEnabled = liquidGlassEnabled,
                invalidationReader = activePagerInvalidator,
            ) {
                Text(
                    text = activeToast.orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }

        // 6. 独立设置页（Miuix Scaffold 承载）
        AnimatedVisibility(
            visible = showSettings,
            enter = slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(220)),
            exit = slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(180)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = settingsBackProgress.coerceIn(0f, 1f)
                        translationX = size.width * 0.16f * p
                        alpha = 1f - 0.35f * p
                    },
            ) {
                SettingsScreen(
                    settings = settings,
                    healthSummary = healthSummary,
                    healthReport = healthReport,
                    onBack = { showSettings = false },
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
            }
        }

        // 7. 原图手势缩放查看器
        val previewFile = successState?.imageFile
        AnimatedVisibility(
            visible = showZoomViewer && previewFile != null,
            enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(200, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.96f, animationSpec = tween(200, easing = FastOutSlowInEasing)),
        ) {
            if (previewFile != null) {
                FullscreenWallpaperOverlay(
                    imageFile = previewFile,
                    image = successState.currentImage,
                    accentColor = accentColor,
                    scrimTint = scrimTint,
                    backProgress = zoomBackProgress,
                    backSwipeEdge = zoomBackEdge,
                    onDismiss = { showZoomViewer = false },
                    onApply = {
                        showZoomViewer = false
                        viewModel.applyWallpaperNow()
                    },
                )
            }
        }
    }
}

/**
 * 锁屏实时预览层：居中大时钟 / 左上杂志时钟双风格切换，自动感知壁纸顶部明暗反色。
 */
@Composable
private fun LockScreenLivePreviewOverlay(
    isTopRegionLight: Boolean,
    accentColor: Color,
    scrimTint: Color,
    glowColor: Color,
    clockStyle: Int,
    canApply: Boolean,
    isApplying: Boolean,
    backdropState: LiquidGlassBackdropState,
    liquidGlassEnabled: Boolean,
    invalidationReader: () -> Unit,
    onToggleStyle: () -> Unit,
    onApply: () -> Unit,
    onExit: () -> Unit,
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val date = remember(nowMillis) { Date(nowMillis) }
    val timeText = remember(nowMillis) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(date) }
    val hourText = remember(nowMillis) { SimpleDateFormat("HH", Locale.getDefault()).format(date) }
    val minuteText = remember(nowMillis) { SimpleDateFormat("mm", Locale.getDefault()).format(date) }
    val dateLine = remember(nowMillis) {
        SimpleDateFormat("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE).format(date)
    }

    val clockPrimaryColor = if (isTopRegionLight) Color(0xFF151924) else Color.White
    val clockSecondaryColor = if (isTopRegionLight) {
        Color(0xFF151924).copy(alpha = 0.78f)
    } else {
        Color.White.copy(alpha = 0.88f)
    }
    val clockShadow = remember(isTopRegionLight, glowColor) {
        if (isTopRegionLight) {
            Shadow(color = Color.White.copy(alpha = 0.55f), offset = Offset(0f, 1f), blurRadius = 10f)
        } else {
            Shadow(color = glowColor.copy(alpha = 0.35f), offset = Offset(0f, 4f), blurRadius = 24f)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 点击时钟区直接切换居中/杂志风格
        AnimatedContent(
            targetState = clockStyle,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260))) togetherWith
                    (fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
            },
            label = "lockscreen_clock_style",
            modifier = Modifier
                .align(if (clockStyle == 0) Alignment.TopCenter else Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 28.dp, end = 28.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleStyle,
                ),
        ) { style ->
            if (style == 0) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = dateLine,
                        style = MiuixTheme.textStyles.body1.copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.2.sp,
                            shadow = clockShadow,
                        ),
                        color = clockSecondaryColor,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = timeText,
                        style = TextStyle(
                            fontSize = 86.sp,
                            lineHeight = 90.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-2.5).sp,
                            shadow = clockShadow,
                        ),
                        color = clockPrimaryColor,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(112.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accentColor),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = dateLine,
                            style = MiuixTheme.textStyles.footnote1.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp,
                                shadow = clockShadow,
                            ),
                            color = clockSecondaryColor,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$hourText\n$minuteText",
                            style = TextStyle(
                                fontSize = 66.sp,
                                lineHeight = 64.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.5).sp,
                                shadow = clockShadow,
                            ),
                            color = clockPrimaryColor,
                        )
                    }
                }
            }
        }

        // 底部轻量化液态玻璃锁屏预演控制胶囊
        GlassSurface(
            cornerRadius = 26.dp,
            tintColor = scrimTint,
            fillAlpha = 0.54f,
            liquidTintAlpha = 0.20f,
            backdropState = backdropState,
            liquidGlassEnabled = liquidGlassEnabled,
            invalidationReader = invalidationReader,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 22.dp, start = 20.dp, end = 20.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(19.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onToggleStyle)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = if (clockStyle == 0) "杂志时钟" else "居中时钟",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(19.dp))
                        .background(accentColor.copy(alpha = if (canApply) 0.96f else 0.45f))
                        .clickable(enabled = canApply, onClick = onApply)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = if (isApplying) "应用中…" else "设为壁纸",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(19.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = onExit)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "退出",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpecularPrimaryButton(
    accentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "primary_btn_scale",
    )
    val shape = RoundedCornerShape(23.dp)

    Row(
        modifier = modifier
            .height(46.dp)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(shape)
            .background(accentColor.copy(alpha = if (enabled) 0.96f else 0.42f))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (enabled) 0.22f else 0.06f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.14f),
                    ),
                ),
            )
            .border(
                BorderStroke(
                    0.85.dp,
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (enabled) 0.50f else 0.18f),
                            Color.White.copy(alpha = 0.12f),
                        ),
                    ),
                ),
                shape,
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun SpecularSecondaryPillButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "secondary_btn_scale",
    )
    val shape = RoundedCornerShape(23.dp)

    Row(
        modifier = modifier
            .height(46.dp)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(shape)
            .background(Color.White.copy(alpha = if (enabled) 0.17f else 0.08f))
            .border(
                BorderStroke(
                    0.75.dp,
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.10f),
                        ),
                    ),
                ),
                shape,
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun ArchiveThumbnailStrip(
    archive: List<BingImage>,
    cachedFiles: Map<String, File>,
    selectedIndex: Int,
    accentColor: Color,
    onSelect: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current

    LaunchedEffect(selectedIndex) {
        if (selectedIndex in archive.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        itemsIndexed(archive, key = { _, item -> item.stableId }) { index, item ->
            val selected = index == selectedIndex
            val shape = RoundedCornerShape(14.dp)
            val borderColor by animateColorAsState(
                targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                animationSpec = tween(220),
                label = "thumb_border",
            )
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.06f else 1.0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "thumb_scale",
            )

            val cachedThumb = cachedFiles[item.stableId]
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(54.dp)
                    .graphicsLayer(scaleX = scale, scaleY = scale)
                    .clip(shape)
                    .background(if (selected) accentColor.copy(alpha = 0.35f) else Color(0xFF141A26))
                    .border(BorderStroke(if (selected) 2.dp else 0.75.dp, borderColor), shape)
                    .clickable { onSelect(index) },
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(cachedThumb ?: item.thumbnailUrl)
                        .memoryCacheKey(
                            if (cachedThumb != null) {
                                "thumb_file_${cachedThumb.absolutePath}_${cachedThumb.lastModified()}"
                            } else {
                                "thumb_${item.stableId}"
                            },
                        )
                        .size(240, 180)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = if (selected) 0.42f else 0.64f),
                                ),
                            ),
                        ),
                )

                Text(
                    text = if (index == 0) "今日" else formatShortMonthDay(item.endDate),
                    style = MiuixTheme.textStyles.footnote2,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun FullScreenLoadingState(
    glowColor: Color,
    deepColor: Color,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        ShimmerPlaceholder(modifier = Modifier.fillMaxSize())
        AmbientAtmosphereBackground(
            glowColor = glowColor,
            deepColor = deepColor.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfiniteProgressIndicator(modifier = Modifier.size(30.dp))
            Text(
                text = "正在拉取 Bing 每日高清壁纸…",
                style = MiuixTheme.textStyles.body2,
                color = Color.White.copy(alpha = 0.84f),
            )
        }
    }
}

@Composable
private fun FullScreenErrorState(
    message: String,
    glowColor: Color,
    deepColor: Color,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        AmbientAtmosphereBackground(
            glowColor = glowColor,
            deepColor = deepColor,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(28.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_warning),
                contentDescription = null,
                tint = SemanticErrorDark,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = message,
                style = MiuixTheme.textStyles.body1,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            TextButton(
                text = "重新拉取",
                onClick = onRetry,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun FullscreenWallpaperOverlay(
    imageFile: File,
    image: BingImage,
    accentColor: Color,
    scrimTint: Color,
    backProgress: Float,
    backSwipeEdge: Int,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var showOverlay by remember { mutableStateOf(true) }
    var fillScreen by remember { mutableStateOf(true) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dismissY by remember { mutableFloatStateOf(0f) }
    var dismissThresholdHit by remember { mutableStateOf(false) }
    var gestureActive by remember { mutableStateOf(false) }
    var panVelocity by remember { mutableStateOf(Offset.Zero) }
    var lastPanTimeMs by remember { mutableLongStateOf(0L) }
    var animationJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val parsed = remember(image.copyright) { WallpaperAesthetics.parseBingCopyright(image.copyright) }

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
            settledScale != scale || settledOffset != offset || dismissY > 0f -> {
                animateTransform(settledScale, settledOffset)
            }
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
                            val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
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
                        dismissY = (dismissY + pan.y).coerceAtLeast(0f)
                        if (dismissY > 240f && !dismissThresholdHit) {
                            dismissThresholdHit = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                            rawScale < 1f -> (1f - (1f - rawScale) * 0.4f).coerceAtLeast(0.82f)
                            rawScale > 3.5f -> (3.5f + (rawScale - 3.5f) * 0.25f).coerceAtMost(3.9f)
                            else -> rawScale
                        }
                        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                        val focal = centroid - center
                        val contentPoint = (focal - offset) / scale
                        val newOffset = focal + pan - contentPoint * newScale
                        scale = newScale
                        offset = resistOffset(newOffset, newScale)
                    }
                }
            }
            .pointerInput(Unit) {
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
            contentDescription = image.title,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale * (1f - dismissProgress * 0.08f),
                    scaleY = scale * (1f - dismissProgress * 0.08f),
                    translationX = offset.x,
                    translationY = offset.y + dismissY,
                ),
            contentScale = if (fillScreen) ContentScale.Crop else ContentScale.Fit,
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
                            listOf(scrimTint.copy(alpha = 0.72f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCircleButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    },
                    size = 42.dp,
                    tintColor = scrimTint,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "关闭",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassSurface(
                        cornerRadius = 20.dp,
                        tintColor = scrimTint,
                        modifier = Modifier.clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fillScreen = !fillScreen
                            animateTransform(1f, Offset.Zero)
                        },
                    ) {
                        Text(
                            text = if (fillScreen) "全屏铺满" else "完整原图",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }

                    GlassCircleButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            animateTransform(1f, Offset.Zero)
                        },
                        size = 42.dp,
                        tintColor = scrimTint,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_zoom_reset),
                            contentDescription = "重置缩放",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.35f to scrimTint.copy(alpha = 0.56f),
                                1.0f to scrimTint.copy(alpha = 0.90f),
                            ),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
            ) {
                Text(
                    text = image.title,
                    style = MiuixTheme.textStyles.title3,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                if (parsed.story.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = parsed.story,
                        style = MiuixTheme.textStyles.footnote1,
                        color = Color.White.copy(alpha = 0.88f),
                    )
                }
                if (parsed.credit.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = parsed.credit,
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.58f),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                SpecularPrimaryButton(
                    accentColor = accentColor,
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onApply()
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_wallpaper),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "设为当前壁纸",
                        style = MiuixTheme.textStyles.body1,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun formatCompactDate(raw: String): String {
    if (raw.length != 8) return raw.ifBlank { "今日" }
    return "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}"
}

private fun formatShortMonthDay(raw: String): String {
    if (raw.length != 8) return raw.ifBlank { "今日" }
    return "${raw.substring(4, 6)}/${raw.substring(6, 8)}"
}
