package com.rossgoodwin.glass.core.fares

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * The pass's clock in the middle of the sphere: hours of use counting down for the six-hour and day passes, a pass on
 * the calendar counting up with its end one tap away, and the supporter's mark for forever, the rune underlined.
 * Fares.clock says which; this is where it stands and how it shows, arithmetic only. Ported from Glass for iOS
 * (PassLine.swift). The app's fares/PassClockDrawer.kt draws it.
 *
 * Where (all of it in Layout): one small line in the clock's own place under the rune, in the time aloft's type and
 * manner ("T+01:15" beside "P-05:42"). With no flight up the clock's place is empty, so the line takes its first row,
 * close under the rune; with a flight up it stands as a third row, under the time aloft. Either way it sits inside the
 * box everything else already keeps clear of.
 *
 * It shows always, faint (`rest`), and comes up to the clock's own strength with the names, on a touch. A tap on it
 * shows a pass's end in its place for SHOW_MS, crossing over, then the count again.
 *
 * The supporter's mark is drawn with the rune, not with the clock: a short line under the rune at its largest, in the
 * rune's own stroke, so it never moves as the rune grows and reads as part of it.
 */
class PassLine {
    /** Where the line and the mark stand: the one place to change it. */
    data class Layout(
        /** The line's size, as a share of the time aloft's. */
        val size: Double = 1.0,
        /** With a flight up: the gap under the time aloft, as a share of the line's size. */
        val gap: Double = 0.3,
        /** Its strength while the names are away, as a share of the clock's own; with the names up, 1. */
        val rest: Double = 0.55,
        /** The supporter's mark: its gap under the rune at its largest and its length, as shares of a body glyph's size
         *  (the rune's largest); its weight as a share of the rune's own stroke. */
        val markGap: Double = 0.15, val markLength: Double = 0.8, val markWeight: Double = 1.0,
    )

    /** The glass's clock, as much of it as the line stands by: its baseline and the time aloft's, their sizes, and its reserved box's sides. */
    class Places(val flight: Boolean, val y: Double, val ey: Double, val cf: Double, val lf: Double, val x0: Double, val x1: Double)

    /** The supporter's mark on the glass: a level line from x0 to x1 at y, and its weight. */
    class Mark(val x0: Double, val y: Double, val x1: Double, val weight: Double)

    /** What the user holds, as the clock shows it (Fares.clock). */
    var clock: PassClock = PassClock.None
    /** The end in the app's words ("UNTIL DEC 12, 2027"), shown after a tap. Null: a tap shows nothing. */
    var endText: String? = null
    /** The moment the count is read against (a test moves it): the phone's own clock. */
    var today: () -> Long = System::currentTimeMillis

    private var flipAt: Long? = null
    /** The line's baseline, its size, and the row a flight's clock box would grow by (0 with no flight, or nothing to count). */
    var y = 0.0; private set
    var size = 21.0; private set
    var under = 0.0; private set
    private var fg = 30.0
    private var x0 = 500.0; private var x1 = 500.0

    /** The figures now ("P-05:42", "P+3d 04:15"); null with nothing to count. */
    val figures: String? get() = clock.figures(today())

    /** A tap on the line: the end shows, if there is one to show. True if it does. A second tap while it shows changes nothing. */
    fun flip(now: Long): Boolean {
        if (clock.until == null || endText == null) return false
        val at = flipAt
        if (at == null || now - at >= SHOW_MS || now < at) flipAt = now
        return true
    }

    /** How far the end has come in over the count, 0 to 1. */
    fun endMix(now: Long): Double {
        val at = flipAt
        if (clock.until == null || endText == null || at == null) return 0.0
        val t = now - at
        if (t < 0 || t >= SHOW_MS) return 0.0
        if (t < FADE_MS) return ease(t.toDouble() / FADE_MS)
        if (t > SHOW_MS - FADE_MS) return ease((SHOW_MS - t).toDouble() / FADE_MS)
        return 1.0
    }

    /** Whether the end is crossing over the count now, in or out, so the glass wants frames. */
    fun moving(now: Long): Boolean {
        val at = flipAt
        if (clock.until == null || endText == null || at == null) return false
        val t = now - at
        return t in 0..SHOW_MS && (t <= FADE_MS || t >= SHOW_MS - FADE_MS)
    }

    /** When the end, if showing, will start to cross back: the glass draws again then. Null if nothing shows. */
    fun nextChange(now: Long): Long? {
        val at = flipAt ?: return null
        if (clock.until == null || endText == null) return null
        val back = at + SHOW_MS - FADE_MS
        return if (now < back) back else null
    }

    /** Its strength for the names' strength `lab` (0 away, 1 up). */
    fun alpha(lab: Double): Double = layout.rest + (1 - layout.rest) * max(0.0, min(1.0, lab))

    /** Laid with the clock: the line's baseline and size. `fg`: a body glyph's size, the rune's largest. */
    fun lay(c: Places, fg: Double) {
        this.fg = fg; x0 = c.x0; x1 = c.x1
        size = c.lf * layout.size
        if (!c.flight) {
            // the clock's place is empty: its first row, as close under the rune as the clock's own figures stand
            y = tenth(c.y - c.cf * 0.74 + size * 0.74)
            under = 0.0
        } else {
            y = tenth(c.ey + size * (1 + layout.gap))
            under = if (figures == null) 0.0 else size * (1 + layout.gap + 0.35)
        }
    }

    /** The line's box on the glass, for a touch and for TalkBack: its row across the clock's own width. Null with nothing to count. */
    fun box(): DoubleArray? {
        if (figures == null) return null
        return doubleArrayOf(x0, y - size * 0.8, x1, y + size * 0.35)
    }

    /** The supporter's mark for the rune's stroke `sw`. Null unless the user holds forever. */
    fun mark(sw: Double): Mark? {
        if (clock != PassClock.Supporter) return null
        val half = fg * layout.markLength / 2; val my = tenth(500 + fg / 2 + fg * layout.markGap)
        return Mark(500 - half, my, 500 + half, max(0.5, sw * layout.markWeight))
    }

    companion object {
        val layout = Layout()
        const val SHOW_MS = 6000L   // how long a tap shows the end
        const val FADE_MS = 600L    // the count and the end crossing over
        fun ease(x0: Double): Double { val x = if (x0 < 0) 0.0 else if (x0 > 1) 1.0 else x0; return x * x * (3 - 2 * x) }
        private fun tenth(x: Double) = floor(x * 10 + 0.5) / 10
    }
}
