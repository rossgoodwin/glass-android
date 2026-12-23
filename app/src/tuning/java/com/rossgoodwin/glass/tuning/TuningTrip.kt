package com.rossgoodwin.glass.tuning

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.transit.Body
import com.rossgoodwin.glass.core.transit.Ephemeris
import com.rossgoodwin.glass.core.transit.Flight
import com.rossgoodwin.glass.core.transit.Leg
import com.rossgoodwin.glass.core.transit.Plan
import com.rossgoodwin.glass.transit.TransitBook
import com.rossgoodwin.glass.transit.TransitDeck
import com.rossgoodwin.glass.transit.TransitGate

/*
 * Trip in the tuning panel: a way in besides its door. Each row closes the panel and puts the view ahead up over
 * everything. "Carry on" flies the flight kept on to now, as if Glass had stayed open; the others start the craft
 * again over the Earth with a plan filed. Debug and Beta only, like the rest of the panel.
 */
object TuningTripPlans {
    val plans: List<Pair<Int, List<Leg>>> = listOf(
        R.string.tuning_trip_hold to emptyList(),
        R.string.tuning_trip_moon to listOf(Leg.To(Body.moon, 5_000.0)),
        R.string.tuning_trip_mars to listOf(Leg.To(Body.mars, 10_000.0)),
        R.string.tuning_trip_ceres to listOfNotNull(Body.named("ceres")).map { Leg.To(it, 1_000.0) },
        R.string.tuning_trip_jupiter to listOf(Leg.Past(Body.jupiter, 100_000.0), Leg.To(Body.neptune, 10_000.0)),
        R.string.tuning_trip_titan to listOfNotNull(Body.named("titan")).map { Leg.To(it, 5_000.0) },
    )

    /** A new craft over the Earth with these legs filed, kept in place of the flight kept. */
    fun start(prefs: android.content.SharedPreferences, legs: List<Leg>, now: Double = System.currentTimeMillis() / 1000.0): Flight {
        val f = Flight.over(Body.earth, TransitDeck.HOME, now, Ephemeris.shared)
        if (legs.isNotEmpty()) f.file(Plan(legs))
        TransitBook.keep(prefs, f)
        return f
    }
}

/** Trip's section of the panel. `onClose` closes the panel; the view ahead goes up over the glass. */
@Composable
fun TuningTrip(onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Book.of(context).prefs }
    Column {
        Text(stringResource(R.string.tuning_trip), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() })
        if (TransitBook.flight(prefs) != null) TextButton(onClick = { onClose(); TransitGate.shut(); TransitGate.open(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.tuning_trip_carry))
        }
        for ((name, legs) in TuningTripPlans.plans) TextButton(onClick = {
            onClose(); TransitGate.shut()
            TuningTripPlans.start(prefs, legs)
            TransitGate.open(context)
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(name)) }
        Text(stringResource(R.string.tuning_trip_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
