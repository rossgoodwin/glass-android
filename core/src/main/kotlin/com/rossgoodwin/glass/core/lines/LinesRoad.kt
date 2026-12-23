package com.rossgoodwin.glass.core.lines

// The road past the written story, ported from the iOS app's GlassCore (which follows the page's road). The formulas
// live here; the road's words come from the story file ("road"; LinesStory.roadWords).
//
// Nothing below the written part is stored: a fork is worked out from its own name, the string of answers that leads
// to it ("abbab..."), and the same name always gives the same fork.
//   h(s)     a 32-bit number made from a string (FNV-1a over UTF-16 units, then a mix)
//   number   the fork's place in the whole tree, counted as a heap is: the first fork is 1, fork n leads to 2n, 2n + 1
//   kind     which trouble the fork holds, moved on while it matches one met earlier on the same walk
//   side     which answer holds: the first when h(name + "s") is odd
//
// A path's length is counted in UTF-16 units here (Swift counts characters); a path is only ever a's and b's, where
// the two agree.
class LinesRoad(val words: Words) {
    /** One kind of trouble: the passage, the answer that holds, the other answer and its mark ('f' or 'r'), and what comes of each. */
    data class Kind(val t: String, val h: String, val x: String, val xm: Char, val ah: String, val ax: String)

    data class Words(val written: Int, val depth: Int, val kinds: List<Kind>, val close: List<String>, val bridge: String, val ret: String)

    /** A fork past the written ones: the passage, the two answers, their marks, and its number. */
    data class Fork(val t: String, val a: String, val b: String, val ma: Char, val mb: Char, val n: Long)

    val WRITTEN: Int get() = words.written
    val DEPTH: Int get() = words.depth
    val KINDS: List<Kind> get() = words.kinds
    val CLOSE: List<String> get() = words.close
    val BRIDGE: String get() = words.bridge
    val RETURN: String get() = words.ret

    private val memo = HashMap<String, Int>()

    fun kind(path: String): Int {
        if (path.length < WRITTEN) return -1
        memo[path]?.let { return it }
        val N = KINDS.size
        var k = (h(path + "k") % N).toInt()
        val used = HashSet<Int>()
        var back = 1
        while (back < N && path.length - back >= WRITTEN) {
            used.add(kind(path.substring(0, path.length - back)))
            back += 1
        }
        while (k in used) k = (k + 1) % N
        if (memo.size > 4000) memo.clear()
        memo[path] = k
        return k
    }

    fun holdsFirst(path: String): Boolean = (h(path + "s") and 1L) == 1L

    fun fill(text: String, path: String): String =
        text.replace("{n}", (3 + h(path + "n") % 9).toString())
            .replace("{m}", (2 + h(path + "m") % 5).toString())
            .replace("{side}", if ((h(path + "d") and 1L) != 0L) "left" else "right")

    fun made(path: String): Boolean = path.length >= WRITTEN && path.length < DEPTH

    /** The fork past the written ones, or null at a written fork or past the far end. */
    fun fork(path: String): Fork? {
        if (!made(path)) return null
        val K = KINDS[kind(path)]; val first = holdsFirst(path)
        return Fork(t = fill(K.t, path), a = fill(if (first) K.h else K.x, path), b = fill(if (first) K.x else K.h, path),
                    ma = if (first) 'h' else K.xm, mb = if (first) K.xm else 'h', n = number(path))
    }

    /** The mark on the answer that leads to `path`, for answers given past the written forks (null otherwise). */
    fun mark(path: String): Char? {
        val at = path.substring(0, maxOf(0, path.length - 1))
        if (!made(at)) return null
        return if ((path.lastOrNull() == 'a') == holdsFirst(at)) 'h' else KINDS[kind(at)].xm
    }

    /** What came of that answer. */
    fun after(path: String): String {
        val at = path.substring(0, maxOf(0, path.length - 1))
        if (!made(at)) return ""
        val K = KINDS[kind(at)]
        return fill(if ((path.lastOrNull() == 'a') == holdsFirst(at)) K.ah else K.ax, at)
    }

    fun close(path: String): String = CLOSE[(h(path + "c") % CLOSE.size).toInt()]

    companion object {
        /** FNV-1a over the string's UTF-16 units, then a mix; an unsigned 32-bit number, held in a Long (0 to 2^32 - 1). */
        fun h(str: String): Long {
            var x = 2166136261u
            for (c in str) { x = x xor c.code.toUInt(); x *= 16777619u }
            x = x xor (x shr 15); x *= 2246822519u; x = x xor (x shr 13)
            return x.toLong()
        }

        /** The fork's place in the whole tree, counted over the path's UTF-8 bytes as the Swift counts it. */
        fun number(path: String): Long {
            var n = 1L
            for (c in path.toByteArray(Charsets.UTF_8)) n = n * 2 + (if (c == 'b'.code.toByte()) 1 else 0)
            return n
        }
    }
}
