package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.draw.Pict
import kotlin.math.max
import kotlin.math.min

/*
 * The flight's picture as a Pict: the sky, the bodies, and the head-up display over them, for the app's renderer and
 * for a test on any JVM. Nothing here keeps anything between frames: the same flight, sky, size and moment give the
 * same picture. From TransitPicture.swift.
 *
 *   the sky      the Milky Way's dots and the stars, where the craft's speed puts them (TransitStars.kt);
 *   the bodies   furthest first, each where its old light shows it, lit from the Sun's side (TransitBodies.kt);
 *   the display  TransitHUD.kt, in the glass's line color and faces.
 *
 * A crashed flight draws as its last moment: the craft stopped where it went in, the ground filling the window. The
 * app decides what to do with the moment of impact itself; `Transit.ahead` gives it the seconds until then.
 */
object Picture {
    data class Options(
        /** The field of view across the screen's shorter side, degrees. */
        var fov: Double = 60.0,
        /** The glass's look: the ground, the line color every word and line of the display takes, the accent. */
        var look: Look = Look(),
        /** Room to leave at each edge for what the phone puts there, points. */
        var top: Double = 0.0, var left: Double = 0.0, var bottom: Double = 0.0, var right: Double = 0.0,
        /** How far ahead the warning looks, seconds. */
        var warn: Double = 120.0,
        /**
         * When the craft's own clock began, by the Solar System's (seconds since 1970): the lag between the two
         * clocks is counted from here. Without it the lag is left out.
         */
        var began: Double? = null,
        /** The display, the sky, and each body in its own tones (off: all in the glass's accent). */
        var hud: Boolean = true, var stars: Boolean = true, var tinted: Boolean = true,
        /** A soft edge of the ground's color round the display's words and lines, so they read over a bright body. */
        var halo: Boolean = true,
        /** The most fine features drawn on one body in a frame; 0 for none. */
        var detail: Int = 700,
        /** The belt's dust, worked out apart from the frame (PictureDust); without it none is drawn. */
        var dust: PictureDust? = null,
        /**
         * The radio's four figures (low band to high, each 0 to 1) for the display to move to (TransitDance.kt);
         * null with the radio off or motion reduced, and the picture is as it was.
         */
        var levels: List<Double>? = null,
    )

    /**
     * The craft at `now`: a flight is worked forward in steps, so the picture carries it on from its last step,
     * along its nose at its speed, or with its body if it is holding. Never more than ten seconds on (the longest
     * step), and never back.
     */
    fun craft(flight: Flight, now: Double, sky: TransitSky): Craft {
        val c = flight.craft.copy()
        val dt = max(0.0, min(10.0, now - c.t))
        if (!(dt > 0)) return c
        when (val st = flight.status) {
            is Status.Crashed, is Status.Spent -> {}
            is Status.Held -> {
                c.t += dt; c.own += dt
                c.at = Transit.place(st.body, c.t, sky) + st.offset
            }
            is Status.Flying -> {
                c.at = c.at + c.nose * (c.speed * dt)
                c.flown += c.speed * dt
                c.t += dt; c.own += dt * Transit.ownRate(c.speed)
            }
        }
        return c
    }

    /**
     * The bodies a flight is about, which are in the picture however small they would be: the one its leg flies to
     * or past, the one it holds over, and the one it hit.
     */
    internal fun focus(flight: Flight): List<Body> {
        val out = ArrayList<Body>()
        when (val st = flight.status) {
            is Status.Held -> out.add(st.body)
            is Status.Crashed -> out.add(st.body)
            is Status.Flying, is Status.Spent -> {}
        }
        if (!flight.crashed) {
            when (val l = flight.current) {
                is Leg.To -> out.add(l.body)
                is Leg.Past -> out.add(l.body)
                is Leg.Steer, null -> {}
            }
        }
        return out
    }

    /** The flight's picture at `now`, `w` by `h` points. */
    fun draw(flight: Flight, sky: TransitSky, w: Double, h: Double, now: Double,
             legends: Legends = Legends.draft, options: Options = Options()): Pict {
        val f = flight.copy()
        f.craft = craft(flight, now, sky)
        val view = View(f.craft, w, h, options.fov)
        val g = Pict(w, h)
        val screen = GPath.rect(0.0, 0.0, w, h)
        g.fill(screen, options.look.ground)
        val sights = view.sights(sky, focus(f))
        g.save(); g.clip(screen)
        if (options.stars) Stars.draw(g, view, options.look)
        options.dust?.let { dust(g, view, it, options.look) }
        for (s in sights.sortedByDescending { it.km }) body(g, view, s, sky, options)
        g.restore()
        if (options.hud) hud(g, f, view, sights, sky, legends, options)
        return g
    }
}
