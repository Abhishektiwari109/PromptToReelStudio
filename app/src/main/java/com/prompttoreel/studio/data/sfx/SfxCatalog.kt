package com.prompttoreel.studio.data.sfx

enum class CanonicalSfxTag(
    val tag: String,
    val displayName: String,
    val defaultDurationMs: Long,
    val isAmbientBed: Boolean = false
) {
    WHOOSH_IN("whoosh_in", "Whoosh In", 650L),
    WHOOSH_OUT("whoosh_out", "Whoosh Out", 650L),
    GLITCH("glitch", "Digital Glitch", 420L),
    CHIME("chime", "Editorial Chime", 1100L),
    UI_CLICK("ui_click", "UI Click", 180L),
    RISER("riser", "Tension Riser", 1600L),
    AMBIENT_BED("ambient_bed", "Ambient Bed", 5000L, isAmbientBed = true),
    LOW_DRONE("low_drone", "Low Drone", 5000L, isAmbientBed = true),
    IMPACT("impact", "Sub Impact", 800L),
    PAGE_TURN("page_turn", "Page Turn", 450L);

    companion object {
        fun fromTag(raw: String): CanonicalSfxTag? =
            entries.find { it.tag.equals(raw.trim(), ignoreCase = true) }
    }
}
