package com.rossgoodwin.glass.core.instruments

import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The tide alone, worked out on the phone: where NOAA's forecast has no place within Sea.LIMIT, which is most coasts
 * outside the United States, the Sea can still draw the tide from a gauge's published harmonic constants. No asking
 * is involved: the constants ride in the app, the phone does the astronomy. This file is the pure half, like Sea.kt:
 * the table of constituents, the sum, the app's table of gauges, the nearest gauge, and the ring's 25 hours.
 *
 * The sum, in centimeters about the gauge's mean level, at time t (UTC):
 *
 *     h(t) = Σ f(t) · H · cos(V(t) + u(t) − g)
 *
 * H and g are a constituent's amplitude and Greenwich phase lag at the gauge (the constants). V is its astronomical
 * argument, a whole-number mix of the mean sun's hour angle T, the mean longitudes of the moon s, the sun h, the
 * moon's perigee p and the sun's p′, and quarter turns. f and u are the 18.6-year swing of the moon's node N, in
 * amplitude and in phase. All of it is Schureman's (Manual of Harmonic Analysis and Prediction of Tides, 1958), which
 * is NOAA's own: held to NOAA's published predictions in TideTest.
 *
 * What it leaves out is everything that isn't the tide: surge, wind, river, pressure. The Sea's reading says so
 * (Readings.Sea.tide).
 */
object Tide {
    /** The farthest a gauge may be from the phone and still stand for its tide (km): the Sea's own reach. */
    const val LIMIT = Sea.LIMIT

    // ---------------------------------------------------------------- the constituents

    /** The node's rule for a constituent: which of Schureman's factors f and angles u it takes. */
    enum class Node { M2, O1, K1, K2, J1, OO1, Mm, Mf, M3, L2, M1 }

    /** One constituent, ready to sum: V = c · (T, s, h, p, p′, 1) in degrees, and by Node's order the power its f
     *  takes and the count its u takes (a compound takes each parent's f once for every time the parent is in it,
     *  added or taken away, and its u with the sign). */
    data class Wave(val c: List<Double>, val fs: Map<Int, Double>, val us: Map<Int, Double>) {
        /** Degrees an hour. */
        val speed: Double get() { var s = 0.0; for (i in 0 until 6) s += c[i] * RATES[i]; return s }
    }
    /** T, s, h, p, p′ in degrees an hour (and the constant, which stands still). */
    internal val RATES = doubleArrayOf(15.0, 0.54901653, 0.04106864, 0.00464183, 0.00000196, 0.0)

    private fun p(a: Int, b: Int, c: Int, d: Int, e: Int, q: Int, n: Node?): Pair<List<Double>, Node?> =
        listOf(a.toDouble(), b.toDouble(), c.toDouble(), d.toDouble(), e.toDouble(), q.toDouble()) to n

    /** The astronomical constituents: T, s, h, p, p′, quarter-turn degrees, the node's rule. One line adds one.
     *  M1 is Schureman's (his Q, less the perigee already in V, rides in u); S1 is NOAA's plain T; SA is the plain h. */
    internal val PRIME: Map<String, Pair<List<Double>, Node?>> = linkedMapOf(
        "M2" to p(2, -2, 2, 0, 0, 0, Node.M2), "S2" to p(2, 0, 0, 0, 0, 0, null), "N2" to p(2, -3, 2, 1, 0, 0, Node.M2),
        "K2" to p(2, 0, 2, 0, 0, 0, Node.K2), "K1" to p(1, 0, 1, 0, 0, -90, Node.K1), "O1" to p(1, -2, 1, 0, 0, 90, Node.O1),
        "P1" to p(1, 0, -1, 0, 0, 90, null), "Q1" to p(1, -3, 1, 1, 0, 90, Node.O1), "2Q1" to p(1, -4, 1, 2, 0, 90, Node.O1),
        "RHO1" to p(1, -3, 3, -1, 0, 90, Node.O1), "SIGMA1" to p(1, -4, 3, 0, 0, 90, Node.O1), "J1" to p(1, 1, 1, -1, 0, -90, Node.J1),
        "OO1" to p(1, 2, 1, 0, 0, -90, Node.OO1), "M1" to p(1, -1, 1, 1, 0, -90, Node.M1), "S1" to p(1, 0, 0, 0, 0, 0, null),
        "CHI1" to p(1, -1, 3, -1, 0, -90, Node.J1), "THETA1" to p(1, 1, -1, 1, 0, -90, Node.J1),
        "PI1" to p(1, 0, -2, 0, 1, 90, null), "PSI1" to p(1, 0, 2, 0, -1, -90, null), "PHI1" to p(1, 0, 3, 0, 0, -90, null),
        "2N2" to p(2, -4, 2, 2, 0, 0, Node.M2), "MU2" to p(2, -4, 4, 0, 0, 0, Node.M2), "NU2" to p(2, -3, 4, -1, 0, 0, Node.M2),
        "L2" to p(2, -1, 2, -1, 0, 180, Node.L2), "T2" to p(2, 0, -1, 0, 1, 0, null), "R2" to p(2, 0, 1, 0, -1, 180, null),
        "LAM2" to p(2, -1, 0, 1, 0, 180, Node.M2), "EPS2" to p(2, -5, 4, 1, 0, 0, Node.M2), "M3" to p(3, -3, 3, 0, 0, 0, Node.M3),
        "MF" to p(0, 2, 0, 0, 0, 0, Node.Mf), "MM" to p(0, 1, 0, -1, 0, 0, Node.Mm), "SSA" to p(0, 0, 2, 0, 0, 0, null),
        "SA" to p(0, 0, 1, 0, 0, 0, null), "MSM" to p(0, 1, -2, 1, 0, 0, Node.Mm), "MTM" to p(0, 3, 0, -1, 0, 0, Node.Mf),
        "MSQM" to p(0, 4, -2, 0, 0, 0, Node.Mf),
    )

    /** The shallow-water constituents, each a sum of the ones above ("2M2 -K1": twice M2 less K1); V, f and u follow
     *  from the parents. One line adds one. Each is held to NOAA's own speed for it in TideTest, and NOAA's 3KM5 is
     *  K2 + K1 + M2 (its predictions say so). */
    internal val SUMS: Map<String, String> = linkedMapOf(
        "M4" to "2*M2", "M6" to "3*M2", "M8" to "4*M2", "M10" to "5*M2", "S4" to "2*S2", "S6" to "3*S2", "N4" to "2*N2",
        "MS4" to "M2 S2", "MN4" to "M2 N2", "MK4" to "M2 K2", "SN4" to "S2 N2", "ML4" to "M2 L2", "SL4" to "S2 L2", "SK4" to "S2 K2",
        "MSF" to "S2 -M2", "2SM2" to "2*S2 -M2", "MK3" to "M2 K1", "2MK3" to "2*M2 -K1", "MO3" to "M2 O1", "SK3" to "S2 K1",
        "SO3" to "S2 O1", "NO3" to "N2 O1", "SO1" to "S2 -O1", "MP1" to "M2 -P1", "2PO1" to "2*P1 -O1", "KJ2" to "K1 J1", "OQ2" to "O1 Q1", "OP2" to "O1 P1",
        "MKS2" to "M2 K2 -S2", "MSN2" to "M2 S2 -N2", "MNS2" to "M2 N2 -S2", "2NS2" to "2*N2 -S2", "2MS2" to "2*M2 -S2",
        "SKM2" to "S2 K2 -M2", "M2KS2" to "M2 2*K2 -2*S2", "2MS2K2" to "2*M2 S2 -2*K2", "MLN2S2" to "M2 L2 N2 -2*S2",
        "2ML2S2" to "2*M2 L2 -2*S2", "MKL2S2" to "M2 K2 L2 -2*S2", "2SNMK2" to "2*S2 N2 -M2 -K2", "2KMSN2" to "2*K2 M2 -S2 -N2",
        "2MLS4" to "2*M2 L2 -S2", "3MS4" to "3*M2 -S2",
        "MNO5" to "M2 N2 O1", "2MO5" to "2*M2 O1", "2MK5" to "2*M2 K1", "MSK5" to "M2 S2 K1", "3KM5" to "K2 K1 M2",
        "2MP5" to "2*M2 P1", "3MP5" to "3*M2 -P1", "MNK5" to "M2 N2 K1",
        "2SM6" to "2*S2 M2", "2MN6" to "2*M2 N2", "MSN6" to "M2 S2 N2", "2MS6" to "2*M2 S2", "2NM6" to "2*N2 M2", "MSL6" to "M2 S2 L2",
        "2ML6" to "2*M2 L2", "MSK6" to "M2 S2 K2", "2MK6" to "2*M2 K2", "2NMLS6" to "2*N2 M2 L2 -S2", "2MLNS6" to "2*M2 L2 N2 -S2",
        "3MLS6" to "3*M2 L2 -S2",
        "2MNO7" to "2*M2 N2 O1", "2NMK7" to "2*N2 M2 K1", "2MSO7" to "2*M2 S2 O1", "MSKO7" to "M2 S2 K2 O1",
        "2MSN8" to "2*M2 S2 N2", "3MS8" to "3*M2 S2", "2MS8" to "2*M2 2*S2", "2MN8" to "2*M2 2*N2", "3MN8" to "3*M2 N2",
        "2MSL8" to "2*M2 S2 L2", "4MLS8" to "4*M2 L2 -S2", "3ML8" to "3*M2 L2", "3MK8" to "3*M2 K2", "2MSK8" to "2*M2 S2 K2",
        "2M2NK9" to "2*M2 2*N2 K1", "3MNK9" to "3*M2 N2 K1", "4MK9" to "4*M2 K1", "3MSK9" to "3*M2 S2 K1",
        "4MN10" to "4*M2 N2", "3MNS10" to "3*M2 N2 S2", "4MS10" to "4*M2 S2", "3MSL10" to "3*M2 S2 L2", "3M2S10" to "3*M2 2*S2",
        "4MSK11" to "4*M2 S2 K1", "4MNS12" to "4*M2 N2 S2", "5MS12" to "5*M2 S2", "4MSL12" to "4*M2 S2 L2", "4M2S12" to "4*M2 2*S2",
    )

    /** Other spellings of the same constituent (NOAA's, TICON's, the IHO's). NOAA's "OO2" runs at O1 + Q1, and its
     *  TK1, RP1 and KP1 are π1, ψ1 and φ1 (the speeds and NOAA's own predictions say so). */
    internal val ALIASES: Map<String, String> = mapOf(
        "LAMBDA2" to "LAM2", "LAMDA2" to "LAM2", "LDA2" to "LAM2", "LA2" to "LAM2", "RHO" to "RHO1", "RO1" to "RHO1",
        "SIG1" to "SIGMA1", "SGM" to "SIGMA1", "THE1" to "THETA1", "TTA1" to "THETA1", "NI2" to "NU2", "MI2" to "MU2",
        "EPSILON2" to "EPS2", "EP2" to "EPS2", "2N" to "2N2", "MSF2" to "MSF", "MFM" to "MTM", "MT" to "MTM", "MSQ" to "MSQM",
        "MQM" to "MSQM", "OO2" to "OQ2", "TK1" to "PI1", "RP1" to "PSI1", "KP1" to "PHI1",
    )

    /** Every constituent the phone knows, by its name in capitals. */
    internal val WAVES: Map<String, Wave> = run {
        val w = HashMap<String, Wave>()
        for ((name, cn) in PRIME) {
            val n: Map<Int, Double> = cn.second?.let { mapOf(it.ordinal to 1.0) } ?: emptyMap()
            w[name] = Wave(cn.first, n, n)
        }
        for ((name, sum) in SUMS) {
            val c = DoubleArray(6); val fs = LinkedHashMap<Int, Double>(); val us = LinkedHashMap<Int, Double>()
            for (part in sum.split(" ")) {
                val sign = if (part.startsWith("-")) -1.0 else 1.0; val body = part.trimStart('-').split("*")
                val parent = PRIME[body.last()] ?: error("$name: $part")
                val k = sign * (if (body.size > 1) body[0].toDoubleOrNull() ?: 1.0 else 1.0)
                for (i in 0 until 6) c[i] += k * parent.first[i]
                val pn = parent.second
                if (pn != null) { fs[pn.ordinal] = (fs[pn.ordinal] ?: 0.0) + abs(k); us[pn.ordinal] = (us[pn.ordinal] ?: 0.0) + k }
            }
            w[name] = Wave(c.toList(), fs, us.filterValues { it != 0.0 })
        }
        w
    }

    /** The constituent of that name, in any case and any spelling the list knows; null for one the phone doesn't
     *  know, which a sum simply goes without. */
    fun wave(name: String): Wave? {
        val n = name.trim(' ', '\t').uppercase(Locale.ROOT)
        return WAVES[n] ?: ALIASES[n]?.let { WAVES[it] }
    }

    // ---------------------------------------------------------------- the astronomy

    private const val RAD = Math.PI / 180
    internal fun turn(d: Double): Double { val r = d % 360; return if (r < 0) r + 360 else r }
    /** Julian centuries from 2000-01-01 12:00 to `ms` (since 1970, UTC; the minute or so between UTC and the
     *  ephemeris's own time moves the moon a hundredth of a degree). */
    internal fun centuries(ms: Long): Double = (ms / 86_400_000.0 - 10957.5) / 36525

    /** (T, s, h, p, p′, 1) at `ms`, degrees: the mean sun's hour angle (180 at Greenwich's midnight) and the mean
     *  longitudes of the moon, the sun, the moon's perigee and the sun's (Meeus's figures). */
    fun sky(ms: Long): DoubleArray {
        val t = centuries(ms); val day = ms / 86_400_000.0
        return doubleArrayOf(
            turn(180 + 360 * (day - floor(day))),
            turn(218.3164477 + 481267.88123421 * t - 0.0015786 * t * t),
            turn(280.4664567 + 36000.76982779 * t + 0.0003032 * t * t),
            turn(83.3532465 + 4069.0137287 * t - 0.01032 * t * t),
            turn(282.9373480 + 1.7194598 * t + 0.00045962 * t * t), 1.0)
    }

    /** The node's factors and angles at one moment, by Node's order. They move with the moon's node (18.6 years) and,
     *  for L2 and M1, its perigee (8.85): one reckoning serves a day and more. */
    class Nodal(val f: DoubleArray, val u: DoubleArray) {
        fun f(w: Wave): Double { var x = 1.0; for ((k, v) in w.fs) x *= f[k].pow(v); return x }
        fun u(w: Wave): Double { var x = 0.0; for ((k, v) in w.us) x += u[k] * v; return x }
    }

    /** Schureman's f and u at `ms` (his equations 73 to 78, 149, 197 to 235; angles in degrees). */
    fun nodal(ms: Long): Nodal {
        val t = centuries(ms); val p = turn(83.3532465 + 4069.0137287 * t - 0.01032 * t * t) * RAD
        var n = turn(125.0445479 - 1934.1362891 * t + 0.0020754 * t * t); if (n > 180) n -= 360
        // the moon's orbit against the equator: its tilt I, and ξ and ν along the orbit and the equator to where they cross
        val w = 23.452 * RAD; val i = 5.145 * RAD; val n2 = n * RAD / 2
        val cI = cos(w) * cos(i) - sin(w) * sin(i) * cos(n * RAD); val bigI = acos(cI)
        val a = atan2(cos((w - i) / 2) * sin(n2), cos((w + i) / 2) * cos(n2))
        val b = atan2(sin((w - i) / 2) * sin(n2), sin((w + i) / 2) * cos(n2))
        val xi = n * RAD - (a + b); val nu = a - b
        val s1 = sin(bigI); val s2 = sin(2 * bigI); val ch = cos(bigI / 2); val sh = sin(bigI / 2); val th = sh / ch
        val nu1 = atan2(s2 * sin(nu), s2 * cos(nu) + 0.3347)                        // ν′, K1's
        val nu2 = atan2(s1 * s1 * sin(2 * nu), s1 * s1 * cos(2 * nu) + 0.0727)      // 2ν″, K2's
        val bigP = p - xi
        val r = atan2(sin(2 * bigP), 1 / (6 * th * th) - cos(2 * bigP))             // L2's
        val q = atan2((5 * cI - 1) * sin(bigP), (7 * cI + 1) * cos(bigP))           // M1's; its u is ξ − ν + Q, less the p in V
        val fM2 = ch.pow(4) / 0.9154; val fO1 = s1 * ch * ch / 0.3800
        val f = DoubleArray(Node.entries.size) { 1.0 }; val u = DoubleArray(Node.entries.size)
        fun set(k: Node, ff: Double, uu: Double) { f[k.ordinal] = ff; u[k.ordinal] = uu / RAD }
        set(Node.M2, fM2, 2 * xi - 2 * nu)
        set(Node.O1, fO1, 2 * xi - nu)
        set(Node.K1, sqrt(0.8965 * s2 * s2 + 0.6001 * s2 * cos(nu) + 0.1006), -nu1)
        set(Node.K2, sqrt(19.0444 * s1.pow(4) + 2.7702 * s1 * s1 * cos(2 * nu) + 0.0981), -nu2)
        set(Node.J1, s2 / 0.7214, -nu)
        set(Node.OO1, s1 * sh * sh / 0.0164, -2 * xi - nu)
        set(Node.Mm, (2.0 / 3 - s1 * s1) / 0.5021, 0.0)
        set(Node.Mf, s1 * s1 / 0.1578, -2 * xi)
        set(Node.M3, ch.pow(6) / 0.8758, 3 * xi - 3 * nu)
        set(Node.L2, fM2 * sqrt(1 - 12 * th * th * cos(2 * bigP) + 36 * th.pow(4)), 2 * xi - 2 * nu - r)
        set(Node.M1, fO1 * sqrt(0.25 + 1.5 * cI * cos(2 * bigP) / (ch * ch) + 2.25 * cI * cI / ch.pow(4)), atan2(sin(q - bigP), cos(q - bigP)) - nu)
        return Nodal(f, u)
    }

    // ---------------------------------------------------------------- the sum

    /** One constituent at one gauge: its amplitude (cm) and Greenwich phase lag (degrees). */
    data class Part(val wave: Wave, val cm: Double, val lag: Double)

    /** A gauge's constant by name: amplitude (cm) and Greenwich phase lag (degrees). */
    data class Named(val name: String, val cm: Double, val lag: Double)

    /** A gauge's constants by name, for the sum: names the phone doesn't know are left out, and so is a zero. */
    fun parts(named: List<Named>): List<Part> =
        named.mapNotNull { n -> if (n.cm > 0) wave(n.name)?.let { Part(it, n.cm, n.lag) } else null }

    /** The tide (cm about the gauge's mean level) at `ms`. Pass `nodal` to reckon the node once for many moments
     *  near each other, as the ring's 25 hours do. */
    fun level(parts: List<Part>, ms: Long, nodal: Nodal? = null): Double {
        val a = sky(ms); val n = nodal ?: nodal(ms)
        var h = 0.0
        for (p in parts) {
            var v = n.u(p.wave) - p.lag
            for (i in 0 until 6) v += p.wave.c[i] * a[i]
            h += n.f(p.wave) * p.cm * cos(v * RAD)
        }
        return h
    }

    // ---------------------------------------------------------------- the app's table

    /** The gauges and their constants, as the app carries them. `names` are the constituents' names in the table's
     *  order, `waves` each one's wave where the phone knows it. `mm` and `lag` are gauge-major: gauge j's constituent
     *  k at j * names.size + k, each an unsigned 16 bits. Amplitude in millimeters (0: the gauge has none), lag in
     *  hundredths of a degree. */
    class Table(val names: List<String>, val waves: List<Wave?>, val lat: FloatArray, val lon: FloatArray, val mm: ShortArray, val lag: ShortArray) {
        val places: Int get() = lat.size
        fun mm(j: Int, k: Int): Int = mm[j * names.size + k].toInt() and 0xffff
        fun lag(j: Int, k: Int): Int = lag[j * names.size + k].toInt() and 0xffff
        /** Gauge j's constants, ready to sum. */
        fun parts(j: Int): List<Part> = names.indices.mapNotNull { k ->
            val w = waves[k]
            if (w == null || mm(j, k) <= 0) null else Part(w, mm(j, k) / 10.0, lag(j, k) / 100.0)
        }
    }

    class Bad(val kind: Kind) : Exception(kind.name) { enum class Kind { SHORT, MAGIC, SIZE } }

    /** The table's bytes, big-endian: "TID1", the count of constituents K (2 bytes) and of gauges n (4); K names of 8
     *  bytes each, ASCII, padded with zeros; n gauges' latitude and longitude (float32 each); then n × K pairs,
     *  amplitude in mm and lag in 0.01° (2 bytes each). */
    fun decode(b: ByteArray): Table {
        if (b.size < 10) throw Bad(Bad.Kind.SHORT)
        if (b[0].toInt() != 84 || b[1].toInt() != 73 || b[2].toInt() != 68 || b[3].toInt() != 49) throw Bad(Bad.Kind.MAGIC)
        val v = ByteBuffer.wrap(b)   // big-endian by default
        val kk = v.getShort(4).toInt() and 0xffff; val nn = v.getInt(6).toLong() and 0xffffffffL
        val pAt = 10L + kk * 8L; val cAt = pAt + nn * 8L
        if (b.size.toLong() != cAt + nn * kk * 4L) throw Bad(Bad.Kind.SIZE)
        val n = nn.toInt(); val p = pAt.toInt(); val c = cAt.toInt()
        val names = (0 until kk).map { k ->
            var end = 0; while (end < 8 && b[10 + k * 8 + end].toInt() != 0) end++
            String(b, 10 + k * 8, end, Charsets.UTF_8)
        }
        val lat = FloatArray(n) { v.getFloat(p + it * 8) }; val lon = FloatArray(n) { v.getFloat(p + 4 + it * 8) }
        val mm = ShortArray(n * kk) { v.getShort(c + it * 4) }; val lag = ShortArray(n * kk) { v.getShort(c + 2 + it * 4) }
        return Table(names, names.map { wave(it) }, lat, lon, mm, lag)
    }

    /** The place of a table nearest the phone, if one lies within LIMIT (the Sea's own reckoning). */
    fun nearest(t: Table, lat: Double, lon: Double): Sea.Near? = Sea.nearest(t.lat, t.lon, lat, lon, LIMIT)

    // ---------------------------------------------------------------- which tide stands for the phone's sea

    /*
     * Two tables ride in the app: the gauges (TICON-4: real records, some 2,500 of them, up to 38 constituents) and
     * the open coast (EOT20: a model's cell about every 20 km of the world's coast, 9 constituents, rougher inshore).
     * A gauge is the better tide where one stands near; measured, leaving each gauge out in turn and asking its
     * nearest neighbor and the model's cell beside it for its eight majors: the neighbor wins to about 30 km, the
     * model past 40 (wrong by 2 to 3 cm at the median against the neighbor's 8).
     *
     * And the nearest gauge can stand on another sea: from Hamburg it is Lübeck, 62 km off across the peninsula, on
     * the Baltic with 7 cm of tide, while the Elbe's mouth runs 150. So a gauge past CLOSE is held to the model's cell
     * nearest the phone, when that cell lies no farther than the gauge: a tide over TIMES the other's size (and GAP cm
     * apart), in the twice-daily constituents or the daily ones, is another sea's, and the next gauge is tried.
     */
    /** Past FAR (km) a gauge gives way to a model cell within HERE of the phone. */
    const val FAR = 40.0
    const val HERE = 20.0
    /** Past this (km) a gauge is held to the model's cell nearest the phone. */
    const val CLOSE = 20.0
    /** Another sea's tide: over TIMES the size, and more than GAP centimeters apart. */
    const val TIMES = 3.0
    const val GAP = 15.0

    /** A tide's size (cm): the twice-daily majors and the daily ones. */
    data class Size(val twice: Double, val daily: Double)

    /** The tide's size at a place (cm): the twice-daily majors and the daily ones, each as the root of the summed
     *  squares of their amplitudes. */
    fun size(t: Table, j: Int): Size {
        fun rss(names: List<String>): Double {
            var s = 0.0
            for (n in names) { val k = t.names.indexOf(n); if (k < 0) continue; val a = t.mm(j, k) / 10.0; s += a * a }
            return sqrt(s)
        }
        return Size(rss(listOf("M2", "S2", "N2", "K2")), rss(listOf("K1", "O1", "P1", "Q1")))
    }

    /** Two tides too unlike to be one sea's. */
    fun unlike(a: Size, b: Size): Boolean {
        fun apart(x: Double, y: Double) = max(x, y) > TIMES * min(x, y) && abs(x - y) > GAP
        return apart(a.twice, b.twice) || apart(a.daily, b.daily)
    }

    /** The place standing for the phone's sea: its tier, its number in that tier's table, how far it lies (km). */
    data class Pick(val tier: Sea.Tier, val place: Int, val km: Double)

    /** The tide's place for the phone, with no forecast place of NOAA's: the nearest gauge within LIMIT that isn't
     *  another sea's, unless it lies past FAR with the open coast's own cell within HERE; then the model's nearest
     *  cell within LIMIT; null with neither (inland). */
    fun pick(gauges: Table?, coast: Table?, lat: Double, lon: Double): Pick? {
        val cell = coast?.let { nearest(it, lat, lon) }
        val here = if (coast != null && cell != null) size(coast, cell.place) else null
        if (gauges != null) {
            for (n in Sea.within(gauges.lat, gauges.lon, lat, lon, LIMIT)) {
                if (cell != null && here != null) {
                    if (n.km > FAR && cell.km <= HERE) break
                    if (n.km > CLOSE && cell.km <= n.km && unlike(size(gauges, n.place), here)) continue
                }
                return Pick(Sea.Tier.GAUGE, n.place, n.km)
            }
        }
        return cell?.let { Pick(Sea.Tier.MODEL, it.place, it.km) }
    }

    // ---------------------------------------------------------------- the ring

    /** The ring's sea from the tide alone, the shape Sea.reading gives: 25 levels in meters from 12 hours back to 12
     *  ahead, the dot on now, rising or falling by the next six minutes, and marked with where it comes from. Null
     *  for a place with no constant the phone knows. */
    fun reading(parts: List<Part>, now: Long, from: Sea.Tier = Sea.Tier.GAUGE): Readings.Sea? {
        if (parts.isEmpty()) return null
        val n = nodal(now)
        val sl: List<Double?> = (-Sea.SPAN..Sea.SPAN).map { level(parts, now + it * 3_600_000L, n) / 100 }
        val a = level(parts, now, n); val b = level(parts, now + 360_000, n)
        return Readings.Sea(sl, Sea.SPAN, if (b >= a) "rising" else "falling", from)
    }
    fun reading(t: Table, place: Int, now: Long, from: Sea.Tier = Sea.Tier.GAUGE): Readings.Sea? = reading(t.parts(place), now, from)

    /** The ring's sea and the place it comes from. */
    data class Stand(val sea: Readings.Sea, val from: Pick)

    /** The ring's sea now and the place it comes from, the first tier that answers: NOAA's forecast place, while the
     *  copy reaches 12 hours either side of now; else the tide at `pick`, from its own table. So the tide shows at
     *  once while NOAA's copy is still on its way, gives way when the copy lands with a place in reach, and comes
     *  back if the copy runs out with no new one. Null with no tier answering. */
    fun sea(copy: Sea.Copy?, noaa: Sea.Near?, pick: Pick?, gauges: Table?, coast: Table?, now: Long): Stand? {
        if (copy != null && noaa != null) Sea.reading(copy, noaa.place, now)?.let { return Stand(it, Pick(Sea.Tier.NOAA, noaa.place, noaa.km)) }
        if (pick == null) return null
        val t = when (pick.tier) { Sea.Tier.GAUGE -> gauges; Sea.Tier.MODEL -> coast; else -> null } ?: return null
        if (pick.place < 0 || pick.place >= t.places) return null
        val s = reading(t, pick.place, now, pick.tier) ?: return null
        return Stand(s, pick)
    }

    /** Into the ring's holder, as Sea.apply does: the sea is always as of now (the tide is worked out afresh, and a
     *  forecast counts as fresh while its copy covers now); null empties the Sea. */
    fun apply(s: Readings.Sea?, r: Readings, now: Long) {
        r.sea = s
        if (s == null) r.got.remove(Sea.SOURCE) else r.got[Sea.SOURCE] = now
    }
}
