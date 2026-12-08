package com.rossgoodwin.glass.sky

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/*
 * Replays the page's rune engine's answers (twins/runes.json, the file Glass for iOS is checked against) through the
 * Kotlin copy (RuneEngine, RuneSelf in You.kt). Everything must match exactly, except the sampled polylines, whose
 * sines and cosines may differ from the original's in the last bit (1e-9, as on iOS).
 *
 * The file also holds answers for parts of the engine this app doesn't carry (mutate, sheet, breed, traits, tally,
 * draw). They stay in the file so it is the same file; nothing here reads them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RuneTwinTest {
    private val twins: JSONObject by lazy { JSONObject(Fixtures.twin("runes.json").readText()) }
    private fun cases(name: String): List<JSONObject> { val a = twins.getJSONArray(name); return (0 until a.length()).map { a.getJSONObject(it) } }
    private fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
    private fun settings(d: JSONObject) = RuneEngine.Set(d.getInt("min"), d.getInt("max"), d.getString("grid")[0], d.getString("angles"),
        d.getBoolean("joined"), d.getDouble("curves"), d.getBoolean("rings"), d.getBoolean("dots"), d.getBoolean("mirror"))
    private fun rune(code: String) = RuneEngine.decode(code)!!

    @Test fun theAnswersAreThere() {
        assertFalse(twins.optString("source").isEmpty())
        for (name in listOf("rng", "generate", "decode", "base", "self", "gather", "lines")) assertTrue(name, cases(name).isNotEmpty())
    }

    @Test fun random() {
        for (c in cases("rng")) {
            val r = RuneEngine.rng(c.getLong("seed")); val vs = c.getJSONArray("values")
            // every value is a whole number over 2^32: compare the whole numbers
            for (i in 0 until vs.length()) assertEquals("seed ${c.getLong("seed")}, value $i", Math.rint(vs.getDouble(i) * 4294967296.0), r() * 4294967296.0, 0.0)
        }
    }

    @Test fun generate() {
        for (c in cases("generate")) {
            val set = settings(c.getJSONObject("set")); val r = RuneEngine.rng(c.getLong("seed"))
            for (code in strings(c.getJSONArray("codes"))) assertEquals("$c", code, RuneEngine.encode(RuneEngine.generate(set, r)))
        }
    }

    @Test fun decode() {
        var good = 0
        for (c in cases("decode")) {
            val want = if (c.isNull("out")) null else c.getString("out")
            assertEquals("'${c.getString("code")}'", want, RuneEngine.decode(c.getString("code"))?.let { RuneEngine.encode(it) })
            if (want != null) good++
        }
        assertTrue("some codes are well formed and some are not", good > 0 && good < cases("decode").size)
    }

    @Test fun base() {
        for (c in cases("base")) assertEquals("seed ${c.getLong("seed")}", c.getString("code"), RuneEngine.encode(RuneSelf.base(c.getLong("seed"))))
    }

    @Test fun self() {
        for (c in cases("self")) {
            val l = c.getJSONArray("list")
            val list = (0 until l.length()).map { val e = l.getJSONObject(it); RuneSelf.Entry(rune(e.getString("code")), e.getInt("w"), "test") }
            assertEquals("$c", c.getString("code"), RuneEngine.encode(RuneSelf.self(list, c.getLong("seed"))))
        }
    }

    /**
     * The file gives gather three plain lists of codes, weighted 2, 1 and 1. Here they go in as the three records
     * the Kotlin gather reads lists of codes from, in the same order and with the same weights: the kept runes (2),
     * the second list of runes (1) and the third, whose codes sit second in each row (1).
     */
    @Test fun gather() {
        val keys = listOf("glass.runes", "glass.pavement", "glass.walk"); val from = listOf("runes", "pavement", "walk")
        for (c in cases("gather")) {
            val src = c.getJSONArray("sources"); val rec = HashMap<String, JSONObject>()
            assertEquals("three lists", 3, src.length())
            for (i in 0 until 3) {
                val s = src.getJSONObject(i); val codes = s.getJSONArray("codes")
                assertEquals("list $i's weight", if (i == 0) 2 else 1, s.getInt("w"))
                rec[keys[i]] = when (i) {
                    0 -> JSONObject().put("kept", codes)
                    1 -> JSONObject().put("runes", codes)
                    else -> JSONObject().put("got", JSONArray().also { g -> for (n in 0 until codes.length()) g.put(JSONArray().put(n).put(codes.get(n))) })
                }
            }
            val labels = (0 until 3).associate { src.getJSONObject(it).getString("label") to from[it] }
            val got = RuneSelf.gather { rec[it] }; val want = c.getJSONArray("out")
            assertEquals("$c: how many", want.length(), got.size)
            for (n in 0 until want.length()) {
                val w = want.getJSONObject(n)
                assertEquals("$c: rune $n", w.getString("code"), RuneEngine.encode(got[n].g))
                assertEquals("$c: rune $n's weight", w.getInt("w"), got[n].w)
                assertEquals("$c: rune $n's list", labels[w.getString("from")], got[n].from)
            }
        }
    }

    @Test fun lines() {
        for (c in cases("lines")) {
            val got = RuneSelf.lines(rune(c.getString("code"))); val want = c.getJSONArray("lines")
            assertEquals(c.getString("code"), want.length(), got.size)
            for (i in 0 until want.length()) {
                val w = want.getJSONArray(i); val g = got[i]
                assertEquals(w.length(), g.size)
                for (k in 0 until w.length()) {
                    assertEquals(w.getJSONArray(k).getDouble(0), g[k][0], 1e-9)
                    assertEquals(w.getJSONArray(k).getDouble(1), g[k][1], 1e-9)
                }
            }
        }
    }
}
