package com.rossgoodwin.glass.core.layers

/*
 * Everything that can stand over the glass, and which one is on top where two overlap. The order is here, once; the
 * screens take their stacking from it (Layers.z) and the cards take turns by it (Layers.card), so no view carries a
 * z-index or a list of the other cards of its own.
 *
 * The clock is relative: where Android shows the time (the status bar showing), the glass's own clock ranks low and
 * gives way to what overlaps it; where Android shows none (the status bar hidden), it ranks as the time.
 *
 * The cards share one place, so only one stands at a time: the highest of those that want to. A card that comes by
 * itself (the first-time cards) rises only on a clear glass and never pushes another off; a card the hand called rises
 * at once, over any lower one, which steps back and waits until it can stand again. The instruments' cards don't wait:
 * they answer a touch on a figure that is on screen now, and rising later would be a jump, so they are let go.
 */
enum class Layer {
    /** A screen the user opened over the glass: the settings sheet, the ledger, the declaration, a beta's tuning panel. */
    SCREEN,
    /** The time: Android's clock and status bar where it shows them; the glass's own clock where it shows none. */
    TIME,
    /** Listen's card (before Android's microphone prompt, or pointing to Settings), called by the Listen button. */
    LISTEN_CARD,
    /** The camera's card, called by the camera button. */
    CAMERA_CARD,
    /** The rune keyboard and its rune card, opened from the rune's corner. */
    KEYBOARD,
    /** The instruments' cards, called by a touch on the instrument: Pressure, then Wind, Air and Cloud, then the Sea,
     *  then the news tone. */
    PRESSURE_CARD, WEATHER_CARD, SEA_CARD, TONE_CARD,
    /** The place's card (the sky's question before Android's location prompt), first-time. */
    PLACE_CARD,
    /** The rune's introduction, first-time. */
    RUNE_CARD,
    /** Lines' card, at the open where Lines first comes up. */
    LINES_CARD,
    /** Trip's card, at the open where Trip first comes up: an open that began with Lines already met. */
    TRIP_CARD,
    /** The boarding pass's card, before Android's notification prompt, first-time. */
    LIVE_CARD,
    /** The notices in the middle: Listen held back by Battery Saver, Listen's line, the camera's note. */
    NOTICE,
    /** The weather service's credit, wherever a weather reading shows. */
    WEATHER_MARK,
    /** The doors: Lines', and Trip's above it. */
    DOOR,
    /** The corners: the rune's, Listen's, the camera's, the gear. */
    CORNERS,
    /** The glass's own clock where Android shows the time (where it doesn't, it is TIME). */
    GLASS_CLOCK,
    /** The glass's figures (the instruments) and the sky's words (the bodies' glyphs and names). */
    FIGURES,
    /** The glass itself. */
    GLASS;

    val isCard: Boolean get() = this in Layers.cards
    /** A card that comes by itself, unasked: it waits for a clear glass and never pushes another card off. */
    val comesByItself: Boolean get() = this == PLACE_CARD || this == RUNE_CARD || this == LINES_CARD || this == TRIP_CARD || this == LIVE_CARD
    /** A lower card under a higher one waits and comes back, except the instruments' cards, which are let go. */
    val waits: Boolean get() = this != PRESSURE_CARD && this != WEATHER_CARD && this != SEA_CARD && this != TONE_CARD
}

object Layers {
    /** The cards: one place, one at a time, most important first. */
    val cards: List<Layer> = listOf(Layer.LISTEN_CARD, Layer.CAMERA_CARD, Layer.KEYBOARD, Layer.PRESSURE_CARD,
        Layer.WEATHER_CARD, Layer.SEA_CARD, Layer.TONE_CARD, Layer.PLACE_CARD, Layer.RUNE_CARD, Layer.LINES_CARD,
        Layer.TRIP_CARD, Layer.LIVE_CARD)

    /** Most important first. Without the system's clock the glass's clock takes the time's place. */
    fun order(systemTime: Boolean): List<Layer> = if (systemTime) Layer.entries else Layer.entries.filter { it != Layer.GLASS_CLOCK }

    /** Where a layer stands in the order: 0 the top. */
    fun rank(l: Layer, systemTime: Boolean): Int = order(systemTime).indexOf(if (!systemTime && l == Layer.GLASS_CLOCK) Layer.TIME else l)

    /** True if `a` stands over `b` where they overlap. */
    fun over(a: Layer, b: Layer, systemTime: Boolean): Boolean = rank(a, systemTime) < rank(b, systemTime)

    /** The stacking for a view over the glass: higher on top, by the order. */
    fun z(l: Layer, systemTime: Boolean = true): Float = (Layer.entries.size - rank(l, systemTime)).toFloat()

    /** Of the cards that want to stand, the one that does: the highest. Null if none wants to. */
    fun card(wanting: Set<Layer>): Layer? = cards.firstOrNull { it in wanting }

    /** The cards to let go: those under the one that stands that don't wait (the instruments'). */
    fun letGo(wanting: Set<Layer>): Set<Layer> {
        val top = card(wanting) ?: return emptySet()
        return wanting.filter { it.isCard && it != top && !it.waits }.toSet()
    }

    /** Clear for a card that comes by itself: no other card wants the place. */
    fun clear(c: Layer, wanting: Set<Layer>): Boolean = (wanting - c).none { it.isCard }

    /** The glass's own clock is the time: Android shows none, so cards keep clear of the clock's place. */
    fun clockIsTheTime(systemTime: Boolean): Boolean = !systemTime
}
