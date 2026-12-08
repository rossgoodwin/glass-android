package com.rossgoodwin.glass.core.runes

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A twin file from the test resources. */
internal fun twin(name: String): JSONObject =
    JSONObject(RuneTwinTest::class.java.getResource("/twins/$name.json")!!.readText())

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
internal fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
internal fun rune(code: String): Rune = Rune.decode(code)!!

// Replays the page's rune engine's answers (twins/runes.json) through the Kotlin copy. Everything must match exactly,
// except the sampled polylines, whose sines and cosines may differ from the page's in the last bit.
class RuneTwinTest {
    private val twins = twin("runes")
    private fun cases(name: String) = twins.getJSONArray(name).objects()

    private fun settings(d: JSONObject) = RuneSettings(
        d.getInt("min"), d.getInt("max"), RuneGrid.of(d.getString("grid")[0])!!, RuneAngles.of(d.getString("angles"))!!,
        d.getBoolean("joined"), d.getDouble("curves"), d.getBoolean("rings"), d.getBoolean("dots"), d.getBoolean("mirror"))

    @Test fun theAnswersAreThere() {
        assertFalse(twins.getString("source").isEmpty())
        for (name in listOf("rng", "generate", "mutate", "sheet", "breed", "decode", "traits", "tally", "draw", "base", "self", "gather", "lines"))
            assertFalse(cases(name).isEmpty(), name)
    }

    @Test fun random() {
        for (c in cases("rng")) {
            val r = RuneRandom(c.getLong("seed"))
            val v = c.getJSONArray("values")
            for (i in 0 until v.length()) assertEquals((v.getDouble(i) * 4294967296.0).roundToLong(), (r.next() * 4294967296.0).toLong())
        }
    }

    @Test fun generate() {
        for (c in cases("generate")) {
            val set = settings(c.getJSONObject("set")); val r = RuneRandom(c.getLong("seed"))
            for (code in c.getJSONArray("codes").strings()) assertEquals(code, Rune.generate(set, r).code, c.toString())
        }
    }

    @Test fun mutate() {
        for (c in cases("mutate")) {
            val set = settings(c.getJSONObject("set")); val r = RuneRandom(c.getLong("seed"))
            var p = rune(c.getString("parent"))
            for (code in c.getJSONArray("codes").strings()) { p = Rune.mutate(p, set, r); assertEquals(code, p.code, c.toString()) }
        }
    }

    @Test fun sheet() {
        for (c in cases("sheet")) {
            val got = Rune.sheet(settings(c.getJSONObject("set")), c.getLong("seed"), c.getInt("count"), c.getJSONArray("avoid").strings().toSet())
            assertEquals(c.getJSONArray("codes").strings(), got.map { it.code })
        }
    }

    @Test fun breed() {
        for (c in cases("breed")) {
            val kept = c.getJSONArray("kept").strings().map { rune(it) }
            val got = Rune.breed(kept, settings(c.getJSONObject("set")), c.getLong("seed"), c.getInt("count"))
            assertEquals(c.getJSONArray("codes").strings(), got.map { it.code })
        }
    }

    @Test fun decode() {
        for (c in cases("decode")) {
            val want = if (c.isNull("out")) null else c.getString("out")
            assertEquals(want, Rune.decode(c.getString("code"))?.code, c.getString("code"))
        }
    }

    @Test fun traitsAndTally() {
        for (c in cases("traits")) {
            val t = rune(c.getString("code")).traits; val w = c.getJSONObject("traits")
            assertEquals(RuneTraits(w.getInt("lines"), w.getBoolean("diagonal"), w.getBoolean("curve"), w.getBoolean("joined"), w.getBoolean("ring"), w.getBoolean("dot")), t)
        }
        for (c in cases("tally")) {
            val t = Rune.tally(c.getJSONArray("codes").strings().map { rune(it) }); val w = c.getJSONObject("tally")
            assertEquals(RuneTally(w.getInt("n"), w.getInt("lines"), w.getInt("diagonal"), w.getInt("joined"), w.getInt("ring"), w.getInt("dot"), w.getInt("curve")), t)
        }
    }

    @Test fun draw() {
        for (c in cases("draw")) {
            val weight = if (c.isNull("weight")) 6.0 else c.getDouble("weight")
            val ox = if (c.isNull("ox")) 0.0 else c.getDouble("ox"); val oy = if (c.isNull("oy")) 0.0 else c.getDouble("oy")
            val ends = if (c.isNull("ends")) RuneEnds.SQUARE else RuneEnds.of(c.getString("ends"))!!
            assertEquals(c.getString("svg"), rune(c.getString("code")).drawing(weight, ox, oy, ends).svg, "${c.getString("code")} $ends")
        }
    }

    @Test fun base() {
        for (c in cases("base")) assertEquals(c.getString("code"), RuneSelf.base(c.getLong("seed")).code)
    }

    @Test fun self() {
        for (c in cases("self")) {
            val list = c.getJSONArray("list").objects().map { RuneSelf.Entry(rune(it.getString("code")), it.getDouble("w")) }
            assertEquals(c.getString("code"), RuneSelf.make(list, c.getLong("seed")).code, c.toString())
        }
    }

    @Test fun gather() {
        for (c in cases("gather")) {
            val sources = c.getJSONArray("sources").objects().map { RuneSelf.Source(it.getString("label"), it.getDouble("w"), it.getJSONArray("codes").strings()) }
            val got = RuneSelf.gather(sources); val want = c.getJSONArray("out").objects()
            assertEquals(want.map { it.getString("code") }, got.map { it.rune.code })
            assertEquals(want.map { it.getDouble("w") }, got.map { it.weight })
            assertEquals(want.map { it.getString("from") }, got.map { it.from })
        }
    }

    @Test fun lines() {
        for (c in cases("lines")) {
            val got = RuneSelf.lines(rune(c.getString("code"))); val want = c.getJSONArray("lines")
            assertEquals(want.length(), got.size)
            for (i in got.indices) {
                val w = want.getJSONArray(i)
                assertEquals(w.length(), got[i].size)
                for (j in got[i].indices) {
                    assertTrue(abs(got[i][j].x - w.getJSONArray(j).getDouble(0)) < 1e-9)
                    assertTrue(abs(got[i][j].y - w.getJSONArray(j).getDouble(1)) < 1e-9)
                }
            }
        }
    }

    // ---------------------------------------------------------------- the engine's own

    @Test fun codesRoundTrip() {
        val r = RuneRandom(9)
        for (grid in RuneGrid.entries) {
            val set = RuneSettings(min = 1, max = 6, grid = grid, curves = 0.5, rings = true, dots = true, mirror = false)
            repeat(200) {
                val g = Rune.generate(set, r)
                if (g.strokes.isNotEmpty()) assertEquals(g, Rune.decode(g.code))
            }
        }
    }

    @Test fun noRunesYetStandsAsTheBase() {
        for (s in listOf(0L, 1L, 77L, 0xffffffffL)) assertEquals(RuneSelf.base(s), RuneSelf.make(emptyList(), s))
    }

    @Test fun drawingDefaultsToWeightSix() {
        val g = rune("a041152Rz")
        assertEquals(g.drawing(), g.drawing(weight = 0.0))
    }
}
