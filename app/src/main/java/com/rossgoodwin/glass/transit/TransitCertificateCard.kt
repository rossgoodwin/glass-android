package com.rossgoodwin.glass.transit

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.transit.Certificate
import com.rossgoodwin.glass.core.transit.CertificateFact
import com.rossgoodwin.glass.core.transit.Trip
import com.rossgoodwin.glass.core.transit.completed
import com.rossgoodwin.glass.core.transit.facts
import com.rossgoodwin.glass.core.transit.trip
import com.rossgoodwin.glass.draw.PictCanvas
import com.rossgoodwin.glass.draw.PictFaces
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The certificate at the view ahead: the card that comes up when a filed plan's last hold is reached, and the quiet
 * control that brings it back.
 *
 * When it comes up: at the arrival that ends the plan, as it happens; or as Trip opens, when the craft got there
 * while nobody was looking (core's Certificate.completed, the flight kept against the flight flown on to now). Every
 * stop on a plan is told by its line; only the last has a certificate (Flight.trip).
 *
 * Nothing new is kept for it. The trip is worked out again from the flight kept each time it is needed, so the
 * control stands for as long as the craft holds where its plan ended, and goes when a new plan is filed, the craft
 * is flown off by hand, or the flight ends. The file and the small picture of the page are made in memory, off the
 * main thread, and let go with the screen.
 */

/** What is made for one trip: the file to hand over and the page to look at. */
class TransitCertificateMade(val serial: Long, val pdf: ByteArray?, val name: String, val page: Bitmap?)

/** The certificate's control and card. `button` places the control, `card` the card. */
@Composable
fun TransitCertificateLayer(deck: TransitDeck, rune: Rune?, ends: RuneEnds, button: Modifier, card: Modifier,
                            notices: TransitNotices = TransitNotices.of(LocalContext.current)) {
    val context = LocalContext.current
    var up by remember { mutableStateOf(false) }
    var made by remember { mutableStateOf<TransitCertificateMade?>(null) }
    // the trip within reach: none while the flight is over or the hand has the craft. Read with the arrival and the
    // catching up, so it is looked at again when either changes
    val arrived = deck.arrived; val catching = deck.catching
    val trip: Trip? = if (deck.over || deck.hand || catching) null else deck.flight.trip
    val serial = trip?.serial

    // found on opening: the craft reached its plan's end while nobody was looking. The flight goes into the book as
    // it stands, so the card comes up for this trip once
    LaunchedEffect(catching) {
        if (!catching && Certificate.completed(TransitBook.flight(Book.of(context).prefs), deck.flight) != null) {
            deck.keep()
            if (!deck.hand && !deck.over) up = true
        }
    }
    // as it happens: the hold just taken up ended the plan
    LaunchedEffect(arrived) { if (arrived != null && deck.flight.trip != null && !deck.hand && !deck.over) up = true }
    LaunchedEffect(serial) {
        if (serial == null) { up = false; made = null; return@LaunchedEffect }
        if (made?.serial == serial) return@LaunchedEffect
        val t = trip ?: return@LaunchedEffect
        val app = context.applicationContext
        TransitWork.run({
            val page = TransitCertificatePdf.page(app, t, rune, ends)
            val faces = PictFaces.of(app)
            TransitCertificateMade(t.serial, TransitCertificatePdf.data(page, faces), TransitCertificatePdf.name(app, t),
                try { PictCanvas.bitmap(page, 1.5, faces) } catch (e: RuntimeException) { null })
        }) { m -> made = m; TransitFlags.wrote(app, m.pdf) }
    }

    if (trip != null && !up) {
        val label = stringResource(R.string.transit_certificate_open_label)
        TransitChip(stringResource(R.string.transit_certificate_open), onClick = { up = true },
            modifier = button.testTag("transit.certificate.open").semantics { contentDescription = label })
    }
    // one card at a time: while the card before Android's prompt is up, this one waits under it
    if (trip != null && up && !notices.card) {
        val m = made?.takeIf { it.serial == trip.serial }
        TransitCertificateCard(
            facts = remember(trip.serial) { Certificate.facts(trip, deck.sky, TransitWords.certificate(context)) },
            page = m?.page,
            onShare = m?.pdf?.let { pdf -> { TransitCertificatePdf.share(context, pdf, m.name) } },
            onClose = { up = false }, modifier = card)
    }
}

/** The certificate's card: the trip's figures beside the page, and the two ways on. `onShare` is null until the file
 *  is made: the same words, waiting. */
@Composable
fun TransitCertificateCard(facts: List<CertificateFact>, page: Bitmap?, onShare: (() -> Unit)?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier.testTag("transit.certificate")) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(stringResource(R.string.transit_certificate_kicker), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.transit_certificate_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val says = stringResource(R.string.transit_certificate_page)
                    // the page, small, on its own paper. Until it is made, the paper alone
                    Box(Modifier.width(112.dp).aspectRatio((Certificate.width / Certificate.height).toFloat()).clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFFFBFBF8)).testTag("transit.certificate.page").clearAndSetSemantics { contentDescription = says }) {
                        if (page != null) Image(page.asImageBitmap(), contentDescription = null, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxWidth())
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (f in facts) Column(Modifier.semantics(mergeDescendants = true) {}) {
                            Text(f.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(f.value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                        }
                    }
                }
                Text(stringResource(R.string.transit_certificate_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onClose, modifier = Modifier.testTag("transit.certificate.close")) { Text(stringResource(R.string.transit_certificate_close)) }
                Button(onClick = { onShare?.invoke() }, enabled = onShare != null, modifier = Modifier.testTag("transit.certificate.share")) {
                    Text(stringResource(R.string.transit_certificate_share))
                }
            }
        }
    }
}
