package com.rossgoodwin.glass.listen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.rossgoodwin.glass.core.listen.Songs
import kotlin.math.max

/*
 * The app's own songs: N. Hell's twelve pieces, carried in the app (assets/songs, as published: silence trimmed,
 * levels evened, tags stripped), played while Listen is on with the songs chosen, and read as they play into the same
 * ear as the microphone (Ear.feed), so the graph draws to the music itself.
 *
 * What it reads and keeps (the Listen card's account has to stay true of this file):
 *   - The pieces in the app's own assets, decoded on a thread of its own (MediaExtractor, MediaCodec) and played
 *     through an AudioTrack. The ear is handed the very samples this file decoded, a moment late so the graph moves
 *     with what the speaker plays. No microphone, no capture of what the phone plays, no file written, nothing sent.
 *   - Each start begins at a piece picked at random and goes on in the album's order, round again after the last;
 *     which piece, and where in it, is kept nowhere, so a start never remembers the last.
 *   - It asks Android for the sound as any player does: someone's own music stops for N. Hell's. It stops when Listen
 *     does (a press, the glass leaving the screen), and when Android takes the sound away (a call, another player,
 *     headphones pulled out). Battery Saver holds it where it is, with the graph.
 */
class SongPlayer(c: Context, private val ear: Ear) {
    companion object {
        const val FOLDER = "songs"
        const val JOIN = 500L           // ms to wait for the playing thread at stop()
        const val WAIT_US = 10_000L     // how long a turn waits on the decoder

        /** The pieces in the app, in the album's order; any missing is left out. */
        fun pieces(c: Context): List<String> {
            val have = try { c.assets.list(FOLDER)?.toSet() ?: emptySet() } catch (e: java.io.IOException) { emptySet() }
            return Songs.ORDER.filter { "$it.mp3" in have }
        }
    }

    private class Run(val list: List<String>, val first: Int) {
        @Volatile var live = true
        @Volatile var held = false
        @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") val lock = Object()   // a Java monitor, for wait and notify
        var thread: Thread? = null
        @Volatile var track: AudioTrack? = null
        @Volatile var piece: String? = null
        @Volatile var frames = 0L       // frames of this piece handed to the track
        @Volatile var rate = 0
        @Volatile var late = 0          // frames the ear runs behind the decoder: what the track holds ahead of the speaker
    }

    private val app = c.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val am = app.getSystemService(AudioManager::class.java)
    @Volatile private var run: Run? = null
    private var focus: AudioFocusRequest? = null
    private var noisy = false
    /** Told on the main thread when it stops on its own: a call, another player, headphones pulled out. */
    @JvmField var onStopped: (() -> Unit)? = null
    /** Told on the main thread when the pieces wouldn't play at all. */
    @JvmField var onFailed: (() -> Unit)? = null

    val playing: Boolean get() = run != null

    private val focusChanged = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopped()
    }
    private val pulled = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { stopped() }   // headphones out: the music doesn't jump to the speaker
    }

    /** Starts the songs at a piece picked at random (or the one asked for); false if there are none or Android
     *  wouldn't give the sound. */
    fun start(first: Int? = null): Boolean {
        if (run != null) return true
        val list = pieces(app)
        if (list.isEmpty()) return false
        if (!ear.openForSong()) return false
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs).setOnAudioFocusChangeListener(focusChanged, main).build()
        val got = try { am?.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED } catch (e: RuntimeException) { false }
        if (!got) { ear.closeForSong(); return false }
        focus = req
        try {
            val f = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(pulled, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(pulled, f)
            noisy = true
        } catch (e: RuntimeException) { noisy = false }
        val r = Run(list, Songs.first(list.size, first) { n -> java.util.concurrent.ThreadLocalRandom.current().nextInt(n) })
        val t = Thread({ play(r) }, "glass-songs"); t.isDaemon = true; r.thread = t
        run = r; t.start()
        return true
    }

    /** Battery Saver: held where it is, and on again from the same place. The ear closes while it waits, as it does
     *  when the microphone is let go, so the graph fades the same way. */
    fun pause() {
        val r = run ?: return
        if (r.held) return
        r.held = true
        try { r.track?.pause() } catch (e: RuntimeException) { Log.w("Glass", "songs: would not hold", e) }
        ear.closeForSong()
    }
    fun resume() {
        val r = run ?: return
        if (!r.held) return
        if (!ear.openForSong()) { stopped(); return }
        r.held = false
        try { r.track?.play() } catch (e: RuntimeException) { Log.w("Glass", "songs: would not go on", e) }
        synchronized(r.lock) { r.lock.notifyAll() }
    }

    /** Stops the songs and gives the sound back; nothing of where it was is kept. */
    fun stop() {
        val r = run ?: return
        run = null; r.live = false
        try { r.track?.pause(); r.track?.flush() } catch (e: RuntimeException) { Log.w("Glass", "songs: would not stop", e) }
        synchronized(r.lock) { r.lock.notifyAll() }
        if (Thread.currentThread() !== r.thread) try { r.thread?.join(JOIN) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
        try { r.track?.release() } catch (e: RuntimeException) { Log.w("Glass", "songs: would not let go", e) }
        r.track = null
        if (noisy) { try { app.unregisterReceiver(pulled) } catch (e: RuntimeException) { /* already gone */ }; noisy = false }
        focus?.let { try { am?.abandonAudioFocusRequest(it) } catch (e: RuntimeException) { /* nothing to give back */ } }
        focus = null
        ear.closeForSong(); ring.fill(0f)
    }

    private fun stopped() { if (run == null) return; stop(); onStopped?.invoke() }

    /** The piece playing and about how far into it, in seconds; null while nothing plays or it is held. From the
     *  frames handed to the track, less what the track still holds; kept nowhere. */
    fun now(): Pair<String, Double>? {
        val r = run ?: return null
        val name = r.piece ?: return null
        if (r.held || r.rate <= 0) return null
        return name to max(0L, r.frames - r.late) / r.rate.toDouble()
    }

    // ---------------------------------------------------------------- the playing thread
    private fun play(r: Run) {
        var i = r.first; var bad = 0
        try {
            while (r.live) {
                if (piece(r, r.list[i])) bad = 0 else if (++bad >= r.list.size) break   // not one of them would play
                i = Songs.after(i, r.list.size)
            }
        } catch (e: RuntimeException) { Log.w("Glass", "songs: the player stopped", e) }
        if (r.live) main.post { if (run === r) { stop(); onFailed?.invoke() } }
    }

    /** One piece, start to end, decoded and played; false if it wouldn't. */
    private fun piece(r: Run, name: String): Boolean {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        try {
            app.assets.openFd("$FOLDER/$name.mp3").use { fd -> ex.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            var at = -1; var fmt: MediaFormat? = null
            for (t in 0 until ex.trackCount) { val f = ex.getTrackFormat(t); if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { at = t; fmt = f; break } }
            if (at < 0 || fmt == null) return false
            ex.selectTrack(at)
            val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!); codec = dec
            dec.configure(fmt, null, null, 0); dec.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo(); var fed = false; var done = false
            var pcm = ShortArray(0); var mono = FloatArray(0)
            r.piece = name; r.frames = 0L
            while (r.live && !done) {
                synchronized(r.lock) { while (r.held && r.live) r.lock.wait(250) }
                if (!r.live) break
                if (!fed) {
                    val ix = dec.dequeueInputBuffer(WAIT_US)
                    if (ix >= 0) {
                        val n = ex.readSampleData(dec.getInputBuffer(ix)!!, 0)
                        if (n < 0) { dec.queueInputBuffer(ix, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { dec.queueInputBuffer(ix, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val ox = dec.dequeueOutputBuffer(info, WAIT_US)
                if (ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = dec.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (ox >= 0) {
                    if (info.size > 0) {
                        val sb = dec.getOutputBuffer(ox)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                        val n = sb.remaining()
                        if (pcm.size < n) { pcm = ShortArray(n); mono = FloatArray(n) }
                        sb.get(pcm, 0, n)
                        val track = track(r, rate, channels)
                        var off = 0
                        while (off < n && r.live) {
                            synchronized(r.lock) { while (r.held && r.live) r.lock.wait(250) }
                            if (!r.live) break
                            val w = track.write(pcm, off, n - off, AudioTrack.WRITE_BLOCKING)
                            if (w < 0) throw IllegalStateException("the track gave $w")
                            off += w
                        }
                        val frames = Songs.mono(pcm, n, channels, mono)
                        r.frames += frames
                        late(r, mono, frames, rate)
                    }
                    dec.releaseOutputBuffer(ox, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
            return done || !r.live
        } catch (e: Exception) {
            Log.w("Glass", "songs: a piece would not play", e); return false
        } finally {
            try { codec?.stop() } catch (e: RuntimeException) { /* already stopped */ }
            try { codec?.release() } catch (e: RuntimeException) { /* already gone */ }
            ex.release()
        }
    }

    /** The one track, made at the first samples and kept from piece to piece, so a piece follows a piece with no gap. */
    private fun track(r: Run, rate: Int, channels: Int): AudioTrack {
        r.track?.let { if (r.rate == rate && it.channelCount == channels) return it; it.release() }
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val least = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(mask).build())
            .setBufferSizeInBytes(max(least, 4096)).setTransferMode(AudioTrack.MODE_STREAM).build()
        r.rate = rate; r.late = max(0, t.bufferSizeInFrames); ring = FloatArray(r.late); at = 0
        if (!r.held) t.play()
        r.track = t
        return t
    }

    // The ear hears each sample as late as the track plays it: a line of the song's own samples, as long as what the
    // track holds ahead of the speaker, each handed on as the next comes in.
    private var ring = FloatArray(0); private var at = 0
    private fun late(r: Run, x: FloatArray, n: Int, rate: Int) {
        val size = ring.size
        if (size > 0) for (i in 0 until n) { val v = ring[at]; ring[at] = x[i]; x[i] = v; at = (at + 1) % size }
        ear.feed(x, n, rate.toDouble())
    }
}
