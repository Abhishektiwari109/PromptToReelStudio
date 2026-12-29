package com.prompttoreel.studio.data.sfx

import android.content.Context
import com.prompttoreel.studio.data.cache.GenerationCacheManager
import com.prompttoreel.studio.domain.model.SfxSourceKind
import com.prompttoreel.studio.domain.model.SfxTrackItem
import java.io.File
import java.util.UUID

class SfxEngine(
    private val context: Context?,
    private val cacheManager: GenerationCacheManager,
    private val synthesizer: ProceduralSfxSynthesizer = ProceduralSfxSynthesizer()
) {

    fun resolveSfxClip(
        tag: CanonicalSfxTag,
        sceneIndex: Int,
        startMs: Long,
        sceneDurationMs: Long,
        allowProceduralFallback: Boolean = true
    ): SfxTrackItem? {
        val targetDurationMs = if (tag.isAmbientBed) {
            sceneDurationMs.coerceAtLeast(1500L)
        } else {
            tag.defaultDurationMs
        }

        val cacheFile = File(cacheManager.sfxCacheDir(), "${tag.tag}_${targetDurationMs}.wav")
        if (cacheManager.hasValidCachedFile(cacheFile, minBytes = 128L)) {
            return SfxTrackItem(
                id = UUID.randomUUID().toString(),
                sceneIndex = sceneIndex,
                tag = tag.tag,
                displayName = tag.displayName,
                audioPath = cacheFile.absolutePath,
                startMs = startMs,
                durationMs = targetDurationMs,
                volume = if (tag.isAmbientBed) 0.35f else 0.85f,
                isAmbientBed = tag.isAmbientBed,
                sourceKind = SfxSourceKind.PACK_ASSET
            )
        }

        // Try bundled offline asset pack (assets/sfx/<tag>.wav) first
        val assetCopied = tryCopyBundledAsset(tag, cacheFile)
        if (assetCopied) {
            return SfxTrackItem(
                id = UUID.randomUUID().toString(),
                sceneIndex = sceneIndex,
                tag = tag.tag,
                displayName = tag.displayName,
                audioPath = cacheFile.absolutePath,
                startMs = startMs,
                durationMs = targetDurationMs,
                volume = if (tag.isAmbientBed) 0.35f else 0.85f,
                isAmbientBed = tag.isAmbientBed,
                sourceKind = SfxSourceKind.PACK_ASSET
            )
        }

        if (!allowProceduralFallback) return null

        synthesizer.synthesizeToWav(tag, targetDurationMs, cacheFile)
        return SfxTrackItem(
            id = UUID.randomUUID().toString(),
            sceneIndex = sceneIndex,
            tag = tag.tag,
            displayName = tag.displayName,
            audioPath = cacheFile.absolutePath,
            startMs = startMs,
            durationMs = targetDurationMs,
            volume = if (tag.isAmbientBed) 0.35f else 0.85f,
            isAmbientBed = tag.isAmbientBed,
            sourceKind = SfxSourceKind.PROCEDURAL_SYNTH
        )
    }

    private fun tryCopyBundledAsset(tag: CanonicalSfxTag, outFile: File): Boolean {
        val ctx = context ?: return false
        return runCatching {
            ctx.assets.open("sfx/${tag.tag}.wav").use { input ->
                outFile.parentFile?.mkdirs()
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            true
        }.getOrDefault(false)
    }
}
