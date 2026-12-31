package com.example.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.DeviceProfileResolver
import com.example.data.WallpaperMath
import com.example.diagnostics.BackgroundHealthChecker
import com.example.diagnostics.BackgroundHealthReport
import com.example.diagnostics.BackgroundHealthSummary
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 独立设置与系统诊断页。
 * 使用 Miuix Scaffold 托管页面结构与 OverlayDropdownPreference 弹窗宿主，
 * 彻底解决无 Scaffold 时下拉菜单无法展开以及滚动底栏留白的问题。
 */
@Composable
fun SettingsScreen(
    settings: WallpaperSettingsState,
    healthSummary: BackgroundHealthSummary?,
    healthReport: BackgroundHealthReport?,
    onBack: () -> Unit,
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
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

    val intervalItems = remember { listOf("每 12 小时检查", "每 24 小时检查") }
    val resolutionItems = remember { listOf("官方自适应高清", "UHD 4K 区域裁剪") }
    val targetItems = remember { listOf("桌面 + 锁屏", "仅桌面", "仅锁屏") }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "设置",
                navigationIcon = {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBack()
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .verticalScroll(scrollState)
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp),
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                SmallTitle(text = "壁纸偏好")
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = "壁纸清晰度",
                        summary = "UHD 模式按屏幕比例高精裁剪，画质更细腻",
                        items = resolutionItems,
                        selectedIndex = settings.resolutionMode.coerceIn(0, 1),
                        onSelectedIndexChange = onSetResolutionMode,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    OverlayDropdownPreference(
                        title = "应用位置",
                        summary = "选择设为壁纸时生效的屏幕区域",
                        items = targetItems,
                        selectedIndex = settings.wallpaperTarget.coerceIn(0, 2),
                        onSelectedIndexChange = onSetWallpaperTarget,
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
                        title = "设备屏幕适配",
                        summary = "${if (deviceProfile.isTablet) "平板" else "手机"} · " +
                            "${deviceProfile.physicalWidthPx}×${deviceProfile.physicalHeightPx} · " +
                            "选图 ${deviceSuffix.removeSuffix(".jpg")}",
                        onClick = null,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = "自动更换")
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "启动时自动换今日壁纸",
                        summary = "打开应用自动更换新壁纸并退出，同日不重复下载",
                        checked = settings.autoChangeOnLaunch,
                        onCheckedChange = onSetAutoChangeOnLaunch,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "每日后台自动更换",
                        summary = "通过系统定时任务在零点后自动更新，无后台常驻",
                        checked = settings.dailyAutoUpdateEnabled,
                        onCheckedChange = onSetDailyAutoUpdate,
                    )
                    AnimatedVisibility(visible = settings.dailyAutoUpdateEnabled) {
                        Column {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SwitchPreference(
                                title = "仅在 Wi-Fi 下自动更新",
                                summary = "关闭后允许使用移动网络拉取新壁纸",
                                checked = settings.dailyWifiOnly,
                                onCheckedChange = onSetDailyWifiOnly,
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            OverlayDropdownPreference(
                                title = "后台检查周期",
                                summary = "设置系统检查 Bing 每日壁纸更新的频率",
                                items = intervalItems,
                                selectedIndex = if (settings.dailyIntervalHours <= 12) 0 else 1,
                                onSelectedIndexChange = { idx ->
                                    onSetDailyIntervalHours(if (idx == 0) 12 else 24)
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = "快捷入口")
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "添加桌面小部件",
                        summary = "在桌面预览今日壁纸并提升后台定时稳定性",
                        onClick = onPinWidget,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = "添加到控制中心磁贴",
                        summary = "下拉控制中心一键更换今日壁纸",
                        onClick = onAddTile,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = "创建桌面「一键换壁纸」快捷方式",
                        summary = "桌面图标直达，无闪烁快速换图",
                        onClick = onPinShortcut,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = "外观与存储")
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "液态玻璃光学折射",
                        summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            "实时 AGSL 光学折射、边缘色散与高光液态玻璃，低功耗模式可关闭"
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            "悬浮控件开启实时毛玻璃效果，低功耗模式可关闭"
                        } else {
                            "当前系统低于 Android 12，已自动使用光学高光半透明材质"
                        },
                        checked = settings.hazeBlurEnabled &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                        onCheckedChange = onSetHazeBlurEnabled,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = "清理本地壁纸缓存",
                        summary = "当前已占用 ${settings.cacheSize}（自动上限 10 MB）",
                        onClick = onClearCache,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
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

                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "寰宇星图 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 纯净无广告",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "GitHub：https://github.com/ihpwhath/bing-",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            try {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/ihpwhath/bing-"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            } catch (_: Throwable) {
                            }
                        }
                        .padding(vertical = 4.dp),
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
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
            summary == null -> "点此展开查看系统调度与省电状态"
            summary.isBackgroundRestricted -> "检测到系统省电限制，点此展开查看优化建议"
            summary.dailyAutoUpdateEnabled ->
                "每日更新已启用 · 桌面小部件 ${summary.activeWidgetCount} 个"
            else -> "每日更新未开启 · 桌面小部件 ${summary.activeWidgetCount} 个"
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
                            text = "正在采集系统调度与待机状态…",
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
                                    text = "澎湃 OS 建议：1) 添加本应用桌面小部件可豁免待机冻结；2) 如需准点自动换图，可在应用详情将省电策略设为「无限制」并允许「自启动」；3) 如锁屏壁纸未变化，请检查是否开启了「锁屏画报」。",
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
                        summary = "默认关闭；开启后输出冷启与下载耗时日志",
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
