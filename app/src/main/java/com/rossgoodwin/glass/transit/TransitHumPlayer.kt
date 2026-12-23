package com.rossgoodwin.glass.transit

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.rossgoodwin.glass.core.transit.Hum
import kotlin.math.max

/*
 * Trip's engine hum, sounding. Core works every sample out (Hum: a tone that follows the craft, made as it plays,
 * with no recording and no piece of music in it); this file only hands those samples to the speaker, through an
 * AudioTrack fed from a thread of its own.
 *
 * What it reads and keeps: nothing. It never touches the microphone: no AudioRecord, no audio file, no permission.
 * It asks for no audio focus, so it mixes with whatever else the phone plays, the radio's music included.
 *
 * No click: the hum rises from nothing by core's own ramp, and `stop` lets it fall the same way before the track is
 * let go (the thread plays on until core says every sample is zero, or a second at most).
 */
class TransitHumPlayer {
    private class Run(val track: AudioTrack, val hum: Hum) {
        @Volatile var live = true
        /** Asked to stop: plays on until the hum has fallen silent. */
        @Volatile var ending = false
        var thread: Thread? = null
    }

    @Volatile private var run: Run? = null

    val running: Boolean get() = run?.let { it.live && !it.ending } ?: false

    /** Where the hum is headed, from the frame. The sound's thread picks it up at its next slice. */
    fun set(input: Hum.Input) { run?.let { if (!it.ending) it.hum.input = input } }

    /** Starts the hum. False if the sound wouldn't start. */
    fun start(): Boolean {
        run?.let { if (it.live && !it.ending) return true }
        halt()
        val rate = try { AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it in 8000..192_000 } ?: RATE } catch (e: RuntimeException) { RATE }
        val track = try {
            val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(max(least, SLICE * 2 * 4 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build().also { if (it.state != AudioTrack.STATE_INITIALIZED) { it.release(); return false } }
        } catch (e: RuntimeException) { return false }
        val r = Run(track, Hum(rate.toDouble()))
        try { track.play() } catch (e: RuntimeException) { track.release(); return false }
        r.thread = Thread({ play(r, rate) }, "transit-hum").apply { isDaemon = true; start() }
        run = r
        return true
    }

    private fun play(r: Run, rate: Int) {
        val left = FloatArray(SLICE); val right = FloatArray(SLICE); val both = FloatArray(SLICE * 2)
        var tail = 0
        try {
            while (r.live) {
                val quiet = r.hum.render(left, right, SLICE)
                for (i in 0 until SLICE) { both[i * 2] = left[i]; both[i * 2 + 1] = right[i] }
                if (r.track.write(both, 0, both.size, AudioTrack.WRITE_BLOCKING) < 0) break
                if (r.ending) { tail += SLICE; if (quiet || tail > rate) break }
            }
        } catch (e: RuntimeException) { /* the track went: nothing more to play */ }
        r.live = false
        try { r.track.pause(); r.track.flush() } catch (e: RuntimeException) {}
        try { r.track.release() } catch (e: RuntimeException) {}
    }

    /** Stops the hum: it falls to nothing, then its track is let go. Returns at once. */
    fun stop() {
        val r = run ?: return
        run = null
        r.hum.input = Hum.Input(running = false, cut = true)
        r.ending = true
    }

    private fun halt() { run?.let { it.live = false }; run = null }

    companion object {
        const val RATE = 48_000
        /** Samples a slice: about a hundredth of a second. */
        const val SLICE = 512
    }
}
