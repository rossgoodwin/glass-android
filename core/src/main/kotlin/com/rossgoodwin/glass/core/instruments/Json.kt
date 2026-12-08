package com.rossgoodwin.glass.core.instruments

/*
 * A small JSON reader for the answers the instruments' sources send, so this module needs no library to read them.
 * An object reads as a Map, an array as a List, a number as a Double, and null as null. Anything malformed throws
 * Json.Bad, and the source counts the ask as failed.
 */
object Json {
    class Bad(what: String) : Exception(what)

    fun parse(text: String): Any? {
        val p = Reader(text); p.space()
        val v = p.value(0); p.space()
        if (p.i != text.length) throw Bad("more after the end at ${p.i}")
        return v
    }

    @Suppress("UNCHECKED_CAST")
    fun obj(v: Any?): Map<String, Any?>? = v as? Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    fun list(v: Any?): List<Any?>? = v as? List<Any?>
    /** A finite number, or null. */
    fun num(v: Any?): Double? = (v as? Double)?.takeIf { it.isFinite() }

    private class Reader(val s: String) {
        var i = 0
        fun space() { while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++ }
        fun value(depth: Int): Any? {
            if (depth > 64) throw Bad("too deep")
            val c = peek()
            return when {
                c == '{' -> map(depth)
                c == '[' -> array(depth)
                c == '"' -> string()
                c == 't' -> word("true", true)
                c == 'f' -> word("false", false)
                c == 'n' -> word("null", null)
                c == '-' || c in '0'..'9' -> number()
                else -> throw Bad("unexpected '$c' at $i")
            }
        }
        fun map(depth: Int): Map<String, Any?> {
            i++; val m = LinkedHashMap<String, Any?>(); space()
            if (peek() == '}') { i++; return m }
            while (true) {
                space(); if (peek() != '"') throw Bad("a name at $i")
                val k = string(); space(); eat(':'); space()
                m[k] = value(depth + 1); space()
                if (peek() == ',') { i++; continue }
                eat('}'); return m
            }
        }
        fun array(depth: Int): List<Any?> {
            i++; val l = ArrayList<Any?>(); space()
            if (peek() == ']') { i++; return l }
            while (true) {
                space(); l.add(value(depth + 1)); space()
                if (peek() == ',') { i++; continue }
                eat(']'); return l
            }
        }
        fun peek(): Char = if (i < s.length) s[i] else throw Bad("ended early")
        fun eat(c: Char) { if (peek() != c) throw Bad("wanted '$c' at $i"); i++ }
        fun word(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw Bad("unexpected at $i"); i += w.length; return v }
        fun number(): Double {
            val a = i
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '-' || s[i] == '+' || s[i] == '.' || s[i] == 'e' || s[i] == 'E')) i++
            return s.substring(a, i).toDoubleOrNull() ?: throw Bad("a number at $a")
        }
        fun string(): String {
            eat('"'); val b = StringBuilder()
            while (true) {
                if (i >= s.length) throw Bad("a string never closed")
                val c = s[i++]
                if (c == '"') return b.toString()
                if (c != '\\') { b.append(c); continue }
                if (i >= s.length) throw Bad("a string never closed")
                when (val e = s[i++]) {
                    '"', '\\', '/' -> b.append(e)
                    'b' -> b.append('\b')
                    'f' -> b.append('\u000C')
                    'n' -> b.append('\n')
                    'r' -> b.append('\r')
                    't' -> b.append('\t')
                    'u' -> {
                        if (i + 4 > s.length) throw Bad("a short escape")
                        b.append((s.substring(i, i + 4).toIntOrNull(16) ?: throw Bad("an escape at $i")).toChar()); i += 4
                    }
                    else -> throw Bad("an escape at $i")
                }
            }
        }
    }
}
