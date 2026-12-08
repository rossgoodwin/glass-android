package com.rossgoodwin.glass.declaration

import android.content.Context
import android.content.SharedPreferences
import android.text.format.Formatter
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.core.declaration.DeclarationRow
import com.rossgoodwin.glass.core.declaration.StoredValue

/*
 * The declaration's reading of the phone (core's Declaration): each record's value as the app's preferences hold it,
 * for its size; the deletes; and the rows' words, found by name. Nothing here is kept: the screen reads it again each
 * time it shows.
 */
object DeclarationBook {
    /** One record's value now, or null if nothing is kept under its key. */
    fun value(prefs: SharedPreferences, key: String): StoredValue? = when (val v = prefs.all[key]) {
        null -> null
        is String -> StoredValue.Text(v)
        is Set<*> -> StoredValue.Data(v.sumOf { it.toString().toByteArray(Charsets.UTF_8).size })
        else -> StoredValue.Number      // a whole number, a decimal or a flag
    }

    /** Every listed record's value now; a key with nothing kept is absent. */
    fun values(book: Book): Map<String, StoredValue> {
        val out = HashMap<String, StoredValue>()
        for (k in Declaration.rows.flatMap { it.keys }) value(book.prefs, k)?.let { out[k] = it }
        return out
    }

    /**
     * The delete: every key the rows keep, gone from the phone before this returns. What each drove comes back as its
     * row says; the screen tells its caller which rows went (DeclarationScreen's onForgot).
     */
    fun forget(book: Book, rows: Collection<DeclarationRow>) {
        val keys = Declaration.keys(rows)
        if (keys.isEmpty()) return
        book.prefs.edit().apply { keys.forEach { remove(it) } }.commit()
    }

    /** A row's word by its string resource's name; the name itself if the string is missing, so the gap shows. */
    fun word(c: Context, name: String): String {
        val id = c.resources.getIdentifier(name, "string", c.packageName)
        return if (id == 0) name else c.getString(id)
    }

    /** A size as the phone writes sizes. */
    fun size(c: Context, bytes: Int): String = Formatter.formatShortFileSize(c, bytes.toLong())
}
