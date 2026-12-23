package com.rossgoodwin.glass.fares

import com.rossgoodwin.glass.ui.TallButtonShape
import com.rossgoodwin.glass.core.tuning.Tuning
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
 * so a user with no pass can still see and delete everything Glass keeps. "Have a code?" opens Google Play's own
 * promo-code screen for a Forever code, and under it a reviewer from Google Play types the review code (ReviewCode).
 *
 * It shows the "ended" words when a pass ran out (store.gate), and then sits over whatever is behind it (the glass,
 * dimmed by the caller); otherwise it paints the ground itself. `onBoarded` is called once a pass is held.
 * `inSheet`: opened from settings, to buy a pass on top of one running. `onDeclaration`: opens the declaration; the
 * button shows only when given. `onClose`: in the sheet, what its Done does.
 */
@Composable
fun FareScreen(
    store: Store,
    onBoarded: () -> Unit,
    modifier: Modifier = Modifier,
    inSheet: Boolean = false,
    onDeclaration: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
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
        val split = maxWidth >= 720.dp && Tuning.now["fares.split"] >= 0.5
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding()
                    .padding(horizontal = 28.dp, vertical = 32.dp)
                    .then(if (split) Modifier.widthIn(max = 960.dp).fillMaxWidth() else Modifier.widthIn(max = 560.dp).fillMaxWidth()),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (!inSheet) {
                    Text(
                        stringResource(if (ended) R.string.fares_ended_title else R.string.fares_title),
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                } else {
                    // from settings: its name, and a way out that can be seen (Back leaves too)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.fares_title),
                            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        if (onClose != null) TextButton(onClick = onClose, modifier = Modifier.testTag("fares.done")) { Text(stringResource(R.string.settings_done)) }
                    }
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
                Code(store)
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.fares_asterisk), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.fares_asterisk_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
                    if (onDeclaration != null) OutlinedButton(onClick = onDeclaration) { Text(stringResource(R.string.fares_declaration)) }
                }
            }
        }
    }
}

/**
 * A code for Forever: folded away under one line until asked for, then Google Play's own screen takes the code. The
 * codes are Play's promo codes for `glass.forever`, made in the Play Console, so a code redeemed is a Forever purchase
 * like any other: Play hands it over when the app comes back to the front (Store.resume reads the purchases again),
 * and Restore Purchases brings it back. No promo code passes through the app.
 *
 * Under it, the field for Google Play's reviewers: their code is the app's own, checked on the device (Store.review).
 */
@Composable
private fun Code(store: Store) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val state = stringResource(if (open) R.string.fares_code_open else R.string.fares_code_closed)
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(vertical = 8.dp)
                .semantics { stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.fares_code), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (open) "▴" else "▾", modifier = Modifier.clearAndSetSemantics { })
        }
        if (open) {
            Text(stringResource(R.string.fares_code_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
            OutlinedButton(onClick = { Redeem.open(context) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fares_code_redeem)) }
            Review(store)
        }
    }
}

/** The reviewers' field: the right code opens Glass on this device; any other says so. */
@Composable
private fun Review(store: Store) {
    // held in memory only: a code half typed is never written with the screen's saved state
    var typed by remember { mutableStateOf("") }
    var missed by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun enter() {
        if (typed.isBlank()) return
        focus.clearFocus()
        if (store.review(typed)) { typed = ""; missed = false } else missed = true
    }
    if (store.reviewer) {
        Text(stringResource(R.string.fares_review_open), style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("fares.review.open").semantics { liveRegion = LiveRegionMode.Polite })
        return
    }
    Text(stringResource(R.string.fares_review_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp).alpha(0.8f))
    OutlinedTextField(
        value = typed, onValueChange = { typed = it; missed = false },
        label = { Text(stringResource(R.string.fares_review_field)) },
        singleLine = true, isError = missed,
        supportingText = if (missed) { { Text(stringResource(R.string.fares_review_missed),
            modifier = Modifier.testTag("fares.review.missed").semantics { liveRegion = LiveRegionMode.Polite }) } } else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { enter() }),
        modifier = Modifier.fillMaxWidth().testTag("fares.review.field"),
    )
    OutlinedButton(onClick = { enter() }, enabled = typed.isNotBlank(), modifier = Modifier.fillMaxWidth().testTag("fares.review.enter")) {
        Text(stringResource(R.string.fares_review_enter))
    }
}

/**
 * Google Play's own promo-code screen, in the Play Store app (or the browser, on a phone without it), with no code in
 * the address. Glass asks nothing of that address itself; it hands the phone the address and the Play Store opens.
 * The code is typed there, never here. The address is on the declaration's list of addresses handed on (core's
 * Declaration.opens), and the app's DeclarationTest holds that nothing here asks it anything.
 */
object Redeem {
    const val ADDRESS = "https://play.google.com/redeem"
    val address: Uri get() = Uri.parse(ADDRESS)
    fun intent(): Intent = Intent(Intent.ACTION_VIEW, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    /** False if nothing on the phone can open it. */
    fun open(c: Context): Boolean = try { c.startActivity(intent()); true } catch (e: Exception) { false }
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
                if (Tuning.now["fares.perDay"] >= 0.5) Text(offer?.let { perDay(it) } ?: " ", style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
            }
            Spacer(Modifier.width(12.dp))
            if (store.buying == pass) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            else Text(offer?.price ?: " ", style = MaterialTheme.typography.titleMedium)
        }
    }
    val click = { store.buy(activity, pass) }
    // two lines of words: a rounded rectangle, not Material's capsule
    if (pass.timed) FilledTonalButton(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = TallButtonShape) { content() }
    else Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = TallButtonShape) { content() }
}

/** "$0.37 a day", in the currency Play priced the pass in; forever has no days and says so in words. */
@Composable
private fun perDay(offer: Offer): String {
    val d = Fares.perDay(offer.pass, BigDecimal(offer.micros).movePointLeft(6)) ?: return stringResource(R.string.fares_forever_perDay)
    // six hours and a day are hours of use, so their figure is for a day of use, not a day on the calendar
    if (offer.pass.metered) return stringResource(R.string.fares_perDay_use, money(d, offer.currency))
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
