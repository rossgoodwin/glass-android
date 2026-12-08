package com.rossgoodwin.glass.core.apple

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * The apple's shapes, as figures: the fruit, the core, the six bites, and what a point of its box shows at each stage.
 * Ported from Glass for iOS (GlassCore's ApplePicture), shape for shape. The app's ApplePicture paints these on a
 * canvas; nothing here draws.
 *
 *   - A lopsided fruit with a stem, and a small leaf growing from the stem, leaning left, with a vein. The leaf stays
 *     on through the core.
 *   - Six bites (Apple.bites), eating the left side first from the lower left, then most of the right. Each bite is a
 *     round scoop with three teeth, seen a little from the side: its near rim cuts the skin, its far rim (the near rim
 *     moved 13 units outward) cuts the outline, and the flesh shows between. The core is never bitten: where a far rim
 *     crosses it, the core's own edge is the outline.
 *   - Each stage lies inside the one before, so each is smaller; the core, a waisted strip shorter than the fruit with
 *     its two seeds, is the smallest of all.
 *
 * Its figures are in a 200-unit box, y down.
 */
object AppleShape {
    /** One step of a path in the box. */
    sealed class El {
        data class Move(val x: Double, val y: Double) : El()
        data class Line(val x: Double, val y: Double) : El()
        data class Curve(val c1x: Double, val c1y: Double, val c2x: Double, val c2y: Double, val x: Double, val y: Double) : El()
        /** A whole circle, a subpath of its own, clockwise on a y-down screen. */
        data class Circle(val cx: Double, val cy: Double, val r: Double) : El()
        data object Close : El()
    }

    /** A quadratic as the cubic it is. */
    fun quad(x0: Double, y0: Double, cx: Double, cy: Double, x1: Double, y1: Double): El.Curve =
        El.Curve(x0 + 2.0 / 3 * (cx - x0), y0 + 2.0 / 3 * (cy - y0), x1 + 2.0 / 3 * (cx - x1), y1 + 2.0 / 3 * (cy - y1), x1, y1)

    /** The fruit: lopsided, wider on the right, the stem's hollow left of the middle. */
    val body: List<El> = listOf(
        El.Move(96.0, 52.0),
        El.Curve(78.0, 30.0, 34.0, 34.0, 22.0, 88.0),
        El.Curve(10.0, 138.0, 48.0, 180.0, 82.0, 181.0),
        El.Curve(92.0, 182.0, 98.0, 175.0, 108.0, 177.0),
        El.Curve(150.0, 188.0, 186.0, 148.0, 183.0, 104.0),
        El.Curve(180.0, 42.0, 126.0, 30.0, 96.0, 52.0),
        El.Close,
    )

    /** The core: a waisted strip of the fruit, shorter than any stage before it. */
    val core: List<El> = listOf(
        El.Move(72.0, 60.0),
        quad(72.0, 60.0, 84.0, 52.0, 96.0, 60.0),
        quad(96.0, 60.0, 112.0, 51.0, 126.0, 60.0),
        El.Curve(104.0, 92.0, 106.0, 132.0, 124.0, 160.0),
        quad(124.0, 160.0, 110.0, 168.0, 96.0, 162.0),
        quad(96.0, 162.0, 84.0, 168.0, 74.0, 159.0),
        El.Curve(93.0, 130.0, 91.0, 90.0, 72.0, 60.0),
        El.Close,
    )

    /** The core's skin stands above CAP_TOP and below CAP_FOOT; its flesh shows between. */
    const val CAP_TOP = 74.0
    const val CAP_FOOT = 150.0

    /** A bite: its near rim's middle and radius, and which way the scoop opens (-1 to the left). */
    class Bite(val x: Double, val y: Double, val r: Double, val out: Double)
    /** Each bite in the order taken. */
    val bites: List<Bite> = listOf(
        Bite(36.0, 152.0, 40.0, -1.0), Bite(34.0, 106.0, 44.0, -1.0), Bite(164.0, 156.0, 42.0, 1.0),
        Bite(34.0, 60.0, 43.0, -1.0), Bite(166.0, 112.0, 45.0, 1.0), Bite(166.0, 66.0, 46.0, 1.0),
    )
    /** How far the far rim stands out from the near one. */
    const val FAR = 13.0
    const val TOOTH = 13.0

    /** A bite's circles: the scoop, and three teeth biting a little deeper on its inward side. shift moves it outward
     *  (0 the near rim, FAR the far); shrink takes from every radius. */
    fun scoop(i: Int, shift: Double, shrink: Double = 0.0, teeth: Boolean = true): List<El.Circle> {
        val b = bites[i]; val x = b.x + b.out * shift
        val c = ArrayList<El.Circle>(4)
        c.add(El.Circle(x, b.y, b.r - shrink))
        if (teeth) for (t in doubleArrayOf(-0.62, 0.0, 0.62)) {
            val a = if (b.out < 0) t else PI - t
            c.add(El.Circle(x + cos(a) * (b.r - 5), b.y + sin(a) * (b.r - 5), TOOTH - shrink))
        }
        return c
    }

    /** The first n bites' circles as one path: every circle turns the same way, so it fills as their union. */
    fun bitten(n: Int, shift: Double, shrink: Double = 0.0): List<El> {
        val p = ArrayList<El>()
        for (i in 0 until n) for (c in scoop(i, shift, shrink)) if (c.r > 0) p.add(c)
        return p
    }

    // ---------------------------------------------------------------- the regions, as sets (for the checks)
    /** Whether a point of the box lies inside a path, read by winding (nonzero) on the path flattened. */
    fun inside(p: List<El>, x: Double, y: Double): Boolean {
        var w = 0; var sx = 0.0; var sy = 0.0; var open = false; var ax = 0.0; var ay = 0.0
        fun edge(x0: Double, y0: Double, x1: Double, y1: Double) {
            if (y0 <= y) { if (y1 > y && (x1 - x0) * (y - y0) - (x - x0) * (y1 - y0) > 0) w += 1 }
            else if (y1 <= y && (x1 - x0) * (y - y0) - (x - x0) * (y1 - y0) < 0) w -= 1
        }
        fun shut() { if (open) edge(ax, ay, sx, sy); open = false }
        for (e in p) when (e) {
            is El.Move -> { shut(); sx = e.x; sy = e.y; open = true; ax = e.x; ay = e.y }
            is El.Line -> { edge(ax, ay, e.x, e.y); ax = e.x; ay = e.y }
            is El.Curve -> {
                val x0 = ax; val y0 = ay
                for (k in 1..24) {
                    val t = k / 24.0; val u = 1 - t
                    val qx = u * u * u * x0 + 3 * u * u * t * e.c1x + 3 * u * t * t * e.c2x + t * t * t * e.x
                    val qy = u * u * u * y0 + 3 * u * u * t * e.c1y + 3 * u * t * t * e.c2y + t * t * t * e.y
                    edge(ax, ay, qx, qy); ax = qx; ay = qy
                }
            }
            is El.Circle -> { shut(); if ((x - e.cx) * (x - e.cx) + (y - e.cy) * (y - e.cy) < e.r * e.r) w += 1 }
            El.Close -> shut()
        }
        shut()
        return w != 0
    }

    /** What a point of the box shows at a stage: nothing, skin or flesh. */
    enum class Shows { NONE, SKIN, FLESH }

    /** What a point of the box shows at stage n (0 whole to Apple.bites, the core). The drawing paints these regions;
     *  a test checks each stage against the one before. */
    fun shows(n: Int, x: Double, y: Double): Shows {
        if (n >= bites.size) {
            if (!inside(core, x, y)) return Shows.NONE
            return if (y < CAP_TOP || y > CAP_FOOT) Shows.SKIN else Shows.FLESH
        }
        val inCore = inside(core, x, y); val inBody = inside(body, x, y)
        if (n <= 0) return if (inBody) Shows.SKIN else Shows.NONE
        val near = inside(bitten(n, 0.0), x, y); val far = inside(bitten(n, FAR), x, y)
        if (!((inBody && !far) || inCore)) return Shows.NONE
        return if (near) Shows.FLESH else Shows.SKIN
    }

    // ---------------------------------------------------------------- where it stands
    /** The fruit (stem and leaf left out) is this many of the box's units tall: `size` on the glass is this tall. */
    const val TALL = 170.0

    /** The quarter turn, in degrees, that stands the box's up along `up` (a unit vector on the screen, y down). */
    fun turn(upX: Double, upY: Double): Double = atan2(upX, -upY) * 180 / PI

    /** How strongly the rune shows through the fruit at stage n: FIRST while it's whole, a little more each bite, up
     *  to LAST at the fifth. Where the fruit is gone it shows whole. */
    const val FIRST = 0.6
    const val LAST = 0.85
    fun through(n: Int): Double = FIRST + (LAST - FIRST) * maxOf(0, minOf(bites.size - 1, n)) / (bites.size - 1)

    /** The clearing the apple keeps round it on the glass, as the rune's own for a rune its size. */
    fun clearing(size: Double): Double = size * 0.95 + 2
}
