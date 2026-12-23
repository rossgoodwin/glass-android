package com.rossgoodwin.glass.transit

import com.rossgoodwin.glass.core.transit.Body
import com.rossgoodwin.glass.core.transit.Ephemeris
import com.rossgoodwin.glass.core.transit.Flight
import com.rossgoodwin.glass.core.transit.Leg
import com.rossgoodwin.glass.core.transit.Plan
import com.rossgoodwin.glass.core.transit.Status
import com.rossgoodwin.glass.core.transit.Transit
import com.rossgoodwin.glass.core.transit.place

/** Flights for the tests: one holding, one on a plan, one flown to its plan's end, one on a line into a body. */
object TransitFixtures {
    val sky = Ephemeris.shared
    /** 2026-12-22 12:00 UTC. */
    const val T = 1_797_854_400.0

    fun holding(t: Double = T): Flight = Flight.over(Body.earth, TransitDeck.HOME, t, sky)

    fun planned(t: Double = T, to: Body = Body.moon, hold: Double = 5_000.0): Flight = holding(t).also { it.file(Plan(listOf(Leg.To(to, hold)))) }

    /** A trip to the Moon, flown to its hold. */
    fun arrived(t: Double = T): Flight = planned(t).also { it.advance(t + 3_600, sky) }

    /** On a line into `into` at the limit, nobody steering, `lead` seconds from its middle. */
    fun doomed(t: Double = T, into: Body = Body.moon, lead: Double = 600.0): Flight {
        val f = Flight.over(into, lead * Transit.topSpeed, t, sky)
        f.craft.nose = (Transit.place(into, f.craft.t + lead, sky) - f.craft.at).unit()
        f.craft.speed = Transit.topSpeed
        f.status = Status.Flying
        return f
    }
}
