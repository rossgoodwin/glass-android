package com.rossgoodwin.glass.core.transit

/*
 * The flight's door on the glass, as a state that can be tested without a screen: once the user has seen Lines, they
 * get the flight. The app's gate holds one of these and the record; the glass asks it what to show. From
 * TransitDoorState.swift.
 *
 * Its fields change in place, as the Swift's do; `copy()` takes it as it stands.
 */
class DoorState(met: Boolean) {
    /** The flight has come up: its door stands on the glass. */
    var met: Boolean = met
        private set
    /** It comes up at this open: its card rises once the glass is clear. */
    var due: Boolean = false
        private set
    /** The card stands, or waits its turn under a higher one. */
    var card: Boolean = false
        private set
    /** It came up at this open: the open belongs to it, and no other first-time card rises in it. */
    var thisOpen: Boolean = false
        private set

    /**
     * An open begins. `linesMet` and `met` are the two records as this open read them, before anything else happens
     * in the sitting, so the flight never comes up in the sitting where Lines did.
     */
    fun opened(linesMet: Boolean, met: Boolean) {
        this.met = met; thisOpen = false; due = false
        if (Opening.comesUp(linesMetWhenOpened = linesMet, met = met)) { due = true; thisOpen = true }
    }

    /** The glass is clear: the card rises, if it is due. */
    fun rise() { if (due && !card) card = true }

    /** The card closed, by either button: the flight has come up. The caller writes the record. */
    fun close() { met = true; due = false; card = false }

    /** The declaration deleted the record: the door leaves the glass, and the card comes back at the next open that begins with Lines met. */
    fun forgot() { met = false; due = false; card = false }

    /** A Debug flag: the card due at this open whatever the records hold. */
    fun come() { due = true; thisOpen = true }
    /** A Debug flag: met, the door up, no card. */
    fun meet() { met = true; due = false; card = false; thisOpen = false }

    /** Every other first-time card waits while this is true: for the whole of the open where the flight comes up, and while its screen is up. */
    fun holding(screenUp: Boolean): Boolean = due || card || thisOpen || screenUp

    fun copy(): DoorState = DoorState(met).also { it.due = due; it.card = card; it.thisOpen = thisOpen }
    override fun equals(other: Any?): Boolean = other is DoorState && met == other.met && due == other.due && card == other.card && thisOpen == other.thisOpen
    override fun hashCode(): Int = (if (met) 1 else 0) + (if (due) 2 else 0) + (if (card) 4 else 0) + (if (thisOpen) 8 else 0)
    override fun toString(): String = "DoorState(met=$met, due=$due, card=$card, thisOpen=$thisOpen)"
}
