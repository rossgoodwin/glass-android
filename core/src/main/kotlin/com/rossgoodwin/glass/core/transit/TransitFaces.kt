package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.RGBA
import io.github.cosinekitty.astronomy.Body as AstroBody
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.rotationAxis
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * What each body looks like: its tones in natural color, and the outlines on it, each a loop of points kept in the
 * body's own frame (x to its prime direction, y east, z to its pole). The outlines are made once, from a few figures
 * each: a band poleward of a latitude with a wavy edge, a lumpy oval at a latitude and longitude, a thin strip along
 * a line, a crater's rays. The Earth's coasts come from a table (the resource earth_rings.txt). From
 * TransitFaces.swift, where a body's look is called Face; here it is BodyFace, since a picture's Face is a typeface.
 *
 * Longitudes are east positive. The Moon's run from the middle of the face it shows the Earth; Mars's from its own
 * prime meridian; the rest from wherever the body's prime direction falls, since nothing here spins.
 */

/** For everything poleward of a latitude: the latitude, degrees (negative for the south), and how far its edge strays from it. */
internal data class PatchBand(val lat: Double, val wave: Double)

/**
 * An outline on a body: its tone, its corners (inside on the left, seen from outside), the cap that holds it (a
 * middle and an angle, radians), how many points across that cap must be before it is drawn, and how ragged its edge
 * turns out to be close to.
 */
internal class Patch(
    val tone: RGBA, val pts: List<V>, var centre: V, var reach: Double, val least: Double, var rough: Double = 0.0,
    val band: PatchBand? = null,
)

/** A round piece of ground in the body's frame: its middle and the cosine of its radius. */
internal class Region(val centre: V, val cosine: Double)

/** A flat ring about the pole: inner and outer radius, km, its tone, and the share of light it stops. */
internal class Ring(val inner: Double, val outer: Double, val tone: RGBA, val stops: Double)

internal class BodyFace(
    /** The whole disc's tone, and the body's as a dot. */
    var base: RGBA,
    /** The fine detail: its kind, and its coarsest level. */
    var detail: Globe.Detail = Globe.Detail.CRATERS,
    var first: Int = 2,
) {
    /** Bands and named features, in drawing order, under the fine detail. */
    val patches: MutableList<Patch> = ArrayList()
    /** Cloud, over the fine detail. */
    val over: MutableList<Patch> = ArrayList()
    var rings: List<Ring> = emptyList()
    /** The fine detail's tones (what each is for is the kind's own). */
    var inks: List<RGBA> = emptyList()
    /** Smooth plains, where craters are few. */
    var smooth: List<Region> = emptyList()
    /** Latitude ranges (degrees, from and to) and how stirred each is, 0 to 1. */
    var belts: List<DoubleArray> = emptyList()
    /** The share of craters that are fresh, with bright rays. */
    var rayed = 0.0
    /** Air seen edge on beyond the sunlit limb: its tone, and how far it stands out in radii. */
    var air: RGBA? = null
    var depth = 0.0
    /** The tone the face takes toward the limb, at its strength there. */
    var haze: RGBA? = null
    /** Whether the day fades into the night through air. */
    var soft = false
}

/** A few numbers in a row, whole or not: a table's line. */
internal fun q(vararg n: Number): DoubleArray = DoubleArray(n.size) { n[it].toDouble() }

internal fun Transit.tone(r: Int, g: Int, b: Int, a: Number = 1): RGBA = RGBA.rgb(r, g, b).at(a.toDouble())

internal object Shape {
    /** A place in a body's frame. */
    fun at(lat: Double, lon: Double): V {
        val b = lat * Math.PI / 180; val l = lon * Math.PI / 180
        return V(cos(b) * cos(l), cos(b) * sin(l), sin(b))
    }

    /** The place `x` degrees east and `y` degrees north of `p`, along the ground. */
    fun off(p: V, x: Double, y: Double): V {
        val far = sqrt(x * x + y * y)
        if (!(far > 1e-9)) return p
        val east = V(-p.y, p.x, 0.0).unit(V(0.0, 1.0, 0.0)); val north = p.cross(east)
        val dir = (east * x + north * y) * (1 / far); val a = far * Math.PI / 180
        return p * cos(a) + dir * sin(a)
    }

    fun seed(a: Number, b: Number): ULong {
        var z = ((a.toDouble() * 1000).toLong().toULong() * 0x9E37_79B9_7F4A_7C15uL) xor
            ((b.toDouble() * 1000 + 7).toLong().toULong() * 0xD1B5_4A32_D192_ED03uL)
        z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
        z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
        return z xor (z shr 31)
    }
    fun unit(z: ULong, shift: Int): Double = ((z shr shift) and 0xFFFuL).toLong().toDouble() / 4096

    fun patch(tone: RGBA, pts: List<V>, least: Double): Patch {
        var mid = V.zero
        for (p in pts) mid = mid + p
        val c = mid.unit(V(0.0, 0.0, 1.0))
        var far = 1.0
        for (p in pts) far = min(far, p.dot(c))
        return Patch(tone, pts, c, acos(max(-1.0, min(1.0, far))), least)
    }

    /**
     * A lumpy oval: `a` degrees of ground east and west of the middle, `b` north and south, turned by `tilt` degrees
     * anticlockwise. The lumps are the place's own, the same every time.
     */
    fun blob(lat0: Number, lon0: Number, a0: Number, b0: Number, tone: RGBA, tilt: Number = 0, lump: Number = 0.14, least: Number = 0.9): Patch {
        val lat = lat0.toDouble(); val lon = lon0.toDouble(); val a = a0.toDouble(); val b = b0.toDouble()
        val tl = tilt.toDouble(); val lm = lump.toDouble()
        val z = seed(lat + a, lon + b); val n = max(16, min(120, (max(a, b) * 4).toInt() + 16))
        val p = at(lat, lon); val ct = cos(tl * Math.PI / 180); val st = sin(tl * Math.PI / 180)
        val f2 = unit(z, 0) * 6.3; val f3 = unit(z, 12) * 6.3; val f5 = unit(z, 24) * 6.3; val f8 = unit(z, 36) * 6.3
        val pts = ArrayList<V>(n)
        for (i in 0 until n) {
            val t = 2 * Math.PI * i.toDouble() / n.toDouble()
            val k = 1 + lm * (0.5 * sin(2 * t + f2) + 0.6 * sin(3 * t + f3) + 0.4 * sin(5 * t + f5) + 0.25 * sin(8 * t + f8) + 0.16 * sin(13 * t + f3 + f5) + 0.1 * sin(21 * t + f2 + f8))
            val x = a * k * cos(t); val y = b * k * sin(t)
            pts.add(off(p, x * ct - y * st, x * st + y * ct))
        }
        val out = patch(tone, pts, least.toDouble())
        out.rough = min(0.3, lm * 1.2)
        return out
    }

    /** Everything poleward of a latitude (north for a positive one, south for a negative), its edge waving by `wave` degrees. */
    fun band(lat0: Number, tone: RGBA, wave: Number = 0, n: Int = 144, least: Number = 3): Patch {
        val lat = lat0.toDouble(); val wv = wave.toDouble()
        val z = seed(lat, wv)
        val f = DoubleArray(5) { unit(z, it * 12) * 6.3 }
        val pts = ArrayList<V>(n)
        for (i in 0 until n) {
            val l = 2 * Math.PI * (if (lat >= 0) i else n - i).toDouble() / n.toDouble()
            val w = 0.42 * sin(3 * l + f[0]) + 0.3 * sin(7 * l + f[1]) + 0.24 * sin(13 * l + f[2]) + 0.16 * sin(29 * l + f[3]) + 0.1 * sin(53 * l + f[4])
            pts.add(at(lat + wv * w, l * 180 / Math.PI))
        }
        val pole = V(0.0, 0.0, if (lat >= 0) 1.0 else -1.0)
        return Patch(tone, pts, pole, (90 - abs(lat) + wv * 1.3) * Math.PI / 180, least.toDouble(), if (wv > 0) 0.12 else 0.0, PatchBand(lat, wv * 1.3 + 0.2))
    }

    /** A strip along a line of places (latitude, longitude), each with its half width in degrees. */
    fun strip(line: List<DoubleArray>, tone: RGBA, least: Number = 1.5): Patch {
        val mid = line.map { at(it[0], it[1]) }
        val right = ArrayList<V>(); val left = ArrayList<V>()
        for (i in mid.indices) {
            val p = mid[i]; val a = mid[max(0, i - 1)]; val b = mid[min(mid.size - 1, i + 1)]
            var t = b - a
            t = (t - p * t.dot(p)).unit(V(0.0, 0.0, 1.0))
            val side = t.cross(p); val w = line[i][2] * Math.PI / 180
            right.add((p + side * w).unit()); left.add((p - side * w).unit())
        }
        return patch(tone, right + left.reversed(), least.toDouble())
    }

    /** A fresh crater's bright apron and its rays: `r` degrees to the rim, the longest ray `reach` degrees. */
    fun rays(lat: Double, lon: Double, r: Double, reach: Double, tone: RGBA, count: Int = 9): List<Patch> {
        val z = seed(lat, lon); val p = at(lat, lon)
        val out = arrayListOf(blob(lat, lon, r * 2.4, r * 2.4, tone.at(tone.a * 1.3), lump = 0.25, least = 0.5))
        for (j in 0 until count) {
            val zz = z * (j.toULong() * 2uL + 3uL)
            val t = 2 * Math.PI * (j.toDouble() + unit(zz, 8) * 0.8) / count.toDouble(); val len = reach * (0.3 + 0.7 * unit(zz, 24))
            val line = ArrayList<DoubleArray>()
            for (k in 0..4) {
                val far = r * 1.5 + (len - r * 1.5) * k.toDouble() / 4
                val pt = off(p, far * sin(t), far * cos(t))
                line.add(doubleArrayOf(asin(max(-1.0, min(1.0, pt.z))) * 180 / Math.PI, atan2(pt.y, pt.x) * 180 / Math.PI, r * (0.34 - 0.075 * k.toDouble()) + 0.04))
            }
            out.add(strip(line, tone, least = 3))
        }
        return out
    }

    /** The caps that stand for a list of ovals (latitude, longitude, two half widths), for asking whether a place is inside one. */
    fun regions(ovals: List<DoubleArray>): List<Region> =
        ovals.map { Region(at(it[0], it[1]), cos((it[2] + it[3]) / 2 * 0.9 * Math.PI / 180)) }
}

/** One of the Earth's coast rings: its kind (0 land, 1 land under ice, 2 Antarctica about the pole, 3 a lake) and its outline. */
internal class EarthRing(val kind: Int, val patch: Patch)

internal object Faces {
    private fun tone(r: Int, g: Int, b: Int, a: Number = 1): RGBA = Transit.tone(r, g, b, a)

    val all: List<BodyFace> by lazy {
        Orb.entries.map { o ->
            when (o) {
                Orb.SUN -> sunFace()
                Orb.MERCURY -> mercuryFace()
                Orb.VENUS -> venusFace()
                Orb.EARTH -> earthFace()
                Orb.MOON -> moonFace()
                Orb.MARS -> marsFace()
                Orb.JUPITER -> jupiterFace()
                Orb.SATURN -> saturnFace()
                Orb.URANUS -> uranusFace()
                Orb.NEPTUNE -> neptuneFace()
                Orb.PLUTO -> plutoFace()
            }
        }
    }

    /** The Sun's face from its middle to its limb, as a round gradient's stops: white, darker and redder to the limb. */
    val sunStops: List<Pair<Double, RGBA>> = listOf(0.0 to tone(255, 252, 240), 0.5 to tone(255, 247, 222), 0.78 to tone(255, 230, 176),
        0.92 to tone(253, 204, 124), 1.0 to tone(238, 156, 76))

    fun sunFace(): BodyFace {
        // the photosphere in white light: umbra near black-brown, penumbra tan
        val umbra = tone(64, 38, 24); val penumbra = tone(178, 118, 66)
        val f = BodyFace(tone(255, 236, 190), Globe.Detail.GRANULES, 3)
        // spots keep to the two belts either side of the equator, in pairs lying east and west
        val groups = listOf(q(14, 20, 2.2), q(-18, 75, 1.6), q(9, 140, 2.8), q(-11, 200, 1.4), q(22, 250, 1.8), q(-24, 310, 2.4), q(6, 345, 1.2))
        for (g in groups) {
            for (pair in listOf(q(0.0, 1.0), q(g[2] * 3.2, 0.62), q(g[2] * 1.7, 0.3))) {
                val dx = pair[0]; val k = pair[1]
                f.patches.add(Shape.blob(g[0] + dx * 0.12, g[1] - dx, g[2] * k * 1.9, g[2] * k * 1.6, penumbra, lump = 0.28, least = 1.4))
                f.patches.add(Shape.blob(g[0] + dx * 0.12, g[1] - dx, g[2] * k * 0.85, g[2] * k * 0.7, umbra, lump = 0.2, least = 1.2))
            }
        }
        f.inks = listOf(tone(214, 136, 52, 0.16), tone(255, 254, 244, 0.2), tone(96, 56, 30, 0.6))
        return f
    }

    fun mercuryFace(): BodyFace {
        // a dark, slightly warm grey, paler smooth plains, bright young rays
        val plains = tone(152, 142, 130); val low = tone(112, 106, 100); val ray = tone(214, 208, 196, 0.2)
        val f = BodyFace(tone(134, 127, 119))
        val dark = listOf(q(-20, 40, 16, 11), q(10, -80, 18, 12), q(45, -120, 14, 10), q(-45, 130, 20, 12), q(5, 100, 12, 16), q(-60, -40, 18, 10))
        for (d in dark) f.patches.add(Shape.blob(d[0], d[1], d[2], d[3], low, lump = 0.3))
        // Caloris, the great basin at 30 N 170 E, and the northern plains
        val smooth = listOf(q(30.5, 170, 18, 18), q(72, 30, 26, 14))
        for (s in smooth) f.patches.add(Shape.blob(s[0], s[1], s[2], s[3], plains, lump = 0.16))
        f.smooth = Shape.regions(smooth)
        // Kuiper, Hokusai and Debussy, the three widest ray systems
        val fresh = listOf(q(-11.3, -31.3, 1.3, 22), q(57.8, 16.9, 2, 60), q(-33.9, 12.5, 1.6, 34), q(25, -110, 1, 18), q(-48, 80, 1.1, 20), q(8, 150, 0.9, 14))
        for (c in fresh) f.patches += Shape.rays(c[0], c[1], c[2], c[3], ray)
        f.rayed = 0.045
        f.inks = listOf(tone(226, 220, 208, 0.3), tone(70, 66, 62, 0.3), tone(0, 0, 0, 0.42), tone(255, 250, 240, 0.26))
        return f
    }

    fun venusFace(): BodyFace {
        // a nearly blank cream-yellow cloud deck, palest at the poles
        val a = tone(228, 212, 170); val b = tone(240, 230, 198); val hood = tone(244, 238, 216)
        val f = BodyFace(tone(236, 224, 188), Globe.Detail.HAZE, 2)
        for (s in doubleArrayOf(1.0, -1.0)) {
            f.patches.add(Shape.band(s * 12, a, wave = 3))
            f.patches.add(Shape.band(s * 30, b, wave = 4))
            f.patches.add(Shape.band(s * 46, a, wave = 3))
            f.patches.add(Shape.band(s * 62, hood, wave = 2.5))
        }
        // the clouds' sideways Y: streaks swept back from the equator toward each pole
        for (i in 0 until 9) {
            val l = i.toDouble() * 40 + 11; val t = if (i % 2 == 0) tone(214, 198, 152, 0.3) else tone(247, 241, 218, 0.34)
            for (s in doubleArrayOf(1.0, -1.0)) {
                f.patches.add(Shape.strip(listOf(q(s * 3, l, 1), q(s * 9, l - 5, 3), q(s * 17, l - 13, 4.5), q(s * 27, l - 26, 5), q(s * 38, l - 45, 4), q(s * 47, l - 68, 2.6), q(s * 53, l - 92, 0.8)), t, least = 6))
            }
        }
        f.inks = listOf(tone(206, 190, 146, 0.2), tone(250, 245, 226, 0.22))
        f.air = tone(250, 240, 206, 0.5); f.depth = 0.014
        f.haze = tone(150, 124, 78, 0.4); f.soft = true
        return f
    }

    fun moonFace(): BodyFace {
        // neutral grey with a trace of brown; the seas reflect half what the highlands do
        val mare = tone(112, 111, 111); val blue = tone(104, 105, 109); val ray = tone(232, 230, 222, 0.2)
        val f = BodyFace(tone(182, 179, 172))
        // the far side's great southern basin, a shade darker than the highlands
        f.patches.add(Shape.blob(-53, -169, 34, 30, tone(160, 157, 152), lump = 0.2))
        // the seas: latitude, east longitude, and half widths in degrees (30 km to the degree)
        val seas = listOf(
            q(18, -57, 19, 26), q(36, -60, 11, 10), q(-1, -45, 13, 12),   // Oceanus Procellarum, in three
            q(33, -16, 18.5, 18), q(28, 17.5, 11.5, 11.5), q(8.5, 31, 13.5, 11), q(17, 59, 9.5, 7.5), q(-8, 51, 9, 13), q(-15.2, 35.5, 5.6, 5.6),
            q(-21, -17, 11.5, 10), q(-24.4, -38.6, 6.5, 6.5), q(-10, -23, 6.5, 6), q(7.5, -31, 8.5, 6.5), q(13.3, 3.6, 4, 4),
            q(56, -25, 14, 3.4), q(57, 5, 14, 3.2), q(54, 30, 8, 3.4), q(54, -52, 8, 5),   // Frigoris and Sinus Roris
            q(44, -31.5, 4, 3.8), q(2.4, 1.7, 3, 2.6), q(11, -9, 4.6, 4), q(38, 29, 5, 3.6),
            q(1.3, 87.5, 6, 6), q(13.3, 86, 5, 6.5), q(57, 81.5, 4.6, 4.6), q(-39, 93, 9, 9),
            q(-19.4, -92.8, 5.4, 5.4), q(27.3, 148, 4.6, 4.6), q(-33.7, 163.5, 5.2, 4.4),
            q(19, 24, 6, 5), q(31, -38, 8, 7), q(-9, -34, 8, 6), q(1, 41, 6, 5), q(-6, 36, 5, 5), q(22, -33, 9, 6),   // where one sea runs into the next
        )
        for ((i, s) in seas.withIndex()) f.patches.add(Shape.blob(s[0], s[1], s[2] * 1.06, s[3] * 1.06, if (i % 3 == 1) blue else mare, lump = 0.11))
        // dark-floored craters: Plato, Grimaldi, Tsiolkovskiy
        val floors = listOf(q(51.6, -9.4, 1.7, 1.6), q(-5.2, -68.6, 2.8, 2.8), q(-20.4, 129.1, 2.4, 2.2))
        for (s in floors) f.patches.add(Shape.blob(s[0], s[1], s[2], s[3], tone(92, 92, 96), lump = 0.1, least = 0.7))
        f.smooth = Shape.regions(seas)
        // Tycho, Copernicus, Kepler, Aristarchus, Proclus, Langrenus, Giordano Bruno, Jackson
        val fresh = listOf(q(-43.3, -11.4, 1.4, 46), q(9.6, -20.1, 1.5, 17), q(8.1, -38, 0.6, 11), q(23.7, -47.4, 0.7, 8),
            q(16.1, 46.8, 0.5, 8), q(-8.9, 61.1, 2.1, 9), q(36, 103, 0.4, 16), q(22, -163, 1.2, 22))
        for (c in fresh) f.patches += Shape.rays(c[0], c[1], c[2], c[3], ray)
        f.rayed = 0.02
        f.inks = listOf(tone(236, 234, 226, 0.3), tone(84, 84, 88, 0.34), tone(0, 0, 0, 0.44), tone(255, 253, 246, 0.3))
        return f
    }

    fun marsFace(): BodyFace {
        // butterscotch dust, grey-brown basalt where the wind has swept it, white caps
        val basalt = tone(124, 82, 62); val dim = tone(150, 98, 70); val pale = tone(214, 156, 108); val ice = tone(242, 238, 230)
        val f = BodyFace(tone(196, 132, 88), Globe.Detail.DUST, 2)
        f.patches.add(Shape.band(-56, tone(170, 112, 78), wave = 5))        // Mare Australe's dusky collar
        f.patches.add(Shape.band(60, tone(164, 108, 76), wave = 5))         // Vastitas Borealis
        // bright ground: Hellas, Argyre, Arabia, Tharsis, Elysium, Amazonis
        val bright = listOf(q(-42, 70, 16, 11), q(-50, -43, 7, 6), q(20, 25, 17, 12), q(0, -110, 21, 18), q(25, 147, 9, 7), q(22, -160, 14, 10))
        for (s in bright) f.patches.add(Shape.blob(s[0], s[1], s[2], s[3], pale, lump = 0.2))
        // dark ground, by its old telescopic names: latitude, east longitude, half widths, turn
        val seas = listOf(
            q(9, 69, 6.5, 12, -8),      // Syrtis Major
            q(-14, 62, 8, 6, 0),        // Iapygia
            q(-8, 20, 15, 3.2, 6),      // Sinus Sabaeus
            q(-3, -1, 4.5, 3.4, 0),     // Sinus Meridiani
            q(-18, 105, 15, 6, -8),     // Mare Tyrrhenum
            q(-22, 140, 17, 6.5, -12),  // Mare Cimmerium
            q(-32, -155, 17, 5.5, 8),   // Mare Sirenum
            q(-25, -38, 14, 8.5, 0),    // Mare Erythraeum
            q(-13, -50, 8, 5.5, 0),     // Aurorae Sinus
            q(-8, -22, 5, 8.5, 0),      // Margaritifer Sinus
            q(-26, -88, 6.5, 4.2, 0),   // Solis Lacus
            q(46, -28, 13, 12, 0),      // Mare Acidalium
            q(30, -31, 5, 5.5, 0),      // Niliacus Lacus
            q(-30, 38, 10, 4.2, 10),    // Mare Serpentis
            q(-46, 40, 5, 9, 0),        // Hellespontus
        )
        for (s in seas) f.patches.add(Shape.blob(s[0], s[1], s[2], s[3], basalt, tilt = s[4], lump = 0.24))
        f.patches.add(Shape.blob(48, 115, 15, 8, dim, lump = 0.25))          // Utopia
        // Valles Marineris along the equator's south side, and the four great volcanoes
        f.patches.add(Shape.strip(listOf(q(-6, -100, 0.3), q(-8, -90, 0.7), q(-10, -80, 1), q(-12, -70, 1.4), q(-13.5, -60, 1.3), q(-14, -50, 1.1), q(-12, -43, 0.4)), tone(128, 82, 62), least = 5))
        val peaks = listOf(q(18.65, -133.8, 2.8, 2.8), q(11.9, -104.1, 1.7, 1.7), q(1.5, -113, 1.6, 1.6), q(-8.3, -120.1, 1.9, 1.9))
        for (s in peaks) {
            f.patches.add(Shape.blob(s[0], s[1], s[2] * 1.5, s[3] * 1.5, tone(206, 146, 100), lump = 0.1, least = 1.5))
            f.patches.add(Shape.blob(s[0], s[1], s[2] * 0.6, s[3] * 0.6, dim, lump = 0.1, least = 1.5))
        }
        f.patches.add(Shape.band(72, tone(138, 92, 70), wave = 3))          // the dark dunes round the north cap
        f.patches.add(Shape.band(80, ice, wave = 2.5))
        f.patches.add(Shape.blob(-86, -30, 7, 6, ice, lump = 0.25))         // the south cap sits off the pole
        f.smooth = Shape.regions(bright)
        f.rayed = 0.0
        f.inks = listOf(tone(224, 168, 120, 0.16), tone(104, 64, 48, 0.17), tone(40, 14, 6, 0.36), tone(255, 226, 196, 0.22))
        f.air = tone(226, 178, 140, 0.28); f.depth = 0.008
        f.haze = tone(232, 190, 150, 0.22); f.soft = true
        return f
    }

    fun jupiterFace(): BodyFace {
        // cream zones, red-brown belts, a salmon Great Red Spot
        val zone = tone(236, 226, 204); val eq = tone(232, 216, 182); val neb = tone(170, 114, 80); val seb = tone(180, 130, 98)
        val thin = tone(198, 164, 132); val high = tone(210, 198, 180); val polar = tone(156, 144, 130); val cap = tone(132, 122, 112)
        val grey = tone(124, 132, 146, 0.6); val white = tone(246, 240, 226); val barge = tone(118, 72, 52)
        val f = BodyFace(eq, Globe.Detail.STORMS, 3)
        // a faint dark line along the equator itself
        f.patches.add(Shape.strip((0..36).map { q(0.3 * sin(it.toDouble() * 1.7), it.toDouble() * 10, 1.4) }, tone(214, 194, 158), least = 8))
        val north: List<Triple<Double, RGBA, Double>> = listOf(Triple(7.0, neb, 0.9), Triple(17.5, zone, 0.8), Triple(24.0, thin, 0.5), Triple(28.0, zone, 0.4),
            Triple(36.0, thin, 0.5), Triple(40.0, high, 0.5), Triple(47.0, polar, 1.0), Triple(60.0, cap, 1.2))
        val south: List<Triple<Double, RGBA, Double>> = listOf(Triple(7.0, seb, 0.9), Triple(20.5, zone, 0.8), Triple(27.0, thin, 0.5), Triple(32.0, zone, 0.4),
            Triple(38.0, thin, 0.5), Triple(42.0, high, 0.5), Triple(49.0, polar, 1.0), Triple(62.0, cap, 1.2))
        for (b in north) f.patches.add(Shape.band(b.first, b.second, wave = b.third))
        // the belt's paler middle, so it reads as two dark edges
        val pale = (0..36).map { k -> val x = k.toDouble(); q(12.5 + 0.8 * sin(x), x * 10, 1.6) }
        f.patches.add(Shape.strip(pale, tone(186, 134, 98), least = 8))
        for (b in south) f.patches.add(Shape.band(-b.first, b.second, wave = b.third))
        val paleSouth = (0..36).map { k -> val x = k.toDouble(); q(-14 + 0.8 * cos(x * 1.3), x * 10, 2) }
        f.patches.add(Shape.strip(paleSouth, tone(196, 150, 116), least = 8))
        // blue-grey hot spots on the north belt's equator side, each trailing a festoon into the equatorial zone
        for (i in 0 until 11) {
            val l = i.toDouble() * 32.7 + 9
            f.patches.add(Shape.blob(7.6, l, 3.4, 1.1, grey, lump = 0.2, least = 2.5))
            f.patches.add(Shape.strip(listOf(q(7.2, l, 0.7), q(5.2, l - 4, 0.5), q(3.2, l - 10, 0.35), q(1.8, l - 18, 0.22), q(1.2, l - 26, 0.08)), grey, least = 6))
            f.patches.add(Shape.blob(4.5, l + 12, 5.5, 1.6, white.at(0.6), lump = 0.25, least = 3))
        }
        // brown barges in the north belt, white ovals south of the south temperate belt
        for (i in 0 until 7) f.patches.add(Shape.blob(15.6, i.toDouble() * 51 + 30, 2.6, 0.9, barge, lump = 0.1, least = 2))
        for (i in 0 until 8) f.patches.add(Shape.blob(-40.5, i.toDouble() * 37 + 70, 1.7, 1.4, white, lump = 0.08, least = 1.6))
        for (i in 0 until 5) f.patches.add(Shape.blob(41, i.toDouble() * 67 + 20, 1.5, 1.2, white, lump = 0.08, least = 1.6))
        // the Great Red Spot at 22 S in its pale hollow, with the churned wake west of it
        f.patches.add(Shape.blob(-21.5, 0, 10.5, 6.6, zone, lump = 0.06, least = 1.2))
        for ((i, w) in listOf(q(-16.5, -14.0), q(-14, -22), q(-17, -30), q(-13.5, -38), q(-16, -47), q(-14.5, -57)).withIndex()) {
            f.patches.add(Shape.blob(w[0], w[1], 4.2, 1.5, white.at(0.75), tilt = if (i % 2 == 0) 14 else -10, lump = 0.35, least = 2.5))
        }
        f.patches.add(Shape.blob(-22, 0, 7, 4.6, tone(204, 108, 78), lump = 0.04, least = 0.9))
        f.patches.add(Shape.blob(-22, 0.3, 4.2, 2.6, tone(188, 86, 62), lump = 0.06, least = 3))
        // Oval BA, the small pale-red spot farther south
        f.patches.add(Shape.blob(-33, 48, 3.6, 2.8, white, lump = 0.05, least = 1.6))
        f.patches.add(Shape.blob(-33, 48, 2.4, 1.8, tone(222, 164, 130), lump = 0.05, least = 2.4))
        f.belts = listOf(q(7, 17.5, 0.9), q(-20.5, -7, 0.9), q(-7, 7, 0.4), q(24, 28, 0.6), q(-32, -27, 0.6), q(47, 90, 0.55), q(-90, -49, 0.55))
        f.inks = listOf(tone(112, 72, 50, 0.24), tone(250, 242, 224, 0.26), tone(132, 78, 54, 0.5))
        f.haze = tone(60, 40, 28, 0.5); f.soft = true
        return f
    }

    fun saturnFace(): BodyFace {
        // pale gold, soft butterscotch bands, a grey-blue north with its hexagon
        val zone = tone(234, 214, 166); val eq = tone(240, 222, 178); val belt = tone(214, 188, 140); val mid = tone(222, 202, 158)
        val high = tone(200, 186, 150); val polar = tone(176, 172, 150); val dark = tone(146, 146, 132)
        val f = BodyFace(eq, Globe.Detail.STORMS, 3)
        val bands: List<Pair<Double, RGBA>> = listOf(9.0 to zone, 16.0 to belt, 23.0 to mid, 31.0 to belt, 38.0 to zone, 46.0 to high, 55.0 to mid, 63.0 to high, 72.0 to polar)
        for (s in doubleArrayOf(1.0, -1.0)) { for (b in bands) f.patches.add(Shape.band(s * b.first, b.second, wave = 0.3)) }
        // the hexagon at 78 N: a six-sided jet stream round a darker pole
        f.patches.add(patchHex(77.5, dark))
        f.patches.add(Shape.band(88.3, tone(104, 106, 100), least = 20))
        f.patches.add(Shape.band(-80, dark, wave = 0.6)); f.patches.add(Shape.band(-88.3, tone(110, 104, 92), least = 20))
        // The B ring is the brightest, the C ring and the Cassini Division thin and grey, the A ring cream with the
        // Encke gap near its edge. The edges are the ring module's own (Rings.saturn), so the rings drawn are the
        // rings flown through; the C, B and A rings are cut where their brightness steps. The Keeler gap is too
        // narrow to draw.
        val cream = tone(232, 216, 184); val grey = tone(160, 150, 134); val a = tone(214, 200, 172)
        fun band(key: String): Rings.Band = Rings.saturn.bands.first { it.key == key }
        val c = band("saturn.c"); val b = band("saturn.b"); val division = band("saturn.cassini")
        val inner = band("saturn.a.inner"); val outer = band("saturn.a.outer"); val rim = band("saturn.a.edge"); val strand = band("saturn.f")
        f.rings = listOf(
            Ring(c.inner, 84_000.0, grey.at(0.22), 0.1), Ring(84_000.0, c.outer, grey.at(0.36), 0.18),
            Ring(b.inner, 99_000.0, tone(208, 192, 160, 0.86), 0.7), Ring(99_000.0, 104_500.0, cream.at(0.95), 0.85),
            Ring(104_500.0, 110_000.0, tone(222, 206, 174, 0.95), 0.85), Ring(110_000.0, b.outer, tone(238, 224, 194, 0.98), 0.9),
            Ring(division.inner, division.outer, grey.at(0.14), 0.06),
            Ring(inner.inner, 127_500.0, a.at(0.82), 0.5), Ring(127_500.0, inner.outer, tone(204, 190, 164, 0.76), 0.45),
            Ring(outer.inner, rim.outer, a.at(0.72), 0.4), Ring(strand.inner, strand.outer, grey.at(0.4), 0.05),
        )
        f.belts = listOf(q(-90, 90, 0.22), q(38, 46, 0.4), q(-46, -38, 0.4))
        f.inks = listOf(tone(170, 140, 96, 0.14), tone(250, 240, 208, 0.16), tone(252, 248, 232, 0.4))
        f.haze = tone(70, 52, 30, 0.5); f.soft = true
        return f
    }

    /** Saturn's hexagon: the cap poleward of a latitude with six rounded corners. */
    fun patchHex(lat: Double, tone: RGBA): Patch {
        val pts = ArrayList<V>()
        for (i in 0 until 48) {
            val l = i.toDouble() * 7.5; val t = (l % 60 - 30) * Math.PI / 180
            // a hexagon's edge is nearer the middle than its corners
            pts.add(Shape.at(90 - (90 - lat) * min(1.12, cos(Math.PI / 6) / cos(t) * 1.06), l))
        }
        return Patch(tone, pts, V(0.0, 0.0, 1.0), (90 - lat) * 1.2 * Math.PI / 180, 8.0)
    }

    fun uranusFace(): BodyFace {
        // a pale cyan, brighter over the sunlit pole
        val f = BodyFace(tone(172, 220, 226), Globe.Detail.STREAKS, 3)
        f.patches.add(Shape.band(-20, tone(164, 214, 222), wave = 0.5)); f.patches.add(Shape.band(-50, tone(158, 208, 218), wave = 0.5))
        f.patches.add(Shape.band(24, tone(178, 224, 228), wave = 0.5)); f.patches.add(Shape.band(42, tone(188, 230, 232), wave = 0.6))
        f.patches.add(Shape.band(52, tone(200, 236, 236), wave = 0.6)); f.patches.add(Shape.band(68, tone(208, 240, 240), wave = 0.6))
        // the epsilon ring, the brightest of its thin dark rings, where the ring module has it: 58 km across, so a
        // hairline from anywhere but close in
        Rings.uranus.bands.firstOrNull { it.key == "uranus.epsilon" }?.let { e ->
            f.rings = listOf(Ring(e.inner, e.outer, tone(132, 136, 140, 0.7), 0.3))
        }
        f.inks = listOf(tone(120, 180, 196, 0.12), tone(232, 248, 250, 0.16), tone(244, 252, 252, 0.5))
        f.haze = tone(40, 86, 100, 0.5); f.soft = true
        return f
    }

    fun neptuneFace(): BodyFace {
        // a deep azure, with the Great Dark Spot at 22 S and its white companion cloud
        val dark = tone(38, 64, 148); val white = tone(232, 240, 252, 0.85)
        val f = BodyFace(tone(64, 106, 204), Globe.Detail.STREAKS, 3)
        f.patches.add(Shape.band(-8, tone(72, 116, 212), wave = 0.5)); f.patches.add(Shape.band(-40, tone(54, 92, 190), wave = 0.8))
        f.patches.add(Shape.band(-62, tone(62, 104, 200), wave = 0.8)); f.patches.add(Shape.band(-84, tone(96, 140, 222), wave = 0.4))
        f.patches.add(Shape.band(12, tone(60, 100, 198), wave = 0.5)); f.patches.add(Shape.band(34, tone(52, 90, 186), wave = 0.8)); f.patches.add(Shape.band(60, tone(58, 98, 194), wave = 0.8))
        f.patches.add(Shape.blob(-21, 30, 7, 3.4, dark, lump = 0.05, least = 0.9))
        f.patches.add(Shape.strip(listOf(q(-26.5, 22, 0.15), q(-27.3, 27, 0.5), q(-27.5, 32, 0.6), q(-27, 37, 0.4), q(-26, 41, 0.1)), white, least = 4))
        f.patches.add(Shape.blob(-54, 100, 2.6, 1.8, dark, lump = 0.05, least = 1.2)); f.patches.add(Shape.blob(-54, 100, 0.9, 0.7, white, least = 1.2))
        f.patches.add(Shape.blob(-42, 70, 2, 0.9, white, lump = 0.2, least = 1.2))   // the bright cloud called the Scooter
        for (s in listOf(q(27.0, 150.0, 14.0), q(25, 190, 9), q(-31, 250, 12), q(-33, 300, 8), q(29, 330, 10), q(-70, 180, 9))) {
            val lat = s[0]; val lon = s[1]; val len = s[2]
            f.patches.add(Shape.strip(listOf(q(lat, lon - len, 0.1), q(lat + 0.3, lon - len / 2, 0.4), q(lat, lon, 0.5), q(lat - 0.3, lon + len / 2, 0.35), q(lat, lon + len, 0.1)), white.at(0.7), least = 4))
        }
        f.inks = listOf(tone(34, 60, 150, 0.16), tone(150, 190, 250, 0.16), tone(236, 244, 255, 0.55))
        f.haze = tone(10, 22, 70, 0.55); f.soft = true
        return f
    }

    fun plutoFace(): BodyFace {
        // tan and peach, the pale heart at 180 E, the dark red-brown belt along the equator west of it, a yellower north
        val heart = tone(240, 230, 214); val east = tone(222, 206, 184); val macula = tone(88, 58, 50)
        val f = BodyFace(tone(190, 160, 132))
        f.patches.add(Shape.band(52, tone(206, 184, 148), wave = 5)); f.patches.add(Shape.band(74, tone(214, 190, 150), wave = 3))
        f.patches.add(Shape.band(-38, tone(170, 140, 118), wave = 5))
        // the dark belt: the longest macula first, then the smaller ones round the rest of the equator
        val dark = listOf(q(-8, 58, 27, 9, 4), q(-6, 108, 28, 10, -3), q(-10, 146, 11, 8, -20), q(-14, 222, 10, 6, 10),
            q(-12, 258, 11, 6, -8), q(-15, 302, 13, 6, 5), q(-9, 345, 9, 5, 0), q(-8, 18, 9, 6, 0))
        for (s in dark) f.patches.add(Shape.blob(s[0], s[1], s[2], s[3], macula, tilt = s[4], lump = 0.28))
        // the heart: the eastern lobe, then Sputnik Planitia's ice over it, narrowing to the south
        val lobe = listOf(q(22, 204, 13, 13), q(6, 199, 10, 10), q(-8, 193, 7, 8))
        for (e in lobe) f.patches.add(Shape.blob(e[0], e[1], e[2], e[3], east, lump = 0.12))
        val ice = listOf(q(25, 177, 15.5, 18), q(6, 180, 11, 12), q(-9, 183, 7, 9), q(-19, 186, 4, 6))
        for (i in ice) f.patches.add(Shape.blob(i[0], i[1], i[2], i[3], heart, lump = 0.06))
        f.smooth = Shape.regions(ice)
        f.rayed = 0.01
        f.inks = listOf(tone(236, 224, 204, 0.28), tone(96, 66, 56, 0.28), tone(20, 8, 4, 0.4), tone(255, 244, 226, 0.26))
        f.air = tone(120, 150, 220, 0.25); f.depth = 0.012
        return f
    }

    // ---- the Earth

    /**
     * The Earth's coasts: each ring is its kind, its number of points, then each point's latitude and longitude in
     * hundredths of a degree, north and east positive, its inside on the left as seen from above.
     */
    val earthRings: ShortArray by lazy { shortTable("earth_rings.txt") }

    /** The Earth's coasts as loops in its own frame. */
    val earth: List<EarthRing> by lazy {
        val t = earthRings
        val out = ArrayList<EarthRing>()
        var i = 0
        while (i + 1 < t.size) {
            val kind = t[i].toInt(); val n = t[i + 1].toInt()
            val pts = ArrayList<V>(n)
            for (k in 0 until n) pts.add(Shape.at(t[i + 2 + 2 * k].toDouble() / 100, t[i + 3 + 2 * k].toDouble() / 100))
            val p = Shape.patch(RGBA.rgb(0, 0, 0), pts, 0.7)
            if (kind == 2) { p.centre = V(0.0, 0.0, -1.0); p.reach = 30 * Math.PI / 180 }
            out.add(EarthRing(kind, p))
            i += 2 + 2 * n
        }
        out
    }

    /** Land or sea for every half degree, from the coasts: a bit for each, west to east in rows from the south. */
    val landMask: LongArray by lazy {
        val t = earthRings
        val w = 720; val hgt = 360
        val bits = LongArray(w * hgt / 64 + 1)
        var i = 0
        val cols = Array(w) { ArrayList<Double>() }
        while (i + 1 < t.size) {
            val kind = t[i].toInt(); val n = t[i + 1].toInt()
            for (c in 0 until w) cols[c].clear()
            for (k in 0 until n) {
                val j = (k + 1) % n
                val la = t[i + 2 + 2 * k].toDouble() / 100; val lo = t[i + 3 + 2 * k].toDouble() / 100
                val lb = t[i + 2 + 2 * j].toDouble() / 100
                var lp = t[i + 3 + 2 * j].toDouble() / 100
                // the ring about the pole closes across the antimeridian
                if (lp - lo > 180) lp -= 360 else if (lp - lo < -180) lp += 360
                if (lo == lp) continue
                val from = min(lo, lp); val to = max(lo, lp)
                var c = ceil((from + 180) * 2 - 0.5).toInt()
                while ((c.toDouble() + 0.5) / 2 - 180 < to) {
                    val x = (c.toDouble() + 0.5) / 2 - 180
                    cols[((c % w) + w) % w].add(la + (lb - la) * (x - lo) / (lp - lo))
                    c += 1
                }
            }
            for (c in 0 until w) {
                val ys = ArrayList(cols[c].sorted())
                if (kind == 2) ys.add(0, -90.0)
                var k = 0
                while (k + 1 < ys.size) {
                    val r0 = max(0, ceil((ys[k] + 90) * 2 - 0.5).toInt()); val r1 = min(hgt - 1, floor((ys[k + 1] + 90) * 2 - 0.5).toInt())
                    if (r0 <= r1) {
                        for (r in r0..r1) {
                            val bit = r * w + c
                            // a lake takes the land back out
                            if (kind == 3) bits[bit / 64] = bits[bit / 64] and (1L shl (bit % 64)).inv()
                            else bits[bit / 64] = bits[bit / 64] or (1L shl (bit % 64))
                        }
                    }
                    k += 2
                }
            }
            i += 2 + 2 * n
        }
        bits
    }

    /** The ground's color over the land, laid inside the coasts: deserts, forests, the cold north. */
    val earthGround: List<Patch> by lazy {
        // tan desert, dark green forest, olive and brown elsewhere
        val sand = tone(204, 178, 130); val forest = tone(52, 88, 54); val taiga = tone(66, 92, 66); val tundra = tone(140, 136, 110)
        val rock = tone(150, 132, 104); val steppe = tone(150, 146, 96); val dune = tone(214, 186, 132); val stone = tone(176, 150, 112)
        val out = ArrayList<Patch>()
        out.add(Shape.band(64, tundra, wave = 3))
        val woods = listOf(q(57, -100, 28, 7), q(60, 45, 24, 6.5), q(60, 105, 34, 7.5), q(48, -122, 5, 8), q(46, -72, 9, 6))
        for (s in woods) out.add(Shape.blob(s[0], s[1], s[2], s[3], taiga, lump = 0.2))
        val jungle = listOf(q(-4, -62, 15, 10), q(0, 21, 10, 6.5), q(6, -4, 9, 3), q(2, 108, 17, 8), q(-5, 142, 7, 4), q(17, -92, 6, 4), q(22, 96, 8, 7), q(-20, 47, 3, 6))
        for (s in jungle) out.add(Shape.blob(s[0], s[1], s[2], s[3], forest, lump = 0.22))
        // grassland and dry bush: the Sahel and East Africa, southern Africa, the steppe, the prairie, the pampas
        // and the cerrado, India's plateau, Australia's fringe, the Mediterranean's shores
        val grass = listOf(q(13, 10, 26, 4.5), q(3, 38, 6, 9), q(-17, 25, 9, 8), q(49, 62, 24, 5), q(41, -100, 6, 9), q(-33, -62, 6, 6),
            q(-12, -46, 8, 8), q(19, 77, 6, 7), q(-22, 134, 19, 11), q(38, 2, 24, 4.5), q(38, 36, 8, 4))
        for (s in grass) out.add(Shape.blob(s[0], s[1], s[2], s[3], steppe, lump = 0.22))
        // the Sahara, Arabia, Iran to the Thar, the Central Asian deserts and the Gobi, Australia's interior, the
        // Kalahari and Namib, the Atacama and Patagonia, the Sonoran and Great Basin, the Horn of Africa
        val dry = listOf(q(23, 8, 23, 8), q(22.5, 46, 9, 8.5), q(30, 60, 10, 5), q(41, 62, 9, 4.5), q(41, 92, 17, 5), q(-25, 131, 14, 7.5),
            q(-23, 19, 6, 7), q(-24, -69, 2.2, 8), q(-42, -68, 3.5, 8), q(31, -110, 7.5, 6), q(8, 47, 5, 6))
        for (s in dry) out.add(Shape.blob(s[0], s[1], s[2], s[3], sand, lump = 0.26))
        // inside the deserts: seas of paler sand, and the dark rock of the Ahaggar, Tibesti and the Hejaz
        val ergs = listOf(q(27, 2, 6, 3), q(25, 22, 7, 5), q(19, -8, 6, 3), q(20, 50, 5, 3.5), q(39, 82, 6, 2), q(-25, 137, 4, 3), q(-24, 125, 5, 3))
        for (s in ergs) out.add(Shape.blob(s[0], s[1], s[2], s[3], dune, lump = 0.3, least = 2))
        val massifs = listOf(q(23, 6, 3.5, 2.5), q(20.5, 18, 2.8, 2.2), q(17, 9, 2, 2.5), q(24, 40, 2, 5), q(31, 55, 5, 2.5), q(-23, 119, 3, 2), q(15, 30, 4, 3))
        for (s in massifs) out.add(Shape.blob(s[0], s[1], s[2], s[3], stone, lump = 0.3, least = 2))
        // high ground: Tibet, the Andes, the Rockies
        out.add(Shape.blob(33, 88, 10, 4, rock, lump = 0.2))
        out.add(Shape.strip(listOf(q(8, -76, 0.8), q(-5, -78.5, 1.1), q(-16, -70, 1.5), q(-28, -68.5, 1.2), q(-40, -71, 0.8)), rock, least = 6))
        out.add(Shape.strip(listOf(q(60, -128, 1.2), q(50, -117, 1.8), q(40, -108, 2.2), q(33, -106, 1.2)), rock, least = 6))
        out
    }

    fun earthFace(): BodyFace {
        // deep blue ocean, white cloud and ice, a thin blue limb
        val cloud = tone(250, 250, 250, 0.8); val ice = tone(240, 244, 246)
        val f = BodyFace(tone(22, 54, 112), Globe.Detail.EARTH, 2)
        // sea ice over the Arctic Ocean; the Antarctic's ice is its land
        f.patches.add(Shape.band(77, ice, wave = 3))
        // the weather: a broken line of storms along the wet belt, and the comma of a low every so often along each
        // hemisphere's storm track
        for (i in 0 until 30) {
            val z = Shape.seed(i.toDouble(), 3)
            if (Shape.unit(z, 0) < 0.3) continue
            val l = i.toDouble() * 12 + Shape.unit(z, 12) * 8
            f.over.add(Shape.blob(6 + (Shape.unit(z, 24) - 0.5) * 7, l, 3 + 5 * Shape.unit(z, 36), 1.2 + 1.6 * Shape.unit(z, 48), cloud, tilt = (Shape.unit(z, 30) - 0.5) * 30, lump = 0.4, least = 1.6))
        }
        for (i in 0 until 22) {
            val z = Shape.seed(i.toDouble(), 11); val s = if (i % 2 == 0) 1.0 else -1.0
            val lat = s * (42 + 20 * Shape.unit(z, 0)); val lon = i.toDouble() * 16.4 + 30 * Shape.unit(z, 12); val size = 5 + 5 * Shape.unit(z, 24)
            val p = Shape.at(lat, lon)
            // the cloud winds in toward the low, anticlockwise in the north and clockwise in the south, its tail
            // trailing toward the equator and the west
            val line = ArrayList<DoubleArray>()
            for (k in 0..9) {
                val t = k.toDouble() / 9; val a = (0.4 + 4.4 * t) * s + 2 * Shape.unit(z, 36); val far = size * (0.25 + 1.5 * t)
                val pt = Shape.off(p, far * cos(a) * 1.5, far * sin(a) * 0.8)
                line.add(doubleArrayOf(asin(max(-1.0, min(1.0, pt.z))) * 180 / Math.PI, atan2(pt.y, pt.x) * 180 / Math.PI, size * (0.3 - 0.2 * t) * (if (k == 0) 0.5 else 1.0)))
            }
            f.over.add(Shape.strip(line, cloud, least = 3))
            f.over.add(Shape.blob(lat, lon, size * 0.5, size * 0.42, cloud, lump = 0.4, least = 2))
        }
        // the grey decks off the west coasts: Peru, Namibia, California, and the Southern Ocean's
        val decks = listOf(q(-20, -84, 9, 9), q(-17, 4, 8, 8), q(27, -128, 8, 7), q(-56, 20, 16, 4), q(-58, 110, 18, 4), q(-57, -130, 20, 4.5), q(48, -170, 14, 5), q(52, -32, 10, 4))
        for (s in decks) f.over.add(Shape.blob(s[0], s[1], s[2], s[3], cloud.at(0.55), lump = 0.4, least = 2))
        f.inks = listOf(tone(46, 44, 28, 0.2), tone(226, 212, 176, 0.18), tone(250, 250, 250, 0.72))
        f.air = tone(96, 156, 255, 0.55); f.depth = 0.009
        f.haze = tone(120, 176, 255, 0.42); f.soft = true
        return f
    }

    // ---- the poles

    /**
     * Each body's north pole in the flight's frame, from Astronomy Engine's rotation axes (the Earth's is the J2000
     * equator's own). A pole moves too little in a lifetime to ask again.
     */
    val poles: List<V> by lazy {
        Orb.entries.map { o ->
            val ct = cos(Transit.tilt); val st = sin(Transit.tilt)
            fun ecliptic(x: Double, y: Double, z: Double): V = V(x, y * ct + z * st, -y * st + z * ct).unit(Transit.north)
            val body: AstroBody? = when (o) {
                Orb.SUN -> AstroBody.Sun
                Orb.MERCURY -> AstroBody.Mercury
                Orb.VENUS -> AstroBody.Venus
                Orb.EARTH -> null
                Orb.MOON -> AstroBody.Moon
                Orb.MARS -> AstroBody.Mars
                Orb.JUPITER -> AstroBody.Jupiter
                Orb.SATURN -> AstroBody.Saturn
                Orb.URANUS -> AstroBody.Uranus
                Orb.NEPTUNE -> AstroBody.Neptune
                Orb.PLUTO -> AstroBody.Pluto
            }
            val axis = if (body == null) null else try { rotationAxis(body, Time.fromMillisecondsSince1970(1_797_206_400_000L)).north } catch (_: Exception) { null }
            if (axis == null) ecliptic(0.0, 0.0, 1.0) else ecliptic(axis.x, axis.y, axis.z)
        }
    }
}

/** Each Orb's face, in the Orbs' order. */
internal val Transit.faces: List<BodyFace> get() = Faces.all
internal val Transit.sunStops: List<Pair<Double, RGBA>> get() = Faces.sunStops
internal val Transit.earthRings: ShortArray get() = Faces.earthRings
internal val Transit.earth: List<EarthRing> get() = Faces.earth
internal val Transit.landMask: LongArray get() = Faces.landMask
internal val Transit.earthGround: List<Patch> get() = Faces.earthGround
internal val Transit.poles: List<V> get() = Faces.poles

/** Whether a place on the Earth is land (ice counts), to the half degree the coast table allows. */
internal fun Transit.isLand(lat: Double, lon: Double): Boolean {
    var l = lon % 360
    if (l < -180) l += 360 else if (l >= 180) l -= 360
    val c = max(0, min(719, ((l + 180) * 2).toInt())); val r = max(0, min(359, ((lat + 90) * 2).toInt()))
    val bit = r * 720 + c
    return (Faces.landMask[bit / 64] ushr (bit % 64)) and 1L == 1L
}
