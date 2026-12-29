package com.prompttoreel.studio.data.export

import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.KenBurnsPreset
import com.prompttoreel.studio.domain.model.SceneAsset
import com.prompttoreel.studio.domain.model.SfxTrackItem
import java.io.File
import kotlin.math.pow

data class FfmpegRenderSpec(
    val aspectRatio: AspectRatio,
    val scenes: List<SceneAsset>,
    val sfxTracks: List<SfxTrackItem>,
    val subtitleSrtFile: File,
    val mixedAudioFile: File?,
    val ambienceDuckingDb: Float,
    val outputMp4File: File
)

class FfmpegCommandBuilder {

    fun buildCommandArgs(spec: FfmpegRenderSpec): List<String> {
        val args = mutableListOf<String>("-y")
        val width = spec.aspectRatio.width
        val height = spec.aspectRatio.height
        val fps = 30

        // 1. Scene visual inputs
        spec.scenes.forEach { scene ->
            args.addAll(
                listOf(
                    "-loop", "1",
                    "-t", String.format("%.2f", scene.plan.durationSeconds),
                    "-i", scene.imagePath
                )
            )
        }

        val voStartIndex = spec.scenes.size
        // 2. VO inputs
        spec.scenes.forEach { scene ->
            args.addAll(listOf("-i", scene.voAudioPath))
        }

        val activeSfx = spec.sfxTracks.filter { !it.isMuted }
        val sfxStartIndex = voStartIndex + spec.scenes.size
        // 3. SFX inputs
        activeSfx.forEach { sfx ->
            args.addAll(listOf("-i", sfx.audioPath))
        }

        // 4. Build filter_complex for Ken Burns + Concat + Subtitles + VO/SFX Ducking Mix
        val filterParts = mutableListOf<String>()

        spec.scenes.forEachIndexed { idx, scene ->
            val frames = (scene.plan.durationSeconds * fps).toInt().coerceAtLeast(30)
            val zoomExpr = when (scene.plan.kenBurnsPreset) {
                KenBurnsPreset.ZOOM_IN_SLOW -> "z='min(zoom+0.0012,1.15)':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'"
                KenBurnsPreset.ZOOM_OUT_SLOW -> "z='if(lte(zoom,1.0),1.15,max(1.0,zoom-0.0012))':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'"
                KenBurnsPreset.PAN_LEFT_TO_RIGHT -> "z='1.10':x='(iw-iw/zoom)*on/$frames':y='ih/2-(ih/zoom/2)'"
                KenBurnsPreset.PAN_RIGHT_TO_LEFT -> "z='1.10':x='(iw-iw/zoom)*(1-on/$frames)':y='ih/2-(ih/zoom/2)'"
            }
            filterParts.add(
                "[$idx:v]scale=${width * 2}:${height * 2}:force_original_aspect_ratio=increase," +
                    "crop=${width * 2}:${height * 2}," +
                    "zoompan=$zoomExpr:d=$frames:s=${width}x${height}:fps=$fps," +
                    "setsar=1[v$idx]"
            )
        }

        val concatInputs = spec.scenes.indices.joinToString("") { "[v$it]" }
        val srtEscaped = spec.subtitleSrtFile.absolutePath.replace(":", "\\:")
        filterParts.add(
            "${concatInputs}concat=n=${spec.scenes.size}:v=1:a=0[vconcat]"
        )
        filterParts.add(
            "[vconcat]subtitles='$srtEscaped':force_style='FontSize=18,PrimaryColour=&H00FFFFFF,OutlineColour=&H00000000,Outline=2,Alignment=2,MarginV=36'[vout]"
        )

        // Audio delays and ducking
        val audioMixLabels = mutableListOf<String>()
        var cursorMs = 0L
        spec.scenes.forEachIndexed { idx, scene ->
            val inputIdx = voStartIndex + idx
            val label = "[vo$idx]"
            filterParts.add("[$inputIdx:a]adelay=${cursorMs}|${cursorMs},volume=1.0$label")
            audioMixLabels.add(label)
            cursorMs += (scene.plan.durationSeconds * 1000.0).toLong().coerceAtLeast(1500L)
        }

        val duckFactor = 10.0.pow((spec.ambienceDuckingDb / 20.0).toDouble()).coerceIn(0.05, 0.85)
        activeSfx.forEachIndexed { idx, sfx ->
            val inputIdx = sfxStartIndex + idx
            val label = "[sfx$idx]"
            val effectiveVol = if (sfx.isAmbientBed) sfx.volume * duckFactor else sfx.volume.toDouble()
            filterParts.add(
                "[$inputIdx:a]adelay=${sfx.startMs}|${sfx.startMs},volume=${String.format("%.2f", effectiveVol)}$label"
            )
            audioMixLabels.add(label)
        }

        filterParts.add(
            "${audioMixLabels.joinToString("")}amix=inputs=${audioMixLabels.size}:duration=longest:dropout_transition=2[aout]"
        )

        args.addAll(
            listOf(
                "-filter_complex", filterParts.joinToString(";"),
                "-map", "[vout]",
                "-map", "[aout]",
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-pix_fmt", "yuv420p",
                "-c:a", "aac",
                "-b:a", "192k",
                "-movflags", "+faststart",
                spec.outputMp4File.absolutePath
            )
        )

        return args
    }

    fun buildCommandString(spec: FfmpegRenderSpec): String {
        return "ffmpeg " + buildCommandArgs(spec).joinToString(" ") { arg ->
            if (arg.contains(" ") || arg.contains(";") || arg.contains(":")) "\"$arg\"" else arg
        }
    }
}
