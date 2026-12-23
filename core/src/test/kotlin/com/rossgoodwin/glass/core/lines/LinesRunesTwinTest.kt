package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSettings
import com.rossgoodwin.glass.core.runes.drawing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// A read-only check: Lines' own 746 rune cases (twins/lines/runes.json) run through the rune engine the app already
// has (core/runes), unchanged. The count is the answer, and the test pins it so a change to the engine that moves it
// is seen.
class LinesRunesTwinTest {
    private val T = LinesTwin

    companion object {
        /** The page's seed >>> 0: the low 32 bits. */
        fun seed(v: LJ?): Long = v!!.double!!.toLong() and 0xffffffffL

        /**
         * The settings as the page's twin gave them. RuneSettings can only hold a grid it knows; for any other the
         * page draws on "a", so the caller does the same here.
         */
        fun settings(s0: LJ?): RuneSettings {
            val s = s0!!; val T = LinesTwin
            val g = T.str(s["grid"])
            return RuneSettings(min = T.i(s["min"]), max = T.i(s["max"]), grid = (if (g.length == 1) RuneGrid.of(g[0]) else null) ?: RuneGrid.A,
                                angles = RuneAngles.of(T.str(s["angles"]))!!, joined = s["joined"]!!.bool!!,
                                curves = T.d(s["curves"]), rings = s["rings"]!!.bool!!, dots = s["dots"]!!.bool!!, mirror = s["mirror"]!!.bool!!)
        }

        fun rune(code: LJ?): Rune? = Rune.decode(LinesTwin.str(code))

        val OPS: Map<String, (LJ) -> LJ> = run {
            val T = LinesTwin
            mapOf<String, (LJ) -> LJ>(
                "runes.rng" to { a ->
                    val r = RuneRandom(seed(a["seed"]))
                    T.arr((0 until T.i(a["n"])).map { T.n(r.next()) })
                },
                "runes.generate" to { a ->
                    val r = RuneRandom(seed(a["seed"]))
                    val g = Rune.generate(settings(a["set"]), r)
                    T.obj("code" to T.s(g.code), "g" to T.s(g.grid.raw.toString()),
                          "s" to T.arr(g.strokes.map { T.arr(listOf(T.n(it.from), T.n(it.to), T.n(it.bend))) }),
                          "r" to T.n(g.ring), "d" to T.n(g.dot))
                },
                "runes.mutate" to { a ->
                    // the parent made again from its own seed, as the page's twin made it
                    val set = settings(a["set"])
                    val parent = Rune.generate(set, RuneRandom(seed(a["gseed"])))
                    if (parent.code != a["parent"]?.string) T.s("parent came out ${parent.code}")
                    else T.s(Rune.mutate(parent, set, RuneRandom(seed(a["seed"]))).code)
                },
                "runes.sheet" to { a ->
                    T.strs(Rune.sheet(settings(a["set"]), seed(a["seed"]), T.i(a["count"]), T.strList(a["avoid"]).toSet()).map { it.code })
                },
                "runes.breed" to { a ->
                    val kept = T.strList(a["kept"]).mapNotNull { Rune.decode(it) }
                    T.strs(Rune.breed(kept, settings(a["set"]), seed(a["seed"]), T.i(a["count"])).map { it.code })
                },
                "runes.decode" to { a -> rune(a["code"])?.let { T.s(it.code) } ?: LinesJSON.Null },
                "runes.traits" to { a ->
                    val t = rune(a["code"])?.traits
                    if (t == null) LinesJSON.Null
                    else T.obj("lines" to T.n(t.lines), "diagonal" to T.b(t.diagonal), "curve" to T.b(t.curve),
                               "joined" to T.b(t.joined), "ring" to T.b(t.ring), "dot" to T.b(t.dot))
                },
                "runes.tally" to { a ->
                    val t = Rune.tally(T.strList(a["codes"]).mapNotNull { Rune.decode(it) })
                    T.obj("n" to T.n(t.n), "lines" to T.n(t.lines), "diagonal" to T.n(t.diagonal), "joined" to T.n(t.joined),
                          "ring" to T.n(t.ring), "dot" to T.n(t.dot), "curve" to T.n(t.curve))
                },
                "runes.draw" to { a ->
                    val g = rune(a["code"]); val ends = RuneEnds.of(T.str(a["ends"]))
                    if (g == null || ends == null) LinesJSON.Null
                    else T.s(g.drawing(weight = T.d(a["weight"]), ox = T.d(a["ox"]), oy = T.d(a["oy"]), ends = ends).svg)
                },
            )
        }

        /** What the app's engine gives today on Lines' cases: all of them, as on iOS. */
        const val matchesToday = 746
        const val unknownGrid = 10
    }

    @Test fun someCasesAskForAGridGlassDoesNotName() {
        val cases = LinesTwin.load("runes.json")["cases"]!!.array!!
        assertEquals(unknownGrid, cases.count { it["in"]?.get("set")?.get("grid")?.string == "z" })
    }

    @Test fun linesRunesAgainstGlasssEngine() {
        val r = LinesTwin.run("runes.json", OPS)
        assertTrue(r.missing.isEmpty(), "${r.missing}")
        assertEquals(746, r.n)
        assertEquals(matchesToday, r.n - r.bad, r.faults.take(25).joinToString("\n  "))
    }
}
