package com.rossgoodwin.glass.core.fold

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The glass on a phone that folds. Everything here is arithmetic on what the app reads from the phone (the window's
 * size, the hinge's state and where it lies), so it is checked on any computer; the app only hands the readings in.
 *
 *   FoldShape    what the phone reports: the window, the hinge's posture and angle, and the crease
 *   FoldRead     Android's report (the folding feature's state, bounds and whether it hides anything) as a FoldShape
 *   FoldLayout   the glass on that window: full-bleed, its 1000-unit square centred on the whole window, its meridian
 *                on the crease when there is one. The ruling: part open, nothing a user reads or taps sits over the
 *                crease, and those things move calmly to one side; fully open anything may. The sphere never moves: it
 *                stays centred and folds in half, its meridian on the crease. A crease running across the screen (the
 *                laptop or tent pose) is handled the same way, turned
 *   CreaseEase   how far things stand off the crease, 0 to 1, eased over MS as the crease comes and goes
 *   CreaseSide   the side of the crease a whole screen keeps to
 *   Clear        how far a box moves to stand clear of the crease (and of anything else kept out)
 *   Unfold       the sky widening from the cover view as the phone opens, eased between the hinge's readings; folding
 *                narrows it again
 *
 * The compass rules the glass: none of this touches the heading. The unfold changes only where the glass stands on the
 * screen and how big it is.
 *
 * Lengths are in whatever unit the caller uses throughout (the app: window pixels).
 */

/** A rectangle on the screen. */
data class Region(val x: Double, val y: Double, val w: Double, val h: Double) {
    val maxX: Double get() = x + w
    val maxY: Double get() = y + h
    val midX: Double get() = x + w / 2
    val midY: Double get() = y + h / 2
    /** As a box [x0, y0, x1, y1]. */
    val box: DoubleArray get() = doubleArrayOf(x, y, x + w, y + h)
    /** How far apart a box [x0, y0, x1, y1] and this stand (0 when they touch or overlap). */
    fun gap(b: DoubleArray): Double {
        val dx = max(0.0, max(x - b[2], b[0] - maxX)); val dy = max(0.0, max(y - b[3], b[1] - maxY))
        return sqrt(dx * dx + dy * dy)
    }
    fun lerp(o: Region, t: Double) = Region(x + (o.x - x) * t, y + (o.y - y) * t, w + (o.w - w) * t, h + (o.h - h) * t)
    /** A crease running across the screen rather than down it: the laptop or tent pose. */
    val across: Boolean get() = w > h
}

/** The hinge. FLAT: a phone with no hinge (or one that can't say). */
enum class Posture { FLAT, CLOSED, PARTLY_OPEN, FULLY_OPEN }

/** What the phone reports of its window. */
data class FoldShape(
    val w: Double, val h: Double,
    val posture: Posture = Posture.FLAT,
    /** The hinge's angle in degrees, where a sensor gives one. */
    val angle: Double? = null,
    /** Where the hinge lies on the window, found fully open too, and whether it is a crease now. */
    val division: Region? = null,
    val divisionActive: Boolean = false,
)

/** Android's report of the hinge, as a FoldShape. */
object FoldRead {
    /** The folding feature's state: half opened, or flat (fully open). */
    enum class Hinge { HALF_OPENED, FLAT }

    /**
     * w, h: the window. hinge: the folding feature's state, or null when the window has none (a phone with no hinge,
     * or a folded one showing its cover screen). bounds: the feature's place on the window; many phones give it no
     * thickness, so it is widened to `band` about its middle, the room a crease needs. occluding: the hinge hides part
     * of the window (two screens with a gap), which keeps it a crease fully open too. folds: the phone has a hinge at
     * all (it lists a hinge-angle sensor), so a window with no feature is the cover screen. angle: that sensor's
     * reading, degrees.
     */
    fun shape(w: Double, h: Double, hinge: Hinge?, bounds: Region?, occluding: Boolean = false, folds: Boolean = false,
              angle: Double? = null, band: Double = 0.0): FoldShape {
        if (hinge == null || bounds == null) return FoldShape(w, h, if (folds) Posture.CLOSED else Posture.FLAT, angle)
        val d = when {
            bounds.across && bounds.h < band -> Region(bounds.x, bounds.midY - band / 2, bounds.w, band)
            !bounds.across && bounds.w < band -> Region(bounds.midX - band / 2, bounds.y, band, bounds.h)
            else -> bounds
        }
        val half = hinge == Hinge.HALF_OPENED
        return FoldShape(w, h, if (half) Posture.PARTLY_OPEN else Posture.FULLY_OPEN, angle, d, half || occluding)
    }
}

/** Where one frame of the glass stands on the screen: its 1000-unit square (scale s, middle cx, cy), the sky's window
 *  while it widens, and the crease with how far things stand off it. */
data class GlassStage(
    val w: Double, val h: Double,
    val s: Double, val cx: Double, val cy: Double,
    /** The sky's window during the unfold; null once it fills the screen. */
    val window: Region? = null,
    /** The crease while it is one, and how far words and things a finger aims at stand off it, 0 to 1. Easing back
     *  out, the region stays while the share falls to 0. The glass itself never moves for it. */
    val crease: Region? = null,
    val creaseK: Double = 0.0,
    /** A phone with a hinge is a phone in both shapes: the inner screen keeps the cover's larger type and bodies, so
     *  nothing changes size as the sky widens. */
    val hinged: Boolean = false,
) {
    /** A point of the glass's square on the screen. */
    fun glass(x: Double, y: Double) = doubleArrayOf(cx + (x - 500) * s, cy + (y - 500) * s)
    /** How large the glass is drawn against filling the screen (1 once it does). */
    val scale: Double get() = s / (min(w, h) / 1000)

    companion object {
        /** The whole screen: the square centred, no crease. */
        fun whole(w: Double, h: Double) = GlassStage(w, h, min(w, h) / 1000, w / 2, h / 2)
    }
}

object FoldLayout {
    /** The crease while it is one: part open (or the hinge hiding part of the screen). Fully open it isn't, and
     *  anything may sit over it; closed, the inner screen is away. Read from the phone, never a stored figure. */
    fun crease(f: FoldShape): Region? = if (f.posture != Posture.CLOSED && f.divisionActive) f.division else null

    /** The glass on the shape's screen: its square centred on the whole screen, the meridian on the crease when there
     *  is one (a crease across the screen sets the middle's height instead). */
    fun stage(f: FoldShape): GlassStage {
        val d = if (f.posture == Posture.CLOSED) null else f.division
        val cx = if (d != null && !d.across) d.midX else f.w / 2
        val cy = if (d != null && d.across) d.midY else f.h / 2
        val c = crease(f)
        return GlassStage(f.w, f.h, min(f.w, f.h) / 1000, cx, cy, crease = c, creaseK = if (c == null) 0.0 else 1.0, hinged = f.posture != Posture.FLAT)
    }
}

/**
 * How far words and things a finger aims at stand off the crease, 0 (where they stand fully open) to 1 (clear of it),
 * eased over MS whenever the crease comes or goes, and from wherever they stand if it turns again midway. The crease's
 * region is kept while they ease back, and belongs to one screen: a share eased on another screen's size shows nothing.
 */
class CreaseEase {
    var region: Region? = null; private set
    private var sw = 0.0; private var sh = 0.0
    private var on = false
    private var from = 0.0
    private var at = Long.MIN_VALUE / 2

    /** The crease as the phone reports it now (FoldLayout.crease), on a screen w by h. */
    fun update(crease: Region?, w: Double, h: Double, now: Long) {
        if (crease != null) {
            if (sw != w || sh != h) { from = 0.0; on = false; at = now }   // a new screen starts from nothing
            region = crease; sw = w; sh = h
        }
        val want = crease != null
        if (want != on) { from = k(now); on = want; at = now }
    }

    /** The share at now, smoothstepped; at once with calm (animations removed). */
    fun k(now: Long, calm: Boolean = false): Double {
        val t = if (calm) 1.0 else max(0.0, min(1.0, (now - at).toDouble() / MS))
        val e = t * t * (3 - 2 * t)
        return from + ((if (on) 1.0 else 0.0) - from) * e
    }

    fun moving(now: Long): Boolean = now - at < MS

    /** The stage with the crease at the share it stands at now; no crease on another screen. */
    fun apply(st: GlassStage, now: Long, calm: Boolean = false): GlassStage {
        val r = region
        if (r == null || st.w != sw || st.h != sh) return st.copy(crease = null, creaseK = 0.0)
        val k = k(now, calm)
        return st.copy(crease = if (k > 0) r else null, creaseK = if (k > 0) k else 0.0)
    }

    companion object {
        /** How long the move takes (ms): calm but not slow. */
        const val MS = 450L
    }
}

/**
 * Where a screen's words and controls keep to while the crease is one: the side of a crease down the screen with more
 * room, the left on a tie, or the half above a crease across it (in the laptop pose, the half standing up). The whole
 * screen when there is no crease.
 */
object CreaseSide {
    fun place(w: Double, h: Double, crease: Region?): Region {
        val c = crease ?: return Region(0.0, 0.0, w, h)
        if (c.across) return Region(0.0, 0.0, w, max(0.0, c.y))
        return if (c.x >= w - c.maxX) Region(0.0, 0.0, max(0.0, c.x), h) else Region(c.maxX, 0.0, max(0.0, w - c.maxX), h)
    }
}

object Clear {
    /** The room a moved thing keeps from what it moved off (points; the app scales it to pixels). */
    const val PAD = 6.0

    /**
     * How far to move a box [x0, y0, x1, y1] ([dx, dy]) so it keeps `pad` clear of every region and stays on the
     * screen where it can. A region taller than wide that runs the screen's height (the crease) sends it sideways, to
     * the side its middle is on (the right on a tie, so a thing on the meridian goes one way every frame); one wider
     * than tall that runs the screen's width (the crease across) sends it up or down the same way (up on a tie: in
     * the laptop pose that's the half standing up); anything else sends it the shortest way that stays on the screen.
     */
    fun moved(b0: DoubleArray, keepOut: List<Region>, w: Double, h: Double, pad: Double = PAD): DoubleArray {
        var dx = 0.0; var dy = 0.0
        for (pass in 0 until 3) {
            var still = false
            for (r in keepOut) {
                val b = doubleArrayOf(b0[0] + dx, b0[1] + dy, b0[2] + dx, b0[3] + dy)
                if (!(b[2] > r.x - pad && b[0] < r.maxX + pad && b[3] > r.y - pad && b[1] < r.maxY + pad)) continue
                still = true
                val left = r.x - pad - b[2]; val right = r.maxX + pad - b[0]; val up = r.y - pad - b[3]; val down = r.maxY + pad - b[1]
                if (r.h >= h - 1 && r.h > r.w) { dx += if ((b[0] + b[2]) / 2 < r.midX - 0.5) left else right; continue }
                if (r.w >= w - 1 && r.w > r.h) { dy += if ((b[1] + b[3]) / 2 <= r.midY + 0.5) up else down; continue }
                var best = doubleArrayOf(right, 0.0); var bc = Double.POSITIVE_INFINITY
                for (c in listOf(doubleArrayOf(left, 0.0), doubleArrayOf(right, 0.0), doubleArrayOf(0.0, up), doubleArrayOf(0.0, down))) {
                    val n = doubleArrayOf(b[0] + c[0], b[1] + c[1], b[2] + c[0], b[3] + c[1])
                    val off = max(0.0, -n[0]) + max(0.0, -n[1]) + max(0.0, n[2] - w) + max(0.0, n[3] - h)
                    val cost = abs(c[0]) + abs(c[1]) + 1000 * off
                    if (cost < bc) { bc = cost; best = c }
                }
                dx += best[0]; dy += best[1]
            }
            if (!still) break
        }
        return doubleArrayOf(dx, dy)
    }

    /** A box moved off the crease by the share k (CreaseEase), so it moves there calmly; where it stood at k = 0. */
    fun off(b: DoubleArray, crease: Region?, k: Double, w: Double, h: Double, pad: Double = PAD): DoubleArray {
        if (crease == null || k <= 0) return b
        val d = moved(b, listOf(crease), w, h, pad); val q = min(1.0, k)
        return doubleArrayOf(b[0] + d[0] * q, b[1] + d[1] * q, b[2] + d[0] * q, b[3] + d[1] * q)
    }
}

/**
 * The sky widening out from the cover view as the phone opens. The inner screen takes over from the cover at some
 * angle; from there the glass starts at the cover's size and widens to the inner screen's as the hinge opens to OPEN,
 * eased between the hinge's readings: between two of them the angle runs on at the speed the last two gave, never past
 * one STEP, and what's drawn follows it closely (TAU), never faster than the whole widening in MIN_S. Once the hinge
 * stops (no reading for STALE), the widening finishes wherever the hinge stands; once it has landed, the inner screen
 * keeps the whole sky until the cover takes over again. With no angle at all it widens over time alone.
 */
class Unfold {
    private var coverW = 0.0; private var coverH = 0.0; private var cover = false
    private var inner: FoldShape? = null
    private var from = 0.0                 // the angle the inner screen took over at
    private var a: Double? = null; private var at = 0L; private var speed = 0.0
    private var p = 1.0; private var last = 0L
    var widening = false; private set
    /** How far the sky stood widened at the last frame, 0 to 1; 1 when not widening. */
    val drawn: Double get() = if (widening) p else 1.0

    /** A new shape from the phone. A cover-sized screen (closed) remembers its size; the first open shape after it
     *  starts the widening from it. Starting open, or a phone with no hinge, draws the whole screen at once. */
    fun shape(f: FoldShape, now: Long) {
        when (f.posture) {
            Posture.CLOSED -> { coverW = f.w; coverH = f.h; cover = true; inner = null; widening = false; p = 1.0; a = null }
            Posture.FLAT -> { inner = null; widening = false; p = 1.0; a = null }
            Posture.PARTLY_OPEN, Posture.FULLY_OPEN -> {
                val was = inner
                inner = f
                if (was == null && cover && (coverW != f.w || coverH != f.h)) {
                    widening = true; p = 0.0; last = now
                    from = min(f.angle ?: 0.0, OPEN - STEP)
                    a = f.angle; at = now; speed = 0.0
                }
                if (f.angle != null) reading(f.angle, now)
            }
        }
    }

    /** A hinge reading in degrees. */
    fun reading(deg: Double, now: Long) {
        val a0 = a
        speed = if (a0 != null && now > at && now - at < STALE) (deg - a0) / ((now - at) / 1000.0) else 0.0
        a = deg; at = now
    }

    /** The angle at now: the last reading, run on at its speed for at most one step. */
    fun angle(now: Long): Double? {
        val a0 = a ?: return null
        if (now - at >= STALE || speed == 0.0) return a0
        return a0 + max(-STEP, min(STEP, speed * ((now - at) / 1000.0)))
    }

    /** How far the widening is to go at now, 0 to 1; all the way once the hinge has stopped, so a phone held still
     *  part way open still gets the whole inner screen. */
    internal fun target(now: Long): Double {
        val g = angle(now)
        if (g == null || now - at >= STALE) return 1.0
        return max(0.0, min(1.0, (g - from) / max(1.0, OPEN - from)))
    }

    /** How far the sky has widened at now, 0 (the cover's) to 1 (the inner screen's); advances with each frame. */
    fun progress(now: Long, calm: Boolean = false): Double {
        if (!widening) return 1.0
        val goal = target(now)
        if (calm) p = goal else {
            val dt = max(0.0, (now - last) / 1000.0)
            var step = (goal - p) * (1 - exp(-dt / TAU))
            val cap = dt / MIN_S
            step = max(-cap, min(cap, step))
            p += step
            if (abs(goal - p) < 0.005) p = goal
        }
        last = now
        if (p >= 1 && goal >= 1) { widening = false; p = 1.0 }
        return p
    }

    /** The stage at now: the inner screen's, its glass and window starting at the cover's size and middle and
     *  widening to the whole screen (smoothstepped, so it starts and lands softly). Null with no inner screen. */
    fun stage(now: Long, calm: Boolean = false): GlassStage? {
        val f = inner ?: return null
        val st = FoldLayout.stage(f)
        val q = progress(now, calm)
        if (q >= 1 || !cover) return st
        val e = q * q * (3 - 2 * q)
        val s0 = min(coverW, coverH) / 1000
        val win0 = Region(st.cx - coverW / 2, st.cy - coverH / 2, coverW, coverH); val win1 = Region(0.0, 0.0, f.w, f.h)
        return st.copy(s = s0 + (st.s - s0) * e, window = win0.lerp(win1, e))
    }

    companion object {
        /** Degrees between the hinge's readings the easing was made for. */
        const val STEP = 7.0
        /** The widening is done by this angle. */
        const val OPEN = 120.0
        /** What's drawn follows the eased angle this closely (seconds). */
        const val TAU = 0.06
        /** The whole widening never takes less than this, however few readings come (seconds). */
        const val MIN_S = 0.45
        /** A reading older than this says the hinge has stopped (milliseconds). */
        const val STALE = 250L
    }
}
