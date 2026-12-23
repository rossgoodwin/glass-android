package com.rossgoodwin.glass.core.instruments

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * Pressure from the phone's own barometer: the pressure where the phone is, reduced to sea level by an altitude, and
 * the three-hour trend from the app's own record of what it read.
 *
 * The rule for the trend: the change over three hours, rising past +1 hPa, falling past -1, steady between; the ring
 * shows an arrow for rising and falling only. Both ends come from the record, so until the record holds a reading from
 * three hours back there is no trend and no arrow.
 *
 * What the record keeps (PressureRecord, the declaration's `pressure` row): sea-level pressure in tenths of a
 * hectopascal and the minute it was read, one every STEP minutes at most, none older than KEEP. Never the pressure
 * where the phone was, never the altitude, never a place: the altitude is used once, in memory, for the reduction, and
 * the station's pressure next to the sea level's would give it back.
 */
object Barometer {
    /** One reading kept every this many minutes at most. */
    const val STEP = 5L
    /** The trend's span: three hours. */
    const val SPAN = 180L
    /** How much further back than three hours the record's reading may be and still count. */
    const val SLACK = 15L
    /** Nothing older than this is kept: the span and its slack. */
    const val KEEP = SPAN + SLACK
    /** The threshold, hPa over three hours. */
    const val TURN = 1.0

    /** The pressure at sea level, hPa, from the pressure where the phone is (hPa) and its altitude above mean sea level
     *  (metres): the International Standard Atmosphere's barometric formula (15 °C at sea level, 6.5 K a kilometre),
     *  since the phone has no air temperature to use instead. */
    fun seaLevel(station: Double, altitude: Double): Double = station * (1 - 0.0065 * altitude / 288.15).pow(-5.25588)

    /** The altitude, meters, at which the pressure where the phone is (hPa) reduces to a given sea-level pressure (hPa):
     *  `seaLevel` turned round. For a phone with no altitude from anywhere else, the weather service's sea-level
     *  pressure for the place stands as the reference once, and the barometer moves the needle from there. About 8
     *  meters a hectopascal near the ground, so the reference's own error carries over at that rate. Null for a
     *  figure that isn't a pressure, or an altitude outside TypedAltitude's range. */
    fun altitude(station: Double, seaLevel: Double): Double? {
        if (!station.isFinite() || !seaLevel.isFinite() || station <= 0 || seaLevel <= 0) return null
        val h = 288.15 / 0.0065 * (1 - (station / seaLevel).pow(1 / 5.25588))
        return if (h.isFinite() && h >= TypedAltitude.LOW && h <= TypedAltitude.HIGH) h else null
    }

    /** The record with a new sea-level reading at `minute` (minutes since 1970): kept if STEP minutes have passed since
     *  the last kept one, and everything older than KEEP dropped. A clock set back starts the record over. */
    fun keep(r: PressureRecord, hPa: Double, minute: Long): PressureRecord {
        var s = r.samples
        s.lastOrNull()?.let { if (minute < it.minute) s = emptyList() }
        val last = s.lastOrNull()
        if (last == null || minute - last.minute >= STEP) s = s + PressureRecord.Sample(minute, (hPa * 10).roundToInt())
        return PressureRecord(s.filter { minute - it.minute <= KEEP })
    }

    /** The change over three hours, hPa: now against the record's latest reading from at least three hours back, if one
     *  stands no more than SLACK past that. Null until the record reaches a full three hours back: never sooner. */
    fun change(r: PressureRecord, hPa: Double, minute: Long): Double? {
        val want = minute - SPAN
        val then = r.samples.lastOrNull { it.minute <= want && want - it.minute <= SLACK } ?: return null
        return hPa - then.tenths / 10.0
    }

    /** The words for the change: rising past +1 hPa, falling past -1, steady between; null with no change yet. */
    fun trend(d: Double?): String? {
        if (d == null) return null
        val t = Readings.away(d * 10) / 10.0   // compared at a tenth
        return if (t > TURN) "rising" else if (t < -TURN) "falling" else "steady"
    }

    /** Every word `trend` can give. */
    val trends = listOf("rising", "falling", "steady")

    /** The weather holder's pressure for the ring: whole hectopascals, and the trend. */
    fun wx(hPa: Double, change: Double?) = Readings.Wx(baro = hPa.roundToLong().toDouble(), trend = trend(change))
}

/** The app's own record of what the barometer read (the declaration's `pressure` row): sea-level pressure and the
 *  minute, for the three-hour trend. Kept as JSON: {"samples":[{"m":minute,"p":tenths}]}. */
data class PressureRecord(val samples: List<Sample> = emptyList()) {
    /** Minutes since 1970, and sea-level pressure in tenths of a hectopascal. */
    data class Sample(val minute: Long, val tenths: Int)

    fun json(): String = samples.joinToString(",", "{\"samples\":[", "]}") { "{\"m\":${it.minute},\"p\":${it.tenths}}" }

    companion object {
        /** The record from its JSON; anything unreadable is an empty record. */
        fun from(json: String?): PressureRecord {
            if (json == null) return PressureRecord()
            return try {
                val l = Json.list(Json.obj(Json.parse(json))?.get("samples")) ?: return PressureRecord()
                PressureRecord(l.mapNotNull { e ->
                    val o = Json.obj(e) ?: return@mapNotNull null
                    val m = Json.num(o["m"]) ?: return@mapNotNull null; val p = Json.num(o["p"]) ?: return@mapNotNull null
                    Sample(m.toLong(), p.toInt())
                })
            } catch (e: Json.Bad) { PressureRecord() }
        }
    }
}
