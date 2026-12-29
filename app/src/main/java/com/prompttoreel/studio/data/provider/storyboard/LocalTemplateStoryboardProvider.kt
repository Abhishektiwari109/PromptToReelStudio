package com.prompttoreel.studio.data.provider.storyboard

import com.prompttoreel.studio.domain.model.KenBurnsPreset
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.SafeModeGuardrail
import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.model.Storyboard
import com.prompttoreel.studio.domain.model.ToneStyle
import com.prompttoreel.studio.domain.provider.StoryboardProvider

class LocalTemplateStoryboardProvider : StoryboardProvider {

    override val providerId: String = "local_template"
    override val displayName: String = "Local Template Planner (Offline)"
    override val requiresApiKey: Boolean = false

    override suspend fun generateStoryboard(request: ReelRequest): ProviderResult<Storyboard> {
        val rawPrompt = request.prompt.trim().ifBlank { "An untold story of everyday integrity." }
        val clauses = rawPrompt
            .split(Regex("[.!?;\\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val targetScenes = (request.targetDurationSeconds / 6).coerceIn(3, 6)
        val perSceneDuration = (request.targetDurationSeconds.toDouble() / targetScenes).coerceIn(3.5, 10.0)

        val beats = buildSceneBeats(rawPrompt, clauses, targetScenes, request.tone)

        val scenes = beats.mapIndexed { idx, beat ->
            val preset = KenBurnsPreset.entries[idx % KenBurnsPreset.entries.size]
            val sfx = when (idx) {
                0 -> listOf("whoosh_in", "low_drone")
                beats.lastIndex -> listOf("riser", "chime", "whoosh_out")
                else -> listOf("page_turn", "ui_click", "ambient_bed")
            }
            ScenePlan(
                index = idx + 1,
                durationSeconds = perSceneDuration,
                headline = beat.headline,
                visualPrompt = SafeModeGuardrail.applyToVisualPrompt(
                    beat.visualDescription,
                    request.noBrandLogosSafeMode
                ),
                voLine = beat.voLine,
                sfxTags = sfx,
                kenBurnsPreset = preset
            )
        }

        val storyboard = Storyboard(
            title = rawPrompt.take(48).trimEnd('.', ',', ' '),
            tone = request.tone,
            aspectRatio = request.aspectRatio,
            safeModeApplied = request.noBrandLogosSafeMode,
            scenes = scenes,
            providerUsed = displayName
        )

        return ProviderResult.Success(storyboard, providerName = displayName)
    }

    private data class Beat(
        val headline: String,
        val visualDescription: String,
        val voLine: String
    )

    private fun buildSceneBeats(
        topic: String,
        clauses: List<String>,
        count: Int,
        tone: ToneStyle
    ): List<Beat> {
        val topicShort = topic.take(64)
        val defaults = listOf(
            Beat(
                headline = "The Opening Question",
                visualDescription = "Dark editorial wide frame introducing $topicShort, dramatic soft lighting",
                voLine = clauses.getOrNull(0) ?: "Every lasting change begins with a single moment of clarity about $topicShort."
            ),
            Beat(
                headline = "Beneath the Surface",
                visualDescription = "Close-up documentary composition illustrating the human context of $topicShort",
                voLine = clauses.getOrNull(1) ?: "Look closer at the details that rarely make the headlines."
            ),
            Beat(
                headline = "The Turning Point",
                visualDescription = "High-contrast geometric editorial frame showing tension and decision around $topicShort",
                voLine = clauses.getOrNull(2) ?: "When convenience competes with principle, the choice defines what follows."
            ),
            Beat(
                headline = "The Ripple Effect",
                visualDescription = "Warm atmospheric scene showing community impact and quiet progress",
                voLine = clauses.getOrNull(3) ?: "Small, honest actions compound faster than loud promises."
            ),
            Beat(
                headline = "Looking Ahead",
                visualDescription = "Minimalist horizon composition with calm ${tone.label.lowercase()} mood",
                voLine = clauses.getOrNull(4) ?: "The standard we keep today becomes the story tomorrow remembers."
            ),
            Beat(
                headline = "Key Takeaway",
                visualDescription = "Clean typographic closing card summarizing $topicShort",
                voLine = "Remember this perspective and share what matters."
            )
        )
        return defaults.take(count)
    }
}
