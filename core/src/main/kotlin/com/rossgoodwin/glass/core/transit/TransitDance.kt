package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import kotlin.math.max
import kotlin.math.min

/*
 * The display moving to the radio. The app hands the picture the radio's four figures (the low band up to the high,
 * each 0 to 1) in `Picture.Options.levels`; with none the picture is exactly the one drawn without a radio. From
 * TransitDance.swift.
 *
 * Three things move, and no figure does: a number that slid or blurred would be an instrument misread.
 *   the heading tape   its ticks grow by up to 4 points with the third figure (the mids). The figures under them stay.
 *   the nose           a ring round the flight-path marker, wider and firmer with the first figure (the bass), gone
 *                      in silence. The marker itself stays as it is.
 *   over the clocks    four bars, one a figure, 12 points at their most: the radio's level meter. Each keeps a stub
 *                      in silence, so the meter reads as there and quiet.
 * What is heard moves no body, no star and no reading.
 */
internal object Dance {
    const val tick = 4.0          // the most a tick grows, points
    const val bar = 12.0          // a bar at its most, points
    const val wide = 3.0
    const val gap = 2.0

    /** A figure by its place, 0 to 1 whatever was handed in. */
    fun level(levels: List<Double>?, i: Int): Double {
        if (levels == null || i >= levels.size || !levels[i].isFinite()) return 0.0
        return max(0.0, min(1.0, levels[i]))
    }

    /** How much longer the heading tape's ticks are drawn. */
    fun ticks(levels: List<Double>?): Double = tick * level(levels, 2)

    /** The ring round the flight-path marker. Returns the room it may take. */
    fun ring(g: Pict, levels: List<Double>, cx: Double, cy: Double, look: Look, halo: RGBA?): Box {
        val b = level(levels, 0)
        if (b > 0.02) Picture.rule(g, GPath.circle(cx, cy, 10 + 6 * b), Pen(1.0, look.cur.at(0.12 + 0.5 * b)), halo)
        return Box(cx - 17, cy - 17, cx + 17, cy + 17)
    }

    /** The four bars, their feet on `y`, from `x` rightward. Returns the room they take. */
    fun meter(g: Pict, levels: List<Double>, x: Double, y: Double, look: Look, halo: RGBA?): Box {
        val bars = GPath()
        for (i in 0 until 4) {
            val x0 = x + i.toDouble() * (wide + gap); val top = y - 1 - (bar - 1) * level(levels, i)
            bars.move(x0, y); bars.line(x0 + wide, y); bars.line(x0 + wide, top); bars.line(x0, top); bars.close()
        }
        if (halo != null) g.stroke(bars, Pen(2.2, halo.at(halo.a * 0.75), join = Join.ROUND))
        g.fill(bars, look.cur.at(0.6))
        return Box(x - 3, y - bar - 3, x + 4 * wide + 3 * gap + 3, y + 2)
    }
}
