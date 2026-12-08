package com.rossgoodwin.glass.sky

/*
 * The firewall's one door (the author, 2026-11-28, voice ruling FC 52: "a firewall between the music visualizer and the
 * planetary positions, and planetary sizes and other scientifically established instruments", on every glass view,
 * for good).
 *
 * Anything on the glass that answers music (an Extra: today the hypercube, Hyper.kt and Ear.kt) gets a Stage and
 * nothing else. It never gets the Scene, so it holds no way to the sky, the zodiac, the houses, the compass card, the
 * clock or a reading from outside. What a Stage tells:
 *
 *   the windows    where the large sphere and the instruments' windows stand on the 1000-unit glass, and how many
 *                  stand now. Places on the glass and nothing of what any window shows. (His brief for the hypercube:
 *                  its outer corners are the middles of the eight outer spheres.)
 *   the phone      how it is held: the lean the large sphere shows, and the heading. (His brief: depth answers the
 *                  phone's orientation.) The heading is the one figure here that an instrument also shows; shutting
 *                  it off is his call (heading() would then give 0, and the hypercube's depth go by the lean alone).
 *   the screen     its size, its refreshes, "Remove animations", and whether a touch has the labels up.
 *
 * And the one thing music may move outside its own layer, at his word (2026-11-28): the rune at the middle, which
 * stands for the visitor and measures nothing. rune() sets how it traces and swells on a beat, and never its place,
 * its size on the glass or its turn (voice ruling FC 45).
 *
 * Every function here gives back a plain number or a yes or no, or nothing at all, so no object from the other side
 * can come through. tools/wallpaper/firewall_check.py reads this file, Extra.kt, the door's other half at the foot of
 * Scene.kt, and both sides' code, and stops the build if the wall has a new hole: a new function here, a music-side
 * file naming anything of the glass's, or the glass's code naming anything of the music's. A new opening
 * needs the author's word first; then it gets its line here and its name in that check.
 */
interface Stage {
    companion object {
        /** An instrument's window, its radius on the glass. */
        const val WINDOW_R = Instruments.R
    }
    /** The large sphere's radius on the glass. */
    fun sphereR(): Double
    /** How many instruments' windows stand on the glass now, and the middle of the i-th. */
    fun windows(): Int
    fun windowX(i: Int): Double
    fun windowY(i: Int): Double
    /** The lean the large sphere shows, across and down the screen, each -1 to 1, and the most lean it draws, in degrees. */
    fun leanX(): Double
    fun leanY(): Double
    fun leanMax(): Double
    /** The heading the large sphere shows, in degrees, or 0 before any. */
    fun heading(): Double
    /** Android's "Remove animations". */
    fun calm(): Boolean
    /** The refresh of the screen this frame is drawn for, in nanoseconds, or 0 where no frame loop runs. */
    fun refresh(): Long
    /** The screen in device pixels, and device pixels to a CSS pixel. */
    fun screenW(): Int
    fun screenH(): Int
    fun density(): Float
    /** How far a touch has the glass's labels up, 0 to 1. */
    fun labelsUp(now: Long): Float
    /** The rune at the middle, dancing: the share of its lines traced again (under 0 for none), its swell, and its
     *  line's weight as a multiple of its own. */
    fun rune(trace: Double, swell: Double, heavy: Double)
}
