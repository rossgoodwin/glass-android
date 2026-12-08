package com.rossgoodwin.glass.apple

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.apple.AppleIntro
import com.rossgoodwin.glass.sky.Picture
import kotlin.math.min

/*
 * The apple's introduction (core's AppleIntro holds the script and the figures). Between the sky test and the first
 * glass: the fruit large, on the glass's ground, running through its week once under a row of seven days, then whole
 * again with Continue. On Continue the ground fades and the fruit shrinks into the middle of the glass, handing over
 * to the glass's own as it lands. With animations off in the phone's settings it stays where it is and fades with the
 * ground.
 *
 * onWarm: the core holds still; the caller builds the glass underneath then, under the opaque ground, so its first
 * build's stall shows nowhere and the glass is there to land in. onDone: it has landed; the caller takes this screen
 * away. It keeps nothing: an empty apple record is a user who hasn't met it (AppleIntro.due), and the caller writes the
 * record when the glass first shows (AppleBook.opened). Left before then, it comes again on the next open.
 *
 * It fills the screen edge to edge, as the glass does, so the place it lands is the glass's middle. Call it inside
 * GlassTheme.
 */
@Composable
fun AppleIntroScreen(onDone: () -> Unit, modifier: Modifier = Modifier, onWarm: () -> Unit = {}) {
    val context = LocalContext.current
    val dens = LocalDensity.current.density
    val still = remember {
        try { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } catch (e: Exception) { false }
    }
    val done by rememberUpdatedState(onDone)
    val warm by rememberUpdatedState(onWarm)
    val ground = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    val cur = ink.toArgb(); val acc = Picture.ACC
    val fruit = Fruits.now

    /** Milliseconds since the first frame; and, once Continue is pressed, how far the flight has gone (0 to 1). */
    var t by remember { mutableLongStateOf(0L) }
    var p by remember { mutableFloatStateOf(-1f) }
    var left by remember { mutableStateOf(false) }
    /** Where the words' block (the week's row down) begins, in the screen's pixels: the fruit stands in the room above. */
    var wordsTop by remember { mutableFloatStateOf(Float.NaN) }
    var safeTop by remember { mutableFloatStateOf(0f) }

    // the script's clock: it runs until Continue shows, then stops drawing until it's pressed
    LaunchedEffect(Unit) {
        var t0 = 0L; var warmed = false
        while (t < AppleIntro.TODAY + AppleIntro.FADE + 400) {
            val now = withFrameNanos { it } / 1_000_000
            if (t0 == 0L) t0 = now
            t = now - t0
            if (!warmed && t >= AppleIntro.WARM) {
                // the glass built underneath: however long that holds the main thread, the script waits with it, so
                // the core stays still a little longer and nothing after it is skipped
                warmed = true
                val before = withFrameNanos { it } / 1_000_000
                warm()
                val stall = withFrameNanos { it } / 1_000_000 - before - 16
                if (stall > 50) t0 += stall
            }
        }
    }
    // the flight, once Continue is pressed
    LaunchedEffect(left) {
        if (!left) return@LaunchedEffect
        warm()                      // nothing new by now, unless something held the clock back
        var t0 = 0L
        while (p < 1f) {
            val now = withFrameNanos { it } / 1_000_000
            if (t0 == 0L) t0 = now
            p = min(1f, (now - t0).toFloat() / AppleIntro.FLIGHT)
        }
        done()
    }

    val taken = AppleIntro.taken(t)
    val flying = p >= 0f
    val words = if (flying) (1 - p / 0.25f).coerceIn(0f, 1f) else 1f          // the words go first
    val says = fruit.describe(context.resources, taken)

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = says }) {
            val w = size.width.toDouble(); val h = size.height.toDouble()
            val a = AppleIntro.large(w, h, safeTop.toDouble(), if (wordsTop.isNaN()) null else wordsTop.toDouble())
            // the flight is worked out in density-independent pixels, as the glass's own layout is, then set back in the screen's
            val f = when {
                !flying -> AppleIntro.Flight(a.x, a.y, a.size, 1.0, 1.0)
                still -> AppleIntro.Flight(a.x, a.y, a.size, 1.0 - p, 1.0 - p)
                else -> AppleIntro.flight(p.toDouble(), w / dens, h / dens, AppleIntro.Place(a.x / dens, a.y / dens, a.size / dens))
                    .let { AppleIntro.Flight(it.x * dens, it.y * dens, it.size * dens, it.apple, it.ground) }
            }
            drawRect(ground.copy(alpha = f.ground.toFloat()))
            val strength = (f.apple * (if (flying) 1.0 else AppleIntro.strength(t))).toFloat().coerceIn(0f, 1f)
            if (strength > 0.003f) drawIntoCanvas { cv ->
                val c = cv.nativeCanvas
                val layer = strength < 0.997f
                if (layer) c.saveLayerAlpha(0f, 0f, size.width, size.height, (strength * 255).toInt())
                fruit.draw(c, taken, f.x.toFloat(), f.y.toFloat(), f.size.toFloat(), cur, acc, 0f, -1f, 1f / dens)
                if (layer) c.restore()
            }
        }

        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .onGloballyPositioned { safeTop = it.positionInRoot().y }
                .padding(start = 28.dp, end = 28.dp, bottom = 24.dp).alpha(words),
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Week(t, cur, fruit, Modifier.onGloballyPositioned { wordsTop = it.positionInRoot().y })
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val n = AppleIntro.lines(t)
                Line(R.string.apple_intro_line1, n >= 1, MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), ink)
                Line(R.string.apple_intro_line2, n >= 2, MaterialTheme.typography.bodyLarge, ink)
                Line(R.string.apple_intro_line3, n >= 3, MaterialTheme.typography.bodyLarge, ink)
            }
            val ready = AppleIntro.ready(t)
            val show by animateFloatAsState(if (ready) 1f else 0f, tween(300), label = "continue")
            Button(onClick = { left = true }, enabled = ready && !left,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 52.dp).alpha(show)) {
                Text(stringResource(R.string.apple_intro_ask), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** The row of seven days under the fruit while the week runs: each stage small, today's ringed, and its day named. Its
 *  room is held from the start so nothing moves when it shows. */
@Composable
private fun Week(t: Long, cur: Int, fruit: Fruit, modifier: Modifier) {
    val day = AppleIntro.day(t)
    val dens = LocalDensity.current.density
    val show by animateFloatAsState(if (day == null) 0f else 1f, tween(350), label = "week")
    Column(modifier.alpha(show).clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.widthIn(max = 420.dp).fillMaxWidth().height(40.dp)) {
            val cell = size.width / (Apple.bites + 1); val r = min(cell, size.height)
            for (n in 0..Apple.bites) {
                val x = (n + 0.5f) * cell
                if (day == n + 1) drawCircle(Color(cur).copy(alpha = 0.1f), r * 0.5f, androidx.compose.ui.geometry.Offset(x, size.height / 2))
                drawIntoCanvas { fruit.draw(it.nativeCanvas, n, x, size.height / 2, r * 0.72f, cur, Picture.ACC, 0f, -1f, 1f / dens) }
            }
        }
        Text(stringResource(R.string.apple_intro_day, day ?: 1), style = MaterialTheme.typography.bodyMedium, color = Color(cur).copy(alpha = 0.75f))
        Spacer(Modifier.height(0.dp))
    }
}

@Composable
private fun Line(id: Int, shown: Boolean, style: TextStyle, ink: Color) {
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(500), label = "line")
    Text(stringResource(id), style = style, color = ink,
        modifier = Modifier.fillMaxWidth().alpha(a).then(if (shown) Modifier else Modifier.clearAndSetSemantics { }))
}
