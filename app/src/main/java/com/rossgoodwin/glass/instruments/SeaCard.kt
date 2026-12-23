package com.rossgoodwin.glass.instruments

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.GlassView
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Sea
import com.rossgoodwin.glass.ui.GlassCard
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * The words the Sea's and the News tone's cards work out: a distance, an age. Kept apart from the cards so a test
 * can read them.
 */
object CardWords {
    const val KM_A_MILE = 1.609344

    /** A distance in whole kilometers, or whole miles where `metric` is false; 1 at least. */
    fun distance(c: Context, km: Double, metric: Boolean): String {
        val n = max(1, (if (metric) km else km / KM_A_MILE).roundToInt())
        return c.getString(if (metric) R.string.sea_card_km else R.string.sea_card_mi, n)
    }

    /** A length of time in its two largest units, spelled out: "35 minutes", "1 hour, 5 minutes", "2 days, 3 hours".
     *  Days only when `days` is true. Under a minute is "0 minutes"; callers have their own words for that. */
    fun span(c: Context, minutes: Long, days: Boolean = false): String {
        val m = max(0L, minutes); val r = c.resources
        val d = if (days) (m / 1440).toInt() else 0; val h = ((m - d * 1440L) / 60).toInt(); val min = (m % 60).toInt()
        val parts = ArrayList<String>()
        if (d > 0) parts.add(r.getQuantityString(R.plurals.span_days, d, d))
        if (h > 0) parts.add(r.getQuantityString(R.plurals.span_hours, h, h))
        if (min > 0 || parts.isEmpty()) parts.add(r.getQuantityString(R.plurals.span_minutes, min, min))
        return if (parts.size == 1) parts[0] else c.getString(R.string.span_join, parts[0], parts[1])
    }

    /** The Sea's card's first line, by where the Sea comes from; NOAA's with the Sea empty. */
    fun seaLine(s: SeaState): Int = when (if (s.empty) null else s.from) {
        Sea.Tier.GAUGE -> R.string.sea_card_line_gauge
        Sea.Tier.MODEL -> R.string.sea_card_line_model
        else -> R.string.sea_card_line
    }

    /** The line saying how far the place standing for the Sea lies; null with the Sea empty or no distance known. */
    fun seaFrom(c: Context, s: SeaState, metric: Boolean): String? {
        val km = s.km ?: return null
        if (s.empty) return null
        return c.getString(when (s.from) {
            Sea.Tier.GAUGE -> R.string.sea_card_from_gauge
            Sea.Tier.MODEL -> R.string.sea_card_from_model
            else -> R.string.sea_card_from
        }, distance(c, km, metric))
    }

    /** How long ago the board made the copy NOAA's forecast is read from; null for the tide alone or the Sea empty. */
    fun seaAge(c: Context, s: SeaState, now: Long): String? {
        val made = s.made ?: return null
        if (s.empty || (s.from ?: Sea.Tier.NOAA) != Sea.Tier.NOAA) return null
        val minutes = max(0L, now - made) / 60000
        return if (minutes < 1) c.getString(R.string.sea_card_age_new) else c.getString(R.string.sea_card_age, span(c, minutes, days = true))
    }
}

/** Which instrument stands under a touch on the glass's view (pixels), or null: the ring's own places. */
object InstrumentTouch {
    fun at(glass: GlassView, x: Float, y: Float): String? = Readings.GAUGES.firstOrNull { id ->
        val f = InstrumentWords.frame(glass, id) ?: return@firstOrNull false
        x >= f[0] && x <= f[2] && y >= f[1] && y <= f[3]
    }
}

/*
 * The Sea's small print: where the Sea comes from (NOAA's forecast, a tide gauge, or the open coast's model), how far
 * that place lies, how old the forecast's copy is, and why the Sea may stand empty; the full account, the accuracy and
 * the tables' credits behind a fold. Opened by touching the Sea.
 *
 * `metric`: kilometers, or miles where false. `place`: what to offer when the Sea stands empty (a way to set the
 * place), if anything.
 */
@Composable
fun SeaCard(
    state: SeaState,
    metric: Boolean,
    onTryAgain: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    now: () -> Long = System::currentTimeMillis,
    place: (@Composable () -> Unit)? = null,
) {
    val c = LocalContext.current
    var more by rememberSaveable { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    GlassCard(modifier) {
        Text(stringResource(R.string.sea_card_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(CardWords.seaLine(state)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("sea.card.line"))
        CardWords.seaFrom(c, state, metric)?.let {
            // the place's distance: the farther, the more its water may differ
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("sea.card.from"))
        }
        CardWords.seaAge(c, state, now())?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("sea.card.age"))
        }
        if (state.missing) {
            // it tries again on its own, and here by hand
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.sea_card_missing), style = MaterialTheme.typography.bodyMedium, color = quiet)
            TextButton(onClick = onTryAgain, modifier = Modifier.testTag("sea.card.again")) { Text(stringResource(R.string.sea_card_again)) }
        }
        if (state.empty) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.sea_card_none), style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("sea.card.none"))
            place?.invoke()
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.sea_card_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.padding(vertical = 12.dp),
        )
        if (more) {
            Column(Modifier.weight(1f, fill = false).heightIn(max = 240.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.sea_card_account), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sea_card_accuracy), style = MaterialTheme.typography.bodySmall, color = quiet)
                Text(stringResource(R.string.sea_card_accuracy_tide), style = MaterialTheme.typography.bodySmall, color = quiet)
                // the tables' authors and terms (assets/tide/SOURCES.txt has the credit whole)
                Text(stringResource(R.string.sea_card_sources), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.sea_card_done)) }
        }
    }
}
