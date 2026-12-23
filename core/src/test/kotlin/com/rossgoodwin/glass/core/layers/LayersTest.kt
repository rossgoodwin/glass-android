package com.rossgoodwin.glass.core.layers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayersTest {
    @Test fun oneCardAtATimeTheHighest() {
        assertEquals(Layer.KEYBOARD, Layers.card(setOf(Layer.PLACE_CARD, Layer.KEYBOARD, Layer.SEA_CARD)))
        assertNull(Layers.card(setOf(Layer.CORNERS, Layer.GLASS)))
    }
    @Test fun instrumentCardsAreLetGoAndTheRestWait() {
        assertEquals(setOf(Layer.SEA_CARD), Layers.letGo(setOf(Layer.LISTEN_CARD, Layer.SEA_CARD, Layer.PLACE_CARD)))
        assertTrue(Layer.PLACE_CARD.waits); assertFalse(Layer.WEATHER_CARD.waits)
    }
    @Test fun aFirstTimeCardRisesOnlyOnAClearGlass() {
        assertTrue(Layers.clear(Layer.PLACE_CARD, setOf(Layer.PLACE_CARD, Layer.CORNERS)))
        assertFalse(Layers.clear(Layer.PLACE_CARD, setOf(Layer.PLACE_CARD, Layer.KEYBOARD)))
        for (c in Layers.cards) assertEquals(c in setOf(Layer.PLACE_CARD, Layer.RUNE_CARD, Layer.LINES_CARD, Layer.TRIP_CARD, Layer.LIVE_CARD), c.comesByItself)
    }
    @Test fun theClockIsRelative() {
        assertTrue(Layers.over(Layer.PLACE_CARD, Layer.GLASS_CLOCK, systemTime = true))
        assertTrue(Layers.over(Layer.GLASS_CLOCK, Layer.PLACE_CARD, systemTime = false))
        assertEquals(Layers.rank(Layer.TIME, false), Layers.rank(Layer.GLASS_CLOCK, false))
        assertTrue(Layers.clockIsTheTime(systemTime = false))
    }
    @Test fun everyLayerHasOnePlaceAndAScreenIsOverEveryCard() {
        assertEquals(Layer.entries.size, Layer.entries.map { Layers.z(it) }.toSet().size)
        for (c in Layers.cards) assertTrue(Layers.over(Layer.SCREEN, c, true))
        assertTrue(Layer.entries.all { it == Layer.GLASS || Layers.over(it, Layer.GLASS, true) })
    }

    // ---------------------------------------------------------------- the order, as Glass for iOS holds it
    @Test fun theOrderIsStrict() {
        for (t in listOf(true, false)) {
            val o = Layers.order(t)
            assertEquals(o.size, o.toSet().size)
            val zs = o.map { Layers.z(it, t) }
            assertEquals(zs.sortedDescending(), zs, "z falls with the order")
            for ((i, a) in o.withIndex()) for (b in o.drop(i + 1)) { assertTrue(Layers.over(a, b, t)); assertFalse(Layers.over(b, a, t)) }
        }
    }
    @Test fun theCardsStandUnderTheScreensAndOverTheCorners() {
        for (c in Layers.cards) {
            assertTrue(Layers.over(Layer.SCREEN, c, true), "$c")
            for (l in listOf(Layer.NOTICE, Layer.WEATHER_MARK, Layer.DOOR, Layer.CORNERS, Layer.FIGURES, Layer.GLASS)) {
                assertTrue(Layers.over(c, l, true), "$c over $l")
            }
        }
    }
    @Test fun whereAndroidShowsTheTimeTheGlassClockGivesWay() {
        // under every card, the corners, the weather's credit and the doors; over only the sky and the glass
        for (l in Layer.entries) if (l !in setOf(Layer.GLASS_CLOCK, Layer.FIGURES, Layer.GLASS)) assertTrue(Layers.over(l, Layer.GLASS_CLOCK, true), "$l")
        assertTrue(Layers.over(Layer.GLASS_CLOCK, Layer.FIGURES, true))
        assertFalse(Layers.clockIsTheTime(true))
    }
    /** Lines' card and Listen's card wanting at once: Listen's, called by the hand, stands; Lines' waits, unanswered,
     *  and stands again once Listen's closes. */
    @Test fun linesCardWaitsUnderListensCard() {
        assertEquals(Layer.LISTEN_CARD, Layers.card(setOf(Layer.LINES_CARD, Layer.LISTEN_CARD)))
        assertTrue(Layers.letGo(setOf(Layer.LINES_CARD, Layer.LISTEN_CARD)).isEmpty(), "Lines' card waits")
        assertEquals(Layer.LINES_CARD, Layers.card(setOf(Layer.LINES_CARD)))
    }
    @Test fun twoFirstTimeCardsNeverStandAtOnce() {
        val first = Layers.cards.filter { it.comesByItself }
        for (a in first) for (b in first) if (a != b) {
            assertEquals(if (Layers.rank(a, true) < Layers.rank(b, true)) a else b, Layers.card(setOf(a, b)))
            assertTrue(Layers.letGo(setOf(a, b)).isEmpty(), "the lower waits")
            assertFalse(Layers.clear(a, setOf(b)))
        }
        // the place before the rune, the rune before Lines, Lines before Trip, the boarding pass last
        assertEquals(listOf(Layer.PLACE_CARD, Layer.RUNE_CARD, Layer.LINES_CARD, Layer.TRIP_CARD, Layer.LIVE_CARD), first)
        assertEquals(Layer.PLACE_CARD, Layers.card(setOf(Layer.LIVE_CARD, Layer.TRIP_CARD, Layer.PLACE_CARD)))
    }
    @Test fun aFirstTimeCardWaitsForEveryOtherCard() {
        assertTrue(Layers.clear(Layer.LINES_CARD, emptySet()))
        assertTrue(Layers.clear(Layer.LINES_CARD, setOf(Layer.LINES_CARD)))
        for (c in Layers.cards) if (c != Layer.LINES_CARD) assertFalse(Layers.clear(Layer.LINES_CARD, setOf(c)), "$c")
        assertTrue(Layers.clear(Layer.TRIP_CARD, setOf(Layer.NOTICE, Layer.CORNERS, Layer.DOOR)), "only cards hold it back")
    }
    @Test fun theInstrumentsCardsAreLetGoUnderAHigherCard() {
        assertEquals(Layer.KEYBOARD, Layers.card(setOf(Layer.KEYBOARD, Layer.PRESSURE_CARD)))
        assertEquals(setOf(Layer.PRESSURE_CARD), Layers.letGo(setOf(Layer.KEYBOARD, Layer.PRESSURE_CARD)))
        assertEquals(setOf(Layer.WEATHER_CARD, Layer.SEA_CARD, Layer.TONE_CARD),
            Layers.letGo(setOf(Layer.LISTEN_CARD, Layer.WEATHER_CARD, Layer.SEA_CARD, Layer.TONE_CARD, Layer.LINES_CARD)))
        assertFalse(Layer.TONE_CARD.waits)
        // over a first-time card, an instrument's card stands, and the first-time card waits
        assertEquals(Layer.TONE_CARD, Layers.card(setOf(Layer.TONE_CARD, Layer.LIVE_CARD)))
        assertTrue(Layers.letGo(setOf(Layer.TONE_CARD, Layer.LIVE_CARD)).isEmpty())
    }
    @Test fun everyCardIsOneOrTheOther() {
        for (c in Layers.cards) assertTrue(c.isCard)
        for (l in Layer.entries) if (l !in Layers.cards) { assertFalse(l.isCard); assertNull(Layers.card(setOf(l))) }
        assertNull(Layers.card(emptySet()))
    }
}
