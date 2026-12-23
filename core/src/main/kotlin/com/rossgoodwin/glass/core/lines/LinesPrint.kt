package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSettings
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

// Lines: the print and its frame, ported from the iOS app's GlassCore (which follows the page's own code, in its
// order). It draws nothing: it keeps what the print shows and where everything stands, in the page's own units (CSS
// pixels), frame by frame, on a clock the caller gives. LinesPicture turns a frame into a Pict. The print twin holds
// every picture, line, rune, field pattern and corner here to what the page sets.
//
// The frame: the four lines (LinesTree.frame), the field behind them (LinesBackdrop, LinesField), every picture the
// walker has passed riding the arcs of the field, paler and larger for each fork that showed it, the passage's own
// pictures in rows, runes where a line has faded (the rune engine, unchanged), and the corners.
//
// The song's share is `songFn`, which the caller fills; with nothing behind it, the print runs as the page does with
// no song.
//
// Seeds are unsigned 32-bit numbers held in a Long (0 to 2^32 - 1), as LinesRoad.h gives them.
class LinesPrint(val book: Book, val still: Boolean = false, val now: () -> Double) {
    // ---- the story the print reads
    /** What a reading says after the walk: pressed, and not. (The Swift's (press, down) tuple.) */
    data class Reading(val press: String, val down: String)

    class Book(s: LinesStory) {
        val nodes: Map<String, LinesStory.Fork> = s.nodes
        val ends: Map<String, String> = s.ends
        val after: Map<String, String>
        val readings: Map<String, Reading>
        val tags: String = s.tags
        val road: LinesRoad = s.road
        val tree: LinesTree = s.tree

        init {
            val a = LinkedHashMap<String, String>(); val r = LinkedHashMap<String, Reading>()
            for ((k, v) in s.after.obj ?: emptyList()) {
                if (k == "readings") {
                    for ((rk, rv) in v.obj ?: emptyList()) r[rk] = Reading(rv["press"]?.string ?: "", rv["down"]?.string ?: "")
                } else {
                    val t = v.string
                    if (t != null) a[k] = t
                }
            }
            after = a; readings = r
        }
    }

    /** A fork's words: the passage, its two answers, the pictures given by hand (or null), and the words the pictures are picked from. */
    data class Node(val t: String, val a: String, val b: String, val i: List<String>?, val pic: String)
    /** An answer's button: its words, and the pictures picked from them (none after the walk). */
    data class Label(val text: String, val pics: List<String>)
    data class Verdict(val ok: Boolean, val pressed: Boolean, val text: String)
    enum class Phase(val raw: String) { WALK("walk"), ASK("ask"), DONE("done") }
    /** What an answer leads to beyond the print, for the screens: the shutter (a whole frame pressed), keeping the picture, a new walk, the note; or nothing more. */
    enum class Then { NONE, SHUTTER, KEEP, AGAIN, NOTE }
    /** The song's share this frame: g its hold, b, m, h the bands. */
    data class Song(val g: Double, val b: Double, val m: Double, val h: Double)

    /**
     * A picture in the frame. x, y: its corner; r, c: its row and place in the row; n: its order; lean: the line it
     * leans through, or -1. rune: the seed of the rune it has gone to; said: the seed of the rune a voice speaks.
     */
    class Item internal constructor(val k: String, x: Double, y: Double, val size: Double, val r: Int, val c: Int, val n: Int, val out: Boolean) {
        val stop: Boolean = k == "stop"
        var x: Double = x; internal set
        var y: Double = y; internal set
        var lean: Int = -1; internal set
        var rune: Long? = null; internal set
        var said: Long? = null; internal set
        internal var at = 0.0
        /** Its delay (the style the page gives it, "--d:-1.23s") and its fade's delay ("0.21s"). */
        var style: String = ""; internal set
        var delay: String = ""; internal set
        /** The opacity it shows: 0 from its composing, its own (1, 0.42 outside, 0.5 a stop) from the frame after next. */
        var opacity: Double = 0.0; internal set
        /** Where place() last put it, as the page writes it, and as numbers: the shift from its corner, the turn about its middle (degrees) and the swell. */
        var transform: String = ""; internal set
        var dx: Double = 0.0; internal set
        var dy: Double = 0.0; internal set
        var turn: Double = 0.0; internal set
        var swell: Double = 1.0; internal set
    }

    data class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double, val size: Double)

    /** A picture already passed: its size, its paleness (null until the field sets it) and where the field carries it. */
    class Past internal constructor(val k: String) {
        var size: Double = 0.0; internal set
        var inner: String = ""; internal set
        internal var fresh = true
        internal var dim: Boolean? = null
        var opacity: Double? = null; internal set
        var transform: String? = null; internal set
        var cx: Double = 0.0; internal set
        var cy: Double = 0.0; internal set
        var tip: Double = 0.0; internal set
        var swell: Double = 1.0; internal set
    }

    /** One of the field's patterns: its opacity as the page sets it, and its bands' paths. */
    class Layer internal constructor(val name: String, op: String, d: List<String>) {
        var op: String = op; internal set
        var d: List<String> = d; internal set
        internal var n = 0.0
    }

    val road: LinesRoad get() = book.road
    val tree: LinesTree get() = book.tree
    val TAGS: String get() = book.tags
    val DEPTH: Int get() = book.tree.DEPTH

    // ---- the walk
    var cur: String = ""; private set
    var phase: Phase = Phase.WALK; private set
    var verdict: Verdict? = null; private set
    var say: String = ""; private set
    var labelA: Label = Label("", emptyList()); private set
    var labelB: Label = Label("", emptyList()); private set
    /** The corners as the page last wrote them: the count of forks (always showing), the walk's last answers, the milestone. */
    var roFork: String = ""; private set
    var roPath: String = ""; private set
    var roWays: String = ""; private set
    /** The glass's states the page sets as classes: a whole frame (with the other three corners), and the walk ended. */
    var wholeShown: Boolean = false; private set
    var endedShown: Boolean = false; private set
    /** When the walk's first answer was given (the corner's clock), 0 before. */
    var walkT0: Double = 0.0; private set

    /**
     * The fork at a name: its words, its two answers, and the words its pictures are picked from. A written fork comes
     * from the story. A fork past those opens with what came of the last answer, then its milestone, then its trouble.
     */
    fun forkAt(path: String): Node {
        if (path.length < road.WRITTEN) { val n = book.nodes[path]!!; return Node(t = n.t, a = n.a, b = n.b, i = n.i, pic = n.t) }
        val G = road.fork(path)!!; val first = path.length == road.WRITTEN
        val before = if (first) book.ends[path]!! + " " + road.BRIDGE else road.after(path)
        return Node(t = before + " Milestone " + LinesJs.grouped(G.n) + ". " + G.t, a = G.a, b = G.b, i = null,
                    pic = (if (first) "" else "$before ") + "Milestone. " + G.t)
    }
    /** The far end: what came of the last answer, how the road ends, and the written ending of the first night. */
    fun endAt(path: String): String =
        road.after(path) + " " + road.close(path) + " " + road.RETURN + " " + book.ends[path.take(road.WRITTEN)]!!
    fun label(text: String, pictures: Boolean = true): Label =
        Label(text, if (pictures) LinesIcons.pick(text, 3).filter { it.k != "stop" && !it.k.startsWith("#") }.map { it.k } else emptyList())
    internal fun after(k: String): String = book.after[k]!!

    internal fun show() {
        val path = cur
        val text: String
        endedShown = phase != Phase.WALK
        if (phase == Phase.WALK && path.length < DEPTH) {
            val node = forkAt(path)
            text = node.t; labelA = label(node.a); labelB = label(node.b)
            compose(node.i?.map { LinesIcons.Pick(it) }, node.pic)
        } else if (phase == Phase.DONE) {
            val v = verdict!!
            text = v.text
            labelA = label(if (v.ok && v.pressed) after("keep") else after("again"), pictures = false)
            labelB = label(if (v.ok && v.pressed) after("again") else after("what"), pictures = false)
        } else {
            phase = Phase.ASK
            text = endAt(path) + " " + after("ask")
            labelA = label(after("press"), pictures = false); labelB = label(after("down"), pictures = false)
            compose(null, road.after(path) + " " + road.close(path) + " " + after("ask"))
        }
        say = text
        frameNow = tree.frame(path, TAGS)
        earned = LinesBackdrop.plan(path.length, tree.tally(path, TAGS), DEPTH, tree.WRITTEN)
        stats(); dirty = true
    }
    internal fun stats() {
        val path = cur
        roFork = minOf(DEPTH, path.length + (if (phase == Phase.WALK && path.length < DEPTH) 1 else 0)).toString() + " OF " + DEPTH.toString()
        roPath = if (path.length > 9) "… " + letters(path.takeLast(9)) else letters(path)
        roWays = "MILESTONE " + LinesJs.grouped(LinesTree.index(path))
    }
    /** The walk's clock in the corner, "m:ss" (or "mm:ss" from ten minutes), as the page writes it each second. */
    fun roClock(): String {
        val s: Long = if (walkT0 != 0.0) floor((now() - walkT0) / 1000).toLong() else 0L
        return (if (s < 600) "0" else "") + (s / 60).toString() + ":" + (if (s % 60 < 10) "0" else "") + (s % 60).toString()
    }

    /** The page as it loads with a walk in progress at `path`. */
    fun start(path: String) {
        cur = path
        frameNow = tree.frame(cur, TAGS)
        earned = LinesBackdrop.plan(cur.length, tree.tally(cur, TAGS), DEPTH, tree.WRITTEN)
        if (cur.length == DEPTH) phase = Phase.ASK
        show()
        wild = wildOf(frameNow)
        later { draw() }
    }
    /** "Start this walk over" (and, with the record made fresh by the caller, "cut the tree down"). */
    fun again() { cur = ""; phase = Phase.WALK; verdict = null; walkT0 = 0.0; show() }

    /** An answer, 'a' or 'b', as the page's choose() takes it. */
    fun choose(c: Char): Then {
        val path = cur
        if (phase == Phase.WALK && path.length < DEPTH) {
            if (walkT0 == 0.0) walkT0 = now()
            cur = path + c
            if (cur.length == DEPTH) phase = Phase.ASK
            show()
            return Then.NONE
        }
        if (phase == Phase.ASK) {
            val r = tree.reading(path, TAGS); val F = tree.frame(path, TAGS); val pressed = c == 'a'
            val words = book.readings[r]!!
            verdict = Verdict(ok = F.whole, pressed = pressed,
                              text = replaceFirst(if (pressed) words.press else words.down, "{lines}", linesSaid(F)))
            phase = Phase.DONE
            show()
            return if (F.whole && pressed) Then.SHUTTER else Then.NONE
        }
        val v = verdict
        if (phase != Phase.DONE || v == null) return Then.NONE
        val keep = v.ok && v.pressed
        if (c == 'a' && keep) return Then.KEEP
        if ((c == 'a' && !keep) || (c == 'b' && keep)) { again(); return Then.AGAIN }
        return Then.NOTE
    }

    // ---- the frame: the field, the four lines, the pictures
    /** The glass's size, as the page reads its box. */
    var viewW: Double = 0.0
    var viewH: Double = 0.0
    var W: Double = 0.0; private set
    var H: Double = 0.0; private set
    private val itemList = ArrayList<Item>()
    val items: List<Item> get() = itemList
    var box: Box? = null; private set
    var frameNow: LinesTree.Frame = book.tree.frame("", book.tags); private set
    var earned: LinesBackdrop.Plan =
        LinesBackdrop.plan(0, book.tree.tally("", book.tags), book.tree.DEPTH, book.tree.WRITTEN); private set
    internal var lastLines = -1
    internal var lastBroken = -1
    var wild: Double = 0.5; private set
    /** Where the frame asks for the song each drawn frame, as the page's draw() asks the page's dance. */
    var songFn: (() -> Song?)? = null
    var song: Song? = null; private set
    var tPic: Double = 0.0; private set
    internal var dirty = true

    /** The last passage composed (the pictures given by hand, the text), for laying it out again at a new size. */
    internal var composed: Pair<List<LinesIcons.Pick>?, String>? = null

    /** The glass's box changed size: the passage laid out again for it, as the page does on a resize. */
    fun resize(w: Double, h: Double) {
        if (!(w != viewW || h != viewH)) return
        viewW = w; viewH = h
        val c = composed
        if (c != null) { compose(c.first, c.second); dirty = true }
    }

    private class Best(val size: Double, val gap: Double, val rows: List<List<LinesIcons.Pick>>, val outs: List<LinesIcons.Pick>)

    /** Lay the pictures out for a passage: as large as fits, in rows, with what the passage puts outside set to one side. */
    internal fun compose(byHand: List<LinesIcons.Pick>?, text: String) {
        composed = Pair(byHand, text)
        W = smax(200.0, LinesJs.round(viewW)); H = smax(160.0, LinesJs.round(viewH))
        val F = tree.frame(cur, TAGS)
        var best: Best? = null
        for ((si, size) in SIZES.withIndex()) {
            if (best != null) break
            val gap = size * 0.3
            val per = floor((W * 0.74 + gap) / (size + gap)); val rowsMax = floor((H - 76 + gap * 0.7) / (size + gap * 0.7))
            if (per < 3 || rowsMax < 1) continue
            val seq = byHand ?: LinesIcons.pick(text, smin(14.0, per * rowsMax).toInt())
            val inside = seq.filter { it.out == 0 }.toMutableList()
            val outs = seq.filter { it.out != 0 && it.k != "stop" }
            while (inside.lastOrNull()?.k == "stop") inside.removeAt(inside.size - 1)
            val rows = ArrayList<MutableList<LinesIcons.Pick>>(); rows.add(ArrayList())
            var w = 0.0
            for (o in inside) {
                val ow = if (o.k == "stop") size * 0.4 else size
                if (rows[rows.size - 1].isNotEmpty() && w + gap + ow > per * (size + gap) - gap) {
                    rows.add(ArrayList()); w = 0.0
                    if (o.k == "stop") continue
                }
                w += (if (rows[rows.size - 1].isEmpty()) 0.0 else gap) + ow
                rows[rows.size - 1].add(o)
            }
            if (rows.size.toDouble() <= rowsMax || si == SIZES.size - 1) best = Best(size, gap, rows, outs.take(3))
        }
        val B = best!!
        itemList.clear()
        remember()
        val size = B.size; val gap = B.gap; val rowGap = gap * 0.7
        val blockH = B.rows.size.toDouble() * size + (B.rows.size - 1).toDouble() * rowGap; val y0 = (H - blockH) / 2
        var x0 = W; var x1 = 0.0; var n = 0
        val seedBase = LinesRoad.h(cur + B.rows.size.toString()).toDouble()
        for ((ri, row) in B.rows.withIndex()) {
            var rw = 0.0
            for ((i, o) in row.withIndex()) rw += (if (i != 0) gap else 0.0) + (if (o.k == "stop") size * 0.4 else size)
            var x = (W - rw) / 2
            x0 = smin(x0, x); x1 = smax(x1, x + rw)
            for ((ci, o) in row.withIndex()) {
                val ow = if (o.k == "stop") size * 0.4 else size
                add(o, x + (ow - size) / 2, y0 + ri.toDouble() * (size + rowGap), size, ri, ci, n, false); n += 1
                x += ow + gap
            }
        }
        val pad = size * 0.42
        var bx0 = clamp(x0 - pad, 12.0, W - 12); val by0 = clamp(y0 - pad, 12.0, H - 12)
        var bx1 = clamp(x1 + pad, 12.0, W - 12); val by1 = clamp(y0 + blockH + pad, 12.0, H - 12)
        // what the passage puts outside the frame: smaller, greyer, past the edge on that side
        val so = size * 0.7
        for (side in intArrayOf(-1, 1)) {
            val list = B.outs.filter { it.out == side }
            var room = if (side < 0) bx0 else W - bx1
            if (room < so + 10) {
                bx0 += if (side < 0) smin(so + 14 - room, 40.0) else 0.0
                bx1 -= if (side > 0) smin(so + 14 - room, 40.0) else 0.0
                room = if (side < 0) bx0 else W - bx1
            }
            for ((i, o) in list.withIndex()) {
                val cx = if (side < 0) bx0 - room / 2 else bx1 + room / 2
                val cy = H / 2 + (i.toDouble() - (list.size - 1).toDouble() / 2) * (so + 8)
                add(o, cx - so / 2, cy - so / 2, so, i + 5, i + 7, n, true); n += 1
            }
        }
        box = Box(bx0, by0, bx1, by1, size)
        // floods turn some of them to runes; a broken line pulls the picture nearest it out through the gap
        val live = itemList.filter { !it.out && !it.stop }
        val gone = smin(live.size.toDouble(), LinesJs.round(F.mud.toDouble() * live.size.toDouble() * 0.3)).toInt()
        val order = ArrayList<Triple<Long, Int, Item>>()
        for ((i, it) in live.withIndex()) {
            val key: Double = seedBase + it.n.toDouble() * 31
            order.add(Triple(hash(key), i, it))
        }
        order.sortWith { a, b -> if (a.first != b.first) a.first.compareTo(b.first) else a.second.compareTo(b.second) }
        for ((_, _, it) in order.take(maxOf(0, gone))) toRune(it, hash(seedBase + it.n.toDouble()))
        for (b in 0 until F.broken) {
            val which = F.lines - 1 - b
            val mid: Pair<Double, Double> = when (which) {
                0 -> Pair((bx0 + bx1) / 2, by1)
                1 -> Pair(bx0, (by0 + by1) / 2)
                2 -> Pair((bx0 + bx1) / 2, by0)
                else -> Pair(bx1, (by0 + by1) / 2)
            }
            var near: Item? = null; var nd = 1e9
            for (it in live) {
                val d = abs(it.x + size / 2 - mid.first) + abs(it.y + size / 2 - mid.second)
                if (d < nd && it.lean < 0) { nd = d; near = it }
            }
            val it = near
            if (it != null) {
                it.lean = which
                it.x += (mid.first - (it.x + size / 2)) * 1.05
                it.y += (mid.second - (it.y + size / 2)) * 1.05
            }
        }
        // they come in one after another, like a line being written
        for (it in itemList) { it.opacity = 0.0; it.delay = if (still) "0s" else LinesJs.fixed(it.n.toDouble() * 0.07, 2) + "s" }
        later { later { for (it in itemList) it.opacity = if (it.out) 0.42 else if (it.stop) 0.5 else 1.0 } }
        place(0.0); lastLines = -2
    }
    internal fun add(o: LinesIcons.Pick, x: Double, y: Double, size: Double, r: Int, c: Int, n: Int, out: Boolean) {
        val it = Item(o.k, x, y, size, r, c, n, out)
        it.style = "--d:-" + LinesJs.fixed((n.toDouble() * 0.41) % 3.0, 2) + "s"
        if (o.k == "voice") it.said = LinesRoad.h(cur + n.toString())
        itemList.add(it)
    }
    internal fun toRune(it: Item, seed: Long) { it.rune = seed; it.at = now() }

    // the four lines: their paths as the page writes them, whether each is up (null until first set), the group's
    // transform, and the frame's middle
    private val lineDs = arrayOf("M0 0", "M0 0", "M0 0", "M0 0")
    private val lineOns = arrayOfNulls<Boolean>(4)
    val lineD: List<String> get() = lineDs.asList()
    val lineOn: List<Boolean?> get() = lineOns.asList()
    var linesTransform: String? = null; private set
    /** The lines' shake this frame, x then y (a Pair for the Swift's tuple). */
    var shake: Pair<Double, Double> = Pair(0.0, 0.0); private set
    var linesRot: Double = 0.0; private set
    var mx: Double = 0.0; private set
    var my: Double = 0.0; private set
    var readoutsOn: Boolean = false; private set

    /** Where everything is this frame. */
    internal fun place(t: Double) {
        val F = frameNow; val g = song?.g ?: 0.0; val low = song?.b ?: 0.0; val mid = song?.m ?: 0.0
        val own = if (still) 0.0 else (1.2 + 6 * wild) * (1 - g)
        for (it in itemList) {
            // the dancing: a sway as wide as the beat is strong, a lift and a swell on the low band, a lean on the middle
            val amp = own + it.size * (SWAY * g + SWAY_BEAT * low); val part = 0.75 + 0.25 * LinesJs.cos(it.n.toDouble() * 2.1); val h = it.size / 2
            val dx = amp * LinesJs.cos(t * (it.c + 1).toDouble() / 3 + it.r.toDouble())
            val dy = amp * LinesJs.sin(t * (it.r + 1).toDouble() / 3 + it.c.toDouble() * 0.7) - it.size * HOP * low * part
            val turn = (if (it.lean >= 0) (if (it.lean % 2 != 0) 1.0 else -1.0) * 16 + 4 * LinesJs.sin(t * 1.3) else 0.0) +
                (if (it.stop) 0.0 else (if (it.n % 2 != 0) 1.0 else -1.0) * LEAN * mid)
            var rot = ""
            if (turn != 0.0) rot = " rotate(" + f1(turn) + " " + f1(h) + " " + f1(h) + ")"
            val swell = 1 + SWELL * low * part
            if (low > 0.004) rot += " translate(" + f1(h) + " " + f1(h) + ") scale(" + LinesJs.fixed(swell, 3) + ") translate(" + f1(-h) + " " + f1(-h) + ")"
            it.transform = "translate(" + f1(it.x + dx) + " " + f1(it.y + dy) + ")" + rot
            it.dx = dx; it.dy = dy; it.turn = turn; it.swell = if (low > 0.004) swell else 1.0
            // the gate: a rune changes only while tan t is above zero
            if (!still && (it.rune != null || it.said != null) && LinesJs.tan(t * 0.8 + it.n.toDouble() * 1.7) > 0 && now() - it.at > 300) {
                val seed = hash(floor(t * 50) + it.n.toDouble() * 131)
                if (it.rune != null) toRune(it, seed) else { it.said = seed; it.at = now() }
            }
        }
        val bx = box ?: return
        // the four lines, in the order they come up: underfoot, left, top, right
        val cg = smin(14.0, (bx.x1 - bx.x0) * 0.08); val gapW = bx.size * 0.55
        mx = (bx.x0 + bx.x1) / 2; my = (bx.y0 + bx.y1) / 2
        val f = ::f1
        if (F.lines != lastLines || F.broken != lastBroken) {
            val whole = listOf(
                "M" + f(bx.x1 - cg) + " " + f(bx.y1) + "H" + f(bx.x0 + cg), "M" + f(bx.x0) + " " + f(bx.y1 - cg) + "V" + f(bx.y0 + cg),
                "M" + f(bx.x0 + cg) + " " + f(bx.y0) + "H" + f(bx.x1 - cg), "M" + f(bx.x1) + " " + f(bx.y0 + cg) + "V" + f(bx.y1 - cg))
            val broken = listOf(
                "M" + f(bx.x1 - cg) + " " + f(bx.y1) + "H" + f(mx + gapW) + "M" + f(mx - gapW) + " " + f(bx.y1 + 5) + "L" + f(bx.x0 + cg) + " " + f(bx.y1),
                "M" + f(bx.x0) + " " + f(bx.y1 - cg) + "V" + f(my + gapW) + "M" + f(bx.x0 - 5) + " " + f(my - gapW) + "L" + f(bx.x0) + " " + f(bx.y0 + cg),
                "M" + f(bx.x0 + cg) + " " + f(bx.y0) + "H" + f(mx - gapW) + "M" + f(mx + gapW) + " " + f(bx.y0 - 5) + "L" + f(bx.x1 - cg) + " " + f(bx.y0),
                "M" + f(bx.x1) + " " + f(bx.y0 + cg) + "V" + f(my - gapW) + "M" + f(bx.x1 + 5) + " " + f(my + gapW) + "L" + f(bx.x1) + " " + f(bx.y1 - cg))
            for (i in 0 until 4) {
                val on = i < F.lines; val cut = on && i >= F.lines - F.broken
                lineDs[i] = if (cut) broken[i] else whole[i]
                lineOns[i] = on
            }
            lastLines = F.lines; lastBroken = F.broken
            readoutsOn = F.whole; wholeShown = F.whole
        }
        // lines that aren't a whole frame yet shake a little, as lines held up by hand do
        val sh = (if (still || F.whole) 0.0 else 0.6 + 2.2 * wild) * (1 - g) + SHAKE * low
        shake = Pair(sh * LinesJs.cos(t * 2.3), sh * LinesJs.sin(t * 1.9))
        linesRot = F.broken.toDouble() * 1.3 * (if (F.lines % 2 != 0) 1.0 else -1.0)
        linesTransform = "translate(" + f(shake.first) + " " + f(shake.second) + ") rotate(" + f(linesRot) + " " + f(mx) + " " + f(my) + ")"
    }

    // ---- the walk so far: every picture passed, in the order first seen, with how many forks showed it
    data class Seen(val k: String, val n: Int)
    private var walkedPath: String? = null
    private val walkedList = ArrayList<Seen>()
    private val walkedAt = HashMap<String, Int>()
    fun passed(path: String): List<Seen> {
        if (walkedPath == null || !path.startsWith(walkedPath!!)) { walkedPath = ""; walkedList.clear(); walkedAt.clear() }
        for (n in walkedPath!!.length until path.length) {
            val node = forkAt(path.substring(0, n))
            val seq = node.i ?: LinesIcons.pick(node.pic, 14).map { it.k }
            val here = HashSet<String>()
            for (k in seq) {
                if (k == "stop" || k.startsWith("#") || LinesIcons.parts(k) == null || here.contains(k)) continue
                here.add(k)
                if (walkedAt[k] == null) { walkedAt[k] = walkedList.size; walkedList.add(Seen(k, 0)) }
                val at = walkedAt[k]!!
                walkedList[at] = walkedList[at].copy(n = walkedList[at].n + 1)
            }
        }
        walkedPath = path
        return walkedList.toList()
    }
    /** The pictures passed, by their place in the order first seen; and as they lie in the page's group, back to front. */
    private val pastList = ArrayList<Past>()
    private val pastDrawnList = ArrayList<Past>()
    val past: List<Past> get() = pastList
    val pastDrawn: List<Past> get() = pastDrawnList
    /** Bring the drawings in the field up to date with the walk. One already there stays where it is and only grows. */
    internal fun remember() {
        val list = passed(cur); val unit = clamp(smin(W, H) * 0.075, 17.0, 28.0)
        while (pastList.size > list.size) { val it = pastList.removeAt(pastList.size - 1); pastDrawnList.removeAll { p -> p === it } }
        for ((p, o) in list.withIndex()) {
            var it = if (p < pastList.size) pastList[p] else null
            if (it == null || it.k != o.k) {
                val old = it
                if (old != null) pastDrawnList.removeAll { q -> q === old }
                val fresh = Past(o.k)
                pastDrawnList.add(fresh)
                if (p < pastList.size) pastList[p] = fresh else pastList.add(fresh)
                it = fresh
            }
            it.size = unit * (1 + 0.2 * minOf(o.n - 1, 4).toDouble())
            it.inner = "translate(" + f1(-it.size / 2) + " " + f1(-it.size / 2) + ") scale(" + LinesJs.fixed(it.size / 24, 3) + ")"
        }
        later { later { for (it in pastList) if (it.fresh) { it.fresh = false; it.dim = null }; dirty = true } }
    }

    // ---- the field. Each pattern's count eases toward what the walk has earned, so a new one comes in a few items
    // at a time. tau is the family's slow clock; beat runs the rest; both go faster the fewer lines the walker holds.
    internal var tau = 40.0
    internal var beat = 0.0
    internal var drop = 0.0
    private val layerList: List<Layer> = LAYERS.map { Layer(it, LinesJs.string(LOOK[it]!!), List(bands(it).size) { "M0 0" }) }
    val layers: List<Layer> get() = layerList
    var pie: String = "M0 0"; private set
    /** The field's opacity as the page writes it; null until the field is first drawn. */
    var fieldOp: String? = null; private set
    internal fun field(dt: Double) {
        // the dancing: the field's clocks pass only as the song puts energy in
        val sg = song
        val k = if (sg != null) sg.h + 0.5 * sg.m else 0.0
        val ft = if (sg != null) dt * ((1 - sg.g) + FIELD_K * (sg.b + 0.5 * sg.m)) else dt
        tau += ft * (0.012 + 0.11 * wild); beat += ft * (0.2 + wild); drop += ft * (8 + 46 * wild)
        val o = LinesField.O(W = W, H = H, T = tau, size = wild)
        val clock: Map<String, Double> = mapOf("lattice" to beat * 0.5, "bars" to tau * 6, "motes" to tau * 0.8 + 11, "flares" to tau * 0.7 + 3,
                                               "burst" to beat * 0.12, "arcs" to tau)
        if (pastList.isNotEmpty()) {
            for (p in 1..pastList.size) {
                // inside the four lines the passage in front comes first, so what was passed goes fainter while it crosses them
                val a = LinesField.arcAt(p, o); val it = pastList[p - 1]
                val bx = box
                val dim = if (bx != null) a.cx > bx.x0 && a.cx < bx.x1 && a.cy > bx.y0 && a.cy < bx.y1 else false
                it.cx = a.cx; it.cy = a.cy
                it.tip = if (k > 0.004) (if (p % 2 != 0) 1.0 else -1.0) * PAST_TIP * k else 0.0
                it.swell = if (k > 0.004) 1 + PAST_K * k else 1.0
                it.transform = "translate(" + f1(a.cx) + " " + f1(a.cy) + ")" +
                    (if (k > 0.004) " rotate(" + f1(it.tip) + ") scale(" + LinesJs.fixed(it.swell, 3) + ")" else "")
                if (!it.fresh && it.dim != dim) { it.dim = dim; it.opacity = if (dim) PAST * 0.5 else PAST }
            }
        }
        for (name in LinesBackdrop.NAMES) {
            val li = LAYERS.indexOf(name); val want = earned.of(name).toDouble()
            val L = layerList[li]
            L.n = if (still) want else L.n + (want - L.n) * smin(1.0, dt * 1.6)
            if (abs(want - L.n) < 0.05) L.n = want
            val n = if (want > L.n) floor(L.n) else ceil(L.n)
            val d: List<String> = if (n < 1) emptyList() else if (name == "fall")
                LinesField.fall(LinesField.O(W = W, H = H, n = n, path = cur, scroll = drop,
                                             rows = LinesBackdrop.CAP.first { it.first == "fall" }.second.toDouble()))
            else pattern(name, LinesField.O(W = W, H = H, n = n, T = clock[name]!!, size = wild, bands = L.d.size))
            L.d = (0 until L.d.size).map { b -> if (b < d.size && d[b].isNotEmpty()) d[b] else "M0 0" }
        }
        val fi = LAYERS.indexOf("fall")
        layerList[fi].op = LinesJs.fixed(LOOK["fall"]!! * (if (still) 0.7 else 0.3 + 0.7 * LinesField.pulse(beat * 0.6)), 2)
        val pd = LinesField.pie(LinesField.O(W = W, H = H, frac = earned.pie))
        pie = if (pd.isEmpty()) "M0 0" else pd
        fieldOp = f1(0.3 + 0.45 * wild)
    }
    internal fun wildOf(F: LinesTree.Frame): Double {
        if (phase == Phase.DONE && verdict?.ok == true) return 0.02
        return clamp(0.5 - 0.115 * F.lines.toDouble() + 0.24 * F.mud.toDouble() + 0.12 * F.broken.toDouble(), 0.04, 1.0)
    }

    // ---- the page's clock. The page moves on the browser's animation frames, and a few of its changes wait one or
    // two frames (a new picture fades in from the frame after next; a picture newly passed takes its paleness then).
    // `later` keeps those in the page's order, and `frame` runs one animation frame as the page's draw() does.
    private var queue = ArrayList<() -> Unit>()
    internal fun later(f: () -> Unit) { queue.add(f) }
    internal var lastMs = 0.0
    /** The animation frame's own clock, in milliseconds, as the caller last gave it. */
    var ms: Double = 0.0; private set
    /** One animation frame at `at` milliseconds on the caller's clock. */
    fun frame(at: Double) {
        ms = at
        val q = queue
        queue = ArrayList()
        for (f in q) f()
    }
    internal fun draw() {
        later { draw() }
        if (ms - lastMs < 33) return
        val step = (ms - lastMs) / 1000
        val dt = smin(0.1, if (step == 0.0 || step.isNaN()) 0.033 else step)
        lastMs = ms
        if (still) {
            if (!dirty) return
            dirty = false; wild = wildOf(frameNow); field(0.0); place(0.0)
            return
        }
        song = songFn?.invoke()
        val sg = song
        val g = sg?.g ?: 0.0
        val lead = dt * ((1 - g) + (if (sg != null) LEAD * (sg.b + 0.5 * sg.m) else 0.0))
        tPic += lead
        wild += (wildOf(frameNow) - wild) * 0.035
        field(dt); place(tPic)
    }

    companion object {
        fun letters(path: String): String = path.map { if (it == 'a') "L" else "R" }.joinToString(" ")
        internal val COUNT = listOf("no", "one", "two", "three", "four")
        fun linesSaid(F: LinesTree.Frame): String =
            COUNT[F.lines] + (if (F.lines == 1) " line" else " lines") +
                (if (F.broken != 0) (if (F.lines == 1) ", broken" else ", " + COUNT[F.broken] + " of them broken") else "")

        /** String.prototype.replace with a string: the first occurrence only. */
        internal fun replaceFirst(s: String, what: String, with: String): String {
            val at = s.indexOf(what)
            return if (at < 0) s else s.substring(0, at) + with + s.substring(at + what.length)
        }

        val SIZES: List<Double> = listOf(64.0, 56.0, 48.0, 42.0, 36.0, 30.0, 26.0)
        // the dancing's figures
        const val LEAD = 4.5
        const val SWAY = 0.05
        const val SWAY_BEAT = 0.13
        const val HOP = 0.2
        const val SWELL = 0.26
        const val LEAN = 15.0
        const val PAST_K = 0.34
        const val PAST_TIP = 12.0
        const val SHAKE = 4.5
        const val FIELD_K = 5.0
        const val TREE_K = 4.0
        const val PAST = 0.34
        /** The runes a picture turns to. */
        val RSET = RuneSettings(min = 3, max = 5, grid = RuneGrid.A, angles = RuneAngles.ANY, joined = false, curves = 0.0,
                                rings = false, dots = false, mirror = false)

        /** The page's small hash: a 32-bit multiply and an unsigned shift on a double as JavaScript takes them. An unsigned 32-bit number in a Long. */
        fun hash(v: Double): Long {
            var n = LinesJs.uint32(v).toUInt() xor 0x9E3779B9u
            n *= 2654435761u
            n = n xor (n shr 15)
            n *= 2246822519u
            n = n xor (n shr 13)
            return n.toLong()
        }
        /** The rune a seed gives, as the page's rune() draws it: the rune engine, unchanged. */
        fun rune(seed: Long): Rune = Rune.generate(RSET, RuneRandom(seed))

        internal fun clamp(v: Double, a: Double, b: Double): Double = LinesField.clamp(v, a, b)
        internal fun f1(v: Double): String = LinesField.f1(v)
        // Swift's min and max of two doubles, which keep the first when neither is smaller
        private fun smin(x: Double, y: Double): Double = if (y < x) y else x
        private fun smax(x: Double, y: Double): Double = if (y >= x) y else x

        /** The picture a name draws: its own parts, or "none" for a name with no picture. */
        fun partsOf(k: String): List<LinesIcons.Part> = LinesIcons.parts(k) ?: LinesIcons.parts("none")!!

        val BANDS: Map<String, List<Double>> = mapOf("arcs" to listOf(0.2, 0.4, 0.65, 0.9), "fall" to listOf(1.0))
        val LOOK: Map<String, Double> = mapOf("lattice" to 0.5, "bars" to 0.42, "flares" to 0.55, "motes" to 0.5, "burst" to 0.45,
                                              "fall" to 0.5, "arcs" to 1.0)
        /** The patterns back to front. */
        val LAYERS: List<String> = listOf("lattice", "bars", "motes", "flares", "burst", "fall", "arcs")
        fun bands(name: String): List<Double> = BANDS[name] ?: listOf(0.3, 0.6, 0.9)

        internal fun pattern(name: String, o: LinesField.O): List<String> = when (name) {
            "arcs" -> LinesField.arcs(o)
            "motes" -> LinesField.motes(o)
            "flares" -> LinesField.flares(o)
            "bars" -> LinesField.bars(o)
            "lattice" -> LinesField.lattice(o)
            "burst" -> LinesField.burst(o)
            else -> error("no pattern $name")
        }
    }
}
