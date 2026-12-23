package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Advances
import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.SVG
import com.rossgoodwin.glass.core.draw.Words
import com.rossgoodwin.glass.core.draw.advances
import com.rossgoodwin.glass.core.draw.letters
import com.rossgoodwin.glass.core.runes.Rune
import java.io.File
import java.lang.reflect.Modifier
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** The trips the certificate's tests share, each flown once. From TransitCertificateTests.swift. */
internal object CertTrips {
    /** 2026-12-14 00:00 UTC. */
    const val day = 1_797_206_400.0
    val sky = Ephemeris()

    /** A trip flown by the autopilot from a hold over `from`, through the plan, to its end. */
    fun fly(from: Orb, legs: List<Leg>, days: Double = 3.0): Trip {
        val f = Flight.over(Body.orb(from), 35_786.0, day, sky)
        f.file(Plan(legs))
        f.advance(day + days * 86_400, sky)
        return f.trip ?: throw IllegalStateException("the flight did not end in a trip: ${f.status} ${f.log}")
    }

    val mars: Trip by lazy { fly(Orb.EARTH, listOf(Leg.To(Body.mars, 10_000.0))) }
    val neptune: Trip by lazy { fly(Orb.EARTH, listOf(Leg.Past(Body.jupiter, 100_000.0), Leg.To(Body.neptune, 50_000.0))) }
    val mercury: Trip by lazy { fly(Orb.VENUS, listOf(Leg.To(Body.mercury, 5_000.0))) }
    /** To a moon, past an asteroid. */
    val titan: Trip by lazy { fly(Orb.EARTH, listOf(Leg.Past(Body.named("ceres")!!, 5_000.0), Leg.To(Body.named("titan")!!, 5_000.0))) }
    val ceres: Trip by lazy { fly(Orb.EARTH, listOf(Leg.To(Body.named("ceres")!!, 1_000.0))) }

    /** Every string in the draft, for the checks on the words. */
    val draftStrings: List<String> by lazy {
        val out = ArrayList<String>()
        fun walk(v: Any?) {
            when (v) {
                is String -> out.add(v)
                is Map<*, *> -> v.values.forEach { walk(it) }
                is Collection<*> -> v.forEach { walk(it) }
            }
        }
        for (field in Certificate.Words::class.java.declaredFields) {
            if (Modifier.isStatic(field.modifiers)) continue
            field.isAccessible = true
            walk(field.get(Certificate.Words.draft))
        }
        out
    }

    class Boxed(val op: DrawOp, val box: DoubleArray)

    /**
     * Everything a sheet draws, with each thing's box on the sheet: paths by their points, text by its face's table of
     * advances, or by the mono face's advance where a face has none (wider than the condensed face's, so the box errs
     * outward).
     */
    fun boxes(p: Pict): List<Boxed> {
        val out = ArrayList<Boxed>(); var m = Affine.identity; val stack = ArrayList<Affine>()
        fun box(pts: List<DoubleArray>, grow: Double = 0.0): DoubleArray {
            val q = pts.map { m.apply(it[0], it[1]) }
            return doubleArrayOf(q.minOf { it[0] } - grow, q.minOf { it[1] } - grow, q.maxOf { it[0] } + grow, q.maxOf { it[1] } + grow)
        }
        fun points(g: GPath): List<DoubleArray> = g.els.flatMap { e ->
            when (e) {
                is PathEl.Move -> listOf(doubleArrayOf(e.x, e.y))
                is PathEl.Line -> listOf(doubleArrayOf(e.x, e.y))
                is PathEl.Curve -> listOf(doubleArrayOf(e.c1x, e.c1y), doubleArrayOf(e.c2x, e.c2y), doubleArrayOf(e.x, e.y))
                is PathEl.Circle -> listOf(doubleArrayOf(e.x - e.r, e.y - e.r), doubleArrayOf(e.x + e.r, e.y - e.r), doubleArrayOf(e.x - e.r, e.y + e.r), doubleArrayOf(e.x + e.r, e.y + e.r))
                PathEl.Close -> emptyList()
            }
        }
        for (o in p.ops) {
            when (o) {
                DrawOp.Save -> stack.add(m)
                DrawOp.Restore -> m = if (stack.isEmpty()) Affine.identity else stack.removeAt(stack.size - 1)
                is DrawOp.Transform -> m = m.after(o.m)
                is DrawOp.FillPath -> out.add(Boxed(o, box(points(o.path))))
                is DrawOp.StrokePath -> out.add(Boxed(o, box(points(o.path), grow = o.pen.w / 2)))
                is DrawOp.Text -> {
                    val t = o.words
                    val w = t.face.advances?.width(t.text, t.size, t.spacing) ?: (t.text.letters() * (0.6 + t.spacing) * t.size)
                    val x0 = if (t.align == Align.LEFT) t.x else if (t.align == Align.RIGHT) t.x - w else t.x - w / 2
                    out.add(Boxed(o, box(listOf(doubleArrayOf(x0, t.y - t.size), doubleArrayOf(x0 + w, t.y - t.size), doubleArrayOf(x0, t.y + 0.3 * t.size), doubleArrayOf(x0 + w, t.y + 0.3 * t.size)))))
                }
                is DrawOp.Clip, is DrawOp.SetBlend, is DrawOp.Layer -> {}
            }
        }
        return out
    }

    fun texts(p: Pict): List<String> = p.flat.mapNotNull { (it as? DrawOp.Text)?.words?.text }

    /** Where the certificate's font files are, if they are at hand: a folder named by GLASS_CERT_FONTS, or the app's. */
    fun fonts(): File? {
        val named = System.getenv("GLASS_CERT_FONTS")
        val dirs = listOfNotNull(named?.let { File(it) }, File("../app/src/main/assets/fonts"), File("app/src/main/assets/fonts"))
        return dirs.firstOrNull { it.isDirectory }
    }
}

// The certificate of a completed trip: its figures as text, its words, and its sheet.
// From TransitCertificateTests.swift.
class TransitCertificateTest {
    private val C = Certificate
    private val day = CertTrips.day
    private val sky = CertTrips.sky

    @Test fun aMoonAndAnAsteroidOnTheSheet() {
        val trip = CertTrips.titan; val words = Certificate.Words.draft
        assertEquals("moon.titan", trip.to.key); assertEquals(listOf("minor.1"), trip.passed.map { it.key }); assertEquals(Body.earth, trip.from)
        // they go by their proper names, with no article and no number
        assertEquals("Titan", words.name(trip.to)); assertEquals("Titan", words.label(trip.to))
        assertEquals("Ceres", words.name(trip.passed[0])); assertEquals(words.bodies[Orb.EARTH], words.name(Body.earth))
        val texts = CertTrips.texts(C.picture(trip, sky))
        assertTrue(texts.any { it.contains("Titan") }, "$texts")
        assertTrue(texts.any { it.contains("Ceres") }, "$texts")
        assertFalse(texts.any { it.contains("the Titan") || it.contains("the Ceres") || it.contains("1 Ceres") })
        for (t in texts) assertFalse(t.contains("{"), t)
        // the plan: Titan is marked where Saturn is, Ceres where it is, and the belt is a band between its edges
        val plan = RoutePlan(trip, sky, 100.0)
        val saturn = sky.place(Orb.SATURN, trip.arrived); val ceres = Transit.place(trip.passed[0], trip.arrived, sky)
        assertEquals(saturn, RoutePlan.place(trip.to, trip.arrived, sky))
        assertEquals(ceres, RoutePlan.place(trip.passed[0], trip.arrived, sky))
        assertEquals(saturn.x / Transit.au * plan.scale, plan.route.last()[0], 1e-6)
        assertEquals(ceres.x / Transit.au * plan.scale, plan.route[1][0], 1e-6)
        val belt = plan.belt ?: fail("the belt fits inside Saturn's orbit")
        assertEquals(2.06, belt.inner / plan.scale, 0.01); assertEquals(3.28, belt.outer / plan.scale, 0.01)
        // the table of places: the planets, and Titan's own row after them; a trip to a planet has the planets alone
        assertTrue(texts.contains("Titan")); assertFalse(CertTrips.texts(C.picture(CertTrips.mars, sky)).contains("Titan"))
        // to Ceres: the belt on its plan too, and Ceres's row
        val toCeres = CertTrips.texts(C.picture(CertTrips.ceres, sky))
        assertTrue(toCeres.contains("Ceres"), "$toCeres")
        val near = RoutePlan(CertTrips.ceres, sky, 100.0)
        val band = assertNotNull(near.belt); assertTrue(band.outer <= 100)
        // a trip that stays inside Mars's orbit has no belt to show
        assertNull(RoutePlan(CertTrips.mercury, sky, 100.0).belt)
        // serials: each its own
        assertNotEquals(trip.serial, CertTrips.ceres.serial)
    }

    // Figures as text

    @Test fun numbers() {
        assertEquals("0", C.grouped(0))
        assertEquals("999", C.grouped(999))
        assertEquals("1,000", C.grouped(1_000))
        assertEquals("4,512,345,678", C.grouped(4_512_345_678))
        assertEquals("-12,345", C.grouped(-12_345))
        assertEquals("1,482.337", C.fixed(1482.3374, 3))
        assertEquals("0.199840", C.fixed(0.19984, 6))
        assertEquals("3", C.fixed(2.5, 0))
        assertEquals("0.000", C.fixed(0.0004, 3))
        assertEquals("0.000", C.fixed(-0.0004, 3), "nothing is never negative")
        assertEquals("-3.14", C.fixed(-3.14159, 2))
        assertEquals("12345.7", C.fixed(12_345.678, 1, grouping = false))
        assertEquals("0", C.fixed(Double.NaN, 2))
        assertEquals("00000000", C.hex(0))
        assertEquals("001A2B3C", C.hex(0x1A2B3C))
        assertEquals("FFFFFFFF", C.hex(0xFFFF_FFFFL))
    }

    @Test fun theDateIsWorkedOutHere() {
        assertEquals("1970-01-01 00:00:00 UTC", C.utc(0.0))
        assertEquals("2026-12-14 00:00:00 UTC", C.utc(day))
        assertEquals("2026-12-14 23:59:59 UTC", C.utc(day + 86_399.9))
        assertEquals("2000-02-29 00:00:00 UTC", C.utc(951_782_400.0), "a leap day in a century year that has one")
        assertEquals("2100-02-28 23:59:59 UTC", C.utc(4_107_542_399.0))
        assertEquals("2100-03-01 00:00:00 UTC", C.utc(4_107_542_400.0), "2100 has no leap day")
        assertEquals("1969-12-31 23:59:59 UTC", C.utc(-1.0))
        // against the JVM's own calendar, a day at a time across sixty years
        for (i in 0 until 22_000) {
            val t = i.toDouble() * 86_400 + (i % 86_400).toDouble()
            val d = Instant.ofEpochSecond(t.toLong()).atZone(ZoneOffset.UTC); val c = C.civil(t)
            assertEquals(listOf(d.year, d.monthValue, d.dayOfMonth, d.hour, d.minute, d.second), listOf(c.year, c.month, c.day, c.hour, c.minute, c.second))
        }
    }

    @Test fun spansAndLists() {
        assertEquals("6.012 s", C.span(6.0124, millis = true))
        assertEquals("1 min 0.000 s", C.span(59.9996, millis = true))
        assertEquals("20 h 35 min 12.345 s", C.span(74_112.345, millis = true))
        assertEquals("20 h 35 min 13 s", C.span(74_112.6))
        assertEquals("1 h 0 min 0 s", C.span(3600.0))
        assertEquals("1 d 1 h 1 min 1 s", C.span(90_061.0))
        assertEquals("0 s", C.span(0.0))
        assertEquals("", C.list(emptyList(), "and"))
        assertEquals("Jupiter", C.list(listOf("Jupiter"), "and"))
        assertEquals("Jupiter and Saturn", C.list(listOf("Jupiter", "Saturn"), "and"))
        assertEquals("Jupiter, Saturn, and Uranus", C.list(listOf("Jupiter", "Saturn", "Uranus"), "and"), "the serial comma")
        assertEquals("1 to 2, {c}", C.filled("{a} to {b}, {c}", mapOf("a" to "1", "b" to "2")))
        assertEquals(listOf("one two", "three", "four"), C.wrapped("one two three four", 9))
        assertEquals(listOf("it took", "20 h 35 min", "in all"), C.wrapped("it took 20 h 35 min in all", 12), "a figure never breaks inside itself")
    }

    @Test fun theFiguresComeFromTheTrip() {
        val t = CertTrips.neptune; val f = Certificate.Figures.of(t, sky)
        assertEquals("Earth", f.from); assertEquals("the Earth", f.fromName)
        assertEquals("Neptune", f.to); assertEquals("Jupiter", f.passed)
        assertEquals(C.hex(t.serial), f.serial); assertEquals(8, f.serial.length)
        assertEquals("2026-12-14 00:00:00 UTC", f.departed)
        assertEquals(C.fixed(t.arrived - t.left - t.own, 3) + " s", f.lag)
        assertTrue(f.mean.startsWith("0.19"), f.mean)
        assertEquals(C.fixed(t.flown, 0) + " km", f.km)
        // the light that reached the Earth at departure left Neptune about four hours before
        val age = C.lightAge(t, sky)!!
        assertEquals((sky.place(Orb.NEPTUNE, t.left) - sky.place(Orb.EARTH, t.left)).length / Transit.c, age, 2.0)
        assertTrue(f.light.startsWith("4 h "), f.light)

        val round = t.copy(from = t.to)
        assertNull(C.lightAge(round, sky))
        val loose = t.copy(from = null, passed = emptyList())
        val g = Certificate.Figures.of(loose, sky)
        assertEquals(Certificate.Words.draft.openSpace, g.from); assertEquals(Certificate.Words.draft.noFigure, g.light); assertEquals(Certificate.Words.draft.nothing, g.passed)
        val said = C.statement(loose, sky)
        assertTrue(said.contains("open space")); assertFalse(said.contains("passed")); assertFalse(said.contains("{"), said)
    }

    @Test fun theStatement() {
        val s = C.statement(CertTrips.neptune, sky)
        assertTrue(s.startsWith("The craft left the Earth on 2026-12-14 00:00:00 UTC and came to a hold over Neptune on "), s)
        assertTrue(s.contains("it passed Jupiter,")); assertTrue(s.contains("Neptune was seen from the Earth as it had been 4 h "))
        assertFalse(s.contains("{"), "every figure was filled in: $s")
        assertFalse(C.statement(CertTrips.mars, sky).contains("passed"), "a sentence with no figure is left out")
    }

    // The words

    @Test fun theDraftKeepsTheVoicesRules() {
        val all = CertTrips.draftStrings
        assertTrue(all.size > 60)
        assertEquals("Certificate of Trip Completion", Certificate.Words.draft.title)
        assertEquals("Glass", Certificate.Words.draft.issuer)
        assertEquals(Orb.entries.toSet(), Certificate.Words.draft.bodies.keys.toSet())
        // one of the Swift's words is put together here, so that this file never spells it
        val banned = listOf("pilot", "airline", "flight" + " " + "club", "modelled", "colour", "centre", "kilometre", "drug", "dose", "psychedel",
            "warrant", "liab", "licen", "legal", "valid", "void")
        for (s in all) {
            assertFalse(s.isEmpty())
            assertFalse(s.contains("—") || s.contains("–") || s.contains("--"), "no dash: $s")
            assertFalse(Regex("""\bAI\b""").containsMatchIn(s), s)
            val low = s.lowercase()
            for (word in banned) assertFalse(low.contains(word), "$word: $s")
            // a list of three or more written out by hand takes its serial comma
            assertFalse(Regex("""\w+, \w+ (and|or) """).containsMatchIn(s), s)
            assertFalse(Regex("""\b(today|now|recently|this year|yesterday|tomorrow)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s), "nothing places the writing at a moment: $s")
        }
        // every key a template names is one the figures give
        val keys = Certificate.Figures.of(CertTrips.mars, sky).keys(sentence = true).keys + setOf("points", "list")
        for (s in all) {
            var rest = s
            while (true) {
                val a = rest.indexOf('{'); if (a < 0) break
                val b = rest.indexOf('}', a); if (b < 0) break
                assertTrue(keys.contains(rest.substring(a + 1, b)), s)
                rest = rest.substring(b + 1)
            }
        }
        // the constants the fine print states
        assertTrue(all.any { it.contains("299,792.458") }); assertEquals(299_792.458, Transit.c)
        assertTrue(all.any { it.contains("149,597,870.7") }); assertEquals(149_597_870.7, Transit.au)
        assertTrue(all.any { it.contains("one fifth") }); assertEquals(0.2, Transit.top)
        assertTrue(all.any { it.contains("612 by 792") }); assertEquals(listOf(612.0, 792.0), listOf(Certificate.width, Certificate.height))
    }

    // The sheet

    @Test fun thePageIsALetterSheetWithEverythingOnIt() {
        for (trip in listOf(CertTrips.mars, CertTrips.neptune, CertTrips.mercury)) {
            val p = C.picture(trip, sky)
            assertEquals(listOf(612.0, 792.0), listOf(p.w, p.h))
            assertTrue(p.ops.size > 300)
            val boxes = CertTrips.boxes(p)
            for (it in boxes) {
                val b = it.box
                assertTrue(b[0] >= -0.01 && b[1] >= -0.01 && b[2] <= 612.01 && b[3] <= 792.01, "off the sheet: ${b.toList()} ${it.op.toString().take(160)}")
                assertTrue(b.all { v -> v.isFinite() })
            }
            // only the paper itself reaches the sheet's edge: everything else keeps inside the outer hairline
            val ink = boxes.drop(1)
            assertTrue(ink.all { it.box[0] >= 19 && it.box[1] >= 19 && it.box[2] <= 593 && it.box[3] <= 773 })
        }
    }

    @Test fun nothingAPDFWouldHoldBadly() {
        val p = C.picture(CertTrips.neptune, sky, rune = Rune.decode("b151480Rz"))
        assertEquals(p.flat.size, p.ops.size, "no layer")
        var depth = 0
        for (o in p.ops) {
            when (o) {
                is DrawOp.Clip -> assertFalse(o.inverse, "an inverse clip becomes a bitmap in a PDF")
                is DrawOp.SetBlend -> fail("no blend")
                is DrawOp.Layer -> fail("no layer")
                is DrawOp.FillPath -> { val f = o.fill; if (f is Fill.Solid) assertEquals(1.0, f.color.a, "opaque ink only") else fail("no gradient") }
                is DrawOp.StrokePath -> { assertEquals(1.0, o.pen.color.a); assertNull(o.pen.dash) }
                is DrawOp.Text -> { assertEquals(1.0, o.words.fill?.a); assertEquals(1.0, o.words.stroke?.color?.a ?: 1.0) }
                DrawOp.Save -> depth += 1
                DrawOp.Restore -> { depth -= 1; assertTrue(depth >= 0) }
                is DrawOp.Transform -> assertTrue(depth > 0, "a transform never outlives its save")
            }
        }
        assertEquals(0, depth, "every save restored")
    }

    @Test fun theSameTripTheSameSheet() {
        val a = SVG.render(C.picture(CertTrips.neptune, sky)); val b = SVG.render(C.picture(CertTrips.neptune, Ephemeris()))
        assertEquals(a, b)
        assertNotEquals(a, SVG.render(C.picture(CertTrips.mars, sky)))
        assertNotEquals(SVG.render(C.picture(CertTrips.mars, sky)), SVG.render(C.picture(CertTrips.mercury, sky)))
        // one second's difference in the arrival is a different sheet: its serial, its figures, its ornaments
        val later = CertTrips.mars.copy(arrived = CertTrips.mars.arrived + 1, serial = (CertTrips.mars.serial + 1) and 0xFFFF_FFFFL)
        assertNotEquals(SVG.render(C.picture(CertTrips.mars, sky)), SVG.render(C.picture(later, sky)))
    }

    @Test fun theFinePrintStatesThisTrip() {
        for (trip in listOf(CertTrips.mars, CertTrips.neptune, CertTrips.mercury)) {
            val f = Certificate.Figures.of(trip, sky); val all = CertTrips.texts(C.picture(trip, sky))
            val micro = all.filter { it.letters() > 120 }
            assertTrue(micro.size >= 8)
            assertEquals(4, micro.count { it.contains("NO. ${f.serial}.") }, "the figures' row on each of the four sides")
            assertTrue(micro.any { it.contains(f.km.uppercase()) && it.contains(f.departed) && it.contains(f.lag.uppercase()) })
            assertEquals(3, all.count { it == "No. ${f.serial}" }, "the serial at left, at right and under the seal")
            assertTrue(all.contains("Certificate") && all.contains("of Trip Completion"), "the title, on its two lines")
            for (value in listOf(f.from, f.to, f.departed, f.arrived, f.elapsed, f.own, f.lag, f.km, f.au, f.mean, f.passed, f.light)) {
                assertTrue(all.contains(value), "the table states $value")
            }
            assertTrue(micro.all { it == it.uppercase() })
        }
    }

    @Test fun theRoutesScaleComesFromTheTrip() {
        val near = RoutePlan(CertTrips.mercury, sky, 78.0); val far = RoutePlan(CertTrips.neptune, sky, 78.0)
        assertEquals(emptyList(), near.small); assertEquals(listOf(Orb.MERCURY, Orb.VENUS), near.drawn)
        assertTrue(near.beyond.contains(Orb.EARTH) && near.beyond.contains(Orb.PLUTO))
        assertEquals(listOf(Orb.MERCURY, Orb.VENUS), far.small, "under two points at Neptune's scale")
        assertEquals(listOf(Orb.EARTH, Orb.MARS, Orb.JUPITER, Orb.SATURN, Orb.URANUS, Orb.NEPTUNE), far.drawn); assertEquals(listOf(Orb.PLUTO), far.beyond)
        assertEquals(78.0, far.scale * sky.place(Orb.NEPTUNE, CertTrips.neptune.arrived).length / Transit.au, 0.5)
        assertEquals(3, far.route.size); assertTrue(far.length > 78)
        for (p in far.route + near.route) assertTrue(hypot(p[0], p[1]) <= 78.001)
        // the notes say what was left out, in the frame's microtext too
        val notes = C.notes(far, Certificate.Words.draft)
        assertTrue(notes.contains("Too small to draw at this scale: the orbits of Mercury and Venus."), "$notes")
        assertTrue(notes.contains("Beyond the frame: the orbits of Pluto."))
        assertTrue(CertTrips.texts(C.picture(CertTrips.neptune, sky)).any { it.contains("THE ORBITS OF MERCURY AND VENUS") })
        // the Earth to the Moon: no length at all at this scale, and the sheet says so
        val hop = CertTrips.mars.copy(to = Body.moon, passed = emptyList())
        val moon = RoutePlan(hop, sky, 78.0)
        assertTrue(moon.length < 1)
        assertTrue(C.notes(moon, Certificate.Words.draft).contains(Certificate.Words.draft.mapShort))
        assertTrue(CertTrips.texts(C.picture(hop, sky)).contains("Moon"))
    }

    @Test fun theTypeIsADiplomas() {
        assertEquals(listOf("Certificate", "of Trip Completion"), C.titleLines("Certificate of Trip Completion"))
        assertEquals(listOf("Certificate"), C.titleLines("Certificate"))
        // a line breaks by its measured width, never inside a figure, and never runs past the measure
        val lines = C.wrapped("it took 20 h 35 min in all", Face.SERIF, 10.0, Advances.serif.width("20 h 35 min", 10.0) + 1)
        assertEquals(listOf(listOf("it", "took"), listOf("20 h 35 min"), listOf("in", "all")), lines)
        for (trip in listOf(CertTrips.mars, CertTrips.neptune, CertTrips.mercury)) {
            val p = C.picture(trip, sky)
            val every: List<Words> = p.flat.mapNotNull { (it as? DrawOp.Text)?.words }
            val faces: Map<Face, List<Words>> = every.groupBy { it.face }
            assertEquals(listOf("Certificate", "of Trip Completion"), faces[Face.BLACKLETTER]?.map { it.text }, "the title alone is in blackletter")
            assertEquals(listOf(Certificate.Words.draft.witnessName), faces[Face.SCRIPT]?.map { it.text })
            assertTrue(faces[Face.SERIF_ITALIC]?.any { it.text == Certificate.Words.draft.lead } ?: false)
            assertNull(faces[Face.CLOCK]); assertNull(faces[Face.FIGURE]); assertNull(faces[Face.GLYPH])
            // fine print and the serial stay fixed-pitch, and nothing small is set in the ornate faces
            for (t in faces[Face.MONO] ?: emptyList()) assertTrue(t.size <= 3 || t.text.startsWith("No. "), t.text)
            for (t in every) if (t.size <= 3) assertEquals(Face.MONO, t.face)
            // every measured line keeps inside the margins the words keep
            val statement = (faces[Face.SERIF] ?: emptyList()).filter { it.size >= 5 && it.y > 420 && it.y < 485 }
            assertTrue(statement.size > 20)
            for (t in statement) {
                val w = Advances.serif.width(t.text, t.size); val x0 = if (t.align == Align.CENTER) t.x - w / 2 else t.x
                assertTrue(x0 >= 79.9 && x0 + w <= 532.1, "${t.text} $x0 $w")
            }
            assertTrue(statement.map { it.y }.toSet().size <= 5)
        }
    }

    @Test fun theSealTakesARune() {
        val rune = assertNotNull(Rune.decode("b151480Rz"))
        val plain = C.picture(CertTrips.mars, sky); val sealed = C.picture(CertTrips.mars, sky, rune = rune)
        assertNotEquals(SVG.render(plain), SVG.render(sealed))
        assertEquals(CertTrips.texts(plain), CertTrips.texts(sealed), "the rune changes the seal's middle and no word")
    }

    /**
     * With TRANSIT_FRAMES set, five certificates as SVG to look at, in the folder it names (or the temporary folder's
     * transit-certs when it names none), with the faces inside when their files are at hand.
     */
    @Test fun writeTheSheetsWhenAsked() {
        val asked = System.getenv("TRANSIT_FRAMES") ?: return
        val dir = if (asked.startsWith("/")) File(asked) else File(System.getProperty("java.io.tmpdir"), "transit-certs")
        dir.mkdirs()
        val css = StringBuilder()
        val fonts = CertTrips.fonts()
        if (fonts != null) {
            for ((file, family, weight, style) in listOf(
                listOf("dm-mono-400", "DM Mono", "400", "normal"), listOf("sofia-250", "Sofia Sans Extra Condensed", "250", "normal"),
                listOf("sofia-300", "Sofia Sans Extra Condensed", "300", "normal"), listOf("manufacturing-consent-400", "Manufacturing Consent", "400", "normal"),
                listOf("eb-garamond-400", "EB Garamond", "400", "normal"), listOf("eb-garamond-400-italic", "EB Garamond", "400", "italic"),
                listOf("pinyon-script-400", "Pinyon Script", "400", "normal"),
            )) {
                val f = File(fonts, "$file.ttf"); if (!f.isFile) continue
                css.append("@font-face{font-family:'$family';font-weight:$weight;font-style:$style;src:url(data:font/ttf;base64,${java.util.Base64.getEncoder().encodeToString(f.readBytes())})}")
            }
        }
        for ((name, trip) in listOf("earth-mars" to CertTrips.mars, "earth-jupiter-neptune" to CertTrips.neptune, "venus-mercury" to CertTrips.mercury,
            "earth-ceres-titan" to CertTrips.titan, "earth-ceres" to CertTrips.ceres)) {
            File(dir, "$name.svg").writeText(SVG.render(C.picture(trip, sky), css.toString()))
        }
    }
}
