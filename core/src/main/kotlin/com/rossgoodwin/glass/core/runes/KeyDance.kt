package com.rossgoodwin.glass.core.runes

import kotlin.math.floor
import kotlin.math.pow

/*
 * The keys dancing (GlassCore's DanceEar.swift, KeyDance.swift and KeyDancing.swift). A beat in the low band sends a
 * wave across the keys in their order, row by row; where it reaches a key whose rune isn't kept, the engine's mutate
 * picks a near relative and the key's face glides there, and the next wave takes it home; a key whose rune is kept
 * never changes shape and traces its own lines again. Each key lifts and turns a little as the wave passes, neighbours
 * opposite ways. Only the drawing moves: a key keeps its rune, so a press during the dance keeps the rune as it was
 * before the music.
 *
 * The geometry is RuneMorph's, twinned against the page. The figures (RuneMorph.Figures) are per frame of the page's
 * 60 a second, so each is taken over dt here, which keeps a 120 Hz screen's dance the page's. As the sound lets go,
 * the keys that have wandered come home twice as fast, as on the page.
 *
 * Nothing here is kept: the dance is worked out frame by frame, and stops whole when the keyboard closes.
 */

/**
 * Whether the keys may dance: only when Listen is on and actually hears sound. Without that the keys are a normal
 * keyboard, still. Once sound has come in, they dance until the user says stop, so a quiet stretch doesn't stop them.
 * Either band at LEVEL or more, held for HOLD seconds without a break, so a click, a cough or a door starts nothing.
 */
class DanceEar {
    /** Listen has heard sound since it came on: the keys may dance. */
    var heard = false
        private set
    /** Seconds the current run of sound has held so far. */
    var held = 0.0
        private set

    /** One frame: Listen's two lowest bands, whether Listen is on, and seconds since the last frame (held to a
     *  quarter second, as KeyDance's are). */
    fun step(low: Double, mid: Double, listening: Boolean, dt: Double) {
        if (!listening) { heard = false; held = 0.0; return }
        if (heard) return
        val l = if (low.isFinite()) low else 0.0; val m = if (mid.isFinite()) mid else 0.0
        val t = if (dt.isFinite()) maxOf(0.0, minOf(0.25, dt)) else 0.0
        if (maxOf(l, m) >= LEVEL) held += t else held = 0.0
        if (held >= HOLD) heard = true
    }

    companion object {
        /** The level a band has to reach (Listen's figures run 0 to 1). */
        const val LEVEL = 0.15
        /** Seconds it has to hold there. */
        const val HOLD = 0.4
    }
}

class KeyDance(
    runes: List<Rune>, kept: Set<String>,
    /** What mutate keeps to (the keyboard's own). */
    private val settings: RuneSettings,
    private val seed: Long, private val weight: Double = 6.0, private val ends: RuneEnds = RuneEnds.ANGLED,
) {
    class Key internal constructor(
        /** The key's rune, which a press keeps. */
        val home: Rune,
        /** Whether that rune is kept: it traces and never changes shape. */
        kept: Boolean,
    ) {
        var kept = kept; internal set
        /** What the face shows when it stands still. */
        var now: Rune = home; internal set
        internal var next: Rune? = null
        /** The move under way, and how far along it is (0 to 1). */
        var move: RuneMorph? = null; internal set
        var t = 0.0; internal set
        /** How far the passing wave lifts it, 0 to 1. */
        var kick = 0.0; internal set

        /** Standing as drawn: nothing moving, nothing lifted. */
        val still: Boolean get() = move == null && kick == 0.0 && now == home
    }

    private class Wave(var at: Double, var amp: Double, val speed: Double)

    val keys: List<Key> = runes.map { r -> val h = r.tidied(); Key(h, h.code in kept) }
    private var waves = ArrayList<Wave>()
    private var avg = 0.0
    private var beat = 0

    /** Every key standing as drawn and no wave under way: nothing to draw until the next beat. */
    val resting: Boolean get() = waves.isEmpty() && keys.all { it.still }

    /** A key kept since the dance began: it traces from the next wave on. */
    fun kept(code: String) { for (k in keys) if (k.home.code == code) k.kept = true }

    /** The runes kept now, all at once (after delete took one back): a key no longer kept glides again. */
    fun kept(codes: Set<String>) { for (k in keys) k.kept = k.home.code in codes }

    /** One frame: low and mid Listen's two lowest bands (0 to 1), playing whether Listen is on, dt seconds since the
     *  last frame. */
    fun step(low: Double, mid: Double, playing: Boolean, dt: Double) {
        val F = RuneMorph.Figures
        val f = maxOf(0.0, minOf(0.25, dt)) * 60       // frames of the page's 60 a second
        val share = if (playing) 1.0 else 0.0
        val b = low * share; val m = mid * share; val e = minOf(1.0, (b + m) / 1.4)
        fun lerp(a: Double, z: Double, t: Double) = a + (z - a) * t
        // a beat sends a wave, unless the last one has barely left
        if (share > 0.6 && b > avg + F.RISE && waves.none { it.at < 3 }) {
            waves.add(Wave(-1.0, minOf(1.0, 0.45 + b), lerp(F.SPEED_QUIET, F.SPEED_LOUD, minOf(1.0, b))))
            beat++
        }
        avg += (b - avg) * (1 - (1 - 0.08).pow(f))
        val rand = RuneRandom(((beat * 7919) + seed.toInt()).toLong() and 0xffffffffL)
        val left = ArrayList<Wave>()
        for (w in waves) {
            val from = floor(w.at).toInt() + 1
            w.at += w.speed * (0.35 + e) * f
            var i = maxOf(0, from)
            while (i <= floor(w.at) && i < keys.size) {
                w.amp *= lerp(F.FADE_QUIET, F.FADE_LOUD, e)
                if (w.amp >= F.LEAST) {
                    val k = keys[i]
                    k.kick = maxOf(k.kick, w.amp)
                    if (!(k.move != null && k.t < 0.6)) {    // still on its way: it only lifts
                        if (k.kept) begin(k, k.home, trace = k.now == k.home)   // kept while away: home first
                        else begin(k, if (k.now == k.home) Rune.mutate(k.home, settings, rand) else k.home, trace = false)
                    }
                }
                i++
            }
            if (w.at < keys.size && w.amp >= F.LEAST) left.add(w)
        }
        waves = left
        // as the sound lets go, the keys that have wandered come home
        val decay = lerp(0.86, 0.93, e).pow(f)
        for (k in keys) {
            if (share <= 0.6 && k.move == null && k.now != k.home) begin(k, k.home, trace = false)
            if (k.move != null) {
                k.t += lerp(F.PACE_QUIET, F.PACE_LOUD, e) * (if (share > 0.6) 1 else 2) * f
                if (k.t >= 1) { k.now = k.next ?: k.now; k.move = null; k.next = null; k.t = 0.0 }
            }
            k.kick *= decay
            if (k.kick < 0.002) k.kick = 0.0
        }
    }

    private fun begin(k: Key, to: Rune, trace: Boolean) {
        k.move = if (trace) RuneMorph.tracing(k.now, weight, ends) else RuneMorph.between(k.now, to, weight, ends)
        k.next = to
        k.t = 0.0
    }

    /** How key i stands now: its swell (1 at rest) and its turn in degrees, neighbours turning opposite ways. */
    fun pose(i: Int): Pair<Double, Double> {
        val k = keys[i].kick
        return (1 + RuneMorph.Figures.LIFT * k) to (if (i % 2 == 1) 1 else -1) * RuneMorph.Figures.TURN * k
    }
}

/**
 * The keys' dance frame by frame: what the rune keyboard does each frame, here so it can be tested. First the ear
 * (DanceEar): a normal keyboard until Listen has actually heard sound. Then the dance (KeyDance), made fresh for the
 * sheet on screen, stepped on Listen's two lowest bands, until it is turned off and every key stands home again.
 */
class KeyDancing {
    /** Whether Listen has heard sound since it came on. */
    var heard = DanceEar(); private set
    /** The dance under way; null while the keys are a normal keyboard. */
    var dance: KeyDance? = null; private set

    /** What a frame did, for the screen: whether to draw it again and whether to keep its clock running. */
    enum class Frame {
        /** Nothing heard yet: a normal keyboard, listening. */
        LISTENING,
        /** The dance began this frame. */
        STARTED,
        /** The keys moved. */
        MOVED,
        /** Every key stands home, as it did last frame: nothing to draw. */
        STILL,
        /** Turned off with every key home (or never started): the clock can stop. */
        STOP,
    }

    /** One frame. low, mid: Listen's two lowest bands; sounding: whether Listen is feeding them now; on: whether the
     *  keys may dance (Listen on, the keyboard up and calm, the dance switched on); dt: seconds since the last frame;
     *  make: a fresh dance for the sheet on screen. */
    fun step(low: Double, mid: Double, sounding: Boolean, on: Boolean, dt: Double, make: () -> KeyDance): Frame {
        val playing = on && sounding
        heard.step(low, mid, playing, dt)
        var began = false
        if (dance == null) {
            if (!on) return Frame.STOP
            if (!heard.heard) return Frame.LISTENING
            dance = make(); began = true
        }
        val d = dance ?: return Frame.STOP
        val was = d.resting
        d.step(low, mid, playing, dt)
        if (!on && d.resting) return Frame.STOP
        if (began) return Frame.STARTED
        return if (was && d.resting) Frame.STILL else Frame.MOVED
    }

    /** A new sheet of keys on screen: a fresh dance at once if sound has been heard and the keys may dance, else a
     *  normal keyboard. */
    fun sheet(on: Boolean, make: () -> KeyDance) { dance = if (on && heard.heard) make() else null }

    /** Turned off: the next time it's on, it listens afresh. The dance under way (if any) goes on, coming home. */
    fun off() { heard = DanceEar() }

    fun kept(code: String) { dance?.kept(code) }
    fun kept(codes: Set<String>) { dance?.kept(codes) }
}
