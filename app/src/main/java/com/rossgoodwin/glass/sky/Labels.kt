package com.rossgoodwin.glass.sky

import kotlin.math.max
import kotlin.math.min

/*
 * The names on the sphere, ported from the page's ui.js (fitLabels, labStep, the label fade rules). Every body goes
 * by its glyph (the author, 2026-11-22), set a little way off and joined to its small sphere by a straight line. A glyph
 * has sixteen places round its body (eight near, eight further out), above preferred; it moves only when staying put
 * would cover another glyph, a body, the compass letters, the clock or the rune at the middle, and the near ones choose
 * first. The glyphs show only after a touch, for seven seconds, then fade.
 *
 * The names hold still while they show (voice ruling FC 44): a search asked for while they show keeps every glyph where
 * it is and waits (due), and runs once they have faded. Since a glyph therefore only ever moves while hidden, it goes
 * straight to its place; the page's slide (labStep's easing) is only ever seen on a forced layout, and the native glass
 * has none (a new surface lays out while nothing shows).
 *
 * A touch on a body or its glyph shows its name in the glyph's own place for seven seconds (Scene.bodyName,
 * Picture.nameDraw). The search below goes by the glyphs alone, so no neighbour ever moves to make room for a name.
 */
class Mark(@JvmField val j: Int, @JvmField val id: Int = j, @JvmField val lead: Boolean = true) {   // j: the body (PL); id: its place in Labels.marks; lead: a line out to the glyph (the sphere's), or none (the ring's)
    @JvmField var X = 0.0; @JvmField var Y = 0.0      // the body on the glass
    @JvmField var r = 3.0                              // how far its drawing reaches
    @JvmField var w = 10.0; @JvmField var f = 19.0    // the glyph's width and size
    @JvmField var far = false
    @JvmField var depth = 0.0                         // toward the eye, in radii (the line to the glyph dashes behind)
    @JvmField var slot = 0
    @JvmField var ox = 0.0; @JvmField var oy = 0.0    // the glyph's baseline middle, from the body
    @JvmField var on = false                           // drawn at all (a body with no place has none)
    @JvmField var word: String? = null                 // a word in place of a glyph (the galaxy's two names): no body's name swaps in for it
}

class Labels {
    /**
     * The sphere's ten (0 to 9), then the traditional chart's ten marks on its ring (10 to 19, on only with that chart):
     * zrPlace's mark(j), which fitLabels places like the sphere's, by the glyph alone, in eight places with no line out.
     */
    @JvmField val marks = Array(Sky.PL.size * 2 + 3 + NG_N + 4) { if (it < Sky.PL.size) Mark(it) else if (it < Sky.PL.size * 2) Mark(it - Sky.PL.size, it, false) else Mark(0, it, false).apply { word = if (it == GC) "Galactic center" else if (it == NM) "Milky Way" else if (it == PN) "Galactic plane" else if (it == DW) "Dwarf galaxies" else if (it == SG) "Supergalactic plane" else if (it == HD) "CMB dipole" else if (it == AP) "Solar apex" else Galaxy.NGX[it - NG].name } }   // then the galaxy's three names (Galaxy; galSet in ui.js), words with no line out
    @JvmField var due = false
    @JvmField var placed = false
    private var fitH = 0.0; private var fitX = 0.0; private var fitY = 0.0; private var fitAt = 0L

    companion object {
        const val GC = 20              // the galaxy's two word marks: by the black hole's mark, and on the band
        const val NM = 21
        const val PN = 22              // and on the plane's disc
        const val NG = 23              // then the five nearest galaxies' names (Galaxy.NGX), each by its galaxy
        const val NG_N = 5
        const val DW = NG + NG_N       // the swarm's one label, by one of its marks (Galaxy.pickSwarm): a seat, not a body, so no house number gives way to it
        const val SG = DW + 1          // the supergalactic circle's name, at the highest of its seats (Galaxy.pickIg): a seat
        const val AP = DW + 3          // the solar apex, by its smaller marker: a seat, like the heading
        const val HD = DW + 2          // the Sun's heading, by its flight path marker: a seat too (the author, 2026-11-29), so no house number gives way to it either
        const val SHOW_MS = 7000L      // a touch shows them this long (showLabels)
        const val IN_MS = 800L         // .ws.labels .lab: 0.8s in
        const val OUT_MS = 2500L       // .ws .lab: 2.5s out
        private const val PAD = 3.0
        @JvmField val SX = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)

        /** The line from a body to its glyph: from the body's edge to the nearest point of the glyph, or null if too short. */
        @JvmStatic fun lead(m: Mark): FloatArray? {
            if (!m.lead) return null
            val x = m.ox; val y = m.oy
            val qx = max(x - m.w / 2 - 2, min(x + m.w / 2 + 2, 0.0)); val qy = max(y - m.f * 0.8 - 1, min(y + m.f * 0.15 + 2, 0.0))
            val l = kotlin.math.sqrt(qx * qx + qy * qy); val r0 = m.r + 2.5
            if (l - r0 <= 3) return null
            return floatArrayOf((qx / l * r0).toFloat(), (qy / l * r0).toFloat(), qx.toFloat(), qy.toFloat())
        }
    }

    /** cpsTurn's test: has the card turned or leaned far enough since the last search to look again? */
    fun moved(g: Glass, now: Long): Boolean {
        val B = g.big
        val m = kotlin.math.abs(Glass.diff(B.shown ?: 0.0, fitH)) > 10 || kotlin.math.abs(B.tx - fitX) > 0.17 || kotlin.math.abs(B.ty - fitY) > 0.17
        return m && now - fitAt > 1500
    }

    private fun at(m: Mark, k0: Int): DoubleArray {
        val g = m.r + (if (m.lead) 10.0 + (if (k0 > 7) 16 else 0) else 5.8); val d = g * 0.7; val k = k0 % 8
        val sx = SX[k]; val up = k == 0 || k == 4 || k == 5; val side = k == 2 || k == 3
        return doubleArrayOf(sx * ((if (k < 4) g else d) + m.w / 2), if (side) m.f * 0.35 else if (up) -(if (k != 0) d else g) else (if (k == 1) g else d) + m.f * 0.8)
    }
    private fun box(m: Mark, k: Int): DoubleArray { val o = at(m, k); return doubleArrayOf(m.X + o[0] - m.w / 2 - PAD, m.Y + o[1] - m.f * 0.8 - PAD, m.X + o[0] + m.w / 2 + PAD, m.Y + o[1] + m.f * 0.15 + PAD) }
    private fun over(a: DoubleArray, b: DoubleArray): Double { val w = min(a[2], b[2]) - max(a[0], b[0]); val h = min(a[3], b[3]) - max(a[1], b[1]); return if (w > 0 && h > 0) w * h else 0.0 }

    /**
     * fitLabels. fixed: what doesn't move, as boxes on the glass. showing: the glyphs are up, so each keeps its place and
     * the search waits (unless force). The marks' X, Y, r, w, f and far are set by the caller.
     */
    fun fit(fixed: List<DoubleArray>, g: Glass, showing: Boolean, force: Boolean, now: Long) {
        val hold = !force && showing
        if (hold) { due = true; if (placed) return }
        val B = g.big; fitH = B.shown ?: 0.0; fitX = B.tx; fitY = B.ty; fitAt = now
        val L = marks.filter { it.on }.sortedBy { if (it.far) 1 else 0 }   // the near names choose first
        fun cost(m: Mark, k: Int): Double {
            val b = box(m, k); var c = (if (k > 7) (k - 8) * 2 + 9 else k * 2).toDouble() - (if (k == m.slot) 5 else 0)
            c += 4 * (max(0.0, -b[0]) + max(0.0, -b[1]) + max(0.0, b[2] - 1000) + max(0.0, b[3] - 1000)) * m.f
            for (x in fixed) c += over(b, x)
            for (o in L) {
                if (o === m) continue
                c += 2 * over(b, doubleArrayOf(o.X - o.r - 2, o.Y - o.r - 2, o.X + o.r + 2, o.Y + o.r + 2))
                c += over(b, box(o, o.slot)) * (if (m.far == o.far) 1.0 else if (m.far) 2.0 else 0.5)   // a name on the far side gives way to one on the near side
            }
            return c
        }
        for (pass in 0 until 4) for (m in L) {
            var best = m.slot; var bc = cost(m, m.slot)
            for (k in 0 until (if (m.lead) 16 else 8)) { val c = cost(m, k); if (c < bc - 0.01) { bc = c; best = k } }
            m.slot = best
        }
        for (m in L) { val o = at(m, m.slot); m.ox = o[0]; m.oy = o[1] }
        placed = true; due = false
    }
}
