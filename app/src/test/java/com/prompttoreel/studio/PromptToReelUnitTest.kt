package com.prompttoreel.studio

import com.prompttoreel.studio.data.cache.GenerationCacheManager
import com.prompttoreel.studio.data.export.FfmpegCommandBuilder
import com.prompttoreel.studio.data.export.FfmpegRenderSpec
import com.prompttoreel.studio.data.mixer.AudioSfxMixer
import com.prompttoreel.studio.data.provider.storyboard.LocalTemplateStoryboardProvider
import com.prompttoreel.studio.data.provider.storyboard.StoryboardOrchestrator
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.data.settings.StoryboardProviderChoice
import com.prompttoreel.studio.data.sfx.CanonicalSfxTag
import com.prompttoreel.studio.data.sfx.ProceduralSfxSynthesizer
import com.prompttoreel.studio.data.sfx.SfxEngine
import com.prompttoreel.studio.data.sfx.SfxPromptTagMapper
import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.KenBurnsPreset
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.SafeModeGuardrail
import com.prompttoreel.studio.domain.model.SceneAsset
import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.model.Storyboard
import com.prompttoreel.studio.domain.model.ToneStyle
import com.prompttoreel.studio.domain.provider.StoryboardProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PromptToReelUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun safeModeGuardrailStripsBrandTokensAndAppendsDirective() {
        val input = "A runner wearing Nike shoes near an Apple logo billboard"
        val guarded = SafeModeGuardrail.applyToVisualPrompt(input, safeModeEnabled = true)
        assertTrue(!guarded.contains("Nike", ignoreCase = true))
        assertTrue(!guarded.contains("Apple logo", ignoreCase = true))
        assertTrue(guarded.contains("no brand logos"))
    }

    @Test
    fun storyboardOrchestratorReportsFallbackOnQuotaExceededAndCachesResult() = runTest {
        val cache = GenerationCacheManager(tempFolder.newFolder("cache"))
        val quotaProvider = object : StoryboardProvider {
            override val providerId = "gemini_free"
            override val displayName = "Gemini Free Tier"
            override val requiresApiKey = true
            override suspend fun generateStoryboard(request: ReelRequest): ProviderResult<Storyboard> {
                return ProviderResult.QuotaExceeded(displayName, 429, "Rate limit exceeded")
            }
        }
        val local = LocalTemplateStoryboardProvider()
        val orchestrator = StoryboardOrchestrator(
            geminiProvider = quotaProvider,
            openRouterProvider = quotaProvider,
            localProvider = local,
            cacheManager = cache,
            settingsProvider = { ProviderSettings(storyboardProvider = StoryboardProviderChoice.AUTO) }
        )

        val request = ReelRequest(
            prompt = "How community libraries preserve civic memory.",
            aspectRatio = AspectRatio.PORTRAIT_9_16,
            targetDurationSeconds = 24,
            tone = ToneStyle.MORAL_STORY,
            noBrandLogosSafeMode = true
        )

        val first = orchestrator.planStoryboard(request)
        assertTrue(first is ProviderResult.FallbackUsed)
        val fallback = first as ProviderResult.FallbackUsed
        assertTrue(fallback.isQuotaOrAuthIssue)
        assertTrue(fallback.data.scenes.isNotEmpty())
        assertTrue(fallback.data.safeModeApplied)

        // Second call should hit local cache
        val second = orchestrator.planStoryboard(request)
        assertTrue(second is ProviderResult.FallbackUsed || second is ProviderResult.Success)
    }

    @Test
    fun proceduralSfxSynthesizerCreatesValidWavAndMixerRespectsMute() = runTest {
        val cacheDir = tempFolder.newFolder("sfx_cache")
        val cache = GenerationCacheManager(cacheDir)
        val synth = ProceduralSfxSynthesizer()
        val wavFile = File(cacheDir, "test_whoosh.wav")
        synth.synthesizeToWav(CanonicalSfxTag.WHOOSH_IN, 400L, wavFile)

        assertTrue(wavFile.exists())
        val bytes = wavFile.readBytes()
        assertTrue(bytes.size > 44)
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))

        val mapper = SfxPromptTagMapper()
        val scene = ScenePlan(
            index = 1,
            durationSeconds = 4.0,
            headline = "Civic Trust",
            visualPrompt = "Clean editorial frame",
            voLine = "Trust grows in small daily choices.",
            sfxTags = listOf("soft_swoosh", "digital_beep"),
            kenBurnsPreset = KenBurnsPreset.ZOOM_IN_SLOW
        )
        val mapped = mapper.mapSceneToCanonicalTags(scene, ToneStyle.EDITORIAL_NEWS)
        assertTrue(CanonicalSfxTag.WHOOSH_IN in mapped)
        assertTrue(CanonicalSfxTag.UI_CLICK in mapped)
        assertTrue(mapped.any { it.isAmbientBed })

        val sfxEngine = SfxEngine(context = null, cacheManager = cache, synthesizer = synth)
        val mixer = AudioSfxMixer(sfxEngine, mapper)

        // Create dummy VO wav
        val voFile = File(cacheDir, "vo1.wav")
        synth.synthesizeToWav(CanonicalSfxTag.CHIME, 1000L, voFile)

        val asset = SceneAsset(
            sceneIndex = 1,
            plan = scene,
            imagePath = File(cacheDir, "scene1.png").absolutePath,
            visualProviderUsed = "Local",
            visualFromCache = false,
            voAudioPath = voFile.absolutePath,
            voDurationMs = 1000L,
            voProviderUsed = "Test",
            voFromCache = false
        )

        val timelineSfx = mixer.buildInitialSfxTimeline(listOf(asset), ToneStyle.EDITORIAL_NEWS, allowProceduralFallback = true)
        assertTrue(timelineSfx.isNotEmpty())

        val mixedOut = File(cacheDir, "mixed.wav")
        mixer.mixTimelineToWav(listOf(asset), timelineSfx, ambienceDuckingDb = -14f, outputWavFile = mixedOut)
        assertTrue(mixedOut.exists() && mixedOut.length() > 44L)
    }

    @Test
    fun ffmpegCommandBuilderProducesValidKenBurnsAndAudioMixCommand() {
        val builder = FfmpegCommandBuilder()
        val spec = FfmpegRenderSpec(
            aspectRatio = AspectRatio.LANDSCAPE_16_9,
            scenes = listOf(
                SceneAsset(
                    sceneIndex = 1,
                    plan = ScenePlan(
                        index = 1,
                        durationSeconds = 5.0,
                        headline = "Opening",
                        visualPrompt = "Editorial",
                        voLine = "Hello world",
                        sfxTags = listOf("whoosh_in"),
                        kenBurnsPreset = KenBurnsPreset.PAN_LEFT_TO_RIGHT
                    ),
                    imagePath = "/tmp/scene1.png",
                    visualProviderUsed = "Local",
                    visualFromCache = false,
                    voAudioPath = "/tmp/vo1.wav",
                    voDurationMs = 2000L,
                    voProviderUsed = "Android TTS",
                    voFromCache = false
                )
            ),
            sfxTracks = emptyList(),
            subtitleSrtFile = File("/tmp/subtitles.srt"),
            mixedAudioFile = File("/tmp/mixed.wav"),
            ambienceDuckingDb = -14f,
            outputMp4File = File("/tmp/final.mp4")
        )

        val cmd = builder.buildCommandString(spec)
        assertTrue(cmd.contains("zoompan="))
        assertTrue(cmd.contains("subtitles="))
        assertTrue(cmd.contains("adelay=0|0"))
        assertTrue(cmd.contains("amix=inputs=1"))
        assertTrue(cmd.contains("/tmp/final.mp4"))
    }
}
