package com.rossgoodwin.glass.core.units

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The units' rule: the user's choice, else the phone's temperature setting, else its region. Ported from Glass for
 *  iOS (UnitsTests); the ring's own figures are held by the app's tests, where the ring is. */
class UnitsTest {
    @Test fun anAmericanPhoneReadsFahrenheitUntouched() {
        assertEquals(TempUnit.f, Units.now(null, RegionFacts("fahrenheit", "US", "ussystem")))
        assertEquals(TempUnit.f, Units.phone(RegionFacts(region = "US")), "the region alone")
        assertEquals(TempUnit.f, Units.phone(RegionFacts(system = "ussystem")), "the measurement system alone")
        for (r in listOf("PR", "GU", "BS", "BZ", "KY", "PW", "LR")) assertEquals(TempUnit.f, Units.phone(RegionFacts(region = r)), r)
    }

    @Test fun everyOtherPhoneReadsCelsius() {
        for (r in listOf("GB", "CA", "FR", "JP", "AU", "MX", "MM")) assertEquals(TempUnit.c, Units.phone(RegionFacts(region = r, system = "metric")), r)
        assertEquals(TempUnit.c, Units.phone(RegionFacts(region = "GB", system = "uksystem")), "miles, and still Celsius")
        assertEquals(TempUnit.c, Units.phone(RegionFacts()), "nothing known: the page's own start")
    }

    @Test fun thePhonesTemperatureSettingWinsOverTheRegion() {
        assertEquals(TempUnit.c, Units.phone(RegionFacts("celsius", "US", "ussystem")), "an American who set Celsius")
        assertEquals(TempUnit.f, Units.phone(RegionFacts("Fahrenheit", "GB", "uksystem")))
        assertEquals(TempUnit.f, Units.phone(RegionFacts("kelvin", "US")), "anything else counts as missing")
    }

    @Test fun theUsersChoiceWinsOverThePhone() {
        val us = RegionFacts("fahrenheit", "US", "ussystem")
        assertEquals(TempUnit.c, Units.now(TempUnit.c, us))
        assertEquals(TempUnit.f, Units.now(TempUnit.f, RegionFacts(region = "FR")))
        assertEquals(TempUnit.c, Units.now(null, RegionFacts(region = "FR")))
    }

    @Test fun theStoredValueReadsBack() {
        assertEquals(TempUnit.f, TempUnit.read("f")); assertEquals(TempUnit.c, TempUnit.read("C"))
        assertNull(TempUnit.read("k")); assertNull(TempUnit.read(null))
        assertEquals("f", TempUnit.f.units)
        assertEquals(212.0, TempUnit.f.fromCelsius(100.0)); assertEquals(8.5, TempUnit.c.fromCelsius(8.5))
        assertEquals("settings.units.c", TempUnit.c.nameKey)
    }

    /** Android's own, for the Sea's card: miles only where the phone measures the US way. */
    @Test fun distancesReadInKilometersOutsideTheUnitedStates() {
        assertTrue(Units.miles(RegionFacts(region = "US", system = "ussystem")))
        assertFalse(Units.miles(RegionFacts(region = "GB", system = "uksystem")), "the United Kingdom reads kilometers here")
        assertFalse(Units.miles(RegionFacts(region = "FR", system = "metric")))
        assertFalse(Units.miles(RegionFacts()), "nothing known: kilometers")
        assertFalse(Units.miles(RegionFacts(temperature = "fahrenheit", region = "FR", system = "metric")), "the temperature's switch moves no distance")
        assertEquals(Distance(59, false), Units.distance(59.3, RegionFacts(system = "metric")))
        assertEquals(Distance(37, true), Units.distance(59.3, RegionFacts(system = "ussystem")))
        assertEquals(Distance(1, false), Units.distance(0.2, RegionFacts()), "1 at least")
        assertEquals(Distance(1, true), Units.distance(0.0, RegionFacts(system = "ussystem")))
        assertEquals(Distance(1, false), Units.distance(Double.NaN, RegionFacts()))
    }
}
