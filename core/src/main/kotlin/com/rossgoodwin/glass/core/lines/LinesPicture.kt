package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Words
import com.rossgoodwin.glass.core.runes.RuneDrawing
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneMark
import com.rossgoodwin.glass.core.runes.RunePoint
import com.rossgoodwin.glass.core.runes.drawing

// What the print shows, as a Pict for the renderer; ported from the iOS app's GlassCore. The page builds an SVG and
// lets the browser draw it; this draws the same groups in the same order, in the frame's own units (W by H, the page's
// viewBox), from the state LinesPrint leaves after a frame:
//
//   the field     one group, stroked in ink at 1 with round ends, at the field's opacity (0.3 + 0.45 wild): the wedge
//                 at 0.2, then each pattern's group at its look (the fall's own, pulsing), each band at its share;
//   the past      every picture passed, stroked at 1.75, where the field carries it, at its paleness;
//   the lines     the four lines at 1.7 with round ends, the group shaken and turned; each draws itself in as the page
//                 does with pathLength 1 and a dash offset going from 1 to 0;
//   the pictures  each at its place, turned and swollen, its parts in their own motions (LinesMotion, about each
//                 part's own box), a number as text, a picture gone to a rune as that rune, and a voice's said rune.
//
// The page's CSS transitions are kept too (`fades`, on unless the system asks for reduced motion): a picture's
// opacity over 0.7 s, eased, after its own delay (n * 0.07 s), so they come in like a line being written; a past
// picture's the same with no delay; a line's dash offset over 1.5 s and its opacity over 1.1 s. Each starts from what
// was showing when its target moved, as a browser's does; so draw every frame the print runs (a fade starts at the
// first draw that sees its target move).
//
// A part's motion runs from when the picture first showed, the page's animations starting as their element goes in.
//
// Pen has no dash offset (and the page's running water, rain and the lines' drawing-in are offsets moving), so dashes
// are cut out as geometry here (LinesPath.dashed). Text is in the mono face.
class LinesPicture(val print: LinesPrint) {
    var ink: RGBA = INK
    var grey: RGBA = GREY
    /** The page's ground behind the frame, or null to leave it to the caller. */
    var ground: RGBA? = null
    /** The CSS transitions (off for reduced motion). */
    var fades: Boolean = true

    // ---- what the browser keeps between frames: read paths, when each picture went in, the transitions running
    internal val paths = HashMap<String, GPath>()
    internal val boxes = HashMap<String, LinesPath.Box>()
    internal fun path(d: String): GPath {
        paths[d]?.let { return it }
        val p = LinesPath.read(d)
        if (paths.size > 4000) { paths.clear(); boxes.clear() }
        paths[d] = p
        return p
    }
    internal fun bounds(d: String): LinesPath.Box {
        boxes[d]?.let { return it }
        val b = LinesPath.bounds(path(d)) ?: LinesPath.Box(0.0, 0.0, 0.0, 0.0)
        boxes[d] = b
        return b
    }
    internal class Tween(val from: Double, val to: Double, val start: Double, val dur: Double, val delay: Double) {
        fun at(ms: Double): Double {
            val p = if (dur <= 0) 1.0 else (ms - start - delay) / dur
            if (p <= 0) return from
            if (p >= 1) return to
            return from + (to - from) * LinesMotion.ease("ease", p)
        }
    }
    /**
     * A transition's name: the picture it belongs to (held by identity; null for the four lines) and which of its
     * properties. The Swift keys them by the object's identity written into a string.
     */
    internal class Key(val o: Any?, val what: String) {
        override fun equals(other: Any?): Boolean = other is Key && other.o === o && other.what == what
        override fun hashCode(): Int = System.identityHashCode(o) * 31 + what.hashCode()
    }
    internal val tweens = HashMap<Key, Tween>()
    internal val born = java.util.IdentityHashMap<Any, Double>()
    /** The value a transitioned property shows at ms, `to` being what the page last set it to. */
    internal fun eased(key: Key, to: Double, ms: Double, dur: Double, delay: Double = 0.0): Double {
        var t = tweens[key]
        if (t == null) { tweens[key] = Tween(to, to, ms, 0.0, 0.0); return to }
        if (t.to != to) {
            t = if (fades) Tween(t.at(ms), to, ms, dur * 1000, delay * 1000) else Tween(to, to, ms, 0.0, 0.0)
            tweens[key] = t
        }
        return t.at(ms)
    }

    /** The frame as it shows at `ms` on the print's clock (the time its last frame ran, by default). */
    fun draw(ms: Double? = null): Pict {
        val P = print; val at = ms ?: P.ms
        val g = Pict(P.W, P.H)
        // forget what's gone, so a new picture never takes an old one's place in the browser's memory
        val live = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
        live.addAll(P.items); live.addAll(P.pastDrawn)
        born.keys.retainAll { live.contains(it) }
        tweens.keys.retainAll { it.o == null || live.contains(it.o) }

        ground?.let { g.fill(GPath.rect(0.0, 0.0, P.W, P.H), it) }
        drawField(g)
        drawPast(g, at)
        drawLines(g, at)
        for (it in P.items) drawItem(g, it, at)
        return g
    }

    internal fun drawField(g: Pict) {
        val P = print; val pen = Pen(1.0, ink, cap = Cap.ROUND, join = Join.ROUND)
        g.layer(alpha = P.fieldOp?.let { number(it) } ?: 1.0) {
            g.stroke(path(P.pie), Pen(1.0, ink.at(0.2), cap = Cap.ROUND, join = Join.ROUND))
            for (L in P.layers) {
                val bands = LinesPrint.bands(L.name)
                g.layer(alpha = number(L.op) ?: 1.0) {
                    for ((b, d) in L.d.withIndex()) {
                        if (d == "M0 0") continue
                        g.stroke(path(d), pen.copy(color = ink.at(bands[b])))
                    }
                }
            }
        }
    }

    internal fun drawPast(g: Pict, ms: Double) {
        for (it in print.pastDrawn) {
            val op = eased(Key(it, "op"), it.opacity ?: 0.0, ms, dur = 0.7)
            if (op <= 0.001) continue
            g.layer(alpha = op) {
                g.save()
                g.transform(LinesPath.transform(it.transform ?: "").after(LinesPath.transform(it.inner)))
                for (q in LinesPrint.partsOf(it.k)) {
                    if (q.fill) g.fill(path(q.d), ink) else g.stroke(path(q.d), Pen(1.75, ink, cap = Cap.ROUND, join = Join.ROUND))
                }
                g.restore()
            }
        }
    }

    internal fun drawLines(g: Pict, ms: Double) {
        val P = print
        g.save()
        P.linesTransform?.let { g.transform(LinesPath.transform(it)) }
        for (i in 0 until 4) {
            val on = P.lineOn[i]
            val off = eased(Key(null, "line$i.off"), if (on == true) 0.0 else 1.0, ms, dur = 1.5)
            val op = eased(Key(null, "line$i.op"), if (on == true) 1.0 else 0.0, ms, dur = 1.1)
            if (op <= 0.001 || off >= 1) continue
            val p = path(P.lineD[i]); val pen = Pen(1.7, ink.at(op), cap = Cap.ROUND, join = Join.MITER)
            // pathLength 1, dasharray 1: one dash the length of the line and a gap as long, slid back by the offset
            g.stroke(if (off <= 0) p else LinesPath.dashed(p, pattern = listOf(1.0), offset = off, scale = LinesPath.length(p)), pen)
        }
        g.restore()
    }

    internal fun drawItem(g: Pict, it: LinesPrint.Item, ms: Double) {
        if (born[it] == null) born[it] = ms
        val op = eased(Key(it, "op"), it.opacity, ms, dur = 0.7, delay = seconds(it.delay))
        if (op <= 0.001) return
        val t = (ms - born[it]!!) / 1000; val size = it.size; val color = if (it.out) grey else ink
        g.layer(alpha = op) {
            g.save()
            g.transform(LinesPath.transform(it.transform))
            val seed = it.rune
            if (seed != null) {
                rune(g, seed, size)
            } else if (it.k.startsWith("#")) {
                val text = it.k.substring(1)
                g.text(Words(text, x = number(LinesPrint.f1(size / 2))!!, y = number(LinesPrint.f1(size * 0.68))!!, face = Face.MONO,
                             size = number(LinesPrint.f1(size * (if (it.k.length > 3) 0.44 else 0.58)))!!, align = Align.CENTER, fill = color))
            } else {
                g.save()
                g.transform(Affine.scale(number(LinesJs.fixed(size / 24, 3))!!))
                for (q in LinesPrint.partsOf(it.k)) {
                    if (it.k == "voice" && q.m == "blink") continue   // what a voice says goes in as a rune
                    if (q.fill) { g.fill(path(q.d), color); continue }
                    part(g, q, color, t)
                }
                g.restore()
                val said = it.said
                if (it.k == "voice" && said != null) {
                    g.save()
                    g.transform(Affine.translate(number(LinesPrint.f1(size * 0.26))!!, number(LinesPrint.f1(size * 0.17))!!))
                    rune(g, said, size * 0.48)
                    g.restore()
                }
            }
            g.restore()
        }
    }

    /** One stroked part in its motion: turned, scaled and shifted about its own box, faded, its dashes running. */
    internal fun part(g: Pict, q: LinesIcons.Part, color: RGBA, t: Double) {
        var p = path(q.d)
        val pen = Pen(1.75, color, cap = Cap.ROUND, join = Join.ROUND)
        val pose = LinesMotion.pose(q.m, t, delay = LinesMotion.pageDelay(0.0))
        if (pose == null) { g.stroke(p, pen); return }
        pose.dashes?.let { p = LinesPath.dashed(p, pattern = it, offset = pose.dash) }
        val pn = pen.copy(color = color.at(color.a * pose.opacity))
        g.save()
        g.transform(pose.affine(box = bounds(q.d)))
        g.stroke(p, pn)
        g.restore()
    }

    /** The page's rune(seed, size): the rune in a box `size` across, with the pictures' round pen, in ink. */
    internal fun rune(g: Pict, seed: Long, size: Double) {
        val k = size / 74
        g.save()
        g.transform(Affine.translate(number(LinesPrint.f1(size / 2 - 50 * k))!!, number(LinesPrint.f1(size / 2 - 50 * k))!!)
            .after(Affine.scale(number(LinesJs.fixed(k, 3))!!)))
        lay(g, LinesPrint.rune(seed).drawing(weight = 1.75 / k * (size / 24), ends = RuneEnds.ROUND), ink)
        g.restore()
    }

    companion object {
        val INK: RGBA = RGBA.rgb(0x23, 0x40, 0xA8)
        val GREY: RGBA = RGBA.rgb(0x5A, 0x5F, 0x6E)
        val GROUND: RGBA = RGBA.rgb(0xFB, 0xFB, 0xF8)

        /** A number the print wrote (LinesJs.num or fixed: plain decimals), read back; null for anything else. */
        private fun number(s: String): Double? = s.toDoubleOrNull()
        internal fun seconds(s: String): Double = number(if (s.endsWith("s")) s.dropLast(1) else s) ?: 0.0

        /**
         * A rune's drawing laid into a picture, in the rune's own 100-unit box (the iOS drawing code's
         * RunePicture.lay, brought here because the drawing package doesn't hold it).
         */
        private fun lay(g: Pict, d: RuneDrawing, color: RGBA) {
            fun shapes(list: List<List<RunePoint>>): GPath {
                val p = GPath()
                for (o in list) if (o.size > 2) p.poly(o.map { doubleArrayOf(it.x, it.y) }, closed = true)
                return p
            }
            // the strokes and the joints apart: the two can wind opposite ways and would cancel in one path
            g.fill(shapes(d.outlines), color)
            g.fill(shapes(d.joints), color)
            if (d.segments.isNotEmpty()) {
                val p = GPath()
                for (s in d.segments) {
                    p.move(s.start.x, s.start.y)
                    val c = s.control
                    if (c != null) {
                        p.els.add(PathEl.Curve(s.start.x + 2.0 / 3 * (c.x - s.start.x), s.start.y + 2.0 / 3 * (c.y - s.start.y),
                                               s.end.x + 2.0 / 3 * (c.x - s.end.x), s.end.y + 2.0 / 3 * (c.y - s.end.y), s.end.x, s.end.y))
                    } else p.line(s.end.x, s.end.y)
                }
                g.stroke(p, Pen(d.width, color, cap = Cap.ROUND, join = Join.ROUND))
            }
            d.ring?.let { r -> g.stroke(GPath.circle(r.centre.x, r.centre.y, r.radius), Pen(d.width, color)) }
            when (val m = d.mark) {
                is RuneMark.Disc -> g.fill(GPath.circle(m.centre.x, m.centre.y, m.radius), color)
                is RuneMark.Square -> g.fill(GPath.rect(m.origin.x, m.origin.y, m.origin.x + m.side, m.origin.y + m.side), color)
                null -> {}
            }
        }
    }
}
