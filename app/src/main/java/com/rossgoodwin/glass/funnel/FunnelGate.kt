package com.rossgoodwin.glass.funnel

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.funnel.CompassWhy
import com.rossgoodwin.glass.core.funnel.Funnel
import com.rossgoodwin.glass.core.funnel.FunnelRecord
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.settings.SettingsRow

/*
 * The funnel's two gates in the first open (core's Funnel.step holds the order): the general introduction between the
 * risk screen and the fares, and the funnel itself between the fares and the apple's introduction, where the sky test
 * alone stood before. And its two places in Settings: the way back in for a user who skipped, and the screen it opens.
 *
 *   FunnelIntroGate   keeps its content behind the general introduction until it has been read
 *   FunnelGate        keeps its content behind the funnel until it is finished or skipped, then tells the sky
 *   FunnelSettings    the settings sheet's rows: "Finish the paperwork", or why a sky holds only the compass
 *   FunnelResume      the funnel at the place left, over the glass, with Close
 *
 * Nothing of the glass should start until the funnel is finished or skipped: FunnelGate composes its content only
 * then, and its `onSky` is the caller's word to start the glass at that sky.
 *
 * Both gates read the phone's records when they first show and each time the app comes to the front, never in
 * between: the declaration's delete brings a page back on the next open, so nothing jumps under the open sheet.
 */

/** The general introduction, after the risk screen and before anything is for sale. */
@Composable
fun FunnelIntroGate(content: @Composable () -> Unit) {
    val book = Book.of(LocalContext.current)
    var f by remember { mutableStateOf(FunnelBook.settled(book)) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { f = FunnelBook.settled(book) }
    if (f.intro) content()
    else FunnelIntro(onContinue = { val next = Funnel.readIntro(FunnelBook.settled(book)); FunnelBook.keep(book, next); f = next })
}

/**
 * The funnel, until it is finished or skipped; then the content.
 *
 * @param weather what the caller adds at the foot of the Weather sheet (FunnelFlow), or nothing.
 * @param onSky the sky the glass stands at, told when the gate first shows, at the funnel's end or skip, and
 *   whenever a later open finds it changed: a tier past the funnel, null while the funnel shows. The caller starts
 *   the glass on a tier and holds it back on null.
 */
@Composable
fun FunnelGate(onSky: (GoatTier?) -> Unit, weather: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable () -> Unit) {
    val book = Book.of(LocalContext.current)
    var f by remember { mutableStateOf(FunnelBook.settled(book)) }
    // past the funnel: finished or skipped, and then the sky's record always holds a sky
    var sky by remember { mutableStateOf(FunnelBook.sky(book)) }
    fun read() { f = FunnelBook.settled(book); sky = FunnelBook.sky(book) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { read() }
    LaunchedEffect(sky) { onSky(sky) }

    if (sky != null) content()
    else FunnelFlow(
        record = f,
        keep = { FunnelBook.keep(book, it); f = it },
        finish = { FunnelBook.finish(book, it); onSky(it.result.sky); read() },
        skip = { FunnelBook.finish(book, it); onSky(it.result.sky); read() },
        weather = weather,
    )
}

/** The general introduction: Glass is an experimental narrative experience layered on a tool; the tool is the
 *  spheres; the narrative reveals itself over time. Words only. */
@Composable
fun FunnelIntro(onContinue: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).testTag("funnel-intro")) {
            Column(
                Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).widthIn(max = 560.dp).fillMaxWidth().padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Title(R.string.funnel_intro_title)
                Text(stringResource(R.string.funnel_intro_p1), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Words(R.string.funnel_intro_p2, R.string.funnel_intro_p3, R.string.funnel_intro_p4)
                Next(onContinue)
            }
        }
    }
}

/**
 * The funnel's rows in the settings sheet, for under the retake's row:
 *   - skipped: "Finish the paperwork", with the reason the sky holds a compass under it; `onResume` opens FunnelResume;
 *   - a compass the test (or the Pilot, asked) chose: one line saying why.
 * Anyone else sees nothing here.
 */
@Composable
fun FunnelSettings(onResume: () -> Unit, modifier: Modifier = Modifier) {
    val book = Book.of(LocalContext.current)
    val goat = GoatBook.record(book)
    val stored = FunnelBook.record(book)
    val f = Funnel.settled(stored, goat)
    if (Funnel.canResume(f)) {
        SettingsRow(stringResource(R.string.settings_funnel), onClick = onResume, modifier = modifier.testTag("settings.funnel"), note = stringResource(R.string.settings_funnel_note))
    } else if (Funnel.compassWhy(stored, goat) == CompassWhy.test) {
        Text(stringResource(R.string.settings_goat_compass), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).testTag("settings.goat.compass"))
    }
}

/** Whether Settings offers the way back in now (a skipped funnel, not finished since). */
fun funnelOffered(book: Book): Boolean = Funnel.canResume(FunnelBook.settled(book))

/**
 * The way back in from Settings, for a user who skipped: the funnel at the place left, over the glass, with Close.
 * Until Checks is read the stored record stays skipped (Funnel.leave), so the glass underneath stays as it is and
 * closing leaves the place where it got to.
 *
 * @param onClose Close, or the system's back: take this screen down.
 * @param onFinished Checks read: the new sky is kept; the caller hands it to the glass and takes this screen down.
 */
@Composable
fun FunnelResume(onClose: () -> Unit, onFinished: (GoatTier) -> Unit, modifier: Modifier = Modifier, weather: (@Composable ColumnScope.() -> Unit)? = null) {
    val book = Book.of(LocalContext.current)
    var f by remember { mutableStateOf<FunnelRecord>(Funnel.resume(FunnelBook.settled(book))) }
    FunnelFlow(
        record = f,
        keep = { FunnelBook.keep(book, Funnel.leave(it)); f = it },
        finish = { FunnelBook.finish(book, it); onFinished(it.result.sky) },
        modifier = modifier,
        close = onClose,
        weather = weather,
    )
}
