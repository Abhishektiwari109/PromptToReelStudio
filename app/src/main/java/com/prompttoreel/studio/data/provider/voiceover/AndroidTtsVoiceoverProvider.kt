package com.prompttoreel.studio.data.provider.voiceover

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ToneStyle
import com.prompttoreel.studio.domain.provider.VoiceoverProvider
import com.prompttoreel.studio.domain.provider.VoiceoverSynthesis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

class AndroidTtsVoiceoverProvider(
    private val context: Context
) : VoiceoverProvider {

    override val providerId: String = "android_tts"
    override val displayName: String = "Android TextToSpeech (Offline)"
    override val requiresApiKey: Boolean = false

    override suspend fun synthesizeVoiceover(
        text: String,
        tone: ToneStyle,
        outputFile: File
    ): ProviderResult<VoiceoverSynthesis> = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        val speechRate = when (tone) {
            ToneStyle.HIGH_ENERGY -> 1.12f
            ToneStyle.DOCUMENTARY -> 0.94f
            ToneStyle.MORAL_STORY -> 0.96f
            ToneStyle.CALM_EXPLAINER -> 0.98f
            ToneStyle.EDITORIAL_NEWS -> 1.02f
        }

        val result = synthesizeWithTtsEngine(text, speechRate, outputFile)
        if (result.isSuccess) {
            val durationMs = measureAudioDurationMs(outputFile).coerceAtLeast(1500L)
            ProviderResult.Success(
                VoiceoverSynthesis(outputFile, durationMs),
                providerName = displayName
            )
        } else {
            ProviderResult.Failure(
                providerName = displayName,
                message = result.exceptionOrNull()?.message ?: "Android TTS synthesis failed.",
                cause = result.exceptionOrNull()
            )
        }
    }

    private suspend fun synthesizeWithTtsEngine(
        text: String,
        speechRate: Float,
        outputFile: File
    ): Result<Unit> = suspendCancellableCoroutine { cont ->
        var tts: TextToSpeech? = null
        val utteranceId = "vo_${UUID.randomUUID()}"

        tts = TextToSpeech(context.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                if (cont.isActive) {
                    cont.resume(Result.failure(IllegalStateException("TTS engine init failed (status=$status)")))
                }
                tts?.shutdown()
                return@TextToSpeech
            }

            tts?.language = Locale.US
            tts?.setSpeechRate(speechRate)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit

                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        if (outputFile.exists() && outputFile.length() > 44L) {
                            cont.resume(Result.success(Unit))
                        } else {
                            cont.resume(Result.failure(IllegalStateException("TTS produced empty audio file.")))
                        }
                    }
                    tts?.shutdown()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("TTS utterance error.")))
                    }
                    tts?.shutdown()
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("TTS error code $errorCode")))
                    }
                    tts?.shutdown()
                }
            })

            val params = Bundle()
            val synthCode = tts?.synthesizeToFile(text, params, outputFile, utteranceId)
            if (synthCode != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(Result.failure(IllegalStateException("synthesizeToFile failed (code=$synthCode)")))
                tts?.shutdown()
            }
        }

        cont.invokeOnCancellation {
            tts?.stop()
            tts?.shutdown()
        }
    }

    companion object {
        fun measureAudioDurationMs(file: File): Long {
            if (!file.exists()) return 0L
            return runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(file.absolutePath)
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                retriever.release()
                dur
            }.getOrDefault(0L)
        }
    }
}
