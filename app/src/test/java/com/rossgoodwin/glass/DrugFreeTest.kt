package com.rossgoodwin.glass

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/*
 * The app's first rule, held by the build: nothing a user could read, and nothing in the source, names a drug, a dose
 * or a trip, or points anywhere that does. It reads every file under both modules' main sources, resources and assets.
 * A word that collides innocently goes on ALLOW with the line it lives in, by the author's word.
 */
class DrugFreeTest {
    private val words = listOf(
        "drug", "dose", "dosing", "dosage", "microdos", "psychedelic", "psilocybin", "mescaline", "ketamine", "cannabis",
        "\\blsd\\b", "\\bdmt\\b", "\\bmdma\\b", "\\bthc\\b", "trip sitter", "tripping", "substance",
    )
    private val allow = listOf<String>()

    @Test fun nothingNamesADrug() {
        val re = Regex(words.joinToString("|"), RegexOption.IGNORE_CASE)
        // ../private/assets: the author's own files, where a checkout has them. They ship in a build made with them.
        val roots = listOf("src/main", "src/tuning", "src/release", "../core/src/main", "../private/assets").map { File(it) }.filter { it.exists() }
        assertTrue("run from the app module", roots.size >= 2)
        val hits = ArrayList<String>()
        for (r in roots) r.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml", "json", "txt", "md", "html", "js") }.forEach { f ->
            f.readLines().forEachIndexed { i, l -> if (re.containsMatchIn(l) && allow.none { l.contains(it) }) hits.add("${f.path}:${i + 1}: ${l.trim().take(120)}") }
        }
        assertTrue("these lines break the drug-free rule:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
