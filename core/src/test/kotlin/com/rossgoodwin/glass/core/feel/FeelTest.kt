package com.rossgoodwin.glass.core.feel

import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.fold.FoldShape
import com.rossgoodwin.glass.core.fold.Posture
import com.rossgoodwin.glass.core.fold.Region
import com.rossgoodwin.glass.core.fold.Unfold
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * What Glass plays in the hand (Feel.kt): the rune keys' figures held to the iOS app's and to what its notes say of
 * them; the bite's knock softer than any key, and owed once per bite; the hinge ticking with the widening as it's
 * drawn, a seat where it lands and a shut when the phone closes, never two in a frame.
 */
class FeelTest {
    // ---------------------------------------------------------------- the rune keys

    /** The keys' figures as the iOS app plays them: intensity, sharpness and time of each tap. */
    private val keysOnIos: Map<Feel.Key, List<Triple<Double, Double, Double>>> = mapOf(
        Feel.Key.DOWN to listOf(Triple(0.8, 0.9, 0.0)),
        Feel.Key.SLIDE to listOf(Triple(0.3, 0.7, 0.0)),
        Feel.Key.KEEP to listOf(Triple(0.55, 1.0, 0.0), Triple(0.45, 0.2, 0.07)),
        Feel.Key.DELETE to listOf(Triple(0.7, 0.45, 0.0)),
        Feel.Key.OTHER to listOf(Triple(0.6, 0.6, 0.0)),
    )

    @Test fun theKeysFeelAsTheIosAppBuiltThem() {
        for (k in Feel.Key.entries) {
            val want = keysOnIos.getValue(k); val got = Feel.key(k)
            assertEquals(want.size, got.size, "$k")
            for ((g, w) in got.zip(want)) {
                assertEquals(Tap(w.first, w.second, at = w.third), g, "$k")
                assertEquals(0.0, g.duration, "$k: every key tap a transient")
            }
        }
    }

    /** What the notes say of the figures, so a change that keeps the numbers' shape keeps the feel's. */
    @Test fun theKeysFeelAsTheirNotesSay() {
        val down = Feel.key(Feel.Key.DOWN)[0]; val slide = Feel.key(Feel.Key.SLIDE)[0]; val keep = Feel.key(Feel.Key.KEEP)
        val delete = Feel.key(Feel.Key.DELETE)[0]; val other = Feel.key(Feel.Key.OTHER)[0]
        // a sharp click going down
        assertTrue(down.sharpness >= 0.8)
        assertEquals(Feel.Key.entries.maxOf { Feel.key(it)[0].intensity }, down.intensity, "the firmest press")
        // coming up as the rune is kept: crisper and lighter, then a soft thud 70 ms later
        assertTrue(keep[0].sharpness > down.sharpness, "crisper")
        assertTrue(keep[0].intensity < down.intensity, "lighter")
        assertEquals(0.07, keep[1].at, 1e-12)
        assertTrue(keep[1].sharpness <= 0.3, "a thud is soft")
        // a slide gets a faint tick
        assertEquals(Feel.Key.entries.flatMap { Feel.key(it) }.minOf { it.intensity }, slide.intensity, "the faintest")
        // delete duller; the other keys between
        assertTrue(delete.sharpness < other.sharpness)
        assertTrue(other.sharpness < down.sharpness)
        assertTrue(other.intensity < down.intensity)
        assertTrue(other.intensity > slide.intensity)
    }

    // ---------------------------------------------------------------- every pattern

    private val everyPattern: List<Pair<String, List<Tap>>> =
        Feel.Key.entries.map { "key $it" to Feel.key(it) } +
            (1 until Feel.HINGE_STEPS).map { "tick $it" to Feel.tick(it) } +
            listOf("knock" to Feel.knock, "seat" to Feel.seat, "shut" to Feel.shut, "three knocks" to Feel.knocks(3))

    @Test fun everyTapIsOneAPhoneCanPlay() {
        for ((name, p) in everyPattern) {
            assertFalse(p.isEmpty(), name)
            for (t in p) {
                assertTrue(t.intensity in 0.0..1.0 && t.sharpness in 0.0..1.0, name)
                assertTrue(t.at >= 0, name)
                assertTrue(t.duration in 0.0..0.2, "$name: short, a tap's body at most")
            }
            assertTrue(p.maxOf { it.at + it.duration } < 3, name)
        }
    }

    // ---------------------------------------------------------------- the bite's knock

    @Test fun theKnockIsSofterThanAnyKey() {
        val k = Feel.knock[0]
        for (key in Feel.Key.entries) assertTrue(k.sharpness < Feel.key(key)[0].sharpness, "rounder than $key")
        assertTrue(k.intensity < Feel.key(Feel.Key.DOWN)[0].intensity)
        assertTrue(k.intensity < Feel.shut[0].intensity, "softer than the phone closing")
    }

    @Test fun aKnockForEachBiteOnTheNextOpen() {
        // a new day: one bite, one knock
        assertEquals(1, Feel.knocks(taken = 1, felt = 0, before = 0))
        // the same day again: nothing owed
        assertEquals(0, Feel.knocks(taken = 1, felt = 1, before = 1))
        // a bite counted at midnight with the app open shows then, and is knocked for on the next open
        assertEquals(1, Feel.knocks(taken = 3, felt = 2, before = 3))
        // a phone with bites from before the record knocks only for today's
        assertEquals(1, Feel.knocks(taken = 3, felt = null, before = 2))
        assertEquals(0, Feel.knocks(taken = 0, felt = null, before = 0), "the first day shows it whole: no knock")
        // the apple deleted on the declaration takes its felt count with it (one row), so it starts again from whole
        assertEquals(1, Feel.knocks(taken = 1, felt = null, before = 0))
        // never more than the apple has, never fewer than none
        assertEquals(Apple.bites, Feel.knocks(taken = 6, felt = 0, before = 0))
        assertEquals(0, Feel.knocks(taken = 2, felt = 5, before = 2))
    }

    @Test fun knocksComeOneAfterAnother() {
        val three = Feel.knocks(3)
        assertEquals(3 * Feel.knock.size, three.size)
        val starts = three.filter { it.duration == 0.0 }.map { it.at }
        assertEquals(listOf(0.0, Feel.KNOCK_GAP, 2 * Feel.KNOCK_GAP), starts)
        assertTrue(Feel.knocks(0).isEmpty())
        assertTrue(Feel.KNOCK_GAP > Feel.knock.maxOf { it.at + it.duration }, "each knock ends before the next")
    }

    // ---------------------------------------------------------------- the hinge

    private val folded = FoldShape(466.0, 678.0, Posture.CLOSED, 0.0)
    private val crease = Region(455.5, 0.0, 40.0, 669.0)
    private fun open(half: Boolean, angle: Double) =
        FoldShape(951.0, 669.0, if (half) Posture.PARTLY_OPEN else Posture.FULLY_OPEN, angle, crease, half)

    private class Played(val frame: Int, val drawn: Double, val play: HingeFeel.Play)

    /**
     * The phone opened from closed, a reading every 7 degrees every 40 ms from 70, a frame every 8 ms: what the hinge
     * plays, frame by frame, beside what's drawn.
     */
    private fun unfold(top: Double = 180.0, calm: Boolean = false, closeAt: Int? = null): List<Played> {
        val u = Unfold(); val h = HingeFeel(); var t = 1_000_000L
        val out = ArrayList<Played>()
        fun shape(f: FoldShape) { u.shape(f, t); h.posture(f.posture)?.let { out.add(Played(-1, u.drawn, it)) } }
        shape(folded)
        var angle = 70.0
        shape(open(true, angle))
        var shut = false
        for (i in 0 until 300) {
            t += 8
            if (i == closeAt) { shape(folded); shut = true }
            if (!shut && t % 40 == 0L && angle < top) { angle = min(top, angle + 7); u.reading(angle, t) }
            if (!shut && angle >= 180) shape(open(false, 180.0))
            u.stage(t, calm)
            h.frame(u.widening, u.drawn)?.let { out.add(Played(i, u.drawn, it)) }
        }
        return out
    }

    @Test fun theHingeTicksWithTheWideningAsItsDrawnAndSeatsWhereItLands() {
        val plays = unfold()
        assertEquals(
            listOf(HingeFeel.Play.Tick(1), HingeFeel.Play.Tick(2), HingeFeel.Play.Tick(3), HingeFeel.Play.Tick(4), HingeFeel.Play.Tick(5), HingeFeel.Play.Seat),
            plays.map { it.play }, "five ticks, then the seat")
        for (p in plays) {
            val k = (p.play as? HingeFeel.Play.Tick)?.k ?: continue
            assertTrue(p.drawn >= k.toDouble() / Feel.HINGE_STEPS, "a tick never runs ahead of the sky")
            assertTrue(p.drawn < (k + 1).toDouble() / Feel.HINGE_STEPS, "nor behind it by a whole step")
        }
        val frames = plays.map { it.frame }
        assertEquals(frames.sorted(), frames)
        assertEquals(frames.size, frames.toSet().size, "never two in a frame")
        assertEquals(1.0, plays.last().drawn)
        // the whole unfold takes long enough that the ticks are a frame or two apart: a ratchet, not a buzz
        val ticks = plays.filter { it.play is HingeFeel.Play.Tick }.map { it.frame }
        assertTrue(ticks.zipWithNext { a, b -> b - a }.min() >= 3, "at least 24 ms apart")
    }

    @Test fun heldPartWayOpenItStillSeats() {
        // the hinge stops at 100 degrees: the widening finishes there, and the seat comes with it
        val plays = unfold(top = 100.0)
        assertEquals(HingeFeel.Play.Seat, plays.last().play)
        assertEquals(1, plays.count { it.play == HingeFeel.Play.Seat })
    }

    @Test fun closingPlaysTheShutAndCutsTheWideningWithoutItsSeat() {
        val plays = unfold(closeAt = 20)
        assertTrue(plays.any { it.play == HingeFeel.Play.Shut })
        assertFalse(plays.any { it.play == HingeFeel.Play.Seat }, "cut off: no seat")
        // opened all the way, then closed: the seat, then the shut
        val h = HingeFeel()
        assertNull(h.posture(Posture.CLOSED), "already closed: nothing")
        assertNull(h.posture(Posture.FULLY_OPEN))
        assertEquals(HingeFeel.Play.Shut, h.posture(Posture.CLOSED))
        assertNull(h.posture(Posture.CLOSED), "once")
    }

    @Test fun withAnimationsOffAJumpPlaysOneTickAFrame() {
        val plays = unfold(calm = true)
        val frames = plays.map { it.frame }
        assertEquals(frames.size, frames.toSet().size, "never two in a frame")
        assertEquals(HingeFeel.Play.Seat, plays.last().play)
    }

    @Test fun startingOpenOrWithNoHingePlaysNothing() {
        val h = HingeFeel()
        assertNull(h.posture(Posture.FULLY_OPEN))
        repeat(100) { assertNull(h.frame(widening = false, drawn = 1.0)) }
        val flat = HingeFeel()
        assertNull(flat.posture(Posture.FLAT))
        assertNull(flat.posture(Posture.CLOSED), "a phone that was never open doesn't shut")
    }

    @Test fun everyPlayHasItsTaps() {
        assertEquals(Feel.seat, HingeFeel.taps(HingeFeel.Play.Seat))
        assertEquals(Feel.shut, HingeFeel.taps(HingeFeel.Play.Shut))
        assertEquals(Feel.tick(2), HingeFeel.taps(HingeFeel.Play.Tick(2)))
        // the ticks firm up as the sky opens, and stay lighter than the seat
        for (k in 1 until Feel.HINGE_STEPS - 1) {
            assertTrue(Feel.tick(k)[0].intensity < Feel.tick(k + 1)[0].intensity)
            assertTrue(Feel.tick(k)[0].sharpness < Feel.tick(k + 1)[0].sharpness)
        }
        assertTrue(Feel.tick(Feel.HINGE_STEPS - 1)[0].intensity < Feel.seat[0].intensity)
        assertEquals(setOf("hinge.seat", "hinge.shut", "hinge.tick.2"), setOf(HingeFeel.Play.Seat, HingeFeel.Play.Shut, HingeFeel.Play.Tick(2)).map { HingeFeel.name(it) }.toSet())
    }
}
