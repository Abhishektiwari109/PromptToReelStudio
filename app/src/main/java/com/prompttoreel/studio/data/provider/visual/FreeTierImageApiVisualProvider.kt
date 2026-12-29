package com.prompttoreel.studio.data.provider.visual

import android.graphics.BitmapFactory
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.SafeModeGuardrail
import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.provider.VisualProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

class FreeTierImageApiVisualProvider(
    private val httpClient: OkHttpClient,
    private val settingsProvider: suspend () -> ProviderSettings
) : VisualProvider {

    override val providerId: String = "free_image_api"
    override val displayName: String = "Free-Tier Image API"
    override val requiresApiKey: Boolean = false

    override suspend fun generateSceneVisual(
        scene: ScenePlan,
        aspectRatio: AspectRatio,
        safeMode: Boolean,
        outputFile: File
    ): ProviderResult<File> = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val endpoint = settings.customImageEndpoint.trim()
        if (endpoint.isBlank()) {
            return@withContext ProviderResult.Failure(
                providerName = displayName,
                message = "Image API endpoint is empty in Settings."
            )
        }

        val guardedPrompt = SafeModeGuardrail.applyToVisualPrompt(scene.visualPrompt, safeMode)
        val encodedPrompt = URLEncoder.encode(guardedPrompt, "UTF-8")
        val targetUrl = buildString {
            append(endpoint.trimEnd('/'))
            append("/")
            append(encodedPrompt)
            append("?width=${aspectRatio.width}&height=${aspectRatio.height}&nologo=true&seed=${scene.index * 137}")
        }

        val reqBuilder = Request.Builder().url(targetUrl)
        if (settings.customImageApiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer ${settings.customImageApiKey.trim()}")
        }

        try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (response.code == 429 || response.code == 402 || response.code == 401 || response.code == 403) {
                    return@withContext ProviderResult.QuotaExceeded(
                        providerName = displayName,
                        httpCode = response.code,
                        message = "Image API quota/auth error (HTTP ${response.code})."
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext ProviderResult.Failure(
                        providerName = displayName,
                        message = "Image API HTTP ${response.code}"
                    )
                }

                val bytes = response.body?.bytes()
                if (bytes == null || bytes.size < 512) {
                    return@withContext ProviderResult.Failure(
                        providerName = displayName,
                        message = "Image API returned empty/invalid payload."
                    )
                }

                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (decoded == null) {
                    return@withContext ProviderResult.Failure(
                        providerName = displayName,
                        message = "Image API response could not be decoded as an image."
                    )
                }
                decoded.recycle()

                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
                ProviderResult.Success(outputFile, providerName = displayName)
            }
        } catch (e: Exception) {
            ProviderResult.Failure(
                providerName = displayName,
                message = e.message ?: "Image API network error",
                cause = e
            )
        }
    }
}
