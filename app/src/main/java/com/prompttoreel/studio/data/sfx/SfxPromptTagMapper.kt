package com.prompttoreel.studio.data.sfx

import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.model.ToneStyle

class SfxPromptTagMapper {

    fun mapSceneToCanonicalTags(scene: ScenePlan, tone: ToneStyle): List<CanonicalSfxTag> {
        val mapped = mutableListOf<CanonicalSfxTag>()

        for (rawTag in scene.sfxTags) {
            val exact = CanonicalSfxTag.fromTag(rawTag)
            if (exact != null) {
                mapped.add(exact)
            } else {
                mapped.add(mapFuzzyTag(rawTag))
            }
        }

        // Enrich from headline/VO keywords if sparse
        val combinedText = "${scene.headline} ${scene.voLine} ${scene.visualPrompt}".lowercase()
        if (mapped.isEmpty()) {
            mapped.add(CanonicalSfxTag.WHOOSH_IN)
        }
        if (mapped.none { it.isAmbientBed }) {
            val bed = when (tone) {
                ToneStyle.EDITORIAL_NEWS, ToneStyle.DOCUMENTARY -> CanonicalSfxTag.LOW_DRONE
                else -> CanonicalSfxTag.AMBIENT_BED
            }
            mapped.add(bed)
        }
        if (combinedText.contains("data") || combinedText.contains("screen") || combinedText.contains("app")) {
            if (CanonicalSfxTag.UI_CLICK !in mapped) mapped.add(CanonicalSfxTag.UI_CLICK)
        }
        if (combinedText.contains("break") || combinedText.contains("turn") || combinedText.contains("change")) {
            if (CanonicalSfxTag.RISER !in mapped && mapped.size < 4) mapped.add(CanonicalSfxTag.RISER)
        }

        return mapped.distinct()
    }

    fun mapFuzzyTag(rawTag: String): CanonicalSfxTag {
        val t = rawTag.lowercase()
        return when {
            "whoosh" in t && "out" in t -> CanonicalSfxTag.WHOOSH_OUT
            "whoosh" in t || "swoosh" in t || "swipe" in t || "transition" in t -> CanonicalSfxTag.WHOOSH_IN
            "click" in t || "tap" in t || "beep" in t || "ui" in t || "pop" in t -> CanonicalSfxTag.UI_CLICK
            "glitch" in t || "static" in t || "digital" in t || "error" in t -> CanonicalSfxTag.GLITCH
            "chime" in t || "bell" in t || "sparkle" in t || "ding" in t -> CanonicalSfxTag.CHIME
            "riser" in t || "build" in t || "swell" in t || "tension" in t -> CanonicalSfxTag.RISER
            "drone" in t || "sub" in t || "hum" in t -> CanonicalSfxTag.LOW_DRONE
            "ambient" in t || "pad" in t || "bed" in t || "atmosphere" in t -> CanonicalSfxTag.AMBIENT_BED
            "impact" in t || "hit" in t || "boom" in t || "thud" in t -> CanonicalSfxTag.IMPACT
            "page" in t || "paper" in t || "flip" in t -> CanonicalSfxTag.PAGE_TURN
            else -> CanonicalSfxTag.WHOOSH_IN
        }
    }
}
