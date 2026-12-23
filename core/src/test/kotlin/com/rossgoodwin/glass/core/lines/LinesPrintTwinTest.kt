package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.drawing
import kotlin.test.Test
import kotlin.test.assertTrue

// The twins of the pictures (icons.json), the print and its frame (print.json), the record (record.json) and the walk
// (walk.json), through the shared harness (LinesTwin.run). The ops carry the names the page's answers were written
// under; the print's readout is built here in the shape the page's stand-in browser reads the page's own elements
// back, from what LinesPrint keeps.
//
// The Swift adds these to its LinesTwin in an extension; here they are extension members on the shared object, kept
// in LinesPrintOps (an extension can hold no value of its own). The pictures' test itself stays in
// LinesIconsTwinTest.kt, on these ops and the shared runner.
internal object LinesPrintOps {
    private val T = LinesTwin
    fun pickOut(l: List<LinesIcons.Pick>): LJ = T.arr(l.map { if (it.out != 0) T.arr(listOf(T.s(it.k), T.n(it.out))) else T.s(it.k) })

    val ICON_OPS: Map<String, (LJ) -> LJ> = mapOf(
        "icons.parts" to { a ->
            T.arr(T.strList(a["names"]).map { k ->
                LinesIcons.parts(k)?.let { ps -> T.arr(ps.map { T.arr(listOf(T.s(it.m), T.b(it.fill), T.s(it.d))) }) } ?: LinesJSON.Null
            })
        },
        "icons.words" to { _ -> LinesFixtures.words(); T.arr(LinesIcons.WORDS.map { T.arr(listOf(T.s(it.first), T.s(it.second))) }) },
        "icons.css" to { _ -> T.s(LinesMotion.css()) },
        "icons.of" to { a -> T.arr(T.strList(a["words"]).map { w -> LinesIcons.of(w)?.let { T.s(it) } ?: LinesJSON.Null }) },
        "icons.pick" to { a ->
            val t = T.str(a["text"])
            T.arr(listOf(0, 14, 3, 6).map { pickOut(LinesIcons.pick(t, it)) })
        },
    )

    // ---- the print (LinesPrint), read back in the shape the page's stand-in browser reads the page's own elements
    val book: LinesPrint.Book by lazy { LinesPrint.Book(T.story) }
    const val BASE = 1764600000000.0
    const val INK = "#2340A8"
    const val GREY = "#5A5F6E"
    fun f1(v: Double): String = LinesField.f1(v)
    fun fx(v: Double, d: Int): String = LinesJs.fixed(v, d)

    /** Every picture's part by name, as the stand-in browser names them: the first picture in the page's order to hold that path. */
    val PART: Map<String, String> by lazy {
        val o = HashMap<String, String>()
        for ((k, ps) in LinesIcons.ICON) for ((i, p) in ps.withIndex()) {
            val d = p.substring(p.indexOf('|') + 1)
            if (o[d] == null) o[d] = "@$k.$i"
        }
        o
    }
    fun path(attrs: List<Pair<String, String>>): String =
        attrs.joinToString(";") { (k, v) -> if (k == "d" && PART[v] != null) PART[v]!! else "$k=$v" }
    fun runeHtml(seed: Long, size: Double): String {
        val k = size / 74
        return "<g transform=\"translate(" + f1(size / 2 - 50 * k) + " " + f1(size / 2 - 50 * k) + ") scale(" + fx(k, 3) + ")\" style=\"color:" + INK + "\">" +
            LinesPrint.rune(seed).drawing(weight = 1.75 / k * (size / 24), ox = 0.0, oy = 0.0, ends = RuneEnds.ROUND).svg + "</g>"
    }
    fun small(name: String, i: Int): String {
        val P = LinesIcons.parts(name) ?: return ""
        return "<svg class=\"li\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.75\" stroke-linecap=\"round\" stroke-linejoin=\"round\" style=\"--d:-" +
            fx((i.toDouble() * 0.43) % 3.0, 2) + "s\" aria-hidden=\"true\">" +
            P.joinToString("") { "<path class=\"${it.m}\" d=\"${it.d}\"" + (if (it.fill) " fill=\"currentColor\"" else "") + "/>" } + "</svg>"
    }
    fun labelOut(L: LinesPrint.Label): LJ =
        T.obj("html" to T.s((if (L.pics.isEmpty()) "" else "<span class=\"ln-bi\">" + L.pics.withIndex().joinToString("") { small(it.value, it.index) } + "</span>") +
                            "<span class=\"ln-bw\"></span>"),
              "text" to T.s(L.text))
    fun itemOut(it: LinesPrint.Item): LJ {
        val ink = if (it.out) GREY else INK
        val drawn: LJ
        val r = it.rune
        if (r != null) drawn = T.s(runeHtml(r, it.size))
        else if (it.k.startsWith("#")) {
            drawn = T.arr(listOf(T.strs(listOf("t", f1(it.size / 2), f1(it.size * 0.68), f1(it.size * (if (it.k.length > 3) 0.44 else 0.58)), ink, "middle",
                                               "\"IBM Plex Mono\", ui-monospace, Menlo, monospace", "500", it.k.substring(1)))))
        } else {
            val parts = LinesPrint.partsOf(it.k).filter { q -> !(it.k == "voice" && q.m == "blink") }
            val g = T.strs(listOf("g", "scale(" + fx(it.size / 24, 3) + ")", ink,
                                  parts.joinToString(" ") { q -> path(if (q.fill) listOf("d" to q.d, "fill" to ink, "stroke" to "none") else listOf("class" to q.m, "d" to q.d)) }))
            val said = it.said
            drawn = if (said != null) T.arr(listOf(g, T.strs(listOf("s", "translate(" + f1(it.size * 0.26) + " " + f1(it.size * 0.17) + ")", runeHtml(said, it.size * 0.48)))))
                    else T.arr(listOf(g))
        }
        return T.arr(listOf(T.s(it.style), T.s(it.transform), T.n(it.opacity), T.s(it.delay), drawn))
    }
    fun printRead(P: LinesPrint): LJ {
        val field = ArrayList<Pair<String, LJ>>()
        P.fieldOp?.let { field.add("op" to T.s(it)) }
        field.add("pie" to T.s(P.pie))
        field.add("layers" to T.obj(P.layers.map { L -> L.name to T.obj("op" to T.s(L.op), "d" to T.strs(L.d)) }))
        return T.obj(
            "say" to T.s(P.say), "a" to labelOut(P.labelA), "b" to labelOut(P.labelB),
            "ro" to T.arr(listOf(T.s(P.roFork), T.s(P.roPath), T.s(P.roWays), T.b(P.readoutsOn), T.b(P.wholeShown), T.b(P.endedShown))),
            "items" to T.arr(P.items.map { itemOut(it) }),
            "lines" to T.obj("g" to (P.linesTransform?.let { T.s(it) } ?: LinesJSON.Null),
                             "each" to T.arr((0 until 4).map { i ->
                                 T.arr(listOf(T.s(P.lineD[i]), P.lineOn[i]?.let { T.s(if (it) "0" else "1") } ?: LinesJSON.Null,
                                              P.lineOn[i]?.let { T.s(if (it) "1" else "0") } ?: LinesJSON.Null))
                             })),
            "past" to T.arr(P.pastDrawn.map { it ->
                T.arr(listOf(it.transform?.let { t -> T.s(t) } ?: LinesJSON.Null, it.opacity?.let { o -> T.s(LinesJs.string(o)) } ?: LinesJSON.Null, T.s(it.inner),
                             T.s(LinesIcons.parts(it.k)!!.joinToString(" ") { q -> path(if (q.fill) listOf("d" to q.d, "fill" to INK, "stroke" to "none") else listOf("d" to q.d)) })))
            }),
            "field" to T.obj(field),
        )
    }
    fun songOf(v: LJ?): LinesPrint.Song? {
        if (v == null || v.isNull) return null
        return LinesPrint.Song(g = T.D(v["g"]), b = T.D(v["b"]), m = T.D(v["m"]), h = T.D(v["h"]))
    }
    /** An answer's letter out of a case (the Swift's ch; the shared object's ch goes the other way). */
    fun chr(v: LJ?): Char = T.str(v)[0]

    val PRINT_OPS: Map<String, (LJ) -> LJ> = mapOf(
        "print.run" to { a ->
            var clock = 0.0
            val P = LinesPrint(book = book, still = a["still"]!!.bool!!, now = { BASE + clock })
            P.viewW = T.d(a["W"]); P.viewH = T.d(a["H"])
            var song: LinesPrint.Song? = null
            P.songFn = { song }
            P.start(T.str(a["cur"]))
            val out = ArrayList<LJ>()
            for (st in a["steps"]!!.array!!) {
                when (T.str(st[0])) {
                    "f" -> { clock = T.d(st[1]); P.frame(clock) }
                    "c" -> P.choose(chr(st[1]))
                    "s" -> song = songOf(st[1])
                    else -> out.add(printRead(P))
                }
            }
            T.arr(out)
        },
    )

    // ---- the record (LinesRecord) and the walk (LinesWalk), against the page's own code under the stand-in browser
    fun walkOf(saved: (String) -> Unit): LinesWalk {
        val P = LinesPrint(book = book, now = { BASE })
        P.viewW = 330.0; P.viewH = 330.0
        return LinesWalk(print = P, keep = saved)
    }
    val FLOW_OPS: Map<String, (LJ) -> LJ> = mapOf(
        "record.open" to { a ->
            var out: String? = null
            walkOf { out = it }.open(a["raw"]!!.string)
            out?.let { T.s(it) } ?: LinesJSON.Null
        },
        "walk.run" to { a ->
            var saved: String? = null
            val w = walkOf { saved = it }
            w.open(a["raw"]!!.string)
            val out = ArrayList<LJ>()
            for (st in a["steps"]!!.array!!) {
                when (T.str(st[0])) {
                    "c" -> w.choose(chr(st[1]))
                    "p" -> if (T.str(st[1]) == "over") w.over() else w.clear()
                    else -> out.add(T.arr(listOf(saved?.let { T.s(it) } ?: LinesJSON.Null, T.b(w.print.endedShown), T.s(w.print.roFork), T.s(w.print.say))))
                }
            }
            T.arr(out)
        },
    )
}

internal fun LinesTwin.pickOut(l: List<LinesIcons.Pick>): LJ = LinesPrintOps.pickOut(l)
internal val LinesTwin.ICON_OPS: Map<String, (LJ) -> LJ> get() = LinesPrintOps.ICON_OPS
internal val LinesTwin.PRINT_OPS: Map<String, (LJ) -> LJ> get() = LinesPrintOps.PRINT_OPS
internal val LinesTwin.FLOW_OPS: Map<String, (LJ) -> LJ> get() = LinesPrintOps.FLOW_OPS
internal val LinesTwin.book: LinesPrint.Book get() = LinesPrintOps.book
internal val LinesTwin.BASE: Double get() = LinesPrintOps.BASE

class LinesPrintTwinTest {
    // the Swift's testIcons is LinesIconsTwinTest.icons, on LinesTwin.ICON_OPS above

    @Test fun print() {
        val r = LinesTwin.run("print.json", LinesTwin.PRINT_OPS)
        assertTrue(r.missing.isEmpty() && r.bad == 0, "the print and the page disagree:\n  " + r.faults.take(25).joinToString("\n  "))
    }
    @Test fun record() {
        val r = LinesTwin.run("record.json", LinesTwin.FLOW_OPS)
        assertTrue(r.missing.isEmpty() && r.bad == 0, "the record and the page disagree:\n  " + r.faults.take(25).joinToString("\n  "))
    }
    @Test fun walk() {
        val r = LinesTwin.run("walk.json", LinesTwin.FLOW_OPS)
        assertTrue(r.missing.isEmpty() && r.bad == 0, "the walk and the page disagree:\n  " + r.faults.take(25).joinToString("\n  "))
    }
}
