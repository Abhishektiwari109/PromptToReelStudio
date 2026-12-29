package com.prompttoreel.studio.data.mixer

import com.prompttoreel.studio.data.sfx.CanonicalSfxTag
import com.prompttoreel.studio.data.sfx.SfxEngine
import com.prompttoreel.studio.data.sfx.SfxPromptTagMapper
import com.prompttoreel.studio.domain.model.SceneAsset
import com.prompttoreel.studio.domain.model.SfxTrackItem
import com.prompttoreel.studio.domain.model.ToneStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

class AudioSfxMixer(
    private val sfxEngine: SfxEngine,
    private val tagMapper: SfxPromptTagMapper = SfxPromptTagMapper()
) {

    fun buildInitialSfxTimeline(
        scenes: List<SceneAsset>,
        tone: ToneStyle,
        allowProceduralFallback: Boolean
    ): List<SfxTrackItem> {
        val items = mutableListOf<SfxTrackItem>()
        var cursorMs = 0L

        for (scene in scenes) {
            val sceneDurationMs = (scene.plan.durationSeconds * 1000.0).toLong().coerceAtLeast(1500L)
            val tags = tagMapper.mapSceneToCanonicalTags(scene.plan, tone)

            for (tag in tags) {
                val startMs = when (tag) {
                    CanonicalSfxTag.WHOOSH_OUT -> (cursorMs + sceneDurationMs - tag.defaultDurationMs).coerceAtLeast(cursorMs)
                    CanonicalSfxTag.RISER -> (cursorMs + sceneDurationMs - tag.defaultDurationMs).coerceAtLeast(cursorMs)
                    CanonicalSfxTag.UI_CLICK, CanonicalSfxTag.CHIME -> cursorMs + 250L
                    else -> cursorMs
                }
                val item = sfxEngine.resolveSfxClip(
                    tag = tag,
                    sceneIndex = scene.sceneIndex,
                    startMs = startMs,
                    sceneDurationMs = sceneDurationMs,
                    allowProceduralFallback = allowProceduralFallback
                )
                if (item != null) {
                    items.add(item)
                }
            }
            cursorMs += sceneDurationMs
        }

        return items
    }

    suspend fun mixTimelineToWav(
        scenes: List<SceneAsset>,
        sfxTracks: List<SfxTrackItem>,
        ambienceDuckingDb: Float,
        outputWavFile: File
    ): File = withContext(Dispatchers.IO) {
        val sampleRate = 44100
        val totalDurationMs = scenes.sumOf { (it.plan.durationSeconds * 1000.0).toLong().coerceAtLeast(1500L) }
        val totalSamples = ((totalDurationMs / 1000.0) * sampleRate).toInt().coerceAtLeast(sampleRate)
        val mixBuffer = DoubleArray(totalSamples)

        // Track active VO intervals for ambience ducking
        val voActiveMask = BooleanArray(totalSamples)
        var sceneStartMs = 0L
        for (scene in scenes) {
            val sceneDurationMs = (scene.plan.durationSeconds * 1000.0).toLong().coerceAtLeast(1500L)
            val voSamples = readWavMonoSamples(File(scene.voAudioPath))
            val startSample = ((sceneStartMs / 1000.0) * sampleRate).toInt()
            if (voSamples != null) {
                for (i in voSamples.indices) {
                    val idx = startSample + i
                    if (idx in 0 until totalSamples) {
                        mixBuffer[idx] += voSamples[i] * 0.95
                        voActiveMask[idx] = true
                    }
                }
            } else {
                // Mark VO window based on estimated duration even if WAV wasn't readable
                val endSample = (startSample + ((scene.voDurationMs / 1000.0) * sampleRate).toInt())
                    .coerceAtMost(totalSamples)
                for (idx in startSample until endSample) {
                    voActiveMask[idx] = true
                }
            }
            sceneStartMs += sceneDurationMs
        }

        val duckLinearGain = 10.0.pow((ambienceDuckingDb / 20.0).toDouble()).coerceIn(0.05, 0.85)

        // Mix SFX tracks (skip muted, duck ambient beds under VO)
        for (sfx in sfxTracks) {
            if (sfx.isMuted) continue
            val sfxSamples = readWavMonoSamples(File(sfx.audioPath)) ?: continue
            val startSample = ((sfx.startMs / 1000.0) * sampleRate).toInt()
            val maxSamples = ((sfx.durationMs / 1000.0) * sampleRate).toInt().coerceAtMost(sfxSamples.size)

            for (i in 0 until maxSamples) {
                val idx = startSample + i
                if (idx in 0 until totalSamples) {
                    val duckMultiplier = if (sfx.isAmbientBed && voActiveMask[idx]) duckLinearGain else 1.0
                    mixBuffer[idx] += sfxSamples[i] * sfx.volume * duckMultiplier
                }
            }
        }

        // Soft limiter + 16-bit PCM output
        val pcmOut = ShortArray(totalSamples)
        for (i in mixBuffer.indices) {
            val limited = mixBuffer[i].coerceIn(-0.98, 0.98)
            pcmOut[i] = (limited * Short.MAX_VALUE).toInt().toShort()
        }

        outputWavFile.parentFile?.mkdirs()
        writeWavFile(outputWavFile, pcmOut, sampleRate)
        outputWavFile
    }

    fun writeSrtSubtitles(scenes: List<SceneAsset>, outputSrtFile: File): File {
        val sb = StringBuilder()
        var cursorMs = 0L
        scenes.forEachIndexed { idx, scene ->
            val durMs = (scene.plan.durationSeconds * 1000.0).toLong().coerceAtLeast(1500L)
            val startStr = formatSrtTime(cursorMs)
            val endStr = formatSrtTime(cursorMs + durMs - 100L)
            sb.append("${idx + 1}\n")
            sb.append("$startStr --> $endStr\n")
            sb.append("${scene.plan.voLine.trim()}\n\n")
            cursorMs += durMs
        }
        outputSrtFile.parentFile?.mkdirs()
        outputSrtFile.writeText(sb.toString())
        return outputSrtFile
    }

    private fun formatSrtTime(ms: Long): String {
        val hours = ms / 3_600_000
        val minutes = (ms % 3_600_000) / 60_000
        val seconds = (ms % 60_000) / 1_000
        val millis = ms % 1_000
        return String.format("%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun readWavMonoSamples(file: File): DoubleArray? {
        if (!file.exists() || file.length() < 44L) return null
        return runCatching {
            val bytes = file.readBytes()
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            // Standard 44-byte PCM WAV header check
            val channels = buf.getShort(22).toInt().coerceAtLeast(1)
            val bitsPerSample = buf.getShort(34).toInt()
            if (bitsPerSample != 16) return null
            val dataOffset = findDataChunkOffset(bytes) ?: 44
            val sampleCount = (bytes.size - dataOffset) / (2 * channels)
            if (sampleCount <= 0) return null
            val out = DoubleArray(sampleCount)
            var pos = dataOffset
            for (i in 0 until sampleCount) {
                var sum = 0.0
                for (c in 0 until channels) {
                    if (pos + 1 < bytes.size) {
                        val s = ((bytes[pos + 1].toInt() shl 8) or (bytes[pos].toInt() and 0xFF)).toShort()
                        sum += s / 32768.0
                    }
                    pos += 2
                }
                out[i] = sum / channels
            }
            out
        }.getOrNull()
    }

    private fun findDataChunkOffset(bytes: ByteArray): Int? {
        var i = 12
        while (i + 8 < bytes.size) {
            val id = String(bytes, i, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(bytes, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (id == "data") return i + 8
            i += 8 + size.coerceAtLeast(0)
        }
        return null
    }

    private fun writeWavFile(file: File, samples: ShortArray, sampleRate: Int) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        val pcmBuffer = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) pcmBuffer.putShort(s)
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcmBuffer.array())
        }
    }
}
