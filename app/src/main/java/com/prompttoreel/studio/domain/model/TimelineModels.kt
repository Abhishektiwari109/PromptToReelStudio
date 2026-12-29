package com.prompttoreel.studio.domain.model

data class SceneAsset(
    val sceneIndex: Int,
    val plan: ScenePlan,
    val imagePath: String,
    val visualProviderUsed: String,
    val visualFromCache: Boolean,
    val voAudioPath: String,
    val voDurationMs: Long,
    val voProviderUsed: String,
    val voFromCache: Boolean
)

data class SfxTrackItem(
    val id: String,
    val sceneIndex: Int,
    val tag: String,
    val displayName: String,
    val audioPath: String,
    val startMs: Long,
    val durationMs: Long,
    val volume: Float = 0.85f,
    val isMuted: Boolean = false,
    val isAmbientBed: Boolean = false,
    val sourceKind: SfxSourceKind = SfxSourceKind.PACK_ASSET
)

enum class SfxSourceKind(val label: String) {
    PACK_ASSET("Offline Pack"),
    PROCEDURAL_SYNTH("Procedural Synth")
}

data class TimelineProject(
    val projectId: String,
    val request: ReelRequest,
    val storyboard: Storyboard,
    val scenes: List<SceneAsset>,
    val sfxTracks: List<SfxTrackItem>,
    val mixedAudioPath: String?,
    val subtitleSrtPath: String?,
    val previewVideoPath: String?,
    val finalOutputPath: String?
) {
    val totalDurationMs: Long
        get() = (scenes.sumOf { it.plan.durationSeconds } * 1000L).toLong()
}

sealed class ExportResult {
    data class Success(
        val outputPath: String,
        val mediaStoreUri: String?,
        val ffmpegCommand: String,
        val usedNativeFfmpeg: Boolean
    ) : ExportResult()

    data class Failed(
        val message: String,
        val ffmpegCommand: String
    ) : ExportResult()
}
