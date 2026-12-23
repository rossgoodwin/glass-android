package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The rings of the four giant planets, as figures: where each band lies, how much it hides, how much matter a path
 * through it sweeps. From TransitRings.swift. Saturn's and Uranus's are drawn and felt; Jupiter's and Neptune's are
 * dust. Where a band is marked approximate, some figure is a textbook's round one and not a table's.
 */
class Rings(
    val planet: Orb,
    /** The ring plane's north pole, one long, in the flight's frame: the planet's IAU north pole. */
    val pole: V,
    /** From the inside out. Bands never overlap; between some of them there is nothing. */
    val bands: List<Band>,
) {
    /** One ring, or one gap in a ring: an annulus in the planet's ring plane. */
    data class Band(
        /** A stable name for code and saved flights: "saturn.b", "uranus.epsilon". */
        val key: String,
        /** Its name. Data, not a word of the app's. */
        val name: String,
        /** Inner and outer edges, km from the planet's middle. */
        val inner: Double, val outer: Double,
        /** Normal optical depth: the figure used, and the range on record. */
        val depth: Double, val depths: ClosedFloatingPointRange<Double>,
        /** Surface mass density, kg/m^2: the figure used, and the range on record. */
        val density: Double, val densities: ClosedFloatingPointRange<Double>,
        /** The smallest and largest pieces, radius in meters. Between them the count falls as radius cubed. */
        val grains: ClosedFloatingPointRange<Double>,
        /** A cleared lane inside a ring: nearly empty. */
        val gap: Boolean,
        /** Too thin to see or to matter: dust. */
        val faint: Boolean,
        /** Some figure here is a round one. */
        val approximate: Boolean,
    ) {
        val width: Double get() = outer - inner

        /** The typical piece, radius in meters: the size that carries the ring's area, (max - min) / ln(max / min). */
        val grain: Double get() { val lo = grains.start; val hi = grains.endInclusive; return if (hi > lo) (hi - lo) / ln(hi / lo) else lo }

        /** How much of what lies behind it the band hides, seen square on: 1 - exp(-depth). For the picture. */
        val opacity: Double get() = 1 - exp(-depth)

        /** The same seen on a slant, the line of sight `tilt` degrees out of the ring plane. */
        fun opacity(tilt: Double): Double = covered(sin(abs(tilt) * Math.PI / 180))

        /**
         * The part of a straight path's cross-section that meets ring matter: 1 - exp(-depth / cos), where cos is
         * the cosine of the angle between the path and the ring plane's pole (1 for straight through).
         */
        fun covered(cosIncidence: Double = 1.0): Double = 1 - exp(-depth / max(1e-6, abs(cosIncidence)))

        /** The matter a path sweeps going through, kg on each square meter of its cross-section: density / cos. */
        fun column(cosIncidence: Double = 1.0): Double = density / max(1e-6, abs(cosIncidence))

        /** That column as a part of the craft's own areal density (kg/m^2): the craft is spent when the parts of everything it has swept add up to one. */
        fun swept(cosIncidence: Double = 1.0, areal: Double = Wreck.craftAreal): Double = column(cosIncidence) / max(1e-9, areal)

        /** How many pieces with a radius over `size` meters lie on each square meter of the ring, seen square on. */
        fun count(largerThan: Double): Double {
            val lo = grains.start; val hi = grains.endInclusive
            if (hi <= lo) return if (largerThan < lo) depth / (Math.PI * lo * lo) else 0.0
            if (largerThan >= hi) return 0.0
            val s = max(largerThan, lo)
            return depth / (Math.PI * ln(hi / lo)) * (1 / (s * s) - 1 / (hi * hi)) / 2
        }

        /** How many pieces over `size` meters a craft with a frontal area of `area` square meters meets on the way through, on average. */
        fun strikes(largerThan: Double, area: Double, cosIncidence: Double = 1.0): Double =
            count(largerThan) * area / max(1e-6, abs(cosIncidence))

        /** The chance of meeting at least one: 1 - exp(-strikes). */
        fun meeting(largerThan: Double, area: Double, cosIncidence: Double = 1.0): Double =
            1 - exp(-strikes(largerThan, area, cosIncidence))

        companion object {
            /**
             * The radius, meters, of a ball of ring ice whose own column through its middle matches the craft's
             * areal density: the smallest single piece that ends the craft by itself. Ring ice is taken at
             * 900 kg/m^3, solid.
             */
            fun fatalGrain(areal: Double = Wreck.craftAreal): Double = areal / (2 * ice)
        }
    }

    /** Where a path went through a ring. */
    data class Crossing(
        /** The place, km, in the flight's frame. */
        val at: V,
        /** How far along the path it is, 0 at the start to 1 at the end. */
        val part: Double,
        /** How far from the planet's middle, km. */
        val radius: Double,
        /** The band or gap it went through. */
        val band: Band,
        /** The cosine of the angle between the path and the ring plane's pole. */
        val cosIncidence: Double,
        /** True when the path went from the north side to the south. */
        val southward: Boolean,
    ) {
        /** The band's figures at this crossing's slant. */
        val covered: Double get() = band.covered(cosIncidence)
        val column: Double get() = band.column(cosIncidence)
        fun swept(areal: Double = Wreck.craftAreal): Double = band.swept(cosIncidence, areal)
        fun strikes(largerThan: Double, area: Double): Double = band.strikes(largerThan, area, cosIncidence)
    }

    /** True when every band is faint: Jupiter's and Neptune's. */
    val faint: Boolean get() = bands.all { it.faint }
    /** The bands worth drawing and worth a hit test. */
    val seen: List<Band> = bands.filter { !it.faint }
    /** The inner and outer edges of the whole system, km. */
    val inner: Double get() = bands.firstOrNull()?.inner ?: 0.0
    val outer: Double get() = bands.lastOrNull()?.outer ?: 0.0

    /**
     * How far the ring plane is tipped toward a viewer, degrees: the viewer's latitude over the plane, from where
     * the viewer is with the planet's middle taken away. 0 is edge on, 90 looking down the pole; positive when the
     * viewer sees the north face.
     */
    fun tilt(viewer: V): Double = asin(max(-1.0, min(1.0, pole.dot(viewer.unit(pole))))) * 180 / Math.PI

    /** The band at a distance from the planet's middle in the ring plane, km, if any. */
    fun band(radius: Double): Band? {
        if (!(radius >= inner && radius <= outer)) return null
        return bands.firstOrNull { radius >= it.inner && radius < it.outer } ?: (if (radius == outer) bands.lastOrNull() else null)
    }

    /**
     * Where a straight path from `a` to `b` goes through the ring plane, with the planet's middle at `planetAt`:
     * nothing when the path stays on one side, or goes through the plane inside, outside or between the bands. A
     * path lying in the plane itself is not a crossing.
     */
    fun crossing(a: V, b: V, planetAt: V): Crossing? {
        val da = (a - planetAt).dot(pole); val db = (b - planetAt).dot(pole)
        if (!(da != db && ((da >= 0) != (db >= 0) || da == 0.0))) return null
        val f = da / (da - db)
        if (!(f >= 0 && f <= 1)) return null
        val at = a + (b - a) * f; val from = at - planetAt
        val radius = (from - pole * from.dot(pole)).length
        val band = band(radius) ?: return null
        val path = (b - a).unit(pole)
        return Crossing(at, f, radius, band, abs(path.dot(pole)), da > db)
    }

    companion object {
        /** Water ice, kg/m^3. */
        internal const val ice = 900.0

        /** A direction from ICRF right ascension and declination, degrees, in the flight's frame. */
        internal fun direction(ra: Double, dec: Double): V {
            val a = ra * Math.PI / 180; val d = dec * Math.PI / 180
            val x = cos(d) * cos(a); val y = cos(d) * sin(a); val z = sin(d)
            val ct = cos(Transit.tilt); val st = sin(Transit.tilt)
            return V(x, y * ct + z * st, -y * st + z * ct).unit()
        }

        /** A ring of ice pieces with figures on record. */
        private fun ring(key: String, name: String, inner: Double, outer: Double, depth: Double, depths: ClosedFloatingPointRange<Double>,
                         density: Double, densities: ClosedFloatingPointRange<Double>, grains: ClosedFloatingPointRange<Double>,
                         approximate: Boolean = false): Band =
            Band(key, name, inner, outer, depth, depths, density, densities, grains, gap = false, faint = false, approximate = approximate)

        /** A ring of dust: its mass is worked out from its optical depth and its grains, as solid ice. */
        private fun dust(key: String, name: String, inner: Double, outer: Double, depth: Double,
                         grains: ClosedFloatingPointRange<Double> = 1e-6..1e-4): Band {
            val b = Band(key, name, inner, outer, depth, depth..depth, 0.0, 0.0..0.0, grains, gap = false, faint = true, approximate = true)
            val density = 4.0 / 3 * ice * b.grain * depth
            return b.copy(density = density, densities = density..density)
        }

        /** A cleared lane. */
        private fun lane(key: String, name: String, inner: Double, outer: Double): Band =
            Band(key, name, inner, outer, 0.0, 0.0..0.0, 0.0, 0.0..0.0, 1e-6..1e-6, gap = true, faint = false, approximate = true)

        /** A narrow ring from its middle and its width, km. */
        private fun narrow(key: String, name: String, r: Double, w: Double, depth: Double, depths: ClosedFloatingPointRange<Double>): Band {
            val per = 250 / 1.4
            return ring(key, name, r - w / 2, r + w / 2, depth, depths, per * depth, (per * depths.start)..(per * depths.endInclusive), 0.2..20.0, approximate = true)
        }

        /** Saturn's. The B ring's optical depth passes 2.5 in its core. */
        val saturn = Rings(Orb.SATURN, direction(40.57928, 83.53592), listOf(
            dust("saturn.d", "D", 66_900.0, 74_510.0, 1e-5),
            ring("saturn.c", "C", 74_658.0, 91_975.0, 0.1, 0.05..0.35, 30.0, 14.0..70.0, 0.01..4.5),
            ring("saturn.b", "B", 91_975.0, 117_507.0, 1.5, 0.4..2.5, 600.0, 200.0..1000.0, 0.03..10.0),
            ring("saturn.cassini", "Cassini Division", 117_507.0, 122_340.0, 0.1, 0.0..0.1, 30.0, 10.0..200.0, 0.01..7.5, approximate = true),
            ring("saturn.a.inner", "A", 122_340.0, 133_410.0, 0.5, 0.4..1.0, 350.0, 300.0..400.0, 0.03..10.0),
            lane("saturn.encke", "Encke Gap", 133_410.0, 133_735.0),
            ring("saturn.a.outer", "A", 133_735.0, 136_487.0, 0.5, 0.4..1.0, 250.0, 200.0..300.0, 0.03..10.0),
            lane("saturn.keeler", "Keeler Gap", 136_487.0, 136_522.0),
            ring("saturn.a.edge", "A", 136_522.0, 136_780.0, 0.5, 0.4..1.0, 250.0, 200.0..300.0, 0.03..10.0),
            dust("saturn.f", "F", 139_801.0, 139_851.0, 0.1, 1e-6..0.01).copy(faint = false),
            dust("saturn.g", "G", 166_000.0, 173_000.0, 1e-6),
            dust("saturn.e", "E", 180_000.0, 480_000.0, 1e-6),
        ))

        /** Uranus's thirteen. Epsilon is the only substantial one; its mean width is used. */
        val uranus = Rings(Orb.URANUS, direction(257.311, -15.175), listOf(
            dust("uranus.zeta", "Zeta", 37_850.0, 41_350.0, 1e-3),
            narrow("uranus.6", "6", 41_837.0, 1.5, 0.3, 0.3..0.3),
            narrow("uranus.5", "5", 42_234.0, 2.0, 0.5, 0.5..0.5),
            narrow("uranus.4", "4", 42_571.0, 2.0, 0.3, 0.3..0.3),
            narrow("uranus.alpha", "Alpha", 44_718.0, 7.0, 0.4, 0.4..0.4),
            narrow("uranus.beta", "Beta", 45_661.0, 8.0, 0.3, 0.3..0.3),
            narrow("uranus.eta", "Eta", 47_176.0, 1.6, 0.4, 0.4..0.4),
            narrow("uranus.gamma", "Gamma", 47_627.0, 2.5, 0.3, 0.3..0.3),
            narrow("uranus.delta", "Delta", 48_300.0, 5.0, 0.5, 0.5..0.5),
            dust("uranus.lambda", "Lambda", 50_023.0, 50_025.0, 0.1),
            narrow("uranus.epsilon", "Epsilon", 51_149.0, 58.0, 1.4, 0.5..2.3),
            dust("uranus.nu", "Nu", 67_300.0 - 1_900, 67_300.0 + 1_900, 1e-5),
            dust("uranus.mu", "Mu", 97_700.0 - 8_500, 97_700.0 + 8_500, 1e-5),
        ))

        /** Jupiter's: dust knocked off its small inner moons. Faint. */
        val jupiter = Rings(Orb.JUPITER, direction(268.05764, 64.49666), listOf(
            dust("jupiter.halo", "Halo", 89_400.0, 123_000.0, 3e-6),
            dust("jupiter.main", "Main Ring", 123_000.0, 128_940.0, 5e-6),
            dust("jupiter.amalthea", "Amalthea Ring", 128_940.0, 181_350.0, 1e-7),
            dust("jupiter.thebe", "Thebe Ring", 181_350.0, 221_900.0, 1e-7),
        ))

        /** Neptune's: five thin rings of dust. Faint. */
        val neptune = Rings(Orb.NEPTUNE, direction(299.50524, 42.96110), listOf(
            dust("neptune.galle", "Galle", 41_900.0 - 1_000, 41_900.0 + 1_000, 1e-4),
            dust("neptune.leverrier", "Le Verrier", 53_150.0, 53_200.0, 0.01),
            dust("neptune.lassell", "Lassell", 53_200.0, 57_150.0, 1e-4),
            dust("neptune.arago", "Arago", 57_150.0, 57_250.0, 1e-4),
            dust("neptune.adams", "Adams", 62_925.0, 62_940.0, 0.05),
        ))

        /** The rings of a planet; nothing for a body with none. */
        fun of(o: Orb): Rings? = when (o) {
            Orb.JUPITER -> jupiter
            Orb.SATURN -> saturn
            Orb.URANUS -> uranus
            Orb.NEPTUNE -> neptune
            else -> null
        }
        /** All four, outward from the Sun. Saturn's and Uranus's are the ones to draw. */
        val all: List<Rings> = listOf(jupiter, saturn, uranus, neptune)

        /** The rings a craft can feel: Saturn's and Uranus's, each with the outer edge of what is not dust, km. */
        internal val felt: List<Pair<Rings, Double>> = listOf(saturn, uranus).map { it to (it.seen.lastOrNull()?.outer ?: 0.0) }

        /**
         * How wide a berth the autopilot gives a planet it must go round, km above its surface: a quarter of its
         * radius, or a twentieth past the outer edge of its rings if that is more.
         */
        internal val berth: List<Double> = Orb.entries.map { o ->
            max(o.radius / 4, (of(o)?.let { if (it.faint) null else it.seen.lastOrNull()?.outer } ?: 0.0) * 1.05 - o.radius)
        }
    }
}
