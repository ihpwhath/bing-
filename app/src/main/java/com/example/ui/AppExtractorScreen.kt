package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.AppInfo
import com.example.data.AppRepository
import com.example.data.BingWallpaperRepository
import com.example.data.InstalledAppsPermissionState
import com.example.diagnostics.BackgroundHealthChecker
import com.example.ui.components.AppIconImage
import com.example.ui.components.FloatingBottomBar
import com.example.ui.components.MiuixProgressBar
import com.example.ui.components.MiuixSearchField
import com.example.ui.components.SelectionCircle
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StarfieldCanvas
import com.example.ui.components.StatusBadge
import com.example.ui.theme.SemanticErrorBgDark
import com.example.ui.theme.SemanticErrorBgLight
import com.example.ui.theme.SemanticErrorDark
import com.example.ui.theme.SemanticErrorLight
import com.example.ui.theme.SemanticWarningBgDark
import com.example.ui.theme.SemanticWarningBgLight
import com.example.ui.theme.SemanticWarningDark
import com.example.ui.theme.SemanticWarningLight
import com.example.viewmodel.AppExtractorViewModel
import com.example.viewmodel.ExtractionProgress
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppExtractorScreen(
    onNavigateBack: () -> Unit,
    viewModel: AppExtractorViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val currentFilter by viewModel.currentFilter.collectAsState()
    val currentSort by viewModel.currentSort.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()
    val extractionProgress by viewModel.extractionProgress.collectAsState()
    val permissionState by viewModel.permissionState.collectAsState()
    val isAdvancedProtectionEnabled by viewModel.isAdvancedProtectionEnabled.collectAsState()
    val customExportUri by viewModel.customExportUri.collectAsState()
    val detailCertSha256 by viewModel.selectedDetailCertSha256.collectAsState()

    val context = LocalContext.current

    var selectedPackages by remember { mutableStateOf(setOf<String>()) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var detailAppInfo by remember { mutableStateOf<AppInfo?>(null) }
    var lastRenderedDetail by remember { mutableStateOf<AppInfo?>(null) }
    var pendingLegacyExportApps by remember { mutableStateOf<List<AppInfo>?>(null) }

    var showFolderSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    if (detailAppInfo != null) {
        lastRenderedDetail = detailAppInfo
    }

    // HyperOS / MIUI GET_INSTALLED_APPS dynamic permission launcher
    val installedAppsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshPermissionAndLoad()
    }

    // API 24-28 WRITE_EXTERNAL_STORAGE launcher (unused on Android 10+)
    val legacyWritePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val queued = pendingLegacyExportApps
        pendingLegacyExportApps = null
        if (granted && !queued.isNullOrEmpty()) {
            viewModel.extractAppsSerial(queued)
        }
    }

    // SAF custom directory picker
    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.setCustomExportTreeUri(uri)
        }
    }

    val startExtractionWithCheck = remember(context, customExportUri) {
        { apps: List<AppInfo> ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
                customExportUri != null ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            ) {
                viewModel.extractAppsSerial(apps)
            } else {
                pendingLegacyExportApps = apps
                legacyWritePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    val togglePackageSelection = remember {
        { packageName: String ->
            selectedPackages = if (selectedPackages.contains(packageName)) {
                selectedPackages - packageName
            } else {
                selectedPackages + packageName
            }
            if (selectedPackages.isEmpty()) {
                isSelectionMode = false
            }
        }
    }

    val enterSelectionWithPackage = remember {
        { packageName: String ->
            isSelectionMode = true
            selectedPackages = selectedPackages + packageName
        }
    }

    val handleAppRowClick = remember {
        { app: AppInfo ->
            if (isSelectionMode) {
                togglePackageSelection(app.packageName)
            } else {
                detailAppInfo = app
            }
        }
    }

    // Fix double-scan race (ROI #5): wait for HyperOS runtime permission dialog before scanning
    LaunchedEffect(Unit) {
        val envPerm = viewModel.checkInitialEnvironment()
        if (envPerm == InstalledAppsPermissionState.SHOULD_REQUEST) {
            installedAppsPermLauncher.launch(AppRepository.PERMISSION_GET_INSTALLED_APPS)
        } else {
            viewModel.loadApps()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareIntentEvents.collect { chooserIntent ->
            runCatching { context.startActivity(chooserIntent) }
        }
    }

    LaunchedEffect(detailAppInfo?.packageName) {
        val pkg = detailAppInfo?.packageName
        if (pkg != null) {
            viewModel.inspectCertSha256(pkg)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (isSelectionMode) {
                SmallTopAppBar(
                    title = "已选择 ${selectedPackages.size} 项",
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedPackages = emptySet()
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "取消选择",
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    },
                    actions = {
                        val currentApps = (uiState as? AppExtractorViewModel.UiState.Success)?.apps ?: emptyList()
                        IconButton(
                            onClick = {
                                selectedPackages = if (selectedPackages.size == currentApps.size) {
                                    emptySet()
                                } else {
                                    currentApps.map { it.packageName }.toSet()
                                }
                                if (selectedPackages.isEmpty()) isSelectionMode = false
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_select_all),
                                contentDescription = "全选",
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    },
                )
            } else {
                SmallTopAppBar(
                    title = "APK 提取器",
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "返回",
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showFolderSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = "导出位置",
                                tint = if (customExportUri != null) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        IconButton(onClick = { showSortSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sort),
                                contentDescription = "排序",
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        IconButton(onClick = { showFilterSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_filter),
                                contentDescription = "筛选",
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    },
                )
            }
        },
        bottomBar = {
            if (isSelectionMode && selectedPackages.isNotEmpty()) {
                FloatingBottomBar {
                    Text(
                        text = "已选 ${selectedPackages.size} 款",
                        style = MiuixTheme.textStyles.headline2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            val currentApps = (uiState as? AppExtractorViewModel.UiState.Success)?.apps ?: emptyList()
                            val toExtract = currentApps.filter { selectedPackages.contains(it.packageName) }
                            startExtractionWithCheck(toExtract)
                            isSelectionMode = false
                            selectedPackages = emptySet()
                        },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.height(44.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "串行提取 (${selectedPackages.size})",
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface),
        ) {
            StarfieldCanvas(modifier = Modifier.fillMaxSize())

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                // Reactive width breakpoint for foldable/split-screen/Android 17 resizability (ROI #5)
                val isExpanded = maxWidth >= 680.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        val loadedTotal = (uiState as? AppExtractorViewModel.UiState.Success)?.totalLoadedCount ?: 2
                        if (permissionState == InstalledAppsPermissionState.SHOULD_REQUEST ||
                            (uiState is AppExtractorViewModel.UiState.Success && loadedTotal <= 1)
                        ) {
                            val errBg = if (isDark) SemanticErrorBgDark else SemanticErrorBgLight
                            val errFg = if (isDark) SemanticErrorDark else SemanticErrorLight
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(errBg)
                                    .padding(14.dp),
                            ) {
                                Column {
                                    Text(
                                        text = "系统正在限制读取「已安装应用列表」",
                                        style = MiuixTheme.textStyles.subtitle,
                                        color = errFg,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "澎湃 OS / MIUI 需要授予「获取应用列表」权限后才能完整扫描其他应用。",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = errFg,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            text = "立即授权",
                                            onClick = {
                                                if (permissionState == InstalledAppsPermissionState.SHOULD_REQUEST) {
                                                    installedAppsPermLauncher.launch(AppRepository.PERMISSION_GET_INSTALLED_APPS)
                                                } else {
                                                    BackgroundHealthChecker.openAppDetailsSettings(context)
                                                }
                                            },
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                        )
                                        TextButton(
                                            text = "打开权限设置",
                                            onClick = { BackgroundHealthChecker.openAppDetailsSettings(context) },
                                            colors = ButtonDefaults.textButtonColors(),
                                        )
                                    }
                                }
                            }
                        }

                        if (isAdvancedProtectionEnabled) {
                            val warnBg = if (isDark) SemanticWarningBgDark else SemanticWarningBgLight
                            val warnFg = if (isDark) SemanticWarningDark else SemanticWarningLight
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(warnBg)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "已检测到系统开启 Android 高级保护模式 (AAPM)：APK 仍可正常提取与备份，但本机直接侧载安装会被系统阻止。",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = warnFg,
                                )
                            }
                        }

                        extractionProgress?.let { progress ->
                            BatchProgressCard(
                                progress = progress,
                                onCancel = viewModel::cancelExtraction,
                            )
                        }

                        MiuixSearchField(
                            query = searchQuery,
                            onQueryChange = viewModel::updateSearchQuery,
                            placeholder = "搜索应用名称或包名（${currentFilter.label} · ${currentSort.label}）…",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )

                        AnimatedContent(
                            targetState = uiState,
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                            label = "extractor_state",
                        ) { state ->
                            when (state) {
                                is AppExtractorViewModel.UiState.Loading -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        repeat(7) {
                                            ShimmerPlaceholder(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(74.dp),
                                                cornerRadius = 16.dp,
                                            )
                                        }
                                    }
                                }

                                is AppExtractorViewModel.UiState.Error -> {
                                    val errFg = if (isDark) SemanticErrorDark else SemanticErrorLight
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(24.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_warning),
                                                contentDescription = null,
                                                tint = errFg,
                                                modifier = Modifier.size(42.dp),
                                            )
                                            Spacer(modifier = Modifier.height(12.dp))
                                            Text(
                                                text = state.message,
                                                style = MiuixTheme.textStyles.body2,
                                                color = errFg,
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            TextButton(
                                                text = "重新扫描",
                                                onClick = viewModel::refreshPermissionAndLoad,
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                            )
                                        }
                                    }
                                }

                                is AppExtractorViewModel.UiState.Success -> {
                                    if (state.apps.isEmpty()) {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (state.isScanningMore) "正在扫描系统预装应用…" else "未找到符合条件的应用",
                                                style = MiuixTheme.textStyles.body2,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(top = 2.dp, bottom = 104.dp),
                                        ) {
                                            items(state.apps, key = { it.packageName }) { app ->
                                                val isSelected = selectedPackages.contains(app.packageName)
                                                Box(modifier = Modifier.animateItem()) {
                                                    AppItemCard(
                                                        app = app,
                                                        isSelectionMode = isSelectionMode,
                                                        isSelected = isSelected,
                                                        onTogglePackage = togglePackageSelection,
                                                        onLongPressPackage = enterSelectionWithPackage,
                                                        onRowClick = handleAppRowClick,
                                                        onExtractApp = { startExtractionWithCheck(listOf(it)) },
                                                        onShareApp = viewModel::prepareShare,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isExpanded) {
                        Card(
                            modifier = Modifier
                                .width(340.dp)
                                .fillMaxHeight()
                                .padding(end = 12.dp, top = 8.dp, bottom = 14.dp),
                        ) {
                            val selected = detailAppInfo
                            if (selected != null) {
                                AppDetailContent(
                                    app = selected,
                                    certSha256 = detailCertSha256,
                                    onExtract = { startExtractionWithCheck(listOf(selected)) },
                                    onShare = { viewModel.prepareShare(selected) },
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "点击左侧应用查看完整分包与签名详情",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating status banner pill
                AnimatedVisibility(
                    visible = statusBanner != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = if (isSelectionMode && selectedPackages.isNotEmpty()) 80.dp else 18.dp,
                        ),
                ) {
                    statusBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(MiuixTheme.colorScheme.primary)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = banner,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }

                // Always-composed Miuix OverlayBottomSheets hosted inside Scaffold content
                OverlayBottomSheet(
                    show = !isExpanded && detailAppInfo != null,
                    title = lastRenderedDetail?.name ?: "应用详情",
                    onDismissRequest = { detailAppInfo = null },
                ) {
                    lastRenderedDetail?.let { app ->
                        AppDetailContent(
                            app = app,
                            certSha256 = detailCertSha256,
                            onExtract = {
                                startExtractionWithCheck(listOf(app))
                                detailAppInfo = null
                            },
                            onShare = {
                                viewModel.prepareShare(app)
                                detailAppInfo = null
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                OverlayBottomSheet(
                    show = showFolderSheet,
                    title = "导出目录设置",
                    onDismissRequest = { showFolderSheet = false },
                ) {
                    BasicComponent(
                        title = "选择自定义导出目录 (SAF)",
                        summary = "通过系统目录选择器持久化授权自定义存储路径",
                        onClick = {
                            showFolderSheet = false
                            safTreeLauncher.launch(null)
                        },
                    )
                    if (customExportUri != null) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(
                            title = "恢复默认导出目录",
                            summary = "Download/寰宇星图/APK（MediaStore 免存储权限）",
                            onClick = {
                                showFolderSheet = false
                                viewModel.setCustomExportTreeUri(null)
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                OverlayBottomSheet(
                    show = showSortSheet,
                    title = "排序方式",
                    onDismissRequest = { showSortSheet = false },
                ) {
                    AppExtractorViewModel.AppSort.entries.forEachIndexed { idx, sort ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(
                            title = sort.label,
                            onClick = {
                                viewModel.updateSort(sort)
                                showSortSheet = false
                            },
                            endActions = {
                                if (sort == currentSort) {
                                    Text(
                                        text = "当前",
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                OverlayBottomSheet(
                    show = showFilterSheet,
                    title = "应用筛选",
                    onDismissRequest = { showFilterSheet = false },
                ) {
                    AppExtractorViewModel.AppFilter.entries.forEachIndexed { idx, filter ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(
                            title = filter.label,
                            onClick = {
                                viewModel.updateFilter(filter)
                                showFilterSheet = false
                            },
                            endActions = {
                                if (filter == currentFilter) {
                                    Text(
                                        text = "当前",
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun BatchProgressCard(
    progress: ExtractionProgress,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "正在提取 (${progress.currentIndex}/${progress.totalCount})：${progress.currentAppName}",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    text = "取消",
                    onClick = onCancel,
                    colors = ButtonDefaults.textButtonColors(),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            MiuixProgressBar(progress = progress.fraction)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "成功 ${progress.succeeded} · 失败 ${progress.failed}（单包内核零拷贝 · Split 单遍 STORED 流水线校验）",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun AppDetailContent(
    app: AppInfo,
    certSha256: String?,
    onExtract: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(
                packageName = app.packageName,
                lastUpdateTime = app.lastUpdateTime,
                contentDescription = app.name,
                size = 54.dp,
                cornerRadius = 14.dp,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = app.packageName,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(10.dp))

        DetailInfoRow("版本", "${app.versionName} (${app.versionCode})")
        DetailInfoRow("总大小", BingWallpaperRepository.formatBytes(app.totalSizeBytes))
        DetailInfoRow("SDK 级别", "minSdk ${app.minSdk} / targetSdk ${app.targetSdk}")
        DetailInfoRow(
            "应用类型",
            when {
                app.isUpdatedSystemApp -> "已更新的系统应用"
                app.isSystemApp -> "系统预装应用"
                else -> "用户安装应用"
            },
        )
        DetailInfoRow(
            "输出格式",
            if (app.isSplit) "APKS（含 ${app.sourceDirs.size} 个拆分包 + info.json）" else "标准单体 APK（零拷贝直出）",
        )

        if (app.splitNames.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "拆分模块：${app.splitNames.joinToString(", ")}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "签名证书 SHA-256：",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = certSha256 ?: "正在读取…",
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onShare,
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSecondaryVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (app.isSplit) "分享完整 APKS" else "零拷贝分享",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSecondaryVariant,
                )
            }

            Button(
                onClick = onExtract,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "立即提取",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppItemCard(
    app: AppInfo,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onTogglePackage: (String) -> Unit,
    onLongPressPackage: (String) -> Unit,
    onRowClick: (AppInfo) -> Unit,
    onExtractApp: (AppInfo) -> Unit,
    onShareApp: (AppInfo) -> Unit,
) {
    val cardShape = RoundedCornerShape(16.dp)
    val bgColor = if (isSelected) {
        MiuixTheme.colorScheme.primaryContainer
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(cardShape)
            .background(bgColor)
            .combinedClickable(
                onClick = { onRowClick(app) },
                onLongClick = { onLongPressPackage(app.packageName) },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isSelectionMode) {
            SelectionCircle(
                selected = isSelected,
                onClick = { onTogglePackage(app.packageName) },
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        AppIconImage(
            packageName = app.packageName,
            lastUpdateTime = app.lastUpdateTime,
            contentDescription = app.name,
            size = 46.dp,
            cornerRadius = 12.dp,
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = app.name,
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(6.dp))
                StatusBadge(
                    text = if (app.isSplit) "APKS·${app.sourceDirs.size}" else "APK",
                    containerColor = if (app.isSplit) {
                        MiuixTheme.colorScheme.primaryContainer
                    } else {
                        MiuixTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (app.isSplit) {
                        MiuixTheme.colorScheme.onPrimaryContainer
                    } else {
                        MiuixTheme.colorScheme.onSecondaryContainer
                    },
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${app.versionName} · ${BingWallpaperRepository.formatBytes(app.totalSizeBytes)}",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.primary,
                maxLines = 1,
            )
            Text(
                text = app.packageName,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!isSelectionMode) {
            IconButton(onClick = { onShareApp(app) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = "分享",
                    tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(
                onClick = { onExtractApp(app) },
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.primaryContainer),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = "提取",
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}
