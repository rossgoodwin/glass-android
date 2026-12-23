package com.rossgoodwin.glass.core.lines

import kotlin.math.abs

// A small JSON reader for Lines. Numbers go through String.toDouble, which rounds correctly, so a twin's answer
// arrives bit for bit. Objects keep their keys' order, as JavaScript's do.
sealed class LinesJSON {
    object Null : LinesJSON()
    data class Bool(val v: Boolean) : LinesJSON()
    class Num(val v: Double) : LinesJSON() {
        override fun equals(other: Any?) = other is Num && (v == other.v || (v.isNaN() && other.v.isNaN()))
        override fun hashCode() = if (v == 0.0) 0 else v.hashCode()
        override fun toString() = "Num($v)"
    }
    data class Str(val v: String) : LinesJSON()
    data class Arr(val v: List<LinesJSON>) : LinesJSON()
    data class Obj(val v: List<Pair<String, LinesJSON>>) : LinesJSON()

    operator fun get(key: String): LinesJSON? = (this as? Obj)?.v?.firstOrNull { it.first == key }?.second
    operator fun get(index: Int): LinesJSON? = (this as? Arr)?.v?.getOrNull(index)
    val string: String? get() = (this as? Str)?.v
    val double: Double? get() = (this as? Num)?.v
    val int: Int? get() = double?.toInt()
    val bool: Boolean? get() = (this as? Bool)?.v
    val array: List<LinesJSON>? get() = (this as? Arr)?.v
    val obj: List<Pair<String, LinesJSON>>? get() = (this as? Obj)?.v
    val keys: List<String> get() = obj?.map { it.first } ?: emptyList()
    val isNull: Boolean get() = this is Null

    class Bad(val at: Int, val why: String) : Exception("JSON at $at: $why")

    /** Written back as compact JSON (for messages). */
    val shown: String
        get() = when (this) {
            is Null -> "null"
            is Bool -> if (v) "true" else "false"
            is Num -> if (v == Math.rint(v) && abs(v) < 1e15) v.toLong().toString() else LinesJs.string(v)
            is Str -> "\"" + v.replace("\"", "\\\"") + "\""
            is Arr -> v.joinToString(",", "[", "]") { it.shown }
            is Obj -> v.joinToString(",", "{", "}") { "\"${it.first}\":" + it.second.shown }
        }

    companion object {
        fun parse(text: String): LinesJSON {
            val p = Parser(text.toByteArray(Charsets.UTF_8))
            p.space()
            val v = p.value()
            p.space()
            if (p.i != p.b.size) throw Bad(p.i, "more after the value")
            return v
        }
    }

    private class Parser(val b: ByteArray) {
        var i = 0
        private fun at(c: Char) = i < b.size && b[i] == c.code.toByte()

        fun space() { while (i < b.size && (b[i].toInt() == 0x20 || b[i].toInt() == 0x09 || b[i].toInt() == 0x0a || b[i].toInt() == 0x0d)) i++ }

        fun value(): LinesJSON {
            if (i >= b.size) throw Bad(i, "ends early")
            when (b[i].toInt().toChar()) {
                '{' -> {
                    i++; space()
                    val o = ArrayList<Pair<String, LinesJSON>>()
                    if (at('}')) { i++; return Obj(o) }
                    while (true) {
                        space()
                        val k = (value() as? Str)?.v ?: throw Bad(i, "a key that isn't a string")
                        space()
                        if (!at(':')) throw Bad(i, "no colon")
                        i++; space()
                        o.add(k to value())
                        space()
                        if (i >= b.size) throw Bad(i, "ends early")
                        if (at(',')) { i++; continue }
                        if (at('}')) { i++; return Obj(o) }
                        throw Bad(i, "expected , or }")
                    }
                }
                '[' -> {
                    i++; space()
                    val a = ArrayList<LinesJSON>()
                    if (at(']')) { i++; return Arr(a) }
                    while (true) {
                        space()
                        a.add(value())
                        space()
                        if (i >= b.size) throw Bad(i, "ends early")
                        if (at(',')) { i++; continue }
                        if (at(']')) { i++; return Arr(a) }
                        throw Bad(i, "expected , or ]")
                    }
                }
                '"' -> return Str(string())
                't' -> { word("true"); return Bool(true) }
                'f' -> { word("false"); return Bool(false) }
                'n' -> { word("null"); return Null }
                else -> {
                    val s = i
                    while (i < b.size && b[i].toInt().toChar() in "+-0123456789.eE") i++
                    val d = if (i > s) String(b, s, i - s, Charsets.UTF_8).toDoubleOrNull() else null
                    return Num(d ?: throw Bad(s, "not a value"))
                }
            }
        }

        fun word(w: String) {
            val u = w.toByteArray(Charsets.UTF_8)
            if (i + u.size > b.size || !b.copyOfRange(i, i + u.size).contentEquals(u)) throw Bad(i, "not $w")
            i += u.size
        }

        fun hex4(): Int {
            val v = if (i + 4 <= b.size) String(b, i, 4, Charsets.UTF_8).toIntOrNull(16) else null
            if (v == null || v < 0) throw Bad(i, "a bad \\u escape")
            i += 4
            return v
        }

        fun string(): String {
            i++
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                if (i >= b.size) throw Bad(i, "a string that never ends")
                val c = b[i]
                i++
                if (c == '"'.code.toByte()) break
                if (c != '\\'.code.toByte()) { out.write(c.toInt()); continue }
                if (i >= b.size) throw Bad(i, "ends early")
                val e = b[i]
                i++
                when (e.toInt().toChar()) {
                    'n' -> out.write(0x0a)
                    't' -> out.write(0x09)
                    'r' -> out.write(0x0d)
                    'b' -> out.write(0x08)
                    'f' -> out.write(0x0c)
                    'u' -> {
                        var v = hex4()
                        if (v in 0xD800 until 0xDC00 && i + 1 < b.size && b[i] == '\\'.code.toByte() && b[i + 1] == 'u'.code.toByte()) {
                            i += 2
                            val lo = hex4()
                            v = 0x10000 + ((v - 0xD800) shl 10) + (lo - 0xDC00)
                        }
                        val s = if (v in 0xD800..0xDFFF || v > 0x10FFFF) "�" else String(Character.toChars(v))
                        out.write(s.toByteArray(Charsets.UTF_8))
                    }
                    else -> out.write(e.toInt())   // \" \\ \/
                }
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }
    }
}
