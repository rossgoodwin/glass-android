package com.rossgoodwin.glass.fares

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.fares.Fares
import com.rossgoodwin.glass.core.fares.Pass
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency

/*
 * The fare screen, after Glass for iOS: timed glass and untimed, the prices Play's in the user's own currency with a
 * per-day figure under each, Restore Purchases, and the asterisk with its small print and a way to the declaration,
 * so a user with no pass can still see and delete everything Glass keeps.
 *
 * It shows the "ended" words when a pass ran out (store.gate), and then sits over whatever is behind it (the glass,
 * dimmed by the caller); otherwise it paints the ground itself. `onBoarded` is called once a pass is held.
 * `inSheet`: opened from settings, to buy a pass on top of one running. `onDeclaration`: opens the declaration; the
 * button shows only when given.
 */
@Composable
fun FareScreen(
    store: Store,
    onBoarded: () -> Unit,
    modifier: Modifier = Modifier,
    inSheet: Boolean = false,
    onDeclaration: (() -> Unit)? = null,
) {
    val gate = store.gate
    val ended = gate == FareGate.Ended
    if (!inSheet) LaunchedEffect(gate.boarded) { if (gate.boarded) onBoarded() }
    val activity = LocalContext.current.activity()

    BoxWithConstraints(
        modifier.fillMaxSize().then(if (!ended && !inSheet) Modifier.background(MaterialTheme.colorScheme.background) else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        // wide (a tablet, a foldable open): timed glass on the left, untimed on the right; otherwise one column
        val split = maxWidth >= 720.dp
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding()
                    .padding(horizontal = 28.dp, vertical = 32.dp)
                    .then(if (split) Modifier.fillMaxWidth() else Modifier.widthIn(max = 560.dp).fillMaxWidth()),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (!inSheet) {
                    Text(
                        stringResource(if (ended) R.string.fares_ended_title else R.string.fares_title),
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                Text(stringResource(if (ended) R.string.fares_ended else R.string.fares_lede), style = MaterialTheme.typography.titleMedium)
                if (split) {
                    Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                        Group(store, activity, timed = true, Modifier.weight(1f))
                        Group(store, activity, timed = false, Modifier.weight(1f))
                    }
                } else {
                    Group(store, activity, timed = true)
                    Group(store, activity, timed = false)
                }
                if (store.pricesMissing) {
                    // Play's prices didn't come (no Play Store, no connection, products not set up): say so, and ask again
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.fares_noPrices), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        OutlinedButton(onClick = { store.reload() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fares_retry)) }
                    }
                }
                store.note?.let { note ->
                    Text(stringResource(note.words), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                OutlinedButton(onClick = { store.restore() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fares_restore)) }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.fares_asterisk), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.fares_asterisk_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
                    if (onDeclaration != null) OutlinedButton(onClick = onDeclaration) { Text(stringResource(R.string.fares_declaration)) }
                }
            }
        }
    }
}

@Composable
private fun Group(store: Store, activity: Activity?, timed: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (timed) R.string.fares_timed else R.string.fares_untimed),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        for (pass in if (timed) Fares.timed else Fares.untimed) PassButton(store, activity, pass)
        Text(stringResource(if (timed) R.string.fares_timed_note else R.string.fares_untimed_note),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
    }
}

/** One pass: its name, Play's price for it, and what that comes to a day. A press brings Play's own sheet. */
@Composable
private fun PassButton(store: Store, activity: Activity?, pass: Pass) {
    val offer = store.offers[pass]
    val enabled = offer != null && store.buying == null
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(pass.words), style = MaterialTheme.typography.titleMedium)
                // the line's room is held while the price loads, so nothing moves when it lands
                Text(offer?.let { perDay(it) } ?: " ", style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
            }
            Spacer(Modifier.width(12.dp))
            if (store.buying == pass) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            else Text(offer?.price ?: " ", style = MaterialTheme.typography.titleMedium)
        }
    }
    val click = { store.buy(activity, pass) }
    if (pass.timed) FilledTonalButton(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth()) { content() }
    else Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth()) { content() }
}

/** "$0.37 a day", in the currency Play priced the pass in; forever has no days and says so in words. */
@Composable
private fun perDay(offer: Offer): String {
    val d = Fares.perDay(offer.pass, BigDecimal(offer.micros).movePointLeft(6)) ?: return stringResource(R.string.fares_forever_perDay)
    return stringResource(R.string.fares_perDay, money(d, offer.currency))
}

internal fun money(amount: BigDecimal, currency: String): String {
    val f = NumberFormat.getCurrencyInstance()
    try { f.currency = Currency.getInstance(currency) } catch (e: Exception) { return amount.toPlainString() }
    return f.format(amount)
}

private val Pass.words: Int get() = when (this) {
    Pass.HOURS -> R.string.fares_pass_hours6
    Pass.DAY -> R.string.fares_pass_day
    Pass.WEEK -> R.string.fares_pass_week
    Pass.MONTH -> R.string.fares_pass_month
    Pass.YEAR -> R.string.fares_pass_year
    Pass.FOREVER -> R.string.fares_pass_forever
}

internal val Store.Note.words: Int get() = when (this) {
    Store.Note.PENDING -> R.string.fares_pending
    Store.Note.FAILED -> R.string.fares_failed
    Store.Note.RESTORE_NONE -> R.string.fares_restore_none
    Store.Note.HELD -> R.string.fares_held
}

private fun Context.activity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}
