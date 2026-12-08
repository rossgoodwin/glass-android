package com.rossgoodwin.glass.fares

import android.content.Intent
import com.rossgoodwin.glass.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** The debug launch's pass (`--ei fare.minutes 5`): read in a debug build, absent in any other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DebugFareTest {
    private val asked = Intent().putExtra(Store.DEBUG_MINUTES, 5)

    @Test fun readInADebugBuild() {
        assertEquals(5, Store.debugMinutes(asked, debug = true))
        assertEquals(7, Store.debugMinutes(Intent().putExtra(Store.DEBUG_MINUTES, "7"), debug = true))
        assertNull(Store.debugMinutes(Intent(), debug = true))
        assertNull(Store.debugMinutes(Intent().putExtra(Store.DEBUG_MINUTES, -3), debug = true))
        assertNull(Store.debugMinutes(null, debug = true))
    }

    @Test fun absentWhenTheBuildIsNotDebug() {
        assertNull(Store.debugMinutes(asked, debug = false))
        // and the default is the build's own flag, nothing else
        assertEquals(BuildConfig.DEBUG, Store.debugMinutes(asked) != null)
    }

    @Test fun thePerDayFigureIsInPlaysCurrency() {
        val s = money(BigDecimal("0.37"), "EUR")
        assert(s.contains("0.37") || s.contains("0,37")) { s }
        assert(s.contains("€") || s.contains("EUR")) { s }
    }
}
