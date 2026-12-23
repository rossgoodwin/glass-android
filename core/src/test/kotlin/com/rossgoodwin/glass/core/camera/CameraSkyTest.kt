package com.rossgoodwin.glass.core.camera

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CameraSkyTest {
    @Test fun theFadeInFromTheFirstPictureAndOut() {
        val f = CameraFade()
        f.start()
        assertEquals(0.0, f.alpha(1000), "nothing shows before a picture")
        f.picture(1000)
        assertEquals(0.0, f.alpha(1000))
        assertEquals(0.5, f.alpha(3000), 1e-9)
        assertEquals(1.0, f.alpha(5000), 1e-9)
        f.picture(6000)
        assertEquals(1.0, f.alpha(6000), 1e-9, "only the first picture starts the fade")
        f.stop(10000)
        assertFalse(f.gone(10000))
        assertTrue(f.moving(10000))
        assertEquals(0.5, f.alpha(12000), 1e-9)
        assertEquals(0.0, f.alpha(14000), 1e-9)
        assertTrue(f.gone(14000))
        assertFalse(f.moving(14000))
        // started again halfway out: it comes back from where it was
        val h = CameraFade()
        h.start(); h.picture(0); h.stop(5000)
        val mid = h.alpha(7000)
        h.start(); h.picture(7000)
        assertEquals(mid, h.alpha(7000), 1e-9)
        assertEquals(1.0, h.alpha(11000), 1e-9)
        // stopped before any picture: nothing to fade
        val n = CameraFade()
        n.start(); n.stop(100)
        assertTrue(n.gone(100))
        assertEquals(0.0, n.alpha(100))
    }

    @Test fun aPressBringsTheRightCard() {
        // allowed: the camera, whatever else
        for (asked in listOf(false, true)) for (again in listOf(false, true))
            assertEquals(CameraAsk.Next.START, CameraAsk.next(allowed = true, asked = asked, again = again))
        // never asked: the card before Android's prompt
        assertEquals(CameraAsk.Next.ASK, CameraAsk.next(allowed = false, asked = false, again = false))
        // a no that still lets the app ask: the same card, and Android asks again
        assertEquals(CameraAsk.Next.ASK, CameraAsk.next(allowed = false, asked = true, again = true))
        // a lasting no: Android won't ask, so the card points to Settings
        assertEquals(CameraAsk.Next.REFUSED, CameraAsk.next(allowed = false, asked = true, again = false))
        // the record deleted on the declaration: the card asks again (Android answers no at once, and the card says so)
        assertEquals(CameraAsk.Next.ASK, CameraAsk.next(allowed = false, asked = false, again = true))
    }
}
