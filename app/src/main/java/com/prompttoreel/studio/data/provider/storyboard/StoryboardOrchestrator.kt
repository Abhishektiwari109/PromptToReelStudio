package com.prompttoreel.studio.data.provider.storyboard

import com.prompttoreel.studio.data.cache.GenerationCacheManager
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.data.settings.StoryboardProviderChoice
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.Storyboard
import com.prompttoreel.studio.domain.provider.StoryboardProvider

class StoryboardOrchestrator(
    private val geminiProvider: StoryboardProvider,
    private val openRouterProvider: StoryboardProvider,
    private val localProvider: StoryboardProvider,
    private val cacheManager: GenerationCacheManager,
    private val settingsProvider: suspend () -> ProviderSettings
) {
    suspend fun planStoryboard(request: ReelRequest): ProviderResult<Storyboard> {
        val settings = settingsProvider()
        val orderedProviders = when (settings.storyboardProvider) {
            StoryboardProviderChoice.AUTO -> listOf(geminiProvider, openRouterProvider, localProvider)
            StoryboardProviderChoice.GEMINI -> listOf(geminiProvider, localProvider)
            StoryboardProviderChoice.OPENROUTER -> listOf(openRouterProvider, localProvider)
            StoryboardProviderChoice.LOCAL_TEMPLATE -> listOf(localProvider)
        }

        val primary = orderedProviders.first()
        var firstFailureReason: String? = null
        var sawQuotaIssue = false

        for (provider in orderedProviders) {
            val cacheKey = cacheManager.storyboardKey(request, provider.providerId)
            val cached = cacheManager.getCachedStoryboard(cacheKey)
            if (cached != null) {
                return if (provider == primary || firstFailureReason == null) {
                    ProviderResult.Success(cached, providerName = provider.displayName, fromCache = true)
                } else {
                    ProviderResult.FallbackUsed(
                        data = cached,
                        primaryProvider = primary.displayName,
                        fallbackProvider = "${provider.displayName} (Cached)",
                        reason = firstFailureReason,
                        isQuotaOrAuthIssue = sawQuotaIssue
                    )
                }
            }

            when (val result = provider.generateStoryboard(request)) {
                is ProviderResult.Success -> {
                    cacheManager.putStoryboard(cacheKey, result.data)
                    return if (firstFailureReason == null) {
                        result
                    } else {
                        ProviderResult.FallbackUsed(
                            data = result.data,
                            primaryProvider = primary.displayName,
                            fallbackProvider = provider.displayName,
                            reason = firstFailureReason,
                            isQuotaOrAuthIssue = sawQuotaIssue
                        )
                    }
                }
                is ProviderResult.FallbackUsed -> {
                    cacheManager.putStoryboard(cacheKey, result.data)
                    return result
                }
                is ProviderResult.QuotaExceeded -> {
                    sawQuotaIssue = true
                    if (firstFailureReason == null) {
                        firstFailureReason = "${provider.displayName}: ${result.message}"
                    }
                }
                is ProviderResult.Failure -> {
                    if (firstFailureReason == null) {
                        firstFailureReason = "${provider.displayName}: ${result.message}"
                    }
                }
            }
        }

        return ProviderResult.Failure(
            providerName = primary.displayName,
            message = firstFailureReason ?: "All storyboard providers failed."
        )
    }
}
