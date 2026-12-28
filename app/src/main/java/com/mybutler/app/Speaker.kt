package com.mybutler.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Parsed 16-bit PCM WAV payload ready for direct AudioTrack playback. */
internal data class WavPcm(
    val sampleRate: Int,
    val channels: Int,
    val dataOffset: Int,
    val dataLength: Int,
)

/** Parses a standard 16-bit PCM RIFF/WAVE byte array, or returns null for non-WAV formats (e.g., MP3). */
internal fun parseWavPcm(bytes: ByteArray): WavPcm? {
    if (bytes.size < 44) return null
    if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
        bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte() ||
        bytes[8] != 'W'.code.toByte() || bytes[9] != 'A'.code.toByte() ||
        bytes[10] != 'V'.code.toByte() || bytes[11] != 'E'.code.toByte()
    ) return null

    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var pos = 12
    var audioFormat = 0
    var channels = 0
    var sampleRate = 0
    var bitsPerSample = 0
    var dataOffset = -1
    var dataLength = 0

    while (pos + 8 <= bytes.size) {
        val id = String(bytes, pos, 4, Charsets.US_ASCII)
        val size = buf.getInt(pos + 4).coerceAtLeast(0)
        val body = pos + 8
        if (body > bytes.size) break
        when (id) {
            "fmt " -> if (body + 16 <= bytes.size) {
                audioFormat = buf.getShort(body).toInt() and 0xFFFF
                channels = buf.getShort(body + 2).toInt() and 0xFFFF
                sampleRate = buf.getInt(body + 4)
                bitsPerSample = buf.getShort(body + 14).toInt() and 0xFFFF
            }
            "data" -> {
                dataOffset = body
                dataLength = minOf(size, bytes.size - body)
                break
            }
        }
        pos = body + size + (size and 1)
    }
    if (audioFormat != 1 || bitsPerSample != 16 || channels !in 1..2 || sampleRate !in 8_000..96_000 || dataOffset < 0 || dataLength <= 0) {
        return null
    }
    return WavPcm(sampleRate, channels, dataOffset, dataLength - (dataLength % (channels * 2)))
}

/**
 * Finds the byte offset of the first audible sample (leaving a small pre-roll) so server-side dead zeros
 * do not stack on top of our AudioTrack warm-up dither.
 */
internal fun trimLeadingSilenceOffset(bytes: ByteArray, wav: WavPcm, threshold: Int = 80): Int {
    val frameBytes = wav.channels * 2
    val end = wav.dataOffset + wav.dataLength
    var pos = wav.dataOffset
    while (pos + 1 < end) {
        val lo = bytes[pos].toInt() and 0xFF
        val hi = bytes[pos + 1].toInt()
        val sample = (hi shl 8) or lo
        if (abs(sample) >= threshold) {
            val preRollFrames = (wav.sampleRate * 15) / 1000
            val aligned = pos - ((pos - wav.dataOffset) % frameBytes)
            return (aligned - preRollFrames * frameBytes).coerceAtLeast(wav.dataOffset)
        }
        pos += 2
    }
    return wav.dataOffset
}

/**
 * Generates ultra-low-level (-75 dBFS) DC-free dither PCM. Completely inaudible to human ears,
 * yet non-zero so Samsung/Android smart-amp and AGC ramp-in complete before the first spoken syllable.
 */
internal fun buildWarmupDither(sampleRate: Int, channels: Int, durationMs: Int): ByteArray {
    val frameBytes = channels * 2
    val frames = (sampleRate * durationMs) / 1000
    val out = ByteArray(frames * frameBytes)
    var seed = 0x5A3C19E7
    var i = 0
    while (i + 1 < out.size) {
        seed = seed * 1664525 + 1013904223
        val sample = ((seed ushr 28) and 0x07) - 3 // range [-3, +4], ~ -78 dBFS
        out[i] = (sample and 0xFF).toByte()
        out[i + 1] = ((sample shr 8) and 0xFF).toByte()
        i += 2
    }
    return out
}

/** Reads aloud with the voice the server sends, or else with the Korean voice built into the phone. */
class Speaker(context: Context, private val scope: CoroutineScope) {
    // Use USAGE_MEDIA (not USAGE_ALARM) to bypass Samsung/Android's forced 1-2s alarm safety fade-in on the first syllable.
    private val sound = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound).build()
    private var hasFocus = false
    private var restoredMediaVolume: Int? = null
    private val ready = CompletableDeferred<Boolean>()
    private val engine = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
    private val fetched = mutableMapOf<String, Deferred<ByteArray?>>()

    /** Fetches the voice for something that will be said soon, so that there is no gap. */
    fun prepare(text: String) = fetched.getOrPut(text) { scope.async { Server.speech(text) } }

    fun clearCache() {
        fetched.clear()
        Server.clearSpeechCache()
    }

    /** Returns when [text] has been spoken; false when it cannot be. Cancelling stops the voice. */
    suspend fun speak(text: String, onPlaybackStart: () -> Unit = {}): Boolean {
        var audio = prepare(text).await()
        if (audio == null) {
            // Retry once on transient network/TTS hiccups so Android default TTS is only used when Google TTS truly fails.
            fetched.remove(text)
            delay(RETRY_DELAY_MS)
            audio = Server.speech(text)
            if (audio != null) fetched[text] = CompletableDeferred(audio)
        }
        return withTimeoutOrNull(LONGEST_MS) {
            if (audio != null && play(audio, onPlaybackStart)) {
                true
            } else {
                Log.w("Speaker", "Google TTS unavailable; falling back to Android default TTS")
                speakWithPhone(text, onPlaybackStart)
            }
        } ?: false
    }

    private fun ensureFocus() {
        val manager = audioManager ?: return
        if (!hasFocus) {
            manager.requestAudioFocus(focusRequest)
            hasFocus = true
        }
        // If a bedside phone has media volume muted at 0, mirror the current alarm volume ratio while Alex speaks.
        if (restoredMediaVolume == null) {
            val mediaVol = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (mediaVol == 0) {
                val alarmVol = manager.getStreamVolume(AudioManager.STREAM_ALARM)
                val alarmMax = manager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
                val mediaMax = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = ((alarmVol.toFloat() / alarmMax) * mediaMax).toInt().coerceIn(1, mediaMax)
                runCatching {
                    manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    restoredMediaVolume = 0
                }
            }
        }
    }

    private suspend fun play(audio: ByteArray, onPlaybackStart: () -> Unit): Boolean {
        ensureFocus()
        val wav = parseWavPcm(audio)
        return if (wav != null) {
            playWavTrack(audio, wav, onPlaybackStart) || playWithMediaPlayer(audio, onPlaybackStart)
        } else {
            primeSpeakerAmp()
            playWithMediaPlayer(audio, onPlaybackStart)
        }
    }

    /**
     * Direct AudioTrack PCM playback (same path as Android's built-in TTS) with a short inaudible dither
     * warm-up so the phone's speaker amp reaches full gain before the first syllable starts.
     */
    private suspend fun playWavTrack(audio: ByteArray, wav: WavPcm, onPlaybackStart: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        val channelMask = if (wav.channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(wav.sampleRate)
            .setChannelMask(channelMask)
            .build()
        val minBuf = AudioTrack.getMinBufferSize(wav.sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return@withContext false

        val frameBytes = wav.channels * 2
        val bufferBytes = maxOf(minBuf * 2, (wav.sampleRate * frameBytes * 200) / 1000)
        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(sound)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) return@withContext false
            track.setVolume(AudioTrack.getMaxVolume())
            track.play()
            withContext(Dispatchers.Main) { onPlaybackStart() }

            val warmup = buildWarmupDither(wav.sampleRate, wav.channels, WARMUP_MS)
            val start = trimLeadingSilenceOffset(audio, wav)
            val speechLen = (wav.dataOffset + wav.dataLength) - start
            val trail = ByteArray((wav.sampleRate * TRAIL_MS / 1000) * frameBytes)

            var writtenBytes = 0L
            if (!writeChunked(track, warmup, 0, warmup.size)) return@withContext false
            writtenBytes += warmup.size
            if (!writeChunked(track, audio, start, speechLen)) return@withContext false
            writtenBytes += speechLen
            if (!writeChunked(track, trail, 0, trail.size)) return@withContext false
            writtenBytes += trail.size

            track.stop()
            val totalFrames = writtenBytes / frameBytes
            val maxWaitMs = (bufferBytes.toLong() * 1000L / (wav.sampleRate.toLong() * frameBytes)) + 400L
            val deadline = System.currentTimeMillis() + maxWaitMs
            while (currentCoroutineContext().isActive && track.playbackHeadPosition.toLong() < totalFrames && System.currentTimeMillis() < deadline) {
                delay(25)
            }
            true
        } catch (exception: Exception) {
            if (exception is kotlinx.coroutines.CancellationException) throw exception
            Log.w("Speaker", "AudioTrack playback failed; falling back to MediaPlayer", exception)
            false
        } finally {
            track?.let { t ->
                runCatching {
                    if (t.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        t.pause()
                        t.flush()
                        t.stop()
                    }
                }
                t.release()
            }
        }
    }

    private suspend fun writeChunked(track: AudioTrack, data: ByteArray, offset: Int, length: Int): Boolean {
        var pos = offset
        val end = offset + length
        while (pos < end && currentCoroutineContext().isActive) {
            val chunk = minOf(WRITE_CHUNK_BYTES, end - pos)
            val written = track.write(data, pos, chunk, AudioTrack.WRITE_BLOCKING)
            if (written < 0) return false
            pos += written
        }
        return currentCoroutineContext().isActive
    }

    /** Brief amp warm-up before MP3 MediaPlayer playback (Cloud TTS). */
    private suspend fun primeSpeakerAmp() = withContext(Dispatchers.IO) {
        val sampleRate = 24_000
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return@withContext
        val warmup = buildWarmupDither(sampleRate, 1, 250)
        val track = AudioTrack.Builder()
            .setAudioAttributes(sound)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuf, warmup.size))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.setVolume(AudioTrack.getMaxVolume())
                track.play()
                track.write(warmup, 0, warmup.size, AudioTrack.WRITE_BLOCKING)
                delay(220)
            }
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    private suspend fun playWithMediaPlayer(audio: ByteArray, onPlaybackStart: () -> Unit): Boolean {
        val player = MediaPlayer()
        return try {
            suspendCancellableCoroutine { waiting ->
                player.setAudioAttributes(sound)
                player.setVolume(1.0f, 1.0f)
                player.setDataSource(Recording(audio))
                player.setOnPreparedListener {
                    onPlaybackStart()
                    it.start()
                }
                player.setOnCompletionListener { waiting.finish(true) }
                player.setOnErrorListener { _, what, _ -> Log.w("Speaker", "Player error $what"); waiting.finish(false); true }
                waiting.invokeOnCancellation { runCatching { player.stop() } }
                player.prepareAsync()
            }
        } catch (exception: IOException) {
            Log.w("Speaker", "The voice could not be played", exception)
            false
        } finally {
            player.release()
        }
    }

    private suspend fun speakWithPhone(text: String, onPlaybackStart: () -> Unit): Boolean {
        if (withTimeoutOrNull(START_MS) { ready.await() } != true || engine.setLanguage(Locale.KOREAN) < TextToSpeech.LANG_AVAILABLE) {
            Log.w("Speaker", "No Korean voice on this phone")
            return false
        }
        engine.setAudioAttributes(sound)
        return suspendCancellableCoroutine { waiting ->
            val id = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { if (utteranceId == id) onPlaybackStart() }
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

    fun close() {
        engine.shutdown()
        restoredMediaVolume?.let { previous ->
            runCatching { audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, previous, 0) }
            restoredMediaVolume = null
        }
        if (hasFocus) {
            audioManager?.abandonAudioFocusRequest(focusRequest)
            hasFocus = false
        }
    }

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
        const val WARMUP_MS = 80
        const val TRAIL_MS = 80
        const val WRITE_CHUNK_BYTES = 4_096
    }
}
