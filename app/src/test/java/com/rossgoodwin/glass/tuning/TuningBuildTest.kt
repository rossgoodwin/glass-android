package com.rossgoodwin.glass.tuning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/*
 * The three builds, held to the Gradle file: the tuning panel is in Debug and Beta and never in Release; Beta is a
 * release build; no key is in the repo. And the panel's code lives only in the folder Release never compiles.
 */
class TuningBuildTest {
    private val gradle = File("build.gradle.kts").readText()

    /** A build type's block, by its opening words. */
    private fun block(opens: String): String {
        val at = gradle.indexOf(opens); assertTrue("no $opens in build.gradle.kts", at >= 0)
        var i = gradle.indexOf('{', at); var depth = 0; val from = i
        while (i < gradle.length) { if (gradle[i] == '{') depth++ else if (gradle[i] == '}') { depth--; if (depth == 0) break }; i++ }
        return gradle.substring(from, i + 1)
    }
    private fun field(block: String, name: String): String =
        Regex("""buildConfigField\("boolean",\s*"$name",\s*"(\w+)"\)""").findAll(block).map { it.groupValues[1] }.toList().also { assertEquals("$name once", 1, it.size) }[0]

    @Test fun thePanelIsInDebugAndBetaAndNeverInRelease() {
        val debug = block("        debug {"); val release = block("        release {"); val beta = block("create(\"beta\")")
        assertEquals("true", field(debug, "TUNING")); assertEquals("true", field(beta, "TUNING")); assertEquals("false", field(release, "TUNING"))
        assertEquals("false", field(debug, "BETA")); assertEquals("true", field(beta, "BETA")); assertEquals("false", field(release, "BETA"))
        assertTrue("Beta is a release build", beta.contains("initWith(getByName(\"release\"))"))
        assertTrue(beta.contains("isDebuggable = false")); assertTrue(release.contains("isDebuggable = false"))
        // the panel's folder goes to Debug and Beta alone
        val sets = block("    sourceSets {")
        assertEquals(setOf("debug", "beta"), Regex("""getByName\("(\w+)"\)\s*\{[^}]*src/tuning/java""").findAll(sets).map { it.groupValues[1] }.toSet())
    }

    @Test fun noKeyIsInTheRepo() {
        val signing = block("    signingConfigs {")
        for (v in Regex("""(\w+)\s*=\s*([^\n]+)""").findAll(signing).filter { it.groupValues[1].contains("Password") || it.groupValues[1] == "keyAlias" })
            assertTrue("${v.groupValues[1]} comes from the environment", v.groupValues[2].trim().startsWith("System.getenv("))
        assertTrue(signing.contains("storeFile = file(keystore)")); assertTrue(gradle.contains("val keystore: String? = System.getenv(\"GLASS_KEYSTORE\")"))
    }

    @Test fun nothingOfThePanelCompilesForRelease() {
        val panel = File("src/tuning/java/com/rossgoodwin/glass/tuning")
        assertTrue("the panel is there in the Beta's sources", File(panel, "TuningPanel.kt").isFile && File(panel, "TuningBook.kt").isFile)
        var read = 0
        for (root in listOf("src/main", "src/release").map { File(it) }) root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml") }.forEach { f ->
            read++
            val text = f.readText()
            for (name in listOf("TuningBook", "TuningPanel", "strings_tuning", "R.string.tuning_"))
                assertFalse("${f.path} leaves $name in a Release build", text.contains(name))
        }
        assertTrue(read > 50)
        val stand = File("src/release/java/com/rossgoodwin/glass/tuning/TuningDoor.kt").readText()
        assertTrue(stand.contains("const val HAS = false"))
        // the two doors answer to the same names
        val real = File(panel, "TuningDoor.kt").readText()
        for (sig in listOf("fun load(c: Context, onChange: (() -> Unit)? = null)", "fun forget(c: Context)", "fun Panel(open: Boolean, onClose: () -> Unit)", "fun Modifier.tuningHold(open: () -> Unit): Modifier"))
            assertTrue(sig, real.contains(sig) && stand.contains(sig))
    }
}
