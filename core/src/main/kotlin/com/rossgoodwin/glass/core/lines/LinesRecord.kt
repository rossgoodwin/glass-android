package com.rossgoodwin.glass.core.lines

import kotlin.math.floor

// What Lines keeps, ported from the iOS app's GlassCore (which follows the page). The same record the page keeps in
// its browser, in the same shape and written as JSON.stringify writes it, so the record twin can hold load, tidy and
// the written text to the page's own:
//
//   v: 1; paths: the ways walked, only the longest of each run ("ab" says nothing "abba" doesn't), at most 300 read;
//   cur: the walk in progress; n: walks finished; t0: when the record began (milliseconds since 1970).
//
// Nothing here reads or writes storage: `load` takes the text, `store` gives it back.
//
// The page reads a record that isn't quite its own the way JavaScript reads anything: a count of "3" or true is a
// number there, a time of null is 0, and a key given twice counts as the last. `jsNumber` is JavaScript's ToNumber
// over a JSON value, so a record that slipped through another hand reads here as it reads there.
//
// A Swift struct there, a data class with mutable fields here: tidy() and store() change the record they are called
// on, as the Swift's mutating functions do.
data class LinesRecord(var paths: List<String> = emptyList(), var cur: String = "", var n: Double = 0.0, var t0: Double) {
    /** Only the longest of each run of forks needs keeping. */
    fun tidy() {
        // the Swift sorts by character count, then by the strings' own order; a clean path is only a's and b's, where
        // UTF-16 length and order say the same
        val all = (paths + (if (cur.isEmpty()) emptyList() else listOf(cur)))
            .sortedWith { p, q -> if (p.length != q.length) q.length.compareTo(p.length) else p.compareTo(q) }
        val out = ArrayList<String>()
        for (p in all) if (!out.any { it.startsWith(p) }) out.add(p)
        paths = out
    }

    /** The record as JSON.stringify writes it (no tidying: `store` tidies first, as the page does). */
    val json: String
        get() {
            fun num(v: Double): String = if (v.isFinite()) LinesJs.string(v) else "null"
            return "{\"v\":1,\"paths\":[" + paths.joinToString(",") { "\"" + it + "\"" } + "],\"cur\":\"" + cur +
                "\",\"n\":" + num(n) + ",\"t0\":" + num(t0) + "}"
        }
    /** The page's store(): tidied, then written. */
    fun store(): String { tidy(); return json }

    /** How many of the ways walked went all the way. */
    fun found(depth: Int): Int = paths.count { it.length == depth }
    /** Every way the tree draws: the ways walked, and the walk in progress. */
    val drawn: List<String> get() = paths + (if (cur.isEmpty()) emptyList() else listOf(cur))

    companion object {
        /** A new record, begun at `now` (milliseconds since 1970). */
        fun fresh(now: Double): LinesRecord = LinesRecord(t0 = now)

        /**
         * The page's load(): the record in `raw`, or null for one that isn't ours or isn't there (the caller then
         * starts a fresh one, as the page does).
         */
        fun load(raw: String?, tree: LinesTree, now: Double): LinesRecord? {
            if (raw == null) return null
            val o = try { LinesJSON.parse(raw) } catch (e: Exception) { return null }
            val pairs = (o as? LinesJSON.Obj)?.v ?: return null
            fun at(k: String): LinesJSON? = pairs.lastOrNull { it.first == k }?.second
            if (at("v") != LinesJSON.Num(1.0)) return null
            val ps = at("paths")?.array ?: return null
            val paths = ps.mapNotNull { it.string }.filter { tree.clean(it) }
            val c = at("cur")?.string
            val cur: String = if (c != null && (c == "" || tree.clean(c))) c else ""
            val nv = jsNumber(at("n"))
            val tv = jsNumber(at("t0"))
            return LinesRecord(paths = paths.take(300), cur = cur, n = if (nv > 0) floor(nv) else 0.0, t0 = if (tv.isFinite()) tv else now)
        }

        /** JavaScript's ToNumber over a JSON value (null is undefined). */
        internal fun jsNumber(v: LinesJSON?): Double = when (v) {
            null -> Double.NaN
            is LinesJSON.Null -> 0.0
            is LinesJSON.Bool -> if (v.v) 1.0 else 0.0
            is LinesJSON.Num -> v.v
            is LinesJSON.Str -> jsNumber(v.v)
            is LinesJSON.Arr -> jsNumber(jsString(v))
            is LinesJSON.Obj -> Double.NaN
        }

        /** ToString as an array's join() takes its parts. */
        internal fun jsString(v: LinesJSON): String = when (v) {
            is LinesJSON.Null -> "null"
            is LinesJSON.Bool -> if (v.v) "true" else "false"
            is LinesJSON.Num -> LinesJs.string(v.v)
            is LinesJSON.Str -> v.v
            is LinesJSON.Arr -> v.v.joinToString(",") { if (it.isNull) "" else jsString(it) }
            is LinesJSON.Obj -> "[object Object]"
        }

        /** A hexadecimal digit's value as Swift's Character.hexDigitValue gives it: ASCII, and the full-width forms. */
        private fun hexDigit(c: Char): Int? = when (c.code) {
            in 0x30..0x39 -> c.code - 0x30
            in 0x41..0x46 -> c.code + 10 - 0x41
            in 0x61..0x66 -> c.code + 10 - 0x61
            in 0xFF10..0xFF19 -> c.code - 0xFF10
            in 0xFF21..0xFF26 -> c.code + 10 - 0xFF21
            in 0xFF41..0xFF46 -> c.code + 10 - 0xFF41
            else -> null
        }
        private fun digit(c: Char): Boolean = c in '0'..'9'

        /** StringToNumber: the text trimmed of JavaScript's spaces; empty is 0; a decimal, Infinity, or 0x / 0o / 0b. */
        internal fun jsNumber(s: String): Double {
            var a = 0; var b = s.length
            while (a < b && LinesIcons.space(s[a])) a += 1
            while (b > a && LinesIcons.space(s[b - 1])) b -= 1
            val t = s.substring(a, b)
            if (t.isEmpty()) return 0.0
            for ((pre, radix) in listOf("0x" to 16, "0X" to 16, "0o" to 8, "0O" to 8, "0b" to 2, "0B" to 2)) {
                if (!t.startsWith(pre)) continue
                val body = t.substring(2)
                if (body.isEmpty()) return Double.NaN
                var v = 0.0
                for (c in body) {
                    val d = hexDigit(c)
                    if (d == null || d >= radix) return Double.NaN
                    v = v * radix.toDouble() + d.toDouble()
                }
                return v
            }
            var body = t; var sign = 1.0
            if (body.startsWith("+")) body = body.substring(1) else if (body.startsWith("-")) { body = body.substring(1); sign = -1.0 }
            if (body == "Infinity") return sign * Double.POSITIVE_INFINITY
            // StrUnsignedDecimalLiteral: digits, an optional point (with digits on at least one side), an optional exponent
            var i = 0; var digits = 0
            while (i < body.length && digit(body[i])) { i += 1; digits += 1 }
            if (i < body.length && body[i] == '.') {
                i += 1
                while (i < body.length && digit(body[i])) { i += 1; digits += 1 }
            }
            if (digits == 0) return Double.NaN
            if (i < body.length && (body[i] == 'e' || body[i] == 'E')) {
                var j = i + 1
                if (j < body.length && (body[j] == '+' || body[j] == '-')) j += 1
                var e = 0
                while (j < body.length && digit(body[j])) { j += 1; e += 1 }
                if (e == 0) return Double.NaN
                i = j
            }
            if (i != body.length) return Double.NaN
            var lit = body
            if (lit.startsWith(".")) lit = "0$lit"
            val p = lit.indexOf('.')
            if (p >= 0 && (p + 1 == lit.length || !digit(lit[p + 1]))) {
                lit = lit.removeRange(p, p + 1)      // "5." and "5.e3" read as "5" and "5e3"
            }
            return sign * (lit.toDoubleOrNull() ?: Double.NaN)
        }
    }
}

/**
 * The walk and its record together: LinesPrint says what the print shows and where an answer leads, LinesRecord keeps
 * what the page keeps, and this keeps the two in step the way the page's choose() does. `keep` is handed the record's
 * text each time the page would write it; where it goes is the caller's.
 */
class LinesWalk(val print: LinesPrint, internal val keep: (String) -> Unit) {
    /** The record as it stands. (The live object: copy() it to hold one moment's.) */
    var record: LinesRecord = LinesRecord.fresh(now = print.now()); private set

    val DEPTH: Int get() = print.DEPTH

    /**
     * The page as it loads: the record read (a fresh one if there's none, or it isn't ours), a walk at its last fork
     * waiting at the camera, the record written back.
     */
    fun open(raw: String?) {
        record = LinesRecord.load(raw, tree = print.tree, now = print.now()) ?: LinesRecord.fresh(now = print.now())
        keep(record.store())
        print.start(record.cur)
    }
    /** An answer, 'a' or 'b', as the page's choose() takes it. */
    fun choose(c: Char): LinesPrint.Then {
        val walking = print.phase == LinesPrint.Phase.WALK && print.cur.length < DEPTH
        val then = print.choose(c)
        if (walking) {
            record.cur = print.cur
            if (record.cur.length == DEPTH) record.n += 1
            keep(record.store())
        } else if (then == LinesPrint.Then.AGAIN) {
            record.cur = ""
            keep(record.store())
        }
        return then
    }
    /** "Start this walk over": the page's again(). */
    fun over() { print.again(); record.cur = ""; keep(record.store()) }
    /** "Cut the tree down and start a new one": a fresh record, a new walk. */
    fun clear() { record = LinesRecord.fresh(now = print.now()); print.again(); keep(record.store()) }

    /** How many walks have been finished, and how many of the ways walked went all the way. */
    val finished: Double get() = record.n
    val found: Int get() = record.found(DEPTH)
}
