package com.rossgoodwin.glass.core.runes

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/*
 * The rune engine: glyphs of a few lines between the points of a small grid, with no drawing framework, so its tests
 * run on any JVM. Ported from Glass for iOS (GlassCore's Rune.swift) and twin-tested against the page's own answers
 * (core/src/test/resources/twins/runes.json).
 *
 * A rune is a grid, up to six strokes, an optional ring and an optional dot. A stroke runs between two point numbers
 * (row by row from the top left) and bends 0 (straight), 1 or 2 (an arc bulging to one side or the other). A ring sits
 * on a point or on the grid's middle (Rune.CENTRE); a dot on a point; -1 means none. Every rune has a short text code
 * (code, Rune.decode), which is what gets kept on the phone.
 *
 * The glass draws the user's rune with its own small copy of the generator (sky/You.kt's RuneEngine); the app's
 * RuneEngineTwinTest holds the two equal.
 *
 * Porting notes, for anyone changing this: every function draws from the generator in exactly the original's order,
 * including draws whose result goes unused, so the same seed gives the same rune everywhere. Ties go the original's
 * way: a ring's or dot's place by lowest point, a grid by first seen, sorts kept stable.
 */

enum class RuneGrid(val raw: Char, val cols: Int, val rows: Int) {
    A('a', 3, 3), B('b', 3, 4), C('c', 4, 4);

    val points: Int get() = cols * rows
    fun x(p: Int) = p % cols
    fun y(p: Int) = p / cols

    companion object {
        fun of(c: Char): RuneGrid? = entries.firstOrNull { it.raw == c }
    }
}

enum class RuneAngles(val raw: String) {
    ANY("any"), FORTY_FIVE("45"), SQUARE("square");

    companion object {
        fun of(s: String?): RuneAngles? = entries.firstOrNull { it.raw == s }
    }
}

/** A stroke between two points of the grid. bend is 0 (straight), 1 or 2. */
data class RuneStroke(val from: Int, val to: Int, val bend: Int) {
    /** The same stroke written low point first (a bend flips side when the ends swap). */
    val normal: RuneStroke get() = if (from < to) this else RuneStroke(to, from, if (bend == 0) 0 else 3 - bend)
}

/** How the engine draws new runes: the builder's settings. curves is the chance, 0 to 1, that a stroke bends. */
data class RuneSettings(
    val min: Int = 2, val max: Int = 3, val grid: RuneGrid = RuneGrid.A, val angles: RuneAngles = RuneAngles.ANY,
    val joined: Boolean = false, val curves: Double = 0.0, val rings: Boolean = true, val dots: Boolean = false,
    val mirror: Boolean = false,
)

/** mulberry32: a small seeded generator, so a sheet of runes can be drawn again from its seed. The seed is 32 bits. */
class RuneRandom(seed: Long) {
    private var t = seed.toInt()

    /** The next number in [0, 1). */
    fun next(): Double {
        t += 0x6D2B79F5
        var x = (t xor (t ushr 15)) * (1 or t)
        x = (x + (x xor (x ushr 7)) * (61 or x)) xor x
        return ((x xor (x ushr 14)).toLong() and 0xffffffffL).toDouble() / 4294967296.0
    }

    /** floor(next() * n), as the original takes a whole number (n may be 0 or less; the draw still happens). */
    fun int(n: Int): Int = floor(next() * n).toInt()
}

data class RuneTraits(val lines: Int, val diagonal: Boolean, val curve: Boolean, val joined: Boolean, val ring: Boolean, val dot: Boolean)

data class RuneTally(val n: Int = 0, val lines: Int = 0, val diagonal: Int = 0, val joined: Int = 0, val ring: Int = 0, val dot: Int = 0, val curve: Int = 0)

data class Rune(val grid: RuneGrid, val strokes: List<RuneStroke>, val ring: Int = -1, val dot: Int = -1) {

    /** Strokes written low point first and in order, so one rune has one code. */
    fun tidied(): Rune = copy(strokes = strokes.map { it.normal }.sortedWith(compareBy({ it.from }, { it.to }, { it.bend })))

    /** The rune's short text code, e.g. "a041152Rz". */
    val code: String
        get() {
            val b = StringBuilder().append(grid.raw)
            for (s in strokes) b.append(ch(s.from)).append(ch(s.to)).append(s.bend)
            if (ring >= 0) b.append('R').append(if (ring == CENTRE) "z" else ch(ring))
            if (dot >= 0) b.append('D').append(ch(dot))
            return b.toString()
        }

    val traits: RuneTraits
        get() {
            var diagonal = false; var curve = false
            for (s in strokes) {
                if (grid.x(s.from) != grid.x(s.to) && grid.y(s.from) != grid.y(s.to)) diagonal = true
                if (s.bend != 0) curve = true
            }
            // joined: every stroke reachable from the first through shared end points
            val reached = arrayListOf(0); var i = 0
            while (i < reached.size) {
                for (j in strokes.indices) if (j !in reached && reached[i] < strokes.size && touches(listOf(strokes[reached[i]]), strokes[j])) reached.add(j)
                i++
            }
            return RuneTraits(strokes.size, diagonal, curve, reached.size == strokes.size, ring >= 0, dot >= 0)
        }

    companion object {
        const val CENTRE = 99
        const val MAX_LINES = 6

        private fun ch(p: Int) = p.toString(36)

        // ------------------------------------------------------------ the rules a stroke has to keep

        internal fun angleOK(g: RuneGrid, a: Int, b: Int, angles: RuneAngles): Boolean {
            val dx = abs(g.x(a) - g.x(b)); val dy = abs(g.y(a) - g.y(b))
            return when (angles) {
                RuneAngles.SQUARE -> dx == 0 || dy == 0
                RuneAngles.FORTY_FIVE -> dx == 0 || dy == 0 || dx == dy
                RuneAngles.ANY -> true
            }
        }

        /** Two straight strokes that lie along each other for more than a point read as one, so they clash. */
        internal fun overlaps(g: RuneGrid, s: RuneStroke, t: RuneStroke): Boolean {
            if (s.from == t.from && s.to == t.to) return true
            if (s.bend != 0 || t.bend != 0) return false
            val ax = g.x(s.from); val ay = g.y(s.from)
            val ux = g.x(s.to) - ax; val uy = g.y(s.to) - ay
            fun cross(p: Int) = ux * (g.y(p) - ay) - uy * (g.x(p) - ax)
            if (cross(t.from) != 0 || cross(t.to) != 0) return false
            fun along(p: Int) = ux * (g.x(p) - ax) + uy * (g.y(p) - ay)
            val len = ux * ux + uy * uy
            val lo = minOf(along(t.from), along(t.to)); val hi = maxOf(along(t.from), along(t.to))
            return minOf(hi, len) - maxOf(lo, 0) > 0
        }

        internal fun fits(g: RuneGrid, strokes: List<RuneStroke>, s: RuneStroke): Boolean {
            if (s.from == s.to) return false
            return strokes.none { overlaps(g, it, s) }
        }

        internal fun touches(strokes: List<RuneStroke>, s: RuneStroke): Boolean =
            strokes.any { it.from == s.from || it.from == s.to || it.to == s.from || it.to == s.to }

        internal fun randomStroke(g: RuneGrid, strokes: List<RuneStroke>, set: RuneSettings, rand: RuneRandom): RuneStroke? {
            val n = g.points
            repeat(60) {
                val a = rand.int(n); val b = rand.int(n)
                if (a == b || !angleOK(g, a, b, set.angles)) return@repeat
                val bend = if (rand.next() < set.curves) 1 + rand.int(2) else 0
                val s = RuneStroke(a, b, bend).normal
                if (!fits(g, strokes, s)) return@repeat
                if (set.joined && strokes.isNotEmpty() && !touches(strokes, s)) return@repeat
                return s
            }
            return null
        }

        private fun mirrorPoint(g: RuneGrid, p: Int) = g.y(p) * g.cols + (g.cols - 1 - g.x(p))
        private fun mirrorStroke(g: RuneGrid, s: RuneStroke) =
            RuneStroke(mirrorPoint(g, s.from), mirrorPoint(g, s.to), if (s.bend == 0) 0 else 3 - s.bend).normal

        // ------------------------------------------------------------ drawing new runes

        /** One rune from the settings. */
        fun generate(set: RuneSettings, rand: RuneRandom): Rune {
            val g = set.grid
            val lo = maxOf(1, minOf(set.min, set.max)); val hi = minOf(MAX_LINES, maxOf(set.min, set.max))
            val want = lo + rand.int(hi - lo + 1)
            val strokes = ArrayList<RuneStroke>()
            val own = if (set.mirror) ceil(want / 2.0).toInt() else want
            for (i in 0 until maxOf(0, own)) randomStroke(g, strokes, set, rand)?.let { strokes.add(it) }
            if (set.mirror) for (s in strokes.toList()) {
                val m = mirrorStroke(g, s)
                if (strokes.size < hi && fits(g, strokes, m)) strokes.add(m)
            }
            var ring = -1; var dot = -1
            val k = rand.next()
            if (set.dots && k < 0.35) dot = rand.int(g.points)
            else if (set.rings && k > 0.7) ring = if (rand.next() < 0.6) CENTRE else rand.int(g.points)
            return Rune(g, strokes, ring, dot).tidied()
        }

        private val STEPS = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))

        /** A near relative: one or two small changes. Used to draw "more like the ones kept". */
        fun mutate(parent: Rune, set: RuneSettings, rand: RuneRandom): Rune {
            val g = parent.grid; val n = g.points; val cols = g.cols; val rows = g.rows
            val parentCode = parent.code
            repeat(40) {
                val strokes = parent.strokes.toMutableList()
                var ring = parent.ring; val dot = parent.dot
                val edits = 1 + (if (rand.next() < 0.3) 1 else 0)
                var ok = true
                var e = 0
                while (e < edits && ok) {
                    e++
                    val roll = rand.next(); val i = rand.int(strokes.size)
                    if (roll < 0.45 && strokes.isNotEmpty()) {            // move one end to a neighbouring point
                        val end = rand.int(2); val p = if (end == 0) strokes[i].from else strokes[i].to
                        val step = STEPS[rand.int(4)]
                        val x = g.x(p) + step[0]; val y = g.y(p) + step[1]
                        if (x < 0 || y < 0 || x >= cols || y >= rows) { ok = false; break }
                        val s = (if (end == 0) strokes[i].copy(from = y * cols + x) else strokes[i].copy(to = y * cols + x)).normal
                        val rest = strokes.toMutableList().also { it.removeAt(i) }
                        if (!angleOK(g, s.from, s.to, set.angles) || !fits(g, rest, s)) { ok = false; break }
                        strokes[i] = s
                    } else if (roll < 0.65 && strokes.isNotEmpty()) {     // swap a stroke for a new one
                        val rest = strokes.toMutableList().also { it.removeAt(i) }
                        val s = randomStroke(g, rest, set, rand)
                        if (s == null) { ok = false; break }
                        strokes[i] = s
                    } else if (roll < 0.8 && strokes.size < MAX_LINES) {  // one more
                        val s = randomStroke(g, strokes, set, rand)
                        if (s == null) { ok = false; break }
                        strokes.add(s)
                    } else if (roll < 0.95 && strokes.size > 1) {         // one fewer
                        strokes.removeAt(i)
                    } else if (set.rings && dot < 0) {                    // ring on or off
                        ring = if (ring >= 0) -1 else (if (rand.next() < 0.6) CENTRE else rand.int(n))
                    } else {
                        ok = false
                    }
                }
                if (ok && strokes.isNotEmpty()) {
                    val tidy = Rune(g, strokes, ring, dot).tidied()
                    if (tidy.code != parentCode) return tidy
                }
            }
            return generate(set, rand)
        }

        /** A sheet of distinct runes from one seed, leaving out any whose code is in avoid. */
        fun sheet(set: RuneSettings, seed: Long, count: Int, avoid: Set<String> = emptySet()): List<Rune> {
            val rand = RuneRandom(seed); val out = ArrayList<Rune>(); val seen = HashSet(avoid)
            var tries = 0
            while (out.size < count && tries < count * 60) {
                tries++
                val rune = generate(set, rand); val code = rune.code
                if (rune.strokes.isEmpty() || !seen.add(code)) continue
                out.add(rune)
            }
            return out
        }

        /** A sheet drawn from the runes kept: about three in four are near relatives, the rest are fresh. */
        fun breed(kept: List<Rune>, set: RuneSettings, seed: Long, count: Int): List<Rune> {
            val rand = RuneRandom(seed); val out = ArrayList<Rune>()
            val seen = kept.mapTo(HashSet()) { it.code }
            var tries = 0
            while (out.size < count && tries < count * 60) {
                tries++
                val rune = if (kept.isNotEmpty() && rand.next() < 0.75) mutate(kept[rand.int(kept.size)], set, rand) else generate(set, rand)
                val code = rune.tidied().code
                if (rune.strokes.isEmpty() || !seen.add(code)) continue
                out.add(rune)
            }
            return out
        }

        // ------------------------------------------------------------ the code

        private fun hex(u: Char): Int? = when (u) { in '0'..'9' -> u - '0'; in 'a'..'f' -> u - 'a' + 10; else -> null }

        /** Reads a code back. Null for anything that isn't well formed, so a mangled code can't draw nonsense. */
        fun decode(code: String?): Rune? {
            if (code == null || code.length > 40 || code.isEmpty()) return null
            val g = RuneGrid.of(code[0]) ?: return null
            var i = 1
            val raw = ArrayList<RuneStroke>()
            while (raw.size < 6 && i + 2 < code.length) {
                val a = hex(code[i]) ?: break; val b = hex(code[i + 1]) ?: break
                val bend = when (code[i + 2]) { '0' -> 0; '1' -> 1; '2' -> 2; else -> null } ?: break
                raw.add(RuneStroke(a, b, bend)); i += 3
            }
            if (raw.isEmpty()) return null
            var ringCh: Char? = null; var dotCh: Char? = null
            if (i < code.length && code[i] == 'R') { if (i + 1 >= code.length) return null; ringCh = code[i + 1]; i += 2 }
            if (i < code.length && code[i] == 'D') { if (i + 1 >= code.length) return null; dotCh = code[i + 1]; i += 2 }
            if (i != code.length) return null

            val n = g.points
            val strokes = ArrayList<RuneStroke>()
            for (s in raw) {
                if (s.from >= n || s.to >= n || !fits(g, strokes, s.normal)) return null
                strokes.add(s.normal)
            }
            var ring = -1; var dot = -1
            if (ringCh != null) {
                if (ringCh == 'z') ring = CENTRE else { val v = hex(ringCh); if (v == null || v >= n) return null; ring = v }
            }
            if (dotCh != null) { val v = hex(dotCh); if (v == null || v >= n) return null; dot = v }
            return Rune(g, strokes, ring, dot).tidied()
        }

        // ------------------------------------------------------------ what a set of runes is made of

        fun tally(runes: List<Rune>): RuneTally {
            var lines = 0; var diagonal = 0; var joined = 0; var ring = 0; var dot = 0; var curve = 0
            for (r in runes) {
                val x = r.traits
                lines += x.lines
                if (x.diagonal) diagonal++
                if (x.joined) joined++
                if (x.ring) ring++
                if (x.dot) dot++
                if (x.curve) curve++
            }
            return RuneTally(runes.size, lines, diagonal, joined, ring, dot, curve)
        }
    }
}
