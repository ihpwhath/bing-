# 寰宇星图（v5.0.8）

纯净、无广告、零后台常驻、面向 Android 7.0 ~ Android 17（API 24 ~ 37）与澎湃 OS 深度优化的 Bing 每日高清壁纸工具。

- **Application ID**：`com.aistudio.huanyuxingtu.app`（永久固定；Debug 版自动隔离为 `.debug`）
- **当前版本**：`5.0.8`（`versionCode = 500008`）
- **核心原则**：零付费墙、零广告、零常驻前台服务、零私有反射接口、全功能免费开放
- **共创**：v5.0.6 平板适配、Haze 毛玻璃与组件选型由 Gemini 共创完成（设备形态判定、分辨率策略、缓存与幂等键设计），樱负责集成、编译与验收。

## 核心能力

1. **Bing 每日壁纸与近 8 天星图画廊**
   - 自动适配竖屏/横屏/平板/折叠屏，支持「官方自适应高清」与「UHD 4K 区域裁剪」。
   - 采用 `BitmapRegionDecoder` 局部区域解码与 `inSampleSize` 降采样，UHD 处理内存峰值 `<10MB`（规避 Android 17 `App memory limits` 查杀）。
   - 支持仅桌面、仅锁屏、桌面+锁屏双设、断网离线浏览、保存到系统相册（`MediaStore.Images` 免权限）。
2. **零常驻后台定时与多快捷入口**
   - `WorkManager` 每日周期调度 + 同日幂等去重 + `SystemEventReceiver`（开机/升级/时间/时区/Android 17 时区偏移校准补跑，绝不启前台服务）。
   - Android 原生桌面小部件（严格满足 Android 17 `mMaxWidgetBitmapMemory` 内存上限并带零位图兜底，同时合法豁免受限待机分组）、控制中心快捷开关（`TileService` 主动模式）、应用静态/固定快捷方式与无闪烁 `QuickApplyActivity`。
   - 内置「后台运行与系统诊断」面板，调用 `isBackgroundRestricted`、`WorkInfo.stopReason`、`ApplicationExitInfo`、Android 16/17 `JobScheduler` Pending Reason 统计，问题一目了然。
## 项目结构

