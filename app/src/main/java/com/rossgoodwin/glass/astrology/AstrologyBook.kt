package com.rossgoodwin.glass.astrology

import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.astrology.Astrology
import com.rossgoodwin.glass.core.astrology.AstrologyRecord
import com.rossgoodwin.glass.core.astrology.BirthDate
import com.rossgoodwin.glass.core.astrology.ZodiacChart
import com.rossgoodwin.glass.core.astrology.ZodiacDraw
import com.rossgoodwin.glass.core.astrology.ZodiacRead
import com.rossgoodwin.glass.sky.Glass
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.sky.Zodiac
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * Astrology's record on the phone (core's AstrologyRecord): the view's switch, the birth date (given or picked) and
 * how the zodiac is read and drawn, as one JSON value under one key of the app's preferences, with its row on the
 * declaration. Nothing of it leaves the phone. Deleting it takes the zodiac off the glass and brings the birth date's
 * question back.
 *
 * The glass takes its chart from here (`chart`, `hand`): the zodiac on its switch and a birth date, at whatever sky
 * the sky test chose.
 */
object AstrologyBook {
    /** The one key the record is kept under. */
    const val KEY = "glass.astrology"

    /** Every key the record writes, for the check that it keeps nothing else. */
    val keys: Set<String> = setOf(KEY)

    /** The record, or the defaults with no date if nothing readable is kept. */
    fun record(book: Book): AstrologyRecord {
        val j = book.json(KEY) ?: return AstrologyRecord()
        val b = j.optJSONObject(AstrologyRecord.BIRTH)
        fun bool(k: String) = j.opt(k) as? Boolean
        fun int(k: String) = (b?.opt(k) as? Number)?.toInt()
        return AstrologyRecord.read(
            bool(AstrologyRecord.ON), j.has(AstrologyRecord.BIRTH) && !j.isNull(AstrologyRecord.BIRTH),
            int(AstrologyRecord.YEAR), int(AstrologyRecord.MONTH), int(AstrologyRecord.DAY),
            bool(AstrologyRecord.PICKED), j.opt(AstrologyRecord.READ) as? String, j.opt(AstrologyRecord.DRAW) as? String, bool(AstrologyRecord.HOUSES),
        ) ?: AstrologyRecord()
    }

    /** The record kept whole. The caller tells the glass (GlassView.read, which hands it the chart). */
    fun keep(book: Book, r: AstrologyRecord) = book.put(KEY, JSONObject(r.fields()))

    /** The declaration's delete. */
    fun forget(book: Book) = book.delete(KEY)

    /** The glass's chart from the record. */
    fun chart(book: Book): ZodiacChart = Astrology.chart(record(book))

    /** The chart handed to a glass. Nothing happens there if nothing changed (Zodiac.set). */
    fun hand(scene: Scene, book: Book) { val c = chart(book); scene.chart(c.birth, c.zodiac, c.wheel, c.houses) }

    // ---------------------------------------------------------------- the date, for the picker and for writing it out

    /** The date as Material's date picker holds one: midnight UTC on the day, in milliseconds. */
    fun millis(b: BirthDate): Long = b.days.toLong() * 86_400_000L
    fun birth(utcMillis: Long): BirthDate = BirthDate.ofDays(Math.floorDiv(utcMillis, 86_400_000L).toInt())

    /** Today by the phone's calendar. */
    fun today(zone: ZoneId = ZoneId.systemDefault()): BirthDate { val d = LocalDate.now(zone); return BirthDate(d.year, d.monthValue, d.dayOfMonth) }
    fun thisYear(zone: ZoneId = ZoneId.systemDefault()): Int = today(zone).year

    /** The date in the phone's own long form ("March 14, 1984"). */
    fun words(b: BirthDate, locale: Locale = Locale.getDefault()): String =
        LocalDate.of(b.year, b.month, b.day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))

    // ---------------------------------------------------------------- the Sun's sign

    /** The sign the Sun stood in at noon UTC on the date, by the reading: its number (0 Aries to 11 Pisces, Zodiac.OPH
     *  for Ophiuchus) and its name as the glass names it. Null if the library fails. */
    fun sun(d: BirthDate, read: ZodiacRead): Pair<Int, String>? = try {
        val L = Zodiac.lonOf("Sun", d.noon); val segs = Zodiac.zSegs(d.noon, read.raw)
        (segs.firstOrNull { Glass.wrap(L - it.from) < it.w } ?: segs.lastOrNull())?.let { it.k to it.name }
    } catch (e: Exception) { null }

    // ---------------------------------------------------------------- the choices' words

    /** A choice's words, named outright (never looked up by name at run time). */
    fun word(m: ZodiacRead): Int = when (m) {
        ZodiacRead.trop -> R.string.astrology_read_trop
        ZodiacRead.sid -> R.string.astrology_read_sid
        ZodiacRead.con -> R.string.astrology_read_con
    }
    fun word(m: ZodiacDraw): Int = when (m) {
        ZodiacDraw.hoop -> R.string.astrology_draw_hoop
        ZodiacDraw.ring -> R.string.astrology_draw_ring
    }
}
