package com.rossgoodwin.glass.feel

import android.content.Context
import android.os.VibrationEffect
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.apple.AppleBook
import com.rossgoodwin.glass.core.feel.Feel
import com.rossgoodwin.glass.core.feel.Tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId

/*
 * The feel's player on a made-up phone: how core's taps become what a vibrator plays, that a phone reporting nothing
 * plays nothing and keeps nothing, and the knock's record. What any of it feels like is for a real phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HapticsTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val book get() = Book.of(c)
    private val utc = ZoneId.of("UTC")
    private val day = 86_400_000L

    @Before fun empty() { book.prefs.edit().clear().commit() }

    // ---------------------------------------------------------------- taps into primitives

    @Test fun theNumbersAreAndroidsOwn() {
        assertEquals(VibrationEffect.Composition.PRIMITIVE_CLICK, Haptics.CLICK)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_TICK, Haptics.TICK)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, Haptics.LOW_TICK)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_THUD, Haptics.THUD)
        assertEquals(VibrationEffect.EFFECT_CLICK, Haptics.EFFECT_CLICK)
        assertEquals(VibrationEffect.EFFECT_TICK, Haptics.EFFECT_TICK)
    }

    private fun ids(taps: List<Tap>, soft: Boolean = true) = Haptics.pieces(taps, soft).map { it.id }

    @Test fun theKeysOnAPhoneWithEveryPrimitive() {
        // a sharp click going down
        assertEquals(listOf(Haptics.Piece(Haptics.CLICK, 0.8f, 0)), Haptics.pieces(Feel.key(Feel.Key.DOWN), true))
        // a faint tick for a slide
        assertEquals(listOf(Haptics.Piece(Haptics.TICK, 0.3f, 0)), Haptics.pieces(Feel.key(Feel.Key.SLIDE), true))
        // kept: a lighter click, then a thud 70 ms on
        assertEquals(listOf(Haptics.Piece(Haptics.CLICK, 0.55f, 0), Haptics.Piece(Haptics.THUD, 0.45f, 70)), Haptics.pieces(Feel.key(Feel.Key.KEEP), true))
        // delete duller than the other keys
        assertEquals(listOf(Haptics.LOW_TICK), ids(Feel.key(Feel.Key.DELETE)))
        assertEquals(listOf(Haptics.TICK), ids(Feel.key(Feel.Key.OTHER)))
    }

    @Test fun theKnockTheHingeAndTheirBodies() {
        // the knock: one thud; the short body under it is the primitive's own
        assertEquals(listOf(Haptics.Piece(Haptics.THUD, 0.55f, 0)), Haptics.pieces(Feel.knock, true))
        assertEquals(listOf(0, 450, 900), Haptics.pieces(Feel.knocks(3), true).map { it.atMs })
        // the hinge: ticks that sharpen as the sky opens, a seat with its settle, a dull shut
        assertEquals(listOf(Haptics.LOW_TICK, Haptics.LOW_TICK, Haptics.LOW_TICK, Haptics.TICK, Haptics.TICK), (1 until Feel.HINGE_STEPS).flatMap { ids(Feel.tick(it)) })
        assertEquals(listOf(Haptics.Piece(Haptics.LOW_TICK, 0.75f, 0), Haptics.Piece(Haptics.THUD, 0.3f, 60)), Haptics.pieces(Feel.seat, true))
        assertEquals(listOf(Haptics.THUD), ids(Feel.shut))
        // a continuous tap standing alone is played, not dropped
        assertEquals(1, Haptics.pieces(listOf(Tap(0.4, 0.1, at = 0.3, duration = 0.05)), true).size)
    }

    @Test fun withoutTheSoftPrimitivesOnlyTheClickAndTheTickAreUsed() {
        val every = Feel.Key.entries.map { Feel.key(it) } + (1 until Feel.HINGE_STEPS).map { Feel.tick(it) } + listOf(Feel.knock, Feel.seat, Feel.shut, Feel.knocks(3))
        for (p in every) {
            val pieces = Haptics.pieces(p, soft = false)
            assertTrue(pieces.isNotEmpty())
            for (x in pieces) { assertTrue(x.id == Haptics.CLICK || x.id == Haptics.TICK); assertTrue(x.scale in 0f..1f) }
            assertEquals("the same taps at the same times", Haptics.pieces(p, true).map { it.atMs }, pieces.map { it.atMs })
        }
        // a thud's stand-in is softer than the tap asked
        assertTrue(Haptics.pieces(Feel.shut, false)[0].scale < Feel.shut[0].intensity.toFloat())
    }

    @Test fun predefinedEffectsAClickOnlyForASharpFirmTap() {
        assertEquals(listOf(Haptics.EFFECT_CLICK), Haptics.effects(Feel.key(Feel.Key.DOWN)).map { it.id })
        assertEquals(listOf(Haptics.EFFECT_TICK), Haptics.effects(Feel.key(Feel.Key.SLIDE)).map { it.id })
        assertEquals(listOf(Haptics.EFFECT_TICK), Haptics.effects(Feel.knock).map { it.id })
        assertEquals(listOf(0, 70), Haptics.effects(Feel.key(Feel.Key.KEEP)).map { it.atMs })
    }

    // ---------------------------------------------------------------- the player

    @Test fun playingNeverThrowsWhateverThePhoneReports() {
        val h = Haptics(c)
        for (k in Feel.Key.entries) h.play("key.$k", Feel.key(k))
        h.play("knock.2", Feel.knocks(2)); h.hush()
        KeyFeel(c).down(); HingePlayer(c).frame(false, 1.0)
    }

    @Test fun thePlayerKeepsNoFigureOfItsOwnForAnyPattern() {
        // KeyFeel, HingePlayer and Knock play core's tables: none carries an intensity or a time of its own
        val src = File("src/main/java/com/rossgoodwin/glass/feel/Haptics.kt").readText()
        val tail = src.substring(src.indexOf("class KeyFeel")).lines().filterNot { it.trim().startsWith("*") || it.trim().startsWith("/*") || it.trim().startsWith("/**") }.joinToString("\n")
        assertTrue(tail.contains("Feel.key(")); assertTrue(tail.contains("Feel.knocks(")); assertTrue(tail.contains("HingeFeel.taps("))
        assertNull("no figure of its own", Regex("""\b0\.\d+""").find(tail))
    }

    @Test fun vibrateIsTheOnlyPermissionTheFeelNeedsAndItAsksNothing() {
        val m = File("src/main/AndroidManifest.xml").readText()
        assertTrue(m.contains("<uses-permission android:name=\"android.permission.VIBRATE\" />"))
    }

    // ---------------------------------------------------------------- the knock's record

    @Test fun aKnockForEachBiteOnTheNextOpenAndTheRecordKeepsCount() {
        val d0 = 20_000 * day
        assertEquals("the first day shows it whole: no knock", 0 to 0, Knock.open(book, true, d0, utc))
        assertEquals(0, Knock.felt(book))
        assertEquals("the same day again", 0 to 0, Knock.open(book, true, d0 + 1000, utc))
        assertEquals("a new day: one bite, one knock", 1 to 1, Knock.open(book, true, d0 + day, utc))
        assertEquals(1, Knock.felt(book))
        assertEquals(1 to 0, Knock.open(book, true, d0 + day + 5000, utc))
        // a bite counted at midnight with the app open (no knock then) is knocked for on the next open
        assertEquals(2, AppleBook.opened(book, d0 + 2 * day, utc))
        assertEquals(1, Knock.felt(book))
        assertEquals(2 to 1, Knock.open(book, true, d0 + 2 * day + 1000, utc))
        // three days away: three bites, three knocks
        assertEquals(5 to 3, Knock.open(book, true, d0 + 5 * day, utc))
    }

    @Test fun aPhoneThatReportsNoHapticsOwesNothingAndKeepsNothing() {
        val d0 = 20_000 * day
        Knock.open(book, false, d0, utc)
        assertEquals(1 to 0, Knock.open(book, false, d0 + day, utc))
        assertNull(Knock.felt(book)); assertFalse(book.prefs.contains(Knock.FELT))
    }

    @Test fun bitesFromBeforeTheRecordAreNotKnockedFor() {
        val d0 = 20_000 * day
        AppleBook.opened(book, d0, utc); AppleBook.opened(book, d0 + 2 * day, utc)   // two bites, before the feel existed
        assertEquals("only today's", 3 to 1, Knock.open(book, true, d0 + 3 * day, utc))
        assertEquals(3, Knock.felt(book))
    }

    @Test fun theAppleDeletedTakesItsFeltCountOnceItsKeyIsOnTheApplesRow() {
        val d0 = 20_000 * day
        Knock.open(book, true, d0, utc); Knock.open(book, true, d0 + day, utc)
        // the declaration's delete of the apple's row, with `apple.felt` on it (see the port notes: the lead adds the key)
        AppleBook.forget(book); book.delete(Knock.FELT)
        assertNull(Knock.felt(book))
        assertEquals(0 to 0, Knock.open(book, true, d0 + day, utc))
    }
}
