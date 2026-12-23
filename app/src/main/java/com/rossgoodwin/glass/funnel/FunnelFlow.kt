package com.rossgoodwin.glass.funnel

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.funnel.Funnel
import com.rossgoodwin.glass.core.funnel.FunnelEnd
import com.rossgoodwin.glass.core.funnel.FunnelRecord
import com.rossgoodwin.glass.core.funnel.FunnelSheet
import com.rossgoodwin.glass.core.funnel.FunnelStep
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatChooser
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.goat.GoatPreview
import com.rossgoodwin.glass.goat.GoatWords
import com.rossgoodwin.glass.units.UnitsPicker
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The funnel on screen (core's Funnel holds the order and the saved place, and this file only draws the step it
 * names): the opening page, the sky test's questions and the paperwork's sheets by turns, and Checks. Every change
 * goes straight to the caller (`keep`), who writes it to the record, so a phone that closes Glass partway opens on the
 * step it left.
 *
 * Whole screens on the glass's ground, as the risk screen and the sky test are: words as Compose text (the phone's
 * font size, TalkBack), one column no wider than 560 dp that scrolls where the screen is short.
 *
 * Nothing here asks Android for anything, and nothing here builds any part of the glass (the app's FunnelSourcesTest
 * reads this folder): the funnel explains, and the card on the glass asks. The one picture is the sky the test chose,
 * on Checks, drawn as "Ask the Pilot" draws his (GoatPreview: a fixed place and moment, nobody's sky).
 *
 * Call it inside GlassTheme.
 *
 * @param record the place this flow stands at (Funnel.settled; from Settings, resumed).
 * @param keep a step taken: the record to keep.
 * @param finish Checks read: the sky to keep, and the record.
 * @param skip the first open: skipping, with its warning. Null from Settings, where Close leaves instead.
 * @param close from Settings: leave, the place kept.
 * @param clock milliseconds that only go forward, for the moment a step takes before it takes a touch.
 */
@Composable
fun FunnelFlow(
    record: FunnelRecord,
    keep: (FunnelRecord) -> Unit,
    finish: (FunnelEnd) -> Unit,
    modifier: Modifier = Modifier,
    skip: ((FunnelEnd) -> Unit)? = null,
    close: (() -> Unit)? = null,
    clock: () -> Long = SystemClock::uptimeMillis,
) {
    val step = Funnel.inside(record)
    var skipping by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    // when the step on screen took its place: it takes no touch until it has stood a moment (Funnel.SETTLE)
    var shownAt by remember { mutableLongStateOf(clock()) }
    val name = name(step, skipping, asking)
    LaunchedEffect(name) { shownAt = clock() }
    LaunchedEffect(step) { skipping = false; asking = false }

    /** A touch counts only once the step has stood a moment: one that lands as a step arrives answers nothing. */
    fun settled(act: () -> Unit) { if (Funnel.takes((clock() - shownAt) / 1000.0)) act() }
    fun go(r: FunnelRecord) { if (r != record) keep(r) }

    BackHandler(enabled = asking || skipping || close != null) {
        when { asking -> asking = false; skipping -> skipping = false; else -> close?.invoke() }
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).testTag(name)) {
            if (asking) {
                // "Ask the Pilot": his pictures of each sky
                FunnelPilot(pick = { tier -> asking = false; go(Funnel.askThePilot(record, tier)) }, back = { asking = false })
            } else key(name) {
                // only a question stands in the middle of the screen, as the sky test's do; a page of words starts at the top
                val centered = skipping || step is FunnelStep.Question
                Column(
                    Modifier.align(if (centered) Alignment.Center else Alignment.TopCenter).verticalScroll(rememberScrollState())
                        .widthIn(max = 560.dp).fillMaxWidth().padding(28.dp)
                        // from Settings, clear of Close
                        .padding(top = if (close == null) 0.dp else 44.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    Bar(record)
                    when {
                        skipping -> SkipWarning(
                            no = { skipping = false },
                            yes = { Funnel.skip(record)?.let { skip?.invoke(it) } },
                        )
                        step == FunnelStep.Opening -> {
                            Title(R.string.funnel_opening_title)
                            Words(R.string.funnel_opening_p1, R.string.funnel_opening_p2, R.string.funnel_opening_p3, R.string.funnel_opening_p4, R.string.funnel_opening_p5)
                            Next { settled { go(Funnel.read(record)) } }
                        }
                        step is FunnelStep.Question -> Question(step.n, answer = { i -> settled { go(Funnel.answer(record, i)) } }, ask = { settled { asking = true } })
                        step == FunnelStep.Checks -> Checks(record, retake = { go(Funnel.retake(record)) }, done = { settled { Funnel.finish(record)?.let(finish) } })
                        step is FunnelStep.Sheet -> {
                            Sheet(step.sheet)
                            Next { settled { go(Funnel.read(record)) } }
                        }
                    }
                    if (skip != null && !skipping && step != null && step != FunnelStep.Checks) {
                        TextButton(onClick = { settled { skipping = true } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).alpha(0.8f).testTag("funnel.skip")) {
                            Text(stringResource(R.string.funnel_skip), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (close != null && !asking) {
                TextButton(onClick = close, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).heightIn(min = 48.dp).testTag("funnel.close")) {
                    Text(stringResource(R.string.goat_retake_close))
                }
            }
        }
    }
}

/** The step's name for the tests (never read or spoken). */
private fun name(step: FunnelStep?, skipping: Boolean, asking: Boolean): String = when {
    skipping -> "funnel-skip"
    asking -> "funnel-pilot"
    step == FunnelStep.Opening -> "funnel-opening"
    step is FunnelStep.Question -> "funnel-q${step.n + 1}"
    step is FunnelStep.Sheet -> "funnel-p${step.sheet.number}"
    else -> "funnel-done"
}

// ---------------------------------------------------------------- the steps

@Composable
private fun Bar(record: FunnelRecord) {
    val p = Funnel.progress(record)
    val label = stringResource(R.string.funnel_bar)
    val value = stringResource(R.string.funnel_bar_value, min(p.at + 1, p.of), p.of)
    LinearProgressIndicator(
        progress = { p.at.toFloat() / p.of },
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label; stateDescription = value },
        color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

@Composable
private fun ColumnScope.Sheet(s: FunnelSheet) {
    Kicker(s)
    when (s) {
        FunnelSheet.place -> {
            Title(R.string.funnel_p01_title)
            Heading(R.string.funnel_p01_place)
            Words(R.string.funnel_p01_place_p1, R.string.funnel_p01_place_p2)
            Heading(R.string.settings_units)
            Words(R.string.funnel_p01_units_p1)
            // the phone's until picked; a pick is kept as the user's own (UnitsBook), and the glass reads it when it is built
            UnitsPicker(tag = "funnel-units")
            Words(R.string.funnel_p01_units_p2)
        }
        FunnelSheet.weather -> { Title(R.string.funnel_p02_title); Words(R.string.funnel_p02_p1, R.string.funnel_p02_p2, R.string.funnel_p02_p3) }
        FunnelSheet.sky -> { Title(R.string.funnel_p03_title); Words(R.string.funnel_p03_p1, R.string.funnel_p03_p2, R.string.funnel_p03_p3, R.string.funnel_p03_p4) }
        FunnelSheet.space -> { Title(R.string.funnel_p04_title); Words(R.string.funnel_p04_p1, R.string.funnel_p04_p2, R.string.funnel_p04_p3) }
        FunnelSheet.ground -> { Title(R.string.funnel_p05_title); Words(R.string.funnel_p05_p1, R.string.funnel_p05_p2, R.string.funnel_p05_p3) }
        FunnelSheet.culture -> { Title(R.string.funnel_p07_title); Words(R.string.funnel_p07_p1, R.string.funnel_p07_p2, R.string.funnel_p07_p3) }
        FunnelSheet.checks -> {}
    }
}

/** One of the sky test's questions, as the test's own screen asks it: the same words, the same order, "Ask the Pilot"
 *  under it. */
@Composable
private fun Question(n: Int, answer: (Int) -> Unit, ask: () -> Unit) {
    val q = GoatBank.draft[min(n, GoatBank.draft.size - 1)]
    Text(stringResource(GoatWords.question(q)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() })
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (i in 0 until q.options) {
            // an answer reads flush left, wrapped or not
            FilledTonalButton(onClick = { answer(i) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("goat.option.$i"), shape = RoundedCornerShape(18.dp)) {
                Text(stringResource(GoatWords.option(q, i)), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            }
        }
    }
    Button(onClick = ask, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp).testTag("funnel.ask")) {
        Text(stringResource(R.string.goat_ask), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** The warning before a skip (allowed, and told the experience will be the lesser for it), a page in the funnel's own
 *  place. */
@Composable
private fun SkipWarning(no: () -> Unit, yes: () -> Unit) {
    Title(R.string.funnel_skip_title)
    Words(R.string.funnel_skip_p1, R.string.funnel_skip_p2)
    Button(onClick = no, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("funnel.skip.no")) {
        Text(stringResource(R.string.funnel_skip_no), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
    OutlinedButton(onClick = yes, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("funnel.skip.yes")) {
        Text(stringResource(R.string.funnel_skip_yes))
    }
}

/** Checks, the last sheet: the sky the test chose, drawn as the Pilot draws his; which spheres start lit and which
 *  dark; a compass explained, with the test again a touch away; then on to the glass. */
@Composable
private fun Checks(record: FunnelRecord, retake: () -> Unit, done: () -> Unit) {
    val r = Funnel.result(record)
    val sky = r?.sky ?: GoatTier.compass
    val byPilot = r?.by == GoatChooser.pilot
    Kicker(FunnelSheet.checks)
    Title(R.string.funnel_p10_title)
    Words(R.string.funnel_p10_p1)

    Heading(R.string.funnel_p10_sky)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {}.testTag("funnel-sky-${sky.name}")) {
        SkyPicture(sky, Modifier.size(112.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer))
        Text(stringResource(GoatWords.sky(sky)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
    Words(if (sky == GoatTier.compass) (if (byPilot) R.string.funnel_p10_compass_pilot else R.string.funnel_p10_compass_score)
          else (if (byPilot) R.string.funnel_p10_sky_pilot else R.string.funnel_p10_sky_score))
    if (sky == GoatTier.compass) {
        OutlinedButton(onClick = retake, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("funnel.retake")) {
            Text(stringResource(R.string.funnel_p10_retake))
        }
    }

    Heading(R.string.funnel_p10_spheres)
    Line(R.string.funnel_p10_dark, R.string.funnel_p10_dark_place)
    Line(R.string.funnel_p10_lit, R.string.funnel_p10_lit_board)
    Text(stringResource(R.string.funnel_p10_no), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))

    Next(done)
}

/** The sky in small: the glass's own picture of a tier, at a place and a moment that are nobody's. */
@Composable
private fun SkyPicture(sky: GoatTier, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val dens = LocalDensity.current.density
        val side = (maxWidth.value * dens).roundToInt()
        var shot by remember(sky, side) { mutableStateOf<Bitmap?>(null) }
        // drawn a frame after the page, on the main thread like every draw of the glass
        LaunchedEffect(sky, side) { withFrameNanos { }; if (side > 0) shot = GoatPreview.bitmap(sky, side, dens) }
        shot?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}

/** "Ask the Pilot": every sky, smallest first, each as a picture of what it draws. Any one ends the test with that
 *  sky. The sky test's own screen draws the same choices (GoatScreen). */
@Composable
private fun FunnelPilot(pick: (GoatTier) -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.goat_pilot), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 14.dp
                val cols = ((maxWidth + gap) / (128.dp + gap)).toInt().coerceIn(2, GoatTier.entries.size)
                val cell = (maxWidth - gap * (cols - 1)) / cols
                val dens = LocalDensity.current.density
                val side = (cell.value * dens).roundToInt()
                // drawn one a frame, so the screen comes up at once
                val shots = remember(side) { mutableStateMapOf<GoatTier, Bitmap>() }
                LaunchedEffect(side) {
                    for (t in GoatTier.entries) { withFrameNanos { }; if (side > 0) shots[t] = GoatPreview.bitmap(t, side, dens) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (row in GoatTier.entries.chunked(cols)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (t in row) {
                                val says = stringResource(GoatWords.sky(t))
                                Box(
                                    Modifier.size(cell).aspectRatio(1f).clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable(role = Role.Button) { pick(t) }
                                        .testTag("funnel.pilot.${t.name}")
                                        .semantics { contentDescription = says },
                                ) {
                                    val b = shots[t]
                                    if (b != null) Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = back, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("funnel.pilot.back")) { Text(stringResource(R.string.goat_pilot_back)) }
            Spacer(Modifier.size(1.dp))
        }
    }
}

// ---------------------------------------------------------------- the parts

@Composable
private fun Kicker(s: FunnelSheet) {
    Text(stringResource(R.string.funnel_sheet, s.position, FunnelSheet.entries.size).uppercase(),
        style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, modifier = Modifier.alpha(0.7f))
}

@Composable
internal fun Title(id: Int) {
    Text(stringResource(id), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Heading(id: Int) {
    Text(stringResource(id), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
}

@Composable
internal fun Words(vararg ids: Int) {
    for (id in ids) Text(stringResource(id), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Line(head: Int, vararg ids: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(stringResource(head).uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.alpha(0.7f))
        for (id in ids) Text(stringResource(id), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun Next(act: () -> Unit) {
    Button(onClick = act, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp).testTag("funnel.next")) {
        Text(stringResource(R.string.funnel_next), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}
