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
        for (c in Layers.cards) assertEquals(c in setOf(Layer.PLACE_CARD, Layer.RUNE_CARD, Layer.LIVE_CARD), c.comesByItself)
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
}
