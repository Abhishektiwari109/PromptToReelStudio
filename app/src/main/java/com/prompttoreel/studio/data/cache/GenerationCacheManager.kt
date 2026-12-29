package com.prompttoreel.studio.data.cache

import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.ReelRequest
import com.prompttoreel.studio.domain.model.Storyboard
import com.prompttoreel.studio.domain.model.ToneStyle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

class GenerationCacheManager(private val cacheRootDir: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val storyboardDir = File(cacheRootDir, "storyboards").apply { mkdirs() }
    private val visualsDir = File(cacheRootDir, "visuals").apply { mkdirs() }
    private val voiceoverDir = File(cacheRootDir, "voiceover").apply { mkdirs() }
    private val sfxDir = File(cacheRootDir, "sfx").apply { mkdirs() }
    private val projectsDir = File(cacheRootDir, "projects").apply { mkdirs() }

    fun storyboardKey(request: ReelRequest, providerId: String): String {
        val raw = listOf(
            request.prompt.trim().lowercase(),
            request.aspectRatio.name,
            request.targetDurationSeconds.toString(),
            request.tone.name,
            request.noBrandLogosSafeMode.toString(),
            providerId
        ).joinToString("|")
        return sha256(raw)
    }

    fun getCachedStoryboard(key: String): Storyboard? {
        val file = File(storyboardDir, "$key.json")
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString<Storyboard>(file.readText())
        }.getOrNull()
    }

    fun putStoryboard(key: String, storyboard: Storyboard) {
        val file = File(storyboardDir, "$key.json")
        file.writeText(json.encodeToString(storyboard))
    }

    fun visualFileFor(
        visualPrompt: String,
        aspectRatio: AspectRatio,
        safeMode: Boolean,
        providerId: String
    ): File {
        val key = sha256(
            listOf(
                visualPrompt.trim().lowercase(),
                aspectRatio.name,
                safeMode.toString(),
                providerId
            ).joinToString("|")
        )
        return File(visualsDir, "$key.png")
    }

    fun hasValidCachedFile(file: File, minBytes: Long = 256L): Boolean {
        return file.exists() && file.length() >= minBytes
    }

    fun voiceoverFileFor(text: String, tone: ToneStyle, providerId: String): File {
        val key = sha256(
            listOf(
                text.trim(),
                tone.name,
                providerId
            ).joinToString("|")
        )
        return File(voiceoverDir, "$key.wav")
    }

    fun sfxCacheDir(): File = sfxDir

    fun projectWorkDir(projectId: String): File =
        File(projectsDir, projectId).apply { mkdirs() }

    fun totalCacheSizeBytes(): Long = calculateDirSize(cacheRootDir)

    fun clearAllCache(): Long {
        val freed = totalCacheSizeBytes()
        listOf(storyboardDir, visualsDir, voiceoverDir, sfxDir, projectsDir).forEach { dir ->
            dir.deleteRecursively()
            dir.mkdirs()
        }
        return freed
    }

    private fun calculateDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }.take(24)
    }
}
