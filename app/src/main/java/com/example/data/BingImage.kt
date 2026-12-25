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
