package com.prompttoreel.studio.data.provider.storyboard

import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.Storyboard
import com.prompttoreel.studio.domain.provider.StoryboardProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class OpenRouterStoryboardProvider(
    private val httpClient: OkHttpClient,
    private val settingsProvider: suspend () -> ProviderSettings
) : StoryboardProvider {

    override val providerId: String = "openrouter_free"
    override val displayName: String = "OpenRouter Free Models"
    override val requiresApiKey: Boolean = true

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun generateStoryboard(request: ReelRequest): ProviderResult<Storyboard> =
        withContext(Dispatchers.IO) {
            val settings = settingsProvider()
            val apiKey = settings.openRouterApiKey.trim()
            if (apiKey.isBlank()) {
                return@withContext ProviderResult.QuotaExceeded(
                    providerName = displayName,
                    httpCode = 401,
                    message = "OpenRouter API key not configured in Settings."
                )
            }

            val model = settings.openRouterModel.ifBlank { "meta-llama/llama-3.3-70b-instruct:free" }
            val payload = JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", buildStoryboardPrompt(request))
                    })
                })
                put("response_format", JSONObject().apply {
                    put("type", "json_object")
                })
            }

            val httpRequest = Request.Builder()
                .url("https://openrouter.ai/api/v1/chat/completions")
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("HTTP-Referer", "https://prompttoreel.studio.local")
                .addHeader("X-Title", "PromptToReel Studio")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(httpRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code == 429 || response.code == 402 || response.code == 401 || response.code == 403) {
                        return@withContext ProviderResult.QuotaExceeded(
                            providerName = displayName,
                            httpCode = response.code,
                            message = "OpenRouter HTTP ${response.code}: ${body.take(180)}"
                        )
                    }
                    if (!response.isSuccessful) {
                        return@withContext ProviderResult.Failure(
                            providerName = displayName,
                            message = "OpenRouter HTTP ${response.code}: ${body.take(180)}"
                        )
                    }

                    val root = JSONObject(body)
                    val content = root
                        .getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")

                    val parsed = parseStoryboardJson(content, request, displayName, json)
                    ProviderResult.Success(parsed, providerName = displayName)
                }
            } catch (e: Exception) {
                ProviderResult.Failure(
                    providerName = displayName,
                    message = e.message ?: "OpenRouter network error",
                    cause = e
                )
            }
        }
}
