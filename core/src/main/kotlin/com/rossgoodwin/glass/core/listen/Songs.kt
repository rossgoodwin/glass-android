package com.rossgoodwin.glass.core.listen

/*
 * The app's own songs: N. Hell's twelve pieces, as they are, carried in the app. Each start begins at a piece picked
 * at random and goes on in the album's order, round again after the last; which piece, and where in it, is kept
 * nowhere, so a start never remembers the last.
 */
object Songs {
    /** The credit, and the only one. */
    const val BY = "N. Hell"
    /** The album's order, by each piece's file name. */
    @JvmField val ORDER = listOf("1370", "1540", "1366", "1186", "1261", "1541", "s2-04", "s2-06", "s2-05", "s2-01", "s2-03", "s2-02")

    /** The piece after the i-th of n, round again after the last. */
    fun after(i: Int, n: Int): Int = if (n <= 0) 0 else (((i + 1) % n) + n) % n

    /** Where a start begins among n pieces: the one asked for, or one picked by `pick` (0 until n). */
    fun first(n: Int, asked: Int?, pick: (Int) -> Int): Int = if (n <= 0) 0 else (((asked ?: pick(n)) % n) + n) % n

    /** Samples of several channels laid side by side (a decoder's 16-bit output), frames of them, into one channel,
     *  -1 to 1. Gives how many it wrote. */
    fun mono(pcm: ShortArray, n: Int, channels: Int, to: FloatArray): Int {
        val c = if (channels < 1) 1 else channels
        val frames = minOf(n / c, to.size)
        for (i in 0 until frames) {
            var sum = 0
            for (k in 0 until c) sum += pcm[i * c + k]
            to[i] = sum / (32768f * c)
        }
        return frames
    }
}
