package com.rossgoodwin.glass.tuning

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/*
 * The production build's door to the tuning panel: there is none. The same four things the Debug and Beta builds
 * call (src/tuning), each doing nothing, so the app's own code is one code in every build.
 */
object TuningDoor {
    const val HAS = false
    fun load(c: Context, onChange: (() -> Unit)? = null) {}
    fun forget(c: Context) {}
    @Composable
    fun Panel(open: Boolean, onClose: () -> Unit) {}
    fun Modifier.tuningHold(open: () -> Unit): Modifier = this
}
