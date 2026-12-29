package com.prompttoreel.studio.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.prompttoreel.studio.data.export.FfmpegRenderSpec
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.data.sfx.CanonicalSfxTag
import com.prompttoreel.studio.di.AppContainer
import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.ExportResult
import com.prompttoreel.studio.domain.model.PipelineStage
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.SceneAsset
import com.prompttoreel.studio.domain.model.StageState
import com.prompttoreel.studio.domain.model.StageStatus
import com.prompttoreel.studio.domain.model.TimelineProject
import com.prompttoreel.studio.domain.model.ToneStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class StudioUiState(
    val prompt: String = "",
    val aspectRatio: AspectRatio = AspectRatio.PORTRAIT_9_16,
    val targetDurationSeconds: Int = 24,
    val tone: ToneStyle = ToneStyle.EDITORIAL_NEWS,
    val noBrandLogosSafeMode: Boolean = true,
    val isRunningPipeline: Boolean = false,
    val stages: List<StageState> = PipelineStage.entries.map { StageState(it) },
    val activeProject: TimelineProject? = null,
    val latestFfmpegCommand: String = "",
    val exportResult: ExportResult? = null,
    val bannerError: String? = null,
    val cacheSizeBytes: Long = 0L
)

class StudioViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(
        StudioUiState(cacheSizeBytes = container.cacheManager.totalCacheSizeBytes())
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val settingsState: StateFlow<ProviderSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProviderSettings())

    init {
        viewModelScope.launch {
            settingsState.collect { s ->
                _uiState.update { state ->
                    if (!state.isRunningPipeline && state.activeProject == null) {
                        state.copy(noBrandLogosSafeMode = s.defaultSafeMode)
                    } else state
                }
            }
        }
    }

    fun updatePrompt(value: String) = _uiState.update { it.copy(prompt = value, bannerError = null) }
    fun updateAspectRatio(ratio: AspectRatio) = _uiState.update { it.copy(aspectRatio = ratio) }
    fun updateDuration(seconds: Int) = _uiState.update { it.copy(targetDurationSeconds = seconds.coerceIn(12, 60)) }
    fun updateTone(tone: ToneStyle) = _uiState.update { it.copy(tone = tone) }
    fun toggleSafeMode(enabled: Boolean) = _uiState.update { it.copy(noBrandLogosSafeMode = enabled) }

    fun runGenerationPipeline() {
        val current = _uiState.value
        if (current.prompt.isBlank()) {
            _uiState.update { it.copy(bannerError = "Please enter a prompt before generating.") }
            return
        }
        if (current.isRunningPipeline) return

        viewModelScope.launch {
            val request = ReelRequest(
                prompt = current.prompt.trim(),
                aspectRatio = current.aspectRatio,
                targetDurationSeconds = current.targetDurationSeconds,
                tone = current.tone,
                noBrandLogosSafeMode = current.noBrandLogosSafeMode
            )

            _uiState.update {
                it.copy(
                    isRunningPipeline = true,
                    bannerError = null,
                    exportResult = null,
                    activeProject = null,
                    stages = PipelineStage.entries.map { stage -> StageState(stage) }
                )
            }

            // Stage 1: Storyboard & Scene Planner
            updateStage(PipelineStage.STORYBOARD, StageStatus.RUNNING, "Planning scenes & SFX tags...")
            val sbResult = container.storyboardOrchestrator.planStoryboard(request)
            val storyboard = when (sbResult) {
                is ProviderResult.Success -> {
                    updateStage(
                        PipelineStage.STORYBOARD,
                        StageStatus.SUCCESS,
                        "${sbResult.data.scenes.size} scenes planned",
                        sbResult.providerName,
                        sbResult.fromCache
                    )
                    sbResult.data
                }
                is ProviderResult.FallbackUsed -> {
                    updateStage(
                        PipelineStage.STORYBOARD,
                        if (sbResult.isQuotaOrAuthIssue) StageStatus.QUOTA_EXCEEDED else StageStatus.FALLBACK_USED,
                        "Fallback -> ${sbResult.fallbackProvider}: ${sbResult.reason}",
                        sbResult.fallbackProvider,
                        false
                    )
                    sbResult.data
                }
                is ProviderResult.QuotaExceeded -> {
                    updateStage(PipelineStage.STORYBOARD, StageStatus.QUOTA_EXCEEDED, sbResult.message, sbResult.providerName)
                    finishWithError(sbResult.message)
                    return@launch
                }
                is ProviderResult.Failure -> {
                    updateStage(PipelineStage.STORYBOARD, StageStatus.ERROR, sbResult.message, sbResult.providerName)
                    finishWithError(sbResult.message)
                    return@launch
                }
            }

            // Stage 2: Visual Generation
            updateStage(PipelineStage.VISUAL_GEN, StageStatus.RUNNING, "Generating ${storyboard.scenes.size} scene visuals...")
            val sceneAssets = mutableListOf<SceneAsset>()
            var anyVisualFallback = false
            var anyVisualQuota = false
            var allVisualsCached = true
            var visualSummaryDetail = ""

            for (scene in storyboard.scenes) {
                val visResult = container.visualOrchestrator.generateVisual(
                    scene = scene,
                    aspectRatio = request.aspectRatio,
                    safeMode = request.noBrandLogosSafeMode
                )

                val (imgFile, visProvider, visCached) = when (visResult) {
                    is ProviderResult.Success -> {
                        if (!visResult.fromCache) allVisualsCached = false
                        Triple(visResult.data, visResult.providerName, visResult.fromCache)
                    }
                    is ProviderResult.FallbackUsed -> {
                        allVisualsCached = false
                        anyVisualFallback = true
                        if (visResult.isQuotaOrAuthIssue) anyVisualQuota = true
                        visualSummaryDetail = visResult.reason
                        Triple(visResult.data, visResult.fallbackProvider, false)
                    }
                    is ProviderResult.QuotaExceeded -> {
                        updateStage(PipelineStage.VISUAL_GEN, StageStatus.QUOTA_EXCEEDED, visResult.message, visResult.providerName)
                        finishWithError(visResult.message)
                        return@launch
                    }
                    is ProviderResult.Failure -> {
                        updateStage(PipelineStage.VISUAL_GEN, StageStatus.ERROR, visResult.message, visResult.providerName)
                        finishWithError(visResult.message)
                        return@launch
                    }
                }

                // Synthesize VO for this scene as part of preparing SceneAsset
                val voResult = container.voiceoverOrchestrator.synthesize(scene.voLine, request.tone)
                val (voPath, voDurMs, voProvider, voCached) = when (voResult) {
                    is ProviderResult.Success -> Quad(
                        voResult.data.audioFile.absolutePath,
                        voResult.data.durationMs,
                        voResult.providerName,
                        voResult.fromCache
                    )
                    is ProviderResult.FallbackUsed -> Quad(
                        voResult.data.audioFile.absolutePath,
                        voResult.data.durationMs,
                        voResult.fallbackProvider,
                        false
                    )
                    is ProviderResult.QuotaExceeded, is ProviderResult.Failure -> {
                        // Explicit fallback note: generate silent VO placeholder only if TTS engine unavailable on device/emulator
                        val projectDir = container.cacheManager.projectWorkDir("vo_fallback")
                        val silentVo = File(projectDir, "silent_scene_${scene.index}.wav")
                        val errMsg = (voResult as? ProviderResult.Failure)?.message ?: "VO unavailable"
                        updateStage(PipelineStage.AUDIO_SFX_MIX, StageStatus.ERROR, errMsg)
                        finishWithError("Voiceover synthesis failed: $errMsg")
                        return@launch
                    }
                }

                sceneAssets.add(
                    SceneAsset(
                        sceneIndex = scene.index,
                        plan = scene,
                        imagePath = imgFile.absolutePath,
                        visualProviderUsed = visProvider,
                        visualFromCache = visCached,
                        voAudioPath = voPath,
                        voDurationMs = voDurMs,
                        voProviderUsed = voProvider,
                        voFromCache = voCached
                    )
                )
            }

            updateStage(
                PipelineStage.VISUAL_GEN,
                when {
                    anyVisualQuota -> StageStatus.QUOTA_EXCEEDED
                    anyVisualFallback -> StageStatus.FALLBACK_USED
                    else -> StageStatus.SUCCESS
                },
                if (anyVisualFallback) "Fallback to Motion-Graphics: $visualSummaryDetail"
                else "${sceneAssets.size} scene visuals ready",
                sceneAssets.firstOrNull()?.visualProviderUsed,
                allVisualsCached
            )

            // Stage 3: Audio & SFX Mixer
            updateStage(PipelineStage.AUDIO_SFX_MIX, StageStatus.RUNNING, "Mapping SFX tags, ducking ambience & mixing WAV...")
            val projectId = UUID.randomUUID().toString().take(8)
            val workDir = container.cacheManager.projectWorkDir(projectId)
            val settings = settingsState.value

            val sfxTracks = container.audioSfxMixer.buildInitialSfxTimeline(
                scenes = sceneAssets,
                tone = request.tone,
                allowProceduralFallback = settings.proceduralSfxFallbackEnabled
            )
            val mixedWav = container.audioSfxMixer.mixTimelineToWav(
                scenes = sceneAssets,
                sfxTracks = sfxTracks,
                ambienceDuckingDb = settings.ambienceDuckingDb,
                outputWavFile = File(workDir, "mixed_audio.wav")
            )
            val srtFile = container.audioSfxMixer.writeSrtSubtitles(
                scenes = sceneAssets,
                outputSrtFile = File(workDir, "subtitles.srt")
            )

            val project = TimelineProject(
                projectId = projectId,
                request = request,
                storyboard = storyboard,
                scenes = sceneAssets,
                sfxTracks = sfxTracks,
                mixedAudioPath = mixedWav.absolutePath,
                subtitleSrtPath = srtFile.absolutePath,
                previewVideoPath = null,
                finalOutputPath = null
            )

            val previewCmd = container.ffmpegCommandBuilder.buildCommandString(
                FfmpegRenderSpec(
                    aspectRatio = request.aspectRatio,
                    scenes = sceneAssets,
                    sfxTracks = sfxTracks,
                    subtitleSrtFile = srtFile,
                    mixedAudioFile = mixedWav,
                    ambienceDuckingDb = settings.ambienceDuckingDb,
                    outputMp4File = File(workDir, "preview.mp4")
                )
            )

            updateStage(
                PipelineStage.AUDIO_SFX_MIX,
                StageStatus.SUCCESS,
                "Mixed ${sfxTracks.size} SFX clips + VO with ${settings.ambienceDuckingDb.toInt()} dB ducking",
                sceneAssets.firstOrNull()?.voProviderUsed
            )

            _uiState.update {
                it.copy(
                    isRunningPipeline = false,
                    activeProject = project,
                    latestFfmpegCommand = previewCmd,
                    cacheSizeBytes = container.cacheManager.totalCacheSizeBytes()
                )
            }
        }
    }

    fun toggleSfxMute(sfxId: String) {
        val project = _uiState.value.activeProject ?: return
        val updatedTracks = project.sfxTracks.map { item ->
            if (item.id == sfxId) item.copy(isMuted = !item.isMuted) else item
        }
        rebuildMixedAudio(project.copy(sfxTracks = updatedTracks))
    }

    fun swapSfxTag(sfxId: String, newTag: CanonicalSfxTag) {
        val project = _uiState.value.activeProject ?: return
        val settings = settingsState.value
        val updatedTracks = project.sfxTracks.map { item ->
            if (item.id != sfxId) {
                item
            } else {
                val scene = project.scenes.find { it.sceneIndex == item.sceneIndex }
                val sceneDurMs = ((scene?.plan?.durationSeconds ?: 5.0) * 1000.0).toLong()
                val replacement = container.sfxEngine.resolveSfxClip(
                    tag = newTag,
                    sceneIndex = item.sceneIndex,
                    startMs = item.startMs,
                    sceneDurationMs = sceneDurMs,
                    allowProceduralFallback = settings.proceduralSfxFallbackEnabled
                )
                replacement?.copy(id = item.id, isMuted = item.isMuted) ?: item
            }
        }
        rebuildMixedAudio(project.copy(sfxTracks = updatedTracks))
    }

    private fun rebuildMixedAudio(updatedProject: TimelineProject) {
        viewModelScope.launch {
            val workDir = container.cacheManager.projectWorkDir(updatedProject.projectId)
            val settings = settingsState.value
            val mixedWav = container.audioSfxMixer.mixTimelineToWav(
                scenes = updatedProject.scenes,
                sfxTracks = updatedProject.sfxTracks,
                ambienceDuckingDb = settings.ambienceDuckingDb,
                outputWavFile = File(workDir, "mixed_audio.wav")
            )
            val srtFile = File(updatedProject.subtitleSrtPath ?: File(workDir, "subtitles.srt").absolutePath)
            val cmd = container.ffmpegCommandBuilder.buildCommandString(
                FfmpegRenderSpec(
                    aspectRatio = updatedProject.request.aspectRatio,
                    scenes = updatedProject.scenes,
                    sfxTracks = updatedProject.sfxTracks,
                    subtitleSrtFile = srtFile,
                    mixedAudioFile = mixedWav,
                    ambienceDuckingDb = settings.ambienceDuckingDb,
                    outputMp4File = File(workDir, "preview.mp4")
                )
            )
            _uiState.update {
                it.copy(
                    activeProject = updatedProject.copy(mixedAudioPath = mixedWav.absolutePath),
                    latestFfmpegCommand = cmd
                )
            }
        }
    }

    fun exportFinalMp4() {
        val project = _uiState.value.activeProject ?: return
        viewModelScope.launch {
            updateStage(PipelineStage.FFMPEG_RENDER, StageStatus.RUNNING, "Encoding MP4 & saving to Movies/PromptToReelStudio/...")
            val result = container.videoExportService.exportToMovies(
                project = project,
                ambienceDuckingDb = settingsState.value.ambienceDuckingDb
            )
            when (result) {
                is ExportResult.Success -> {
                    val mode = if (result.usedNativeFfmpeg) "FFmpeg" else "MediaCodec Fallback"
                    updateStage(
                        PipelineStage.FFMPEG_RENDER,
                        StageStatus.SUCCESS,
                        "Saved via $mode to ${result.outputPath}",
                        mode
                    )
                    _uiState.update {
                        it.copy(
                            exportResult = result,
                            latestFfmpegCommand = result.ffmpegCommand,
                            activeProject = project.copy(finalOutputPath = result.outputPath)
                        )
                    }
                }
                is ExportResult.Failed -> {
                    updateStage(PipelineStage.FFMPEG_RENDER, StageStatus.ERROR, result.message)
                    _uiState.update {
                        it.copy(
                            exportResult = result,
                            latestFfmpegCommand = result.ffmpegCommand,
                            bannerError = result.message
                        )
                    }
                }
            }
        }
    }

    fun updateSettings(transform: (ProviderSettings) -> ProviderSettings) {
        viewModelScope.launch {
            container.settingsRepository.updateSettings(transform)
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            container.cacheManager.clearAllCache()
            _uiState.update { it.copy(cacheSizeBytes = container.cacheManager.totalCacheSizeBytes()) }
        }
    }

    private fun updateStage(
        stage: PipelineStage,
        status: StageStatus,
        detail: String,
        providerName: String? = null,
        fromCache: Boolean = false
    ) {
        _uiState.update { state ->
            state.copy(
                stages = state.stages.map {
                    if (it.stage == stage) {
                        it.copy(status = status, detail = detail, providerName = providerName, fromCache = fromCache)
                    } else it
                }
            )
        }
    }

    private fun finishWithError(message: String) {
        _uiState.update { it.copy(isRunningPipeline = false, bannerError = message) }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StudioViewModel(container) as T
        }
    }
}
