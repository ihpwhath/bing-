with open("app/src/main/java/com/example/ui/HomeScreen.kt", "r") as f:
    content = f.read()

import_str = "import android.app.Activity"
if import_str not in content:
    content = content.replace("import android.widget.Toast", "import android.widget.Toast\nimport android.app.Activity")

import_str2 = "import androidx.compose.runtime.LaunchedEffect"
if import_str2 not in content:
    content = content.replace("import androidx.compose.runtime.collectAsState", "import androidx.compose.runtime.collectAsState\nimport androidx.compose.runtime.LaunchedEffect")


effect_code = """    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.exitAppEvent.collect {
            (context as? Activity)?.finish()
        }
    }"""
content = content.replace("val context = LocalContext.current", effect_code)

with open("app/src/main/java/com/example/ui/HomeScreen.kt", "w") as f:
    f.write(content)
