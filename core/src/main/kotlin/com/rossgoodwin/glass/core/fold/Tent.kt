package com.rossgoodwin.glass.core.fold

import com.rossgoodwin.glass.core.tuning.Tuning
import kotlin.math.sqrt

/*
 * The phone held half open as a tent for a few seconds turns Darkly into Brightly, and again back. The hinge says half
 * open; where a motion sensor reports, gravity tells a tent (standing on its two ends, hinge up, the inner screen
 * facing the table) from a book held open in the hand (the screen facing the reader), and the tent stands still.
 * Where no sensor reports, the hinge alone decides: a sensor's report, never the device's class. Once a tent has
 * turned the mode it turns nothing more until the phone leaves the tent.
 */
class Tent {
    /** When this standing began, and whether it has turned the mode already. */
    var since: Long? = null; private set
    var spent = false; private set

    /** A reading of whether it stands, at `now` (ms, any steady clock). True once, when it has stood HOLD_MS: the
     *  mode turns. */
    fun update(stands: Boolean, now: Long): Boolean {
        if (!stands) { since = null; spent = false; return false }
        val s = since ?: now.also { since = it }
        if (!spent && now - s >= HOLD_MS) { spent = true; return true }
        return false
    }

    /** How long until it turns, if it's standing and hasn't yet; for a timer, so the turn doesn't wait on a reading. */
    fun left(now: Long): Long? {
        val s = since ?: return null
        return if (spent) null else maxOf(0L, HOLD_MS - (now - s))
    }

    companion object {
        // The three figures below are the tuning panel's (core's Tuning): 3 seconds, 0.25 and 0.6 in a build without it.
        /** How long the tent stands before the mode turns: "a few seconds". */
        val HOLD_MS: Long get() = Math.round(Tuning.now["tent.hold"] * 1000)
        /** The share of gravity along the screen's back-to-front axis that counts as facing down: -1 face up on a
         *  table, +1 face down. A tent half open at about 134 degrees leans each half about 23 degrees off upright,
         *  which puts some 0.4 of gravity there; a book in the hand faces the reader, below 0. */
        val FACE_DOWN: Double get() = Tuning.now["tent.faceDown"]
        /** The most the phone's own acceleration (m/s², gravity taken out) a standing tent shows; a phone in the hand
         *  moves more. */
        val STILL: Double get() = Tuning.now["tent.still"]

        /**
         * Whether the phone stands as a tent. gravity: x, y, z in g, z positive when the screen faces down
         * (Android's sensors say the opposite, in m/s², so the app turns the sign and divides), or null where no sensor reports;
         * moving: the phone's own acceleration's size in m/s² (null with gravity null).
         */
        fun stands(posture: Posture, gravity: DoubleArray?, moving: Double?): Boolean {
            if (posture != Posture.PARTLY_OPEN) return false
            if (gravity == null || gravity.size != 3) return true
            val n = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2])
            if (n <= 0.5) return false
            return gravity[2] / n > FACE_DOWN && (moving ?: 0.0) < STILL
        }

    }
}
