package com.prompttoreel.studio.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class KenBurnsPreset {
    ZOOM_IN_SLOW,
    ZOOM_OUT_SLOW,
    PAN_LEFT_TO_RIGHT,
    PAN_RIGHT_TO_LEFT
}

@Serializable
data class ScenePlan(
    val index: Int,
    @SerialName("duration_seconds")
    val durationSeconds: Double,
    val headline: String,
    @SerialName("visual_prompt")
    val visualPrompt: String,
    @SerialName("vo_line")
    val voLine: String,
    @SerialName("sfx_tags")
    val sfxTags: List<String>,
    @SerialName("ken_burns")
    val kenBurnsPreset: KenBurnsPreset = KenBurnsPreset.ZOOM_IN_SLOW
)

@Serializable
data class Storyboard(
    val title: String,
    val tone: ToneStyle,
    val aspectRatio: AspectRatio,
    val safeModeApplied: Boolean,
    val scenes: List<ScenePlan>,
    val providerUsed: String
) {
    val totalDurationSeconds: Double
        get() = scenes.sumOf { it.durationSeconds }
}
