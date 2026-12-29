package com.prompttoreel.studio.domain.provider

import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ToneStyle
import java.io.File

data class VoiceoverSynthesis(
    val audioFile: File,
    val durationMs: Long
)

interface VoiceoverProvider {
    val providerId: String
    val displayName: String
    val requiresApiKey: Boolean

    suspend fun synthesizeVoiceover(
        text: String,
        tone: ToneStyle,
        outputFile: File
    ): ProviderResult<VoiceoverSynthesis>
}
