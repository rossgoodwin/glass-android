package com.rossgoodwin.glass.astrology

import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.astrology.Astrology
import com.rossgoodwin.glass.core.astrology.AstrologyRecord
import com.rossgoodwin.glass.core.astrology.BirthDate
import com.rossgoodwin.glass.core.astrology.ZodiacDraw
import com.rossgoodwin.glass.core.astrology.ZodiacRead

/*
 * Launch extras for Astrology's looks and checks, in a debug build only (anything else ignores them all). They write
 * Astrology's own record at launch, before the glass reads it, so what shows is what a user with that record sees.
 *
 *   --ez astrology.fresh true          the record gone: no birth date, the switch off
 *   --es astrology.birth 1984-03-14    that birth date given and the zodiac on, with the defaults, or with
 *   --es astrology.read trop|sid|con   how it is read,
 *   --es astrology.draw hoop|ring      how it is drawn,
 *   --ez astrology.houses true         and the Placidus houses
 */
object AstrologyFlags {
    const val FRESH = "astrology.fresh"
    const val BIRTH = "astrology.birth"
    const val READ = "astrology.read"
    const val DRAW = "astrology.draw"
    const val HOUSES = "astrology.houses"

    private fun flag(i: Intent, k: String): Boolean =
        i.getBooleanExtra(k, false) || i.getStringExtra(k)?.lowercase() in setOf("true", "yes", "1")

    /** True if the record was written or deleted, so the caller has the glass read it again. */
    fun apply(intent: Intent?, book: Book, debug: Boolean = BuildConfig.DEBUG): Boolean {
        if (!debug || intent == null) return false
        var changed = false
        if (flag(intent, FRESH)) { AstrologyBook.forget(book); changed = true }
        val parts = intent.getStringExtra(BIRTH)?.split("-")?.mapNotNull { it.toIntOrNull() } ?: return changed
        if (parts.size != 3 || parts[1] !in 1..12 || parts[2] !in 1..31) return changed
        var r = Astrology.given(AstrologyRecord(), BirthDate(parts[0], parts[1], parts[2]))
        ZodiacRead.of(intent.getStringExtra(READ))?.let { r = r.copy(read = it) }
        if (intent.getStringExtra(DRAW) == "ring") r = r.copy(draw = ZodiacDraw.ring)
        r = r.copy(houses = flag(intent, HOUSES))
        AstrologyBook.keep(book, r)
        return true
    }
}
