package com.prompttoreel.studio.di

import android.content.Context
import com.prompttoreel.studio.data.cache.GenerationCacheManager
import com.prompttoreel.studio.data.export.FfmpegCommandBuilder
import com.prompttoreel.studio.data.export.VideoExportService
import com.prompttoreel.studio.data.mixer.AudioSfxMixer
import com.prompttoreel.studio.data.provider.storyboard.GeminiStoryboardProvider
import com.prompttoreel.studio.data.provider.storyboard.LocalTemplateStoryboardProvider
import com.prompttoreel.studio.data.provider.storyboard.OpenRouterStoryboardProvider
import com.prompttoreel.studio.data.provider.storyboard.StoryboardOrchestrator
import com.prompttoreel.studio.data.provider.visual.FreeTierImageApiVisualProvider
import com.prompttoreel.studio.data.provider.visual.LocalMotionGraphicsVisualProvider
import com.prompttoreel.studio.data.provider.visual.VisualOrchestrator
import com.prompttoreel.studio.data.provider.voiceover.AndroidTtsVoiceoverProvider
import com.prompttoreel.studio.data.provider.voiceover.CustomEndpointVoiceoverProvider
import com.prompttoreel.studio.data.provider.voiceover.VoiceoverOrchestrator
import com.prompttoreel.studio.data.settings.SettingsRepository
import com.prompttoreel.studio.data.sfx.SfxEngine
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    val settingsRepository = SettingsRepository(appContext)
    val cacheManager = GenerationCacheManager(File(appContext.cacheDir, "prompttoreel_cache"))

    val storyboardOrchestrator = StoryboardOrchestrator(
        geminiProvider = GeminiStoryboardProvider(httpClient) { settingsRepository.currentSettings() },
        openRouterProvider = OpenRouterStoryboardProvider(httpClient) { settingsRepository.currentSettings() },
        localProvider = LocalTemplateStoryboardProvider(),
        cacheManager = cacheManager,
        settingsProvider = { settingsRepository.currentSettings() }
    )

    val visualOrchestrator = VisualOrchestrator(
        freeImageApiProvider = FreeTierImageApiVisualProvider(httpClient) { settingsRepository.currentSettings() },
        localMotionGraphicsProvider = LocalMotionGraphicsVisualProvider(),
        cacheManager = cacheManager,
        settingsProvider = { settingsRepository.currentSettings() }
    )

    val voiceoverOrchestrator = VoiceoverOrchestrator(
        androidTtsProvider = AndroidTtsVoiceoverProvider(appContext),
        customEndpointProvider = CustomEndpointVoiceoverProvider(httpClient) { settingsRepository.currentSettings() },
        cacheManager = cacheManager,
        settingsProvider = { settingsRepository.currentSettings() }
    )

    val sfxEngine = SfxEngine(appContext, cacheManager)
    val audioSfxMixer = AudioSfxMixer(sfxEngine)
    val ffmpegCommandBuilder = FfmpegCommandBuilder()
    val videoExportService = VideoExportService(appContext, ffmpegCommandBuilder)
}
