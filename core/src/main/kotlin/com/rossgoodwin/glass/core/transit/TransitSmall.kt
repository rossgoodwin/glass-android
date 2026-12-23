package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/*
 * The small things in the view ahead: the faces of the moons and the charted asteroids, and the belt's dust. From
 * TransitSmall.swift.
 *
 * A moon or an asteroid is drawn with the same machinery as a planet (TransitBodies.kt): a lit sphere in its real
 * place, cratered close in. What is its own is a tone, from its real color and how much light it throws back, and
 * for a few a mark or two: Io's sulfur, Europa's lines, Titan's orange haze, Iapetus's dark leading half, Triton's
 * pink, Charon's red pole, the bright spot on Ceres. Every moon here keeps one face to its planet, so a moon's frame
 * has its prime direction toward the planet and its pole along its orbit's own. An asteroid's pole is taken as the
 * ecliptic's.
 *
 * The dust is scenery: real orbits drawn as faint points, with no size and nothing to hit. Its places are worked out
 * apart from the frame and handed in (PictureDust), because the belt moves slowly and a frame must not wait on six
 * thousand orbits.
 */

internal object SmallFaces {
    private fun tone(r: Int, g: Int, b: Int, a: Number = 1): RGBA = Transit.tone(r, g, b, a)

    /** A cratered face of one tone: the rims lighter, the floors darker, as the Moon's are. */
    fun plain(base: RGBA, craters: Double = 1.0): BodyFace {
        val f = BodyFace(base)
        f.inks = listOf(tone(244, 240, 232, 0.26 * craters), tone(40, 38, 36, 0.3 * craters), tone(0, 0, 0, 0.42 * craters), tone(255, 252, 244, 0.24 * craters))
        f.rayed = 0.02
        return f
    }

    /**
     * The moons' faces, in the table's order. After natural-color pictures from Voyager, Galileo, Cassini and New
     * Horizons, and each moon's geometric albedo from JPL's satellite physical parameters.
     */
    val moonFaces: List<BodyFace> by lazy {
        Moons.all.map { m ->
            when (m.name) {
                "Phobos", "Deimos" -> plain(tone(104, 94, 86))
                "Io" -> {
                    // sulfur yellow, with orange round the volcanoes, pale frost, and dark lava lakes; hardly a crater on it
                    val f = plain(tone(226, 206, 112), craters = 0.25)
                    val marks: List<Pair<DoubleArray, RGBA>> = listOf(
                        q(-18, 104, 16, 15) to tone(226, 142, 72), q(-18, 104, 5, 5) to tone(60, 44, 34),        // Pele's ring and its vent
                        q(13, 51, 6, 12) to tone(70, 52, 40),                                                   // Loki
                        q(40, -30, 20, 14) to tone(240, 232, 190), q(-35, -120, 24, 14) to tone(238, 228, 184),    // frost plains
                        q(20, 150, 12, 9) to tone(212, 128, 66), q(-50, 30, 14, 10) to tone(206, 150, 80), q(60, 110, 16, 9) to tone(196, 164, 92),
                        q(5, -70, 4, 4) to tone(64, 48, 38), q(-25, -40, 3.5, 3.5) to tone(64, 48, 38), q(45, 80, 3, 3) to tone(64, 48, 38),
                    )
                    for ((k, c) in marks) f.patches.add(Shape.blob(k[0], k[1], k[2], k[3], c, lump = 0.25, least = 1.2))
                    f.patches.add(Shape.band(68, tone(186, 150, 96), wave = 4)); f.patches.add(Shape.band(-68, tone(186, 150, 96), wave = 4))
                    f
                }
                "Europa" -> {
                    // white ice gone a little tan, crossed by long brown lines, and smooth
                    val f = plain(tone(232, 222, 204), craters = 0.15)
                    f.patches.add(Shape.blob(-5, -90, 48, 34, tone(208, 186, 156), lump = 0.3))   // the browner trailing half
                    val brown = tone(158, 116, 84, 0.55)
                    val lines: List<List<DoubleArray>> = listOf(
                        listOf(q(-40, -160, 0.5), q(-22, -120, 0.7), q(-4, -80, 0.7), q(16, -40, 0.7), q(30, 0, 0.5)),
                        listOf(q(50, -140, 0.5), q(30, -100, 0.7), q(6, -62, 0.7), q(-18, -30, 0.6), q(-36, 10, 0.5)),
                        listOf(q(-10, 20, 0.5), q(8, 60, 0.6), q(20, 100, 0.6), q(26, 140, 0.5)),
                        listOf(q(-60, 60, 0.5), q(-34, 96, 0.6), q(-8, 128, 0.6), q(18, 166, 0.5)),
                        listOf(q(64, 30, 0.4), q(44, 70, 0.6), q(30, 112, 0.5)),
                    )
                    for (l in lines) f.patches.add(Shape.strip(l, brown, least = 5))
                    f
                }
                "Ganymede" -> {
                    // dark old ground and paler grooved ground, about half each
                    val f = plain(tone(150, 138, 124))
                    for (k in listOf(q(20.0, -40.0, 34.0, 26.0), q(-30, 60, 30, 22), q(35, 140, 26, 20), q(-45, -130, 30, 20))) {
                        f.patches.add(Shape.blob(k[0], k[1], k[2], k[3], tone(112, 100, 90), lump = 0.3))
                    }
                    f.patches.add(Shape.band(62, tone(198, 194, 188), wave = 5)); f.patches.add(Shape.band(-62, tone(198, 194, 188), wave = 5))
                    f
                }
                "Callisto" -> plain(tone(98, 88, 78), craters = 1.2)
                "Mimas" -> plain(tone(196, 196, 196))
                "Enceladus" -> plain(tone(246, 248, 250), craters = 0.4)
                "Tethys" -> plain(tone(226, 226, 224))
                "Dione" -> plain(tone(204, 204, 204))
                "Rhea" -> plain(tone(198, 196, 192))
                "Titan" -> {
                    // nothing of its ground shows: orange haze to the limb, a thin blue-violet layer standing off it
                    val f = BodyFace(tone(222, 164, 84), Globe.Detail.HAZE, 2)
                    f.patches.add(Shape.band(48, tone(206, 146, 74), wave = 3)); f.patches.add(Shape.band(-52, tone(230, 176, 96), wave = 3))
                    f.inks = listOf(tone(196, 134, 66, 0.18), tone(240, 192, 118, 0.2))
                    f.air = tone(150, 140, 220, 0.5); f.depth = 0.05
                    f.haze = tone(150, 92, 40, 0.45); f.soft = true
                    f
                }
                "Hyperion" -> plain(tone(176, 156, 130))
                "Iapetus" -> {
                    // two-toned: bright ice, and the dark leading half (Cassini Regio), which faces the way it goes round
                    val f = plain(tone(214, 208, 198))
                    f.patches.add(Shape.blob(0, -90, 82, 58, tone(60, 50, 42), lump = 0.16))
                    f
                }
                "Phoebe" -> plain(tone(80, 76, 72))
                "Miranda" -> plain(tone(178, 180, 182))
                "Ariel" -> plain(tone(190, 188, 184))
                "Umbriel" -> plain(tone(112, 112, 114))
                "Titania" -> plain(tone(162, 156, 150))
                "Oberon" -> plain(tone(148, 140, 134))
                "Proteus" -> plain(tone(98, 96, 94))
                "Triton" -> {
                    // pink nitrogen and methane frost over the south, a greyer, bluer north
                    val f = plain(tone(226, 198, 190), craters = 0.3)
                    f.patches.add(Shape.band(8, tone(188, 196, 198), wave = 6))
                    f.patches.add(Shape.band(-40, tone(238, 206, 198), wave = 5))
                    f
                }
                "Nereid" -> plain(tone(150, 150, 150))
                "Charon" -> {
                    // grey, with the dark red cap over its north pole
                    val f = plain(tone(152, 148, 144))
                    f.patches.add(Shape.band(66, tone(112, 70, 60), wave = 6))
                    f
                }
                else -> plain(tone(150, 146, 140))
            }
        }
    }

    /**
     * The asteroids' faces, in the table's order. Ceres is dark with its one bright spot (Occator's salts); Vesta is
     * the bright one; the rest are told apart only by how dark they are, which here is drawn from the body's number,
     * since the table carries no colors.
     */
    val minorFaces: List<BodyFace> by lazy {
        Belt.minors.map { m ->
            when (m.number) {
                1 -> {
                    val f = plain(tone(112, 110, 106))
                    f.patches.add(Shape.blob(19.8, -120.7, 1.6, 1.6, tone(240, 240, 236), lump = 0.1, least = 0.8))
                    f
                }
                4 -> {
                    val f = plain(tone(186, 176, 160))
                    f.patches.add(Shape.band(-58, tone(160, 152, 140), wave = 8))    // the great southern basin
                    f
                }
                else -> {
                    val k = ((m.number.toULong() * 0x9E37_79B9_7F4A_7C15uL) shr 56).toLong().toDouble() / 255
                    plain(tone((92 + 62 * k).toInt(), (88 + 54 * k).toInt(), (84 + 44 * k).toInt()))
                }
            }
        }
    }
}

/** How a body looks. */
internal fun Transit.face(b: Body): BodyFace = when (b) {
    is Body.OfOrb -> Faces.all[b.o.ordinal]
    is Body.OfMoon -> SmallFaces.moonFaces[b.moon.index]
    is Body.OfMinor -> SmallFaces.minorFaces[b.minor.index]
}

/**
 * A body's north pole in the flight's frame. A ringed planet's is the ring plane's own (Rings), so the rings a craft
 * sees are the rings it flies through.
 */
internal fun Transit.pole(b: Body): V = when (b) {
    is Body.OfOrb -> {
        val r = Rings.of(b.o)
        if (r != null && !r.faint) r.pole else Faces.poles[b.o.ordinal]
    }
    is Body.OfMoon -> Moons.orbits[b.moon.index].pole
    is Body.OfMinor -> north
}

/** The fine detail's seed: each body's own. */
internal fun Transit.seed(b: Body): ULong = when (b) {
    is Body.OfOrb -> (b.o.ordinal + 1).toULong() * 0x2545_F491_4F6C_DD1DuL
    is Body.OfMoon -> b.moon.code.toULong() * 0x2545_F491_4F6C_DD1DuL
    is Body.OfMinor -> (1_000_000 + b.minor.number).toULong() * 0x2545_F491_4F6C_DD1DuL
}

/**
 * The belt's dust at one moment, ready to draw: every point's place, and how bright it is for its size and its
 * distance from the Sun. Making one works out every point's orbit, so it is made off the frame's path and handed to
 * `Picture.draw` in its Options; between refreshes the dust stands still. (Swift's Picture.Dust.)
 */
class PictureDust(
    /** The moment the places are for. */
    val t: Double,
) {
    internal val x: DoubleArray
    internal val y: DoubleArray
    internal val z: DoubleArray
    /** 10^(-0.4 H) over the square of the distance from the Sun in au: the light a point throws back. */
    internal val gain: DoubleArray
    val count: Int get() = x.size

    init {
        val places = Belt.dustPlaces(t); val dust = Belt.dust
        x = DoubleArray(places.size) { places[it].x }; y = DoubleArray(places.size) { places[it].y }; z = DoubleArray(places.size) { places[it].z }
        gain = DoubleArray(places.size) { i ->
            val r = places[i].length / Transit.au
            10.0.pow(-0.4 * dust.h(i)) / max(r * r, 1e-6)
        }
    }

    /**
     * Whether the dust is due to be worked out again for a craft at `at` at the moment `t`: every ten minutes of the
     * flight's clock, and every minute while the craft is inside the belt.
     */
    fun stale(t: Double, at: V): Boolean = abs(t - this.t) >= (if (Belt.inZone(at)) 60 else 600)
}

internal class DustTier(val magnitude: Double, val r: Double, val a: Double)

/**
 * The faintest magnitude a dust point is drawn at, and the two steps above it where it is drawn stronger. Far beyond
 * what an eye would see (6.5): the belt is drawn to be seen, as the Milky Way's dots are.
 */
internal const val dustFaintest = 19.0
internal val dustTiers: List<DustTier> = listOf(DustTier(13.0, 0.9, 0.6), DustTier(16.0, 0.75, 0.42), DustTier(dustFaintest, 0.6, 0.28))
/** The most dust points in one frame, brightest for their size first. */
internal const val dustCap = 3000

/**
 * The dust in the view: each point where the craft's speed puts it, in one of three strengths by how bright it would
 * be from here. One pass over plain numbers, with a point behind the window or too faint dropped before anything
 * else is worked out for it.
 */
internal fun Picture.dust(g: Pict, view: View, dust: PictureDust, look: Look) {
    val at = view.at; val nose = view.nose; val right = view.right; val up = view.up
    val beta = view.beta; val gamma = view.gamma; val focal = view.focal; val cx = view.cx; val cy = view.cy
    val corner = sqrt(cx * cx + cy * cy) + 2
    val edge = max(View.near, focal / sqrt(focal * focal + corner * corner))
    // the cone that holds the screen, turned back through the aberration to true directions
    val least = (edge - beta) / (1 - beta * edge)
    // flux in the units of `gain` at each tier's magnitude, with the distance in km
    val au2 = Transit.au * Transit.au
    val limits = DoubleArray(dustTiers.size) { 10.0.pow(-0.4 * dustTiers[it].magnitude) / au2 }
    val paths = Array(dustTiers.size) { GPath() }
    var drawn = 0
    val n = dust.count; val faintest = limits[limits.size - 1]
    val xs = dust.x; val ys = dust.y; val zs = dust.z; val gs = dust.gain
    for (i in 0 until n) {
        val dx = xs[i] - at.x; val dy = ys[i] - at.y; val dz = zs[i] - at.z
        val d2 = dx * dx + dy * dy + dz * dz
        val flux = gs[i]
        if (flux < faintest * d2) continue
        val along = dx * nose.x + dy * nose.y + dz * nose.z
        // outside the cone: the cosine compared by its square, with its sign kept
        if (if (least >= 0) (along <= 0 || along * along < least * least * d2) else (along < 0 && along * along > least * least * d2)) continue
        val inv = 1 / sqrt(d2); val mu = along * inv
        val k = 1 + beta * mu; val zz = (mu + beta) / k
        if (zz <= View.near) continue
        val s = focal * inv / (gamma * k * zz)
        val px = cx + (dx * right.x + dy * right.y + dz * right.z) * s
        val py = cy - (dx * up.x + dy * up.y + dz * up.z) * s
        if (px < -1 || px > view.w + 1 || py < -1 || py > view.h + 1) continue
        val tier = if (flux >= limits[0] * d2) 0 else (if (flux >= limits[1] * d2) 1 else 2)
        paths[tier].circle(px, py, dustTiers[tier].r)
        drawn += 1
        if (drawn >= dustCap) break
    }
    for (i in dustTiers.indices.reversed()) { if (!paths[i].isEmpty) g.fill(paths[i], look.cur.at(dustTiers[i].a)) }
}
