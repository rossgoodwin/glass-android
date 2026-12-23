package com.rossgoodwin.glass.core.lines

import kotlin.math.floor

// What the walk has earned behind the pictures, ported from the iOS app's GlassCore (which follows the page). The
// patterns themselves are LinesField's; this only says how many of each a walker gets, so the frame starts nearly
// empty and fills as the road goes on, and no single pattern ever gets dense.
object LinesBackdrop {
    /** The cap on each pattern, in the page's order (NAMES is the order the page draws them in). */
    val CAP: List<Pair<String, Int>> = listOf("arcs" to 26, "lattice" to 42, "bars" to 30, "flares" to 24, "motes" to 40,
                                              "burst" to 36, "fall" to 7)
    val NAMES: List<String> get() = CAP.map { it.first }
    internal fun cap(n: String): Int = CAP.first { it.first == n }.second

    data class Plan(val arcs: Int, val pie: Double, val lattice: Int, val bars: Int, val flares: Int, val motes: Int, val burst: Int, val fall: Int) {
        fun of(name: String): Int = when (name) {
            "arcs" -> arcs
            "lattice" -> lattice
            "bars" -> bars
            "flares" -> flares
            "motes" -> motes
            "burst" -> burst
            "fall" -> fall
            else -> error("no pattern called $name")
        }
    }

    /** depth: answers given. tally: from LinesTree.tally. D: the whole road. W: how many answers are written by hand. */
    fun plan(depth: Int, tally: LinesTree.Tally?, D: Int, W: Int): Plan {
        val part = depth.toDouble() / D.toDouble()
        val u = if (part < 1.0) part else 1.0   // Swift's min(1.0, part)
        val half = floor(D.toDouble() / 2).toInt(); val last = floor((D * 3).toDouble() / 4).toInt()
        val th = tally?.h ?: 0; val tf = tally?.f ?: 0; val tr = tally?.r ?: 0
        fun rnd(v: Double): Int = LinesJs.round(v).toInt()
        return Plan(
            arcs = rnd(3 + (cap("arcs") - 3).toDouble() * u),
            pie = u,
            lattice = if (th != 0) minOf(cap("lattice"), 2 + rnd(1.6 * th.toDouble())) else 0,
            bars = if (tf != 0) minOf(cap("bars"), 3 + 2 * tf) else 0,
            flares = if (tr != 0) minOf(cap("flares"), 3 + 2 * tr) else 0,
            motes = if (depth >= W) rnd(4 + (cap("motes") - 4).toDouble() * (depth - W).toDouble() / (D - W).toDouble()) else 0,
            burst = if (depth >= half) rnd(9 + (cap("burst") - 9).toDouble() * (depth - half).toDouble() / (D - half).toDouble()) else 0,
            fall = if (depth >= last) minOf(cap("fall"), 1 + floor((depth - last).toDouble() / 2).toInt()) else 0,
        )
    }

    fun total(P: Plan): Int = P.arcs + P.lattice + P.bars + P.flares + P.motes + P.burst + P.fall
}
