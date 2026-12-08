package com.rossgoodwin.glass.risk

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rossgoodwin.glass.R

/*
 * The risk screen: the first thing the app shows, before anything else, the fares included. Grave on purpose: no
 * jokes, large type that follows the phone's font size, in the glass's colors, Darkly or Brightly. Call it inside
 * GlassTheme.
 *
 *   RiskGate    keeps everything behind the screen until the current wording is accepted
 *   RiskScreen  the screen with its button; the button keeps the record (RiskBook), then calls onAccept
 *   RiskAgain   the same words to read again from settings, with Done in place of the button; keeps nothing
 */

/**
 * Keeps the whole app, the fares included, behind the risk screen until the current wording is accepted. The
 * declaration's delete brings the screen back only on the next open (the next time the app comes to the front), so
 * nothing jumps under an open sheet.
 */
@Composable
fun RiskGate(content: @Composable () -> Unit) {
    val book = RiskBook.of(LocalContext.current)
    var show by remember { mutableStateOf(book.mustShow()) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { show = book.mustShow() }
    if (show) RiskScreen(onAccept = { show = false }) else content()
}

/** The risk screen. Its button keeps the version accepted and the day under Book.RISK, then calls `onAccept`. */
@Composable
fun RiskScreen(onAccept: () -> Unit) {
    val book = RiskBook.of(LocalContext.current)
    RiskWords {
        Button(
            onClick = { book.accept(); onAccept() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("risk.accept"),
        ) { Text(stringResource(R.string.risk_accept), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
    }
}

/** The risk screen to read again, from settings: the same words, nothing kept. Back and Done both call `onClose`. */
@Composable
fun RiskAgain(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    RiskWords {
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("risk.done")) {
            Text(stringResource(R.string.settings_done), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun RiskWords(button: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).widthIn(max = 560.dp).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                // one passage for TalkBack: the three lines read together, in order, before the button
                Column(Modifier.semantics(mergeDescendants = true) {}.testTag("risk.passage"), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    Text(stringResource(R.string.risk_title), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.risk_body), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.risk_own), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.padding(top = 12.dp)) { button() }
            }
        }
    }
}
