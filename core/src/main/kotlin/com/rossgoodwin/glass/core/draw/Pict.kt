package com.rossgoodwin.glass.core.draw

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * A picture as a list of drawing operations: what it is, with nothing of how a screen draws it. Ported from Glass for
 * iOS (GlassCore's Pict.swift). The flight's pictures are written as one of these in core; the app replays the list
 * onto an Android Canvas, and SVG.kt writes it as SVG text for a test.
 *
 * Coordinates are the picture's own points, y down. Angles are degrees clockwise from three o'clock.
 *
 * Text: letter spacing (a share of the size) goes after every letter, and a centered line counts the spacing after
 * its last letter, so it sits half a spacing left of the middle. A renderer must do the same for a place worked out
 * here to land where it is meant.
 */

data class RGBA(val r: Double, val g: Double, val b: Double, val a: Double = 1.0) {
    fun at(a: Double): RGBA = RGBA(r, g, b, max(0.0, min(1.0, a)))
    companion object {
        fun rgb(r: Int, g: Int, b: Int): RGBA = RGBA(r / 255.0, g / 255.0, b / 255.0)
    }
}

sealed class PathEl {
    data class Move(val x: Double, val y: Double) : PathEl()
    data class Line(val x: Double, val y: Double) : PathEl()
    /** Two control points, then the end. */
    data class Curve(val c1x: Double, val c1y: Double, val c2x: Double, val c2y: Double, val x: Double, val y: Double) : PathEl()
    /** A whole circle as its own subpath, from three o'clock, clockwise. */
    data class Circle(val x: Double, val y: Double, val r: Double) : PathEl()
    object Close : PathEl()
}

class GPath(els: List<PathEl> = emptyList()) {
    val els: MutableList<PathEl> = ArrayList(els)
    val isEmpty: Boolean get() = els.isEmpty()

    fun move(x: Double, y: Double) { els.add(PathEl.Move(x, y)) }
    fun line(x: Double, y: Double) { els.add(PathEl.Line(x, y)) }
    fun curve(c1x: Double, c1y: Double, c2x: Double, c2y: Double, x: Double, y: Double) { els.add(PathEl.Curve(c1x, c1y, c2x, c2y, x, y)) }
    fun close() { els.add(PathEl.Close) }
    fun circle(x: Double, y: Double, r: Double) { els.add(PathEl.Circle(x, y, r)) }
    fun poly(pts: List<DoubleArray>, closed: Boolean = false) {
        for ((i, q) in pts.withIndex()) { if (i == 0) move(q[0], q[1]) else line(q[0], q[1]) }
        if (closed && pts.isNotEmpty()) close()
    }
    fun arc(cx: Double, cy: Double, r: Double, start: Double, sweep: Double, newSub: Boolean = true) {
        val n = max(2, ceil(abs(sweep) / 3).toInt())
        for (i in 0..n) {
            val a = (start + sweep * i.toDouble() / n.toDouble()) * Math.PI / 180
            val x = cx + r * cos(a); val y = cy + r * sin(a)
            if (i == 0 && newSub) move(x, y) else line(x, y)
        }
    }
    fun copy(): GPath = GPath(els)

    override fun equals(other: Any?): Boolean = other is GPath && other.els == els
    override fun hashCode(): Int = els.hashCode()
    override fun toString(): String = "GPath($els)"

    companion object {
        fun circle(x: Double, y: Double, r: Double): GPath = GPath().also { it.circle(x, y, r) }
        fun line(x0: Double, y0: Double, x1: Double, y1: Double): GPath = GPath().also { it.move(x0, y0); it.line(x1, y1) }
        fun poly(pts: List<DoubleArray>, closed: Boolean = false): GPath = GPath().also { it.poly(pts, closed) }
        fun rect(x0: Double, y0: Double, x1: Double, y1: Double): GPath =
            poly(listOf(doubleArrayOf(x0, y0), doubleArrayOf(x1, y0), doubleArrayOf(x1, y1), doubleArrayOf(x0, y1)), closed = true)
    }
}

enum class Cap { BUTT, ROUND, SQUARE }
enum class Join { MITER, ROUND }

data class Pen(val w: Double, val color: RGBA, val dash: List<Double>? = null, val cap: Cap = Cap.BUTT, val join: Join = Join.MITER)

data class Stop(val at: Double, val color: RGBA)

data class Affine(val a: Double, val b: Double, val c: Double, val d: Double, val tx: Double, val ty: Double) {
    fun apply(x: Double, y: Double): DoubleArray = doubleArrayOf(a * x + c * y + tx, b * x + d * y + ty)
    val inverted: Affine?
        get() {
            val det = a * d - b * c
            if (det == 0.0 || !det.isFinite()) return null
            return Affine(d / det, -b / det, -c / det, a / det, (c * ty - d * tx) / det, (b * tx - a * ty) / det)
        }
    /** This transform applied after `o`: a point goes through `o` first. */
    fun after(o: Affine): Affine =
        Affine(a * o.a + c * o.b, b * o.a + d * o.b, a * o.c + c * o.d, b * o.c + d * o.d, a * o.tx + c * o.ty + tx, b * o.tx + d * o.ty + ty)

    companion object {
        val identity = Affine(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        fun translate(x: Double, y: Double) = Affine(1.0, 0.0, 0.0, 1.0, x, y)
        fun scale(s: Double) = Affine(s, 0.0, 0.0, s, 0.0, 0.0)
        fun rotate(deg: Double): Affine { val r = deg * Math.PI / 180; return Affine(cos(r), sin(r), -sin(r), cos(r), 0.0, 0.0) }
    }
}

sealed class Fill {
    data class Solid(val color: RGBA) : Fill()
    data class Radial(val cx: Double, val cy: Double, val r: Double, val stops: List<Stop>, val space: Affine? = null) : Fill()
    data class Linear(val x0: Double, val y0: Double, val x1: Double, val y1: Double, val stops: List<Stop>, val space: Affine? = null) : Fill()
}

/** The faces a picture's words are set in. The last four are the certificate's. */
enum class Face { MONO, CLOCK, FIGURE, GLYPH, BLACKLETTER, SERIF, SERIF_ITALIC, SCRIPT }
enum class Align { LEFT, CENTER, RIGHT }

data class Words(
    val text: String, val x: Double, val y: Double, val face: Face, val size: Double, val spacing: Double = 0.0,
    val align: Align = Align.CENTER, val fill: RGBA? = null, val stroke: Pen? = null,
)

enum class Blend { NORMAL, PLUS_LIGHTER, DESTINATION_OUT, DESTINATION_IN }

sealed class DrawOp {
    /** Save and Restore keep the transform, the clip and the blend. */
    object Save : DrawOp()
    object Restore : DrawOp()
    /** Concatenated onto the current one. */
    data class Transform(val m: Affine) : DrawOp()
    /** inverse: draw only outside it. */
    data class Clip(val path: GPath, val inverse: Boolean) : DrawOp()
    data class SetBlend(val blend: Blend) : DrawOp()
    data class FillPath(val path: GPath, val fill: Fill) : DrawOp()
    data class StrokePath(val path: GPath, val pen: Pen) : DrawOp()
    data class Text(val words: Words) : DrawOp()
    /** Drawn on its own, then laid down at alpha. */
    data class Layer(val ops: List<DrawOp>, val alpha: Double) : DrawOp()
}

class Pict(var w: Double, var h: Double) {
    val ops: MutableList<DrawOp> = ArrayList()
    private val stack: MutableList<MutableList<DrawOp>> = ArrayList()

    fun add(o: DrawOp) { if (stack.isEmpty()) ops.add(o) else stack[stack.size - 1].add(o) }
    fun save() = add(DrawOp.Save)
    fun restore() = add(DrawOp.Restore)
    fun transform(m: Affine) = add(DrawOp.Transform(m))
    fun clip(p: GPath, inverse: Boolean = false) = add(DrawOp.Clip(p, inverse))
    fun blend(b: Blend) = add(DrawOp.SetBlend(b))
    fun fill(p: GPath, f: Fill) { if (!p.isEmpty) add(DrawOp.FillPath(p, f)) }
    fun fill(p: GPath, c: RGBA) { if (c.a > 0.002) fill(p, Fill.Solid(c)) }
    fun stroke(p: GPath, pen: Pen) { if (!p.isEmpty && pen.color.a > 0.001 && pen.w > 0) add(DrawOp.StrokePath(p, pen)) }
    fun text(t: Words) {
        if (t.text.isNotEmpty() && ((t.fill?.a ?: 0.0) > 0.002 || (t.stroke?.color?.a ?: 0.0) > 0.002)) add(DrawOp.Text(t))
    }
    fun layer(alpha: Double = 1.0, body: () -> Unit) {
        stack.add(ArrayList()); body(); val inner = stack.removeAt(stack.size - 1)
        if (inner.isNotEmpty()) add(DrawOp.Layer(inner, alpha))
    }

    /** Every operation, the layers' insides in place of the layers. */
    val flat: List<DrawOp>
        get() {
            val out = ArrayList<DrawOp>()
            fun walk(l: List<DrawOp>) { for (o in l) { if (o is DrawOp.Layer) walk(o.ops) else out.add(o) } }
            walk(ops); return out
        }
}

/** How many letters a renderer counts in a line: whole characters, not the halves of a pair. */
fun String.letters(): Int = codePointCount(0, length)

class Metrics(val ascent: Double, val descent: Double, val top: Double, val bottom: Double)

/** Where the picture's words are measured. The app answers from the real faces; ApproxType answers from tables. */
interface Typeset {
    fun advance(s: String, face: Face, size: Double): Double
    fun metrics(face: Face, size: Double): Metrics
    fun width(s: String, face: Face, size: Double, spacing: Double): Double = advance(s, face, size) + s.letters() * spacing * size
}

/** Widths from tables, good enough to lay a picture out where no font is at hand. */
class ApproxType : Typeset {
    private fun count(s: String): Int { var n = 0; var i = 0; while (i < s.length) { val c = s.codePointAt(i); if (c != 0xFE0E) n++; i += Character.charCount(c) }; return n }
    override fun advance(s: String, face: Face, size: Double): Double = when (face) {
        Face.MONO -> count(s) * 0.6 * size
        Face.CLOCK -> s.fold(0.0) { acc, ch -> acc + (sofia[ch] ?: 500.0) } / 1000 * size
        Face.FIGURE -> s.fold(0.0) { acc, ch -> acc + (sofia300[ch] ?: 500.0) } / 1000 * size
        Face.GLYPH -> count(s) * 0.8 * size
        Face.BLACKLETTER, Face.SERIF, Face.SERIF_ITALIC, Face.SCRIPT -> face.advances?.advance(s, size) ?: 0.0
    }
    override fun metrics(face: Face, size: Double): Metrics = when (face) {
        Face.MONO -> Metrics(-0.992 * size, 0.31 * size, -1.1 * size, 0.35 * size)
        Face.CLOCK, Face.FIGURE -> Metrics(-0.9 * size, 0.3 * size, -0.95 * size, 0.32 * size)
        Face.GLYPH -> Metrics(-0.9 * size, 0.25 * size, -1.05 * size, 0.3 * size)
        Face.BLACKLETTER, Face.SERIF, Face.SERIF_ITALIC, Face.SCRIPT -> {
            val t = face.advances
            val a = (t?.ascent ?: 900.0) / (t?.em ?: 1000.0) * size; val d = (t?.descent ?: 300.0) / (t?.em ?: 1000.0) * size
            Metrics(-a, d, -a, d)
        }
    }
    companion object {
        private val sofia: Map<Char, Double> = mapOf('0' to 354.0, '1' to 272.0, '2' to 323.0, '3' to 333.0, '4' to 322.0, '5' to 311.0,
            '6' to 347.0, '7' to 310.0, '8' to 344.0, '9' to 351.0, ':' to 146.0)
        private val sofia300: Map<Char, Double> = mapOf('0' to 355.0, '1' to 274.0, '2' to 324.0, '3' to 334.0, '4' to 324.0, '5' to 312.0,
            '6' to 348.0, '7' to 311.0, '8' to 345.0, '9' to 352.0, '+' to 420.0, '-' to 290.0, '.' to 148.0, '%' to 573.0, '°' to 236.0,
            '/' to 224.0, 'k' to 304.0, 't' to 247.0, 's' to 283.0, ' ' to 138.0, '↑' to 817.0, '↓' to 817.0)
    }
}
