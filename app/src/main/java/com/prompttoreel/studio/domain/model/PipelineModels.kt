package com.prompttoreel.studio.domain.model

enum class PipelineStage(val stepNumber: Int, val title: String) {
    STORYBOARD(1, "Storyboard & Scene Planner"),
    VISUAL_GEN(2, "Visual Generation"),
    AUDIO_SFX_MIX(3, "Audio & SFX Mixer"),
    FFMPEG_RENDER(4, "FFmpeg Render")
}

enum class StageStatus(val badgeLabel: String) {
    IDLE("Pending"),
    RUNNING("Running"),
    SUCCESS("Completed"),
    FALLBACK_USED("Fallback Used"),
    QUOTA_EXCEEDED("Quota / Key Issue"),
    ERROR("Failed")
}

data class StageState(
    val stage: PipelineStage,
    val status: StageStatus = StageStatus.IDLE,
    val detail: String = "Waiting to start",
    val providerName: String? = null,
    val fromCache: Boolean = false
)

sealed class ProviderResult<out T> {
    data class Success<T>(
        val data: T,
        val providerName: String,
        val fromCache: Boolean = false
    ) : ProviderResult<T>()

    data class FallbackUsed<T>(
        val data: T,
        val primaryProvider: String,
        val fallbackProvider: String,
        val reason: String,
        val isQuotaOrAuthIssue: Boolean = false
    ) : ProviderResult<T>()

    data class QuotaExceeded(
        val providerName: String,
        val httpCode: Int?,
        val message: String
    ) : ProviderResult<Nothing>()

    data class Failure(
        val providerName: String,
        val message: String,
        val cause: Throwable? = null
    ) : ProviderResult<Nothing>()
}
