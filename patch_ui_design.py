import re

content = """package com.example.ui

import android.app.Activity
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaperScreen(
    onNavigateToExtractor: () -> Unit,
    viewModel: WallpaperViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val autoExitCountdown by viewModel.autoExitCountdown.collectAsState()
    val resolutionMode by viewModel.resolutionMode.collectAsState()
    val wallpaperTarget by viewModel.wallpaperTarget.collectAsState()
    val autoChangeOnLaunch by viewModel.autoChangeOnLaunch.collectAsState()
    val cacheSize by viewModel.cacheSize.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.init(context)
    }

    LaunchedEffect(Unit) {
        viewModel.exitAppEvent.collect {
            (context as? Activity)?.finish()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Bing 每日壁纸", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                actions = {
                    var expanded by remember { mutableStateOf(false) }
                    IconButton(onClick = { expanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                    }
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("APK 提取器") },
                            leadingIcon = { Icon(Icons.Outlined.Build, contentDescription = null) },
                            onClick = {
                                expanded = false
                                onNavigateToExtractor()
                            }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (uiState is WallpaperUiState.Success) {
                val state = uiState as WallpaperUiState.Success
                ExtendedFloatingActionButton(
                    onClick = { viewModel.applyWallpaperNow(context) },
                    icon = {
                        if (state.isSettingWallpaper) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                        } else {
                            Icon(Icons.Default.Wallpaper, contentDescription = null)
                        }
                    },
                    text = { Text(if (state.isSettingWallpaper) "正在设置…" else "设为壁纸", fontWeight = FontWeight.Bold) },
                    expanded = !state.isSettingWallpaper,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        },
        floatingActionButtonPosition = FabPosition.Center
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            
            autoExitCountdown?.let { seconds ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "将在 $seconds 秒后退出",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        TextButton(
                            onClick = { viewModel.cancelAutoExit() },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                        ) {
                            Text("取消", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = uiState,
                transitionSpec = {
                    fadeIn(animationSpec = tween(600)) togetherWith fadeOut(animationSpec = tween(600))
                },
                label = "UiStateAnimation"
            ) { state ->
                when (state) {
                    is WallpaperUiState.Loading -> {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(9f/16f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is WallpaperUiState.Error -> {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(9f/16f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.errorContainer), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                                Spacer(modifier = Modifier.height(24.dp))
                                Button(onClick = { viewModel.loadBingWallpaper(context) }) {
                                    Text("重试")
                                }
                            }
                        }
                    }
                    is WallpaperUiState.Success -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(9f/16f)
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (state.imageFile != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(state.imageFile)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = state.bingImage.title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            
                            // Gradient overlay for text readability
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)),
                                            startY = 500f
                                        )
                                    )
                            )

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(24.dp)
                            ) {
                                Text(
                                    text = state.bingImage.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Info, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = state.bingImage.copyright,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uiState is WallpaperUiState.Success && (uiState as WallpaperUiState.Success).statusMessage != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = (uiState as WallpaperUiState.Success).statusMessage!!,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
            
            // Settings Section
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "偏好设置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp, bottom = 16.dp)
                )
                
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column {
                        ListItem(
                            headlineContent = { Text("启动时自动更换", style = MaterialTheme.typography.titleMedium) },
                            supportingContent = { Text("打开应用时自动下载并设为壁纸") },
                            leadingContent = {
                                Icon(Icons.Outlined.AutoMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            trailingContent = {
                                Switch(
                                    checked = autoChangeOnLaunch,
                                    onCheckedChange = { viewModel.setAutoChangeOnLaunch(it) }
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ListItem(
                            headlineContent = { Text("壁纸版本", style = MaterialTheme.typography.titleMedium) },
                            supportingContent = {
                                Row(modifier = Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = resolutionMode == 1,
                                        onClick = { viewModel.setResolutionMode(context, 1) },
                                        label = { Text("UHD 高清") },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    FilterChip(
                                        selected = resolutionMode == 0,
                                        onClick = { viewModel.setResolutionMode(context, 0) },
                                        label = { Text("官方原版") },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            },
                            leadingContent = {
                                Icon(Icons.Outlined.HighQuality, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ListItem(
                            headlineContent = { Text("应用位置", style = MaterialTheme.typography.titleMedium) },
                            supportingContent = {
                                Row(modifier = Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = wallpaperTarget == 0,
                                        onClick = { viewModel.setWallpaperTarget(0) },
                                        label = { Text("全部") },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    FilterChip(
                                        selected = wallpaperTarget == 1,
                                        onClick = { viewModel.setWallpaperTarget(1) },
                                        label = { Text("桌面") },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    FilterChip(
                                        selected = wallpaperTarget == 2,
                                        onClick = { viewModel.setWallpaperTarget(2) },
                                        label = { Text("锁屏") },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            },
                            leadingContent = {
                                Icon(Icons.Outlined.Wallpaper, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ListItem(
                            headlineContent = { Text("缓存大小", style = MaterialTheme.typography.titleMedium) },
                            trailingContent = { Text(cacheSize, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold) },
                            leadingContent = {
                                Icon(Icons.Outlined.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(100.dp)) // Extra space for FAB
        }
    }
}
"""

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "w") as f:
    f.write(content)
