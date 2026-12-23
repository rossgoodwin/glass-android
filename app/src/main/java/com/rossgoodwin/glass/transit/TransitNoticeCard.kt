package com.rossgoodwin.glass.transit

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The card before Android's notification prompt for Trip: exactly what will be sent and when, that it is worked out
 * on the phone and nothing leaves it, and that Trip tells everything on opening either way. Its one button, Continue,
 * brings Android's prompt, where a no is said. It stands over the view ahead once the plan has closed, and the hand's
 * stick rests while it is up.
 */
@Composable
fun TransitNoticeCard(prompts: Boolean, onContinue: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier.testTag("transit.notices.card")) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.transit_notices_card_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Box(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.transit_notices_card_line), style = MaterialTheme.typography.bodyMedium)
            }
            if (prompts) Text(stringResource(R.string.transit_notices_card_next), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
            Row {
                Spacer(Modifier.weight(1f))
                Button(onClick = onContinue, modifier = Modifier.testTag("transit.notices.card.ask")) { Text(stringResource(R.string.transit_notices_card_ask)) }
            }
        }
    }
}

/** The card's place over the view ahead, where the recorder's card stands. */
@Composable
fun TransitNoticeLayer(deck: TransitDeck, modifier: Modifier = Modifier, notices: TransitNotices = TransitNotices.of(LocalContext.current)) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notices.answered() }
    val up = notices.card && !deck.over
    LaunchedEffect(Unit) { notices.opened() }
    // the stick rests while the card is read
    DisposableEffect(up) { deck.cover("notices", up); onDispose { deck.cover("notices", false) } }
    if (up) TransitNoticeCard(notices.prompts,
        onContinue = { if (notices.prompts) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notices.answered() },
        modifier = modifier)
}

/** The plan's quiet line when Android holds notifications off for Glass, with the way to its settings. */
@Composable
fun TransitNoticesDenied(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.transit_notices_denied), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { openNoticeSettings(context) }, modifier = Modifier.testTag("transit.notices.settings")) {
            Text(stringResource(R.string.transit_notices_settings))
        }
    }
}

/** Android's own page of Glass's notification settings. */
fun openNoticeSettings(c: Context) {
    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
    if (c !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { c.startActivity(i) } catch (e: RuntimeException) { /* no such page on this phone */ }
}
