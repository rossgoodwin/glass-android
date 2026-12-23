package com.rossgoodwin.glass.units

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.util.LocaleData
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.units.RegionFacts
import com.rossgoodwin.glass.core.units.TempUnit
import com.rossgoodwin.glass.core.units.Units
import java.util.Locale

/*
 * The units the Air reads in (core's Units): the user's own choice of °C or °F once made, else what the phone says
 * (its Temperature setting where it has one, then its region). The choice is the one thing kept, a single value in
 * the app's preferences (`units.temp`: "c" or "f") with its row on the declaration (`units`); while the phone decides,
 * nothing is kept. Deleting the row hands the units back to the phone.
 *
 * For any screen that sets or reads the units:
 *   UnitsBook.now(context)          the unit in use
 *   UnitsBook.chosen(book)          the user's choice, or null while the phone decides
 *   UnitsBook.choose(book, f)       the user's choice, kept
 *   UnitsBook.forget(book)          back to the phone's
 *   UnitsBook.phone()               what the phone says (its region is the news tone's too)
 *   UnitsBook.distance(km)          "59 km" or "37 mi", as the phone measures
 *   UnitsBook.metric()              kilometers and meters, or miles and feet where the phone measures the US way
 *
 * Nothing here reaches the network or a sensor: the locale and the preferences only.
 */
object UnitsBook {
    /** The one key the record writes. */
    const val KEY = "units.temp"
    val keys: Set<String> = setOf(KEY)

    /** The user's choice, or null while the phone decides (anything unreadable counts as no choice). */
    fun chosen(book: Book): TempUnit? = TempUnit.read(try { book.prefs.getString(KEY, null) } catch (e: ClassCastException) { null })

    /** The user's choice, kept. */
    fun choose(book: Book, u: TempUnit) { book.prefs.edit().putString(KEY, u.name).apply() }

    /** The declaration's delete: the phone decides again. */
    fun forget(book: Book) = book.delete(KEY)

    /** The phone's own locale, with the user's regional preferences on it where Android has them. */
    fun locale(): Locale = Locale.getDefault(Locale.Category.FORMAT)

    /**
     * What the phone says. The Temperature setting (Android 14 and later: Settings, System, Languages, Regional
     * preferences) reaches the locale as CLDR's `mu` keyword, its values cut to eight letters ("fahrenhe"). The
     * measurement system is the locale's own `ms` keyword where set, else ICU's answer for the region.
     */
    fun phone(l: Locale = locale()): RegionFacts {
        val temperature = when (l.getUnicodeLocaleType("mu")?.lowercase(Locale.ROOT)) {
            "fahrenhe", "fahrenheit" -> "fahrenheit"
            "celsius" -> "celsius"
            else -> null
        }
        val system = when (val ms = l.getUnicodeLocaleType("ms")?.lowercase(Locale.ROOT)) {
            "metric", "ussystem", "uksystem" -> ms
            else -> try {
                when (LocaleData.getMeasurementSystem(ULocale.forLocale(l))) {
                    LocaleData.MeasurementSystem.US -> "ussystem"
                    LocaleData.MeasurementSystem.UK -> "uksystem"
                    else -> "metric"
                }
            } catch (e: RuntimeException) { null }
        }
        return RegionFacts(temperature, l.country.takeIf { it.isNotEmpty() }, system)
    }

    /** The unit in use: the choice, else the phone's. */
    fun now(book: Book, l: Locale = locale()): TempUnit = Units.now(chosen(book), phone(l))
    fun now(c: Context): TempUnit = now(Book.of(c))

    /** Whether lengths read in meters and kilometers: everywhere but where the phone measures the US way (feet and
     *  miles there). The Sea's distance and the typed altitude's first unit both go by it. */
    fun metric(l: Locale = locale()): Boolean = !Units.miles(phone(l))

    /** A distance in whole kilometers or miles, as the phone measures (1 at least), in the phone's own short form:
     *  "59 km", "37 mi". Kilometers everywhere but where the phone measures the US way. */
    fun distance(km: Double, l: Locale = locale()): String {
        val d = Units.distance(km, phone(l))
        val unit = if (d.miles) MeasureUnit.MILE else MeasureUnit.KILOMETER
        return try { MeasureFormat.getInstance(l, MeasureFormat.FormatWidth.SHORT).format(Measure(d.figure, unit)) }
        catch (e: RuntimeException) { "${d.figure} ${if (d.miles) "mi" else "km"}" }
    }
}
