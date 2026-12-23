package com.rossgoodwin.glass.feel

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.apple.AppleBook
import com.rossgoodwin.glass.core.feel.Feel
import com.rossgoodwin.glass.core.feel.HingeFeel
import com.rossgoodwin.glass.core.feel.Tap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The one player Glass's feel goes through: the rune keys (KeyFeel), the hinge as the sky widens (HingeFeel), the
 * knock for each bite (Knock). Core's Feel holds every figure; this only turns them into what the phone's vibrator
 * can play, and plays them.
 *
 * Whether anything plays is decided by what the phone reports, never by what kind of phone it is:
 *
 *   PRIMITIVES  Android 11 and later, and the vibrator says it supports the click and the tick as composition
 *               primitives. Each tap becomes one primitive at the tap's intensity: a click for a sharp tap, a tick
 *               for a middling one, and for a dull one the low tick and the thud where the phone has those too
 *               (Android 12 and later), the tick and a softer click where it doesn't.
 *   EFFECTS     no primitives, but the vibrator says it supports Android's predefined click and tick: a click for a
 *               sharp, firm tap and a tick for every other. They carry no intensity, so the feel is coarser.
 *   NONE        anything else: nothing plays, and nothing is kept for it (the bites' knock count is written only
 *               where a knock can play).
 *
 * Every pattern is played as touch feedback, so Android applies the user's own touch-feedback setting to it: with that
 * off, the phone stays still. Asking the vibrator what it can play reads nothing of the user. The app's only
 * permission for this is VIBRATE, which Android grants at install and never asks about.
 *
 * The thresholds here are a first guess, the author's to change once felt on a phone (an emulator has no vibrator).
 */
class Haptics(c: Context, vibrator: Vibrator? = null) {
    enum class Tier { PRIMITIVES, EFFECTS, NONE }

    /** One primitive of a composition, or one predefined effect: which, how strong (0 to 1), and when (ms from the start). */
    data class Piece(val id: Int, val scale: Float, val atMs: Int)

    private val vib: Vibrator? = vibrator ?: try {
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    } catch (e: Exception) { null }

    val tier: Tier
    /** The phone has the low tick and the thud as well. */
    val soft: Boolean
    /** Whether the phone reports haptics Glass can play. */
    val reported: Boolean get() = tier != Tier.NONE

    private val main = Handler(Looper.getMainLooper())
    private val made = HashMap<String, VibrationEffect>()
    private val lengths = HashMap<Int, Int>()

    init {
        val v = vib
        var t = Tier.NONE; var s = false
        try {
            if (v != null && v.hasVibrator() && Build.VERSION.SDK_INT >= 30) {
                if (v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK)) {
                    t = Tier.PRIMITIVES
                    s = Build.VERSION.SDK_INT >= 31 && v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, VibrationEffect.Composition.PRIMITIVE_THUD)
                } else if (v.areAllEffectsSupported(VibrationEffect.EFFECT_CLICK, VibrationEffect.EFFECT_TICK) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES) {
                    t = Tier.EFFECTS
                }
            }
        } catch (e: Exception) { Log.w("Glass", "asking the vibrator what it plays", e) }
        tier = t; soft = s
    }

    /** Plays a pattern now. `name` caches what was made for it: the same name, the same taps. */
    fun play(name: String, taps: List<Tap>) {
        val v = vib ?: return
        try {
            when (tier) {
                Tier.NONE -> return
                Tier.PRIMITIVES -> {
                    if (Build.VERSION.SDK_INT < 30) return
                    val e = made.getOrPut(name) {
                        val comp = VibrationEffect.startComposition()
                        var end = 0   // when the primitive before ends: a delay counts from there
                        for (p in pieces(taps, soft)) {
                            comp.addPrimitive(p.id, p.scale, max(0, p.atMs - end))
                            end = max(end, p.atMs) + length(v, p.id)
                        }
                        comp.compose()
                    }
                    vibrate(v, e)
                }
                Tier.EFFECTS -> for (p in effects(taps)) {
                    val e = made.getOrPut("effect ${p.id}") { VibrationEffect.createPredefined(p.id) }
                    if (p.atMs <= 0) vibrate(v, e) else main.postDelayed({ try { vibrate(v, e) } catch (x: Exception) {} }, p.atMs.toLong())
                }
            }
        } catch (e: Exception) { Log.w("Glass", "playing $name", e) }
    }

    /** Everything still to come is let go (the glass left the screen). */
    fun hush() { main.removeCallbacksAndMessages(null); try { vib?.cancel() } catch (e: Exception) {} }

    /** Runs after `seconds` on the main thread, unless hushed first. */
    fun later(seconds: Double, what: () -> Unit) { main.postDelayed(what, (seconds * 1000).roundToInt().toLong()) }

    private fun length(v: Vibrator, id: Int): Int = lengths.getOrPut(id) {
        if (Build.VERSION.SDK_INT >= 31) try { v.getPrimitiveDurations(id)[0] } catch (e: Exception) { 0 } else 0
    }

    private fun vibrate(v: Vibrator, e: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= 33) v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        else @Suppress("DEPRECATION") v.vibrate(e, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    }

    companion object {
        /** A tap this sharp or sharper is a click. */
        const val SHARP = 0.75
        /** Under SHARP and over this, a tick; at this or duller, the low tick. */
        const val MIDDLING = 0.5
        /** At this or duller, the thud. */
        const val DULL = 0.3
        /** A continuous tap starting this soon after a transient is that tap's body; a primitive brings its own (seconds). */
        const val BODY = 0.02
        /** Where the phone has no thud, a softer click stands in for it. */
        const val THUD_AS_CLICK = 0.7
        /** Predefined effects: a click for a tap at least this firm and SHARP; a tick for every other. */
        const val FIRM = 0.5

        // VibrationEffect.Composition's own numbers, so the plan below can be made and tested on any Android
        const val CLICK = 1; const val THUD = 2; const val TICK = 7; const val LOW_TICK = 8
        // VibrationEffect's predefined effects
        const val EFFECT_CLICK = 0; const val EFFECT_TICK = 2

        @Volatile private var one: Haptics? = null
        fun of(c: Context): Haptics = one ?: synchronized(this) { one ?: Haptics(c.applicationContext).also { one = it } }

        /** The taps as composition primitives. `soft`: the phone has the low tick and the thud. */
        fun pieces(taps: List<Tap>, soft: Boolean): List<Piece> {
            val out = ArrayList<Piece>()
            var lastTransient = Double.NEGATIVE_INFINITY
            for (t in taps.sortedBy { it.at }) {
                if (t.duration > 0 && t.at - lastTransient <= BODY) continue   // the body under a tap: the primitive's own
                if (t.duration <= 0) lastTransient = t.at
                val i = min(1.0, max(0.0, t.intensity)).toFloat()
                val at = (t.at * 1000).roundToInt()
                out.add(when {
                    t.sharpness >= SHARP -> Piece(CLICK, i, at)
                    t.sharpness > MIDDLING -> Piece(TICK, i, at)
                    t.sharpness > DULL -> Piece(if (soft) LOW_TICK else TICK, i, at)
                    else -> if (soft) Piece(THUD, i, at) else Piece(CLICK, i * THUD_AS_CLICK.toFloat(), at)
                })
            }
            return out
        }

        /** The taps as predefined effects, for a phone with no primitives. */
        fun effects(taps: List<Tap>): List<Piece> {
            val out = ArrayList<Piece>()
            var lastTransient = Double.NEGATIVE_INFINITY
            for (t in taps.sortedBy { it.at }) {
                if (t.duration > 0 && t.at - lastTransient <= BODY) continue
                if (t.duration <= 0) lastTransient = t.at
                out.add(Piece(if (t.sharpness >= SHARP && t.intensity >= FIRM) EFFECT_CLICK else EFFECT_TICK, 1f, (t.at * 1000).roundToInt()))
            }
            return out
        }
    }
}

/** The rune keys' feel: core's figures through the one player. */
class KeyFeel(c: Context) {
    private val haptics = Haptics.of(c)
    fun play(k: Feel.Key) = haptics.play("key.${k.name.lowercase()}", Feel.key(k))
    fun down() = play(Feel.Key.DOWN)
    fun slide() = play(Feel.Key.SLIDE)
    fun keep() = play(Feel.Key.KEEP)
    fun delete() = play(Feel.Key.DELETE)
    fun other() = play(Feel.Key.OTHER)
}

/**
 * The hinge's feel. Hand it each posture the phone reports and, each frame the glass draws, whether the sky is
 * widening and how far; it plays a tick each sixth of the way, a seat where the widening lands, a shut on closing.
 */
class HingePlayer(c: Context) {
    private val haptics = Haptics.of(c)
    private val feel = HingeFeel()
    fun posture(p: com.rossgoodwin.glass.core.fold.Posture) { feel.posture(p)?.let { play(it) } }
    fun frame(widening: Boolean, drawn: Double) { feel.frame(widening, drawn)?.let { play(it) } }
    private fun play(p: HingeFeel.Play) = haptics.play(HingeFeel.name(p), HingeFeel.taps(p))
}

/*
 * A soft knock for each bite of the apple, on the next open. A bite counted at midnight with the app open shows then,
 * but its knock waits for the next open, so a phone left open on a table doesn't knock by itself in the night. For
 * that the phone keeps one more whole number with the apple's days: how many bites it has knocked for (`apple.felt`),
 * on the apple's row of the declaration, so deleting the apple deletes it too. Kept only on a phone that reports
 * haptics: one that can't knock keeps nothing for it.
 */
object Knock {
    /** The record's key: the bites already knocked for. */
    const val FELT = "apple.felt"

    fun felt(book: Book): Int? = if (book.prefs.contains(FELT)) book.prefs.getInt(FELT, 0) else null

    /**
     * An open: the day counted (AppleBook), and how many knocks it owes. With `haptics` (the phone reports them) the
     * knocks are counted as felt; without, nothing is owed and nothing kept. Answers the bites taken and the knocks.
     */
    fun open(book: Book, haptics: Boolean, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Pair<Int, Int> {
        val before = AppleBook.taken(book)
        val after = AppleBook.opened(book, now, zone)
        if (!haptics) return after to 0
        val had = felt(book)
        val n = Feel.knocks(after, had, before)
        if (had != after) book.prefs.edit().putInt(FELT, after).apply()
        return after to n
    }

    /**
     * The glass came on screen with the app in front: counts the day, plays the knocks owed half a second in (so the
     * eye is on the apple), and answers the bites taken, for the glass to draw.
     */
    fun opened(c: Context, book: Book = Book.of(c)): Int {
        val h = Haptics.of(c)
        val (taken, n) = open(book, h.reported)
        if (n > 0) h.later(Feel.KNOCK_DELAY) { h.play("knock.$n", Feel.knocks(n)) }
        return taken
    }

    /** The glass left the screen: a knock still waiting is let go (it was counted as felt when it was owed). */
    fun left(c: Context) = Haptics.of(c).hush()
}
