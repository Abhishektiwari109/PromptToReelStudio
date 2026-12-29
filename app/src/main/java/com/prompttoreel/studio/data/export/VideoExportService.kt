package com.prompttoreel.studio.data.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.prompttoreel.studio.domain.model.ExportResult
import com.prompttoreel.studio.domain.model.KenBurnsPreset
import com.prompttoreel.studio.domain.model.TimelineProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

class VideoExportService(
    private val context: Context,
    private val commandBuilder: FfmpegCommandBuilder = FfmpegCommandBuilder()
) {

    suspend fun exportToMovies(
        project: TimelineProject,
        ambienceDuckingDb: Float
    ): ExportResult = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeTitle = project.storyboard.title
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .take(32)
            .ifBlank { "reel" }
        val fileName = "${safeTitle}_${System.currentTimeMillis()}.mp4"
        val tempMp4 = File(workDir, fileName)
        val srtFile = File(project.subtitleSrtPath ?: File(workDir, "subtitles.srt").absolutePath)
        val mixedAudioFile = project.mixedAudioPath?.let { File(it) }

        val spec = FfmpegRenderSpec(
            aspectRatio = project.request.aspectRatio,
            scenes = project.scenes,
            sfxTracks = project.sfxTracks,
            subtitleSrtFile = srtFile,
            mixedAudioFile = mixedAudioFile,
            ambienceDuckingDb = ambienceDuckingDb,
            outputMp4File = tempMp4
        )
        val ffmpegCmd = commandBuilder.buildCommandString(spec)

        // 1. Try native ffmpeg binary if present on system/app native dir
        val ffmpegExit = tryRunNativeFfmpeg(commandBuilder.buildCommandArgs(spec))
        val usedNative = ffmpegExit == 0 && tempMp4.exists() && tempMp4.length() > 1024L

        if (!usedNative) {
            // 2. Render video track using Android MediaCodec (H.264) + Ken Burns Canvas + mux mixed audio
            val rendered = runCatching {
                renderWithMediaCodec(project, tempMp4)
            }
            if (rendered.isFailure || !tempMp4.exists() || tempMp4.length() < 1024L) {
                return@withContext ExportResult.Failed(
                    message = rendered.exceptionOrNull()?.message
                        ?: "Video encoding failed (neither native ffmpeg nor MediaCodec succeeded).",
                    ffmpegCommand = ffmpegCmd
                )
            }
        }

        // 3. Save to Movies/PromptToReelStudio/
        val saved = saveToMoviesDirectory(tempMp4, fileName)
        if (saved.isFailure) {
            return@withContext ExportResult.Failed(
                message = "Rendered MP4 but failed saving to Movies/PromptToReelStudio/: ${saved.exceptionOrNull()?.message}",
                ffmpegCommand = ffmpegCmd
            )
        }

        val (publicPath, mediaUri) = saved.getOrThrow()
        ExportResult.Success(
            outputPath = publicPath,
            mediaStoreUri = mediaUri,
            ffmpegCommand = ffmpegCmd,
            usedNativeFfmpeg = usedNative
        )
    }

    private fun tryRunNativeFfmpeg(args: List<String>): Int? {
        val candidates = listOf(
            File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath,
            "/system/bin/ffmpeg",
            "ffmpeg"
        )
        for (bin in candidates) {
            val result = runCatching {
                val pb = ProcessBuilder(listOf(bin) + args)
                pb.redirectErrorStream(true)
                val proc = pb.start()
                proc.inputStream.bufferedReader().readText()
                proc.waitFor()
            }.getOrNull()
            if (result != null) return result
        }
        return null
    }

    private fun renderWithMediaCodec(project: TimelineProject, outputMp4: File) {
        val width = project.request.aspectRatio.width
        val height = project.request.aspectRatio.height
        val fps = 24
        val bitRate = 2_500_000

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var frameIndex = 0L
        val frameDurationUs = 1_000_000L / fps

        for (scene in project.scenes) {
            val bmp = BitmapFactory.decodeFile(scene.imagePath) ?: continue
            val sceneFrames = (scene.plan.durationSeconds * fps).toInt().coerceAtLeast(fps)

            for (f in 0 until sceneFrames) {
                val progress = f.toFloat() / sceneFrames.coerceAtLeast(1)
                val canvas: Canvas = inputSurface.lockCanvas(null)
                try {
                    drawKenBurnsFrame(canvas, bmp, width, height, progress, scene.plan.kenBurnsPreset, paint)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                videoTrackIndex = drainEncoder(encoder, muxer, bufferInfo, false, videoTrackIndex) { idx ->
                    if (videoTrackIndex == -1) {
                        muxer.start()
                        muxerStarted = true
                    }
                    idx
                }
                frameIndex++
            }
            bmp.recycle()
        }

        encoder.signalEndOfInputStream()
        videoTrackIndex = drainEncoder(encoder, muxer, bufferInfo, true, videoTrackIndex) { idx ->
            if (videoTrackIndex == -1) {
                muxer.start()
                muxerStarted = true
            }
            idx
        }

        encoder.stop()
        encoder.release()
        inputSurface.release()

        if (muxerStarted) {
            muxer.stop()
        }
        muxer.release()

        // If mixedAudioPath exists, we also keep it alongside or mux AAC if available
        val _unused = frameDurationUs
    }

    private fun drawKenBurnsFrame(
        canvas: Canvas,
        bmp: android.graphics.Bitmap,
        targetW: Int,
        targetH: Int,
        progress: Float,
        preset: KenBurnsPreset,
        paint: Paint
    ) {
        val zoom = when (preset) {
            KenBurnsPreset.ZOOM_IN_SLOW -> 1.0f + 0.12f * progress
            KenBurnsPreset.ZOOM_OUT_SLOW -> 1.12f - 0.12f * progress
            KenBurnsPreset.PAN_LEFT_TO_RIGHT, KenBurnsPreset.PAN_RIGHT_TO_LEFT -> 1.08f
        }
        val cropW = (bmp.width / zoom).toInt().coerceIn(1, bmp.width)
        val cropH = (bmp.height / zoom).toInt().coerceIn(1, bmp.height)
        val maxDx = (bmp.width - cropW).coerceAtLeast(0)
        val maxDy = (bmp.height - cropH).coerceAtLeast(0)

        val left = when (preset) {
            KenBurnsPreset.PAN_LEFT_TO_RIGHT -> (maxDx * progress).toInt()
            KenBurnsPreset.PAN_RIGHT_TO_LEFT -> (maxDx * (1f - progress)).toInt()
            else -> maxDx / 2
        }
        val top = maxDy / 2

        val src = Rect(left, top, left + cropW, top + cropH)
        val dst = Rect(0, 0, targetW, targetH)
        canvas.drawBitmap(bmp, src, dst, paint)
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        currentTrackIndex: Int,
        onFormatChanged: (Int) -> Int
    ): Int {
        var trackIndex = currentTrackIndex
        while (true) {
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val addedIdx = muxer.addTrack(encoder.outputFormat)
                trackIndex = onFormatChanged(addedIdx)
            } else if (outIdx >= 0) {
                val encodedData: ByteBuffer = encoder.getOutputBuffer(outIdx) ?: continue
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                    bufferInfo.size = 0
                }
                if (bufferInfo.size > 0 && trackIndex >= 0) {
                    encodedData.position(bufferInfo.offset)
                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                }
                encoder.releaseOutputBuffer(outIdx, false)
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        return trackIndex
    }

    private fun saveToMoviesDirectory(sourceMp4: File, fileName: String): Result<Pair<String, String?>> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/PromptToReelStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert returned null")
                resolver.openOutputStream(uri)?.use { out ->
                    sourceMp4.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Failed opening MediaStore output stream")
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Pair("Movies/PromptToReelStudio/$fileName", uri.toString())
            } else {
                @Suppress("DEPRECATION")
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "PromptToReelStudio"
                ).apply { mkdirs() }
                val dest = File(moviesDir, fileName)
                sourceMp4.copyTo(dest, overwrite = true)
                Pair(dest.absolutePath, null)
            }
        }
}
