with open("metadata.json", "w") as f:
    f.write("""{
  "name": "Bing 每日壁纸",
  "description": "自动获取并设置 Bing 每日壁纸。同时包含提取本地APK功能。",
  "requestFramePermissions": [],
  "majorCapabilities": ["MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API"]
}""")
with open("app/src/main/res/values/strings.xml", "w") as f:
    f.write("""<resources>
    <string name="app_name">Bing 每日壁纸</string>
</resources>""")
