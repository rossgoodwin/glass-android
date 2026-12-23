package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.core.runes.RuneKeyboard
import com.rossgoodwin.glass.core.runes.RuneKeysSettings
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSelf
import com.rossgoodwin.glass.core.runes.RuneSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Lines' door and when Lines opens, tested on their own rules: no page stands behind them.
//
// The iOS tests run over the six settings its starting rune is drawn with; they are listed here (TIERS) so the door's
// own rules are held over the same six, and the Android keyboard's own start (RuneSelf.baseSettings) beside them.
class LinesDoorTest {
    private val Door = LinesDoor
    private val base = RuneSelf.baseSettings

    private val TIERS = listOf(
        RuneSettings(1, 2, RuneGrid.A, RuneAngles.FORTY_FIVE, true, 0.0, false, false),
        RuneSettings(2, 3, RuneGrid.A, RuneAngles.FORTY_FIVE, true, 0.0, true, false),
        RuneSettings(2, 3, RuneGrid.B, RuneAngles.ANY, true, 0.2, true, false),
        RuneSettings(3, 4, RuneGrid.B, RuneAngles.ANY, true, 0.3, true, true),
        RuneSettings(3, 5, RuneGrid.C, RuneAngles.ANY, true, 0.35, true, true),
        RuneSettings(4, 5, RuneGrid.C, RuneAngles.ANY, true, 0.4, true, true),
    )

    private fun marks(r: Rune): Set<String> =
        (r.strokes.map { "${it.from}.${it.to}.${it.bend}" } + (if (r.ring >= 0) listOf("r${r.ring}") else emptyList()) +
            (if (r.dot >= 0) listOf("d${r.dot}") else emptyList())).toSet()

    /** The next rune on the sheet not yet kept, kept; false when the sheet has none. */
    private fun keepOne(kb: RuneKeyboard): Boolean {
        val r = kb.sheet(12).firstOrNull { it.tidied().code !in kb.kept.codes } ?: return false
        kb.keep(r); kb.shuffle()
        return true
    }

    @Test fun itsFirstFormIsLinesOwn() {
        assertEquals(0x8a1a00dcL, Door.seed)   // FNV-1a of "Lines": a constant, never a roll
        for (set in TIERS + base) {
            assertEquals(Door.drawn(set, Door.seed), Door.first(0, set))
            val firsts = (0 until 5).map { Door.first(it, set) }
            assertEquals(5, firsts.map { it.code }.toSet().size, "each candidate differs from those before it")
            assertTrue(firsts.all { it.strokes.isNotEmpty() && it.grid == set.grid })
        }
        // with nothing kept it stands at its first form
        val kb = RuneKeyboard(kept = RuneKept(), seed = 7, roll = 1)
        assertEquals(if (kb.user == Door.first(0, base)) Door.first(1, base) else Door.first(0, base), Door.rune(kb))
    }

    @Test fun theKeptRunesNeverOutweighItsFirstForm() {
        val kept = RuneKept.of((0 until 40).map { Rune.generate(TIERS[5], RuneRandom(it.toLong())).code })
        val w = Door.weighed(kept.entries)
        assertEquals(Door.hold, w.sumOf { it.weight }, 1e-12)
        assertEquals(kept.entries.map { it.rune }, w.map { it.rune }, "the same runes, in the same order")
        assertEquals(listOf(1.0), Door.weighed(kept.entries.take(1)).map { it.weight }, "one rune weighs as it is")
    }

    /** A keyboard drawing on another grid than the starting rune's: the kept runes never outweigh the first form, the
     *  door stays on its grid and is never the user's rune. Both other grids, sixty keeps each. */
    @Test fun aKeyboardOnAnotherGridNeverTraps() {
        val home = base.grid
        for (grid in RuneGrid.entries.filter { it != home }) for (tier in TIERS.indices) for (s in 0 until 4) {
            val seed = (500 + 31 * s + 1000 * tier).toLong()
            val b = RuneKeysSettings.Builder(TIERS[tier]).copy(grid = grid)
            val kb = RuneKeyboard(RuneKeysSettings(builder = b), RuneKept(), seed, seed)
            for (n in 0 until 60) {
                if (!keepOne(kb)) break
                var sum = 0.0
                for (e in Door.weighed(kb.kept.entries)) sum += e.weight
                assertTrue(sum <= Door.hold)
                val door = Door.rune(kb)
                assertNotEquals(kb.user.code, door.code, "grid $grid, seed $seed")
                assertEquals(home, door.grid)
            }
        }
    }

    /** Thirty-six users, each keeping forty runes from the keyboard's sheets: after every keep, the door is never the
     *  user's rune, stays on its first form's grid, and keeps most of its first form, while the user's rune travels
     *  much further from its start. */
    @Test fun alwaysDifferentAlwaysNearItsFirstForm() {
        var keeps = 0; var doorMoves = 0; var userMoves = 0; var stepped = 0; var shareSum = 0.0; var userShareSum = 0.0
        for (tier in 0 until 6) for (s in 0 until 6) {
            val seed = (77 + 13 * s + 1000 * tier).toLong()
            val kb = RuneKeyboard(kept = RuneKept(), seed = seed, roll = seed)
            var lastDoor = Door.rune(kb); var lastUser = kb.user
            for (n in 0 until 40) {
                if (!keepOne(kb)) break
                val door = Door.rune(kb); val user = kb.user; val k = Door.candidate(kb.kept.entries, user, base)
                keeps += 1
                assertNotEquals(user.code, door.code)
                if (k > 0) stepped += 1
                val first = Door.first(k, base); val F = marks(first)
                assertEquals(first.grid, door.grid)
                shareSum += marks(door).intersect(F).size.toDouble() / F.size
                val start = marks(kb.starting)
                userShareSum += marks(user).intersect(start).size.toDouble() / start.size
                if (door.code != lastDoor.code) doorMoves += 1
                if (user.code != lastUser.code) userMoves += 1
                lastDoor = door; lastUser = user
            }
        }
        val share = shareSum / keeps; val userShare = userShareSum / keeps
        println("DOOR: $keeps keeps by 36 users; the door changed on $doorMoves, the user's rune on $userMoves; the door kept " +
            "${Math.round(share * 100)}% of its first form's marks on average, the user's rune ${Math.round(userShare * 100)}% of its start's; stepped $stepped times")
        assertTrue(doorMoves > 0, "the kept runes move it")
        assertTrue(share >= 0.95, "share $share")
        assertTrue(userShare < share, "the user's rune travels further than the door")
    }

    @Test fun itStepsWhenItWouldBeTheUsersRune() {
        val kb = RuneKeyboard(kept = RuneKept(), seed = 4, roll = 11)
        for (r in kb.sheet(9)) kb.keep(r)
        val e = kb.kept.entries
        for (set in TIERS + base) {
            val would = Door.grown(e, set, 0)
            // a user whose rune is exactly what the door would be
            assertEquals(1, Door.candidate(e, would, set))
            assertEquals(Door.grown(e, set, 1), Door.rune(e, would, set))
            assertNotEquals(would, Door.rune(e, would, set))
        }
    }

    @Test fun itIsWorkedOutFromTheSameRunesAtTheSameMoment() {
        val kb = RuneKeyboard(kept = RuneKept(), seed = 21, roll = 3)
        for (r in kb.sheet(12)) kb.keep(r)
        val again = RuneKeyboard(kept = RuneKept.of(kb.kept.codes), seed = kb.seed, roll = 99)
        assertEquals(kb.user, again.user)
        assertEquals(Door.rune(kb), Door.rune(again))
    }

    // ---- when Lines opens

    /** Opens one after another: in each, the box as it was read when the open began, then whatever is typed. */
    @Test fun itComesAtTheOpenAfterTheFirstTyping() {
        fun run(typing: List<Int>): Int? {       // runes typed in each open; the open Lines comes up at
            var kept = RuneKept(); var met = false; var came: Int? = null
            var kb = RuneKeyboard(kept = kept, seed = 5, roll = 1)
            for ((open, n) in typing.withIndex()) {
                val atOpen = kept
                if (LinesOpening.comesUp(atOpen, met)) { met = true; came = came ?: open }
                kb = RuneKeyboard(kept = kept, seed = kb.seed, roll = kb.roll + 1)
                var typed = 0
                while (typed < n) { for (r in kb.sheet(12)) if (typed < n && kb.keep(r)) typed += 1; kb.shuffle() }
                kept = kb.kept
                assertEquals(atOpen.box.cells.isNotEmpty(), LinesOpening.comesUp(atOpen, false), "typing in this open changes nothing for it")
            }
            return came
        }
        assertNull(run(listOf(0, 0, 0, 0)), "never typed, never comes")
        assertEquals(3, run(listOf(0, 0, 3, 0, 0)), "typed in the third open (2), comes at the fourth (3)")
        assertEquals(1, run(listOf(1, 0)), "typed in the first, comes at the second")
        assertEquals(2, run(listOf(0, 2, 5, 1)), "only the first typing counts")
        assertNull(run(listOf(0, 4)), "not in the same sitting")
    }

    @Test fun itComesOnceAndATakenBackRuneDoesNotCount() {
        val kb = RuneKeyboard(kept = RuneKept(), seed = 8, roll = 2)
        kb.keep(kb.sheet(12)[0]); kb.takeBack()
        assertFalse(LinesOpening.comesUp(kb.kept, false), "typed and taken back: the box as it was")
        kb.keep(kb.sheet(12)[1])
        assertTrue(LinesOpening.comesUp(kb.kept, false))
        assertFalse(LinesOpening.comesUp(kb.kept, true), "once met, it doesn't come up again")
    }

    /** Nothing else between: from the first rune kept, in that same sitting, until Lines has come up, the other
     *  first-time cards wait. A rune typed and taken back leaves the box as it was, so nothing waits. */
    @Test fun nothingElseBetween() {
        val kb = RuneKeyboard(kept = RuneKept(), seed = 8, roll = 2)
        assertFalse(LinesOpening.holds(kb.kept, false), "nothing typed: nothing waits")
        kb.keep(kb.sheet(12)[0])
        assertTrue(LinesOpening.holds(kb.kept, false), "the first rune kept: the rest of this sitting waits")
        assertFalse(LinesOpening.comesUp(RuneKept(), false), "and Lines itself waits for the next open")
        kb.takeBack()
        assertFalse(LinesOpening.holds(kb.kept, false), "taken back: as if never typed")
        kb.keep(kb.sheet(12)[1])
        assertFalse(LinesOpening.holds(kb.kept, true), "once Lines has come up, nothing waits on it")
    }
}
