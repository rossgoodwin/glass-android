package com.rossgoodwin.glass.listen

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.rossgoodwin.glass.core.listen.Slices
import com.rossgoodwin.glass.core.listen.Sound
import com.rossgoodwin.glass.core.tuning.Tuning
import kotlin.math.max

/*
 * The glass's ear: the phone's microphone, through AudioRecord, while Listen is on with the microphone chosen. It
 * never reads what the phone plays (no playback capture, no output mix). The app's own songs (Songs.kt) come through
 * `feed` instead: the player hands over the samples it decoded from its own file as it plays them, so the same sums
 * draw to the music itself, with the microphone shut.
 *
 * What it reads and keeps (every line of the Listen card's account has to stay true of this file):
 *   - One channel, at 48 kHz (or 44.1), read a hundredth of a second at a time on a thread of its own. About twenty
 *     times a second the last 1,024 samples (about a fiftieth of a second) go through core's Hear into four figures
 *     and a beat. The samples are overwritten by the next; this file and Slices hold 1,024 samples and one read's
 *     worth, and Android's own buffer under them is asked to be as short as it allows.
 *   - Nothing is recorded, written to a file, handed to another API or sent anywhere: no recorder that writes, no
 *     file, no stream, no speech recognizer, no log of a figure heard.
 *   - The source is Android's unprocessed one where the phone has it, else the voice-recognition one: neither runs
 *     gain control or noise suppression, so a song isn't levelled or taken for noise and cut. Recording takes no
 *     audio focus, so music from another app keeps playing.
 * It runs only between start() and stop(). Listen calls start() only while Listen is on, the glass is on screen and
 * Battery Saver is off (core's ListenRules), and stop() at once when any of those ends. stop() lets the microphone go
 * and wipes the samples before it returns.
 */
class Ear(c: Context) : Sound {
    companion object {
        const val STALE = 500L          // ms: figures older than this count as silence
        const val CHUNK_S = 0.01        // seconds of sound a read asks for
        const val EMPTY = 300           // reads in a row that give nothing: no sound is coming through
        const val JOIN = 400L           // ms to wait for the reading thread at stop()
        @JvmField val RATES = intArrayOf(48000, 44100)
    }

    private class Run(val rec: AudioRecord, val rate: Int) { @Volatile var live = true; var thread: Thread? = null }

    private val app = c.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val slices = Slices()
    @Volatile private var run: Run? = null
    @Volatile private var song = false
    @Volatile private var gotAt = 0L
    private val out = FloatArray(4)
    /** Sensitivity, 0 to 1, taken at the next start(): 0.5 (the tuning panel's). */
    val sens: Double get() = Tuning.now["listen.sensitivity"]
    /** Told on the main thread when it stops on its own: the microphone gave an error or nothing at all. */
    @JvmField var onFailed: (() -> Unit)? = null

    /** Whether Android grants Glass the microphone now. */
    fun granted(): Boolean = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // ---------------------------------------------------------------- Sound
    override fun playing(): Boolean = run != null || song
    override val beats: Int get() = slices.beats

    /** Four bands, low to high, each 0 to 1, as last heard; all 0 while it isn't listening. The same array each time:
     *  read it, don't keep it. */
    override fun levels(): FloatArray {
        if (playing() && SystemClock.uptimeMillis() - gotAt < STALE) slices.levels(out) else out.fill(0f)
        return out
    }

    /** How far Hear's gate stands open, 0 to 1: whether the sound counts as sound. */
    fun gate(): Float = if (playing() && SystemClock.uptimeMillis() - gotAt < STALE) slices.gate else 0f

    // ---------------------------------------------------------------- the listening
    /** Starts listening; false without the permission, or if the microphone wouldn't open. */
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (run != null) return true
        if (song || !granted()) return false
        val rec = open() ?: return false
        try { rec.startRecording() } catch (e: RuntimeException) { Log.w("Glass", "listen: the microphone would not start", e); rec.release(); return false }
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) { rec.release(); return false }
        slices.start(sens)
        val r = Run(rec, rec.sampleRate); gotAt = 0L
        val t = Thread({ read(r) }, "glass-listen"); t.isDaemon = true; r.thread = t
        run = r; t.start()
        return true
    }

    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord? {
        val am = app.getSystemService(AudioManager::class.java)
        val raw = try { am?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true" } catch (e: RuntimeException) { false }
        val sources = if (raw) intArrayOf(MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.VOICE_RECOGNITION) else intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        for (src in sources) for (rate in RATES) {
            try {
                val least = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
                if (least <= 0) continue
                val rec = AudioRecord.Builder().setAudioSource(src)
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                    .setBufferSizeInBytes(max(least, chunk(rate) * 4 * 2)).build()
                if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
                rec.release()
            } catch (e: RuntimeException) { Log.w("Glass", "listen: no microphone at $rate Hz", e) }
        }
        return null
    }

    private fun chunk(rate: Int) = max(64, (rate * CHUNK_S).toInt())

    /** The reading thread: a hundredth of a second at a time into the slices, until stop() or an error. */
    private fun read(r: Run) {
        val buf = FloatArray(chunk(r.rate)); var empty = 0; var bad = false
        try {
            while (r.live) {
                val n = r.rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                if (!r.live) break
                if (n < 0) { bad = true; break }
                if (n == 0) { if (++empty > EMPTY) { bad = true; break }; continue }
                empty = 0
                slices.feed(buf, n, r.rate.toDouble()); gotAt = SystemClock.uptimeMillis()
            }
        } catch (e: RuntimeException) { bad = r.live }
        buf.fill(0f)
        if (bad && r.live) main.post { if (run === r) { stop(); onFailed?.invoke() } }
    }

    // ---------------------------------------------------------------- the app's own songs
    /** The songs' player opens the ear for a song: the songs' ceilings, the gate on silence only. The samples come
     *  through `feed`. False while the microphone is open: one source at a time. */
    fun openForSong(): Boolean {
        if (run != null) return false
        slices.start(sens, song = true); gotAt = 0L; song = true
        return true
    }
    /** n samples of the song as it plays (-1 to 1, one channel), from the player's own thread. */
    fun feed(x: FloatArray, n: Int, rate: Double) {
        if (!song) return
        slices.feed(x, n, rate); gotAt = SystemClock.uptimeMillis()
    }
    /** The song stopped or is held: nothing of it outlives this. */
    fun closeForSong() {
        if (!song) return
        song = false; slices.stop(); out.fill(0f); gotAt = 0L
    }

    /** Stops listening and lets the microphone go, before it returns; nothing of what it heard outlives this. */
    fun stop() {
        val r = run ?: return
        run = null; r.live = false
        try { r.rec.stop() } catch (e: RuntimeException) { Log.w("Glass", "listen: the microphone would not stop", e) }
        if (Thread.currentThread() !== r.thread) try { r.thread?.join(JOIN) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
        try { r.rec.release() } catch (e: RuntimeException) { Log.w("Glass", "listen: the microphone would not let go", e) }
        slices.stop(); out.fill(0f); gotAt = 0L
    }
}
