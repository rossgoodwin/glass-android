package com.rossgoodwin.glass.senses

import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Vibrator
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.senses.Senses

/*
 * What this device reports (core's Senses holds the rule): read once a run from the sensor manager, the vibrator and
 * the notification manager, never from the device's name or model. It only asks which sensors exist: it registers no
 * listener and reads no value. Kept nowhere.
 *
 *   SensesBook.report(context)      the report, read once and held for the run
 *   SensesBook.gyroscope(context)   Android's own extra: whether a gyroscope reports (the jolt and the spin's rate)
 *   SensesBook.standIn              a report to stand in for the device's (Debug builds and tests)
 *   CompassNote()                   Settings' line where no compass reports; draws nothing on any other device
 */
object SensesBook {
    /** A report standing in for the device's own, or null. An emulator reports everything, so a device with less is
     *  looked at this way (core's Senses.named gives the reports by name). It changes what Settings says and which
     *  rule the callers follow; it can't make a sensor report. */
    @Volatile var standIn: Senses.Report? = null

    @Volatile private var held: Senses.Report? = null

    /** What the device reports, read once a run. */
    fun report(c: Context): Senses.Report = standIn ?: held ?: read(c).also { held = it }

    /** The device's own answers, read afresh. */
    fun read(c: Context): Senses.Report {
        val app = c.applicationContext
        val sm = app.getSystemService(SensorManager::class.java)
        fun has(type: Int): Boolean = sm?.getDefaultSensor(type) != null
        val rotation = has(Sensor.TYPE_ROTATION_VECTOR)
        return Senses.Report(
            // the fused attitude, with a compass in it or without
            motion = rotation || has(Sensor.TYPE_GAME_ROTATION_VECTOR),
            // a heading needs the magnetometer and the fusion that turns with it
            compass = rotation && has(Sensor.TYPE_MAGNETIC_FIELD),
            barometer = has(Sensor.TYPE_PRESSURE),
            // the boarding pass is an ongoing notification: any device with a notification shade can show it
            live = app.getSystemService(NotificationManager::class.java) != null,
            haptics = vibrates(app),
        )
    }

    /** Whether a gyroscope reports. */
    fun gyroscope(c: Context): Boolean = c.applicationContext.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

    @Suppress("DEPRECATION")
    private fun vibrates(c: Context): Boolean = try { c.getSystemService(Vibrator::class.java)?.hasVibrator() == true } catch (e: RuntimeException) { false }

    /** For a Debug build's launch flag (`--es senses.as phone|bare|none|nocompass`): the named report stands in. Any
     *  other name, or a build that isn't Debug, leaves the device's own report standing. */
    fun standIn(name: String?, debug: Boolean) { if (debug) Senses.named(name)?.let { standIn = it } }
}

/** Settings' line for a device that tells which way up it is but not which way it faces: why north stays at the top.
 *  Draws nothing where a compass reports, or where nothing reports at all. */
@Composable
fun CompassNote(modifier: Modifier = Modifier) {
    if (!Senses.tellsNoCompass(SensesBook.report(LocalContext.current))) return
    Text(stringResource(R.string.settings_compass_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).testTag("settings.compass.none"))
}
