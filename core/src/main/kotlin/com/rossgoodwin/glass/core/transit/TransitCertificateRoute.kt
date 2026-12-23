package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import com.rossgoodwin.glass.core.draw.Words as Line

/*
 * The certificate's middle: the trip drawn on a plan of the Solar System, seen from the ecliptic's north at the
 * moment of arrival. The Sun, each planet's orbit, each body as a dot with its name, and the route as a heavier line
 * from where the origin stood at departure, through the bodies passed, to where the destination stood at arrival.
 * A moon is marked where its planet is, since at this scale the two are one dot, and an asteroid where it is. The
 * main belt is a faint band between its two edges wherever the scale leaves it room.
 * From TransitCertificateRoute.swift.
 *
 * Each orbit is drawn as a circle about the Sun through the planet's distance at arrival, which is not its true
 * ellipse; the sheet says so. The scale comes from the trip: the farthest body the trip touched sits near the edge,
 * an orbit under two points across its radius is left out, and the notes name what was left out and why.
 */

/**
 * What the route's plan shows for a trip, worked out apart from the drawing so that a test can read it. (The Swift
 * calls this Certificate.Plan; `Plan` here is the flight's.)
 */
class RoutePlan(trip: Trip, sky: TransitSky, radius: Double) {
    /** The main belt's inner and outer edges, points from the Sun. */
    data class Band(val inner: Double, val outer: Double)

    /** Points to the astronomical unit. */
    val scale: Double
    /** The planets whose orbits are drawn, those too small to draw, and those beyond the frame. */
    val drawn: List<Orb>
    val small: List<Orb>
    val beyond: List<Orb>
    /** The route's corners on the plan, in points from the Sun (x right, y down), and its length. */
    val route: List<DoubleArray>
    val length: Double
    /** The belt's edges when the frame reaches the belt and it is wide enough to draw. */
    val belt: Band?

    init {
        fun flat(v: V): DoubleArray = doubleArrayOf(v.x / Transit.au, -v.y / Transit.au)
        fun far(o: Orb): Double { val p = flat(sky.place(o, trip.arrived)); return sqrt(p[0] * p[0] + p[1] * p[1]) }
        val stops = ArrayList<DoubleArray>()
        trip.from?.let { stops.add(flat(place(it, trip.left, sky))) }
        for (o in trip.passed + listOf(trip.to)) stops.add(flat(place(o, trip.arrived, sky)))
        // Mercury's distance at the least, so a trip that never leaves the Sun's side still has a scale
        val reach = max(stops.maxOfOrNull { sqrt(it[0] * it[0] + it[1] * it[1]) } ?: 0.0, 0.3)
        val k = radius / reach
        scale = k
        val d = ArrayList<Orb>(); val s = ArrayList<Orb>(); val b = ArrayList<Orb>()
        for (o in planets) {
            val r = far(o) * k
            if (r < least) s.add(o) else if (r > radius * 1.001) b.add(o) else d.add(o)
        }
        drawn = d; small = s; beyond = b
        val e0 = Belt.inner / Transit.au * k; val e1 = Belt.outer / Transit.au * k
        // where the frame ends inside the belt, the band runs to the frame's edge
        belt = if (e0 >= least && e0 < radius * 0.95) Band(e0, min(e1, radius)) else null
        route = stops.map { doubleArrayOf(it[0] * k, it[1] * k) }
        var sum = 0.0
        for (i in 1 until route.size) {
            sum += sqrt((route[i][0] - route[i - 1][0]) * (route[i][0] - route[i - 1][0]) + (route[i][1] - route[i - 1][1]) * (route[i][1] - route[i - 1][1]))
        }
        length = sum
    }

    override fun equals(other: Any?): Boolean =
        other is RoutePlan && scale == other.scale && drawn == other.drawn && small == other.small && beyond == other.beyond &&
            route.size == other.route.size && route.indices.all { route[it].contentEquals(other.route[it]) } &&
            length == other.length && belt == other.belt
    override fun hashCode(): Int = scale.hashCode() * 31 + length.hashCode()

    companion object {
        /** Where a body goes on the plan, km: its own place, or its planet's for a moon of the table. */
        fun place(b: Body, t: Double, sky: TransitSky): V =
            if (b is Body.OfMoon) sky.place(b.moon.parent, t) else Transit.place(b, t, sky)

        /** The planets in order from the Sun. The Moon has no orbit of its own on this plan: it stands with the Earth. */
        val planets: List<Orb> = listOf(Orb.MERCURY, Orb.VENUS, Orb.EARTH, Orb.MARS, Orb.JUPITER, Orb.SATURN, Orb.URANUS, Orb.NEPTUNE, Orb.PLUTO)
        /** The least radius an orbit is drawn at, points. */
        const val least = 2.0
    }
}

/** The notes beside the plan, in order: the view, the scale, how orbits are drawn, and what is left out. */
fun Certificate.notes(plan: RoutePlan, words: Certificate.Words): List<String> {
    val out = arrayListOf(words.mapView, filled(words.mapScale, mapOf("points" to Certificate.fixed(plan.scale, if (plan.scale < 10) 2 else 1))), words.mapOrbits)
    if (plan.small.isNotEmpty()) out.add(filled(words.mapSmall, mapOf("list" to list(plan.small.map { words.name(Body.orb(it)) }, words.and))))
    if (plan.beyond.isNotEmpty()) out.add(filled(words.mapBeyond, mapOf("list" to list(plan.beyond.map { words.name(Body.orb(it)) }, words.and))))
    if (plan.route.size > 1 && plan.length < 1) out.add(words.mapShort)
    return out.filter { it.isNotEmpty() }
}

/** The route picture in its frame of microtext, between `top` and `bottom` on the sheet. */
internal fun Certificate.route(g: Pict, trip: Trip, sky: TransitSky, words: Certificate.Words, top: Double, bottom: Double) {
    val l = CertPage.left; val r = CertPage.right; val cx = CertPage.middle; val cy = (top + bottom) / 2 + 2
    val radius = (bottom - top) / 2 - 17
    val plan = RoutePlan(trip, sky, radius)
    val said = notes(plan, words)

    // the frame: clean paper, a hairline, and a row of microtext inside each side that repeats the notes
    g.fill(GPath.rect(l, top, r, bottom), CertInk.paper)
    g.stroke(GPath.rect(l, top, r, bottom), Pen(0.5, CertInk.blue))
    for ((i, side) in sides(l, top, r, bottom, corner = 4.5).withIndex()) {
        g.save(); g.transform(side.map)
        micro(g, said.joinToString(" ") + " ", 0.0, 3.6, side.length, 2.4, CertInk.blue, from = i * 31)
        g.restore()
    }
    g.stroke(GPath.rect(l + 4.5, top + 4.5, r - 4.5, bottom - 4.5), Pen(0.3, CertInk.thin(CertInk.blue, 0.5)))

    // the notes, down the left
    val size = 6.2; val lead = 7.2; val column = 104.0
    var y = top + 16
    caps(g, words.mapTitle, l + 11, y, 5.6, color = CertInk.blue, spacing = 0.2)
    y += 10
    for (note in said) {
        for (line in wrapped(note, Face.SERIF_ITALIC, size, column)) {
            g.text(Line(line.joinToString(" "), l + 11, y, Face.SERIF_ITALIC, size, align = Align.LEFT, fill = CertInk.label)); y += lead
        }
        y += 3
    }
    // a bar one unit long, whichever of a tenth, one or ten astronomical units fits the column best
    listOf(10.0, 1.0, 0.1).firstOrNull { it * plan.scale <= column && it * plan.scale >= 6 }?.let { unit ->
        val x0 = l + 11; val x1 = x0 + unit * plan.scale; val by = bottom - 16
        g.stroke(GPath.line(x0, by, x1, by), Pen(0.6, CertInk.text))
        g.stroke(GPath.line(x0, by - 2, x0, by + 2), Pen(0.6, CertInk.text)); g.stroke(GPath.line(x1, by - 2, x1, by + 2), Pen(0.6, CertInk.text))
        g.text(Line(Certificate.fixed(unit, if (unit < 1) 1 else 0) + " AU", x0, by - 4, Face.SERIF, size, align = Align.LEFT, fill = CertInk.label))
    }

    // where every planet stood at arrival, down the right
    val tx = r - 11 - column
    y = top + 16
    caps(g, words.mapPlaces, tx, y, 5.6, color = CertInk.blue, spacing = 0.2)
    y += 10
    // the serif's figures are all one width, so a column set to the right lines up digit under digit
    fun rowOf(a: String, b: String, c: String, color: RGBA, face: Face = Face.SERIF) {
        g.text(Line(a, tx, y, face, size, align = Align.LEFT, fill = color))
        g.text(Line(b, tx + 70, y, face, size, align = Align.RIGHT, fill = color))
        g.text(Line(c, tx + column, y, face, size, align = Align.RIGHT, fill = color))
    }
    rowOf(words.mapBody, words.mapDistance, words.mapLongitude, CertInk.label, Face.SERIF_ITALIC)
    g.stroke(GPath.line(tx, y + 3, tx + column, y + 3), Pen(0.4, CertInk.rule))
    y += 10.5
    // the trip's own bodies, in a fixed order so that the same trip always gives the same picture
    val touched = ArrayList<Body>()
    for (o in listOf(trip.to) + listOfNotNull(trip.from) + trip.passed) if (!touched.contains(o)) touched.add(o)
    // the planets, and after them the destination if it is a moon or an asteroid, with its own place
    val listed = ArrayList<Body>(RoutePlan.planets.map { Body.orb(it) })
    if (trip.to.orb == null) listed.add(trip.to)
    for (o in listed) {
        val p = Transit.place(o, trip.arrived, sky)
        rowOf(words.label(o), Certificate.fixed(p.length / Transit.au, 3), Certificate.fixed(p.lonLat.lon, 1) + "°", if (touched.contains(o)) CertInk.red else CertInk.text)
        y += if (listed.size > RoutePlan.planets.size) 8.6 else 9.4
    }

    // the plan itself
    fun spot(o: Body): DoubleArray {
        val p = RoutePlan.place(o, trip.arrived, sky)
        return doubleArrayOf(cx + p.x / Transit.au * plan.scale, cy - p.y / Transit.au * plan.scale)
    }
    plan.belt?.let { belt ->
        // the main belt: a faint band, drawn as one wide stroke along its middle
        g.stroke(GPath.circle(cx, cy, (belt.inner + belt.outer) / 2), Pen(belt.outer - belt.inner, CertInk.thin(CertInk.blue, 0.1)))
    }
    for (o in plan.drawn) {
        val p = spot(Body.orb(o)); val rr = sqrt((p[0] - cx) * (p[0] - cx) + (p[1] - cy) * (p[1] - cy))
        g.stroke(GPath.circle(cx, cy, rr), Pen(0.35, CertInk.thin(CertInk.blue, 0.6)))
    }
    // the March equinox's direction, the plan's zero of longitude
    g.stroke(GPath.line(cx + radius + 3, cy, cx + radius + 9, cy), Pen(0.4, CertInk.label))
    g.text(Line("0°", cx + radius + 10.5, cy + 1.6, Face.SERIF, 5.4, align = Align.LEFT, fill = CertInk.label))

    val pts = plan.route.map { doubleArrayOf(cx + it[0], cy + it[1]) }
    if (pts.size > 1) {
        g.stroke(GPath.poly(pts), Pen(1.1, CertInk.red, cap = Cap.ROUND, join = Join.ROUND))
        // the arrowhead, at the last corner, pointing along the last stretch long enough to show a direction
        val e = pts[pts.size - 1]
        val i = (0 until pts.size - 1).lastOrNull { hypot(e[0] - pts[it][0], e[1] - pts[it][1]) > 7 }
        if (i != null) {
            val dx = e[0] - pts[i][0]; val dy = e[1] - pts[i][1]; val d = hypot(dx, dy); val ux = dx / d; val uy = dy / d
            val tip = doubleArrayOf(e[0] - ux * 2.2, e[1] - uy * 2.2); val back = doubleArrayOf(tip[0] - ux * 5.5, tip[1] - uy * 5.5)
            g.fill(GPath.poly(listOf(tip, doubleArrayOf(back[0] - uy * 2.1, back[1] + ux * 2.1), doubleArrayOf(back[0] + uy * 2.1, back[1] - ux * 2.1)), closed = true), CertInk.red)
        }
        g.stroke(GPath.circle(pts[0][0], pts[0][1], 2.6), Pen(0.5, CertInk.red))
    }

    // the dots, then the names where they fit: the trip's own bodies first, so a crowded Sun costs them nothing
    val shown = ArrayList<Body>(); shown.add(Body.sun); shown.addAll(plan.drawn.map { Body.orb(it) })
    for (o in touched) if (!shown.contains(o)) shown.add(o)
    val taken = ArrayList<DoubleArray>(shown.map { val p = if (it == Body.sun) doubleArrayOf(cx, cy) else spot(it); doubleArrayOf(p[0] - 2.2, p[1] - 2.2, p[0] + 2.2, p[1] + 2.2) })
    // a name keeps off the route and off the mark for the zero of longitude
    taken.add(doubleArrayOf(cx + radius + 2, cy - 3, cx + radius + 22, cy + 3))
    for (i in 1 until pts.size) {
        val a = pts[i - 1]; val b = pts[i]; val n = max(1, (hypot(b[0] - a[0], b[1] - a[1]) / 2).toInt())
        for (k in 0..n) {
            val u = k.toDouble() / n.toDouble(); val x = a[0] + (b[0] - a[0]) * u; val yy = a[1] + (b[1] - a[1]) * u
            taken.add(doubleArrayOf(x - 1, yy - 1, x + 1, yy + 1))
        }
    }
    g.fill(GPath.circle(cx, cy, 2.4), CertInk.gold); g.stroke(GPath.circle(cx, cy, 2.4), Pen(0.4, CertInk.text))
    for (o in shown) {
        if (o == Body.sun) continue
        val p = spot(o)
        g.fill(GPath.circle(p[0], p[1], if (touched.contains(o)) 1.7 else 1.2), if (touched.contains(o)) CertInk.red else CertInk.blue)
    }
    val order = shown.filter { touched.contains(it) } + shown.filter { !touched.contains(it) }.reversed()
    val ls = 5.8; val box = doubleArrayOf(cx - radius - 34, top + 9, cx + radius + 34, bottom - 9)
    for (o in order) {
        val p = if (o == Body.sun) doubleArrayOf(cx, cy) else spot(o); val name = words.label(o); val w = measure(name, Face.SERIF_ITALIC, ls)
        // beside the dot, then above and below, then cornerwise, then the same again further off
        val tries = ArrayList<DoubleArray>()
        for (d in listOf(3.4, 7.0, 11.0)) {
            tries.add(doubleArrayOf(d, 1.5)); tries.add(doubleArrayOf(-d - w, 1.5)); tries.add(doubleArrayOf(-w / 2, -d)); tries.add(doubleArrayOf(-w / 2, d + 3.2))
            tries.add(doubleArrayOf(d * 0.8, -d * 0.7)); tries.add(doubleArrayOf(d * 0.8, d * 0.7 + 3.2))
            tries.add(doubleArrayOf(-d * 0.8 - w, -d * 0.7)); tries.add(doubleArrayOf(-d * 0.8 - w, d * 0.7 + 3.2))
        }
        for (t in tries) {
            val x = p[0] + t[0]; val yy = p[1] + t[1]; val rect = doubleArrayOf(x - 0.6, yy - ls * 0.78, x + w + 0.6, yy + 0.8)
            if (!(rect[0] >= box[0] && rect[2] <= box[2] && rect[1] >= box[1] && rect[3] <= box[3])) continue
            if (taken.any { rect[0] < it[2] && rect[2] > it[0] && rect[1] < it[3] && rect[3] > it[1] }) continue
            taken.add(rect)
            // a name that had to stand off from its dot is tied to it by a hairline
            val nx = min(max(p[0], rect[0]), rect[2]); val ny = min(max(p[1], rect[1]), rect[3])
            if (hypot(nx - p[0], ny - p[1]) > 4.5) g.stroke(GPath.line(p[0], p[1], nx, ny), Pen(0.25, CertInk.label))
            g.text(Line(name, x, yy, Face.SERIF_ITALIC, ls, align = Align.LEFT, fill = if (touched.contains(o)) CertInk.red else CertInk.text))
            break
        }
    }
}
