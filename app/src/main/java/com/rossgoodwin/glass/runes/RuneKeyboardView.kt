package com.rossgoodwin.glass.runes

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.KeyDance
import com.rossgoodwin.glass.core.runes.KeyDancing
import com.rossgoodwin.glass.core.runes.Region
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneKeyLayout
import com.rossgoodwin.glass.core.runes.RuneKeyLayout.Key
import kotlin.math.max
import kotlin.math.min

/*
 * The rune keyboard on screen (core's RuneKeyboard and RuneKeyLayout; Glass for iOS's RuneKeyboardView). The keys draw
 * runes; a key pressed keeps its rune at once, and the rune at the middle of the glass and in the card above moves
 * with it.
 *
 * As a system keyboard does: every finger is its own (two thumbs can roll across the keys); a key goes down under the
 * finger and is typed when the finger lifts; a finger sliding off a key goes to the key it slides onto; a rune key
 * shows its rune large in a callout above it while held. A key sinks to 0.9 and springs back past where it rests; a
 * kept rune's key pops. With the system's animations off (calm) nothing scales or springs.
 *
 * Delete takes back the last rune typed while it is still whole, and nothing else; a second press does nothing.
 *
 * The dance (core's KeyDance): once Listen has fed sound (RuneKeys.dance) and the ear has actually heard some, a beat
 * sends a wave across the keys, until the user stops it; before that the keys are a plain keyboard. A key whose rune
 * isn't kept glides to a near relative and back, a kept one traces itself, each lifts and turns a little as the wave
 * passes. Only the faces move: a key still keeps the rune it showed before the sound. The first dance brings a card
 * above the keys with Turn off and Keep dancing; the keyboard's settings hold the switch after that. Calm, the keys
 * never dance.
 */
@Composable
fun RuneKeyboardView(model: RuneKeys, onDone: () -> Unit, modifier: Modifier = Modifier, calm: Boolean = false, crease: Region? = null) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val l = remember(maxWidth, crease) { RuneKeyLayout(maxWidth.value.toDouble(), crease) }
        val sheet = remember(model.sheetVersion, l.runes) { model.keyboard.sheet(l.runes) }
        model.version   // read, so a rune kept or a setting changed draws the keys again
        val set = model.settings
        val view = LocalView.current
        val held = remember { mutableStateMapOf<PointerId, Key>() }
        var callout by remember { mutableStateOf<Key?>(null) }
        val pops = remember { mutableStateMapOf<Key, Int>() }
        var controls by remember { mutableStateOf(false) }
        val ink = LocalContentColor.current

        // ------------------------------------------------------------ the dance
        val dancing = remember { KeyDancing() }
        var tick by remember { mutableIntStateOf(0) }     // bumped each frame the dance moved
        var asking by remember { mutableStateOf(false) }  // the first dance has begun: its card may show
        val on = !calm && model.listening && set.dance
        val fresh = {
            KeyDance(sheet, model.keyboard.kept.codes.toSet(), model.keyboard.drawsWith, java.util.Random().nextInt().toLong() and 0xffffffffL, set.lineWeight, set.ends)
        }
        LaunchedEffect(sheet) { dancing.sheet(on, fresh); tick++ }
        LaunchedEffect(on, sheet) {
            if (!on) dancing.off()
            if (!on && dancing.dance?.resting != false) return@LaunchedEffect
            var last = 0L
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1.0 / 60 else (now - last) / 1e9
                last = now
                val sounding = android.os.SystemClock.uptimeMillis() - model.fedAt < RuneKeys.FED_MS
                if (!sounding && model.listening) model.listening = false   // Listen has gone quiet: this effect runs again, off
                when (dancing.step(model.low, model.mid, sounding, on, dt, fresh)) {
                    KeyDancing.Frame.STARTED, KeyDancing.Frame.MOVED -> tick++
                    KeyDancing.Frame.STOP -> { tick++; break }
                    else -> {}
                }
                if (!asking && dancing.dance?.resting == false) asking = true
            }
        }

        // ------------------------------------------------------------ what a key does
        fun type(k: Key) {
            when (k) {
                is Key.Rune -> {
                    val r = sheet.getOrNull(k.i) ?: return
                    if (model.keep(r)) { KeyFeel.keep(view); if (!calm) pops[k] = (pops[k] ?: 0) + 1; dancing.kept(r.tidied().code) }
                }
                Key.Delete -> if (model.takeBack()) { KeyFeel.delete(view); dancing.kept(model.keyboard.kept.codes.toSet()) }
                Key.Settings -> { KeyFeel.other(view); controls = true }
                Key.Shuffle -> { KeyFeel.other(view); model.shuffle() }
                Key.Like -> { KeyFeel.other(view); model.moreLike() }
                Key.Done -> { KeyFeel.other(view); onDone() }
            }
        }
        val typed = rememberUpdatedState<(Key) -> Unit> { type(it) }

        fun changed(latest: Key?) { callout = if (latest is Key.Rune) latest else held.values.firstOrNull { it is Key.Rune } }

        Box(
            Modifier.width(maxWidth).height(l.h.dp).pointerInput(l) {
                val d = density
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        for (c in e.changes) {
                            val key = l.key((c.position.x / d).toDouble(), (c.position.y / d).toDouble())
                            if (c.changedToDown()) {
                                if (key != null) { held[c.id] = key; KeyFeel.down(view); changed(key) }
                            } else if (c.changedToUp()) {
                                val k = held.remove(c.id)
                                changed(held.values.firstOrNull())
                                if (k != null) typed.value(k)
                            } else if (c.pressed) {
                                val was = held[c.id]
                                if (was != null && key != null && key != was) { held[c.id] = key; KeyFeel.slide(view); changed(key) }
                            }
                            c.consume()
                        }
                        // a gesture taken away (the system's back swipe, say): nothing is typed
                        if (e.changes.none { it.pressed } && held.isNotEmpty()) { held.clear(); changed(null) }
                    }
                }
            },
        ) {
            val down = held.values.toSet()
            for (p in l.places) {
                val k = p.key
                val f = p.frame
                val place = Modifier.offset(f.x.dp, f.y.dp).size(f.w.dp, f.h.dp)
                when (k) {
                    is Key.Rune -> {
                        val r = sheet.getOrNull(k.i)
                        val label = if (r == null) "" else runeLabel(r)
                        KeyCap(k in down, pops[k] ?: 0, calm, function = false,
                            modifier = place.graphicsLayer {
                                tick   // the pose is read again each frame the dance moves
                                val d = dancing.dance
                                if (d != null && k.i < d.keys.size) { val (lift, turn) = d.pose(k.i); scaleX = lift.toFloat(); scaleY = lift.toFloat(); rotationZ = turn.toFloat() }
                            }.semantics { contentDescription = label; role = Role.Button; onClick { type(k); true } },
                        ) {
                            if (r != null) Spacer(Modifier.fillMaxSize().padding(3.dp).drawBehind {
                                tick
                                val s = min(size.width, size.height) * RuneKeyLayout.FILL.toFloat()
                                val m = dancing.dance?.keys?.getOrNull(k.i)
                                val move = m?.move
                                if (m != null && move != null) drawRuneFrame(move.frame(m.t), Offset(size.width / 2, size.height / 2), s, ink)
                                else {
                                    val now = if (m != null && m.now != m.home) m.now else r
                                    RuneInk().add(com.rossgoodwin.glass.core.runes.RuneDrawing.of(now, set.lineWeight, ends = set.ends), (size.width - s) / 2, (size.height - s) / 2, s).draw(this, ink)
                                }
                            })
                        }
                    }
                    Key.Delete -> Fn(k, k in down, calm, place, stringResource(R.string.rune_keys_delete), { type(k) }) { Icon(painterResource(R.drawable.ic_rune_delete), null) }
                    Key.Settings -> Fn(k, k in down, calm, place, stringResource(R.string.rune_keys_settings), { type(k) }) { Icon(painterResource(R.drawable.ic_rune_settings), null) }
                    Key.Shuffle -> Fn(k, k in down, calm, place, stringResource(R.string.rune_keys_shuffle), { type(k) }) { Icon(painterResource(R.drawable.ic_rune_shuffle), null) }
                    Key.Like -> Fn(k, k in down, calm, place, stringResource(R.string.rune_keys_like), { type(k) }) {
                        Text(stringResource(R.string.rune_keys_like), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Key.Done -> Fn(k, k in down, calm, place, stringResource(R.string.rune_keys_done), { type(k) }) {
                        Text(stringResource(R.string.rune_keys_done), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // the rune held, large, above its key
            (callout as? Key.Rune)?.let { c ->
                val f = l.frame(c); val r = sheet.getOrNull(c.i)
                if (f != null && r != null) {
                    val w = f.w * 1.5; val h = f.h * 1.45
                    Surface(
                        Modifier.offset(calloutX(l, f, w).dp, (f.y - h - 6).dp).size(w.dp, h.dp).zIndex(2f).clearAndSetSemantics { },
                        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 8.dp,
                    ) { RuneFace(r, set.ends, set.lineWeight, Modifier.fillMaxSize().padding(6.dp)) }
                }
            }

            // the first dance's card: what's happening, and the switch, once
            if (asking && !set.danceSeen) {
                Surface(
                    Modifier.offset(RuneKeyLayout.PAD.dp, (-64).dp).width((max(0.0, (l.crease?.x ?: l.w) - 2 * RuneKeyLayout.PAD)).dp).zIndex(1f),
                    shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 4.dp,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.rune_dance_line), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton({ model.settings(set.copy(dance = false, danceSeen = true)) }) { Text(stringResource(R.string.rune_dance_off), fontWeight = FontWeight.SemiBold) }
                        TextButton({ model.settings(set.copy(danceSeen = true)) }) { Text(stringResource(R.string.rune_dance_keep)) }
                    }
                }
            }
        }

        if (controls) RuneKeysControls(model) { controls = false }
    }
}

/** The callout's left edge over its key: on the keyboard, and split, on the key's own side of the crease. */
internal fun calloutX(l: RuneKeyLayout, f: Region, w: Double): Double {
    var lo = 0.0; var hi = l.w
    l.crease?.let { c -> if (f.maxX <= c.x) hi = c.x else lo = c.maxX }
    return max(lo, min(hi - w, f.midX - w / 2))
}

/** TalkBack's words for a rune key: its number of lines, and its ring or dot. */
@Composable
private fun runeLabel(r: Rune): String {
    val parts = arrayListOf(stringResource(R.string.rune_key, r.strokes.size))
    if (r.ring >= 0) parts.add(stringResource(R.string.rune_key_ring))
    if (r.dot >= 0) parts.add(stringResource(R.string.rune_key_dot))
    return parts.joinToString(", ")
}

/** A key that isn't a rune. */
@Composable
private fun Fn(k: Key, down: Boolean, calm: Boolean, modifier: Modifier, label: String, press: () -> Unit, face: @Composable () -> Unit) {
    KeyCap(down, 0, calm, function = true, modifier = modifier.clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { press(); true } }, face = face)
}

/** A key's frame: it sinks while held and springs back past where it rests; a kept rune's key pops. */
@Composable
private fun KeyCap(down: Boolean, pops: Int, calm: Boolean, function: Boolean, modifier: Modifier = Modifier, face: @Composable () -> Unit) {
    val ink = LocalContentColor.current
    val sink by animateFloatAsState(
        if (down && !calm) 0.9f else 1f,
        if (calm) snap() else if (down) spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMedium),
        label = "key",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(pops) {
        if (pops > 0 && !calm) { pop.snapTo(1.14f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow)) }
    }
    Box(
        modifier.graphicsLayer { val s = sink * pop.value; scaleX *= s; scaleY *= s }
            .background(ink.copy(alpha = if (down) 0.32f else if (function) 0.08f else 0.14f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) { face() }
}

/**
 * The keys' feel in the hand: core's figures through the app's one player (feel/Haptics) where the phone reports what
 * they need; elsewhere the system's own keyboard haptics. Both follow the user's touch-feedback setting.
 */
internal object KeyFeel {
    private fun feel(v: View): com.rossgoodwin.glass.feel.KeyFeel? =
        if (com.rossgoodwin.glass.feel.Haptics.of(v.context).reported) com.rossgoodwin.glass.feel.KeyFeel(v.context) else null
    fun down(v: View) { feel(v)?.down() ?: v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    fun slide(v: View) { feel(v)?.slide() ?: v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun keep(v: View) { feel(v)?.keep() ?: v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE) }
    fun delete(v: View) { feel(v)?.delete() ?: v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_RELEASE) }
    fun other(v: View) { feel(v)?.other() ?: v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE) }
}

/** Whether the system's animations are off (as the glass reads it): nothing springs, and the keys never dance. */
@Composable
internal fun rememberCalm(): Boolean {
    val c = LocalContext.current
    return remember {
        try { android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } catch (e: Exception) { false }
    }
}
