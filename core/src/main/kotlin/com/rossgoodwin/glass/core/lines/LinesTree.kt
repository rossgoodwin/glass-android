package com.rossgoodwin.glass.core.lines

import kotlin.math.floor
import kotlin.math.sqrt

// The tree, ported from the iOS app's GlassCore (which follows the page's tree line for line): the frame's four
// lines, the tree's shape and motion, and how much branch it carries (run). Every sum runs in the page's order, so
// the twins can hold each figure and every point of the drawing to the page's exactly.
//
// A fork is named by the answers that lead to it ("", "a", "ab", ...). Every branch carries one letter: from `tags`
// (the story's marks in a heap's order) for the written forks, from the road past them.
//   h  the frame held       f  the edges went (the flood)       r  through the frame (the reach)       n  neither
//
// A path's length is counted in UTF-16 units (Swift counts characters): paths are a's and b's, where the two agree.
class LinesTree(val road: LinesRoad) {
    val DEPTH: Int get() = road.DEPTH
    val WRITTEN: Int get() = road.WRITTEN

    data class Tally(val h: Int, val f: Int, val r: Int, val n: Int, val last: Char)

    /**
     * lines: how many show; broken: how many of those are broken; floods, reaches; last: the latest loss ('f', 'r' or
     * none); mud: how deep in the flood the walker stands, 0 to 4; whole: four lines and none broken.
     */
    data class Frame(val lines: Int, val broken: Int, val floods: Int, val reaches: Int, val last: Char?, val mud: Int, val whole: Boolean)

    fun clean(p: String?): Boolean {
        if (p == null) return false
        return p.length >= 1 && p.length <= DEPTH && p.all { it == 'a' || it == 'b' }
    }

    /**
     * Every fork these paths pass through, by name, in the order the page's object keeps them (first seen first),
     * since run() sums over them in that order.
     */
    fun seen(paths: List<String>?): List<String> {
        val order = arrayListOf(""); val set = hashSetOf("")
        for (p in paths ?: emptyList()) {
            if (!clean(p)) continue
            for (k in 1..p.length) {
                val s = p.substring(0, k)
                if (set.add(s)) order.add(s)
            }
        }
        return order
    }

    /** The letter on the branch that leads to a fork. */
    fun mark(path: String, tags: String): Char =
        if (path.length <= WRITTEN) tagOf(tags, index(path)) else (road.mark(path) ?: 'n')

    /** What the answers along a path came to. */
    fun tally(path: String, tags: String): Tally {
        var h = 0; var f = 0; var r = 0; var n = 0; var last = 'n'
        for (k in 1..path.length) {
            val c = mark(path.substring(0, k), tags)
            when (c) {
                'h' -> h += 1
                'f' -> { f += 1; last = c }
                'r' -> { r += 1; last = c }
                else -> n += 1
            }
        }
        return Tally(h = h, f = f, r = r, n = n, last = last)
    }

    /** The frame after the answers along a path. */
    fun frame(path: String, tags: String): Frame {
        var lines = 0; var broken = 0; var floods = 0; var reaches = 0; var last: Char? = null; var mud = 0
        for (k in 1..path.length) {
            when (mark(path.substring(0, k), tags)) {
                'h' -> { broken = 0; lines = minOf(4, lines + 1); mud = maxOf(0, mud - 1) }
                'f' -> {
                    floods += 1; last = 'f'; mud = minOf(4, mud + 1)
                    if (lines != 0) { lines -= 1; broken = minOf(broken, lines) }
                }
                'r' -> {
                    reaches += 1; last = 'r'
                    if (lines - broken > 0) broken += 1
                }
                else -> {}
            }
        }
        return Frame(lines = lines, broken = broken, floods = floods, reaches = reaches, last = last, mud = mud,
                     whole = lines == 4 && broken == 0)
    }

    /** What a finished way through comes to: kept, mostly, short, flood or reach. */
    fun reading(path: String, tags: String): String {
        val F = frame(path, tags); val lost = F.floods + F.reaches
        if (F.whole) return if (lost != 0) "mostly" else "kept"
        if (lost == 0) return "short"
        return if (F.floods > F.reaches) "flood" else if (F.reaches > F.floods) "reach" else if (F.last == 'f') "flood" else "reach"
    }

    private fun hash(path: String, salt: String = ""): Double = LinesRoad.h(path + salt).toDouble() / 4294967296.0

    fun deepest(paths: List<String>?): Int {
        var deep = 0
        for (p in paths ?: emptyList()) if (clean(p)) deep = maxOf(deep, p.length)
        return deep
    }

    /** The trunk's length for a tree that should stand `height` tall. */
    fun fit(paths: List<String>?, height: Double): Double {
        val deep = deepest(paths); val r = ratio(deep)
        return height * (1 - r) / (1 - LinesJs.pow(r, deep.toDouble() + 1.3))
    }

    /** How much branch the tree carries for its height. */
    fun run(paths: List<String>?, tags: String?): Double {
        val S = seen(paths); val deep = deepest(paths); val r = ratio(deep)
        var sum = 1.0
        for (j in S) {
            if (j.isEmpty()) continue
            val c = mark(j, tags ?: "")
            sum += LinesJs.pow(r, j.length.toDouble()) * (if (c == 'f') SAG else if (c == 'r') LONG else 1.0)
        }
        return sum * (1 - r) / (1 - LinesJs.pow(r, deep.toDouble() + 1.3))
    }

    fun real(paths: List<String>?, tags: String?): Double = run(paths, tags) / REAL_PER

    /**
     * The tree as SVG path data: four pens of wood, the leaves, the blots, the tip (a Pair: x, y), the count of
     * branches.
     */
    data class Layout(
        var wood: List<String> = listOf("", "", "", ""),
        var leaf: String = "",
        var blot: String = "",
        var tip: Pair<Double, Double>? = null,
        var edges: Int = 0,
    )

    /**
     * paths: the ways walked; t: seconds, for the sway (0 holds it still); amp: how far it sways; x, y: the foot of
     * the trunk; len: the trunk's length; crown: how many forks it goes on past a finished way (0 to 3); push: extra
     * turn for each level, from the hand; at: the fork whose place to report.
     */
    fun layout(paths: List<String>?, tags: String?, t: Double = 0.0, amp: Double = 0.0, x: Double, y: Double, len: Double,
               crown: Int = 0, push: List<Double> = emptyList(), at: String? = null): Layout {
        val S = seen(paths).toHashSet(); val tg = tags ?: ""; val L0 = len
        val deep = deepest(paths); val Rr = ratio(deep); val Aa = angle(deep); val UP = if (deep > 8) 0.16 else 0.0
        val wood = Array(4) { StringBuilder() }
        val leaf = StringBuilder(); val blot = StringBuilder()
        var tip: Pair<Double, Double>? = null
        var edges = 0
        fun f2(v: Double): String = LinesJs.num(v, 2)
        fun pushAt(depth: Int): Double {
            if (push.isEmpty()) return 0.0
            val v = push[minOf(depth, push.size - 1)]
            return if (v.isNaN()) 0.0 else v
        }
        fun turnOf(depth: Int, health: Double): Double =
            amp * (1 + 1.5 * (1 - health)) * sway(t, minOf(depth, 9)) + pushAt(depth)
        fun leafAt(x: Double, y: Double, dir: Double, len: Double, side: Int) {
            val a = dir + side.toDouble() * 1.05; val l = len * 0.32
            leaf.append("M").append(f2(x)).append(" ").append(f2(y)).append("l").append(f2(LinesJs.sin(a) * l)).append(" ").append(f2(-LinesJs.cos(a) * l))
        }
        fun blotAt(x: Double, y: Double, r: Double) {
            blot.append("M" + f2(x - r) + " " + f2(y) + "a" + f2(r) + " " + f2(r) + " 0 1 0 " + f2(2 * r)
                + " 0a" + f2(r) + " " + f2(r) + " 0 1 0 " + f2(-2 * r) + " 0")
        }
        // a bud: the answer not given at a fork
        fun bud(depth: Int, x: Double, y: Double, dir: Double, c: Int) {
            val l = L0 * LinesJs.pow(Rr, (depth + 1).toDouble()) * 0.3; val a = dir + (if (c != 0) 1.0 else -1.0) * Aa
            wood[band(depth + 1, deep)].append("M" + f2(x) + " " + f2(y) + "l" + f2(LinesJs.sin(a) * l) + " " + f2(-LinesJs.cos(a) * l))
        }
        fun crownOf(path: String, depth: Int, x: Double, y: Double, dir: Double, health: Double, left: Int) {
            if (left <= 0) return
            for (c in 0..1) {
                val j = path + (if (c != 0) "b" else "a"); val side = if (c != 0) 1 else -1
                if (health < 0.5 && hash(j) < 0.45) continue
                val len = L0 * LinesJs.pow(Rr, (depth + 1).toDouble()) * (0.85 + 0.3 * hash(j, "l"))
                val a = dir + side.toDouble() * Aa * (0.85 + 0.4 * hash(j, "a")) + turnOf(depth + 1, health) +
                    (if (health < 0.5) side.toDouble() * 0.5 else 0.0)
                val ex = x + LinesJs.sin(a) * len; val ey = y - LinesJs.cos(a) * len
                wood[3].append("M" + f2(x) + " " + f2(y) + "L" + f2(ex) + " " + f2(ey))
                if (health >= 0.75) leafAt(ex, ey, a, len * 1.6, side)
                crownOf(j, depth + 1, ex, ey, a, health, left - 1)
            }
        }
        fun grow(path: String, depth: Int, x: Double, y: Double, dir: Double, health: Double) {
            for (c in 0..1) {
                val j = path + (if (c != 0) "b" else "a")
                if (j !in S) { bud(depth, x, y, dir, c); continue }
                edges += 1
                val tag = mark(j, tg); val side = if (c != 0) 1.0 else -1.0; val d1 = depth + 1
                val h2 = if (tag == 'h') smin(1.0, health + 0.3) else if (tag == 'n') health else health * 0.5
                var len = L0 * LinesJs.pow(Rr, d1.toDouble())
                val turn = side * Aa * (1 + 0.2 * (1 - h2)) + turnOf(d1, h2) - UP * dir
                var a = dir + turn
                val b = band(d1, deep)
                val ex: Double; val ey: Double
                if (tag == 'f') {   // sags, and drips from its end
                    a += side * 0.42 * Aa / A; len *= SAG
                    ex = x + LinesJs.sin(a) * len; ey = y - LinesJs.cos(a) * len
                    wood[b].append("M" + f2(x) + " " + f2(y) + "Q" + f2((x + ex) / 2) + " " + f2((y + ey) / 2 + len * 0.24)
                        + " " + f2(ex) + " " + f2(ey))
                    wood[3].append("M" + f2(ex) + " " + f2(ey) + "v" + f2(len * (0.2 + 0.25 * hash(j, "d"))))
                } else if (tag == 'r') {   // runs long, and snaps short of its end
                    a = dir + turn * 0.5; len *= LONG
                    ex = x + LinesJs.sin(a) * len; ey = y - LinesJs.cos(a) * len
                    val bx = x + LinesJs.sin(a) * len * 0.72; val by = y - LinesJs.cos(a) * len * 0.72; val sa = a + side * 0.7; val sl = len * 0.2
                    wood[b].append("M" + f2(x) + " " + f2(y) + "L" + f2(bx) + " " + f2(by))
                    wood[b].append("M" + f2(ex - LinesJs.sin(sa) * sl) + " " + f2(ey + LinesJs.cos(sa) * sl) + "L" + f2(ex) + " " + f2(ey))
                } else {
                    ex = x + LinesJs.sin(a) * len; ey = y - LinesJs.cos(a) * len
                    wood[b].append("M" + f2(x) + " " + f2(y) + "L" + f2(ex) + " " + f2(ey))
                }
                if (h2 >= 0.75) {
                    leafAt(ex, ey, a, len, side.toInt())
                    if (tag == 'h') leafAt(x + (ex - x) * 0.55, y + (ey - y) * 0.55, a, len, -side.toInt())
                }
                if (h2 < 0.5) {
                    blotAt(x + (ex - x) * (0.35 + 0.4 * hash(j)), y + (ey - y) * (0.35 + 0.4 * hash(j)) + (if (tag == 'f') len * 0.1 else 0.0),
                           len * 0.06 + L0 * 0.012)
                }
                if (j == at) tip = Pair(ex, ey)
                if (d1 < DEPTH) grow(j, d1, ex, ey, a, h2)
                else crownOf(j, d1, ex, ey, a, h2, crown)
            }
        }
        val lean = amp * 0.6 * sway(t, 0) + pushAt(0); val tx = x + LinesJs.sin(lean) * L0; val ty = y - LinesJs.cos(lean) * L0
        wood[0].append("M" + f2(x) + " " + f2(y) + "L" + f2(tx) + " " + f2(ty))
        if (at == "") tip = Pair(tx, ty)
        grow("", 0, tx, ty, lean, 1.0)
        return Layout(wood = wood.map { it.toString() }, leaf = leaf.toString(), blot = blot.toString(), tip = tip, edges = edges)
    }

    companion object {
        const val A = 0.47
        const val R = 0.76
        const val W1 = 0.8
        const val W2 = 1.9
        const val PH = 1.3
        const val SAG = 0.94    // a branch that sags comes up short of a sound one
        const val LONG = 1.32   // and one that reaches runs long
        // the real tree in the gap: 15 m tall, 360 m of branch for each metre of height, borrowed from a 30 m sycamore
        // with 10.8 km of branch; the page calls that a guess
        const val REAL_M = 15.0
        const val REAL_PER = 360.0
        const val REAL_FROM_M = 30.0
        const val REAL_FROM_BRANCH = 10800.0

        // Swift's min and max of two doubles, which keep the first when neither is smaller (NaN, or zeros of two signs)
        private fun smin(x: Double, y: Double): Double = if (y < x) y else x
        private fun smax(x: Double, y: Double): Double = if (y >= x) y else x

        /** The d-th derivative of m(t) = sin(W1 t) + sin(W2 t + PH) / 2, over its largest possible size. */
        fun sway(t: Double, d: Int): Double {
            val q = d.toDouble() * Math.PI / 2; val a = LinesJs.pow(W1, d.toDouble()); val b = 0.5 * LinesJs.pow(W2, d.toDouble())
            return (a * LinesJs.sin(W1 * t + q) + b * LinesJs.sin(W2 * t + PH + q)) / (a + b)
        }

        /** The fork's place in the whole tree, counted as a heap is. */
        fun index(path: String): Long = LinesRoad.number(path)

        fun tagOf(tags: String, i: Long): Char {
            val k = i - 2
            val u = tags.toByteArray(Charsets.UTF_8)
            val c: Int = if (k < 0 || k >= u.size) 32 else u[k.toInt()].toInt() and 0xff
            return if (c == 'h'.code || c == 'f'.code || c == 'r'.code) c.toChar() else 'n'
        }

        fun ratio(deep: Int): Double = smax(R, 1 - 2.2 / (deep + 2).toDouble())
        fun angle(deep: Int): Double = smin(A, A * sqrt(8.0 / (deep + 1).toDouble()))

        /** Which of the four pens a branch is drawn with. */
        fun band(depth: Int, deep: Int): Int {
            if (deep > 8) return minOf(3, floor(4.0 * depth.toDouble() / (deep + 1).toDouble()).toInt())
            return if (depth <= 1) 0 else if (depth <= 3) 1 else if (depth <= 6) 2 else 3
        }
    }
}
