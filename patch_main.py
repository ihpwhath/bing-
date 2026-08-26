with open("app/src/main/java/com/example/MainActivity.kt", "r") as f:
    content = f.read()

content = content.replace("""        val prefs = PreferencesManager(this)
        if (prefs.autoChangeOnLaunch) {
            viewModel.performAutoChangeOnLaunch(this) {
                finish()
            }
        }""", "")

with open("app/src/main/java/com/example/MainActivity.kt", "w") as f:
    f.write(content)
