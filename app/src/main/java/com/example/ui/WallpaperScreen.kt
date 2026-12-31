package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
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
import com.example.R
import com.example.data.BingImage
import com.example.ui.components.GlassActionBar
import com.example.ui.components.GlassCircleButton
import com.example.ui.components.GlassSurface
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StarfieldCanvas
import com.example.ui.components.StatusBadge
import com.example.ui.theme.SemanticErrorDark
import com.example.ui.theme.SyncSystemBars
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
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
    val scope = rememberCoroutineScope()

    var showSettings by remember { mutableStateOf(false) }
    var showZoomViewer by remember { mutableStateOf(false) }
    var hudVisible by remember { mutableStateOf(true) }

    // 全屏壁纸页保持白色状态栏/导航栏图标；进入设置页时交由 Miuix 主题明暗自动适配
    SyncSystemBars(forceLightIcons = !showSettings)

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

    val hazeState = rememberHazeState()
    val hazeEnabled = settings.hazeBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassSurfaceModifier = if (hazeEnabled) {
        Modifier.hazeBlur(HazeInput.Sources(hazeState), HazeMaterials.thin())
    } else {
        Modifier
    }

    val successState = uiState as? WallpaperUiState.Success

    // 自动消隐的悬浮状态提示胶囊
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D14)),
    ) {
        // 1. 全屏沉浸式壁纸主画布（支持左右滑动切换近 8 天壁纸，轻点隐藏/显示 HUD）
        when (val state = uiState) {
            is WallpaperUiState.Loading -> {
                FullScreenLoadingState()
            }

            is WallpaperUiState.Error -> {
                FullScreenErrorState(
                    message = state.message,
                    onRetry = { viewModel.loadArchive(forceRefreshImage = true) },
                )
            }

            is WallpaperUiState.Success -> {
                val pagerState = rememberPagerState(
                    initialPage = state.selectedIndex.coerceIn(0, (state.archive.size - 1).coerceAtLeast(0)),
                    pageCount = { state.archive.size },
                )

                // Pager 滑动 -> 同步 ViewModel
                LaunchedEffect(pagerState) {
                    snapshotFlow { pagerState.settledPage }
                        .distinctUntilChanged()
                        .collect { page ->
                            viewModel.selectArchiveIndex(page)
                        }
                }

                // 外部选中（例如点击底部缩略图条或刷新重置）-> 同步 Pager
                LaunchedEffect(state.selectedIndex, state.archive.size) {
                    val target = state.selectedIndex.coerceIn(0, (state.archive.size - 1).coerceAtLeast(0))
                    if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
                        pagerState.animateScrollToPage(target)
                    }
                }

                // 全屏壁纸背景源（提供给 Haze 毛玻璃采样）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (hazeEnabled) Modifier.hazeSource(hazeState) else Modifier)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    hudVisible = !hudVisible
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

                        Box(modifier = Modifier.fillMaxSize()) {
                            // 优先直接读本地缓存原图（0 网络）；未下载时仅复用已缓存的小缩略图占位，避免与原图重复拉取网络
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
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )

                            if (pageIndex == state.selectedIndex && state.isDownloadingSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                ) {
                                    Row(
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

                    // 顶部柔和暗角：保证状态栏与顶栏图标在浅色天空壁纸上同样清晰
                    AnimatedVisibility(
                        visible = hudVisible,
                        enter = fadeIn(tween(220)),
                        exit = fadeOut(tween(180)),
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.56f),
                                            Color.Black.copy(alpha = 0.18f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                    }

                    // 底部电影级渐变遮罩：承托全屏壁纸标题、故事简介、画廊条与操作底栏
                    AnimatedVisibility(
                        visible = hudVisible,
                        enter = fadeIn(tween(240)),
                        exit = fadeOut(tween(200)),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.56f)
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Transparent,
                                            0.32f to Color.Black.copy(alpha = 0.36f),
                                            0.68f to Color.Black.copy(alpha = 0.72f),
                                            1.0f to Color.Black.copy(alpha = 0.88f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }

                // 2. 悬浮底部信息层：完整壁纸标题 + 版权故事 + 近 8 天缩略图画廊 + 玻璃底栏
                AnimatedVisibility(
                    visible = hudVisible,
                    enter = fadeIn(tween(240)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 4 },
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
                            // 完整壁纸标题与说明区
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
                                        text = if (activeIndex == 0) {
                                            "今日 · ${formatCompactDate(currentImage.endDate)}"
                                        } else {
                                            formatCompactDate(currentImage.endDate)
                                        },
                                        containerColor = Color.White.copy(alpha = 0.18f),
                                        contentColor = Color.White,
                                    )
                                    StatusBadge(
                                        text = resolutionLabel,
                                        containerColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.78f),
                                        contentColor = Color.White,
                                        borderColor = Color.White.copy(alpha = 0.25f),
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = currentImage.title,
                                    style = MiuixTheme.textStyles.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                if (currentImage.copyright.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = currentImage.copyright,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = Color.White.copy(alpha = 0.82f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            // 近 8 天可视化缩略图画廊条
                            if (state.archive.size > 1) {
                                Spacer(modifier = Modifier.height(14.dp))
                                ArchiveThumbnailStrip(
                                    archive = state.archive,
                                    cachedFiles = state.cachedFiles,
                                    selectedIndex = activeIndex,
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

                            // 底部悬浮玻璃操作胶囊
                            GlassActionBar(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                surfaceModifier = glassSurfaceModifier,
                            ) {
                                // 查看原图缩放
                                GlassCircleButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showZoomViewer = true
                                    },
                                    enabled = state.imageFile != null,
                                    size = 46.dp,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_zoom_reset),
                                        contentDescription = "原图缩放查看",
                                        tint = Color.White.copy(alpha = if (state.imageFile != null) 0.95f else 0.4f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                // 存相册
                                Box(
                                    modifier = Modifier
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(23.dp))
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .border(
                                            BorderStroke(0.75.dp, Color.White.copy(alpha = 0.20f)),
                                            RoundedCornerShape(23.dp),
                                        )
                                        .clickable(
                                            enabled = state.imageFile != null && !state.isSavingToGallery && !state.isDownloadingSelected,
                                        ) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            requestSaveToGallery()
                                        }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                                        Text(
                                            text = if (state.isSavingToGallery) "保存中" else "存相册",
                                            style = MiuixTheme.textStyles.body2,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                        )
                                    }
                                }

                                // 主按钮：设为壁纸
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.applyWallpaperNow()
                                    },
                                    enabled = state.imageFile != null && !state.isSettingWallpaper && !state.isDownloadingSelected,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                ) {
                                    if (state.isSettingWallpaper) {
                                        InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "正在应用…",
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.onPrimary,
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_wallpaper),
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp),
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
                }
            }
        }

        // 3. 悬浮极简顶栏（始终位于状态栏下方，轻点壁纸可隐藏）
        AnimatedVisibility(
            visible = hudVisible || uiState !is WallpaperUiState.Success,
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
                    shape = RoundedCornerShape(22.dp),
                    surfaceModifier = glassSurfaceModifier,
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

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCircleButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadArchive(forceRefreshImage = true)
                        },
                        enabled = !isRefreshing,
                        surfaceModifier = glassSurfaceModifier,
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
                        surfaceModifier = glassSurfaceModifier,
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

        // 4. 悬浮状态提示胶囊（顶栏正下方，不挤压页面布局）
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
                shape = RoundedCornerShape(18.dp),
                containerColor = Color.Black.copy(alpha = 0.68f),
                surfaceModifier = glassSurfaceModifier,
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

        // 5. 独立设置页（Miuix Scaffold 承载，下拉菜单 100% 正常展开，滚动零留白）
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

        // 6. 原图手势缩放查看器（全屏无裁剪细节审视，带完整标题与版权信息）
        val previewFile = successState?.imageFile
        AnimatedVisibility(
            visible = showZoomViewer && previewFile != null,
            enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(200, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.96f, animationSpec = tween(200, easing = FastOutSlowInEasing)),
        ) {
            if (previewFile != null && successState != null) {
                FullscreenWallpaperOverlay(
                    imageFile = previewFile,
                    image = successState.currentImage,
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

@Composable
private fun ArchiveThumbnailStrip(
    archive: List<BingImage>,
    cachedFiles: Map<String, File>,
    selectedIndex: Int,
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
                targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.24f),
                animationSpec = tween(220),
                label = "thumb_border",
            )
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.05f else 1.0f,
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
                    .background(Color(0xFF1A2030))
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
                                    Color.Black.copy(alpha = if (selected) 0.45f else 0.65f),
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
private fun FullScreenLoadingState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        ShimmerPlaceholder(modifier = Modifier.fillMaxSize())
        StarfieldCanvas(modifier = Modifier.fillMaxSize())
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfiniteProgressIndicator(modifier = Modifier.size(30.dp))
            Text(
                text = "正在拉取 Bing 每日高清壁纸…",
                style = MiuixTheme.textStyles.body2,
                color = Color.White.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun FullScreenErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E121B)),
        contentAlignment = Alignment.Center,
    ) {
        StarfieldCanvas(modifier = Modifier.fillMaxSize())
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

        // 顶部栏：关闭 + 铺满/完整比例切换 + 重置缩放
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
                        shape = RoundedCornerShape(20.dp),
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

        // 底部完整标题、版权说明与设为壁纸按钮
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
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f)),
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
                if (image.copyright.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = image.copyright,
                        style = MiuixTheme.textStyles.footnote1,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onApply()
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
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
}

private fun formatCompactDate(raw: String): String {
    if (raw.length != 8) return raw.ifBlank { "今日" }
    return "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}"
}

private fun formatShortMonthDay(raw: String): String {
    if (raw.length != 8) return raw.ifBlank { "今日" }
    return "${raw.substring(4, 6)}/${raw.substring(6, 8)}"
}
