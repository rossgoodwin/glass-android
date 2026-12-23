package com.rossgoodwin.glass.core.instruments

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * The tide alone, worked out on the phone. The truth is NOAA's own: six stations' published harmonic constants and
 * NOAA's hourly predictions from them (twins/tide-noaa.json; three days of December 2026, a day of June 2026, a day
 * of March 2029). The table is the same constants as the app would carry them (twins/tide-noaa.bin).
 *
 * NOAA's predictions hold each year's node still: f and u as at the middle of the year. The phone lets the node move,
 * which is the truer tide and has no step at New Year, so in December the two part by up to half a percent of the
 * range. Both are held here: NOAA's way, to show the arithmetic is NOAA's to a few millimeters; the phone's way, to
 * hold how far the truer reckoning stands from NOAA's page.
 */
class TideTest {
    class Span(val from: Long, val cm: List<Double>)
    class Station(val name: String, val lat: Double, val lon: Double, val constants: List<Tide.Named>, val spans: List<Span>)

    companion object {
        fun twin(name: String): ByteArray = TideTest::class.java.getResourceAsStream("/twins/$name")!!.readBytes()
        val truth = Json.obj(Json.parse(String(twin("tide-noaa.json"))))!!
        val table = Tide.decode(twin("tide-noaa.bin"))
        const val H = 3_600_000L
        const val DAY = 86_400_000L

        val stations: List<Station> = Json.list(truth["stations"])!!.map { any ->
            val s = Json.obj(any)!!
            Station(s["name"] as String, Json.num(s["lat"])!!, Json.num(s["lon"])!!,
                Json.list(s["constants"])!!.map { c -> val l = Json.list(c)!!; Tide.Named(l[0] as String, Json.num(l[1])!! * 100, Json.num(l[2])!!) },
                Json.list(s["hourly"])!!.map { h ->
                    val o = Json.obj(h)!!
                    Span(Instant.parse((o["from"] as String).replace("Z", ":00Z")).toEpochMilli(), Json.list(o["m"])!!.map { Json.num(it)!! * 100 })
                })
        }
        fun station(name: String) = stations.first { it.name == name }
        val MAJORS = listOf("M2", "S2", "N2", "K2", "K1", "O1", "P1", "Q1")

        /** The middle of the year `ms` falls in: where NOAA holds the node for that year's predictions. */
        fun midYear(ms: Long): Long {
            val y = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).year
            val a = LocalDate.of(y, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val b = LocalDate.of(y + 1, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            return (a + b) / 2
        }

        /** How far the sum stands from NOAA's hourly predictions over every span (cm): RMS and the worst hour. */
        fun off(s: Station, parts: List<Tide.Part>, noaasWay: Boolean = false): Pair<Double, Double> {
            val e = ArrayList<Double>()
            for (sp in s.spans) {
                val n = if (noaasWay) Tide.nodal(midYear(sp.from)) else null
                for ((k, v) in sp.cm.withIndex()) e.add(abs(Tide.level(parts, sp.from + k * H, n) - v))
            }
            return sqrt(e.sumOf { it * it } / e.size) to e.max()
        }

        /** The app's own tables, where the app carries them. */
        fun bundled(name: String): Tide.Table {
            var d: File? = File("").absoluteFile
            while (d != null && !File(d, "app/src/main/assets/tide/$name").exists()) d = d.parentFile
            return Tide.decode(File(d!!, "app/src/main/assets/tide/$name").readBytes())
        }
        val gauges by lazy { bundled("gauges.bin") }
        val coast by lazy { bundled("coast.bin") }

        fun be16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
        fun be32(v: Long) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
        fun beF(f: Float) = be32(f.toRawBits().toLong() and 0xffffffffL)
    }

    // ---------------------------------------------------------------- the constituents
    /** Every constituent NOAA publishes for the six (120 names) is one the phone knows, running at NOAA's speed. */
    @Test fun everyConstituentRunsAtNOAAsSpeed() {
        val speeds = Json.obj(truth["speeds"])!!
        assertEquals(120, speeds.size)
        for ((name, v) in speeds) {
            val w = assertNotNull(Tide.wave(name), name)
            assertEquals(Json.num(v)!!, w.speed, 6e-5, name)
        }
        assertEquals(28.9841042, Tide.wave("M2")!!.speed, 1e-6)
        assertEquals(15.0410686, Tide.wave("K1")!!.speed, 1e-6)
        assertEquals(0.5443747, Tide.wave("MM")!!.speed, 1e-6)
        assertEquals(0.0410686, Tide.wave("SA")!!.speed, 1e-6)
        assertEquals(1.6424078, Tide.wave("MTM")!!.speed, 1e-6)
        assertEquals(2.1139288, Tide.wave("MSQM")!!.speed, 1e-6)
        assertEquals(0.4715211, Tide.wave("MSM")!!.speed, 1e-6)
        assertEquals(27.4238337, Tide.wave("EPS2")!!.speed, 1e-6)
    }

    @Test fun otherSpellingsAndUnknownNames() {
        for ((a, b) in listOf("LAMBDA2" to "LAM2", "lam2" to "LAM2", "RHO" to "RHO1", "MSf" to "MSF", "Ssa" to "SSA", "SIG1" to "SIGMA1", " m2 " to "M2", "MT" to "MTM")) {
            assertNotNull(Tide.wave(a), a); assertEquals(Tide.wave(b), Tide.wave(a), a)
        }
        for ((alias, to) in Tide.ALIASES) { assertNotNull(Tide.WAVES[to], "$alias points nowhere"); assertNull(Tide.WAVES[alias], "$alias is a name of its own") }
        assertTrue(Tide.PRIME.keys.intersect(Tide.SUMS.keys).isEmpty())
        // TICON's MO3 and NOAA's 2MK3 run at one speed and take the node differently: two lines, not one name
        assertEquals(Tide.wave("2MK3")!!.speed, Tide.wave("MO3")!!.speed, 1e-9); assertNotEquals(Tide.wave("2MK3"), Tide.wave("MO3"))
        // a compound takes each parent's f however it enters, and u with the sign
        val msf = Tide.wave("MSF")!!; val m2 = Tide.Node.M2.ordinal
        assertEquals(mapOf(m2 to 1.0), msf.fs); assertEquals(mapOf(m2 to -1.0), msf.us)
        assertEquals(mapOf(m2 to 2.0), Tide.wave("MSN2")!!.fs); assertEquals(emptyMap(), Tide.wave("MSN2")!!.us)
        assertEquals(listOf(4.0, -6.0, 4.0, 2.0, 0.0, 0.0), Tide.wave("N4")!!.c, "twice N2, never the constituent 2N2")
        // a name the phone doesn't know is left out of the sum, the rest standing
        assertNull(Tide.wave("XYZ9")); assertNull(Tide.wave(""))
        val known = Tide.parts(listOf(Tide.Named("M2", 100.0, 30.0)))
        val mixed = Tide.parts(listOf(Tide.Named("M2", 100.0, 30.0), Tide.Named("XYZ9", 50.0, 0.0), Tide.Named("S2", 0.0, 0.0)))
        assertEquals(known, mixed)
        assertEquals(Tide.level(known, 1_800_000_000_000), Tide.level(mixed, 1_800_000_000_000))
    }

    /** The node's swing, 18.6 years of it: each f inside Schureman's range and about 1 on average, u about 0. */
    @Test fun theNodesSwing() {
        val fM2 = ArrayList<Double>(); val uM2 = ArrayList<Double>(); val fO1 = ArrayList<Double>(); val fK1 = ArrayList<Double>(); val fK2 = ArrayList<Double>()
        for (k in 0 until 680) {
            val n = Tide.nodal(946_728_000_000 + k * 10 * DAY)
            fM2.add(n.f[Tide.Node.M2.ordinal]); uM2.add(n.u[Tide.Node.M2.ordinal])
            fO1.add(n.f[Tide.Node.O1.ordinal]); fK1.add(n.f[Tide.Node.K1.ordinal]); fK2.add(n.f[Tide.Node.K2.ordinal])
            assertTrue(n.f.all { it.isFinite() && it > 0 } && n.u.all { it.isFinite() && abs(it) <= 180 })
        }
        assertEquals(0.963, fM2.min(), 0.002); assertEquals(1.038, fM2.max(), 0.002); assertEquals(1.0, fM2.average(), 0.003)
        assertEquals(2.2, uM2.max(), 0.1); assertEquals(-2.2, uM2.min(), 0.1)
        assertEquals(0.806, fO1.min(), 0.004); assertEquals(1.183, fO1.max(), 0.004)
        assertEquals(0.882, fK1.min(), 0.004); assertEquals(1.113, fK1.max(), 0.004)
        assertEquals(0.748, fK2.min(), 0.006); assertEquals(1.317, fK2.max(), 0.006)
        val sky = Tide.sky(946_728_000_000)
        assertEquals(0.0, sky[0], 1e-9, "2000-01-01 12:00 UTC: the mean sun on the meridian")
        assertEquals(218.316, sky[1], 0.001); assertEquals(280.466, sky[2], 0.001); assertEquals(83.353, sky[3], 0.001)
    }

    // ---------------------------------------------------------------- against NOAA's predictions
    /** NOAA's way, the node held at mid-year: the sum is NOAA's to millimeters at every station. Anchorage, a 9 m
     *  range and 120 constituents: within 3 cm, nearly all of it M1 and SIGMA1. */
    @Test fun noaasPredictionsNOAAsWay() {
        for (s in stations) {
            val e = off(s, Tide.parts(s.constants), noaasWay = true); val anc = s.name == "Anchorage"
            assertTrue(e.first < (if (anc) 1.3 else 0.4), "${s.name} rms ${e.first}"); assertTrue(e.second < (if (anc) 3.2 else 0.8), "${s.name} max ${e.second}")
        }
    }

    /** The phone's way, the node moving: within 1 cm RMS and 2.5 cm at worst of NOAA's page where the range is a
     *  meter or two; Eastport (5.5 m) 2.8 and 5.8, Anchorage (9 m) 4.1 and 14.5, all of it December against NOAA's
     *  mid-year. */
    @Test fun noaasPredictionsAsThePhoneReckons() {
        val most = mapOf("The Battery" to (0.6 to 1.2), "San Francisco" to (1.0 to 2.5), "Honolulu" to (0.4 to 0.9),
            "Pensacola" to (0.5 to 0.9), "Eastport" to (3.0 to 6.0), "Anchorage" to (4.3 to 15.0))
        assertEquals(most.keys, stations.map { it.name }.toSet())
        for (s in stations) {
            val e = off(s, Tide.parts(s.constants)); val m = most[s.name]!!
            assertTrue(e.first < m.first, "${s.name} rms ${e.first}"); assertTrue(e.second < m.second, "${s.name} max ${e.second}")
            assertEquals(s.constants.count { it.cm > 0 }, Tide.parts(s.constants).size, "${s.name}: every constant summed")
        }
        // June, by the year's middle: the two ways agree, Eastport's 5.5 m within 6 mm
        val eastport = station("Eastport"); val june = eastport.spans[1]; val parts = Tide.parts(eastport.constants)
        for ((k, v) in june.cm.withIndex()) assertEquals(v, Tide.level(parts, june.from + k * H), 0.6)
    }

    /** Fewer constants, a rougher tide, never a broken one: the eight majors alone, and Anchorage on the usual 37
     *  (its shallow-water constituents carry half a meter). */
    @Test fun fewerConstantsDegradeGently() {
        val most = mapOf("The Battery" to (8.5 to 18.0), "San Francisco" to (5.5 to 13.0), "Honolulu" to (3.2 to 9.5),
            "Pensacola" to (7.7 to 11.5), "Eastport" to (21.0 to 44.0), "Anchorage" to (52.0 to 115.0))
        for (s in stations) {
            val all = off(s, Tide.parts(s.constants)); val eight = off(s, Tide.parts(s.constants.filter { it.name in MAJORS }))
            assertTrue(eight.first > all.first, s.name)
            assertTrue(eight.first < most[s.name]!!.first, "${s.name} ${eight.first}"); assertTrue(eight.second < most[s.name]!!.second, "${s.name} ${eight.second}")
            // against the tide's own size: the eight carry it to within a fifth of its swing (Pensacola's small tide
            // rides a seasonal SA of 11 cm, which the eight leave out)
            val v = s.spans.flatMap { it.cm }; val swing = v.max() - v.min()
            assertTrue(eight.first < swing * (if (s.name == "Pensacola") 0.2 else 0.07), s.name)
        }
        val anc = station("Anchorage"); val usual = off(anc, Tide.parts(anc.constants.take(37)))
        assertEquals(120, anc.constants.size)
        assertTrue(usual.first < 24); assertTrue(usual.second < 64)
    }

    // ---------------------------------------------------------------- the table
    /** The table written from the same constants: every gauge and constant back out, to the table's millimeter and
     *  hundredth of a degree, and the tide from it within a millimeter or two of the tide from NOAA's figures. */
    @Test fun theTableDecodes() {
        val t = table
        assertEquals(6, t.places); assertEquals(120, t.names.size); assertEquals(listOf("M2", "S2", "N2"), t.names.take(3))
        assertTrue(t.waves.all { it != null })
        for ((j, s) in stations.withIndex()) {
            assertEquals(s.lat, t.lat[j].toDouble(), 1e-4); assertEquals(s.lon, t.lon[j].toDouble(), 1e-4)
            val want = Tide.parts(s.constants); val got = t.parts(j)
            assertEquals(want.size, got.size, s.name)
            for ((g, w) in got.zip(want)) {
                assertEquals(w.wave, g.wave); assertEquals(w.cm, g.cm, 0.0501); assertEquals(w.lag, g.lag, 0.00501)
            }
            for (sp in s.spans) assertEquals(Tide.level(want, sp.from + 7 * H), Tide.level(got, sp.from + 7 * H), 0.2, s.name)
        }
        assertEquals(34, t.parts(0).size, "the Battery: 37 less three NOAA gives as zero, and none of Anchorage's other 83")
    }

    /** A table built here byte by byte, and every way its bytes can be wrong. */
    @Test fun theTablesBytes() {
        fun name(s: String) = s.toByteArray() + ByteArray(8 - s.length)
        var b = "TID1".toByteArray() + be16(3) + be32(2) + name("M2") + name("XYZ9") + name("LAMBDA2")
        b += beF(48.38f) + beF(-4.5f) + beF(-33.85f) + beF(151.23f)
        b += be16(2050) + be16(13825) + be16(77) + be16(100) + be16(0) + be16(0)
        b += be16(65535) + be16(35999) + be16(1) + be16(2) + be16(31) + be16(9000)
        val t = Tide.decode(b)
        assertEquals(listOf("M2", "XYZ9", "LAMBDA2"), t.names); assertEquals(2, t.places)
        assertEquals(listOf(Tide.wave("M2"), null, Tide.wave("LAM2")), t.waves)
        assertEquals(listOf(48.38f, -33.85f), t.lat.toList()); assertEquals(listOf(-4.5f, 151.23f), t.lon.toList())
        assertEquals(listOf(Tide.Part(Tide.wave("M2")!!, 205.0, 138.25)), t.parts(0), "the unknown name and the zero left out")
        assertEquals(listOf(Tide.Part(Tide.wave("M2")!!, 6553.5, 359.99), Tide.Part(Tide.wave("LAM2")!!, 3.1, 90.0)), t.parts(1))
        fun bad(bytes: ByteArray) = assertFailsWith<Tide.Bad> { Tide.decode(bytes) }.kind
        assertEquals(Tide.Bad.Kind.SIZE, bad(b.copyOf(b.size - 1)))
        assertEquals(Tide.Bad.Kind.SIZE, bad(b + byteArrayOf(0)))
        assertEquals(Tide.Bad.Kind.SHORT, bad(b.copyOf(9)))
        assertEquals(Tide.Bad.Kind.SHORT, bad(ByteArray(0)))
        assertEquals(Tide.Bad.Kind.MAGIC, bad("TID2".toByteArray() + b.copyOfRange(4, b.size)))
        assertEquals(Tide.Bad.Kind.MAGIC, bad(BoardTest.fixture("sea.bin")))
        val huge = b.copyOf(); be32(0xffffffffL).copyInto(huge, 6)       // a count the bytes can't hold: refused, no trap
        assertEquals(Tide.Bad.Kind.SIZE, bad(huge))
        val empty = Tide.decode("TID1".toByteArray() + be16(0) + be32(0))
        assertEquals(0, empty.places); assertNull(Tide.nearest(empty, 0.0, 0.0))
    }

    @Test fun theNearestGaugeWithinTheLimit() {
        val t = table
        val battery = assertNotNull(Tide.nearest(t, 40.75, -73.99), "Manhattan, 5 km from the Battery")
        assertEquals(0, battery.place); assertEquals(6.0, battery.km, 2.0)
        assertEquals(2, assertNotNull(Tide.nearest(t, 21.3, -157.86)).place, "Honolulu")
        assertNull(Tide.nearest(t, 48.86, 2.35), "Paris: nothing")
        assertEquals(1, assertNotNull(Tide.nearest(t, 37.8, -122.27)).place)
        assertNotNull(Tide.nearest(t, 37.8063, -122.4659 + 0.84), "74 km east of the gauge: within the Sea's reach")
        assertNull(Tide.nearest(t, 37.8063, -122.4659 + 0.87), "76 km: past it")
        assertEquals(Sea.LIMIT, Tide.LIMIT)
        // the Sea's own nearest is the same reckoning, and unchanged
        assertEquals(0, Sea.nearest(t.lat, t.lon, 40.75, -73.99)?.place)
        assertNull(Sea.nearest(t.lat, t.lon, 40.75, -73.99, 3.0))
    }

    // ---------------------------------------------------------------- the ring
    /** The ring's 25 hours from the tide alone, the shape Sea.reading gives, marked as the tide alone. */
    @Test fun theRingsSeaFromTheTideAlone() {
        val t = table; val s = station("The Battery"); val from = s.spans[0].from; val now = from + 36 * H
        val r = assertNotNull(Tide.reading(t, 0, now))
        assertEquals(25, r.sl.size); assertEquals(12, r.i); assertTrue(r.tide); assertEquals(Sea.Tier.GAUGE, r.from)
        // NOAA's own hours either side, in meters (the node held at now across the day: nothing to see)
        for (k in 0 until 25) assertEquals(s.spans[0].cm[24 + k] / 100, r.sl[k]!!, 0.012, "hour $k")
        assertEquals(Tide.level(t.parts(0), now) / 100, r.sl[12]!!, 1e-12)
        assertEquals(Tide.level(t.parts(0), now - 12 * H) / 100, r.sl[0]!!, 1e-4)
        assertEquals(if (s.spans[0].cm[37] >= s.spans[0].cm[36]) "rising" else "falling", r.state)
        // between the hours, and turning: rising and falling both met across a day, as the next six minutes go
        val states = HashSet<String>()
        for (m in 0 until 24 * 60 step 17) {
            val at = now + m * 60000L; val x = assertNotNull(Tide.reading(t, 0, at))
            assertEquals(if (Tide.level(t.parts(0), at + 360_000) >= Tide.level(t.parts(0), at)) "rising" else "falling", x.state)
            states.add(x.state)
        }
        assertEquals(setOf("rising", "falling"), states)
        assertNull(Tide.reading(emptyList(), now), "no constant the phone knows: no tide")
        // NOAA's forecast is never marked as the tide alone
        assertFalse(assertNotNull(Sea.reading(SeaTest.copy, 0, SeaTest.RUN + 9 * H)).tide)
        assertFalse(Readings.Sea(emptyList(), 0, "").tide)
    }

    @Test fun theTideIntoTheRingsHolder() {
        val r = Readings(); val t = table; val now = station("Honolulu").spans[0].from + 30 * H
        Tide.apply(Tide.reading(t, 2, now), r, now)
        assertEquals(Tide.reading(t, 2, now), r.sea); assertEquals(true, r.sea?.tide); assertEquals(Sea.Tier.GAUGE, r.sea?.from)
        assertEquals(now, r.got[Sea.SOURCE], "worked out now: always fresh")
        Tide.apply(null, r, now)
        assertNull(r.sea); assertNull(r.got[Sea.SOURCE])
        assertEquals(Sea.Tier.MODEL, Tide.reading(t, 2, now, Sea.Tier.MODEL)?.from)
        // any year the phone may see: the sum stays the tide's size
        val parts = t.parts(0); val top = parts.sumOf { it.cm } * 1.4
        var y = 1990.0
        while (y <= 2100) {
            val v = Tide.level(parts, ((y - 1970) * 365.25 * 86_400_000).toLong())
            assertTrue(v.isFinite() && abs(v) < top, "$y")
            y += 3.7
        }
    }

    // ---------------------------------------------------------------- which tide stands for the phone's sea
    /** The two tables the app carries: whole, and every name one the phone knows. */
    @Test fun theAppsTables() {
        val g = gauges; val c = coast
        assertEquals(2515, g.places); assertEquals(38, g.names.size)
        assertEquals(31497, c.places); assertEquals(listOf("M2", "S2", "N2", "K2", "K1", "O1", "P1", "Q1", "2N2"), c.names)
        for (t in listOf(g, c)) {
            assertTrue(t.waves.all { it != null }, "${t.names.zip(t.waves).filter { it.second == null }.map { it.first }}")
            assertTrue(t.lat.all { abs(it) <= 90 } && t.lon.all { abs(it) <= 180 })
            for (j in 0 until t.places) {
                val s = Tide.size(t, j)
                assertTrue(s.twice < 650, "${t.lat[j]},${t.lon[j]}"); assertTrue(s.daily < 450, "the Sea of Okhotsk's daily tide runs past 3 m")
            }
        }
        for (left in listOf("M1", "SGM", "SIGMA1", "M3", "2MK5", "2MO5", "S3", "MA2")) assertFalse(left in g.names, left)
        assertEquals(38, g.names.toSet().size)
        // a gauge has its majors: an empty gauge would light nothing
        assertEquals(0, (0 until g.places).count { g.parts(it).isEmpty() })
        assertEquals(0, (0 until c.places).count { c.parts(it).isEmpty() })
    }

    /** Cities NOAA's forecast leaves dark, and what stands for each: a gauge where one stands near, the open coast's
     *  model where none does, and nothing inland. */
    @Test fun theCitiesNOAALeavesDark() {
        val g = gauges; val c = coast
        fun pick(la: Double, lo: Double) = Tide.pick(g, c, la, lo)
        class City(val name: String, val la: Double, val lo: Double, val most: Double)
        // a gauge in the same water, near
        for (x in listOf(City("Dublin", 53.35, -6.20, 5.0), City("Amsterdam", 52.37, 4.90, 25.0), City("Copenhagen", 55.68, 12.59, 21.0), City("Oslo", 59.90, 10.74, 3.0),
            City("Naples", 40.84, 14.25, 4.0), City("Tokyo", 35.65, 139.77, 2.0), City("Jakarta", -6.11, 106.88, 5.0), City("Melbourne", -37.84, 144.93, 5.0),
            City("Auckland", -36.84, 174.77, 3.0), City("Buenos Aires", -34.60, -58.37, 16.0), City("Veracruz", 19.20, -96.13, 2.0))) {
            val p = assertNotNull(pick(x.la, x.lo), x.name)
            assertEquals(Sea.Tier.GAUGE, p.tier, x.name); assertTrue(p.km < x.most, x.name)
        }
        // the open coast's model, with no gauge in reach (or none nearer than FAR with the coast right there)
        for (x in listOf(City("London", 51.51, -0.08, 45.0), City("Barcelona", 41.37, 2.18, 10.0), City("Athens", 37.94, 23.64, 25.0), City("Istanbul", 41.01, 28.98, 5.0),
            City("Tel Aviv", 32.08, 34.77, 20.0), City("Aqaba", 29.52, 35.00, 25.0), City("Dubai", 25.27, 55.30, 10.0), City("Mumbai", 18.94, 72.84, 12.0),
            City("Chennai", 13.08, 80.29, 15.0), City("Shanghai", 31.23, 121.49, 25.0), City("Incheon", 37.45, 126.60, 15.0))) {
            val p = assertNotNull(pick(x.la, x.lo), x.name)
            assertEquals(Sea.Tier.MODEL, p.tier, x.name); assertTrue(p.km < x.most, x.name)
        }
        assertNull(pick(48.86, 2.35), "Paris"); assertNull(pick(39.74, -104.99), "Denver"); assertNull(pick(55.75, 37.62), "Moscow")
        // Hamburg: the nearest gauge is Lübeck's, on the Baltic across the peninsula; the Elbe's own stands for it
        val near = assertNotNull(Tide.nearest(g, 53.54, 9.97))
        assertEquals(10.70, g.lon[near.place].toDouble(), 0.02, "Lübeck"); assertEquals(62.0, near.km, 2.0)
        assertTrue(Tide.size(g, near.place).twice < 10, "the Baltic's tide, centimeters")
        val hamburg = assertNotNull(pick(53.54, 9.97))
        assertEquals(Sea.Tier.GAUGE, hamburg.tier); assertEquals(9.04, g.lon[hamburg.place].toDouble(), 0.02, "on the Elbe")
        assertEquals(69.0, hamburg.km, 2.0); assertTrue(Tide.size(g, hamburg.place).twice > 100)
        // and in Lübeck, Lübeck's gauge: near, so never doubted
        val lubeck = assertNotNull(pick(53.87, 10.69)); assertEquals(near.place, lubeck.place); assertTrue(lubeck.km < 5)
        // two seas 60 km apart: each side of Panama gets its own (the Pacific's 4 m, the Caribbean's 30 cm)
        val pacific = assertNotNull(pick(8.95, -79.53)); val caribbean = assertNotNull(pick(9.35, -79.90))
        assertTrue(Tide.size(g, pacific.place).twice > 150); assertTrue(Tide.size(g, caribbean.place).twice < 15)
    }

    /** The rule itself, on tables small enough to read. */
    @Test fun whichTideStands() {
        class P(val lat: Double, val lon: Double, val m2: Int, val k1: Int)       // lat, lon, M2 mm, K1 mm
        fun table(vararg places: P) = Tide.Table(listOf("M2", "K1"), listOf(Tide.wave("M2"), Tide.wave("K1")),
            FloatArray(places.size) { places[it].lat.toFloat() }, FloatArray(places.size) { places[it].lon.toFloat() },
            ShortArray(places.size * 2) { (if (it % 2 == 0) places[it / 2].m2 else places[it / 2].k1).toShort() }, ShortArray(places.size * 2))
        fun pick(g: Tide.Table?, c: Tide.Table?) = Tide.pick(g, c, 0.0, 0.0)
        val k = 1 / 111.19      // a kilometer of latitude, in degrees
        // one gauge 10 km off, a cell 2 km off with quite another tide: near, so the gauge stands undoubted
        val ten = assertNotNull(pick(table(P(10 * k, 0.0, 50, 10)), table(P(-2 * k, 0.0, 1500, 10))))
        assertEquals(Sea.Tier.GAUGE, ten.tier); assertEquals(0, ten.place); assertEquals(10.0, ten.km, 0.01)
        // the gauge 30 km off, the coast's cell 2 km: a like tide stands; an unlike one is another sea's, and the next gauge is tried
        val g = table(P(30 * k, 0.0, 500, 100), P(35 * k, 0.0, 1400, 100))
        assertEquals(0, pick(g, table(P(-2 * k, 0.0, 1400, 100)))?.place, "under three times: one sea")
        assertEquals(1, pick(g, table(P(-2 * k, 0.0, 1600, 100)))?.place, "over three times: the next gauge")
        assertEquals(0, pick(g, table(P(-2 * k, 0.0, 1400, 400)))?.place, "the daily tide four times over, but 3 cm apart: nothing")
        assertEquals(Sea.Tier.MODEL, pick(g, table(P(-2 * k, 0.0, 1400, 2600)))?.tier, "a daily sea: neither gauge is its")
        // small tides are never another sea's: 2 cm against 12
        assertEquals(Sea.Tier.GAUGE, pick(table(P(30 * k, 0.0, 20, 0)), table(P(-2 * k, 0.0, 120, 0)))?.tier)
        // a cell farther than the gauge says nothing of the phone's sea
        assertEquals(Sea.Tier.GAUGE, pick(table(P(30 * k, 0.0, 50, 0)), table(P(-31 * k, 0.0, 1500, 0)))?.tier)
        assertEquals(Sea.Tier.MODEL, pick(table(P(30 * k, 0.0, 50, 0)), table(P(-29 * k, 0.0, 1500, 0)))?.tier)
        // past FAR with the coast's cell within HERE: the model, however like
        val far = assertNotNull(pick(table(P(41 * k, 0.0, 1000, 0)), table(P(-19 * k, 0.0, 1000, 0))))
        assertEquals(Sea.Tier.MODEL, far.tier); assertEquals(19.0, far.km, 0.01)
        assertEquals(Sea.Tier.GAUGE, pick(table(P(39 * k, 0.0, 1000, 0)), table(P(-19 * k, 0.0, 1000, 0)))?.tier)
        assertEquals(Sea.Tier.GAUGE, pick(table(P(41 * k, 0.0, 1000, 0)), table(P(-21 * k, 0.0, 1000, 0)))?.tier)
        // the reach, and tables missing
        assertNull(pick(table(P(76 * k, 0.0, 1000, 0)), table(P(-76 * k, 0.0, 1000, 0))))
        assertEquals(Sea.Tier.GAUGE, pick(table(P(74 * k, 0.0, 1000, 0)), null)?.tier)
        assertEquals(Sea.Tier.MODEL, pick(null, table(P(-74 * k, 0.0, 1000, 0)))?.tier)
        assertNull(pick(null, null))
        assertTrue(Tide.unlike(Tide.Size(10.0, 5.0), Tide.Size(100.0, 5.0))); assertFalse(Tide.unlike(Tide.Size(40.0, 5.0), Tide.Size(100.0, 5.0)))
    }

    /** The three tiers, first that answers: NOAA's while its copy covers now, else the tide's pick. */
    @Test fun noaaFirstThenTheTide() {
        val copy = SeaTest.copy; val g = gauges; val c = coast; val now = SeaTest.RUN + 9 * H
        // Brest: in NOAA's copy, and a gauge of TICON's too
        val noaa = assertNotNull(Sea.nearest(copy, 48.39, -4.49)); val pick = assertNotNull(Tide.pick(g, c, 48.39, -4.49))
        assertEquals(Sea.Tier.GAUGE, pick.tier); assertTrue(pick.km < 3)
        val first = assertNotNull(Tide.sea(copy, noaa, pick, g, c, now))
        assertEquals(Tide.Pick(Sea.Tier.NOAA, noaa.place, noaa.km), first.from); assertEquals(Sea.reading(copy, noaa.place, now), first.sea)
        assertFalse(first.sea.tide)
        // the copy not landed yet: the tide at once
        val waiting = assertNotNull(Tide.sea(null, null, pick, g, c, now))
        assertEquals(pick, waiting.from); assertEquals(Sea.Tier.GAUGE, waiting.sea.from); assertEquals(25, waiting.sea.sl.size)
        // the tide and NOAA's forecast agree at Brest on the shape of the day: high water within the hour
        val a = first.sea.sl.map { it!! }; val b = waiting.sea.sl.map { it!! }
        assertTrue(abs(a.indexOf(a.max()) - b.indexOf(b.max())) <= 1)
        assertEquals(a.max() - a.min(), b.max() - b.min(), 0.6, "meters of range")
        // the copy run out with no new one (the board down for good): the tide again
        val late = assertNotNull(Tide.sea(copy, noaa, pick, g, c, SeaTest.RUN + 60 * H))
        assertEquals(pick, late.from)
        // a copy with no place in reach: the tide; the model's tier reads the coast's table
        val mumbai = assertNotNull(Tide.pick(g, c, 18.94, 72.84))
        val m = assertNotNull(Tide.sea(copy, null, mumbai, g, c, now))
        assertEquals(Sea.Tier.MODEL, m.from.tier); assertEquals(Tide.reading(c, mumbai.place, now, Sea.Tier.MODEL), m.sea)
        val range = m.sea.sl.maxOf { it!! } - m.sea.sl.minOf { it!! }
        assertTrue(range > 1.5); assertTrue(range < 5.5, "Mumbai's tide, meters")
        // no tier: nothing; a pick whose table is missing: nothing, never a trap
        assertNull(Tide.sea(copy, null, null, g, c, now))
        assertNull(Tide.sea(null, null, mumbai, g, null, now))
        assertNull(Tide.sea(null, null, Tide.Pick(Sea.Tier.GAUGE, 99999, 1.0), g, c, now))
        assertNull(Tide.sea(null, null, Tide.Pick(Sea.Tier.NOAA, 0, 1.0), g, c, now))
    }

    /** Finding the place among both tables, 34,000 of them: a few milliseconds, once for each new place. */
    @Test fun findingThePlaceIsCheap() {
        val g = gauges; val c = coast
        for (k in 0 until 20) Tide.pick(g, c, 35.65 + k, 139.77)      // warm
        val t = System.nanoTime()
        for (k in 0 until 20) Tide.pick(g, c, 35.65 + k, 139.77)
        assertTrue((System.nanoTime() - t) / 20 / 1e9 < 0.05)
    }

    /** The ring's 25 hours cost next to nothing: a full table's worth of constants, well inside a frame. */
    @Test fun theRingsHoursAreCheap() {
        val parts = table.parts(5); assertEquals(120, parts.size)
        for (k in 0 until 20) Tide.reading(parts, 1_800_000_000_000 + k * 60000L)      // warm
        val t = System.nanoTime()
        for (k in 0 until 20) Tide.reading(parts, 1_800_000_000_000 + k * 60000L)
        assertTrue((System.nanoTime() - t) / 20 / 1e9 < 0.02, "Anchorage's 120, 27 moments")
    }
}
