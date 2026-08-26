with open("app/src/main/java/com/example/MainActivity.kt", "w") as f:
    f.write("""package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.AppExtractorScreen
import com.example.ui.WallpaperScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "wallpaper") {
                    composable("wallpaper") {
                        WallpaperScreen(
                            onNavigateToExtractor = { navController.navigate("extractor") }
                        )
                    }
                    composable("extractor") {
                        AppExtractorScreen(
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}""")
