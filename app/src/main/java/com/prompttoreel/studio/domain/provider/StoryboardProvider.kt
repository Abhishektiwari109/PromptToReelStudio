package com.prompttoreel.studio.domain.provider

import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.Storyboard

interface StoryboardProvider {
    val providerId: String
    val displayName: String
    val requiresApiKey: Boolean

    suspend fun generateStoryboard(request: ReelRequest): ProviderResult<Storyboard>
}
