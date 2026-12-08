package com.rossgoodwin.glass.core.runes

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/*
 * The one rune that stands for the user, made from the runes they have kept (GlassCore's RuneSelf.swift; twinned in
 * runes.json's "base", "self", "gather" and "lines").
 *
 * make(entries, seed) is a consensus of their runes: the grid most of them use; as many strokes as they carry on
 * average; the strokes that turn up most often among them, the most common first, as long as each still fits beside
 * the others; a ring or a dot if most of them have one, where it most often sits. Their base rune, drawn from their
 * seed, counts as one rune among theirs, so the first few they keep move it a little and many move it a long way.
 * Ties between strokes go by the seed, so two people with the same runes can still stand as different ones.
 *
 * On Android the glass works the same rune out for itself (sky/You.kt's RuneSelf, from the record's "kept" list at
 * the page's weight for kept runes, 2). KEPT_WEIGHT here is that weight, so the keyboard's card and the glass show
 * one rune; the app's RuneEngineTwinTest holds the two equal.
 */
object RuneSelf {
    /** One rune and how much it says about the user. */
    data class Entry(val rune: Rune, val weight: Double, val from: String = "")

    /** A list of rune codes the app keeps, with how much each says about the user. */
    class Source(val label: String, val weight: Double, val codes: List<String>)

    /** The weight of a rune kept on the rune keyboard, against the base rune's 1: the glass's own figure. */
    const val KEPT_WEIGHT = 2.0

    /** The settings the base rune is drawn with. */
    val baseSettings = RuneSettings(min = 2, max = 3, grid = RuneGrid.A, angles = RuneAngles.ANY, joined = true, curves = 0.0, rings = true, dots = false, mirror = false)

    /** Every rune from the sources, each once: a code in two sources keeps the larger weight and the first label.
     *  Codes that don't read, and runes with no strokes, are left out. */
    fun gather(sources: List<Source>): List<Entry> {
        val out = ArrayList<Entry>(); val at = HashMap<String, Int>()
        for (src in sources) for (c in src.codes) {
            val g = Rune.decode(c) ?: continue
            if (g.strokes.isEmpty()) continue
            val i = at[g.code]
            if (i != null) { out[i] = out[i].copy(weight = maxOf(out[i].weight, src.weight)); continue }
            at[g.code] = out.size
            out.add(Entry(g, src.weight, src.label))
        }
        return out
    }

    /** The rune that stands for a user before they have kept any. */
    fun base(seed: Long): Rune = Rune.generate(baseSettings, RuneRandom(seed))

    internal fun tie(seed: Long, s: String): Double {
        var h = seed.toInt()
        for (c in s) h = (h xor c.code) * -1640531535   // times 2654435761, in 32 bits
        return ((h.toLong() and 0xffffffffL) ushr 8).toDouble() / 16777216.0
    }

    /** The first key with the largest weight, in the order given. */
    private fun <K> mode(tally: List<Pair<K, Double>>): K? {
        var best: K? = null; var bw = Double.NEGATIVE_INFINITY
        for ((k, w) in tally) if (w > bw) { best = k; bw = w }
        return best
    }

    /** Adds w to key, keeping keys in the order first seen. */
    private fun <K> add(tally: MutableList<Pair<K, Double>>, key: K, w: Double) {
        val i = tally.indexOfFirst { it.first == key }
        if (i >= 0) tally[i] = key to tally[i].second + w else tally.add(key to w)
    }

    /** The rune that stands for the user. base: their base rune; null draws it from the seed. */
    fun make(entries: List<Entry>, seed: Long, base: Rune? = null): Rune {
        val all = listOf(Entry(base ?: base(seed), 1.0)) + entries
        if (all.size == 1) return all[0].rune
        val grids = ArrayList<Pair<RuneGrid, Double>>()
        for (e in all) add(grids, e.rune.grid, e.weight)
        val G = mode(grids)!!
        val mine = all.filter { it.rune.grid == G }
        var W = 0.0; var lines = 0.0; var rw = 0.0; var dw = 0.0
        val score = ArrayList<Pair<RuneStroke, Double>>(); val ring = ArrayList<Pair<Int, Double>>(); val dot = ArrayList<Pair<Int, Double>>()
        for (e in mine) {
            W += e.weight
            lines += e.weight * e.rune.strokes.size
            for (s in e.rune.strokes) add(score, s, e.weight)
            if (e.rune.ring >= 0) { rw += e.weight; add(ring, e.rune.ring, e.weight) }
            if (e.rune.dot >= 0) { dw += e.weight; add(dot, e.rune.dot, e.weight) }
        }
        // a place keyed by number goes lowest first, as the original's tally does
        ring.sortBy { it.first }
        dot.sortBy { it.first }
        val ratio = lines / W
        var rounded = floor(ratio)
        if (ratio - rounded >= 0.5) rounded += 1
        val want = maxOf(1, minOf(Rune.MAX_LINES, rounded.toInt()))
        val strokes = ArrayList<RuneStroke>()
        val ranked = score.map { (s, w) -> s to w + 0.01 * tie(seed, "${s.from}.${s.to}.${s.bend}") }.sortedByDescending { it.second }   // stable
        for ((s, _) in ranked) {
            if (strokes.size >= want) break
            if (Rune.decode(Rune(G, strokes + s).code) != null) strokes.add(s)   // refuses a stroke that lies along another
        }
        val out = Rune(G, strokes, if (rw * 2 >= W) mode(ring)!! else -1, if (dw * 2 >= W) mode(dot)!! else -1)
        return Rune.decode(out.code) ?: all[0].rune
    }

    /** The rune's strokes as polylines in a 100 by 100 box: curves sampled, a ring as a circle of points, a dot as a
     *  small square. For a view that bends a rune itself. */
    fun lines(g: Rune): List<List<RunePoint>> {
        val cols = g.grid.cols; val rows = g.grid.rows; val step = 60.0 / maxOf(cols - 1, rows - 1)
        val x0 = 50 - step * (cols - 1) / 2; val y0 = 50 - step * (rows - 1) / 2
        fun at(p: Int) = RunePoint(x0 + (p % cols) * step, y0 + (p / cols) * step)
        val out = ArrayList<List<RunePoint>>()
        for (s in g.strokes) {
            val a = at(s.from); val b = at(s.to)
            if (s.bend == 0) { out.add(listOf(a, b)); continue }
            val side = if (s.bend == 1) 1.0 else -1.0
            val c = RunePoint((a.x + b.x) / 2 - (b.y - a.y) * 0.42 * side, (a.y + b.y) / 2 + (b.x - a.x) * 0.42 * side)
            out.add((0..12).map { k ->
                val t = k / 12.0; val u = 1 - t
                RunePoint(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
            })
        }
        if (g.ring >= 0) {
            val c0 = if (g.ring == Rune.CENTRE) RunePoint(50.0, 50.0) else at(g.ring)
            out.add((0..32).map { k -> val a = k / 32.0 * 2 * Math.PI; RunePoint(c0.x + step * 0.5 * cos(a), c0.y + step * 0.5 * sin(a)) })
        }
        if (g.dot >= 0) {
            val d = at(g.dot)
            out.add(listOf(RunePoint(d.x - 3, d.y - 3), RunePoint(d.x + 3, d.y - 3), RunePoint(d.x + 3, d.y + 3), RunePoint(d.x - 3, d.y + 3), RunePoint(d.x - 3, d.y - 3)))
        }
        return out
    }
}
