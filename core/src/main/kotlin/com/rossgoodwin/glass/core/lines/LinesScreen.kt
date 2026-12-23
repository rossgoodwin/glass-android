package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Words
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

// What Lines' screens show besides the print, ported from the iOS app's GlassCore (which follows the page): the note
// and its figures, the table beside the tree, the tree's picture, the hand on the tree, and the shutter's picture.
// Nothing here draws to a screen: the pictures are core Picts, the words plain Strings.

/** Swift's x.rounded(): the nearest whole number, halves away from zero. */
private fun roundedAway(v: Double): Double {
    val a = abs(v); val f = floor(a)
    val r = if (a - f >= 0.5) f + 1 else f
    return if (v < 0) -r else r
}

/**
 * A whole number written as toLocaleString('en-US') writes it. The Swift's `Lines.grouped(_:)`, which has no type of
 * its own to sit in here: `v` is rounded (halves away from zero), then its digits go in threes.
 */
fun linesGrouped(v: Double): String = LinesJs.grouped(roundedAway(v).toLong())

/**
 * The note's paragraphs and the figures in them. A paragraph is plain words with a figure's name in braces where the
 * page puts a figure's button ("{forks7}"); links become their words, since the app opens no page of the site.
 */
object LinesNote {
    sealed class Piece {
        data class Text(val text: String) : Piece()
        data class Fig(val name: String) : Piece()
    }

    /** A paragraph of the story's runs as text with figure tokens. */
    fun text(runs: List<LinesStory.Run>): String =
        runs.joinToString("") { r -> if (r.kind == "fig") "{" + r.text + "}" else if (r.kind == "sup") superscript(r.text) else r.text }

    // The Swift tests each Character of a name with isLetter || isNumber; here each code point: a letter, or a number
    // of any of Unicode's three kinds (digit, letter number, other number), which is what Swift's isNumber takes in.
    private fun named(name: String): Boolean {
        var i = 0
        while (i < name.length) {
            val cp = name.codePointAt(i)
            val ok = Character.isLetter(cp) || when (Character.getType(cp).toByte()) {
                Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
                else -> false
            }
            if (!ok) return false
            i += Character.charCount(cp)
        }
        return true
    }

    /** A paragraph's pieces, in order: words, and the figures between them. */
    fun pieces(s: String): List<Piece> {
        val out = ArrayList<Piece>(); val cur = StringBuilder(); var i = 0
        while (i < s.length) {
            if (s[i] == '{') {
                val close = s.indexOf('}', i)
                if (close >= 0) {
                    val name = s.substring(i + 1, close)
                    if (name.isNotEmpty() && named(name)) {
                        if (cur.isNotEmpty()) { out.add(Piece.Text(cur.toString())); cur.setLength(0) }
                        out.add(Piece.Fig(name))
                        i = close + 1
                        continue
                    }
                }
            }
            cur.append(s[i]); i += 1
        }
        if (cur.isNotEmpty()) out.add(Piece.Text(cur.toString()))
        return out
    }

    private val SUP: Map<Char, Char> = mapOf('0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹', '-' to '⁻', '−' to '⁻')

    /** Figures written as the page writes a <sup>: here as superscript characters. */
    fun superscript(s: String): String = String(CharArray(s.length) { SUP[s[it]] ?: s[it] })

    /**
     * A figure: what shows in the paragraph, its working a line at a time, what it says of itself, and the mark the
     * page sets right after the button (a comma or a full stop, or nothing).
     */
    data class Figure(val name: String, val shown: String, val rows: List<String>, val say: String, val after: String)

    /** The figure of that name, from the story's figs. `live` fills the page's live values (st-run, st-pct). */
    fun figure(name: String, story: LinesStory, live: Map<String, String> = emptyMap()): Figure? {
        val f = story.figs[name] ?: return null
        val shown = f["shown"]?.string ?: return null
        val rows = (f["rows"]?.array ?: emptyList()).map { row ->
            (row.array ?: emptyList()).joinToString("") { r ->
                r["t"]?.string ?: r["sup"]?.string?.let { superscript(it) } ?: r["live"]?.string?.let { live[it] ?: "" } ?: r["link"]?.string ?: ""
            }
        }
        val say = (try { LinesStory.runs(f["say"]) } catch (e: LinesStory.Bad) { emptyList() }).joinToString("") { it.text }
        return Figure(name = name, shown = shown, rows = rows, say = say, after = f["after"]?.string ?: "")
    }

    /** Every figure a paragraph names. */
    fun figures(s: String): List<String> = pieces(s).mapNotNull { (it as? Piece.Fig)?.name }
}

/**
 * The table beside the tree, its figures as the page writes them.
 * fork: "3 of 52", the fork the walk stands at. walks: walks finished. found, all: "2 of", then the count of every
 * way, kept apart so neither breaks inside itself. run, pct: the drawn tree's branch for each meter of height, and
 * that against the real tree, as a percentage.
 */
data class LinesTally(val fork: String, val walks: String, val found: String, val all: String, val run: String, val pct: String) {
    constructor(record: LinesRecord, tree: LinesTree, tags: String) : this(figures(record, tree, tags))
    private constructor(f: List<String>) : this(f[0], f[1], f[2], f[3], f[4], f[5])

    private companion object {
        fun figures(record: LinesRecord, tree: LinesTree, tags: String): List<String> {
            val path = record.cur; val D = tree.DEPTH
            val fork = min(path.length + 1, D).toString() + " of " + D.toString()
            val walks = LinesJs.string(record.n)
            val found = record.found(D).toString() + " of"
            val all = linesGrouped(LinesJs.pow(2.0, D.toDouble()))
            val r = tree.run(record.drawn, tags); val p = r / LinesTree.REAL_PER * 100
            val pct = (if (p < 10) LinesJs.fixed(p, 2) else if (p < 100) LinesJs.fixed(p, 1) else linesGrouped(LinesJs.round(p))) + "%"
            val run = if (r < 100) LinesJs.fixed(r, 2) else linesGrouped(LinesJs.round(r))
            return listOf(fork, walks, found, all, run, pct)
        }
    }
}

/**
 * The hand on the tree: one position from the finger and the scroll, and its speed, acceleration and jerk, each
 * smoothed, turning the forks level by level. On the page the position is where the pointer is across the window and
 * how far the page has scrolled; here a finger dragged across the tree and the screen's scroll.
 *
 * A Swift struct there, a class here: step() changes the hand it is called on.
 */
class LinesHand {
    /** Where the finger is across the tree, 0 to 1 (0.5 with none), and how far the screen has scrolled. */
    var x = 0.5
    var scrolled = 0.0
    /** The turn for each of the tree's four levels. */
    var push: List<Double> = listOf(0.0, 0.0, 0.0, 0.0)
        private set
    internal var lastPos = 0.0
    internal var vel = 0.0
    internal var acc = 0.0
    internal var jerk = 0.0
    internal var lastVel = 0.0
    internal var lastAcc = 0.0
    internal var begun = false

    /** One frame of dt seconds. `g`: the song's hold this frame (0 with none), which the hand gives way to. */
    fun step(dt: Double, g: Double = 0.0) {
        if (!(dt > 0)) return
        val pos = (x - 0.5) * 1.2 + scrolled / 700
        if (!begun) { begun = true; lastPos = pos }
        val v = (pos - lastPos) / dt; lastPos = pos; vel += (v - vel) * 0.25
        val a = (vel - lastVel) / dt; lastVel = vel; acc += (a - acc) * 0.2
        val j = (acc - lastAcc) / dt; lastAcc = acc; jerk += (j - jerk) * 0.15
        val want = doubleArrayOf(0.0, LinesPrint.clamp(vel * 0.05, -0.22, 0.22), LinesPrint.clamp(acc * 0.006, -0.2, 0.2),
                                 LinesPrint.clamp(jerk * 0.0006, -0.18, 0.18))
        val next = push.toDoubleArray()
        for (i in 0 until 4) next[i] += (want[i] * (1 - g) - next[i]) * 0.3
        push = next.toList()
    }
}

/**
 * The tree beside the glass, as a Pict in the page's 240 x 244 box: four pens of wood, the leaves, the blots, and the
 * ring at the fork the walk stands at.
 */
object LinesTreePicture {
    const val W = 240.0
    const val H = 244.0
    val BW: List<Double> = listOf(5.0, 3.4, 2.2, 1.3)

    /**
     * `t`: the tree's clock in seconds (0 holds it still); `walking`: the walk is at a fork (the ring shows); `ms`:
     * the wall clock for the ring's pulse; `still`: reduced motion.
     */
    fun draw(record: LinesRecord, tree: LinesTree, tags: String, t: Double, push: List<Double>, walking: Boolean, ms: Double,
             still: Boolean, ink: RGBA, song: Double = 0.0): Pict {
        val g = Pict(W, H)
        val paths = record.drawn
        val L = tree.layout(paths, tags, t = if (still) 0.0 else t, amp = 0.035 * (1 + LinesPrint.TREE_K * song), x = 120.0, y = 236.0,
                            len = tree.fit(paths, 172.0), crown = 2, push = push, at = if (walking) record.cur else null)
        if (L.blot.isNotEmpty()) g.fill(LinesPath.read(L.blot), ink.at(ink.a * 0.8))
        for (k in 0 until 4) if (L.wood[k].isNotEmpty()) g.stroke(LinesPath.read(L.wood[k]), Pen(BW[k], ink, cap = Cap.ROUND, join = Join.ROUND))
        if (L.leaf.isNotEmpty()) g.stroke(LinesPath.read(L.leaf), Pen(1.3, ink, cap = Cap.ROUND, join = Join.ROUND))
        val tip = L.tip
        if (walking && tip != null) {
            // the ring's pulse is the one sine the Swift takes from the system's library, not the page's: so here too
            val op = if (still) 0.7 else 0.45 + 0.35 * kotlin.math.sin(ms / 600)
            g.stroke(GPath.circle(tip.first, tip.second, 4.2), Pen(1.3, ink.at(ink.a * op), cap = Cap.ROUND, join = Join.ROUND))
        }
        return g
    }
}

/**
 * The shutter: the frame as it stands, on its ground, at `scale`, with "LINES" at the bottom left and the milestone at
 * the bottom right in the frame's mono face.
 */
object LinesShutter {
    fun draw(frame: Pict, w: Double, h: Double, scale: Double, path: String, ground: RGBA, ink: RGBA): Pict {
        val cw = w * scale; val ch = h * scale
        val g = Pict(cw, ch)
        g.fill(GPath.rect(0.0, 0.0, cw, ch), ground)
        g.save()
        g.transform(Affine.scale(scale))
        for (op in frame.ops) g.add(op)
        g.restore()
        val size = roundedAway(cw / 70)
        g.text(Words("LINES", x = cw * 0.03, y = ch * 0.97, face = Face.MONO, size = size, align = Align.LEFT, fill = ink))
        g.text(Words("MILESTONE " + linesGrouped(LinesTree.index(path).toDouble()), x = cw * 0.97, y = ch * 0.97, face = Face.MONO,
                     size = size, align = Align.RIGHT, fill = ink))
        return g
    }
    /** The file's name, as the page names it. */
    fun name(path: String): String = "lines-" + LinesTree.index(path).toString() + ".png"
}
