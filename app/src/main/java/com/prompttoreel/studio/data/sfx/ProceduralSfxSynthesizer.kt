package com.prompttoreel.studio.data.sfx

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Kotlin PCM WAV procedural SFX synthesizer.
 * Acts as an always-available fallback when bundled asset pack clips are absent.
 */
class ProceduralSfxSynthesizer(
    private val sampleRate: Int = 44100
) {

    fun synthesizeToWav(tag: CanonicalSfxTag, durationMs: Long, outputFile: File): File {
        val effectiveMs = durationMs.coerceAtLeast(120L)
        val totalSamples = ((effectiveMs / 1000.0) * sampleRate).toInt().coerceAtLeast(1)
        val samples = ShortArray(totalSamples)
        val rng = Random(tag.ordinal * 997 + 42)

        var lpState = 0.0
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            val progress = i.toDouble() / totalSamples
            val rawSample = when (tag) {
                CanonicalSfxTag.WHOOSH_IN -> {
                    val env = sin(PI * progress)
                    val noise = rng.nextDouble(-1.0, 1.0)
                    val alpha = 0.04 + 0.35 * progress
                    lpState += alpha * (noise - lpState)
                    lpState * env * 0.65
                }
                CanonicalSfxTag.WHOOSH_OUT -> {
                    val env = sin(PI * progress)
                    val noise = rng.nextDouble(-1.0, 1.0)
                    val alpha = 0.38 - 0.34 * progress
                    lpState += alpha * (noise - lpState)
                    lpState * env * 0.65
                }
                CanonicalSfxTag.GLITCH -> {
                    val gate = if ((i / 900) % 2 == 0) 1.0 else 0.15
                    val env = (1.0 - progress) * gate
                    val carrier = sin(2.0 * PI * (320.0 + 900.0 * ((i / 600) % 3)) * t)
                    val mod = sin(2.0 * PI * 95.0 * t)
                    (carrier * mod + rng.nextDouble(-0.25, 0.25)) * env * 0.5
                }
                CanonicalSfxTag.CHIME -> {
                    val env = exp(-3.5 * t)
                    val f1 = sin(2.0 * PI * 880.0 * t)
                    val f2 = 0.5 * sin(2.0 * PI * 1318.5 * t)
                    val f3 = 0.25 * sin(2.0 * PI * 1760.0 * t)
                    (f1 + f2 + f3) * env * 0.42
                }
                CanonicalSfxTag.UI_CLICK -> {
                    val env = exp(-28.0 * t)
                    val tone = sin(2.0 * PI * 1450.0 * t) + 0.4 * sin(2.0 * PI * 2900.0 * t)
                    tone * env * 0.55
                }
                CanonicalSfxTag.RISER -> {
                    val freq = 110.0 + 780.0 * (progress * progress)
                    val env = progress * sin(PI * progress.coerceAtMost(0.98))
                    val osc = sin(2.0 * PI * freq * t) + 0.35 * sin(2.0 * PI * freq * 1.5 * t)
                    osc * env * 0.45
                }
                CanonicalSfxTag.AMBIENT_BED -> {
                    val fadeIn = (progress / 0.12).coerceAtMost(1.0)
                    val fadeOut = ((1.0 - progress) / 0.15).coerceAtMost(1.0)
                    val env = fadeIn * fadeOut
                    val chord = sin(2.0 * PI * 196.0 * t) +
                        0.6 * sin(2.0 * PI * 246.94 * t) +
                        0.5 * sin(2.0 * PI * 293.66 * t)
                    chord * env * 0.14
                }
                CanonicalSfxTag.LOW_DRONE -> {
                    val fadeIn = (progress / 0.10).coerceAtMost(1.0)
                    val fadeOut = ((1.0 - progress) / 0.12).coerceAtMost(1.0)
                    val env = fadeIn * fadeOut
                    val sub = sin(2.0 * PI * 65.41 * t) + 0.45 * sin(2.0 * PI * 98.0 * t)
                    sub * env * 0.22
                }
                CanonicalSfxTag.IMPACT -> {
                    val env = exp(-6.5 * t)
                    val freq = 140.0 * exp(-4.0 * t) + 42.0
                    val thud = sin(2.0 * PI * freq * t)
                    val transient = rng.nextDouble(-0.4, 0.4) * exp(-35.0 * t)
                    (thud + transient) * env * 0.72
                }
                CanonicalSfxTag.PAGE_TURN -> {
                    val env = sin(PI * progress) * exp(-1.5 * t)
                    val noise = rng.nextDouble(-1.0, 1.0)
                    lpState += 0.25 * (noise - lpState)
                    (noise - lpState) * env * 0.45
                }
            }

            val clamped = (rawSample * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            samples[i] = clamped.toShort()
        }

        outputFile.parentFile?.mkdirs()
        writeWavFile(outputFile, samples, sampleRate)
        return outputFile
    }

    private fun writeWavFile(file: File, samples: ShortArray, sampleRate: Int) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }

        val pcmBuffer = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            pcmBuffer.putShort(s)
        }

        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcmBuffer.array())
        }
    }
}
