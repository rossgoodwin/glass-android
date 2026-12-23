package com.rossgoodwin.glass.core.draw

import java.math.BigDecimal
import java.math.RoundingMode

/*
 * A Pict as SVG text, so a picture can be looked at where no screen is: a test prints it, and a browser opens it.
 * Ported from Glass for iOS (GlassCore's SVG.swift). The app never uses this; it draws the Pict itself.
 * fontCSS may add @font-face rules so a browser finds the faces.
 */
object SVG {
    fun render(p: Pict, fontCSS: String = ""): String {
        val w = Writer()
        w.out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${n(p.w)}\" height=\"${n(p.h)}\" viewBox=\"0 0 ${n(p.w)} ${n(p.h)}\">")
        if (fontCSS.isNotEmpty()) w.out.append("<style>$fontCSS</style>")
        w.ops(p.ops)
        w.out.append("</svg>")
        return w.out.toString()
    }

    /** A number to a few places, with no trailing zeros, rounded as C's printf rounds. */
    internal fun n(x: Double, places: Int = 2): String {
        if (!x.isFinite()) return "0"
        var t = BigDecimal(x).setScale(places, RoundingMode.HALF_EVEN).toPlainString()
        if (t.contains('.')) { t = t.trimEnd('0'); if (t.endsWith(".")) t = t.dropLast(1) }
        return if (t == "-0") "0" else t
    }
    private fun c255(v: Double): Int = roundAway(v * 255).toInt()
    internal fun col(c: RGBA): String = "rgb(${c255(c.r)},${c255(c.g)},${c255(c.b)})"
    internal fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private fun roundAway(x: Double): Double = if (x < 0) -Math.floor(-x + 0.5) else Math.floor(x + 0.5)

    internal fun d(p: GPath): String {
        val s = StringBuilder()
        for (e in p.els) {
            when (e) {
                is PathEl.Move -> s.append("M${n(e.x)} ${n(e.y)}")
                is PathEl.Line -> s.append("L${n(e.x)} ${n(e.y)}")
                is PathEl.Curve -> s.append("C${n(e.c1x)} ${n(e.c1y)} ${n(e.c2x)} ${n(e.c2y)} ${n(e.x)} ${n(e.y)}")
                is PathEl.Circle -> s.append("M${n(e.x + e.r)} ${n(e.y)}A${n(e.r)} ${n(e.r)} 0 1 1 ${n(e.x - e.r)} ${n(e.y)}A${n(e.r)} ${n(e.r)} 0 1 1 ${n(e.x + e.r)} ${n(e.y)}Z")
                PathEl.Close -> s.append("Z")
            }
        }
        return s.toString()
    }

    private class Writer {
        val out = StringBuilder()
        var id = 0
        var open: MutableList<Int> = mutableListOf(0)
        var blend = Blend.NORMAL
        var blendStack: MutableList<Blend> = ArrayList()

        fun next(): String { id += 1; return "k$id" }
        fun group(attrs: String) { out.append("<g $attrs>"); open[open.size - 1] += 1 }

        fun paint(f: Fill): String = when (f) {
            is Fill.Solid -> "fill=\"${col(f.color)}\" fill-opacity=\"${n(f.color.a)}\""
            is Fill.Radial -> {
                val i = next()
                out.append("<defs><radialGradient id=\"$i\" gradientUnits=\"userSpaceOnUse\" cx=\"${n(f.cx)}\" cy=\"${n(f.cy)}\" r=\"${n(f.r)}\"${tf(f.space)}>${stopList(f.stops)}</radialGradient></defs>")
                "fill=\"url(#$i)\""
            }
            is Fill.Linear -> {
                val i = next()
                out.append("<defs><linearGradient id=\"$i\" gradientUnits=\"userSpaceOnUse\" x1=\"${n(f.x0)}\" y1=\"${n(f.y0)}\" x2=\"${n(f.x1)}\" y2=\"${n(f.y1)}\"${tf(f.space)}>${stopList(f.stops)}</linearGradient></defs>")
                "fill=\"url(#$i)\""
            }
        }
        fun matrix(a: Affine) = "matrix(${n(a.a, 6)} ${n(a.b, 6)} ${n(a.c, 6)} ${n(a.d, 6)} ${n(a.tx, 4)} ${n(a.ty, 4)})"
        fun tf(a: Affine?): String = if (a == null) "" else " gradientTransform=\"${matrix(a)}\""
        fun stopList(s: List<Stop>): String = s.joinToString("") { "<stop offset=\"${n(it.at)}\" stop-color=\"${col(it.color)}\" stop-opacity=\"${n(it.color.a)}\"/>" }
        val mix: String get() = if (blend == Blend.PLUS_LIGHTER) " style=\"mix-blend-mode:plus-lighter\"" else ""

        fun stroke(pen: Pen): String {
            var s = "fill=\"none\" stroke=\"${col(pen.color)}\" stroke-opacity=\"${n(pen.color.a)}\" stroke-width=\"${n(pen.w)}\""
            pen.dash?.let { dd -> s += " stroke-dasharray=\"${dd.joinToString(" ") { n(it) }}\"" }
            if (pen.cap != Cap.BUTT) s += " stroke-linecap=\"${if (pen.cap == Cap.ROUND) "round" else "square"}\""
            if (pen.join == Join.ROUND) s += " stroke-linejoin=\"round\""
            return s
        }

        fun ops(list: List<DrawOp>) {
            for (o in list) {
                when (o) {
                    DrawOp.Save -> { open.add(0); blendStack.add(blend) }
                    DrawOp.Restore -> {
                        out.append("</g>".repeat(open.removeAt(open.size - 1))); if (open.isEmpty()) open = mutableListOf(0)
                        blend = if (blendStack.isEmpty()) Blend.NORMAL else blendStack.removeAt(blendStack.size - 1)
                    }
                    is DrawOp.Transform -> group("transform=\"${matrix(o.m)}\"")
                    is DrawOp.Clip -> {
                        val i = next()
                        if (o.inverse) {
                            out.append("<defs><mask id=\"$i\" maskUnits=\"userSpaceOnUse\" x=\"-10000\" y=\"-10000\" width=\"20000\" height=\"20000\"><rect x=\"-10000\" y=\"-10000\" width=\"20000\" height=\"20000\" fill=\"white\"/><path d=\"${d(o.path)}\" fill=\"black\"/></mask></defs>")
                            group("mask=\"url(#$i)\"")
                        } else {
                            out.append("<defs><clipPath id=\"$i\"><path d=\"${d(o.path)}\"/></clipPath></defs>")
                            group("clip-path=\"url(#$i)\"")
                        }
                    }
                    is DrawOp.SetBlend -> blend = o.blend
                    is DrawOp.FillPath -> { val a = paint(o.fill); out.append("<path d=\"${d(o.path)}\" $a$mix/>") }
                    is DrawOp.StrokePath -> out.append("<path d=\"${d(o.path)}\" ${stroke(o.pen)}$mix/>")
                    is DrawOp.Text -> text(o.words)
                    is DrawOp.Layer -> layer(o.ops, o.alpha)
                }
            }
        }

        fun text(t: Words) {
            val fam = when (t.face) {
                Face.MONO -> "'DM Mono', monospace"
                Face.CLOCK, Face.FIGURE -> "'Sofia Sans Extra Condensed', sans-serif"
                Face.GLYPH -> "'Noto Sans Symbols 2', 'Noto Sans Symbols', 'Apple Symbols', 'Segoe UI Symbol', serif"
                Face.BLACKLETTER -> "'Manufacturing Consent', serif"
                Face.SERIF, Face.SERIF_ITALIC -> "'EB Garamond', serif"
                Face.SCRIPT -> "'Pinyon Script', cursive"
            }
            val anchor = when (t.align) { Align.CENTER -> "middle"; Align.LEFT -> "start"; Align.RIGHT -> "end" }
            var a = "x=\"${n(t.x)}\" y=\"${n(t.y)}\" font-family=\"$fam\" font-size=\"${n(t.size)}\" text-anchor=\"$anchor\""
            if (t.face == Face.FIGURE) a += " font-weight=\"300\"" else if (t.face == Face.CLOCK) a += " font-weight=\"250\""
            if (t.face == Face.SERIF_ITALIC) a += " font-style=\"italic\""
            if (t.spacing != 0.0) a += " letter-spacing=\"${n(t.spacing * t.size)}\""
            a += t.fill?.let { " fill=\"${col(it)}\" fill-opacity=\"${n(it.a)}\"" } ?: " fill=\"none\""
            t.stroke?.let { s -> a += " stroke=\"${col(s.color)}\" stroke-opacity=\"${n(s.color.a)}\" stroke-width=\"${n(s.w)}\"" }
            out.append("<text $a$mix>${esc(t.text)}</text>")
        }

        /** A fill at its own strength, in grey v. */
        fun tinted(f: Fill, v: Double): Fill = when (f) {
            is Fill.Solid -> Fill.Solid(RGBA(v, v, v, f.color.a))
            is Fill.Radial -> f.copy(stops = f.stops.map { Stop(it.at, RGBA(v, v, v, it.color.a)) })
            is Fill.Linear -> f.copy(stops = f.stops.map { Stop(it.at, RGBA(v, v, v, it.color.a)) })
        }

        fun layer(inner: List<DrawOp>, alpha: Double) {
            val body = ArrayList<DrawOp>(); val cut = ArrayList<DrawOp>(); val only = ArrayList<DrawOp>(); var mode = Blend.NORMAL
            for (o in inner) {
                if (o is DrawOp.SetBlend) { mode = o.blend; if (o.blend != Blend.DESTINATION_OUT && o.blend != Blend.DESTINATION_IN) body.add(o); continue }
                when (mode) { Blend.DESTINATION_OUT -> cut.add(o); Blend.DESTINATION_IN -> only.add(o); else -> body.add(o) }
            }
            var attrs = "opacity=\"${n(alpha)}\" style=\"isolation:isolate\""; var wrap = 0
            for ((list, ground, ink) in listOf(Triple(cut, "white", 0.0), Triple(only, "black", 1.0))) {
                if (list.isEmpty()) continue
                val i = next()
                val m = StringBuilder("<rect x=\"-10000\" y=\"-10000\" width=\"20000\" height=\"20000\" fill=\"$ground\"/>")
                for (o in list) {
                    if (o !is DrawOp.FillPath) continue
                    val a = paint(tinted(o.fill, ink)); m.append("<path d=\"${d(o.path)}\" $a/>")
                }
                out.append("<defs><mask id=\"$i\" maskUnits=\"userSpaceOnUse\" x=\"-10000\" y=\"-10000\" width=\"20000\" height=\"20000\">$m</mask></defs>")
                if (attrs.contains(" mask=")) { out.append("<g mask=\"url(#$i)\">"); wrap += 1 } else attrs += " mask=\"url(#$i)\""
            }
            out.append("<g $attrs>")
            val keepOpen = open; val keepBlend = blend; open = mutableListOf(0); blend = Blend.NORMAL
            ops(body)
            out.append("</g>".repeat(open.sum()))
            open = keepOpen; blend = keepBlend
            out.append("</g>" + "</g>".repeat(wrap))
        }
    }
}
