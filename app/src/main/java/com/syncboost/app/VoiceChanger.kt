package com.syncboost.app

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlin.math.PI
import kotlin.math.sin

/**
 * Records a few seconds from the microphone, changes the voice and plays it back. It plays on the
 * phone or earphones only: Android doesn't let one app feed a changed voice into another app's
 * voice chat, so this is for trying voices, not for use inside a game.
 */
object VoiceChanger {

    private const val RATE = 16000

    enum class Effect(val label: String) {
        DEEP("Deep"),
        HIGH("High"),
        ROBOT("Robot"),
        ECHO("Echo"),
        NORMAL("Original")
    }

    /** Records [seconds] of audio. Needs the microphone permission. Returns null on failure. */
    @SuppressLint("MissingPermission")
    fun record(seconds: Int): ShortArray? {
        val total = RATE * seconds
        val minBuffer = AudioRecord.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return null
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuffer * 2
            )
        } catch (e: Exception) {
            return null
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return null
        }
        val pcm = ShortArray(total)
        try {
            recorder.startRecording()
            var read = 0
            while (read < total) {
                val n = recorder.read(pcm, read, total - read)
                if (n <= 0) return null
                read += n
            }
        } catch (e: Exception) {
            return null
        } finally {
            try { recorder.stop() } catch (e: Exception) { /* not started */ }
            recorder.release()
        }
        return pcm
    }

    /** Plays [pcm] with [effect]. Blocks until it is finished, so call it off the main thread. */
    fun play(effect: Effect, pcm: ShortArray) {
        var samples = pcm
        var rate = RATE
        when (effect) {
            Effect.DEEP -> rate = (RATE * 0.78f).toInt()
            Effect.HIGH -> rate = (RATE * 1.38f).toInt()
            Effect.ROBOT -> samples = ringModulate(pcm)
            Effect.ECHO -> samples = echo(pcm)
            Effect.NORMAL -> Unit
        }
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: Exception) {
            return
        }
        try {
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(samples.size * 1000L / rate + 250)
        } catch (e: Exception) {
            // Playback was interrupted.
        } finally {
            track.release()
        }
    }

    /** Multiplies the voice by a low tone, which gives the classic metallic robot sound. */
    private fun ringModulate(input: ShortArray): ShortArray {
        val out = ShortArray(input.size)
        val step = 2.0 * PI * 55.0 / RATE
        for (i in input.indices) {
            out[i] = (input[i] * sin(step * i)).toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    /** Adds a repeating, fading copy of the voice 0.22 s later, plus a one second tail. */
    private fun echo(input: ShortArray): ShortArray {
        val delay = (RATE * 0.22f).toInt()
        val out = IntArray(input.size + RATE)
        for (i in out.indices) {
            val dry = if (i < input.size) input[i].toInt() else 0
            val wet = if (i >= delay) out[i - delay] * 0.45f else 0f
            out[i] = (dry + wet).toInt().coerceIn(-32768, 32767)
        }
        return ShortArray(out.size) { out[it].toShort() }
    }
}
