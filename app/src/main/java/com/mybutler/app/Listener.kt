package com.mybutler.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** What came of listening once. */
sealed interface Heard {
    data class Words(val text: String) : Heard
    /** Somebody spoke, but it was not understood. */
    data object Unclear : Heard
    data object Silence : Heard
    /** Speech recognition cannot be used; [reason] is Android's error code. */
    data class Failed(val reason: Int) : Heard
}

/** Listens with the speech recognition built into the phone. Used on the main thread only. */
suspend fun listen(context: Context, onPartial: (String) -> Unit, onLevel: (Float) -> Unit = {}): Heard {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) return Heard.Failed(SpeechRecognizer.ERROR_CLIENT)
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
    try {
        return suspendCancellableCoroutine { waiting ->
            val finish = { heard: Heard ->
                onLevel(0f)
                if (waiting.isActive) waiting.resume(heard)
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(results: Bundle?) { results.best()?.let(onPartial) }
                override fun onResults(results: Bundle?) = finish(results.best()?.let(Heard::Words) ?: Heard.Unclear)
                override fun onError(error: Int) {
                    Log.i("Listener", "Speech recognition ended with $error")
                    finish(
                        when (error) {
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Heard.Silence
                            SpeechRecognizer.ERROR_NO_MATCH -> Heard.Unclear
                            else -> Heard.Failed(error)
                        },
                    )
                }
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { onLevel(0f) }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            waiting.invokeOnCancellation {
                onLevel(0f)
                recognizer.cancel()
            }
            recognizer.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
            )
        }
    } finally {
        recognizer.destroy()
    }
}

private fun Bundle?.best(): String? = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
