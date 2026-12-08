package com.rossgoodwin.glass.sky

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * You, at the middle of the glass (CLAUDE.md, "You, at the middle of the glass"; the port's map
 * step 5). Ported from the page's ui.js (youRead, youSet, youLay, youDraw), with what they need from
 * tools/runes/self.js (RUNESELF: gather, base, self, lines) and tools/runes/engine.js (RUNES: the grids, rng, generate,
 * encode, decode). The names are the web's, so a diff of one points straight at the other.
 *
 * The rune stands as the visitor stands (voice ruling FC 45): its up goes where straight up lands on the glass by the
 * big ball's lean (Glass.big.tx, ty), squashed by the sine of the screen's lean from flat, and the half further from
 * the eye (by which way the screen faces, Glass.uzs) is drawn dashed and fainter. A heading never turns it. No pointer,
 * clock or reading moves it (ruling 44). It never fades with the labels.
 *
 * Its size grows from YOU_K times a sign's glyph to a body's glyph at YOU_N by the logarithm of the weighted count of
 * the visitor's runes; it sits by the middle of its ink; a clearing in the glass's ground lies under it (.yc). Its stroke
 * ends and weight come from the visitor's Runes settings. A new rune or a new size fades in over the old (YOU_FADE).
 */

/** A glyph: { g, s: [[from, to, bend]], r: ring, d: dot }, as in engine.js. */
class Rune(@JvmField val g: Char, @JvmField val s: MutableList<IntArray>, @JvmField var r: Int = -1, @JvmField var d: Int = -1)

/** RUNES in tools/runes/engine.js: only what the you-rune needs, line for line. JS's 32-bit integer arithmetic
 *  (Math.imul, >>>) is Kotlin's Int arithmetic; a JS number in 0..2^32 is kept as a Long or a Double. */
object RuneEngine {
    @JvmField val GRIDS = mapOf('a' to intArrayOf(3, 3), 'b' to intArrayOf(3, 4), 'c' to intArrayOf(4, 4))
    const val CENTRE = 99
    const val MAX_LINES = 6

    /** mulberry32 */
    fun rng(seed: Long): () -> Double {
        var t = seed.toInt()
        return {
            t += 0x6D2B79F5
            var x = (t xor (t ushr 15)) * (1 or t)
            x = (x + (x xor (x ushr 7)) * (61 or x)) xor x
            ((x xor (x ushr 14)).toLong() and 0xffffffffL).toDouble() / 4294967296.0
        }
    }
    private fun int(rand: () -> Double, n: Int) = floor(rand() * n).toInt()
    fun xy(g: Char, p: Int): IntArray { val cols = GRIDS.getValue(g)[0]; return intArrayOf(p % cols, p / cols) }
    fun points(g: Char): Int { val G = GRIDS.getValue(g); return G[0] * G[1] }

    private fun angleOk(g: Char, a: Int, b: Int, angles: String): Boolean {
        val A = xy(g, a); val B = xy(g, b); val dx = kotlin.math.abs(A[0] - B[0]); val dy = kotlin.math.abs(A[1] - B[1])
        if (angles == "square") return dx == 0 || dy == 0
        if (angles == "45") return dx == 0 || dy == 0 || dx == dy
        return true
    }
    fun norm(s: IntArray): IntArray = if (s[0] < s[1]) intArrayOf(s[0], s[1], s[2]) else intArrayOf(s[1], s[0], if (s[2] == 0) 0 else 3 - s[2])

    private fun overlaps(g: Char, s: IntArray, t: IntArray): Boolean {
        if (s[0] == t[0] && s[1] == t[1]) return true
        if (s[2] != 0 || t[2] != 0) return false
        val a = xy(g, s[0]); val b = xy(g, s[1]); val c = xy(g, t[0]); val d = xy(g, t[1])
        val ux = b[0] - a[0]; val uy = b[1] - a[1]
        fun cross(p: IntArray) = ux * (p[1] - a[1]) - uy * (p[0] - a[0])
        if (cross(c) != 0 || cross(d) != 0) return false
        fun along(p: IntArray) = ux * (p[0] - a[0]) + uy * (p[1] - a[1])
        val len = ux * ux + uy * uy; val lo = min(along(c), along(d)); val hi = max(along(c), along(d))
        return min(hi, len) - max(lo, 0) > 0
    }
    fun fits(g: Char, strokes: List<IntArray>, s: IntArray): Boolean {
        if (s[0] == s[1]) return false
        for (t in strokes) if (overlaps(g, t, s)) return false
        return true
    }
    private fun touches(strokes: List<IntArray>, s: IntArray): Boolean {
        for (t in strokes) if (t[0] == s[0] || t[0] == s[1] || t[1] == s[0] || t[1] == s[1]) return true
        return false
    }

    /** The settings generate() reads (engine.js): { min, max, grid, angles, joined, curves, rings, dots, mirror }. */
    class Set(val min: Int, val max: Int, val grid: Char, val angles: String, val joined: Boolean, val curves: Double, val rings: Boolean, val dots: Boolean, val mirror: Boolean)

    private fun randomStroke(g: Char, strokes: List<IntArray>, set: Set, rand: () -> Double): IntArray? {
        val n = points(g)
        for (tries in 0 until 60) {
            val a = int(rand, n); val b = int(rand, n)
            if (a == b || !angleOk(g, a, b, set.angles)) continue
            val bend = if (rand() < set.curves) 1 + int(rand, 2) else 0
            val s = norm(intArrayOf(a, b, bend))
            if (!fits(g, strokes, s)) continue
            if (set.joined && strokes.isNotEmpty() && !touches(strokes, s)) continue
            return s
        }
        return null
    }
    private fun mirrorPoint(g: Char, p: Int): Int { val cols = GRIDS.getValue(g)[0]; val c = xy(g, p); return c[1] * cols + (cols - 1 - c[0]) }
    private fun mirrorStroke(g: Char, s: IntArray) = norm(intArrayOf(mirrorPoint(g, s[0]), mirrorPoint(g, s[1]), if (s[2] == 0) 0 else 3 - s[2]))

    private fun tidy(r: Rune): Rune {
        val t = r.s.map { norm(it) }.sortedWith(compareBy<IntArray>({ it[0] }, { it[1] }, { it[2] }))
        r.s.clear(); r.s.addAll(t); return r
    }

    fun generate(set: Set, rand: () -> Double): Rune {
        val g = if (GRIDS.containsKey(set.grid)) set.grid else 'a'
        val lo = max(1, min(set.min, set.max)); val hi = min(MAX_LINES, max(set.min, set.max))
        val want = lo + int(rand, hi - lo + 1); val strokes = ArrayList<IntArray>()
        val own = if (set.mirror) (want + 1) / 2 else want
        for (i in 0 until own) { val s = randomStroke(g, strokes, set, rand); if (s != null) strokes.add(s) }
        if (set.mirror) for (s in strokes.toList()) { val m = mirrorStroke(g, s); if (strokes.size < hi && fits(g, strokes, m)) strokes.add(m) }
        val glyph = Rune(g, strokes); val k = rand()
        if (set.dots && k < 0.35) glyph.d = int(rand, points(g))
        else if (set.rings && k > 0.7) glyph.r = if (rand() < 0.6) CENTRE else int(rand, points(g))
        return tidy(glyph)
    }

    private fun ch(p: Int) = p.toString(36)
    fun encode(r: Rune): String {
        val b = StringBuilder().append(r.g)
        for (s in r.s) b.append(ch(s[0])).append(ch(s[1])).append(s[2])
        if (r.r >= 0) b.append('R').append(if (r.r == CENTRE) "z" else ch(r.r))
        if (r.d >= 0) b.append('D').append(ch(r.d))
        return b.toString()
    }
    private val CODE = Regex("^([abc])((?:[0-9a-f][0-9a-f][012]){1,6})(?:R([0-9a-fz]))?(?:D([0-9a-f]))?$")
    /** null for anything that isn't a well-formed code. */
    fun decode(code: String?): Rune? {
        if (code == null || code.length > 40) return null
        val m = CODE.matchEntire(code) ?: return null
        val g = m.groupValues[1][0]; val n = points(g); val glyph = Rune(g, ArrayList())
        val body = m.groupValues[2]
        var i = 0
        while (i < body.length) {
            val s = intArrayOf(body[i].digitToInt(36), body[i + 1].digitToInt(36), body[i + 2].digitToInt())
            if (s[0] >= n || s[1] >= n || !fits(g, glyph.s, norm(s))) return null
            glyph.s.add(norm(s)); i += 3
        }
        val rg = m.groupValues[3]; val dg = m.groupValues[4]
        if (rg.isNotEmpty()) { glyph.r = if (rg == "z") CENTRE else rg.toInt(36); if (glyph.r != CENTRE && glyph.r >= n) return null }
        if (dg.isNotEmpty()) { glyph.d = dg.toInt(36); if (glyph.d >= n) return null }
        return tidy(glyph)
    }
}

/** RUNESELF in tools/runes/self.js. */
object RuneSelf {
    class Entry(@JvmField val g: Rune, @JvmField var w: Int, @JvmField val from: String)
    private val BASE = RuneEngine.Set(2, 3, 'a', "any", true, 0.0, true, false, false)

    /** gather(get): every save where a page keeps runes the visitor made or chose, each rune once, with its weight. */
    fun gather(get: (String) -> JSONObject?): List<Entry> {
        val out = ArrayList<Entry>(); val seen = HashMap<String, Entry>()
        fun add(g: Rune?, w: Int, from: String) {
            if (g == null || g.s.isEmpty()) return
            val c = RuneEngine.encode(g); val e = seen[c]; if (e != null) { e.w = max(e.w, w); return }
            val n = Entry(g, w, from); seen[c] = n; out.add(n)
        }
        fun codes(list: Any?, w: Int, from: String) { if (list is JSONArray) for (i in 0 until list.length()) { val c = list.opt(i); if (c is String) add(RuneEngine.decode(c), w, from) } }
        val rn = get("glass.runes"); codes(rn?.opt("kept"), 2, "runes")
        val pv = get("glass.pavement") ?: get("glass.feast"); codes(pv?.opt("runes"), 1, "pavement")
        val wk = get("glass.walk"); val got = wk?.opt("got")
        if (got is JSONArray) for (i in 0 until got.length()) { val r = got.opt(i); if (r is JSONArray) { val c = r.opt(1); if (c is String) add(RuneEngine.decode(c), 1, "walk") } }
        val ic = get("glass.icons"); val fig = ic?.opt("fig")
        val FIG = Regex("^[0-8]{2}(?:,[0-8]{2}){0,7}$")
        if (fig is JSONArray) for (i in 0 until fig.length()) {   // Figure's runes: strokes on a three by three grid ("03,14")
            val c = fig.opt(i); if (c !is String || !FIG.matches(c)) continue
            add(Rune('a', c.split(',').map { intArrayOf(it[0].digitToInt(), it[1].digitToInt(), 0) }.toMutableList()), 1, "figure")
        }
        return out
    }

    fun base(seed: Long): Rune = RuneEngine.generate(BASE, RuneEngine.rng(seed and 0xffffffffL))
    private fun tie(seed: Long, s: String): Double {
        var h = seed.toInt()
        for (c in s) h = (h xor c.code) * -1640531535   // Math.imul(h ^ c, 2654435761)
        return ((h.toLong() and 0xffffffffL) ushr 8).toDouble() / 16777216.0
    }
    /** mode(): the key with the most weight; on a tie, the first in the order JS's Object.keys gives. */
    private fun <K> mode(tally: Map<K, Int>): K? { var best: K? = null; var bw = -1; for ((k, v) in tally) if (v > bw) { bw = v; best = k }; return best }

    fun self(list: List<Entry>, seed: Long): Rune {
        val all = listOf(Entry(base(seed), 1, "base")) + list
        if (all.size == 1) return all[0].g
        val grids = LinkedHashMap<Char, Int>(); for (e in all) grids[e.g.g] = (grids[e.g.g] ?: 0) + e.w   // letters: insertion order, as Object.keys
        val G = mode(grids)!!; val mine = all.filter { it.g.g == G }
        var W = 0; var lines = 0; var rw = 0; var dw = 0
        val score = LinkedHashMap<String, Int>()   // "0.1.0": not array indices, so insertion order
        val ring = java.util.TreeMap<Int, Int>(); val dot = java.util.TreeMap<Int, Int>()   // integer keys: Object.keys lists them ascending
        for (e in mine) {
            W += e.w; lines += e.w * e.g.s.size
            for (s in e.g.s) { val k = "${s[0]}.${s[1]}.${s[2]}"; score[k] = (score[k] ?: 0) + e.w }
            if (e.g.r >= 0) { rw += e.w; ring[e.g.r] = (ring[e.g.r] ?: 0) + e.w }
            if (e.g.d >= 0) { dw += e.w; dot[e.g.d] = (dot[e.g.d] ?: 0) + e.w }
        }
        val want = max(1, min(RuneEngine.MAX_LINES, jsRound(lines.toDouble() / W))); val out = Rune(G, ArrayList())
        val order = score.keys.sortedWith { a, b -> java.lang.Double.compare(score[b]!! + 0.01 * tie(seed, b), score[a]!! + 0.01 * tie(seed, a)) }   // stable, as V8's sort
        for (k in order) {
            if (out.s.size >= want) break
            val s = k.split('.').map { it.toInt() }.toIntArray()
            val next = Rune(G, (out.s + listOf(s)).toMutableList())
            if (RuneEngine.decode(RuneEngine.encode(next)) != null) out.s.add(s)   // decode refuses a line that lies along another
        }
        if (rw * 2 >= W) out.r = mode(ring)!!
        if (dw * 2 >= W) out.d = mode(dot)!!
        return RuneEngine.decode(RuneEngine.encode(out)) ?: all[0].g
    }
    private fun jsRound(x: Double) = floor(x + 0.5).toInt()

    /** lines(g): the strokes as polylines in a 100 by 100 box, as RUNES.draw lays them. */
    fun lines(g: Rune): List<List<DoubleArray>> {
        val G = RuneEngine.GRIDS.getValue(g.g); val cols = G[0]; val rows = G[1]; val step = 60.0 / max(cols - 1, rows - 1)
        val x0 = 50 - step * (cols - 1) / 2; val y0 = 50 - step * (rows - 1) / 2; val out = ArrayList<List<DoubleArray>>()
        fun at(p: Int) = doubleArrayOf(x0 + (p % cols) * step, y0 + (p / cols) * step)
        for (s in g.s) {
            val a = at(s[0]); val b = at(s[1])
            if (s[2] == 0) { out.add(listOf(a, b)); continue }
            val side = if (s[2] == 1) 1 else -1
            val c = doubleArrayOf((a[0] + b[0]) / 2 - (b[1] - a[1]) * 0.42 * side, (a[1] + b[1]) / 2 + (b[0] - a[0]) * 0.42 * side)
            out.add((0..12).map { k -> val t = k / 12.0; val u = 1 - t; doubleArrayOf(u * u * a[0] + 2 * u * t * c[0] + t * t * b[0], u * u * a[1] + 2 * u * t * c[1] + t * t * b[1]) })
        }
        if (g.r >= 0) { val c0 = if (g.r == RuneEngine.CENTRE) doubleArrayOf(50.0, 50.0) else at(g.r); out.add((0..32).map { k -> doubleArrayOf(c0[0] + step * 0.5 * kotlin.math.cos(k / 32.0 * 2 * Math.PI), c0[1] + step * 0.5 * kotlin.math.sin(k / 32.0 * 2 * Math.PI)) }) }
        if (g.d >= 0) { val d = at(g.d); out.add(listOf(doubleArrayOf(d[0] - 3, d[1] - 3), doubleArrayOf(d[0] + 3, d[1] - 3), doubleArrayOf(d[0] + 3, d[1] + 3), doubleArrayOf(d[0] - 3, d[1] + 3), doubleArrayOf(d[0] - 3, d[1] - 3))) }
        return out
    }
}

/** The you-rune on the glass: youRead, youSet, youLay, youDraw. */
class You {
    companion object {
        const val YOU_K = 0.75        // its size at the start, as a share of a sign glyph's
        const val YOU_N = 150         // the weighted count of runes that reaches the ceiling, a body's glyph
        const val YOU_FADE = 2600L    // how long a new rune or a new size takes to come in
        const val GHOST = 0.5f        // the copy under the pen while the rune traces itself (see heavy)
        const val SEED = "glass.you"
    }

    /** One layer: the rune read (youRead) and, once laid (youLay), its strokes on the glass's scale. */
    class Layer(@JvmField val l: List<List<DoubleArray>>, @JvmField val w: Double, @JvmField val t: Double, @JvmField val ends: String) {
        @JvmField var g: List<List<DoubleArray>>? = null   // across to its right, and up, in units of the glass, centred by its ink
        @JvmField var h = 1.0                               // half its height
        @JvmField var sw = 1.0                              // its stroke's width
        @JvmField var near: List<FloatArray> = emptyList()  // youDraw's pieces, [x0, y0, x1, y1], toward the eye
        @JvmField var far: List<FloatArray> = emptyList()   // and further from it (.yf)
    }

    @JvmField var you: Layer? = null       // WS.you
    @JvmField var old: Layer? = null       // WS.youOld, fading out under it
    @JvmField var code: String? = null      // WS.youCode
    @JvmField var since = 0L               // when the last new one began to come in
    @JvmField var n = 0                     // the weighted count read
    @JvmField var r = 0.0                   // the clearing's radius (.yc)
    private var up = doubleArrayOf(0.0, -1.0)   // WS.youUp: which way up lands; flat, it keeps the last one it had
    private var laid = ""

    /**
     * youRead and youSet: read the rune from the records (get: a record parsed, or null) and the seed, and if it changed
     * since the last read, the new one comes in over the old over YOU_FADE (at once the first time, or with calm).
     * seed: the page's (glass.you); when the page has none yet, the caller passes one of the app's own.
     */
    fun set(get: (String) -> JSONObject?, seed: Long, now: Long, calm: Boolean): Boolean {
        val rn = get("glass.runes"); val st = rn?.optJSONObject("set")
        val list = RuneSelf.gather(get); var c = 0; for (e in list) c += e.w
        val g = RuneSelf.self(list, seed)
        val e0 = st?.optString("ends", "") ?: ""; val ends = if (e0 == "square" || e0 == "angled" || e0 == "round") e0 else "square"
        val wv = st?.opt("weight")   // isFinite(set.weight): a number, a string of one, or null (as 0); anything else falls to 6
        val wd = if (wv == JSONObject.NULL) 0.0 else (wv as? Number)?.toDouble() ?: (wv as? String)?.trim()?.let { if (it.isEmpty()) 0.0 else it.toDoubleOrNull() } ?: (wv as? Boolean)?.let { if (it) 1.0 else 0.0 }
        val w = if (wd != null && wd.isFinite()) max(3.0, min(10.0, wd)) else 6.0
        val t = min(1.0, ln(1.0 + c) / ln(1.0 + YOU_N))
        val k = RuneEngine.encode(g) + ends + jsNum(w) + ":" + c
        if (k == code) return false
        val first = you == null
        code = k; n = c
        old = if (first || calm) null else you
        you = Layer(RuneSelf.lines(g), w, t, ends); since = now; laid = ""
        return true
    }
    private fun jsNum(v: Double) = if (v == floor(v)) v.toLong().toString() else v.toString()

    /** How far the new one has come in, 0 to 1 (opacity ease-in-out over YOU_FADE). The old one goes as it comes. */
    fun mix(now: Long): Float = if (old == null) 1f else Picture.ease((now - since).toDouble() / YOU_FADE).toFloat()
    fun moving(now: Long) = old != null && now - since < YOU_FADE + 100
    /** Past the fade, the old one is let go (youSet's timeout). */
    fun settle(now: Long) { if (old != null && now - since >= YOU_FADE + 100) { old = null; laid = "" } }

    /**
     * youLay: each layer at its size and centred by the middle of its ink, its stroke by the weight left on the Runes page,
     * and the clearing under it. f: a sign glyph's size (#you-f, .zs), fg: a body glyph's (#you-fg, .zg).
     */
    fun lay(f: Double, fg: Double) {
        val key = "$f:$fg"; if (key == laid) return; laid = key
        fun put(Y: Layer?): Double {
            if (Y == null) return 0.0
            val size = YOU_K * f + (fg - YOU_K * f) * Y.t   // from a little under a sign's glyph to a body's, never past it
            var x0 = 1e9; var y0 = 1e9; var x1 = -1e9; var y1 = -1e9
            for (line in Y.l) for (q in line) { x0 = min(x0, q[0]); y0 = min(y0, q[1]); x1 = max(x1, q[0]); y1 = max(y1, q[1]) }
            val k = size / max(30.0, max(x1 - x0, y1 - y0)); val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2   // a lone short line keeps the scale of a whole grid
            Y.g = Y.l.map { line -> line.map { q -> doubleArrayOf((q[0] - cx) * k, (cy - q[1]) * k) } }
            Y.sw = f * (0.06 + 0.006 * Y.w)
            Y.h = max(1.0, (y1 - y0) * k / 2)
            return Y.h
        }
        val half = max(put(you), put(old))
        r = max(half * 2, YOU_K * f) * 0.95 + 2
    }

    /**
     * youDraw: the ball's lean (tx, ty: where straight up lands across and up the screen, its length the sine of the
     * screen's lean from flat) gives the rune's up on the glass, and which way the screen faces (uzs) its depth. Its
     * right lies square across its up. Each piece in quarters, so a long stroke can run from the near half into the far.
     */
    fun draw(tx: Double, ty: Double, uzs: Double) {
        val x = tx; val y = -ty; val m = min(1.0, sqrt(x * x + y * y)); val uz = uzs * sqrt(max(0.0, 1 - m * m))
        if (m > 0.05) up = doubleArrayOf(x / m, y / m)
        val rx = -up[1]; val ry = up[0]; val s = max(0.06, m)
        fun put(Y: Layer?) {
            val G = Y?.g ?: return
            val near = ArrayList<FloatArray>(); val far = ArrayList<FloatArray>()
            for (line in G) for (i in 1 until line.size) for (j in 0 until 4) {
                val p0 = line[i - 1]; val p1 = line[i]; val t0 = j / 4.0; val t1 = (j + 1) / 4.0
                val a0 = p0[0] + (p1[0] - p0[0]) * t0; val a1 = p0[1] + (p1[1] - p0[1]) * t0
                val b0 = p0[0] + (p1[0] - p0[0]) * t1; val b1 = p0[1] + (p1[1] - p0[1]) * t1
                val dz = uz * (a1 + b1) / 2 / Y.h   // toward the eye, from -1 to 1
                val seg = floatArrayOf((500 + a0 * rx + a1 * s * up[0]).toFloat(), (500 + a0 * ry + a1 * s * up[1]).toFloat(),
                    (500 + b0 * rx + b1 * s * up[0]).toFloat(), (500 + b0 * ry + b1 * s * up[1]).toFloat())
                if (dz < -0.2) far.add(seg) else near.add(seg)
            }
            Y.near = near; Y.far = far
        }
        put(you); put(old)
    }

    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fl = Paint(Paint.ANTI_ALIAS_FLAG)

    /** On the canvas, in the glass's 1000 units: the clearing (#you-g), then each layer, near solid and far dashed (.yp, .yf). */
    fun paint(c: Canvas, now: Long) {
        if (you == null) return
        fl.shader = RadialGradient(500f, 500f, max(0.01, r).toFloat(), intArrayOf(Picture.col(Picture.GROUND, 0.82f), Picture.col(Picture.GROUND, 0.82f), Picture.col(Picture.GROUND, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(500f, 500f, r.toFloat(), fl); fl.shader = null
        val k = mix(now)
        val sw = swell != 1.0
        if (sw) { c.save(); c.scale(swell.toFloat(), swell.toFloat(), 500f, 500f) }
        layer(c, old, 1 - k); layer(c, you, k)
        if (sw) c.restore()
    }

    /*
     * The rune dancing (the author, 2026-11-28, for the hypercube, which alone sets these: Hyper.kt). The
     * Runes page's rule for a marked glyph (tools/runes/ui.js, "The dancing"): it never changes shape; it traces its own
     * lines again, one after another, the way a pen would go over them, over a faint copy of itself (0.22), and swells a
     * little as the beat passes (DANCE.lift). trace: the share traced so far, or under 0 for none. The page's turn
     * (DANCE.turn) stays out: the rune stands as the visitor stands (voice ruling FC 45), so nothing but them turns it.
     */
    @JvmField var trace = -1.0
    @JvmField var swell = 1.0
    /** The line's weight as a multiple of its own, and how faint the copy under the pen is. The author (2026-11-28): the
     *  rune was so thin that parts of its line faded out altogether while it danced, so while the hypercube shows the
     *  line is heavier (Hyper.HEAVY, eased in with the graph) and the copy under the pen stands at GHOST, up from the
     *  Runes page's 0.22. At rest, with no music, the rune keeps the page's own weight, since that is the port. */
    @JvmField var heavy = 1.0
    private fun layer(c: Canvas, Y: Layer?, a: Float) {
        if (Y == null || a < 0.003f) return
        st.strokeWidth = (Y.sw * heavy).toFloat()
        st.strokeCap = when (Y.ends) { "round" -> Paint.Cap.ROUND; "angled" -> Paint.Cap.BUTT; else -> Paint.Cap.SQUARE }
        st.strokeJoin = if (Y.ends == "round") Paint.Join.ROUND else Paint.Join.MITER
        // Each piece is its own subpath, as the page's d strings are, so a cap closes every piece alike.
        val tr = trace; val ghost = if (tr >= 0.0) GHOST else 1f   // tracing: the whole rune faint, the traced part over it
        fun path(L: List<FloatArray>, k: Double = 1.0) = Path().apply {
            val n = if (k >= 1.0) L.size else kotlin.math.min(L.size, kotlin.math.ceil(L.size * k).toInt())
            for (i in 0 until n) { val q = L[i]; moveTo(q[0], q[1]); lineTo(q[2], q[3]) }
        }
        st.pathEffect = null; st.color = Picture.col(Picture.CUR, Picture.LINE_A * a * ghost)
        c.drawPath(path(Y.near), st)
        if (tr >= 0.0) { st.color = Picture.col(Picture.CUR, Picture.LINE_A * a); c.drawPath(path(Y.near, tr), st) }
        if (Y.far.isNotEmpty()) {
            st.pathEffect = DashPathEffect(floatArrayOf(1.6f, 1.4f), 0f); st.color = Picture.col(Picture.CUR, Picture.LINE_A * 0.6f * a * ghost)
            c.drawPath(path(Y.far), st)
            if (tr >= 0.0) { st.color = Picture.col(Picture.CUR, Picture.LINE_A * 0.6f * a); c.drawPath(path(Y.far, tr), st) }
            st.pathEffect = null
        }
    }
}
