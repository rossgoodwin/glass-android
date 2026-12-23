package com.rossgoodwin.glass.fares

import android.content.Context
import android.content.SharedPreferences
import com.rossgoodwin.glass.Book

/** Where the store keeps that a reviewer's code opened Glass (core's ReviewCode): the code's digest, never the code. */
interface ReviewKeep {
    fun digest(): String?
    fun keep(digest: String)

    object None : ReviewKeep {
        override fun digest(): String? = null
        override fun keep(digest: String) {}
    }
}

class ReviewBook(private val prefs: SharedPreferences) : ReviewKeep {
    override fun digest(): String? = try { prefs.getString(Book.FARES_REVIEW, null) } catch (e: ClassCastException) { null }
    override fun keep(digest: String) { prefs.edit().putString(Book.FARES_REVIEW, digest).apply() }

    companion object { fun of(c: Context): ReviewBook = ReviewBook(Book.of(c).prefs) }
}
