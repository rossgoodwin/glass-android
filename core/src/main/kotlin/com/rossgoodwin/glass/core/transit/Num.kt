package com.rossgoodwin.glass.core.transit

import kotlin.math.floor

/*
 * Small things the port leans on, so the arithmetic reads as the iOS app's does.
 */

/** Rounded to the nearest whole number, a half going away from zero (Swift's `rounded()`). */
internal fun roundAway(x: Double): Double = if (x < 0) -floor(-x + 0.5) else floor(x + 0.5)

internal fun clamp(x: Double, lo: Double, hi: Double): Double = if (x < lo) lo else if (x > hi) hi else x

internal const val PI = Math.PI

/** A table of whole numbers kept as text in core's resources: numbers apart by commas or line ends. */
internal fun shortTable(name: String): ShortArray {
    val stream = Transit::class.java.getResourceAsStream("/transit/$name") ?: throw IllegalStateException("no table $name")
    val text = stream.use { it.readBytes() }
    val out = ShortArray(text.count { it == ','.code.toByte() || it == '\n'.code.toByte() })
    var n = 0; var v = 0; var neg = false; var any = false
    for (b in text) {
        val c = b.toInt()
        if (c == '-'.code) neg = true
        else if (c >= '0'.code && c <= '9'.code) { v = v * 10 + (c - '0'.code); any = true }
        else if (any) { out[n++] = (if (neg) -v else v).toShort(); v = 0; neg = false; any = false }
    }
    if (any) out[n++] = (if (neg) -v else v).toShort()
    return if (n == out.size) out else out.copyOf(n)
}
