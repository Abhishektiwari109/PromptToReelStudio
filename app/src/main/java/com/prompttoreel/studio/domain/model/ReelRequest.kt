package com.prompttoreel.studio.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AspectRatio(
    val label: String,
    val width: Int,
    val height: Int,
    val ffmpegScale: String
) {
    LANDSCAPE_16_9("16:9", 1280, 720, "1280:720"),
    PORTRAIT_9_16("9:16", 720, 1280, "720:1280")
}

@Serializable
enum class ToneStyle(val label: String, val pacingNote: String) {
    EDITORIAL_NEWS("Editorial / News", "measured, authoritative, clear"),
    DOCUMENTARY("Documentary", "reflective, vivid, cinematic"),
    HIGH_ENERGY("High-Energy Reel", "punchy, fast-paced, dynamic"),
    CALM_EXPLAINER("Calm Explainer", "warm, educational, steady"),
    MORAL_STORY("Moral & Integrity", "grounded, principled, human-centered")
}

@Serializable
data class ReelRequest(
    val prompt: String,
    val aspectRatio: AspectRatio = AspectRatio.PORTRAIT_9_16,
    val targetDurationSeconds: Int = 30,
    val tone: ToneStyle = ToneStyle.EDITORIAL_NEWS,
    val noBrandLogosSafeMode: Boolean = true
)
