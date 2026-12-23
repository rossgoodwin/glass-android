package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.instruments.Json

/*
 * How the flight's records are written down and read back: JSON, in the same shape the iOS app keeps them (Swift's
 * own coding of its types), so the tests' kept flights read here too. Each record has `kept()`, which answers plain
 * maps, lists, numbers and strings, and a `fromKept` beside it. `Kept.write` makes the text and `Kept.read` reads
 * it; `Flight.toJson()` and `Flight.fromJson(text)` are the two the app needs.
 */
object Kept {
    /** A record that can't be read: a missing field, or a body no table holds. */
    class Bad(what: String) : Exception(what)

    fun read(text: String): Any? = try { Json.parse(text) } catch (e: Json.Bad) { throw Bad(e.message ?: "not JSON") }

    fun write(v: Any?): String = StringBuilder().also { put(it, v) }.toString()

    private fun put(b: StringBuilder, v: Any?) {
        when (v) {
            null -> b.append("null")
            is Boolean -> b.append(v)
            is Int, is Long -> b.append(v)
            // a whole number is written short; a zero below nothing keeps its sign, as the iOS app writes it
            is Double -> b.append(if (!v.isFinite()) "null" else if (v == 0.0 && 1 / v < 0) "-0.0"
                else if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString())
            is Number -> b.append(v)
            is String -> text(b, v)
            is Map<*, *> -> {
                b.append('{'); var first = true
                for ((k, x) in v) { if (x == null) continue; if (!first) b.append(','); first = false; text(b, k.toString()); b.append(':'); put(b, x) }
                b.append('}')
            }
            is Iterable<*> -> { b.append('['); var first = true; for (x in v) { if (!first) b.append(','); first = false; put(b, x) }; b.append(']') }
            else -> throw IllegalArgumentException("can't keep $v")
        }
    }

    private fun text(b: StringBuilder, s: String) {
        b.append('"')
        for (c in s) {
            when {
                c == '"' -> b.append("\\\"")
                c == '\\' -> b.append("\\\\")
                c == '\n' -> b.append("\\n")
                c == '\r' -> b.append("\\r")
                c == '\t' -> b.append("\\t")
                c < ' ' -> b.append("\\u%04x".format(c.code))
                else -> b.append(c)
            }
        }
        b.append('"')
    }

    // Reading a field, or saying which is missing.
    @Suppress("UNCHECKED_CAST")
    internal fun obj(v: Any?): Map<String, Any?> = v as? Map<String, Any?> ?: throw Bad("wanted a record")
    internal fun list(v: Any?): List<Any?> = v as? List<Any?> ?: throw Bad("wanted a list")
    internal fun num(v: Any?): Double = (v as? Number)?.toDouble() ?: throw Bad("wanted a number")
    internal fun whole(v: Any?): Int { val d = num(v); if (d != Math.rint(d)) throw Bad("wanted a whole number"); return d.toInt() }
    internal fun str(v: Any?): String = v as? String ?: throw Bad("wanted words")
    internal fun flag(v: Any?): Boolean = v as? Boolean ?: throw Bad("wanted yes or no")
    internal fun body(v: Any?): Body = Body.fromKept(v) ?: throw Bad("no such body")
    internal fun orb(v: Any?): Orb = Orb.of(whole(v)) ?: throw Bad("no such orb")
    internal fun v(x: Any?): V { val m = obj(x); return V(num(m["x"]), num(m["y"]), num(m["z"])) }
    internal fun keep(v: V): Map<String, Any?> = linkedMapOf("x" to v.x, "y" to v.y, "z" to v.z)
    /** The one case of a Swift enum written as {"name": {fields}}. */
    internal fun case(v: Any?): Pair<String, Map<String, Any?>> {
        val m = obj(v)
        if (m.size != 1) throw Bad("wanted one case")
        val e = m.entries.first()
        return e.key to obj(e.value)
    }
}
