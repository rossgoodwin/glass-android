package com.rossgoodwin.glass.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * No battery weight. The compass rules the glass: the balls' weight never follows the battery, as on iOS.
 *
 * sky/Glass.kt still carries the old rule's arithmetic (level, heavy, weight). This test holds it shut:
 *   - nothing under app/src/main outside sky/Glass.kt reads the battery or sets a glass's level
 *   - a glass starts with no level, and with no level the weight is lead (1.0) and stays lead however long it runs
 *   - a glass with no level moves exactly as one held at lead
 * The last part holds the arithmetic that is still there, with a level given by hand, so it can't change unseen
 * while it stays in the file: lead at full, the heavier ball the same motion played slower, a new level gliding in.
 */
class NoBatteryWeightTest {
    private val main = File("src/main")
    private val glassKt = File(main, "java/com/rossgoodwin/glass/sky/Glass.kt")

    @Test fun nothingReadsTheBattery() {
        assertTrue("run from the app module", main.isDirectory && glassKt.isFile)
        val battery = Regex("BatteryManager|ACTION_BATTERY_CHANGED|BATTERY_STATS|EXTRA_LEVEL|BATTERY_PROPERTY")
        val sets = Regex("\\.level\\s*=(?!=)")   // glass.level = ..., scene.glass.level = ...
        // the wallpaper may read the battery for one thing only: to stop drawing when it is low (it sets no level)
        val rests = { f: File -> f.path.contains("/wallpaper/") }
        val hits = ArrayList<String>()
        main.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml") && it.canonicalFile != glassKt.canonicalFile }.forEach { f ->
            f.readLines().forEachIndexed { i, l -> if ((battery.containsMatchIn(l) && !rests(f)) || (f.extension != "xml" && sets.containsMatchIn(l))) hits.add("${f.path}:${i + 1}: ${l.trim().take(120)}") }
        }
        assertTrue("the balls' weight never follows the battery; these lines read it or set a level:\n" + hits.joinToString("\n"), hits.isEmpty())
        // and Glass.kt itself never reaches for the battery: its level is a plain field nothing fills
        assertTrue("Glass.kt reads no battery", !battery.containsMatchIn(glassKt.readText()))
    }

    @Test fun noLevelIsLead() {
        assertEquals("no reading: lead", 1.0, Glass.weight(null), 0.0)
        val g = Glass()
        assertNull("a glass starts with no level", g.level); assertEquals(1.0, g.heavy, 0.0)
        g.tilt(0.0); g.settle(); g.tilt(90.0)
        repeat(60 * 600) { g.step(1.0 / 60); assertEquals("lead on every frame", 1.0, g.heavy, 0.0) }   // ten minutes
        assertEquals("and the ball is where the angle put it", sin(Math.PI / 2), g.big.ty, 1e-6)
    }

    /** A step from flat to upright on the large ball: [the most it passes its resting place, seconds to 90%]. */
    private fun stepAt(level: Double?): DoubleArray {
        val g = Glass(); g.level = level; g.heavy = Glass.weight(level)
        g.tilt(0.0); g.settle(); g.tilt(90.0)
        val dt = 1.0 / 600; var t = 0.0; var most = 0.0; var t90 = -1.0
        repeat(6000) {
            g.step(dt); t += dt
            val y = g.big.ty; most = maxOf(most, y)
            if (t90 < 0 && y >= 0.9) t90 = t
        }
        return doubleArrayOf(most - 1.0, t90)
    }

    @Test fun noLevelMovesAsLead() {
        val none = stepAt(null); val lead = stepAt(1.0)
        assertTrue("it passes its resting place a little", none[0] > 0.01 && none[0] < 0.04)
        assertEquals("the same overshoot", lead[0], none[0], 1e-12)
        assertEquals("in the same time", lead[1], none[1], 1e-9)
    }

    // ---------------------------------------------------------------- the arithmetic still in Glass.kt, level by hand
    @Test fun weights() {
        assertEquals("full: lead", 1.0, Glass.weight(1.0), 1e-12)
        assertEquals("empty: osmium", 22.59 / 11.34, Glass.weight(0.0), 1e-12)
        assertEquals("half: the geometric middle", sqrt(22.59 / 11.34), Glass.weight(0.5), 1e-12)
        assertEquals("over a hundred percent stays lead", 1.0, Glass.weight(1.4), 1e-12)
    }

    @Test fun sameShapeSlower() {
        val full = stepAt(1.0); val empty = stepAt(0.0)
        assertTrue("it passes its resting place a little", full[0] > 0.01 && full[0] < 0.04)
        assertEquals("the same overshoot at empty", full[0], empty[0], 2e-3)
        assertEquals("1.41 times as slow at empty", sqrt(22.59 / 11.34), empty[1] / full[1], 0.02)
    }

    @Test fun glides() {
        val g = Glass(); g.level = 1.0; g.heavy = 1.0; g.tilt(0.0); g.settle()
        g.level = 0.0
        g.step(1.0 / 60)
        assertTrue("one frame barely moves it", g.heavy < 1.001)
        repeat(60 * 120) { g.step(1.0 / 60) }
        val mid = g.heavy
        assertTrue("two minutes in, part way", mid > 1.5 && mid < Glass.weight(0.0))
        repeat(60 * 1200) { g.step(1.0 / 60) }
        assertEquals("twenty minutes on, osmium", Glass.weight(0.0), g.heavy, 1e-3)
    }
}
