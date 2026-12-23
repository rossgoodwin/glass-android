package com.rossgoodwin.glass.core.transit

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/*
 * The flight recorder: the read-back for a flight that is over, and where on the Earth a craft stood (so an end in
 * the Earth knows land from sea). From TransitRecorder.swift.
 */

data class Ground(val lat: Double, val lon: Double)

/**
 * Where on a body a point over it stands, in the frame the picture draws the body in: latitude and longitude,
 * degrees, north and east positive. `prime` is the direction the body's zero of longitude faces.
 */
internal fun Transit.ground(at: V, centre: V, pole: V, prime: V): Ground {
    val n = (at - centre).unit(pole)
    var x = prime - pole * prime.dot(pole)
    if (x.length < 1e-6) x = V(0.0, 1.0, 0.0) - pole * pole.y
    x = x.unit()
    val east = pole.cross(x)
    val lat = asin(max(-1.0, min(1.0, n.dot(pole)))) * 180 / Math.PI
    return Ground(lat, atan2(n.dot(east), n.dot(x)) * 180 / Math.PI)
}

/** Where on the Earth a craft stands, as the picture draws the Earth: its face fixed across its pole, the zero of longitude toward the equinox. */
fun Transit.earthGround(craft: Craft, sky: TransitSky): Ground =
    ground(craft.at, sky.place(Orb.EARTH, craft.t), pole(Body.earth), V(1.0, 0.0, 0.0))

/** Whether a flight that ended in the Earth came down on land. Null for any other flight. */
fun Transit.land(flight: Flight, sky: TransitSky): Boolean? {
    if (flight.status != Status.Crashed(Body.earth)) return null
    val g = earthGround(flight.craft, sky)
    return isLand(g.lat, g.lon)
}

data class Recorder(
    /** The body the craft went into, or the planet whose rings wore it away. */
    val body: Body,
    /** Its name, for the head of the read-back. */
    val title: String,
    /** When the flight ended, the Solar System's time. */
    val t: Double,
    /** The read-back, a sentence or two a line. */
    val lines: List<String>,
) {
    companion object {
        /** The read-back for a flight that is over. Null for one that is not. */
        fun of(flight: Flight, sky: TransitSky, legends: Legends = Legends.draft, words: Wreck.Words = Wreck.Words.draft): Recorder? {
            val body: Body; val lines: List<String>
            when (val s = flight.status) {
                is Status.Crashed -> {
                    val w = Wreck.of(flight, sky, Transit.land(flight, sky)) ?: return null
                    body = s.body; lines = w.lines(words)
                }
                is Status.Spent -> {
                    val w = Wreck.Ringed.of(flight) ?: return null
                    body = Body.OfOrb(s.rings); lines = w.lines(words)
                }
                is Status.Flying, is Status.Held -> return null
            }
            var whenT = flight.craft.t
            for (e in flight.log) if (e is Event.Crashed || e is Event.Spent) whenT = e.t
            return Recorder(body, legends.name(body), whenT, lines)
        }
    }
}
