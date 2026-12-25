package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.example.data.BingWallpaperRepository
import com.example.widget.WallpaperWidgetProvider
import kotlinx.coroutines.launch

class QuickApplyActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = intent?.getStringExtra(EXTRA_TRIGGER_SOURCE) ?: "shortcut"
        val openHomeOnFailure = intent?.getBooleanExtra(EXTRA_OPEN_HOME_ON_FAILURE, false) ?: false

        lifecycleScope.launch {
            val result = BingWallpaperRepository.fetchAndApplyToday(
                context = applicationContext,
                triggerSource = source,
                force = source != "launch_auto",
            )
            WallpaperWidgetProvider.updateAllWidgetsAsync(applicationContext)
            Toast.makeText(applicationContext, result.summaryMessage, Toast.LENGTH_SHORT).show()

            if (!result.success && !result.partialSuccess && openHomeOnFailure) {
                startActivity(
                    Intent(this@QuickApplyActivity, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_SKIP_AUTO_APPLY, true)
                    }
                )
            }
            finish()
        }
    }

    companion object {
        const val EXTRA_TRIGGER_SOURCE = "trigger_source"
        const val EXTRA_OPEN_HOME_ON_FAILURE = "open_home_on_failure"
    }
}
