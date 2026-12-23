package com.rossgoodwin.glass.core.senses

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the glass does with the sensors a device reports (Senses.kt): by what reports, never by what the device calls
 *  itself. Ported from Glass for iOS (SensesTests). */
class SensesTest {
    @Test fun aPhoneTurnsWithItsCompassAndSaysNothing() {
        val r = Senses.Report.phone
        assertEquals(Senses.Heading.turns, Senses.heading(r))
        assertEquals(Senses.Frame.magneticNorth, Senses.frame(r))
        assertTrue(Senses.leans(r))
        assertFalse(Senses.tellsNoCompass(r))
        assertTrue(Senses.live(r))
        assertTrue(Senses.pressure(r))
    }

    @Test fun noCompassKeepsNorthAtTheTopStillLeansAndSaysSo() {
        val r = Senses.named("nocompass")!!
        assertEquals(Senses.Heading.northUp, Senses.heading(r), "nothing turns: north stays at the top")
        assertEquals(Senses.Frame.arbitrary, Senses.frame(r), "no magnetic north to ask for")
        assertTrue(Senses.leans(r), "the glass still leans with the device")
        assertTrue(Senses.tellsNoCompass(r), "Settings says why north stays at the top")
        assertTrue(Senses.pressure(r))
    }

    @Test fun theBarestDeviceLosesOnlyWhatItLacks() {
        val r = Senses.Report.bare
        assertEquals(Senses.Heading.northUp, Senses.heading(r))
        assertTrue(Senses.leans(r))
        assertTrue(Senses.tellsNoCompass(r))
        assertFalse(Senses.pressure(r), "no barometer: Pressure stays empty")
        assertFalse(Senses.live(r), "no boarding pass card and no prompt")
    }

    @Test fun nothingReportingHoldsStillAndSaysNothing() {
        val r = Senses.Report.none
        assertEquals(Senses.Heading.northUp, Senses.heading(r))
        assertFalse(Senses.leans(r))
        assertFalse(Senses.tellsNoCompass(r), "no compass to miss where nothing tells which way up")
    }

    @Test fun aMagnetometerWithoutMotionStillNeverTurns() {
        // the heading comes from one fusion with the lean; a field alone can't turn the card
        val r = Senses.Report(motion = false, compass = true, barometer = true, live = true, haptics = true)
        assertEquals(Senses.Heading.northUp, Senses.heading(r))
        assertFalse(Senses.tellsNoCompass(r))
    }

    @Test fun theDebugNames() {
        assertEquals(Senses.Report.phone, Senses.named("phone"))
        assertEquals(Senses.Report.bare, Senses.named("bare"))
        assertEquals(Senses.Report.none, Senses.named("none"))
        assertNull(Senses.named(null))
        assertNull(Senses.named("tablet"), "never by what the device calls itself")
        assertEquals("settings.compass.none", Senses.noCompassKey)
    }
}
