package com.rossgoodwin.glass.fares

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.fares.Meter
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

/*
 * The usage clock as the app keeps it (core's Meter and MeterRun): the bank of hours the six-hour and day passes buy,
 * in the app's own preferences under one key, on the phone and nowhere else. A phone with no record banks every such
 * pass Google Play still lists at full.
 */

/** Where the store keeps the meter. Tests give their own; `None` keeps nothing (the bank then lasts one run of the app). */
interface MeterKeep {
    fun record(): Meter?
    fun keep(m: Meter)

    object None : MeterKeep {
        override fun record(): Meter? = null
        override fun keep(m: Meter) {}
    }
}

class MeterBook(private val prefs: SharedPreferences) : MeterKeep {
    override fun record(): Meter? = read(prefs.getString(KEY, null))
    override fun keep(m: Meter) { prefs.edit().putString(KEY, json(m)).apply() }

    companion object {
        /** Kept on the phone: the hours of use left, and which purchases they came from (each by its pass and the moment it was bought). */
        const val KEY = "fares.meter"

        fun of(c: Context): MeterBook = MeterBook(Book.of(c).prefs)

        fun json(m: Meter): String = JSONObject()
            .put("left", m.left)
            .put("seen", JSONArray(m.seen)).put("back", JSONArray(m.back)).put("used", JSONArray(m.used))
            .put("gave", JSONObject().also { o -> for ((k, v) in m.gave) o.put(k, v) })
            .put("took", JSONObject().also { o -> for ((k, v) in m.took) o.put(k, v) })
            .toString()

        /** The record read back; null for anything that isn't one. */
        fun read(text: String?): Meter? {
            if (text == null) return null
            return try {
                val o = JSONObject(text)
                fun list(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
                fun map(k: String) = o.optJSONObject(k)?.let { m -> m.keys().asSequence().associateWith { m.getDouble(it) } } ?: emptyMap()
                if (!o.has("left") || !o.has("seen") || !o.has("back")) return null
                Meter.of(o.getDouble("left"), list("seen"), list("back"), map("gave"), map("took"), list("used"))
            } catch (e: Exception) { null }
        }
    }
}

/**
 * Runs the meter (Store.tick): a reading each second while the app is in front, and one at every change of that, so
 * going out of sight stops the run and keeps the bank at once. The meter counts on the phone's steady clock, so the
 * timer only decides how often it is read, never how much is counted. Put it anywhere in the app's one screen.
 */
@Composable
fun MeterRunner(store: Store) {
    val owner = LocalLifecycleOwner.current
    var showing by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val watch = LifecycleEventObserver { _, _ ->
            showing = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            store.tick(showing)
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); store.tick(false) }
    }
    LaunchedEffect(showing, store.access) {
        store.tick(showing)
        while (showing) { delay(1000); store.tick(true) }
    }
}
