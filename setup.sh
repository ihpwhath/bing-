#!/bin/bash

# Delete old unused files
rm -f app/src/main/java/com/example/ui/HomeScreen.kt
rm -f app/src/main/java/com/example/ui/WallpaperViewModel.kt
rm -f app/src/main/java/com/example/data/BingWallpaperRepository.kt
rm -f app/src/main/java/com/example/data/PreferencesManager.kt
rm -f app/src/main/java/com/example/worker/WallpaperWorker.kt
rm -f app/src/main/java/com/example/BootReceiver.kt

mkdir -p app/src/main/java/com/example/ui
mkdir -p app/src/main/java/com/example/viewmodel
mkdir -p app/src/main/java/com/example/data

# 1. Update metadata.json
cat << 'JSON' > metadata.json
{
  "name": "APK提取器",
  "description": "提取手机上已安装软件的安装包(APK/APKS)到下载目录。",
  "requestFramePermissions": [],
  "majorCapabilities": ["MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API"]
}
JSON

# 2. Update strings.xml
cat << 'XML' > app/src/main/res/values/strings.xml
<resources>
    <string name="app_name">APK提取器</string>
</resources>
XML

# 3. Update settings.gradle.kts
sed -i 's/rootProject.name = .*/rootProject.name = "APK Extractor"/' settings.gradle.kts

