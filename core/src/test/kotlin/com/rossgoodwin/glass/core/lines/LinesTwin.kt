package com.rossgoodwin.glass.core.lines

import kotlin.math.abs

// The twin harness for Lines. Each file in twins/lines/ holds the page's own answers, one case to a line
// ({op, in, out}), written by the page's code on fixed inputs. Every case runs through the op of the same name here
// and must give the same answer: every drawing character for character, every number within the 4 units in the last
// place the iOS harness allows (see differs). A run prints "TWIN <name>: n of n cases match the page"; the caller
// fails with the first 25 cases that differ.
internal typealias LJ = LinesJSON

internal object LinesTwin {
    fun load(name: String): LJ = LinesFixtures.json(name)

    /** The story file, for the road's words and the marks, as the app reads them, with the word rules that come with it.
     *  Both are the author's files: where they are absent, a test that asks for the story is skipped. */
    val story: LinesStory by lazy { LinesFixtures.words(); LinesStory(load("story.json")) }
    val TAGS: String get() = story.tags
    val road: LinesRoad get() = story.road
    val tree: LinesTree get() = story.tree

    // ---- turning answers into plain JSON values
    fun n(v: Double): LJ = LinesJSON.Num(v)
    fun n(v: Int): LJ = LinesJSON.Num(v.toDouble())
    fun n(v: Long): LJ = LinesJSON.Num(v.toDouble())
    fun s(v: String): LJ = LinesJSON.Str(v)
    fun b(v: Boolean): LJ = LinesJSON.Bool(v)
    fun ch(c: Char?): LJ = if (c != null) LinesJSON.Str(c.toString()) else LinesJSON.Null
    fun arr(a: List<LJ>): LJ = LinesJSON.Arr(a)
    fun obj(o: List<Pair<String, LJ>>): LJ = LinesJSON.Obj(o)
    fun obj(vararg o: Pair<String, LJ>): LJ = LinesJSON.Obj(o.toList())
    fun strs(a: List<String>): LJ = LinesJSON.Arr(a.map { LinesJSON.Str(it) })

    /** a..b as a list: empty when b < a. */
    fun span(a: Int, b: Int): List<Int> = if (a <= b) (a..b).toList() else emptyList()

    // ---- reading a case's input
    fun d(v: LJ?): Double = v!!.double!!
    fun D(v: LJ?): Double = v?.double ?: 0.0   // a missing field reads as zero, as LinesField.O wants
    fun i(v: LJ?): Int = v!!.double!!.toInt()
    fun str(v: LJ?): String = v!!.string!!
    fun strList(v: LJ?): List<String> = v!!.array!!.map { it.string!! }

    fun frameOut(F: LinesTree.Frame): LJ =
        arr(listOf(n(F.lines), n(F.broken), n(F.floods), n(F.reaches), s(F.last?.toString() ?: ""), n(F.mud), b(F.whole)))
    fun planOut(P: LinesBackdrop.Plan): LJ =
        obj("arcs" to n(P.arcs), "pie" to n(P.pie), "lattice" to n(P.lattice), "bars" to n(P.bars), "flares" to n(P.flares),
            "motes" to n(P.motes), "burst" to n(P.burst), "fall" to n(P.fall), "total" to n(LinesBackdrop.total(P)))
    fun fieldO(a: LJ): LinesField.O =
        LinesField.O(W = D(a["W"]), H = D(a["H"]), n = D(a["n"]), T = D(a["T"]), size = D(a["size"]), bands = D(a["bands"]).toInt(),
                     path = a["path"]?.string ?: "", scroll = D(a["scroll"]), rows = D(a["rows"]), r = D(a["r"]), frac = D(a["frac"]))

    val OPS: Map<String, (LJ) -> LJ> = mapOf(
        // ---- the road (LinesRoad)
        "road.h" to { a -> n(LinesRoad.h(str(a["s"])).toDouble()) },
        "road.walk" to { a ->
            val p = str(a["path"])
            arr(span(maxOf(0, road.WRITTEN - 2), p.length).map { k ->
                val name = p.substring(0, k); val F = road.fork(name)
                obj("name" to s(name), "number" to n(LinesRoad.number(name)), "kind" to n(road.kind(name)),
                    "made" to b(road.made(name)),
                    "fork" to (F?.let { f -> obj("t" to s(f.t), "a" to s(f.a), "b" to s(f.b), "ma" to ch(f.ma), "mb" to ch(f.mb),
                                                 "n" to n(f.n)) } ?: LinesJSON.Null),
                    "mark" to ch(road.mark(name)), "after" to s(road.after(name)), "close" to s(road.close(name)))
            })
        },
        "road.kinds" to { a ->
            val p = str(a["path"])
            arr(span(road.WRITTEN, p.length).map { n(road.kind(p.substring(0, it))) })
        },

        // ---- the tree (LinesTree)
        "tree.sway" to { a -> arr((0..12).map { n(LinesTree.sway(d(a["t"]), it)) }) },
        "tree.shapes" to { a ->
            arr((0..i(a["to"])).map { deep ->
                obj("deep" to n(deep), "ratio" to n(LinesTree.ratio(deep)), "angle" to n(LinesTree.angle(deep)),
                    "fit" to n(tree.fit(listOf(if (deep != 0) "a".repeat(minOf(deep, tree.DEPTH)) else "x"), 172.0)))
            })
        },
        "tree.walk" to { a ->
            val p = str(a["path"])
            val marks = StringBuilder(); val frames = ArrayList<LJ>()
            for (k in 0..p.length) {
                val j = p.substring(0, k)
                marks.append(tree.mark(j, TAGS))
                frames.add(frameOut(tree.frame(j, TAGS)))
            }
            val T = tree.tally(p, TAGS)
            obj("marks" to s(marks.toString()), "frames" to arr(frames),
                "tally" to arr(listOf(n(T.h), n(T.f), n(T.r), n(T.n), s(T.last.toString()))),
                "reading" to s(tree.reading(p, TAGS)), "index" to n(LinesTree.index(p)))
        },
        "tree.run" to { a ->
            val ps = strList(a["paths"])
            obj("seen" to strs(tree.seen(ps)), "deepest" to n(tree.deepest(ps)), "run" to n(tree.run(ps, TAGS)),
                "real" to n(tree.real(ps, TAGS)), "fit172" to n(tree.fit(ps, 172.0)), "fit17" to n(tree.fit(ps, 17.2)),
                "clean" to arr(ps.map { b(tree.clean(it)) }))
        },
        "tree.layout" to { a ->
            val L = tree.layout(strList(a["paths"]), TAGS, t = d(a["t"]), amp = d(a["amp"]), x = d(a["x"]), y = d(a["y"]),
                                len = d(a["len"]), crown = i(a["crown"]), push = a["push"]!!.array!!.map { it.double!! },
                                at = a["at"]?.string)
            obj("wood" to strs(L.wood), "leaf" to s(L.leaf), "blot" to s(L.blot),
                "tip" to (L.tip?.let { arr(listOf(n(it.first), n(it.second))) } ?: LinesJSON.Null), "edges" to n(L.edges))
        },

        // ---- what the walk has earned behind the pictures (LinesBackdrop)
        "back.cap" to { _ ->
            obj("cap" to obj(LinesBackdrop.CAP.map { it.first to n(it.second) }), "names" to strs(LinesBackdrop.NAMES))
        },
        "back.walk" to { a ->
            val p = str(a["path"])
            arr((0..p.length).map { k ->
                val j = p.substring(0, k)
                planOut(LinesBackdrop.plan(j.length, tree.tally(j, TAGS), tree.DEPTH, tree.WRITTEN))
            })
        },
        "back.plan" to { a ->
            val t = a["tally"]?.takeIf { !it.isNull }?.let { LinesTree.Tally(h = i(it["h"]), f = i(it["f"]), r = i(it["r"]), n = 0, last = 'n') }
            planOut(LinesBackdrop.plan(i(a["depth"]), t, i(a["D"]), i(a["W"])))
        },

        // ---- the field's patterns (LinesField)
        "field.arcs" to { a -> strs(LinesField.arcs(fieldO(a))) },
        "field.motes" to { a -> strs(LinesField.motes(fieldO(a))) },
        "field.flares" to { a -> strs(LinesField.flares(fieldO(a))) },
        "field.bars" to { a -> strs(LinesField.bars(fieldO(a))) },
        "field.lattice" to { a -> strs(LinesField.lattice(fieldO(a))) },
        "field.burst" to { a -> strs(LinesField.burst(fieldO(a))) },
        "field.fall" to { a -> strs(LinesField.fall(fieldO(a))) },
        "field.arcAt" to { a ->
            val o = fieldO(a)
            arr((1..20).map { p -> val A = LinesField.arcAt(p, o); arr(listOf(n(A.cx), n(A.cy), n(A.r), n(A.i), n(A.k))) })
        },
        "field.pie" to { a -> s(LinesField.pie(fieldO(a))) },
        "field.pulse" to { a -> arr(a["t"]!!.array!!.map { n(LinesField.pulse(it.double!!)) }) },
        "field.consts" to { _ ->
            obj("cells" to n(LinesField.CELLS), "per" to n(LinesField.PER), "patterns" to strs(LinesField.PATTERNS))
        },
    )

    /** null where the two agree, or where they part. Objects compare by their keys, not their order. */
    fun differs(want: LJ, got: LJ, at: String): String? {
        if (want is LinesJSON.Obj && got is LinesJSON.Obj) {
            val wk = want.v.map { it.first }.toSet(); val gk = got.v.map { it.first }.toSet()
            if (wk != gk) return "$at keys: page ${wk.sorted()}, port ${gk.sorted()}"
            for ((k, v) in want.v) differs(v, got[k]!!, "$at.$k")?.let { return it }
            return null
        }
        if (want is LinesJSON.Arr && got is LinesJSON.Arr) {
            if (want.v.size != got.v.size) return "$at length: page ${want.v.size}, port ${got.v.size}  page ${want.shown}  port ${got.shown}"
            for (k in want.v.indices) differs(want.v[k], got.v[k], "$at[$k]")?.let { return it }
            return null
        }
        // a number may differ in its last bits, as the iOS harness allows: JavaScript engines round a few sin and cos
        // results another way, and a chain of them (a tree's tips) carries it on; 4 units in the last place holds them
        if (want is LinesJSON.Num && got is LinesJSON.Num && want.v.isFinite() && got.v.isFinite() &&
            abs(want.v - got.v) <= 4 * maxOf(Math.ulp(want.v), Math.ulp(got.v))) return null
        return if (want == got) null else "$at: page ${want.shown}\n    $at: port ${got.shown}"
    }

    /** As differs, with no allowance: null only where every number is the same double. */
    fun differsExactly(want: LJ, got: LJ): Boolean = when {
        want is LinesJSON.Obj && got is LinesJSON.Obj ->
            want.v.map { it.first }.toSet() != got.v.map { it.first }.toSet() || want.v.any { (k, v) -> differsExactly(v, got[k]!!) }
        want is LinesJSON.Arr && got is LinesJSON.Arr -> want.v.size != got.v.size || want.v.indices.any { differsExactly(want.v[it], got.v[it]) }
        else -> want != got
    }

    /** n: cases run; bad: cases that differ; inexact: cases that pass only by the allowance; missing: ops with no Kotlin. */
    class Result(var n: Int = 0, var bad: Int = 0, var inexact: Int = 0, val missing: MutableSet<String> = sortedSetOf(),
                 val faults: MutableList<String> = ArrayList())

    /** Runs every case of one twin file through `ops`; prints its TWIN line. */
    fun run(file: String, ops: Map<String, (LJ) -> LJ>, faultsSoFar: Int = 0): Result {
        val doc = load(file)
        val r = Result()
        for (c in doc["cases"]!!.array!!) {
            val op = c["op"]!!.string!!
            val f = ops[op]
            if (f == null) { r.missing.add(op); continue }
            r.n += 1
            val got = f(c["in"]!!)
            val why = differs(c["out"]!!, got, "")
            if (why != null) {
                r.bad += 1
                if (faultsSoFar + r.faults.size < 25) r.faults.add("$file $op ${c["in"]!!.shown.take(300)}\n    $why")
            } else if (differsExactly(c["out"]!!, got)) r.inexact += 1
        }
        if (r.missing.isNotEmpty()) r.faults.add("$file: no Kotlin op for ${r.missing.joinToString(", ")}")
        println("TWIN ${doc["twin"]?.string ?: file}: ${r.n - r.bad} of ${r.n} cases match the page" +
            (if (r.missing.isEmpty()) "" else ", ${r.missing.size} ops missing") +
            (if (r.inexact == 0) "" else " (${r.inexact} of them within the allowance, not to the bit)"))
        return r
    }
}
