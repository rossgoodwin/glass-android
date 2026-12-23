package com.rossgoodwin.glass.listen

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.PowerManager
import org.robolectric.RuntimeEnvironment
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.listen.ListenPower
import com.rossgoodwin.glass.core.listen.ListenRules
import com.rossgoodwin.glass.core.listen.Songs
import com.rossgoodwin.glass.core.listen.Sound
import com.rossgoodwin.glass.sky.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Listen on Android's side: what it keeps, what it does without the microphone's permission, and that the glass
 *  leaving the screen lets everything go. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListenTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test fun nothingIsKeptUntilTheCardIsAnsweredAndTheChoiceIsKeptUnderOneKey() {
        val book = Book(app); val l = Listen(app, book)
        l.shown(true)
        assertEquals(ListenRules.State.OFF, l.state); assertFalse(l.listening); assertNull(book.json(Listen.KEY))
        l.press(ListenRules.Source.ROOM)
        assertTrue("the card, before Android's prompt", l.card); assertFalse(l.listening); assertNull(book.json(Listen.KEY))
        l.dismiss()
        assertFalse(l.card); assertNull("Not now keeps nothing", book.json(Listen.KEY))
        l.press(ListenRules.Source.ROOM)
        assertTrue("Android's prompt comes next", l.proceed())
        assertFalse("not before Android's answer", l.listening)
        l.answered(false)
        assertEquals(ListenRules.State.REFUSED, l.state); assertFalse(l.listening)
        val kept = book.json(Listen.KEY)!!
        assertEquals(setOf("on", "seen", "songs"), kept.keys().asSequence().toSet())
        assertFalse(kept.getBoolean("on")); assertTrue(kept.getBoolean("seen")); assertFalse(kept.getBoolean("songs"))
        l.dismiss(); l.forget()
        assertNull("the declaration's delete takes it all", book.json(Listen.KEY))
        assertEquals(setOf<String>(), book.prefs.all.keys.filter { it.startsWith("listen") }.toSet())
        l.shown(false)
    }

    @Test fun withoutThePermissionTheMicrophoneNeverOpens() {
        val book = Book(app)
        book.put(Listen.KEY, org.json.JSONObject().put("on", true).put("seen", true).put("songs", false))
        val l = Listen(app, book)
        assertFalse(l.ear.granted()); assertFalse(l.ear.start())
        l.shown(true)
        assertFalse(l.listening); assertFalse("taken away in Settings: off, quietly", l.on); assertFalse(l.card)
        assertFalse(book.json(Listen.KEY)!!.getBoolean("on"))
        assertEquals(0f, l.levels().sum(), 0f); assertEquals(0f, l.gate(), 0f)
        l.shown(false)
    }

    @Test fun offTheScreenTheMicrophoneIsLetGoAtOnce() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val book = Book(app); val l = Listen(app, book)
        l.shown(true); l.press(ListenRules.Source.ROOM)
        assertTrue(l.card); assertFalse("granted already: Continue needs no prompt", l.proceed())
        // Whether the stand-in microphone opens here or not, the rules hold: open only while on and on screen.
        println("LISTEN stand-in microphone opened: " + l.on)
        if (l.on) {
            assertTrue(l.ear.playing())
            l.shown(false)
            assertFalse("let go before shown(false) returns", l.ear.playing()); assertTrue("the choice is kept", book.json(Listen.KEY)!!.getBoolean("on"))
            assertEquals(0f, l.levels().sum(), 0f)
            l.shown(true); assertTrue(l.ear.playing())
            shadowOf(app.getSystemService(PowerManager::class.java)).setIsPowerSaveMode(true)
            l.shown(false); l.shown(true)
            assertFalse("Battery Saver: shut", l.ear.playing()); assertTrue(l.paused); assertTrue(l.on)
            l.press(); assertFalse(l.on); assertFalse(l.paused)
        } else assertTrue("the microphone wouldn't open: off, with a line", l.note)
        l.shown(false); assertFalse(l.ear.playing())
    }

    /** Chosen while Battery Saver is on: Listen stays off, nothing is kept, and the line says why for the hold. */
    @Test fun aChoiceInBatterySaverIsHeldBackAndTheNoticeSaysWhy() {
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        val book = Book(app)
        book.put(Listen.KEY, org.json.JSONObject().put("on", false).put("seen", true).put("songs", true))
        val l = Listen(app, book); var t = 100.0; l.clock = { t }
        try {
            l.shown(true)
            assertFalse(l.notice)
            power.setIsPowerSaveMode(true); l.saverChanged()
            assertFalse("Listen off and nothing chosen: nothing to say", l.notice)
            l.press(ListenRules.Source.SONGS)
            assertTrue(l.held); assertTrue(l.notice); assertFalse("it doesn't start", l.on); assertFalse(l.paused); assertFalse(l.card); assertFalse(l.listening)
            assertFalse("and nothing is kept by it", book.json(Listen.KEY)!!.getBoolean("on"))
            t = 100 + ListenPower.HOLD - 0.5; l.expire(); assertTrue("still within the hold", l.notice)
            l.press(ListenRules.Source.ROOM); assertTrue("the microphone too, before any card or prompt", l.held && !l.card)
            t = 100 + ListenPower.HOLD + 0.5; l.expire(); assertTrue("chosen again: held afresh", l.notice)
            t += ListenPower.HOLD; l.expire(); assertFalse("the hold over", l.notice)
            // Battery Saver off during the hold: the line goes, since it would no longer be true, and the next choice goes on
            l.press(ListenRules.Source.SONGS); assertTrue(l.notice)
            power.setIsPowerSaveMode(false); l.saverChanged()
            assertFalse(l.notice); assertFalse(l.on)
            // the glass leaving the screen takes it too
            power.setIsPowerSaveMode(true); l.saverChanged(); l.press(ListenRules.Source.SONGS); assertTrue(l.notice)
            l.shown(false); assertFalse(l.notice)
        } finally { power.setIsPowerSaveMode(false); l.shown(false) }
    }

    @Test fun theEarTakesASongOnlyWhileTheMicrophoneIsShutAndKeepsNothingAfter() {
        val ear = Ear(app)
        assertFalse(ear.playing())
        assertTrue(ear.openForSong()); assertTrue(ear.playing()); assertFalse("no microphone under a song", ear.start())
        val x = FloatArray(441); var at = 0; var peak = 0f
        repeat(400) {   // four seconds of a made-up song at a song's level: a kick twice a second over a tone that swells
            for (i in x.indices) { val t = (at + i) / 44100.0; val kb = t % 0.5
                x[i] = (0.5 * Math.exp(-kb / 0.09) * Math.sin(2 * Math.PI * 70 * kb) + 0.05 * Math.sin(2 * Math.PI * 1200 * t) * (1 + Math.sin(2 * Math.PI * 3 * t))).toFloat() }
            at += x.size; ear.feed(x, x.size, 44100.0); peak = maxOf(peak, ear.levels().max())
        }
        assertTrue("the song moves the figures: $peak", peak > 0.2f); assertTrue(ear.beats > 0)
        ear.closeForSong()
        assertFalse(ear.playing()); assertEquals(0f, ear.levels().sum(), 0f); assertEquals(0f, ear.gate(), 0f)
        ear.feed(x, x.size, 44100.0); assertEquals("nothing is taken once it is closed", 0f, ear.levels().sum(), 0f)
    }

    // ---------------------------------------------------------------- the songs in the app
    @Test fun theTwelvePiecesAreInTheAppAndNothingElseThatSounds() {
        val dir = File("src/main/assets/songs")
        assertEquals(Songs.ORDER.map { "$it.mp3" }.toSet(), dir.list()!!.toSet())
        assertEquals(12, Songs.ORDER.toSet().size)
        assertEquals(Songs.ORDER, SongPlayer.pieces(app))
        val sounds = setOf("mp3", "wav", "ogg", "oga", "m4a", "aac", "flac", "caf", "opus", "mid", "aiff", "wma")
        val others = File("src/main").walkTopDown().filter { it.isFile && it.extension.lowercase() in sounds && it.parentFile != dir }.toList()
        assertTrue("no other sound in the app: $others", others.isEmpty())
        assertEquals("N. Hell", Songs.BY)
        val words = File("src/main/res/values/strings_listen.xml").readText()
        assertTrue(words.contains("Music by N. Hell"))
    }

    // ---------------------------------------------------------------- the visualizer through the door
    private class Tune(var on: Boolean) : Sound {
        override fun playing() = on
        override fun levels() = floatArrayOf(0.5f, 0.4f, 0.3f, 0.2f)
        override val beats = 0
    }

    /** A stage that counts what is asked of it and notes the rune's dance. */
    private class Told(val calm: Boolean) : Stage {
        var asked = 0; var trace = 9.0; var swell = 9.0; var heavy = 9.0
        override fun sphereR(): Double { asked++; return 272.0 }
        override fun windows(): Int { asked++; return 8 }
        override fun windowX(i: Int): Double { asked++; return 500 + 400 * Math.sin((i + 0.5) / 8 * 2 * Math.PI) }
        override fun windowY(i: Int): Double { asked++; return 500 - 400 * Math.cos((i + 0.5) / 8 * 2 * Math.PI) }
        override fun leanX(): Double { asked++; return 0.1 }
        override fun leanY(): Double { asked++; return 0.2 }
        override fun leanMax(): Double { asked++; return 50.0 }
        override fun heading(): Double { asked++; return 30.0 }
        override fun calm(): Boolean { asked++; return calm }
        override fun refresh(): Long = 0L
        override fun screenW(): Int = 1000
        override fun screenH(): Int = 1000
        override fun density(): Float = 1f
        override fun labelsUp(now: Long): Float = 0f
        override fun rune(trace: Double, swell: Double, heavy: Double) { this.trace = trace; this.swell = swell; this.heavy = heavy }
    }

    @Test fun silentTheVisualizerDrawsNothingAndLeavesTheRuneAtRest() {
        val v = Visualizer(Tune(false)); val st = Told(false)
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888); val c = Canvas(bmp); c.scale(0.2f, 0.2f)
        for (i in 0 until 60) v.draw(c, st, 1000L + i * 16, true, false)
        assertFalse(v.moving(2000L))
        assertEquals(-1.0, st.trace, 0.0); assertEquals(1.0, st.swell, 0.0); assertEquals(1.0, st.heavy, 0.0)
        val px = IntArray(200 * 200); bmp.getPixels(px, 0, 200, 0, 0, 200, 200)
        assertTrue("nothing drawn", px.all { it == 0 })
    }

    @Test fun underRemoveAnimationsTheWholeCubeStandsStill() {
        val v = Visualizer(Tune(true)); val st = Told(true)
        val c = Canvas(Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)); c.scale(0.2f, 0.2f)
        v.draw(c, st, 5000L, true, false)
        assertEquals(1, v.hyper.phase); assertEquals(1.0, v.hyper.a, 0.0)
        for (i in 0 until 32) assertEquals(1.0, v.hyper.share(i), 0.0)
        val x = v.hyper.X.clone(); val y = v.hyper.Y.clone()
        v.draw(c, st, 9000L, true, false)
        assertTrue("nothing moves", x.contentEquals(v.hyper.X) && y.contentEquals(v.hyper.Y))
        assertEquals("the rune stands still too", -1.0, st.trace, 0.0); assertEquals(1.0, st.swell, 0.0)
        assertEquals(com.rossgoodwin.glass.core.listen.Hyper.CALM, v.every(9000L))
        assertTrue(st.asked > 0)
    }
}
