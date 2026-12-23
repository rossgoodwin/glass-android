package com.rossgoodwin.glass.core.lines

import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The pictures' rules beyond the twin: JavaScript's \s and \b written out (no passage on the page holds a hair space
// or an accented letter, so the icons twin can't see them), the browser's number writing, and the motions held to
// what headless Chrome computes from the page's own CSS (twins/lines/motion.json).
class LinesPicturesTest {
    private val I = LinesIcons

    @Test fun everyJavaScriptSpaceEndsASentence() {
        LinesFixtures.words()
        val spaces = listOf(0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0xA0, 0x1680, 0x2000, 0x2005, 0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF)
        for (c in spaces) {
            val t = "A dog." + c.toChar() + "A house."
            assertEquals(listOf("dog", "stop", "house"), I.pick(t).map { it.k }, String.format("U+%04X", c))
        }
        // not spaces to JavaScript: the zero-width space, the next line, the Mongolian vowel separator
        for (c in listOf(0x200B, 0x0085, 0x180E)) {
            val t = "A dog." + c.toChar() + "A house."
            assertEquals(listOf("dog", "house"), I.pick(t).map { it.k }, String.format("U+%04X", c))
        }
        // only a space after . ? ! or : cuts, and a run of them is one cut
        assertEquals(listOf("dog", "house"), I.pick("A dog,  a house").map { it.k })
        assertEquals(listOf("dog", "stop", "house"), I.pick("A dog: \t a house").map { it.k })
    }

    @Test fun leftIsAWordByTheBrowsersRule() {
        LinesFixtures.words()
        // \b counts only A to Z, a to z, 0 to 9 and _ as word characters, so "left" beside an accented letter is a word
        assertEquals(-1, I.pick("Outside éleft, a dog.").firstOrNull()?.out)
        assertEquals(1, I.pick("Outside left_ a dog.").firstOrNull()?.out)
        assertEquals(1, I.pick("Outside lefty, a dog.").firstOrNull()?.out)
        assertEquals(-1, I.pick("Outside, to the left, a dog.").firstOrNull()?.out)
    }

    @Test fun wordsAreCodeUnitsNotCharacters() {
        LinesFixtures.words()
        // a dotted capital I lowers to i and a combining dot: JavaScript keeps the i
        assertEquals(listOf("dog"), I.pick("A DOG.").map { it.k })
        assertEquals(listOf("dog"), I.pick("İt is a dog").map { it.k })
        assertEquals(listOf(), I.pick("the dóg").map { it.k })               // d, o, an accent, g: two words, "do" and "g"
        assertEquals(listOf("bowl"), I.pick("the dog’s bowl").map { it.k })   // "dog's" is a word of its own
    }

    /** The word rules come from a file beside the story; one of another shape is refused whole, and the rules stand. */
    @Test fun wordRulesOfAnotherShapeAreRefused() {
        val before = I.WORDS
        for (bad in listOf("{}", "[[\"^(dog)$\"]]", "[[\"^(dog)$\",\"no such picture\"]]", "[[\"dog\",\"dog\"]]", "[[\"^(d.g)$\",\"dog\"]]", "[[\"^(dog)$\",\"dog\",1]]"))
            assertFailsWith<IllegalArgumentException>(bad) { I.words(bad) }
        assertEquals(before, I.WORDS)
    }

    @Test fun numbersAndTheConstructor() {
        assertEquals("#007", I.of("007"))
        assertEquals("#11", I.of("eleven"))
        assertNull(I.of("constructor"))   // the page finds the object's own constructor here
        assertNull(I.of("١"))        // an Arabic-Indic one is no digit to \d
    }

    @Test fun toFixedAsTheBrowserWritesIt() {
        val F = LinesJs::fixed
        assertEquals("1.00", F(1.005, 2))       // the double is just under 1.005
        assertEquals("0.13", F(0.125, 2))       // an exact tie goes up
        assertEquals("3", F(2.5, 0))
        assertEquals("-0.13", F(-0.125, 2))
        assertEquals("-0.00", F(-0.001, 2))
        assertEquals("0.00", F(-0.0, 2))
        assertEquals("0.50", F(0.5, 2))
        assertEquals("0.000", F(1e-300, 3))
        assertEquals("123456.0", F(123456.0, 1))
        assertEquals("2.67", F(2.675, 2))
        assertEquals("1.000", F(1.0005, 3))
        assertEquals("1e+21", F(1e21, 2))
    }

    @Test fun numbersWrittenAsJavaScriptWritesThem() {
        val S = LinesJs::string
        assertEquals("1e+21", S(1e21))
        assertEquals("1.5e-7", S(1.5e-7))
        assertEquals("1e-7", S(1e-7))
        assertEquals("0.000001", S(0.000001))
        assertEquals("123456789012345680000", S(123456789012345680000.0))
        assertEquals("1700000000123.5", S(1700000000123.5))
        assertEquals("0", S(-0.0))
        assertEquals("0.30000000000000004", S(0.1 + 0.2))
        assertEquals("5e-324", S(5e-324))
        assertEquals("1.7976931348623157e+308", S(1.7976931348623157e308))
        assertEquals("1,234,567", LinesJs.grouped(1234567))
        assertEquals("999", LinesJs.grouped(999))
        assertEquals(4294967295L, LinesJs.uint32(-1.0))
        assertEquals(5L, LinesJs.uint32(4294967296.0 + 5.9))
    }

    // ---- the motions against Chrome

    /** A computed transform ("none" or "matrix(a, b, c, d, e, f)") as six numbers. */
    private fun matrix(s: String): List<Double> {
        if (s == "none") return listOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        return s.drop(7).dropLast(1).split(",").filter { it.isNotEmpty() }.map { it.trim { c -> c == ' ' || c == '\t' }.toDouble() }
    }

    /**
     * Chrome writes six significant figures, so a pose is held to within 5e-6 of the figure's size (and 1e-5 at
     * zero). Every one of motion.json's 216 cases (12 motions at 18 moments) is held, none left out.
     */
    @Test fun poseIsWhatChromeShows() {
        val doc = LinesFixtures.json("motion.json")
        assertEquals(List(12) { 0.0 }, doc["delays"]?.array?.mapNotNull { it.double },
            "Chrome drops the pictures' --d: the page's cascade sets every delay back to 0")
        val bad = ArrayList<String>()
        var n = 0
        var worst = 0.0
        fun near(a: Double, b: Double): Boolean { worst = max(worst, abs(a - b)); return abs(a - b) <= max(1e-5, 5e-6 * abs(b)) }
        fun shown(l: List<Double>) = l.joinToString(", ", "[", "]") { LinesJs.string(it) }
        for (c in doc["cases"]!!.array!!) {
            n++
            val cls = c["in"]!!["cls"]!!.string!!
            val t = c["in"]!!["t"]!!.double!!
            val o = c["out"]!!
            val p = LinesMotion.pose(cls, t, delay = LinesMotion.pageDelay(-1.23))!!
            val r = p.rot * Math.PI / 180
            val mine = listOf(LinesJs.cos(r) * p.sx, LinesJs.sin(r) * p.sx, -LinesJs.sin(r) * p.sy, LinesJs.cos(r) * p.sy, p.tx, p.ty)
            val want = matrix(o["transform"]!!.string!!)
            val op = o["opacity"]!!.string!!.toDouble()
            val dash = o["dash"]!!.string!!.dropLast(2).toDouble()
            if (!mine.zip(want).all { near(it.first, it.second) } || !near(p.opacity, op) || !near(p.dash, dash)) {
                bad.add("$cls at ${LinesJs.string(t)}: chrome ${shown(want)} ${LinesJs.string(op)} ${LinesJs.string(dash)}, " +
                    "pose ${shown(mine)} ${LinesJs.string(p.opacity)} ${LinesJs.string(p.dash)}")
            }
            // the origin, in shares of the part's own box (a path from (4, 4) to (14, 14): 10 by 10)
            val org = o["origin"]!!.string!!.split(" ").filter { it.isNotEmpty() }.map { it.dropLast(2).toDouble() / 10 }
            if (org != listOf(p.ox, p.oy)) bad.add("$cls origin: chrome ${shown(org)}, pose ${shown(listOf(p.ox, p.oy))}")
            assertEquals("fill-box", o["box"]?.string)
        }
        // (the Swift writes the gap with its own number writing; here it is JavaScript's, the port's one way to write a double)
        println("MOTION: ${n - bad.size} of $n cases match Chrome, the largest gap ${LinesJs.string(worst)}")
        assertEquals(216, n)
        assertTrue(bad.isEmpty(), bad.take(25).joinToString("\n"))
    }

    @Test fun poseOwnRules() {
        val M = LinesMotion
        // the timing curves: their ends, ease-in-out's symmetry, linear as itself
        for (i in 0..20) {
            val p = 0.0 + i * 0.05
            assertEquals(1.0, M.ease("ease-in-out", p) + M.ease("ease-in-out", 1 - p), 1e-9)
            assertEquals(p, M.ease("linear", p))
        }
        assertEquals(0.0, M.ease("ease-in", 0.0)); assertEquals(1.0, M.ease("ease-in", 1.0))
        // alternate: there and back; alternate-reverse starts at the far end
        assertEquals(-24.0, M.pose("swL", 0.0)!!.rot, 1e-9)
        assertEquals(24.0, M.pose("swL", 1.1)!!.rot, 1e-9)
        assertEquals(24.0, M.pose("swR", 0.0)!!.rot, 1e-9)
        assertEquals(0.0, M.pose("swL", 0.55)!!.rot, 1e-9)
        // a delay shifts the clock; before a positive one runs out, the part stands still
        assertEquals(M.pose("spin", 1.4)!!.rot, M.pose("spin", 0.7, delay = -0.7)!!.rot, 1e-9)
        assertEquals(0.0, M.pose("spin", 0.2, delay = 1.0)!!.rot)
        // a property one keyframe leaves out: rise's opacity peaks at 30% while its shift runs the whole way
        assertEquals(1.0, M.pose("rise", 0.78)!!.opacity, 1e-9)
        assertEquals(0.1, M.pose("blink", 3.8 * 0.92)!!.sy, 1e-9)
        assertEquals(-5.8, M.pose("fall", 0.0)!!.dash, 1e-9)   // reverse
        assertNull(M.pose("", 1.0))
        // the origin turns about the box: a turn of the sway about its foot leaves the foot where it was
        val A = M.pose("sway", 1.0)!!.affine(box = LinesPath.Box(0.0, 0.0, 10.0, 20.0))
        val foot = A.apply(5.0, 20.0)
        assertEquals(5.0, foot[0], 1e-9); assertEquals(20.0, foot[1], 1e-9)
    }
}
