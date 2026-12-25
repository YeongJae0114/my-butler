package com.mybutler.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Reads aloud with the voice the server sends, or else with the Korean voice built into the phone. */
class Speaker(context: Context, private val scope: CoroutineScope) {
    // On the alarm volume, like everything in this app: the media volume of a bedside phone may well be zero.
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val ready = CompletableDeferred<Boolean>()
    private val engine = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
    private val fetched = mutableMapOf<String, Deferred<ByteArray?>>()

    /** Fetches the voice for something that will be said soon, so that there is no gap. */
    fun prepare(text: String) = fetched.getOrPut(text) { scope.async { Server.speech(text) } }

    fun clearCache() = fetched.clear()

    /** Returns when [text] has been spoken; false when it cannot be. Cancelling stops the voice. */
    suspend fun speak(text: String): Boolean {
        var audio = prepare(text).await()
        if (audio == null) {
            // Retry once on transient network/TTS hiccups so Android default TTS is only used when Google TTS truly fails.
            fetched.remove(text)
            delay(RETRY_DELAY_MS)
            audio = Server.speech(text)
            if (audio != null) fetched[text] = CompletableDeferred(audio)
        }
        return withTimeoutOrNull(LONGEST_MS) {
            if (audio != null && play(audio)) {
                true
            } else {
                Log.w("Speaker", "Google TTS unavailable; falling back to Android default TTS")
                speakWithPhone(text)
            }
        } ?: false
    }

    private suspend fun play(audio: ByteArray): Boolean {
        val player = MediaPlayer()
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(sound)
            .build()
        audioManager?.requestAudioFocus(focusRequest)
        return try {
            suspendCancellableCoroutine { waiting ->
                player.setAudioAttributes(sound)
                player.setVolume(1.0f, 1.0f)
                player.setDataSource(Recording(audio))
                player.setOnPreparedListener { it.start() }
                player.setOnCompletionListener { waiting.finish(true) }
                player.setOnErrorListener { _, what, _ -> Log.w("Speaker", "Player error $what"); waiting.finish(false); true }
                player.prepareAsync()
            }
        } catch (exception: IOException) {
            Log.w("Speaker", "The voice could not be played", exception)
            false
        } finally {
            player.release()
            audioManager?.abandonAudioFocusRequest(focusRequest)
        }
    }

    private suspend fun speakWithPhone(text: String): Boolean {
        if (withTimeoutOrNull(START_MS) { ready.await() } != true || engine.setLanguage(Locale.KOREAN) < TextToSpeech.LANG_AVAILABLE) {
            Log.w("Speaker", "No Korean voice on this phone")
            return false
        }
        engine.setAudioAttributes(sound)
        return suspendCancellableCoroutine { waiting ->
            val id = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) { if (utteranceId == id) waiting.finish(true) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { if (utteranceId == id) waiting.finish(false) }
            })
            waiting.invokeOnCancellation { engine.stop() }
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) waiting.finish(false)
        }
    }

    private fun CancellableContinuation<Boolean>.finish(ok: Boolean) {
        if (isActive) resume(ok)
    }

    fun close() = engine.shutdown()

    private class Recording(private val audio: ByteArray) : MediaDataSource() {
        override fun getSize() = audio.size.toLong()
        override fun close() = Unit
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= audio.size) return -1
            val count = minOf(size, audio.size - position.toInt())
            audio.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            return count
        }
    }

    private companion object {
        const val START_MS = 5_000L
        const val RETRY_DELAY_MS = 800L
        const val LONGEST_MS = 120_000L
    }
}
