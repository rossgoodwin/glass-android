package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.core.runes.RuneKeyboard
import com.rossgoodwin.glass.core.runes.RuneKeysSettings
import com.rossgoodwin.glass.core.runes.RuneSelf
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

// The flight's door, on its own rules: a rune off the rune engine, never the user's and never Lines'.
// From TransitDoorTests.swift.
class TransitDoorTest {
    @Test fun itsFirstFormIsItsOwn() {
        assertNotEquals(Door.Lines.seed, Door.seed)
        for (tier in GoatTier.entries) {
            val firsts = (0 until 5).map { Door.first(it, tier) }
            assertEquals(5, firsts.map { it.code }.toSet().size)
            assertTrue(firsts.all { it.strokes.isNotEmpty() && it.grid == Door.Start.settings(tier).grid })
            assertNotEquals(Door.Lines.first(0, tier).code, firsts[0].code, "not Lines' first form")
        }
    }

    /**
     * Thirty-six users, six of each tier, forty keeps each, and the keyboards on other grids that once trapped
     * Lines' door: after every keep the three runes all differ, and the door stays on its first form's grid.
     *
     * This module's keyboard keeps no tier: its user's rune starts from the engine's one base rune, where the Swift's
     * starts from the tier's. So the keyboards here draw their sheets with the tier's settings, as the Swift's do,
     * and the user's rune is this module's own.
     */
    @Test fun neverTheUsersNeverLines() {
        var keeps = 0; var stepped = 0
        fun walk(kb0: RuneKeyboard, tier: GoatTier, n: Int) {
            val kb = kb0.copy()
            for (i in 0 until n) {
                val r = kb.sheet(12).firstOrNull { it.tidied().code !in kb.kept.codes } ?: break
                kb.keep(r); kb.shuffle(); keeps += 1
                val door = Door.rune(kb, tier); val lines = Door.Lines.rune(kb, tier)
                assertNotEquals(kb.user.code, door.code)
                assertNotEquals(lines.code, door.code)
                assertEquals(Door.Start.settings(tier).grid, door.grid)
                if (Door.candidate(kb.kept.entries, kb.user, tier) > 0) stepped += 1
            }
        }
        for (tier in GoatTier.entries) {
            val home = RuneKeysSettings(builder = RuneKeysSettings.Builder(Door.Start.settings(tier)))
            for (s in 0 until 6) {
                val seed = (77 + 13 * s + 1000 * tier.ordinal).toLong()
                val kb = RuneKeyboard(settings = home, kept = RuneKept(), seed = seed, roll = seed)
                assertNotEquals(kb.user.code, Door.rune(kb, tier).code)
                assertNotEquals(Door.Lines.rune(kb, tier).code, Door.rune(kb, tier).code)
                walk(kb, tier, 40)
            }
            val grid = Door.Start.settings(tier).grid
            for (g in listOf(RuneGrid.A, RuneGrid.B, RuneGrid.C)) {
                if (g == grid) continue
                val seed = (500 + 1000 * tier.ordinal).toLong()
                val b = RuneKeysSettings.Builder(Door.Start.settings(tier)).copy(grid = g)
                walk(RuneKeyboard(settings = RuneKeysSettings(builder = b), kept = RuneKept(), seed = seed, roll = seed), tier, 30)
            }
        }
        println("The flight's door: $keeps keeps, stepped to another candidate on $stepped")
    }

    @Test fun itComesUpAtAnOpenAfterLines() {
        assertFalse(Opening.comesUp(linesMetWhenOpened = false, met = false), "not before Lines, nor in its sitting")
        assertTrue(Opening.comesUp(linesMetWhenOpened = true, met = false))
        assertFalse(Opening.comesUp(linesMetWhenOpened = true, met = true), "once")
    }

    /**
     * The same doors the Swift makes: answers written by the Swift itself (twin_door.json) for both seeds, each tier's
     * first five forms of each door, and the door, Lines' door and the candidate stood on for users of every tier
     * with runes kept on each grid.
     */
    @Test fun theSwiftsDoors() {
        val twin = JSONObject(TransitDoorTest::class.java.getResourceAsStream("/transit/twin_door.json")!!.use { String(it.readBytes(), Charsets.UTF_8) })
        assertEquals(twin.getLong("seed"), Door.seed)
        assertEquals(twin.getLong("linesSeed"), Door.Lines.seed)
        val tiers = twin.getJSONArray("tiers")
        var asked = 0
        for (ti in 0 until tiers.length()) {
            val t = tiers.getJSONObject(ti); val tier = GoatTier.entries[t.getInt("tier")]
            assertEquals((0 until 5).map { t.getJSONArray("first").getString(it) }, (0 until 5).map { Door.first(it, tier).code }, "$tier")
            assertEquals((0 until 5).map { t.getJSONArray("linesFirst").getString(it) }, (0 until 5).map { Door.Lines.first(it, tier).code }, "$tier")
            val walks = t.getJSONArray("walks")
            for (wi in 0 until walks.length()) {
                val w = walks.getJSONObject(wi); val seed = w.getLong("seed")
                val sheet = (0 until w.getJSONArray("sheet").length()).map { Rune.decode(w.getJSONArray("sheet").getString(it))!! }
                val at = w.getJSONArray("at")
                for (k in 0 until at.length()) {
                    val parts = at.getString(k).split(" ")
                    val entries = sheet.take(parts[0].toInt()).map { RuneSelf.Entry(it, 2.0, "runes") }
                    val user = RuneSelf.make(entries, seed, Door.Start.rune(tier, seed))
                    val what = "$tier seed $seed grid ${w.getString("grid")} kept ${parts[0]}"
                    assertEquals(parts[1], user.code, what)
                    assertEquals(parts[2], Door.rune(entries, user, tier).code, what)
                    assertEquals(parts[3], Door.Lines.rune(entries, user, tier).code, what)
                    assertEquals(parts[4].toInt(), Door.candidate(entries, user, tier), what)
                    asked += 1
                }
            }
        }
        assertEquals(6 * 4 * 3 * 8, asked)
    }
}
