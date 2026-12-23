package com.rossgoodwin.glass.tuning

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.tuning.Tuning

/*
 * The tuning panel's keeper, in the Debug and Beta builds only (this folder, src/tuning, is compiled into those two
 * and never into Release; TuningBuildTest holds it). It holds the values in use, hands each change to core's
 * Tuning.now, where the glass reads them, and keeps them across launches in the app's own preferences under
 * `tuning.values`. Set back to the build's defaults, the record is deleted.
 */
class TuningBook private constructor(c: Context) {
    companion object {
        /** The preferences' key: the values set away from their defaults, as {"key": number}. */
        const val KEY = "tuning.values"
        @Volatile private var one: TuningBook? = null
        fun of(c: Context): TuningBook = one ?: synchronized(this) { one ?: TuningBook(c.applicationContext).also { one = it } }
    }

    private val app = c.applicationContext
    private val prefs = Book.of(app).prefs

    /** The values in use. */
    var t by mutableStateOf(prefs.getString(KEY, null)?.let { Tuning.unkept(it) } ?: Tuning()); private set
    /** Told after any change, so the glass can ask for a frame. */
    var onChange: (() -> Unit)? = null

    init { Tuning.now = t }

    fun set(key: String, v: Double) = use(t.with(key, v))
    fun reset() = use(Tuning())
    fun use(n: Tuning) {
        t = n
        Tuning.now = n
        prefs.edit().apply { if (n.values.isEmpty()) remove(KEY) else putString(KEY, n.kept) }.apply()
        onChange?.invoke()
    }

    /** The declaration's delete: the same as the panel's reset. */
    fun forget() = reset()

    /** The phone's model, Android and the build: what tells one phone's file from another's. Never the phone's own
     *  name, its owner's, or anything that picks out one phone of a model. */
    val about: Map<String, String> get() {
        val m = app.resources.displayMetrics
        return mapOf(
            "model" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "android" to (Build.VERSION.RELEASE ?: "?"),
            "build" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "screen" to "${m.widthPixels}x${m.heightPixels}",
        )
    }
}
