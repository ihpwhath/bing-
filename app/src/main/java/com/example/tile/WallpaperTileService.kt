package com.example.tile

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.R
import com.example.worker.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile running in ACTIVE_TILE mode so the process is never kept alive.
 * Delegates execution to an expedited WorkManager job so closing the notification shade
 * (which triggers onDestroy) NEVER cancels the wallpaper update mid-flight (ROI #1).
 */
class WallpaperTileService : TileService() {

    private var observeScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "点击更换今日壁纸"
            }
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = "正在更新…"
        }
        tile.updateTile()

        observeScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        observeScope = scope

        scope.launch {
            val workId = WallpaperScheduler.enqueueImmediateApply(
                context = applicationContext,
                triggerSource = "qs_tile",
                force = true,
                wifiOnly = false,
                expedited = true,
            )

            // Observe only while the shade remains open; closing shade cancels observation without aborting WorkManager
            val terminalInfo = runCatching {
                WorkManager.getInstance(applicationContext)
                    .getWorkInfoByIdFlow(workId)
                    .first { info -> info != null && info.state.isFinished }
            }.getOrNull()

            qsTile?.let { updatedTile ->
                updatedTile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    updatedTile.subtitle = when (terminalInfo?.state) {
                        WorkInfo.State.SUCCEEDED -> "已更新壁纸"
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> "更新失败，点此重试"
                        else -> "已提交后台更新"
                    }
                }
                updatedTile.updateTile()
            }
        }
    }

    override fun onDestroy() {
        observeScope?.cancel()
        observeScope = null
        super.onDestroy()
    }

    companion object {
        fun requestAddTile(context: Context, onResult: (String) -> Unit) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onResult("请下拉控制中心 → 编辑按钮，手动添加「更换壁纸」磁贴")
                return
            }
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm == null) {
                onResult("当前系统不支持自动添加控制中心磁贴")
                return
            }
            sbm.requestAddTileService(
                ComponentName(context, WallpaperTileService::class.java),
                context.getString(R.string.tile_label),
                Icon.createWithResource(context, R.drawable.ic_wallpaper),
                context.mainExecutor,
            ) { resultCode ->
                val message = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "已添加「更换壁纸」到控制中心"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "控制中心中已存在该磁贴"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "已取消添加控制中心磁贴"
                    else -> "请在控制中心编辑页面手动添加磁贴"
                }
                onResult(message)
            }
        }
    }
}
