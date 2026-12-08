package com.rossgoodwin.glass.core.listen

import com.rossgoodwin.glass.core.listen.ListenRules.Source
import com.rossgoodwin.glass.core.listen.ListenRules.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the microphone may be open (ListenRules): only with Listen on with the microphone chosen, the glass on screen,
 *  the microphone granted and Battery Saver off. Every path here ends with the microphone shut unless all hold. */
class ListenRulesTest {
    @Test fun aNewPhoneListensToNothing() {
        val r = ListenRules()
        r.shown(true, granted = false, saving = false)
        assertEquals(State.OFF, r.state); assertFalse(r.listening); assertFalse(r.on); assertFalse(r.card)
        // even with the microphone already granted (another build, a restore): nothing without a press
        val g = ListenRules(); g.shown(true, granted = true, saving = false)
        assertFalse(g.listening)
    }

    @Test fun theFirstPressBringsTheCardAndContinueBringsAndroidsPrompt() {
        val r = ListenRules(); r.shown(true, false, false)
        r.press(Source.ROOM, false)
        assertEquals(State.ASKING, r.state); assertFalse(r.listening); assertFalse(r.seen)
        assertTrue(r.proceed(granted = false), "Android's prompt comes next")
        assertTrue(r.seen); assertFalse(r.listening, "not before Android's answer")
        r.shown(false, false, false)   // Android's prompt takes the screen for a moment
        assertEquals(State.ASKING, r.state, "the card stays up behind it")
        r.shown(true, false, false); r.answered(true)
        assertEquals(State.ON, r.state); assertTrue(r.listening); assertTrue(r.on)
    }

    @Test fun notNowLeavesEverythingOffAndUnseen() {
        val r = ListenRules(); r.shown(true, false, false)
        r.press(Source.ROOM, false); r.dismiss()
        assertEquals(State.OFF, r.state); assertFalse(r.seen); assertFalse(r.on); assertFalse(r.listening)
        r.press(Source.ROOM, false); assertEquals(State.ASKING, r.state, "the card again, the next time")
    }

    @Test fun aNoFromAndroidPointsToSettings() {
        val r = ListenRules(); r.shown(true, false, false)
        r.press(Source.ROOM, false); r.proceed(false); r.answered(false)
        assertEquals(State.REFUSED, r.state); assertFalse(r.listening); assertFalse(r.on); assertTrue(r.card)
        r.press(Source.ROOM, false); assertEquals(State.REFUSED, r.state, "a press under the card changes nothing")
        r.dismiss(); assertEquals(State.OFF, r.state)
        // turned on in Settings, then pressed again: on, with no card (it was seen)
        r.shown(false, false, false); r.shown(true, true, false)
        assertFalse(r.listening, "granting it in Settings doesn't turn Listen on by itself")
        r.press(Source.ROOM, true); assertTrue(r.listening)
    }

    @Test fun grantedAlreadyButTheCardUnseenStillShowsTheCard() {
        val r = ListenRules(); r.shown(true, true, false)
        r.press(Source.ROOM, true)
        assertEquals(State.ASKING, r.state); assertFalse(r.listening)
        assertFalse(r.proceed(granted = true), "no prompt to put up")
        assertTrue(r.listening)
    }

    @Test fun aPressTurnsItOffAndItStaysOff() {
        val r = ListenRules(kept = true, seen = true); r.shown(true, true, false)
        assertTrue(r.listening)
        r.press(Source.ROOM, true)
        assertEquals(State.OFF, r.state); assertFalse(r.on); assertFalse(r.listening)
        r.shown(false, true, false); r.shown(true, true, false)
        assertFalse(r.listening)
    }

    @Test fun offTheScreenTheMicrophoneIsShutAndBackOnItOpens() {
        val r = ListenRules(kept = true, seen = true)
        assertFalse(r.listening, "kept on, but the glass isn't on screen yet")
        r.shown(true, true, false); assertTrue(r.listening)
        r.shown(false, true, false)
        assertFalse(r.listening); assertTrue(r.on, "the choice is kept")
        r.shown(true, true, false); assertTrue(r.listening)
    }

    @Test fun batterySaverPausesAndSaysSo() {
        val r = ListenRules(kept = true, seen = true); r.shown(true, true, false)
        r.saver(true)
        assertFalse(r.listening); assertTrue(r.paused); assertEquals(State.ON, r.state)
        r.saver(false)
        assertTrue(r.listening); assertFalse(r.paused)
        // on when the glass comes up
        val s = ListenRules(kept = true, seen = true); s.shown(true, true, saving = true)
        assertFalse(s.listening); assertTrue(s.paused)
        s.shown(false, true, true); assertFalse(s.paused, "off the screen there is no line to show")
        // and with Listen off, Battery Saver says nothing
        val o = ListenRules(); o.shown(true, true, true); assertFalse(o.paused)
    }

    @Test fun aPermissionTakenAwayInSettingsTurnsItOffQuietly() {
        val r = ListenRules(kept = true, seen = true)
        r.shown(true, granted = false, saving = false)
        assertEquals(State.OFF, r.state); assertFalse(r.on); assertFalse(r.listening); assertFalse(r.card, "no card unasked")
        // and while it was on, across a trip to Settings
        val s = ListenRules(kept = true, seen = true); s.shown(true, true, false); assertTrue(s.listening)
        s.shown(false, true, false); s.shown(true, false, false)
        assertFalse(s.listening); assertFalse(s.on)
    }

    @Test fun aMicrophoneThatWontOpenTurnsItOffWithALine() {
        val r = ListenRules(kept = true, seen = true); r.shown(true, true, false)
        r.fail()
        assertEquals(State.OFF, r.state); assertFalse(r.on); assertTrue(r.failed); assertFalse(r.listening)
        r.told(); assertFalse(r.failed)
        r.fail(); assertFalse(r.failed, "nothing to fail while off")
    }

    @Test fun forgetTurnsItOffAndBringsTheCardBack() {
        val r = ListenRules(kept = true, seen = true); r.shown(true, true, false)
        r.forget()
        assertFalse(r.listening); assertFalse(r.on); assertFalse(r.seen)
        r.press(Source.ROOM, true); assertEquals(State.ASKING, r.state)
    }

    /** The songs come with Glass: the card the first time, never Android's prompt, and never the microphone. */
    @Test fun theSongsNeedNoPermissionAndNeverOpenTheMicrophone() {
        val r = ListenRules(); r.shown(true, false, false)
        r.press(Source.SONGS, false)
        assertEquals(State.ASKING, r.state, "the card, the first time")
        assertFalse(r.proceed(granted = false), "no prompt for the songs")
        assertEquals(State.ON, r.state); assertTrue(r.singing); assertFalse(r.hearing); assertTrue(r.seen)
        r.press(Source.ROOM, false)
        assertEquals(State.OFF, r.state, "a press while on turns it off, whichever source it names"); assertFalse(r.singing)
        r.press(Source.SONGS, false); assertTrue(r.singing, "seen: straight on")
        r.saver(true); assertFalse(r.singing); assertTrue(r.paused)
        r.saver(false); assertTrue(r.singing)
        r.shown(false, false, false); assertFalse(r.singing); assertTrue(r.on)
        r.shown(true, false, false); assertTrue(r.singing, "kept on with the songs: no permission needed to pick up")
        r.stopped(); assertEquals(State.OFF, r.state); assertFalse(r.on); assertFalse(r.failed, "a call takes the sound: off, quietly")
        // kept across a start
        val k = ListenRules(kept = true, seen = true, source = Source.SONGS); k.shown(true, false, false)
        assertTrue(k.singing); assertFalse(k.hearing)
        // and the room after the songs, with the microphone not granted: the card again, then Android's prompt
        k.press(Source.SONGS, false); k.press(Source.ROOM, false)
        assertEquals(State.ASKING, k.state); assertTrue(k.proceed(false)); k.answered(true)
        assertTrue(k.hearing); assertFalse(k.singing)
    }

    /** Every walk of every event, six deep: the microphone is never open off the screen, under Battery Saver, without
     *  the choice on, or while a card is up. */
    @Test fun noPathOpensTheMicrophoneWhereItShouldBeShut() {
        val events = 14
        fun apply(r: ListenRules, e: Int, g: BooleanArray) {
            when (e) {
                0 -> r.shown(true, g[0], r.saver); 1 -> r.shown(false, g[0], r.saver)
                2 -> r.saver(true); 3 -> r.saver(false)
                4 -> r.press(Source.ROOM, g[0]); 5 -> if (r.proceed(g[0])) Unit
                6 -> { g[0] = true; r.answered(true) }; 7 -> r.answered(false)
                8 -> r.dismiss(); 9 -> r.fail()
                10 -> { g[0] = false; if (r.shown) r.shown(true, false, r.saver) }   // taken away: Android restarts the app, so the glass comes up afresh
                11 -> r.forget()
                12 -> r.press(Source.SONGS, g[0]); 13 -> r.stopped()
            }
        }
        var walks = 0
        fun walk(path: IntArray, depth: Int) {
            if (depth == path.size) {
                for (kept in booleanArrayOf(false, true)) {
                    val r = ListenRules(kept, kept); val g = booleanArrayOf(kept)
                    for (e in path) {
                        apply(r, e, g)
                        if (r.listening) assertTrue(r.shown && !r.saver && r.on && !r.card, "running where it should be still, after ${path.toList()}")
                        if (r.hearing) assertTrue(g[0] && r.source == Source.ROOM, "the microphone open where it should be shut, after ${path.toList()}")
                        assertFalse(r.hearing && r.singing)
                        assertFalse(r.listening && r.paused)
                        if (r.state == State.ON) assertTrue(r.on, "on is the kept choice")
                    }
                    walks++
                }
                return
            }
            for (e in 0 until events) { path[depth] = e; walk(path, depth + 1) }
        }
        walk(IntArray(5), 0)
        assertTrue(walks > 1_000_000)
    }
}
