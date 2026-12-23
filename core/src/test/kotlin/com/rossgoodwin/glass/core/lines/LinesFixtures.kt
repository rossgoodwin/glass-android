package com.rossgoodwin.glass.core.lines

import org.junit.jupiter.api.Assumptions

/**
 * The page's recorded answers for Lines, from the test resources (twins/lines/).
 *
 * Some of them carry the story's own words, and the story is kept outside this repository: those (THEIRS) are on the
 * test classpath only where the author's files have been copied into the checkout's private/ folder. A test that asks
 * for one that isn't there is skipped, not failed, and says which file it wanted.
 */
internal object LinesFixtures {
    /** The files that come with the story: the story, the word rules, and the twins that quote its passages. */
    val THEIRS = setOf("story.json", "words.json", "icons.json", "print.json", "road.json", "walk.json")

    fun has(name: String): Boolean = LinesFixtures::class.java.getResource("/twins/lines/$name") != null

    fun bytes(name: String): ByteArray {
        val s = LinesFixtures::class.java.getResourceAsStream("/twins/lines/$name")
        if (s == null && name in THEIRS) Assumptions.abort<Unit>("skipped: twins/lines/$name is one of the author's files, kept outside this repository (private/test-resources is absent here)")
        return (s ?: error("no fixture twins/lines/$name")).use { it.readBytes() }
    }
    fun text(name: String): String = String(bytes(name), Charsets.UTF_8)
    fun json(name: String): LinesJSON = LinesJSON.parse(text(name))

    private val read: Unit by lazy { LinesIcons.words(text("words.json")) }
    /** The word rules read into LinesIcons, for a test that picks pictures from words; skipped where they're absent. */
    fun words() { if (!has("words.json")) bytes("words.json"); read }
}
