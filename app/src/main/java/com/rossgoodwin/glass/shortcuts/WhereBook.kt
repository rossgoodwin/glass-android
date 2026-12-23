package com.rossgoodwin.glass.shortcuts

import android.content.Context
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.place.Where
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.notes.NoteSkies
import com.rossgoodwin.glass.risk.RiskBook

/*
 * "Where is Mars", answered on the phone (core's Where): a line worked out from the phone's clock, the sky the user
 * chose and the place Glass already keeps. Nothing reaches the network, no new fix is asked for, and nothing is kept.
 *
 * What it reads, in order, stopping at the first gate that fails: whether the risk screen has been accepted, the sky
 * chosen (a body past it isn't named), and only then the place.
 */
object WhereBook {
    /** The bodies an answer can be about: the glass's own, in its order. */
    val bodies: List<String> get() = NoteSkies.names

    fun answer(c: Context, body: String, now: Long = System.currentTimeMillis()): Where.Answer {
        val book = Book.of(c)
        val risked = !RiskBook(book).mustShow()
        val tier = GoatBook.record(book).sky
        val inSky: ((String) -> Boolean)? = tier?.let { t ->
            val shows = t.bodies(bodies); { b: String -> bodies.indexOf(b).let { it >= 0 && shows[it] } }
        }
        Where.gate(body, risked, inSky)?.let { return it }
        return Where.answer(body, risked, inSky, book.place()) { b, lat, lon -> NoteSkies.altAz(b, now, lat, lon) }
    }

    fun name(c: Context, body: String): String = c.getString(when (body) {
        "Sun" -> R.string.where_body_sun
        "Moon" -> R.string.where_body_moon
        "Mercury" -> R.string.where_body_mercury
        "Venus" -> R.string.where_body_venus
        "Mars" -> R.string.where_body_mars
        "Jupiter" -> R.string.where_body_jupiter
        "Saturn" -> R.string.where_body_saturn
        "Uranus" -> R.string.where_body_uranus
        "Neptune" -> R.string.where_body_neptune
        else -> R.string.where_body_pluto
    })

    private val points = intArrayOf(R.string.where_point_north, R.string.where_point_northeast, R.string.where_point_east,
        R.string.where_point_southeast, R.string.where_point_south, R.string.where_point_southwest, R.string.where_point_west,
        R.string.where_point_northwest)
    fun point(c: Context, p: Int): String = c.getString(points[((p % 8) + 8) % 8])

    /** The line. */
    fun words(c: Context, a: Where.Answer, body: String): String = when (a) {
        Where.Answer.Risk -> c.getString(R.string.where_risk)
        Where.Answer.NoSky -> c.getString(R.string.where_noSky)
        Where.Answer.Past -> c.getString(R.string.where_past, name(c, body))
        Where.Answer.NoPlace -> c.getString(R.string.where_noPlace)
        is Where.Answer.Up -> c.getString(R.string.where_up, name(c, body), point(c, a.point), a.height)
        is Where.Answer.Down -> c.getString(R.string.where_down, name(c, body), point(c, a.point), a.depth)
    }
}
