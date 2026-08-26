# Bing 壁纸 (Bing Wallpaper Tool)

一款极简、纯净、无广告、高性能的 Android Bing 每日壁纸工具。

## 🌟 核心特性

- **一键设置壁纸**：轻松获取 Bing 官方每日高清壁纸并一键应用。
- **自定义应用范围**：支持选择“仅桌面”、“仅锁屏”或“桌面和锁屏同时设置”。
- **高清实时预览**：内置今日壁纸预览及摄影故事 / 标题版权信息展示。
- **打开应用自动更换**：开启后，每次打开应用瞬间完成壁纸更换并自动退出，零打扰。
- **每日定时后台更新**：集成 Android 系统 WorkManager，支持每日后台自动安静更换壁纸。
- **极轻极快**：无广告、无会员、不常驻后台，安装包小，内存占用低于 15MB，缓存自动覆盖控制在 2MB 以内。

---

## 📁 项目结构

```
.
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/example/
│   │   │   │   ├── data/
│   │   │   │   │   ├── BingImage.kt               # Bing 壁纸数据模型
│   │   │   │   │   ├── BingWallpaperRepository.kt # 网络请求、缓存管理与 WallpaperManager 设置
│   │   │   │   │   └── PreferencesManager.kt      # 轻量本地配置存储
│   │   │   │   ├── ui/
│   │   │   │   │   ├── theme/                     # Compose Material 3 配色与主题
│   │   │   │   │   ├── HomeScreen.kt              # 极简单页面 Compose 界面
│   │   │   │   │   └── WallpaperViewModel.kt      # ViewModel 状态管理
│   │   │   │   ├── worker/
│   │   │   │   │   └── WallpaperWorker.kt         # WorkManager 定时后台更新任务
│   │   │   │   ├── BootReceiver.kt                # 开机自动恢复定时任务广播接收器
│   │   │   │   └── MainActivity.kt                # 应用主入口与自动更换逻辑
│   │   │   ├── res/                               # 矢量图标、字符串与主题资源
│   │   │   └── AndroidManifest.xml                # 权限声明与组件注册
│   └── build.gradle.kts                           # Gradle 构建配置
├── metadata.json                                  # AI Studio 平台应用标识
└── settings.gradle.kts                            # 项目设置
```

---

## 🛠 编译与构建说明

### 环境要求
- Android Studio Ladybug 或更高版本
- JDK 11 / 17
- Android SDK (API 24 ~ API 36)

### 编译步骤
1. 使用 Android Studio 打开根目录。
2. Sync Gradle 项目。
3. 运行 Gradle 任务编译 APK：
   ```bash
   ./gradlew assembleDebug
   ```
   或生成 Release 包：
   ```bash
   ./gradlew assembleRelease
   ```

---

## 📡 接口说明

使用 Bing 官方 API 接口：
`https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=zh-CN`

获取 `images[0].url` 拼接 `https://cn.bing.com` 下载超清壁纸，并通过系统 `WallpaperManager` 进行原生壁纸设置。
