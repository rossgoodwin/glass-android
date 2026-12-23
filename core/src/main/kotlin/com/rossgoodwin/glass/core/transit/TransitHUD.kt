package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Words
import com.rossgoodwin.glass.core.draw.letters
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * The head-up display: an aircraft's, read against space. All of it in the glass's one line color, thin, with the
 * glass's faces (the mono face for words and small figures, the figure face for the two large ones). From
 * TransitHUD.swift.
 *
 *   along the top     the heading, as ecliptic longitude: a tape that slides, the figure in a box at its middle;
 *   in the middle     the flight-path marker at the nose, and the pitch ladder: the ecliptic is the horizon, a rung
 *                     every ten degrees, dashed below it, the whole rolled by the bank. The ladder is drawn where
 *                     the sky's own ecliptic is seen, so at speed its rungs crowd toward the nose with the stars;
 *   left              the speed as a part of light's, and in km a second under it;
 *   right             the height over the nearest body's surface, and that body's name;
 *   bottom left       both clocks, the Solar System's (UTC) and the craft's own, and how far the craft's is behind;
 *   bottom right      the leg being flown: where to, and how long is left;
 *   by each body      its name, how far, and how old its light is; a box round the leg's body;
 *   under the nose    the warning, when a body lies dead ahead within the look ahead.
 *
 * Every word comes from Legends. Names keep clear of the fixed readouts and of each other: each tries beside, the
 * other side, under and over its body, and is left out if nowhere is free.
 */

/** A piece of the screen something has taken. */
internal data class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double)

/** The most moons and asteroids named at once, besides the leg's own and any large enough to show a disc. */
internal const val smallNames = 4
/** The mono face's advance, as a share of its size. */
internal const val monoAdvance = 0.6
internal const val hudSpacing = 0.04

/** A line of the display's text, over a soft edge of the ground's color so it reads against a bright body. */
internal fun Picture.put(g: Pict, t: Words, halo: RGBA?) {
    if (halo != null) g.text(t.copy(fill = null, stroke = Pen(2.4, halo)))
    g.text(t)
}

/** A line of the display's strokes, the same way. */
internal fun Picture.rule(g: Pict, p: GPath, pen: Pen, halo: RGBA?) {
    if (halo != null) g.stroke(p, Pen(pen.w + 2.2, halo.at(halo.a * 0.75), cap = Cap.ROUND, join = Join.ROUND))
    g.stroke(p, pen)
}

internal fun Picture.width(s: String, size: Double): Double = s.letters().toDouble() * (monoAdvance + hudSpacing) * size
internal fun Picture.meets(a: Box, b: Box): Boolean = a.x0 < b.x1 && b.x0 < a.x1 && a.y0 < b.y1 && b.y0 < a.y1

private class HudWarned(val s: String, val ww: Double, val yy: Double)
private class Seat(val x: Double, val y: Double, val align: Align)
private val corners = listOf(q(-1.0, -1.0), q(1, -1), q(1, 1), q(-1, 1))

internal fun Picture.hud(g: Pict, flight: Flight, view: View, sights: List<Sight>, sky: TransitSky, legends: Legends, options: Picture.Options) {
    val look = options.look; val craft = flight.craft
    val ink = look.cur.at(0.82); val soft = look.cur.at(0.55); val faint = look.cur.at(0.34)
    val line = Pen(1.0, look.cur.at(0.6), cap = Cap.ROUND, join = Join.ROUND)
    val w = view.w; val h = view.h; val cx = view.cx; val cy = view.cy
    val L = options.left + 14; val R = w - options.right - 14; val T = options.top + 10; val B = h - options.bottom - 10
    val halo: RGBA? = if (options.halo) look.ground.at(0.72) else null
    fun words(s: String, x: Double, y: Double, size: Double, align: Align = Align.LEFT, c: RGBA? = null) {
        put(g, Words(s, x, y, Face.MONO, size, hudSpacing, align, c ?: ink), halo)
    }
    val taken = ArrayList<Box>()
    val att = craft.attitude

    // ---- the heading tape
    val per = view.focal * tan(Math.PI / 180)                  // points to a degree, as at the screen's middle
    val half = min(150.0, (R - L) / 2 - 4)
    val ticks = GPath()
    val lift = Dance.ticks(options.levels)                     // the radio's mids, 0 with none (TransitDance.kt)
    val first = ceil((att.heading - half / per) / 5).toInt(); val last = floor((att.heading + half / per) / 5).toInt()
    if (first <= last) {
        for (k in first..last) {
            val x = cx + ((k * 5).toDouble() - att.heading) * per; val major = k % 2 == 0
            ticks.move(x, T); ticks.line(x, T + (if (major) 6 else 3) + lift)
            if (major && abs(x - cx) > 31) words(Figures.heading((k * 5).toDouble()), x, T + 17, 8.5, Align.CENTER, soft)
        }
    }
    rule(g, ticks, line, halo)
    rule(g, GPath.rect(cx - 17, T + 7, cx + 17, T + 22), line, halo)
    words(Figures.heading(att.heading), cx, T + 18.5, 11.0, Align.CENTER)
    taken.add(Box(cx - half - 10, T - 2, cx + half + 10, T + 24))

    // ---- the fixed readouts
    // the speed
    put(g, Words(Figures.partOfLight(craft.speed) + " " + legends.c, L, cy + 9, Face.FIGURE, 27.0, align = Align.LEFT, fill = ink), halo)
    words(Figures.grouped(roundAway(craft.speed).toInt()) + " " + legends.kmPerSecond, L, cy + 24, 9.0, Align.LEFT, soft)
    taken.add(Box(L - 4, cy - 18, L + 84, cy + 30))
    // the height over the nearest surface
    val near = flight.nearestBody(sky)
    val range = Figures.range(near.height, legends)
    val short = range.unit.letters() <= 3
    put(g, Words(if (short) range.figure + " " + range.unit else range.figure, R, cy + 9, Face.FIGURE, 27.0, align = Align.RIGHT, fill = ink), halo)
    var y = cy + 24
    if (!short) { words(range.unit, R, y, 9.0, Align.RIGHT, soft); y += 13 }
    words(legends.name(near.body), R, y, 9.0, Align.RIGHT, soft)
    taken.add(Box(R - 84, cy - 18, R + 4, y + 6))

    // the clocks
    val column = L + 38
    val rows = arrayListOf(legends.system to Figures.clock(craft.t), legends.own to Figures.elapsed(craft.own, legends))
    options.began?.let { began -> rows.add("" to Figures.span(craft.t - began - craft.own, legends) + " " + legends.behind) }
    for ((i, row) in rows.withIndex()) {
        val yy = B - (rows.size - 1 - i).toDouble() * 13
        words(row.first, L, yy, 9.0, Align.LEFT, soft); words(row.second, column, yy, 9.0, Align.LEFT, if (i < 2) ink else soft)
    }
    taken.add(Box(L - 4, B - rows.size.toDouble() * 13, column + 150, B + 4))
    // the radio's level meter, over the clocks
    options.levels?.let { levels -> taken.add(Dance.meter(g, levels, L, B - rows.size.toDouble() * 13 - 5, look, halo)) }

    // the leg
    var target: Body? = null
    var leg: Pair<String, Double>? = null
    val cruise = Transit.topSpeed * flight.plan.cruise
    val current = flight.current
    if (!flight.crashed && current != null) {
        when (current) {
            is Leg.To -> {
                target = current.body
                leg = legends.name(current.body) to Figures.toGo(flight.togo(sky) ?: 0.0, cruise, true)
            }
            is Leg.Past -> {
                val o = current.body
                target = o
                val km = (Transit.place(o, craft.t, sky) - craft.at).length - o.radius - current.miss
                leg = legends.name(o) to Figures.toGo(km, cruise, false)
            }
            is Leg.Steer -> leg = Figures.heading(current.lon) to max(0.0, current.seconds - (craft.t - flight.legBegan))
        }
    }
    if (leg != null) {
        val a = leg.first; val b = Figures.span(leg.second, legends) + " " + legends.toGo
        words(a, R, B - 13, 9.0, Align.RIGHT); words(b, R, B, 9.0, Align.RIGHT, soft)
        taken.add(Box(R - max(width(a, 9.0), width(b, 9.0)) - 4, B - 26, R + 4, B + 4))
    }

    // ---- the warning
    // its place is kept now; it is drawn last, over everything
    var warning: HudWarned? = null
    val hit = Transit.ahead(flight, options.warn, sky)
    if (hit != null && !flight.crashed) {
        val s = legends.name(hit.body) + " " + legends.ahead + "  " + Figures.span(hit.seconds, legends)
        val ww = width(s, 11.0) / 2 + 9; val yy = cy + min(h * 0.16, 96.0)
        warning = HudWarned(s, ww, yy)
        taken.add(Box(cx - ww - 3, yy - 18, cx + ww + 3, yy + 10))
    }

    // ---- the pitch ladder
    val fixed = ArrayList(taken)
    taken += ladder(g, view, att.heading, T + 40, B - 50, line, soft, halo)

    // ---- the flight-path marker
    val mark = GPath.circle(cx, cy, 4.5)
    mark.move(cx - 4.5, cy); mark.line(cx - 14, cy); mark.move(cx + 4.5, cy); mark.line(cx + 14, cy)
    mark.move(cx, cy - 4.5); mark.line(cx, cy - 9.5)
    rule(g, mark, Pen(1.2, look.cur.at(0.9), cap = Cap.ROUND), halo)
    taken.add(Box(cx - 16, cy - 11, cx + 16, cy + 7))
    // the radio's ring round it, to the bass
    options.levels?.let { levels -> taken.add(Dance.ring(g, levels, cx, cy, look, halo)) }

    // ---- the bodies' names, the leg's body first, then the nearest
    val reach = min(w, h)
    // a body that fills the window needs no name beside it (the height's readout names it), and one behind a fixed
    // readout gets none; neither does one whose middle is behind a nearer body's disc, which would put its name on
    // the body hiding it
    val inView = sights.filter { s ->
        s.front && view.shows(s.x, s.y, -4.0) && s.radius <= reach * 0.4 &&
            !fixed.any { meets(it, Box(s.x - 6, s.y - 6, s.x + 6, s.y + 6)) } &&
            !View.hidden(s, sights)
    }.sortedBy { if (it.body == target) -1.0 else it.km }
    // the discs large enough to read as bodies, each as the square inside it
    val discs: List<Pair<Body, Box>> = sights.filter { it.front && it.radius >= 6 }.map {
        val k = it.radius * 0.72
        it.body to Box(it.x - k, it.y - k, it.x + k, it.y + k)
    }
    // the moons and the asteroids are many: the leg's body, any showing a disc, and the nearest few are named
    var small = 0
    val order = inView.filter { s ->
        if (s.body.orb != null || s.body == target || s.radius >= 2.5) true
        else { small += 1; small <= smallNames }
    }
    // a ring round each body too small to find, all down before any name so no name covers one
    for (s in order) {
        if (!(s.radius < 2.5)) continue
        rule(g, GPath.circle(s.x, s.y, 5.5), Pen(0.8, faint), halo)
        taken.add(Box(s.x - 6.5, s.y - 6.5, s.x + 6.5, s.y + 6.5))
    }
    for (s in order) {
        val ringed = Transit.face(s.body).rings.isNotEmpty() && s.radius > 2
        val r = s.drawn * (if (ringed) 2.4 else 1.0)
        val gap = max(r, if (s.radius < 2.5) 5.5 else 0.0) + 6
        if (s.body == target) {
            val b = gap + 3; val k = min(7.0, b * 0.5)
            val box = GPath()
            for (c in corners) {
                val sx = c[0]; val sy = c[1]
                box.move(s.x + sx * b, s.y + sy * (b - k)); box.line(s.x + sx * b, s.y + sy * b); box.line(s.x + sx * (b - k), s.y + sy * b)
            }
            rule(g, box, Pen(1.1, look.cur.at(0.85), cap = Cap.ROUND, join = Join.ROUND), halo)
        }
        val name = legends.name(s.body)
        val lines = listOf(name, Figures.rangeLine(s.km, legends), Figures.span(s.age, legends) + " " + legends.ago)
        val pad = gap + (if (s.body == target) 5 else 0)
        var placed = false
        // a small body that is not the leg's and shows no disc gets its name alone
        val full = s.body.orb != null || s.body == target || s.radius >= 2.5
        for (count in (if (full) listOf(3, 1) else listOf(1))) {
            if (placed) continue
            val ww = (0 until count).maxOfOrNull { width(lines[it], if (it == 0) 9.5 else 8.5) } ?: 0.0; val hh = count.toDouble() * 11.5
            // beside, the other side, under, over
            val seats = listOf(
                Seat(s.x + pad, s.y - hh / 2 + 8, Align.LEFT), Seat(s.x - pad, s.y - hh / 2 + 8, Align.RIGHT),
                Seat(s.x, s.y + pad + 9, Align.CENTER), Seat(s.x, s.y - pad - hh + 8, Align.CENTER),
            )
            for (seat in seats) {
                val x0 = if (seat.align == Align.LEFT) seat.x else if (seat.align == Align.RIGHT) seat.x - ww else seat.x - ww / 2
                val box = Box(x0 - 3, seat.y - 10, x0 + ww + 3, seat.y + hh - 8)
                if (box.x0 < L - 6 || box.x1 > R + 6 || box.y0 < T || box.y1 > B) continue
                // its own ring is the one thing taken that it may sit beside
                if (taken.any { meets(it, box) }) continue
                // and never across another body's disc: a moon's name is not written on its planet
                if (discs.any { it.first != s.body && meets(it.second, box) }) continue
                for (i in 0 until count) words(lines[i], seat.x, seat.y + i.toDouble() * 11.5, if (i == 0) 9.5 else 8.5, seat.align, if (i == 0) ink else soft)
                taken.add(box); placed = true
                break
            }
        }
    }

    // the leg's body out of the window: a mark at the edge of the middle, the way to turn
    if (target != null) {
        val s = sights.firstOrNull { it.body == target }
        if (s != null && !(s.front && view.shows(s.x, s.y))) {
            val q = view.window(s.place - craft.at)
            val l = sqrt(q.x * q.x + q.y * q.y)
            if (l > 1e-9) {
                val ux = q.x / l; val uy = -q.y / l; val rr = reach * 0.24
                val px = cx + ux * rr; val py = cy + uy * rr
                rule(g, GPath.poly(listOf(doubleArrayOf(px - uy * 5 - ux * 6, py + ux * 5 - uy * 6), doubleArrayOf(px, py), doubleArrayOf(px + uy * 5 - ux * 6, py - ux * 5 - uy * 6))),
                    Pen(1.2, look.cur.at(0.85), cap = Cap.ROUND, join = Join.ROUND), halo)
            }
        }
    }

    if (warning != null) {
        val ww = warning.ww; val yy = warning.yy
        g.fill(GPath.rect(cx - ww, yy - 15, cx + ww, yy + 7), look.ground.at(0.86))
        g.stroke(GPath.rect(cx - ww, yy - 15, cx + ww, yy + 7), Pen(1.2, look.cur.at(0.95), join = Join.ROUND))
        words(warning.s, cx, yy, 11.0, Align.CENTER, look.cur.at(1.0))
    }
}

/**
 * The pitch ladder: the horizon and a rung every ten degrees of ecliptic latitude at the craft's heading, each drawn
 * between where its two ends are seen, so the bank rolls it and the craft's speed draws it in. Returns the room its
 * rungs and figures take, for the names to keep clear of.
 */
internal fun Picture.ladder(g: Pict, view: View, heading: Double, top: Double, bottom: Double, line: Pen, soft: RGBA, halo: RGBA?): List<Box> {
    val room = ArrayList<Box>()
    val cx = view.cx
    // how far the horizon runs either side, degrees: short of the readouts at the screen's sides
    val span = max(8.0, min(30.0, (view.w / 2 - 96) / (view.focal * tan(Math.PI / 180))))
    val solid = GPath(); val dashed = GPath()
    for (k in -8..8) {
        val lat = k.toDouble() * 10; val widen = 1 / max(0.17, cos(lat * Math.PI / 180))
        val mid = view.spot(V.heading(heading, lat))
        if (!(mid.front && mid.y > top && mid.y < bottom && abs(mid.x - cx) < view.w * 0.3)) continue
        val reach = if (k == 0) span else 5.0; val gap = 2.8
        for (side in doubleArrayOf(-1.0, 1.0)) {
            val a = view.spot(V.heading(heading + side * gap * widen, lat))
            val b = view.spot(V.heading(heading + side * reach * widen, lat))
            if (!(a.front && b.front)) continue
            if (k < 0) { dashed.move(a.x, a.y); dashed.line(b.x, b.y) } else { solid.move(a.x, a.y); solid.line(b.x, b.y) }
            // the room it takes, a piece at a time so a rolled horizon doesn't claim the whole corner it crosses
            val pieces = if (k == 0) 6 else 1
            for (i in 0 until pieces) {
                val f0 = i.toDouble() / pieces.toDouble(); val f1 = (i + 1).toDouble() / pieces.toDouble()
                val x0 = a.x + (b.x - a.x) * f0; val x1 = a.x + (b.x - a.x) * f1; val y0 = a.y + (b.y - a.y) * f0; val y1 = a.y + (b.y - a.y) * f1
                room.add(Box(min(x0, x1) - 1, min(y0, y1) - 2, max(x0, x1) + 1, max(y0, y1) + 2))
            }
            if (k != 0) {
                // the rung's figure, just past its end, along the rung
                val dx = b.x - a.x; val dy = b.y - a.y; val l = max(1e-9, sqrt(dx * dx + dy * dy))
                val x = b.x + dx / l * 10; val y = b.y + dy / l * 10 + 3
                put(g, Words((abs(k) * 10).toString(), x, y, Face.MONO, 8.0, hudSpacing, Align.CENTER, soft), halo)
                room.add(Box(x - 7, y - 8, x + 7, y + 2))
            }
        }
    }
    rule(g, solid, line, halo)
    rule(g, dashed, Pen(line.w, line.color, dash = listOf(4.0, 4.0), cap = Cap.BUTT), halo)
    return room
}
