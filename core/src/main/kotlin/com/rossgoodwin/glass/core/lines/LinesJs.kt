package com.rossgoodwin.glass.core.lines

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

// The browser's arithmetic, where the JVM's parts from it. The ports (Tree, Field, Road, Backdrop) give the same
// numbers as the page, bit for bit, so the twin tests compare exactly.
//
// - sin, cos and tan: the page's answers came from V8 12, whose sin, cos and tan are fdlibm's. A platform's own may
//   part from fdlibm in the last bit now and then, so they are fdlibm's here, line for line (__ieee754_rem_pio2,
//   __kernel_rem_pio2, __kernel_sin, __kernel_cos, __kernel_tan), on every platform.
// - pow: V8 12's Math.pow is its own build of fdlibm's e_pow.c, line for line.
// - round: Math.round, halves upward.
// - num: a number rounded to one or two places and written as JavaScript writes Math.round(v * 10^k) / 10^k, which is
//   how the page writes every point it draws.
// - str, string: String(n). fixed: toFixed. grouped: toLocaleString('en-US'). uint32: ToUint32.
//
// Numbers are written from their own digits (never Double.toString, which differs between runtimes).
object LinesJs {
    // ---- words of a double, as fdlibm reads them
    internal fun hi(d: Double): Int = (d.toRawBits() ushr 32).toInt()
    internal fun lo(d: Double): Int = d.toRawBits().toInt()
    internal fun words(h: Int, l: Int): Double = Double.fromBits((h.toLong() shl 32) or (l.toLong() and 0xffffffffL))
    internal fun withLo(d: Double, l: Int): Double = words(hi(d), l)
    internal fun withHi(d: Double, h: Int): Double = words(h, lo(d))

    // ---- Math.round and the page's number writing

    /** Math.round: the nearest whole number, halves upward. */
    fun round(v: Double): Double {
        val f = floor(v)
        return if (v - f >= 0.5) f + 1 else f
    }

    /** `v` rounded to `places` (1 or 2) and written as JavaScript writes the result: "12.5", "-3", "0". */
    fun num(v: Double, places: Int): String {
        val k = if (places == 1) 10.0 else 100.0
        if (v.isNaN()) return "NaN"
        if (v.isInfinite()) return if (v > 0) "Infinity" else "-Infinity"
        val rd = round(v * k)
        if (rd == 0.0) return "0"
        val r = rd.toLong()
        val a = abs(r); val kk = k.toLong()
        val whole = a / kk; val frac = (a % kk).toInt()
        val tail = when {
            frac == 0 -> ""
            places == 1 -> ".$frac"
            frac % 10 == 0 -> ".${frac / 10}"
            else -> if (frac < 10) ".0$frac" else ".$frac"
        }
        return (if (r < 0) "-" else "") + whole.toString() + tail
    }

    /** String(n), for the plain figures the page writes: whole numbers without ".0", others in their shortest digits. */
    fun str(v: Double): String {
        if (v.isNaN()) return "NaN"
        if (v.isInfinite()) return if (v > 0) "Infinity" else "-Infinity"
        if (v == Math.rint(v) && abs(v) < 1e21) {
            if (v == 0.0) return "0"
            if (abs(v) < 9.2e18) return v.toLong().toString()
            return BigDecimal(v).toPlainString()
        }
        val a = abs(v)
        require(a >= 1e-6 && a < 1e21) { "LinesJs.str doesn't write $v as the browser would" }
        return string(v)
    }

    /**
     * Number.prototype.toFixed(digits), for 0 to 3 digits: the integer n nearest x times 10^digits, worked out on the
     * double's exact binary value (so 1.005 is 1.00, since the double is just under), the larger n on an exact tie;
     * a negative keeps its sign even when it rounds to zero ("-0.00"), and -0 writes as "0.00".
     */
    fun fixed(x: Double, digits: Int): String {
        require(digits in 0..3) { "LinesJs.fixed takes 0 to 3 digits" }
        if (x.isNaN()) return "NaN"
        if (abs(x) >= 1e21) return string(x)
        if (x < 0) return "-" + fixed(-x, digits)
        var p = 1L
        repeat(digits) { p *= 10 }
        val n: String
        if (x == 0.0) {
            n = "0"
        } else if (x == floor(x)) {
            // a whole number: its own digits, then the zeros
            n = BigDecimal(x).toPlainString() + "0".repeat(digits)
        } else {
            // x = sig / 2^k exactly, with sig < 2^53, so sig * 10^digits < 2^63
            val bits = x.toRawBits()
            val rawExp = ((bits ushr 52) and 0x7ff).toInt()
            val k = -(rawExp - 1023) + 52
            val sig = (bits and 0xfffffffffffffL) or (1L shl 52)
            val big = sig * p
            if (rawExp == 0 || k >= 64) {
                n = "0"
            } else {
                val q = big ushr k; val rem = big and ((1L shl k) - 1); val half = 1L shl (k - 1)
                n = (if (rem >= half) q + 1 else q).toString()
            }
        }
        if (digits == 0) return n
        val padded = "0".repeat(maxOf(0, digits + 1 - n.length)) + n
        return padded.dropLast(digits) + "." + padded.takeLast(digits)
    }

    /** toLocaleString('en-US') for a whole number: its digits in threes, with commas. */
    fun grouped(v: Long): String {
        val s = abs(v).toString()
        val out = StringBuilder()
        for ((i, c) in s.withIndex()) {
            if (i > 0 && (s.length - i) % 3 == 0) out.append(',')
            out.append(c)
        }
        return (if (v < 0) "-" else "") + out
    }
    fun grouped(v: Int): String = grouped(v.toLong())

    /** The shortest decimal digits that read back to x (x finite, above zero), and where the point sits after them. */
    private fun shortest(x: Double): Pair<String, Int> {
        val exact = BigDecimal(x)
        for (p in 1..17) {
            val r = exact.round(MathContext(p, RoundingMode.HALF_EVEN))
            if (r.toDouble() == x) {
                val u = r.unscaledValue().toString().trimEnd('0').ifEmpty { "0" }
                // r = unscaled * 10^-scale; the point sits after (digits of unscaled - scale) of them
                return u to (r.unscaledValue().toString().length - r.scale())
            }
        }
        val r = exact.round(MathContext(17, RoundingMode.HALF_EVEN))
        return r.unscaledValue().toString().trimEnd('0') to (r.unscaledValue().toString().length - r.scale())
    }

    /**
     * String(x) for any double, as ECMAScript's Number::toString writes it: the shortest digits that read back to x,
     * plain from 1e-7 up to 1e21, and with an exponent outside ("1e+21", "1.5e-7").
     */
    fun string(x: Double): String {
        if (x.isNaN()) return "NaN"
        if (x == 0.0) return "0"
        if (x.isInfinite()) return if (x > 0) "Infinity" else "-Infinity"
        if (x < 0) return "-" + string(-x)
        val (digits, n) = shortest(x)
        val k = digits.length
        if (k <= n && n <= 21) return digits + "0".repeat(n - k)
        if (0 < n && n <= 21) return digits.take(n) + "." + digits.drop(n)
        if (-6 < n && n <= 0) return "0." + "0".repeat(-n) + digits
        val e = n - 1; val sign = if (e < 0) "-" else "+"
        if (k == 1) return digits + "e" + sign + abs(e)
        return digits.take(1) + "." + digits.drop(1) + "e" + sign + abs(e)
    }

    /** ToUint32: a double taken modulo 2^32 after truncation toward zero, as `>>> 0` takes it. */
    fun uint32(v: Double): Long {
        if (!v.isFinite()) return 0
        var m = (if (v < 0) -floor(-v) else floor(v)) % 4294967296.0
        if (m < 0) m += 4294967296.0
        return m.toLong()
    }

    // ---- sin, cos, tan: fdlibm, as V8 12 has it

    fun sin(x: Double): Double {
        val ix = hi(x) and 0x7FFFFFFF
        if (ix <= 0x3FE921FB) return kernelSin(x, 0.0, 0)
        if (ix >= 0x7FF00000) return x - x
        val y = DoubleArray(2)
        return when (remPio2(x, y) and 3) {
            0 -> kernelSin(y[0], y[1], 1)
            1 -> kernelCos(y[0], y[1])
            2 -> -kernelSin(y[0], y[1], 1)
            else -> -kernelCos(y[0], y[1])
        }
    }

    fun cos(x: Double): Double {
        val ix = hi(x) and 0x7FFFFFFF
        if (ix <= 0x3FE921FB) return kernelCos(x, 0.0)
        if (ix >= 0x7FF00000) return x - x
        val y = DoubleArray(2)
        return when (remPio2(x, y) and 3) {
            0 -> kernelCos(y[0], y[1])
            1 -> -kernelSin(y[0], y[1], 1)
            2 -> -kernelCos(y[0], y[1])
            else -> kernelSin(y[0], y[1], 1)
        }
    }

    fun tan(x: Double): Double {
        val ix = hi(x) and 0x7FFFFFFF
        if (ix <= 0x3FE921FB) return kernelTan(x, 0.0, 1)
        if (ix >= 0x7FF00000) return x - x
        val y = DoubleArray(2)
        val n = remPio2(x, y)
        return kernelTan(y[0], y[1], 1 - ((n and 1) shl 1))
    }

    private fun kernelCos(x: Double, y: Double): Double {
        val c1 = 4.16666666666666019037e-02; val c2 = -1.38888888888741095749e-03; val c3 = 2.48015872894767294178e-05
        val c4 = -2.75573143513906633035e-07; val c5 = 2.08757232129817482790e-09; val c6 = -1.13596475577881948265e-11
        val ix = hi(x) and 0x7FFFFFFF
        if (ix < 0x3E400000) return 1.0   // |x| < 2^-27: (int)x is 0
        val z = x * x
        val r = z * (c1 + z * (c2 + z * (c3 + z * (c4 + z * (c5 + z * c6)))))
        if (ix < 0x3FD33333) return 1 - (0.5 * z - (z * r - x * y))
        val qx = if (ix > 0x3FE90000) 0.28125 else words(ix - 0x00200000, 0)
        val iz = 0.5 * z - qx
        val a = 1 - qx
        return a - (iz - (z * r - x * y))
    }

    private fun kernelSin(x: Double, y: Double, iy: Int): Double {
        val s1 = -1.66666666666666324348e-01; val s2 = 8.33333333332248946124e-03; val s3 = -1.98412698298579493134e-04
        val s4 = 2.75573137070700676789e-06; val s5 = -2.50507602534068634195e-08; val s6 = 1.58969099521155010221e-10
        val ix = hi(x) and 0x7FFFFFFF
        if (ix < 0x3E400000) return x   // |x| < 2^-27
        val z = x * x
        val v = z * x
        val r = s2 + z * (s3 + z * (s4 + z * (s5 + z * s6)))
        if (iy == 0) return x + v * (s1 + z * r)
        return x - ((z * (0.5 * y - v * r) - y) - v * s1)
    }

    private val T = doubleArrayOf(
        3.33333333333334091986e-01, 1.33333333333201242699e-01, 5.39682539762260521377e-02,
        2.18694882948595424599e-02, 8.86323982359930005737e-03, 3.59207910759131235356e-03,
        1.45620945432529025516e-03, 5.88041240820264096874e-04, 2.46463134818469906812e-04,
        7.81794442939557092300e-05, 7.14072491382608190305e-05, -1.85586374855275456654e-05,
        2.59073051863633712884e-05,
    )

    private fun kernelTan(x0: Double, y0: Double, iy: Int): Double {
        val pio4 = 7.85398163397448278999e-01; val pio4lo = 3.06161699786838301793e-17
        var x = x0; var y = y0
        var z: Double; var r: Double; var v: Double; var w: Double; var s: Double
        val hx = hi(x)
        val ix = hx and 0x7FFFFFFF
        if (ix < 0x3E300000) {   // |x| < 2^-28: (int)x is 0
            val low = lo(x)
            if (((ix or low) or (iy + 1)) == 0) return 1 / abs(x)
            if (iy == 1) return x
            w = x + y
            z = withLo(w, 0)
            v = y - (z - x)
            val a = -1 / w
            val t = withLo(a, 0)
            s = 1 + t * z
            return t + a * (s + t * v)
        }
        if (ix >= 0x3FE59428) {   // |x| >= 0.6744
            if (hx < 0) { x = -x; y = -y }
            z = pio4 - x
            w = pio4lo - y
            x = z + w
            y = 0.0
        }
        z = x * x
        w = z * z
        r = T[1] + w * (T[3] + w * (T[5] + w * (T[7] + w * (T[9] + w * T[11]))))
        v = z * (T[2] + w * (T[4] + w * (T[6] + w * (T[8] + w * (T[10] + w * T[12])))))
        s = z * x
        r = y + z * (s * (r + v) + y)
        r += T[0] * s
        w = x + r
        if (ix >= 0x3FE59428) {
            v = iy.toDouble()
            return (1 - ((hx shr 30) and 2)).toDouble() * (v - 2.0 * (x - (w * w / (w + v) - r)))
        }
        if (iy == 1) return w
        z = withLo(w, 0)
        v = r - (z - x)
        val a = -1.0 / w
        val t = withLo(a, 0)
        s = 1.0 + t * z
        return t + a * (s + t * v)
    }

    private val twoOverPi = intArrayOf(
        0xA2F983, 0x6E4E44, 0x1529FC, 0x2757D1, 0xF534DD, 0xC0DB62, 0x95993C,
        0x439041, 0xFE5163, 0xABDEBB, 0xC561B7, 0x246E3A, 0x424DD2, 0xE00649,
        0x2EEA09, 0xD1921C, 0xFE1DEB, 0x1CB129, 0xA73EE8, 0x8235F5, 0x2EBB44,
        0x84E99C, 0x7026B4, 0x5F7E41, 0x3991D6, 0x398353, 0x39F49C, 0x845F8B,
        0xBDF928, 0x3B1FF8, 0x97FFDE, 0x05980F, 0xEF2F11, 0x8B5A0A, 0x6D1F6D,
        0x367ECF, 0x27CB09, 0xB74F46, 0x3F669E, 0x5FEA2D, 0x7527BA, 0xC7EBE5,
        0xF17B3D, 0x0739F7, 0x8A5292, 0xEA6BFB, 0x5FB11F, 0x8D5D08, 0x560330,
        0x46FC7B, 0x6BABF0, 0xCFBC20, 0x9AF436, 0x1DA9E3, 0x91615E, 0xE61B08,
        0x659985, 0x5F14A0, 0x68408D, 0xFFD880, 0x4D7327, 0x310606, 0x1556CA,
        0x73A8C9, 0x60E27B, 0xC08C6B,
    )
    private val npio2hw = intArrayOf(
        0x3FF921FB, 0x400921FB, 0x4012D97C, 0x401921FB, 0x401F6A7A, 0x4022D97C,
        0x4025FDBB, 0x402921FB, 0x402C463A, 0x402F6A7A, 0x4031475C, 0x4032D97C,
        0x40346B9C, 0x4035FDBB, 0x40378FDB, 0x403921FB, 0x403AB41B, 0x403C463A,
        0x403DD85A, 0x403F6A7A, 0x40407E4C, 0x4041475C, 0x4042106C, 0x4042D97C,
        0x4043A28C, 0x40446B9C, 0x404534AC, 0x4045FDBB, 0x4046C6CB, 0x40478FDB,
        0x404858EB, 0x404921FB,
    )

    /** __ieee754_rem_pio2: x less n times pi/2, as two doubles, and n. */
    internal fun remPio2(x: Double, y: DoubleArray): Int {
        val two24 = 1.67772160000000000000e+07; val invpio2 = 6.36619772367581382433e-01
        val pio2_1 = 1.57079632673412561417e+00; val pio2_1t = 6.07710050650619224932e-11
        val pio2_2 = 6.07710050630396597660e-11; val pio2_2t = 2.02226624879595063154e-21
        val pio2_3 = 2.02226624871116645580e-21; val pio2_3t = 8.47842766036889956997e-32
        val hx = hi(x)
        val ix = hx and 0x7FFFFFFF
        if (ix <= 0x3FE921FB) { y[0] = x; y[1] = 0.0; return 0 }
        if (ix < 0x4002D97C) {
            if (hx > 0) {
                var z = x - pio2_1
                if (ix != 0x3FF921FB) {
                    val y0 = z - pio2_1t
                    y[0] = y0; y[1] = (z - y0) - pio2_1t
                } else {
                    z -= pio2_2
                    val y0 = z - pio2_2t
                    y[0] = y0; y[1] = (z - y0) - pio2_2t
                }
                return 1
            } else {
                var z = x + pio2_1
                if (ix != 0x3FF921FB) {
                    val y0 = z + pio2_1t
                    y[0] = y0; y[1] = (z - y0) + pio2_1t
                } else {
                    z += pio2_2
                    val y0 = z + pio2_2t
                    y[0] = y0; y[1] = (z - y0) + pio2_2t
                }
                return -1
            }
        }
        if (ix <= 0x413921FB) {   // |x| ~<= 2^19 (pi/2)
            var t = abs(x)
            val n = (t * invpio2 + 0.5).toInt()
            val fn = n.toDouble()
            var r = t - fn * pio2_1
            var w = fn * pio2_1t
            var y0: Double
            if (n < 32 && ix != npio2hw[n - 1]) {
                y0 = r - w
            } else {
                val j = ix shr 20
                y0 = r - w
                var i = j - ((hi(y0) shr 20) and 0x7FF)
                if (i > 16) {
                    t = r
                    w = fn * pio2_2
                    r = t - w
                    w = fn * pio2_2t - ((t - r) - w)
                    y0 = r - w
                    i = j - ((hi(y0) shr 20) and 0x7FF)
                    if (i > 49) {
                        t = r
                        w = fn * pio2_3
                        r = t - w
                        w = fn * pio2_3t - ((t - r) - w)
                        y0 = r - w
                    }
                }
            }
            val y1 = (r - y0) - w
            if (hx < 0) { y[0] = -y0; y[1] = -y1; return -n }
            y[0] = y0; y[1] = y1
            return n
        }
        if (ix >= 0x7FF00000) { y[0] = x - x; y[1] = x - x; return 0 }
        // large: z = scalbn(|x|, ilogb(x) - 23), cut into 24-bit pieces
        val e0 = (ix shr 20) - 1046
        var z = words(ix - (e0 shl 20), lo(x))
        val tx = DoubleArray(3)
        for (i in 0 until 2) {
            tx[i] = z.toInt().toDouble()
            z = (z - tx[i]) * two24
        }
        tx[2] = z
        var nx = 3
        while (tx[nx - 1] == 0.0) nx -= 1
        val yy = DoubleArray(3)
        val n = kernelRemPio2(tx, yy, e0, nx, 2)
        if (hx < 0) { y[0] = -yy[0]; y[1] = -yy[1]; return -n }
        y[0] = yy[0]; y[1] = yy[1]
        return n
    }

    private val PIo2 = doubleArrayOf(
        1.57079625129699707031e+00, 7.54978941586159635335e-08, 5.39030252995776476554e-15,
        3.28200341580791294123e-22, 1.27065575308067607349e-29, 1.22933308981111328932e-36,
        2.73370053816464559624e-44, 2.16741683877804819444e-51,
    )

    private fun scalbn(x: Double, n: Int): Double = Math.scalb(x, n)

    /** __kernel_rem_pio2, for prec 2 (all rem_pio2 asks of it). */
    private fun kernelRemPio2(x: DoubleArray, y: DoubleArray, e0: Int, nx: Int, prec: Int): Int {
        val initJk = intArrayOf(2, 3, 4, 6)
        val two24 = 1.67772160000000000000e+07; val twon24 = 5.96046447753906250000e-08
        val iq = IntArray(20)
        val f = DoubleArray(20); val fq = DoubleArray(20); val q = DoubleArray(20)
        val jk = initJk[prec]; val jp = jk
        val jx = nx - 1
        var jv = (e0 - 3) / 24
        if (jv < 0) jv = 0
        var q0 = e0 - 24 * (jv + 1)
        var j = jv - jx
        val m = jx + jk
        for (i in 0..m) { f[i] = if (j < 0) 0.0 else twoOverPi[j].toDouble(); j += 1 }
        for (i in 0..jk) {
            var fw = 0.0
            for (jj in 0..jx) fw += x[jj] * f[jx + i - jj]
            q[i] = fw
        }
        var jz = jk
        var z: Double; var fw: Double; var n: Int; var ih: Int
        while (true) {
            // distill q[] into iq[] reversingly
            z = q[jz]
            var i = 0
            var jj = jz
            while (jj > 0) {
                fw = (twon24 * z).toInt().toDouble()
                iq[i] = (z - two24 * fw).toInt()
                z = q[jj - 1] + fw
                i += 1; jj -= 1
            }
            z = scalbn(z, q0)
            z -= 8.0 * floor(z * 0.125)
            n = z.toInt()
            z -= n.toDouble()
            ih = 0
            if (q0 > 0) {
                val k = iq[jz - 1] shr (24 - q0)
                n += k
                iq[jz - 1] -= k shl (24 - q0)
                ih = iq[jz - 1] shr (23 - q0)
            } else if (q0 == 0) {
                ih = iq[jz - 1] shr 23
            } else if (z >= 0.5) {
                ih = 2
            }
            if (ih > 0) {
                n += 1
                var carry = 0
                for (ii in 0 until jz) {
                    val jv2 = iq[ii]
                    if (carry == 0) {
                        if (jv2 != 0) { carry = 1; iq[ii] = 0x1000000 - jv2 }
                    } else {
                        iq[ii] = 0xFFFFFF - jv2
                    }
                }
                if (q0 > 0) {
                    when (q0) {
                        1 -> iq[jz - 1] = iq[jz - 1] and 0x7FFFFF
                        2 -> iq[jz - 1] = iq[jz - 1] and 0x3FFFFF
                    }
                }
                if (ih == 2) {
                    z = 1 - z
                    if (carry != 0) z -= scalbn(1.0, q0)
                }
            }
            // recompute if needed
            if (z == 0.0) {
                var acc = 0
                var ii = jz - 1
                while (ii >= jk) { acc = acc or iq[ii]; ii -= 1 }
                if (acc == 0) {
                    var k = 1
                    while (jk >= k && iq[jk - k] == 0) k += 1
                    for (i2 in (jz + 1)..(jz + k)) {
                        f[jx + i2] = twoOverPi[jv + i2].toDouble()
                        var fw2 = 0.0
                        for (j2 in 0..jx) fw2 += x[j2] * f[jx + i2 - j2]
                        q[i2] = fw2
                    }
                    jz += k
                    continue
                }
            }
            break
        }
        // chop off zero terms
        if (z == 0.0) {
            jz -= 1
            q0 -= 24
            while (iq[jz] == 0) { jz -= 1; q0 -= 24 }
        } else {
            z = scalbn(z, -q0)
            if (z >= two24) {
                fw = (twon24 * z).toInt().toDouble()
                iq[jz] = (z - two24 * fw).toInt()
                jz += 1
                q0 += 24
                iq[jz] = fw.toInt()
            } else {
                iq[jz] = z.toInt()
            }
        }
        fw = scalbn(1.0, q0)
        var i = jz
        while (i >= 0) { q[i] = fw * iq[i].toDouble(); fw *= twon24; i -= 1 }
        i = jz
        while (i >= 0) {
            fw = 0.0
            var k = 0
            while (k <= jp && k <= jz - i) { fw += PIo2[k] * q[i + k]; k += 1 }
            fq[jz - i] = fw
            i -= 1
        }
        // prec 1 or 2
        fw = 0.0
        i = jz
        while (i >= 0) { fw += fq[i]; i -= 1 }
        y[0] = if (ih == 0) fw else -fw
        fw = fq[0] - fw
        if (jz >= 1) for (i2 in 1..jz) fw += fq[i2]
        y[1] = if (ih == 0) fw else -fw
        return n and 7
    }

    // ---- Math.pow, as V8 12 computes it (ieee754.cc), line for line

    private val bp = doubleArrayOf(1.0, 1.5)
    private val dp_h = doubleArrayOf(0.0, 5.84962487220764160156e-01)
    private val dp_l = doubleArrayOf(0.0, 1.35003920212974897128e-08)

    fun pow(x: Double, y: Double): Double {
        val two53 = 9007199254740992.0; val huge = 1.0e300; val tiny = 1.0e-300
        val l1 = 5.99999999999994648725e-01; val l2 = 4.28571428578550184252e-01; val l3 = 3.33333329818377432918e-01
        val l4 = 2.72728123808534006489e-01; val l5 = 2.30660745775561754067e-01; val l6 = 2.06975017800338417784e-01
        val p1 = 1.66666666666666019037e-01; val p2 = -2.77777777770155933842e-03; val p3 = 6.61375632143793436117e-05
        val p4 = -1.65339022054652515390e-06; val p5 = 4.13813679705723846039e-08
        val lg2 = 6.93147180559945286227e-01; val lg2_h = 6.93147182464599609375e-01; val lg2_l = -1.90465429995776804525e-09
        val ovt = 8.0085662595372944372e-0017
        val cp = 9.61796693925975554329e-01; val cp_h = 9.61796700954437255859e-01; val cp_l = -7.02846165095275826516e-09
        val ivln2 = 1.44269504088896338700e+00; val ivln2_h = 1.44269502162933349609e+00; val ivln2_l = 1.92596299112661746887e-08

        var z: Double; var ax: Double; var p_h: Double; var p_l: Double
        val t1: Double; val t2: Double
        var r: Double; var s: Double; var t: Double; var u: Double; var v: Double
        var i: Int; var j: Int; var k: Int; var n: Int
        val hx = hi(x); val lx = lo(x); val hy = hi(y); val ly = lo(y)
        var ix = hx and 0x7fffffff
        val iy = hy and 0x7fffffff
        if ((iy or ly) == 0) return 1.0
        // (lx and ly are read as unsigned words there: "not zero" is all that is asked of them)
        if (ix > 0x7ff00000 || (ix == 0x7ff00000 && lx != 0) || iy > 0x7ff00000 || (iy == 0x7ff00000 && ly != 0)) return x + y
        var yisint = 0
        if (hx < 0) {
            if (iy >= 0x43400000) yisint = 2
            else if (iy >= 0x3ff00000) {
                k = (iy shr 20) - 0x3ff
                if (k > 20) {
                    j = ly ushr (52 - k)
                    if ((j shl (52 - k)) == ly) yisint = 2 - (j and 1)
                } else if (ly == 0) {
                    j = iy shr (20 - k)
                    if ((j shl (20 - k)) == iy) yisint = 2 - (j and 1)
                }
            }
        }
        if (ly == 0) {
            if (iy == 0x7ff00000) {
                return if (((ix - 0x3ff00000) or lx) == 0) y - y
                else if (ix >= 0x3ff00000) (if (hy >= 0) y else 0.0)
                else (if (hy < 0) -y else 0.0)
            }
            if (iy == 0x3ff00000) return if (hy < 0) 1.0 / x else x
            if (hy == 0x40000000) return x * x
            if (hy == 0x3fe00000 && hx >= 0) return sqrt(x)
        }
        ax = abs(x)
        if (lx == 0 && (ix == 0x7ff00000 || ix == 0 || ix == 0x3ff00000)) {
            z = ax
            if (hy < 0) z = 1.0 / z
            if (hx < 0) {
                if (((ix - 0x3ff00000) or yisint) == 0) z = Double.NaN
                else if (yisint == 1) z = -z
            }
            return z
        }
        n = (hx shr 31) + 1
        if ((n or yisint) == 0) return Double.NaN
        s = 1.0
        if ((n or (yisint - 1)) == 0) s = -1.0
        if (iy > 0x41e00000) {
            if (iy > 0x43f00000) {
                if (ix <= 0x3fefffff) return if (hy < 0) huge * huge else tiny * tiny
                if (ix >= 0x3ff00000) return if (hy > 0) huge * huge else tiny * tiny
            }
            if (ix < 0x3fefffff) return if (hy < 0) s * huge * huge else s * tiny * tiny
            if (ix > 0x3ff00000) return if (hy > 0) s * huge * huge else s * tiny * tiny
            t = ax - 1.0
            val ww = (t * t) * (0.5 - t * (0.3333333333333333333333 - t * 0.25))
            u = ivln2_h * t
            v = t * ivln2_l - ww * ivln2
            t1 = withLo(u + v, 0)
            t2 = v - (t1 - u)
        } else {
            n = 0
            if (ix < 0x00100000) { ax *= two53; n -= 53; ix = hi(ax) }
            n += (ix shr 20) - 0x3ff
            j = ix and 0x000fffff
            ix = j or 0x3ff00000
            if (j <= 0x3988E) k = 0
            else if (j < 0xBB67A) k = 1
            else { k = 0; n += 1; ix -= 0x00100000 }
            ax = withHi(ax, ix)
            u = ax - bp[k]
            v = 1.0 / (ax + bp[k])
            val ss = u * v
            val s_h = withLo(ss, 0)
            var t_h = withHi(0.0, ((ix shr 1) or 0x20000000) + 0x00080000 + (k shl 18))
            var t_l = ax - (t_h - bp[k])
            val s_l = v * ((u - s_h * t_h) - s_h * t_l)
            var s2 = ss * ss
            r = s2 * s2 * (l1 + s2 * (l2 + s2 * (l3 + s2 * (l4 + s2 * (l5 + s2 * l6)))))
            r += s_l * (s_h + ss)
            s2 = s_h * s_h
            t_h = withLo(3.0 + s2 + r, 0)
            t_l = r - ((t_h - 3.0) - s2)
            u = s_h * t_h
            v = s_l * t_h + t_l * ss
            p_h = withLo(u + v, 0)
            p_l = v - (p_h - u)
            val z_h = cp_h * p_h
            val z_l = cp_l * p_h + p_l * cp + dp_l[k]
            t = n.toDouble()
            t1 = withLo((((z_h + z_l) + dp_h[k]) + t), 0)
            t2 = z_l - (((t1 - t) - dp_h[k]) - z_h)
        }
        val y1 = withLo(y, 0)
        p_l = (y - y1) * t1 + y * t2
        p_h = y1 * t1
        z = p_l + p_h
        j = hi(z); i = lo(z)
        if (j >= 0x40900000) {
            if (((j - 0x40900000) or i) != 0) return s * huge * huge
            else if (p_l + ovt > z - p_h) return s * huge * huge
        } else if ((j and 0x7fffffff) >= 0x4090cc00) {
            if (((j - 0xc090cc00.toInt()) or i) != 0) return s * tiny * tiny
            else if (p_l <= z - p_h) return s * tiny * tiny
        }
        i = j and 0x7fffffff
        k = (i shr 20) - 0x3ff
        n = 0
        if (i > 0x3fe00000) {
            n = j + (0x00100000 shr (k + 1))
            k = ((n and 0x7fffffff) shr 20) - 0x3ff
            t = withHi(0.0, n and (0x000fffff shr k).inv())
            n = ((n and 0x000fffff) or 0x00100000) shr (20 - k)
            if (j < 0) n = -n
            p_h -= t
        }
        t = withLo(p_l + p_h, 0)
        u = t * lg2_h
        v = (p_l - (t - p_h)) * lg2 + t * lg2_l
        z = u + v
        val w = v - (z - u)
        t = z * z
        val tt1 = z - t * (p1 + t * (p2 + t * (p3 + t * (p4 + t * p5))))
        r = (z * tt1) / ((tt1 - 2.0) - (w + z * w))
        z = 1.0 - (r - z)
        j = hi(z) + (n shl 20)
        z = if ((j shr 20) <= 0) scalbn(z, n) else withHi(z, hi(z) + (n shl 20))
        return s * z
    }
}
