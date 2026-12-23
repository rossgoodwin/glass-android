package com.rossgoodwin.glass.goat

import com.rossgoodwin.glass.ui.TallButtonShape
import androidx.compose.ui.platform.testTag
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.goat.GoatTest
import com.rossgoodwin.glass.core.goat.GoatTier
import kotlin.math.roundToInt

/*
 * The sky test on screen: after the risk screen and before the glass, one question at a time, "Ask the Pilot" on every
 * one. Every word is a string (strings_goat.xml, the words of Glass for iOS). No tier's name shows anywhere: the
 * Pilot's choices are pictures of each sky, drawn by the glass's own Picture (GoatPreview). Options keep their fixed
 * order (no shuffle).
 *
 * It keeps the choice itself (GoatBook: the tier, who chose, the day; never an answer) and then calls onChosen with
 * the tier, so the caller only has to set the glass's Scene.tier (tier.ordinal) and move on. A sitting left half done
 * keeps nothing.
 *
 * onClose: a retake from the settings can be left part way; the first sitting can't, so it passes none. Call it inside
 * GlassTheme.
 */
@Composable
fun GoatScreen(onChosen: (tier: GoatTier) -> Unit, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    val context = LocalContext.current
    var test by remember { mutableStateOf(GoatTest()) }
    var asking by remember { mutableStateOf(false) }

    fun finish(t: GoatTest) {
        val r = t.result ?: return
        GoatBook.keep(Book.of(context), r)
        onChosen(r.sky)
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (asking) {
                PilotChoices(
                    pick = { tier -> asking = false; val t = test.askThePilot(tier); test = t; finish(t) },
                    back = { asking = false },
                )
            } else {
                val q = test.current; val at = test.at
                if (q != null && at != null) {
                    Column(
                        Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).widthIn(max = 560.dp).fillMaxWidth().padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { at.toFloat() / test.questions.size },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Text(stringResource(GoatWords.question(q)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { heading() })
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (i in 0 until q.options) {
                                // an answer reads flush left, wrapped or not
                                FilledTonalButton(onClick = { val t = test.answer(i); test = t; finish(t) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = TallButtonShape) {
                                    Text(stringResource(GoatWords.option(q, i)), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                                }
                            }
                        }
                        Button(onClick = { asking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp)) {
                            Text(stringResource(R.string.goat_ask), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (onClose != null && !asking) {
                TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.goat_retake_close))
                }
            }
        }
    }
}

/** "Ask the Pilot": every sky, smallest first, each as a picture of what it draws. Any one ends the test with that sky.
 *  The funnel's questions draw the same choices. `tag`: a name for tests on each choice ("<tag>.<sky>") and on Back. */
@Composable
internal fun PilotChoices(pick: (GoatTier) -> Unit, back: () -> Unit, tag: String? = null) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.goat_pilot), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 14.dp
                val cols = ((maxWidth + gap) / (128.dp + gap)).toInt().coerceIn(2, GoatTier.entries.size)
                val cell = (maxWidth - gap * (cols - 1)) / cols
                val dens = LocalDensity.current.density
                val side = (cell.value * dens).roundToInt()
                // drawn one a frame, on the main thread like every draw of the glass, so the screen comes up at once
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
                                        .then(if (tag != null) Modifier.testTag("$tag.${t.name}") else Modifier)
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
            OutlinedButton(onClick = back, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (tag != null) Modifier.testTag("$tag.back") else Modifier)) { Text(stringResource(R.string.goat_pilot_back)) }
            Spacer(Modifier.size(1.dp))
        }
    }
}
