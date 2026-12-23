package com.rossgoodwin.glass.tuning

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The app's one door to the tuning panel. The Debug and Beta builds compile this file; Release compiles the empty
 * one of the same name under src/release, so the app's own code calls the same four things in every build and the
 * production build holds nothing of the panel.
 *
 * Even in a Beta the app looks as a user sees it: the panel opens only on holding the settings gear for three
 * seconds, and closing it leaves nothing on the screen.
 */
object TuningDoor {
    /** The panel is in this build. */
    const val HAS = true
    /** How long the gear is held before the panel opens. */
    const val HOLD_MS = 3000L

    /** At launch: the kept values in use before anything draws. onChange: told after every change on the panel. */
    fun load(c: Context, onChange: (() -> Unit)? = null) { TuningBook.of(c).onChange = onChange }

    /** The declaration's delete of the kept values. */
    fun forget(c: Context) { TuningBook.of(c).forget() }

    /** The panel, as a sheet over the glass, while `open`. */
    @Composable
    fun Panel(open: Boolean, onClose: () -> Unit) { if (open) TuningPanel(onClose) }

    /** For the settings gear: held HOLD_MS, `open` is called (and the press that follows the hold is taken, so the
     *  gear's own click doesn't open settings too). A shorter press is left alone. */
    fun Modifier.tuningHold(open: () -> Unit): Modifier = pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val up = withTimeoutOrNull(HOLD_MS) { waitForUpOrCancellation(PointerEventPass.Initial); true }
            if (up == null) {
                open()
                // the rest of this press is spent: nothing under it takes it for a click
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    e.changes.forEach { it.consume() }
                    if (e.changes.none { it.pressed }) break
                }
            }
        }
    }
}
