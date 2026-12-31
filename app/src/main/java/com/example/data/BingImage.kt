package com.example.data

import androidx.compose.runtime.Immutable
import java.io.File

@Immutable
data class BingImage(
    val urlBase: String,
    val relativeUrl: String,
    val fullUrl: String,
    val fallbackUrl: String,
    val title: String,
    val copyright: String,
    val copyrightLink: String,
    val startDate: String,
    val endDate: String,
    val resolutionMode: Int,
) {
    val stableId: String
        get() = "${endDate}_${urlBase.hashCode()}_m$resolutionMode"

    /**
     * 轻量缩略图地址（~15-25 KB），避免画廊条为 8 天各自拉取 1080p 原图。
     */
    val thumbnailUrl: String
        get() {
            if (urlBase.isNotBlank() && fullUrl.contains(urlBase)) {
                val hostPrefix = fullUrl.substringBefore(urlBase)
                if (hostPrefix.startsWith("http")) {
                    return "${hostPrefix}${urlBase}_400x240.jpg"
                }
            }
            return fallbackUrl
        }
}

data class WallpaperApplyResult(
    val success: Boolean,
    val homeApplied: Boolean,
    val lockApplied: Boolean,
    val skippedAlreadyApplied: Boolean = false,
    val partialSuccess: Boolean = false,
    val permanentFailure: Boolean = false,
    val summaryMessage: String,
    val image: BingImage? = null,
    val imageFile: File? = null,
)

@Immutable
data class WorkerRunLog(
    val timestampMillis: Long,
    val triggerSource: String,
    val success: Boolean,
    val skipped: Boolean,
    val durationMs: Long,
    val message: String,
)
