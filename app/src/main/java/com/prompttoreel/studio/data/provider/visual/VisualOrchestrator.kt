package com.prompttoreel.studio.data.provider.visual

import com.prompttoreel.studio.data.cache.GenerationCacheManager
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.data.settings.VisualProviderChoice
import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.provider.VisualProvider
import java.io.File

class VisualOrchestrator(
    private val freeImageApiProvider: VisualProvider,
    private val localMotionGraphicsProvider: VisualProvider,
    private val cacheManager: GenerationCacheManager,
    private val settingsProvider: suspend () -> ProviderSettings
) {
    suspend fun generateVisual(
        scene: ScenePlan,
        aspectRatio: AspectRatio,
        safeMode: Boolean
    ): ProviderResult<File> {
        val settings = settingsProvider()
        val orderedProviders = when (settings.visualProvider) {
            VisualProviderChoice.AUTO -> listOf(freeImageApiProvider, localMotionGraphicsProvider)
            VisualProviderChoice.FREE_IMAGE_API -> listOf(freeImageApiProvider, localMotionGraphicsProvider)
            VisualProviderChoice.LOCAL_MOTION_GRAPHICS -> listOf(localMotionGraphicsProvider)
        }

        val primary = orderedProviders.first()
        var firstFailureReason: String? = null
        var sawQuotaIssue = false

        for (provider in orderedProviders) {
            val targetFile = cacheManager.visualFileFor(
                visualPrompt = scene.visualPrompt,
                aspectRatio = aspectRatio,
                safeMode = safeMode,
                providerId = provider.providerId
            )

            if (cacheManager.hasValidCachedFile(targetFile, minBytes = 1024L)) {
                return if (provider == primary || firstFailureReason == null) {
                    ProviderResult.Success(targetFile, providerName = provider.displayName, fromCache = true)
                } else {
                    ProviderResult.FallbackUsed(
                        data = targetFile,
                        primaryProvider = primary.displayName,
                        fallbackProvider = "${provider.displayName} (Cached)",
                        reason = firstFailureReason,
                        isQuotaOrAuthIssue = sawQuotaIssue
                    )
                }
            }

            // One retry for transient network failures on remote provider
            val attempts = if (provider == freeImageApiProvider) 2 else 1
            var lastResult: ProviderResult<File>? = null
            repeat(attempts) {
                val res = provider.generateSceneVisual(scene, aspectRatio, safeMode, targetFile)
                lastResult = res
                if (res is ProviderResult.Success || res is ProviderResult.FallbackUsed) {
                    return if (firstFailureReason == null) {
                        res
                    } else {
                        ProviderResult.FallbackUsed(
                            data = targetFile,
                            primaryProvider = primary.displayName,
                            fallbackProvider = provider.displayName,
                            reason = firstFailureReason!!,
                            isQuotaOrAuthIssue = sawQuotaIssue
                        )
                    }
                }
                if (res is ProviderResult.QuotaExceeded) {
                    return@repeat
                }
            }

            when (val failed = lastResult) {
                is ProviderResult.QuotaExceeded -> {
                    sawQuotaIssue = true
                    if (firstFailureReason == null) {
                        firstFailureReason = "${provider.displayName}: ${failed.message}"
                    }
                }
                is ProviderResult.Failure -> {
                    if (firstFailureReason == null) {
                        firstFailureReason = "${provider.displayName}: ${failed.message}"
                    }
                }
                else -> Unit
            }
        }

        return ProviderResult.Failure(
            providerName = primary.displayName,
            message = firstFailureReason ?: "All visual providers failed."
        )
    }
}
