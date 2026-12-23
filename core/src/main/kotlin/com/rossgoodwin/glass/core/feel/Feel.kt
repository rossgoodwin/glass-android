package com.rossgoodwin.glass.core.feel

import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.fold.Posture
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * What Glass plays in the hand: the rune keys, a soft knock for each bite of the apple, the hinge as the sky widens.
 * The figures and the rules live here, so they are checked on any JVM; the app hands them to the phone's vibrator, and
 * only on a phone that reports the effects they need (the app's Haptics), never by what kind of phone it is. Nothing
 * here reads anything: the hinge's feel follows the widening the glass already draws, and the knock follows the
 * apple's own record.
 *
 *   Tap        one event: a transient (no duration) or a short continuous one, intensity and sharpness 0 to 1
 *   Feel       the figures: the rune keys', the bite's knock, the hinge's
 *   HingeFeel  when the hinge plays: a tick each sixth of the sky's widening as it's drawn, so the hand feels what
 *              the eye sees; a seat when the widening lands; a shut when the phone closes again
 *
 * The figures are the iOS app's, the author's to change once felt on a phone (an emulator has no haptics).
 */

/** One haptic event. `at`: seconds from the pattern's start. `duration`: seconds; 0 is a transient. */
data class Tap(val intensity: Double, val sharpness: Double, val at: Double = 0.0, val duration: Double = 0.0)

object Feel {
    // ---------------------------------------------------------------- the rune keys
    /** The keys' kinds. */
    enum class Key { DOWN, SLIDE, KEEP, DELETE, OTHER }

    /**
     * A key gives a sharp click going down; a crisper, lighter one coming up as its rune is kept, and a soft thud
     * 70 ms later as the rune lands in the glass; a faint tick for a finger sliding onto another key; delete duller;
     * the other keys between.
     */
    fun key(k: Key): List<Tap> = when (k) {
        Key.DOWN -> listOf(Tap(0.8, 0.9))
        Key.SLIDE -> listOf(Tap(0.3, 0.7))
        Key.KEEP -> listOf(Tap(0.55, 1.0), Tap(0.45, 0.2, at = KEEP_THUD))
        Key.DELETE -> listOf(Tap(0.7, 0.45))
        Key.OTHER -> listOf(Tap(0.6, 0.6))
    }
    /** The kept rune's thud after its click (seconds). */
    const val KEEP_THUD = 0.07

    // ---------------------------------------------------------------- the bite's knock
    /** A soft knock: a dull, round tap with a short body under it, softer than any key. */
    val knock: List<Tap> = listOf(Tap(0.55, 0.12), Tap(0.28, 0.05, at = 0.005, duration = 0.05))
    /** From the glass showing to the first knock, so the eye is on the apple (seconds). */
    const val KNOCK_DELAY = 0.5
    /** Between two knocks, when more than one bite is owed (seconds). */
    const val KNOCK_GAP = 0.45

    /**
     * How many knocks an open owes: the bites taken that the phone hasn't knocked for yet. `felt` is the record of
     * bites already knocked (null before the first open that kept it), `before` the bites taken before this open
     * counted its day, so a phone that had bites before the record existed knocks only for the new ones.
     */
    fun knocks(taken: Int, felt: Int?, before: Int): Int {
        val had = felt ?: before
        return max(0, min(Apple.bites, taken - had))
    }

    /** The knocks for n bites, one after another. */
    fun knocks(n: Int): List<Tap> = (0 until max(0, n)).flatMap { i -> knock.map { it.copy(at = it.at + i * KNOCK_GAP) } }

    // ---------------------------------------------------------------- the hinge
    /** The widening's ticks: one at each sixth of the way, the last sixth landing on the seat. */
    const val HINGE_STEPS = 6

    /** The k-th tick (1 to HINGE_STEPS - 1): light, firming and sharpening a little as the sky opens. */
    fun tick(k: Int): List<Tap> {
        val f = k.toDouble() / HINGE_STEPS
        return listOf(Tap(0.22 + 0.2 * f, 0.3 + 0.4 * f))
    }
    /** The widening landing: a firm, round seat with a small settle after it. */
    val seat: List<Tap> = listOf(Tap(0.75, 0.5), Tap(0.3, 0.25, at = 0.06))
    /** The phone closing: one dull knock, firmer than the bite's. */
    val shut: List<Tap> = listOf(Tap(0.65, 0.3))
}

/**
 * When the hinge plays, frame by frame. The app hands it what the glass draws (whether the sky is widening and how
 * far) and each posture the phone reports; it answers with what to play, or nothing. Never more than one pattern a
 * frame, so a frame that jumps past several sixths (animations off, or a slow frame) plays one tick.
 */
class HingeFeel {
    sealed interface Play {
        data class Tick(val k: Int) : Play
        data object Seat : Play
        data object Shut : Play
    }

    private var widening = false
    private var step = 0
    private var open = false

    /** One frame: the sky widening or not, and how far it's drawn (0 the cover's size, 1 the inner screen's). */
    fun frame(widening: Boolean, drawn: Double): Play? {
        val was = this.widening
        this.widening = widening
        if (widening) {
            val s = min(Feel.HINGE_STEPS - 1, max(0, floor(drawn * Feel.HINGE_STEPS).toInt()))
            if (!was) { step = s; return null }   // the widening starts where it's drawn: nothing crossed yet
            if (s > step) { step = s; return Play.Tick(s) }
            step = min(step, s)
            return null
        }
        return if (was) Play.Seat else null
    }

    /** A posture the phone reports. Closing from open plays the shut and cuts a widening off without its seat. */
    fun posture(p: Posture): Play? = when (p) {
        Posture.CLOSED -> {
            val was = open
            open = false; widening = false; step = 0
            if (was) Play.Shut else null
        }
        Posture.PARTLY_OPEN, Posture.FULLY_OPEN -> { open = true; null }
        Posture.FLAT -> { open = false; widening = false; null }
    }

    companion object {
        /** The taps for a play. */
        fun taps(p: Play): List<Tap> = when (p) {
            is Play.Tick -> Feel.tick(p.k)
            Play.Seat -> Feel.seat
            Play.Shut -> Feel.shut
        }
        /** A play's name, for the player's cache. */
        fun name(p: Play): String = when (p) {
            is Play.Tick -> "hinge.tick.${p.k}"
            Play.Seat -> "hinge.seat"
            Play.Shut -> "hinge.shut"
        }
    }
}
