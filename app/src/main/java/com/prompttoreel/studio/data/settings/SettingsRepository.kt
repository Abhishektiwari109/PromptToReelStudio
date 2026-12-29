package com.prompttoreel.studio.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "prompttoreel_settings")

enum class StoryboardProviderChoice(val id: String, val label: String) {
    AUTO("auto", "Auto (Gemini -> OpenRouter -> Local)"),
    GEMINI("gemini", "Gemini Free Tier (BYOK)"),
    OPENROUTER("openrouter", "OpenRouter Free Models (BYOK)"),
    LOCAL_TEMPLATE("local_template", "Local Template (Offline)")
}

enum class VisualProviderChoice(val id: String, val label: String) {
    AUTO("auto", "Auto (Free Image API -> Motion Graphics)"),
    FREE_IMAGE_API("free_image_api", "Free-Tier / Custom Image API"),
    LOCAL_MOTION_GRAPHICS("local_motion_graphics", "Local Motion-Graphics Renderer (Offline)")
}

enum class VoiceoverProviderChoice(val id: String, val label: String) {
    ANDROID_TTS("android_tts", "Android TTS (Offline / Free Default)"),
    CUSTOM_TTS_ENDPOINT("custom_tts", "Custom Free / BYOK TTS Endpoint")
}

data class ProviderSettings(
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val openRouterApiKey: String = "",
    val openRouterModel: String = "meta-llama/llama-3.3-70b-instruct:free",
    val customImageEndpoint: String = "https://image.pollinations.ai/prompt/",
    val customImageApiKey: String = "",
    val customTtsEndpoint: String = "",
    val customTtsApiKey: String = "",
    val storyboardProvider: StoryboardProviderChoice = StoryboardProviderChoice.AUTO,
    val visualProvider: VisualProviderChoice = VisualProviderChoice.AUTO,
    val voiceoverProvider: VoiceoverProviderChoice = VoiceoverProviderChoice.ANDROID_TTS,
    val defaultSafeMode: Boolean = true,
    val proceduralSfxFallbackEnabled: Boolean = true,
    val ambienceDuckingDb: Float = -14f
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val OPENROUTER_API_KEY = stringPreferencesKey("openrouter_api_key")
        val OPENROUTER_MODEL = stringPreferencesKey("openrouter_model")
        val CUSTOM_IMAGE_ENDPOINT = stringPreferencesKey("custom_image_endpoint")
        val CUSTOM_IMAGE_API_KEY = stringPreferencesKey("custom_image_api_key")
        val CUSTOM_TTS_ENDPOINT = stringPreferencesKey("custom_tts_endpoint")
        val CUSTOM_TTS_API_KEY = stringPreferencesKey("custom_tts_api_key")
        val STORYBOARD_PROVIDER = stringPreferencesKey("storyboard_provider")
        val VISUAL_PROVIDER = stringPreferencesKey("visual_provider")
        val VOICEOVER_PROVIDER = stringPreferencesKey("voiceover_provider")
        val DEFAULT_SAFE_MODE = booleanPreferencesKey("default_safe_mode")
        val PROCEDURAL_SFX_FALLBACK = booleanPreferencesKey("procedural_sfx_fallback")
        val AMBIENCE_DUCKING_DB = floatPreferencesKey("ambience_ducking_db")
    }

    val settingsFlow: Flow<ProviderSettings> = context.settingsDataStore.data.map { prefs ->
        ProviderSettings(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY].orEmpty(),
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-2.5-flash",
            openRouterApiKey = prefs[Keys.OPENROUTER_API_KEY].orEmpty(),
            openRouterModel = prefs[Keys.OPENROUTER_MODEL] ?: "meta-llama/llama-3.3-70b-instruct:free",
            customImageEndpoint = prefs[Keys.CUSTOM_IMAGE_ENDPOINT] ?: "https://image.pollinations.ai/prompt/",
            customImageApiKey = prefs[Keys.CUSTOM_IMAGE_API_KEY].orEmpty(),
            customTtsEndpoint = prefs[Keys.CUSTOM_TTS_ENDPOINT].orEmpty(),
            customTtsApiKey = prefs[Keys.CUSTOM_TTS_API_KEY].orEmpty(),
            storyboardProvider = StoryboardProviderChoice.entries.find {
                it.id == prefs[Keys.STORYBOARD_PROVIDER]
            } ?: StoryboardProviderChoice.AUTO,
            visualProvider = VisualProviderChoice.entries.find {
                it.id == prefs[Keys.VISUAL_PROVIDER]
            } ?: VisualProviderChoice.AUTO,
            voiceoverProvider = VoiceoverProviderChoice.entries.find {
                it.id == prefs[Keys.VOICEOVER_PROVIDER]
            } ?: VoiceoverProviderChoice.ANDROID_TTS,
            defaultSafeMode = prefs[Keys.DEFAULT_SAFE_MODE] ?: true,
            proceduralSfxFallbackEnabled = prefs[Keys.PROCEDURAL_SFX_FALLBACK] ?: true,
            ambienceDuckingDb = prefs[Keys.AMBIENCE_DUCKING_DB] ?: -14f
        )
    }

    suspend fun currentSettings(): ProviderSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (ProviderSettings) -> ProviderSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = ProviderSettings(
                geminiApiKey = prefs[Keys.GEMINI_API_KEY].orEmpty(),
                geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-2.5-flash",
                openRouterApiKey = prefs[Keys.OPENROUTER_API_KEY].orEmpty(),
                openRouterModel = prefs[Keys.OPENROUTER_MODEL] ?: "meta-llama/llama-3.3-70b-instruct:free",
                customImageEndpoint = prefs[Keys.CUSTOM_IMAGE_ENDPOINT] ?: "https://image.pollinations.ai/prompt/",
                customImageApiKey = prefs[Keys.CUSTOM_IMAGE_API_KEY].orEmpty(),
                customTtsEndpoint = prefs[Keys.CUSTOM_TTS_ENDPOINT].orEmpty(),
                customTtsApiKey = prefs[Keys.CUSTOM_TTS_API_KEY].orEmpty(),
                storyboardProvider = StoryboardProviderChoice.entries.find {
                    it.id == prefs[Keys.STORYBOARD_PROVIDER]
                } ?: StoryboardProviderChoice.AUTO,
                visualProvider = VisualProviderChoice.entries.find {
                    it.id == prefs[Keys.VISUAL_PROVIDER]
                } ?: VisualProviderChoice.AUTO,
                voiceoverProvider = VoiceoverProviderChoice.entries.find {
                    it.id == prefs[Keys.VOICEOVER_PROVIDER]
                } ?: VoiceoverProviderChoice.ANDROID_TTS,
                defaultSafeMode = prefs[Keys.DEFAULT_SAFE_MODE] ?: true,
                proceduralSfxFallbackEnabled = prefs[Keys.PROCEDURAL_SFX_FALLBACK] ?: true,
                ambienceDuckingDb = prefs[Keys.AMBIENCE_DUCKING_DB] ?: -14f
            )
            val updated = transform(current)
            prefs[Keys.GEMINI_API_KEY] = updated.geminiApiKey.trim()
            prefs[Keys.GEMINI_MODEL] = updated.geminiModel.trim().ifBlank { "gemini-2.5-flash" }
            prefs[Keys.OPENROUTER_API_KEY] = updated.openRouterApiKey.trim()
            prefs[Keys.OPENROUTER_MODEL] = updated.openRouterModel.trim().ifBlank { "meta-llama/llama-3.3-70b-instruct:free" }
            prefs[Keys.CUSTOM_IMAGE_ENDPOINT] = updated.customImageEndpoint.trim()
            prefs[Keys.CUSTOM_IMAGE_API_KEY] = updated.customImageApiKey.trim()
            prefs[Keys.CUSTOM_TTS_ENDPOINT] = updated.customTtsEndpoint.trim()
            prefs[Keys.CUSTOM_TTS_API_KEY] = updated.customTtsApiKey.trim()
            prefs[Keys.STORYBOARD_PROVIDER] = updated.storyboardProvider.id
            prefs[Keys.VISUAL_PROVIDER] = updated.visualProvider.id
            prefs[Keys.VOICEOVER_PROVIDER] = updated.voiceoverProvider.id
            prefs[Keys.DEFAULT_SAFE_MODE] = updated.defaultSafeMode
            prefs[Keys.PROCEDURAL_SFX_FALLBACK] = updated.proceduralSfxFallbackEnabled
            prefs[Keys.AMBIENCE_DUCKING_DB] = updated.ambienceDuckingDb
        }
    }
}
