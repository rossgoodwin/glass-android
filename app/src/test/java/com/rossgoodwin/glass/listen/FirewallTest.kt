package com.rossgoodwin.glass.listen

import com.rossgoodwin.glass.sky.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/*
 * The firewall: nothing heard moves a body, its size or an instrument's reading. The sound's side of the glass (this
 * package and core's listen package) knows the glass only through a Stage, and the build fails here if that changes:
 *
 *   - the door has exactly the openings listed below (a new one needs the author's word, then its name here);
 *   - no file on the sound's side names anything of the glass's, in code (comments and quoted words aside);
 *   - of the glass's own package, only Stage and Extra are ever imported, and only by the visualizer;
 *   - the glass's side names nothing of the sound's.
 */
class FirewallTest {
    private val opened = setOf("sphereR", "windows", "windowX", "windowY", "leanX", "leanY", "leanMax", "heading", "calm",
        "refresh", "screenW", "screenH", "density", "labelsUp", "rune")

    /** What the sound's side may never name: the scene and everything it draws or reads. */
    private val glassSide = listOf("Scene", "Picture", "Sky", "Zodiac", "Houses", "Galaxy", "GalaxyDots", "Readings", "Instruments",
        "Clock", "Labels", "Glass", "GlassView", "You", "Cal", "Camera", "Lens", "Buttons", "Motion", "Door", "scene", "sky", "zodiac",
        "instruments", "readings")

    /** Everything of the app's own a file on the sound's side may import. */
    private val mayImport = setOf(
        "com.rossgoodwin.glass.sky.Stage", "com.rossgoodwin.glass.sky.Extra",          // the door, and what it is a door for
        "com.rossgoodwin.glass.Book", "com.rossgoodwin.glass.R", "com.rossgoodwin.glass.ui.GlassCard",
        "com.rossgoodwin.glass.core.tuning.Tuning",                                    // the Beta's figures: plain numbers by key
    )

    /** The code alone: comments and the insides of strings taken out, by hand (a pattern overflows on the long tables). */
    private fun code(text: String): String {
        val o = StringBuilder(); var i = 0; val n = text.length
        while (i < n) {
            val c = text[i]
            if (c == '/' && i + 1 < n && text[i + 1] == '*') { val e = text.indexOf("*/", i + 2); i = if (e < 0) n else e + 2; o.append(' ') }
            else if (c == '/' && i + 1 < n && text[i + 1] == '/') { val e = text.indexOf('\n', i); i = if (e < 0) n else e }
            else if (c == '"') { i++; while (i < n && text[i] != '"') { if (text[i] == '\\') i++; i++ }; i++; o.append("\"\"") }
            else { o.append(c); i++ }
        }
        return o.toString()
    }

    private fun files(): List<File> {
        val roots = listOf("src/main/java/com/rossgoodwin/glass/listen", "../core/src/main/kotlin/com/rossgoodwin/glass/core/listen").map { File(it) }
        for (r in roots) assertTrue("run from the app module: ${r.path}", r.isDirectory)
        return roots.flatMap { r -> r.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    @Test fun theDoorOpensOnlyWhereTheAuthorSaid() {
        assertEquals(opened, Stage::class.java.declaredMethods.map { it.name }.filter { !it.contains('$') }.toSet())
        // and everything that comes through is a plain number or a yes or no
        for (m in Stage::class.java.declaredMethods) {
            assertTrue("${m.name} gives back ${m.returnType}", m.returnType.isPrimitive)
            for (p in m.parameterTypes) assertTrue("${m.name} takes $p", p.isPrimitive)
        }
    }

    @Test fun theSoundsSideNamesNothingOfTheGlass() {
        val all = files()
        assertTrue("Ear, Listen, ListenCard, Songs, Visualizer, and core's Hear, Hyper, ListenRules, Songs: ${all.map { it.name }}", all.size >= 9)
        for (f in all) {
            val lines = code(f.readText()).lines()
            for (l in lines.filter { it.trim().startsWith("import com.rossgoodwin.glass.") }) {
                val what = l.trim().removePrefix("import ").trim()
                assertTrue("${f.name} imports $what", what in mayImport || what.startsWith("com.rossgoodwin.glass.core.listen."))
                if (what.startsWith("com.rossgoodwin.glass.sky.")) assertEquals("only the visualizer is handed the door", "Visualizer.kt", f.name)
            }
            val body = lines.filter { val t = it.trim(); !t.startsWith("import ") && !t.startsWith("package ") }.joinToString("\n")
            for (n in glassSide) assertTrue("${f.name} names $n: the sound's side knows the glass only through a Stage",
                !Regex("\\b" + n + "\\b").containsMatchIn(body))
            assertTrue("${f.name} reaches into the glass's package", !body.contains("glass.sky."))
        }
    }

    /** The visualizer asks the stage for plain figures and hands back only the rune's dance: nothing else of it is
     *  ever named. */
    @Test fun theVisualizerUsesOnlyTheDoor() {
        val body = code(File("src/main/java/com/rossgoodwin/glass/listen/Visualizer.kt").readText())
        val used = Regex("\\bstage\\.(\\w+)").findAll(body).map { it.groupValues[1] }.toSet()
        assertTrue("what it asks of the stage: $used", used.isNotEmpty() && opened.containsAll(used))
        assertTrue("the rune's dance goes through the door", "rune" in used)
        val konst = Regex("\\bStage\\.(\\w+)").findAll(body).map { it.groupValues[1] }.toSet()
        assertEquals("a window's radius, and nothing else of the companion", setOf("WINDOW_R"), konst)
    }

    @Test fun theGlassNamesNothingOfTheSounds() {
        val sky = File("src/main/java/com/rossgoodwin/glass/sky")
        assertTrue(sky.isDirectory)
        for (f in sky.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            val body = code(f.readText())
            for (n in listOf("glass.listen", "core.listen", "Visualizer", "Hyper", "Hear", "SongPlayer", "ListenRules"))
                assertTrue("${f.name} names $n: the glass draws an Extra and knows nothing of what it is", !body.contains(n))
        }
    }
}
