package com.rossgoodwin.glass.senses

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import com.rossgoodwin.glass.core.senses.Senses
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor

/* What the device reports (SensesBook), on a made-up phone whose sensors are added one at a time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SensesBookTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private fun add(vararg types: Int) {
        val sm = shadowOf(c.getSystemService(SensorManager::class.java))
        for (t in types) sm.addSensor(ShadowSensor.newInstance(t))
    }

    @After fun clear() { SensesBook.standIn = null }

    @Test fun aDeviceWithNoSensorsReportsNoneOfThem() {
        val r = SensesBook.read(c)
        assertFalse(r.motion); assertFalse(r.compass); assertFalse(r.barometer)
        assertFalse(SensesBook.gyroscope(c))
        assertEquals(Senses.Heading.northUp, Senses.heading(r))
        assertFalse("nothing is said where nothing tells which way up", Senses.tellsNoCompass(r))
    }

    @Test fun eachSensorIsReportedByWhatIsThere() {
        add(Sensor.TYPE_GAME_ROTATION_VECTOR)
        var r = SensesBook.read(c)
        assertTrue("it leans", r.motion); assertFalse("and can't tell which way it faces", r.compass)
        assertEquals(Senses.Frame.arbitrary, Senses.frame(r))
        assertTrue(Senses.tellsNoCompass(r))

        add(Sensor.TYPE_MAGNETIC_FIELD)
        assertFalse("a field alone, with no fusion that turns with it, is no compass", SensesBook.read(c).compass)

        add(Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_PRESSURE, Sensor.TYPE_GYROSCOPE)
        r = SensesBook.read(c)
        assertTrue(r.motion); assertTrue(r.compass); assertTrue(r.barometer); assertTrue(r.live)
        assertTrue(SensesBook.gyroscope(c))
        assertEquals(Senses.Heading.turns, Senses.heading(r))
        assertFalse(Senses.tellsNoCompass(r))
    }

    @Test fun aNamedReportStandsInForADebugBuildOnly() {
        SensesBook.standIn("nocompass", debug = false)
        assertEquals(null, SensesBook.standIn)
        SensesBook.standIn("tablet", debug = true)
        assertEquals("a name nobody knows leaves the device's own report", null, SensesBook.standIn)
        SensesBook.standIn("nocompass", debug = true)
        assertEquals(Senses.named("nocompass"), SensesBook.report(c))
        assertTrue(Senses.tellsNoCompass(SensesBook.report(c)))
    }
}
