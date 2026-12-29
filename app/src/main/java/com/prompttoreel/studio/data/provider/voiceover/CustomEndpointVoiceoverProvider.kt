package com.prompttoreel.studio.data.provider.voiceover

import com.prompttoreel.studio.data.cache.GenerationCacheManager
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.data.settings.VoiceoverProviderChoice
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ToneStyle
import com.prompttoreel.studio.domain.provider.VoiceoverProvider
import com.prompttoreel.studio.domain.provider.VoiceoverSynthesis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File

class CustomEndpointVoiceoverProvider(
    private val httpClient: OkHttpClient,
    private val settingsProvider: suspend () -> ProviderSettings
) : VoiceoverProvider {

    override val providerId: String = "custom_tts"
    override val displayName: String = "Custom BYOK TTS Endpoint"
    override val requiresApiKey: Boolean = false

    override suspend fun synthesizeVoiceover(
        text: String,
        tone: ToneStyle,
        outputFile: File
    ): ProviderResult<VoiceoverSynthesis> = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val endpoint = settings.customTtsEndpoint.trim()
        if (endpoint.isBlank()) {
            return@withContext ProviderResult.QuotaExceeded(
                providerName = displayName,
                httpCode = 401,
                message = "Custom TTS endpoint URL is not configured in Settings."
            )
        }

        val payload = JSONObject().apply {
            put("input", text)
            put("tone", tone.name.lowercase())
            put("format", "wav")
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (settings.customTtsApiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer ${settings.customTtsApiKey.trim()}")
        }

        try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (response.code == 429 || response.code == 401 || response.code == 403 || response.code == 402) {
                    return@withContext ProviderResult.QuotaExceeded(
                        providerName = displayName,
                        httpCode = response.code,
                        message = "Custom TTS returned HTTP ${response.code}"
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        providerName = displayName,
                        message = "Custom TTS HTTP ${response.code}"
                    )
                }
                val bytes = response.body?.bytes()
                if (bytes == null || bytes.size < 128) {
                    return@withContext ProviderResult.Failure(
                        providerName = displayName,
                        message = "Custom TTS returned empty audio."
                    )
                }
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
                val durationMs = AndroidTtsVoiceoverProvider.measureAudioDurationMs(outputFile).coerceAtLeast(2000L)
                ProviderResult.Success(VoiceoverSynthesis(outputFile, durationMs), providerName = displayName)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(
                providerName = displayName,
                message = e.message ?: "Custom TTS network error",
                cause = e
            )
        }
    }
}

class VoiceoverOrchestrator(
    private val androidTtsProvider: VoiceoverProvider,
    private val customEndpointProvider: VoiceoverProvider,
    private val cacheManager: GenerationCacheManager,
    private val settingsProvider: suspend () -> ProviderSettings
) {
    suspend fun synthesize(text: String, tone: ToneStyle): ProviderResult<VoiceoverSynthesis> {
        val settings = settingsProvider()
        val ordered = when (settings.voiceoverProvider) {
            VoiceoverProviderChoice.ANDROID_TTS -> listOf(androidTtsProvider)
            VoiceoverProviderChoice.CUSTOM_TTS_ENDPOINT -> listOf(customEndpointProvider, androidTtsProvider)
        }

        val primary = ordered.first()
        var firstError: String? = null
        var sawQuota = false

        for (provider in ordered) {
            val outFile = cacheManager.voiceoverFileFor(text, tone, provider.providerId)
            if (cacheManager.hasValidCachedFile(outFile, minBytes = 256L)) {
                val dur = AndroidTtsVoiceoverProvider.measureAudioDurationMs(outFile).coerceAtLeast(1500L)
                val synth = VoiceoverSynthesis(outFile, dur)
                return if (provider == primary || firstError == null) {
                    ProviderResult.Success(synth, providerName = provider.displayName, fromCache = true)
                } else {
                    ProviderResult.FallbackUsed(
                        data = synth,
                        primaryProvider = primary.displayName,
                        fallbackProvider = "${provider.displayName} (Cached)",
                        reason = firstError,
                        isQuotaOrAuthIssue = sawQuota
                    )
                }
            }

            when (val res = provider.synthesizeVoiceover(text, tone, outFile)) {
                is ProviderResult.Success -> {
                    return if (firstError == null) {
                        res
                    } else {
                        ProviderResult.FallbackUsed(
                            data = res.data,
                            primaryProvider = primary.displayName,
                            fallbackProvider = provider.displayName,
                            reason = firstError,
                            isQuotaOrAuthIssue = sawQuota
                        )
                    }
                }
                is ProviderResult.FallbackUsed -> return res
                is ProviderResult.QuotaExceeded -> {
                    sawQuota = true
                    if (firstError == null) firstError = "${provider.displayName}: ${res.message}"
                }
                is ProviderResult.Failure -> {
                    if (firstError == null) firstError = "${provider.displayName}: ${res.message}"
                }
            }
        }

        return ProviderResult.Failure(
            providerName = primary.displayName,
            message = firstError ?: "All voiceover providers failed."
        )
    }
}
