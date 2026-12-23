package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Stop
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The drawing of one body in the view ahead. The glass itself has two colors and draws every body in its accent; a
 * planet that grows to fill the window needs more than that to be told from another, so each is drawn in its own
 * natural colors here (TransitFaces.kt). `Options.tinted` off draws them all in the glass's accent instead. From
 * TransitBodies.swift.
 *
 * How much is drawn follows how big the body is on the screen, by each shape's own size: a dot, then a disc with its
 * lit side, then its bands and seas and continents as each passes a point or so across, then the fine detail
 * (TransitSurface.kt). No body spins here: its face is fixed to its real pole and a fixed direction across it.
 *
 * The light is the Sun's, from where the Sun is: the day dims toward the terminator in steps, through twilight where
 * there is air and sharply where there is none; a body with air darkens toward its limb and carries a thin bright
 * rim beyond it on the sunlit side; Saturn's rings shade the globe and the globe the rings.
 */

/**
 * How the day falls away from the point under the Sun: the light left at an angle from it is e to the `fall` times
 * (cosine - 1); then, near the terminator, the share of that left beyond each angle (degrees), in steps. Bare rock
 * stays bright almost to the terminator and drops at once; air dims sooner and carries the light round a little way.
 */
internal class LightLaw(val fall: Double, val steps: List<DoubleArray>)

internal val bareLaw = LightLaw(0.3, listOf(q(82.0, 0.93), q(85.5, 0.82), q(88, 0.64), q(89.5, 0.42), q(90.4, 0.12)))
internal val airyLaw = LightLaw(0.6, listOf(q(74.0, 0.95), q(78, 0.88), q(81.5, 0.8), q(84.5, 0.71), q(87, 0.62), q(89, 0.53), q(91, 0.44), q(93, 0.35),
    q(95, 0.27), q(97, 0.2)))

/**
 * The angles the fall is stepped at when the limb is out of the window and there is no gradient to lay, a few
 * degrees apart so no step's edge shows as a line across a smooth face.
 */
internal val coarseSteps: DoubleArray = run {
    val out = ArrayList<Double>()
    var a = 18.0
    while (a <= 140) { out.add(a); a += 3 }
    out.toDoubleArray()
}

/**
 * A law's steps laid finer, no more than `every` degrees apart: the same fall, drawn through the steps' own points
 * from full light one step's width before the first, so the twilight reads as a slope and not as rings.
 */
internal fun fineSteps(steps: List<DoubleArray>, every: Double): List<DoubleArray> {
    val first = steps.firstOrNull() ?: return emptyList()
    val lead = if (steps.size > 1) steps[1][0] - first[0] else 2.0
    val out = ArrayList<DoubleArray>()
    var from = doubleArrayOf(first[0] - lead, 1.0)
    for (to in steps) {
        val n = max(1, ceil((to[0] - from[0]) / every).toInt())
        for (i in 1..n) {
            val f = i.toDouble() / n.toDouble()
            out.add(doubleArrayOf(from[0] + (to[0] - from[0]) * f, exp(ln(from[1]) + (ln(to[1]) - ln(from[1])) * f)))
        }
        from = to
    }
    return out
}
internal val bareFine: List<DoubleArray> = fineSteps(bareLaw.steps, 0.5)
internal val airyFine: List<DoubleArray> = fineSteps(airyLaw.steps, 1.0)

/** The Sun's light across a body: the day falling off toward the terminator, and the night. */
internal fun Picture.light(g: Pict, globe: Globe, disc: GPath, limb: Affine?, sun: V, soft: Boolean, ground: RGBA) {
    val law = if (soft) airyLaw else bareLaw; val k = law.fall
    // what covers the whole face is gathered and laid once
    var whole = 1.0
    fun step(angle: Double, keep: Double) {
        if (!(keep < 0.999)) return
        val path = GPath()
        val a = angle * Math.PI / 180
        when (globe.cap(-sun, -cos(a), sin(a), path)) {
            Globe.Cover.NONE -> {}
            Globe.Cover.PART -> g.fill(path, ground.at(1 - keep))
            Globe.Cover.ALL -> whole *= keep
            Globe.Cover.HOLE -> { g.save(); g.clip(path, inverse = true); g.fill(disc, ground.at(1 - keep)); g.restore() }
        }
    }
    val toward = sun.dot(globe.c)
    var across = sun - globe.c * toward
    val wide = across.length
    val back = limb?.inverted
    if (limb != null && back != null) {
        // along the Sun's direction across the face, then from the middle of the face to its limb
        if (wide > 1e-4) {
            across = across * (1 / wide)
            val p = globe.point(globe.c * globe.h + across * globe.rho)
            val q = back.apply(p.sx, p.sy); val span = k * globe.rho * wide
            val stops = ArrayList<Stop>()
            for (i in 0..7) { val t = i.toDouble() / 7; stops.add(Stop(t, ground.at(1 - exp(-2 * span * (1 - t))))) }
            g.fill(disc, Fill.Linear(-q[0], -q[1], q[0], q[1], stops, limb))
        }
        val stops = ArrayList<Stop>()
        val rim = doubleArrayOf(0.0, 0.3, 0.5, 0.68, 0.82, 0.92, 0.97, 1.0)
        val most = if (toward > 0) toward else toward * globe.h
        for (r in rim) {
            val b = toward * sqrt(1 - globe.rho * globe.rho * r * r)
            stops.add(Stop(r, ground.at(1 - exp(k * (b - most)))))
        }
        g.fill(disc, Fill.Radial(0.0, 0.0, 1.0, stops, limb))
        // the brightest place in sight is short of the point under the Sun when that point is round the limb
        whole *= exp(k * (globe.rho * wide + most - 1))
    } else {
        var left = 1.0
        for (angle in coarseSteps) {
            val now = exp(k * (cos((angle + 1.5) * Math.PI / 180) - 1))
            step(angle, now / left)
            left = now
        }
    }
    var left = 1.0
    for (s in (if (soft) airyFine else bareFine)) { step(s[0], s[1] / left); left = s[1] }
    if (whole < 0.999) g.fill(disc, ground.at(1 - whole))
}

/** One body, from a dot to the ground under the nose. */
internal fun Picture.body(g: Pict, view: View, s: Sight, sky: TransitSky, options: Picture.Options) {
    val o = s.body; val face = Transit.face(o)
    val ink: (RGBA) -> RGBA = { c -> if (options.tinted) c else monochrome(c, options.look.acc) }
    val ground = options.look.ground
    // out of the window altogether, rings and glow and all
    val wide = asin(min(1.0, o.radius / max(s.km, o.radius))) * (if (face.rings.isEmpty()) 1.05 else 2.5)
    val edge = atan(sqrt(view.w * view.w + view.h * view.h) / 2 / view.focal)
    if (s.off - wide > edge + 0.05) return
    val isSun = o == Body.sun

    if (s.radius < View.minDot) {
        // a dot, its brightness standing in for its size and its lit share
        if (!s.front) return
        val size = max(0.3, min(1.0, (s.radius / View.minDot).pow(0.25)))
        if (isSun) {
            glow(g, s.x, s.y, 9.0, ink(face.base))
            g.fill(GPath.circle(s.x, s.y, View.minDot), ink(Transit.tone(255, 248, 230)))
        } else {
            g.fill(GPath.circle(s.x, s.y, View.minDot), ink(face.base).at(size * (0.45 + 0.55 * s.lit)))
        }
        return
    }

    // the Moon keeps one face to the Earth, and each moon of the table one to its planet; every other body's face
    // is fixed across its pole
    val pole = Transit.pole(o)
    val prime = o.planet?.let { sky.place(it, view.t - s.age) - s.place } ?: V(1.0, 0.0, 0.0)
    val globe = Globe(view, s.place, o.radius, pole, prime)
    val sun = s.sunward

    if (s.radius > 2) rings(g, globe, face, s, false, ink, ground)
    if (isSun && s.front && s.radius < 4000) glow(g, s.x, s.y, max(9.0, s.radius * 3.2), ink(face.base))

    val air = face.air
    if (air != null && s.radius > 6) {
        // air beyond the limb, lit: a wide faint sliver under a thin bright one
        var path = GPath()
        globe.rim(sun, face.depth * 2.2, path)
        g.fill(path, ink(air).at(air.a * 0.4))
        path = GPath()
        globe.rim(sun, face.depth, path)
        g.fill(path, ink(air))
    }

    val disc = globe.disc()
    if (!disc.isEmpty) {
        g.fill(disc, ground)
        g.fill(disc, ink(face.base))
        g.save(); g.clip(disc)
        val limb = if (s.radius >= 5) globe.limb() else null
        if (isSun) {
            // brighter and whiter toward the middle of the face, as the Sun's limb is darker
            if (limb != null) {
                g.fill(disc, Fill.Radial(0.0, 0.0, 1.0, Transit.sunStops.map { Stop(it.first, ink(it.second)) }, limb))
            } else {
                val beta = acos(globe.h)
                for ((share, c) in Transit.sunStops.reversed().drop(1)) {
                    val path = GPath()
                    val a = beta * max(0.3, share + 0.06)
                    if (globe.cap(globe.c, cos(a), sin(a), path) == Globe.Cover.ALL) g.fill(disc, ink(c)) else g.fill(path, ink(c))
                }
            }
        }
        if (s.radius >= 4) {
            patches(g, globe, face.patches, ink)
            if (o == earthBody) land(g, globe, s, ink)
        }
        if (s.radius >= 16 && options.detail > 0) {
            val inks = face.inks.map(ink)
            globe.detail(face, Transit.seed(o), options.detail, if (isSun) globe.c else sun) { tones ->
                for ((i, c) in inks.withIndex()) { if (!tones[i].isEmpty) g.fill(tones[i], c) }
            }
        }
        if (s.radius >= 4) patches(g, globe, face.over, ink)
        if (!isSun) {
            if (s.radius > 10) shadows(g, globe, face, sun, ground)
            val haze = face.haze
            if (haze != null && limb != null) {
                // the face toward its limb, seen through more and more air
                val c = ink(haze)
                g.fill(disc, Fill.Radial(0.0, 0.0, 1.0, listOf(Stop(0.0, c.at(0.0)), Stop(0.5, c.at(c.a * 0.05)), Stop(0.75, c.at(c.a * 0.2)), Stop(0.9, c.at(c.a * 0.48)), Stop(1.0, c)), limb))
            }
            light(g, globe, disc, limb, sun, face.soft, ground)
        }
        g.restore()
        if (!isSun) g.stroke(disc, Pen(0.6, ink(face.base).at(0.3), join = Join.ROUND))
    }

    if (s.radius > 2) rings(g, globe, face, s, true, ink, ground)
}

private val earthBody: Body = Body.OfOrb(Orb.EARTH)

/**
 * A list of outlines, each once it is big enough to see, cut no finer than the screen can show; neighbors of a tone
 * share a shape.
 */
internal fun Picture.patches(g: Pict, globe: Globe, list: List<Patch>, ink: (RGBA) -> RGBA) {
    if (list.isEmpty()) return
    var path = GPath()
    var tone: RGBA? = null
    val beta = acos(globe.h); val under = asin(max(-1.0, min(1.0, globe.c.dot(globe.pole)))) * 180 / Math.PI
    for (p in list) {
        if (tone != p.tone) { tone?.let { g.fill(path, ink(it)) }; path = GPath(); tone = p.tone }
        val u = globe.world(p.centre)
        val size = globe.extent(u, sin(min(p.reach, Math.PI / 2)))
        if (size < p.least) continue
        if (u.dot(globe.c) < cos(min(Math.PI, beta + p.reach))) continue
        val b = p.band
        if (b != null) {
            // a band whose edge is nowhere in sight covers all of the face or none of it
            val from = (if (b.lat >= 0) under else -under) - abs(b.lat)
            if (from - beta * 180 / Math.PI > b.wave) { path.els.addAll(globe.whole.els); continue }
            if (from + beta * 180 / Math.PI < -b.wave) continue
        }
        val want = max(8.0, min(p.pts.size.toDouble(), size * 1.7)); val step = max(1, (p.pts.size.toDouble() / want).toInt())
        // an edge is worth breaking up only once it is long on the screen
        val rough = if (size * 6.3 > p.pts.size.toDouble() * 7) p.rough else 0.0
        globe.shape(p.pts, step, rough, (p.centre.x * 1e9 + p.centre.y * 1e6).toLong().toULong() + p.pts.size.toULong(), path)
    }
    tone?.let { g.fill(path, ink(it)) }
}

private val glint = listOf(q(15.0, 0.035), q(11.5, 0.035), q(8.5, 0.04), q(6, 0.04), q(4, 0.05), q(2.2, 0.06))

/**
 * The Earth's land inside its coasts: green and brown, the deserts and forests laid inside the coastline, the ice
 * white, and the Sun's glint off the sea. After NASA's Blue Marble.
 */
internal fun Picture.land(g: Pict, globe: Globe, s: Sight, ink: (RGBA) -> RGBA) {
    val green = Transit.tone(98, 122, 78); val ice = Transit.tone(240, 244, 246); val sea = Transit.faces[Orb.EARTH.ordinal].base
    val mirror = (s.sunward + globe.c).unit(globe.c)
    if (s.radius > 20 && mirror.dot(s.sunward) > 0.15) {
        for (step in glint) {
            val path = GPath()
            if (globe.cap(mirror, step[0], path) == Globe.Cover.PART) g.fill(path, ink(Transit.tone(190, 214, 240, step[1])))
        }
    }
    val ground = GPath(); val white = GPath(); val lake = GPath()
    val beta = acos(globe.h)
    for ((i, ring) in Transit.earth.withIndex()) {
        val p = ring.patch; val u = globe.world(p.centre); val id = (i + 1).toULong() * 0x94D0_49BB_1331_11EBuL
        if (globe.extent(u, sin(min(p.reach, Math.PI / 2))) < p.least) continue
        if (u.dot(globe.c) < cos(min(Math.PI, beta + p.reach))) continue
        when (ring.kind) {
            0 -> globe.shape(p.pts, rough = 0.2, id = id, path = ground)
            3 -> globe.shape(p.pts, rough = 0.2, id = id, path = lake)
            else -> globe.shape(p.pts, rough = 0.2, id = id, path = white)
        }
    }
    if (!ground.isEmpty) {
        g.fill(ground, ink(green))
        if (s.radius > 8) {
            g.save(); g.clip(ground)
            patches(g, globe, Transit.earthGround, ink)
            g.restore()
        }
    }
    g.fill(lake, ink(sea))
    g.fill(white, ink(ice))
}

/** Flat rings, the half beyond the body or the half before it, and the body's shadow across them. */
internal fun Picture.rings(g: Pict, globe: Globe, face: BodyFace, s: Sight, front: Boolean, ink: (RGBA) -> RGBA, ground: RGBA) {
    if (face.rings.isEmpty()) return
    val sun = s.sunward; val tilt = sun.dot(globe.pole)
    // seen from the side the Sun is not on, a ring shows only the light that comes through it
    val lit = tilt * globe.c.dot(globe.pole) >= 0
    val all = GPath()
    for (r in face.rings) {
        if (globe.size * (r.outer - r.inner) / globe.R < 0.35) {
            // too narrow to fill: a hairline along its middle once the ring itself is large enough to follow,
            // fainter the narrower it is
            val mid = (r.inner + r.outer) / 2; val wide = globe.size * (r.outer - r.inner) / globe.R
            if (!(globe.size * mid / globe.R > 14)) continue
            val path = GPath()
            globe.halfRing(mid - 0.5, mid + 0.5, front, path)
            g.stroke(path, Pen(0.5, ink(r.tone).at(r.tone.a * (0.45 + 0.55 * min(1.0, wide / 0.35))), join = Join.ROUND))
            continue
        }
        val path = GPath()
        globe.halfRing(r.inner, r.outer, front, path)
        var c = r.tone
        if (!lit) {
            val k = 0.1 + 4 * r.stops * (1 - r.stops) * (1 - r.stops)
            c = RGBA(c.r * k, c.g * k, c.b * k, max(c.a, r.stops))
        }
        g.fill(path, ink(c))
        all.els.addAll(path.els)
    }
    if (!(s.radius > 5 && !all.isEmpty)) return
    // the body's shadow: a strip one body wide running away from the Sun in the rings' plane
    var toward = sun - globe.pole * tilt
    if (!(toward.length > 1e-4)) return
    toward = toward.unit()
    val side = globe.pole.cross(toward); val long = 1 / max(abs(tilt), 0.03)
    val outer = (face.rings.lastOrNull()?.outer ?: globe.R) / globe.R * 1.1
    for (i in 0..24) {
        val t = -Math.PI / 2 + Math.PI * i.toDouble() / 24
        globe.ring.add(globe.point(toward * max(-outer, -long * cos(t)) + side * sin(t)))
    }
    val path = GPath()
    if (!globe.flush(path)) return
    g.save(); g.clip(all); g.fill(path, ground.at(0.88)); g.restore()
}

/**
 * The rings' shadows on the body. Seen from the Sun, the body is a unit disc and each ring a flat ellipse round it;
 * a ring shades the body where its near half covers that disc. Each shadow is outlined there (the ring's inner edge,
 * then the disc's rim, which is the terminator, wherever the outer edge passes beside the body, then the outer edge)
 * and laid back onto the sunlit half of the sphere, so it runs on to the terminator rather than stopping short.
 */
internal fun Picture.shadows(g: Pict, globe: Globe, face: BodyFace, sun: V, ground: RGBA) {
    if (face.rings.isEmpty()) return
    val tilt = sun.dot(globe.pole); val k = abs(tilt); val flat = sqrt(1 - tilt * tilt)
    if (!(k > 0.01 && flat > 0.05)) return
    val toward = (sun - globe.pole * tilt).unit(); val side = globe.pole.cross(toward)
    // the near half of the rings, seen from the Sun, lies along this direction from the body's centre
    val up = (toward - sun * flat) * (1 / k)
    fun onto(x: Double, y: Double): V {
        val z = sqrt(max(0.0, 1 - x * x - y * y))
        return (side * x + up * y + sun * z).unit()
    }
    // a ring edge of radius rho, at the ring's own angle t from the Sun's side, seen from the Sun
    fun edge(rho: Double, t: Double) { globe.add(onto(rho * sin(t), rho * k * cos(t))) }
    // the disc's rim from angle a to b, measured from `up`, in steps of two degrees at most
    fun rim(a: Double, b: Double) {
        val n = max(1, ceil(abs(b - a) / (2 * Math.PI / 180)).toInt())
        for (i in 1 until n) { val c = a + (b - a) * i.toDouble() / n.toDouble(); globe.add(onto(sin(c), cos(c))) }
    }
    // where an edge of radius rho meets the rim, as the ring's angle, or null if it passes outside the disc
    fun meets(rho: Double): Double? {
        val s2 = (1 / (rho * rho) - k * k) / (1 - k * k)
        return if (s2 > 0 && s2 < 1) asin(sqrt(s2)) else null
    }
    for (r in face.rings) {
        if (!(r.stops >= 0.1)) continue
        val ri = r.inner / globe.R; val ro = r.outer / globe.R
        if (!(ri * k < 1)) continue
        val ti = meets(ri) ?: continue
        val n = 48; val ai = atan2(ri * sin(ti), ri * k * cos(ti))
        globe.begin()
        for (i in 0..n) edge(ri, -ti + 2 * ti * i.toDouble() / n.toDouble())
        val to = meets(ro)
        if (to != null && ro * k < 1) {
            val ao = atan2(ro * sin(to), ro * k * cos(to))
            rim(ai, ao)
            for (i in 0..n) edge(ro, to - 2 * to * i.toDouble() / n.toDouble())
            rim(-ao, -ai)
        } else {
            rim(ai, -ai)
        }
        globe.upright()
        val path = GPath()
        globe.end(path)
        g.fill(path, ground.at(r.stops * 0.8))
    }
}

/** The Sun's light spilling round it. */
internal fun Picture.glow(g: Pict, x: Double, y: Double, r: Double, c: RGBA) {
    g.fill(GPath.circle(x, y, r), Fill.Radial(x, y, r, listOf(Stop(0.0, c.at(0.55)), Stop(0.3, c.at(0.2)), Stop(1.0, c.at(0.0))), null))
}

/** A tone as the glass's accent at the tone's own lightness and strength. */
internal fun Picture.monochrome(c: RGBA, acc: RGBA): RGBA {
    val l = min(1.0, (0.3 * c.r + 0.59 * c.g + 0.11 * c.b) * 1.25)
    return RGBA(acc.r * l, acc.g * l, acc.b * l, c.a)
}
