import re

with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "r") as f:
    content = f.read()

content = content.replace("import com.example.data.AppInfo", "import com.example.data.AppInfo\nimport com.example.viewmodel.AppExtractorViewModel")

with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "w") as f:
    f.write(content)
