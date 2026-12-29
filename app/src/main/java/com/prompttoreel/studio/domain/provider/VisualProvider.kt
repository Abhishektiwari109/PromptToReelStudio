package com.prompttoreel.studio.domain.provider

import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ScenePlan
import java.io.File

interface VisualProvider {
    val providerId: String
    val displayName: String
    val requiresApiKey: Boolean

    suspend fun generateSceneVisual(
        scene: ScenePlan,
        aspectRatio: AspectRatio,
        safeMode: Boolean,
        outputFile: File
    ): ProviderResult<File>
}
