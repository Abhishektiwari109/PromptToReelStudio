package com.prompttoreel.studio.data.provider.storyboard

import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.domain.model.KenBurnsPreset
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.SafeModeGuardrail
import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.model.Storyboard
import com.prompttoreel.studio.domain.provider.StoryboardProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GeminiStoryboardProvider(
    private val httpClient: OkHttpClient,
    private val settingsProvider: suspend () -> ProviderSettings
) : StoryboardProvider {

    override val providerId: String = "gemini_free"
    override val displayName: String = "Gemini Free Tier"
    override val requiresApiKey: Boolean = true

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun generateStoryboard(request: ReelRequest): ProviderResult<Storyboard> =
        withContext(Dispatchers.IO) {
            val settings = settingsProvider()
            val apiKey = settings.geminiApiKey.trim()
            if (apiKey.isBlank()) {
                return@withContext ProviderResult.QuotaExceeded(
                    providerName = displayName,
                    httpCode = 401,
                    message = "Gemini API key not configured in Settings."
                )
            }

            val model = settings.geminiModel.ifBlank { "gemini-2.5-flash" }
            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

            val systemInstruction = buildStoryboardPrompt(request)
            val payload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", systemInstruction)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.6)
                    put("responseMimeType", "application/json")
                })
            }

            val httpRequest = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(httpRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code == 429 || response.code == 401 || response.code == 403) {
                        return@withContext ProviderResult.QuotaExceeded(
                            providerName = displayName,
                            httpCode = response.code,
                            message = "Gemini API returned HTTP ${response.code}: ${extractErrorMessage(body)}"
                        )
                    }
                    if (!response.isSuccessful) {
                        return@withContext ProviderResult.Failure(
                            providerName = displayName,
                            message = "Gemini HTTP ${response.code}: ${extractErrorMessage(body)}"
                        )
                    }

                    val root = JSONObject(body)
                    val rawText = root
                        .getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")

                    val parsed = parseStoryboardJson(rawText, request, displayName, json)
                    ProviderResult.Success(parsed, providerName = displayName)
                }
            } catch (e: Exception) {
                ProviderResult.Failure(
                    providerName = displayName,
                    message = e.message ?: "Gemini network error",
                    cause = e
                )
            }
        }

    private fun extractErrorMessage(body: String): String {
        return runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull().takeUnless { it.isNullOrBlank() } ?: body.take(180)
    }
}

@Serializable
internal data class LlmStoryboardDto(
    val title: String = "Untitled Reel",
    val scenes: List<LlmSceneDto> = emptyList()
)

@Serializable
internal data class LlmSceneDto(
    val index: Int = 1,
    val duration_seconds: Double = 5.0,
    val headline: String = "",
    val visual_prompt: String = "",
    val vo_line: String = "",
    val sfx_tags: List<String> = emptyList(),
    val ken_burns: String = "ZOOM_IN_SLOW"
)

internal fun buildStoryboardPrompt(request: ReelRequest): String {
    val sceneCount = (request.targetDurationSeconds / 6).coerceIn(3, 8)
    return """
        You are a video director and storyboard planner.
        Create a JSON storyboard for a ${request.targetDurationSeconds}-second video (${request.aspectRatio.label}) with tone "${request.tone.label}" (${request.tone.pacingNote}).
        ${SafeModeGuardrail.systemPromptClause(request.noBrandLogosSafeMode)}

        User Prompt: "${request.prompt}"

        Split into $sceneCount scenes. Return ONLY valid JSON matching this schema:
        {
          "title": "short video title",
          "scenes": [
            {
              "index": 1,
              "duration_seconds": 5.0,
              "headline": "3-6 word editorial headline",
              "visual_prompt": "detailed visual description",
              "vo_line": "concise spoken voiceover sentence",
              "sfx_tags": ["whoosh_in", "low_drone"],
              "ken_burns": "ZOOM_IN_SLOW"
            }
          ]
        }
        Allowed sfx_tags: whoosh_in, whoosh_out, ui_click, chime, glitch, riser, ambient_bed, low_drone, impact, page_turn.
        Allowed ken_burns: ZOOM_IN_SLOW, ZOOM_OUT_SLOW, PAN_LEFT_TO_RIGHT, PAN_RIGHT_TO_LEFT.
    """.trimIndent()
}

internal fun parseStoryboardJson(
    rawText: String,
    request: ReelRequest,
    providerName: String,
    json: Json
): Storyboard {
    val cleaned = rawText
        .trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val dto = json.decodeFromString<LlmStoryboardDto>(cleaned)
    val scenes = dto.scenes.mapIndexed { idx, s ->
        val kb = runCatching { KenBurnsPreset.valueOf(s.ken_burns.uppercase()) }
            .getOrDefault(KenBurnsPreset.entries[idx % KenBurnsPreset.entries.size])
        ScenePlan(
            index = idx + 1,
            durationSeconds = s.duration_seconds.coerceIn(3.0, 12.0),
            headline = s.headline.ifBlank { "Scene ${idx + 1}" },
            visualPrompt = SafeModeGuardrail.applyToVisualPrompt(
                s.visual_prompt.ifBlank { request.prompt },
                request.noBrandLogosSafeMode
            ),
            voLine = s.vo_line.ifBlank { s.headline },
            sfxTags = s.sfx_tags.ifEmpty { listOf("whoosh_in", "ambient_bed") },
            kenBurnsPreset = kb
        )
    }
    return Storyboard(
        title = dto.title.ifBlank { request.prompt.take(40) },
        tone = request.tone,
        aspectRatio = request.aspectRatio,
        safeModeApplied = request.noBrandLogosSafeMode,
        scenes = scenes,
        providerUsed = providerName
    )
}
