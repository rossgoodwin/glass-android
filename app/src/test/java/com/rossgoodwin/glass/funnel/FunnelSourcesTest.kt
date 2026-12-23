package com.rossgoodwin.glass.funnel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/*
 * Nothing in the funnel asks Android for anything: the funnel explains, and the card on the glass asks. This reads the
 * funnel's own files (app/.../funnel), comments out, and fails on any call that raises one of Android's permission
 * prompts, on any of the app's own types that hold those calls or build the glass, and on the imports they come from.
 * Ported from Glass for iOS (FunnelTests, "nothing in the funnel asks").
 */
class FunnelSourcesTest {
    private val dir = File("src/main/java/com/rossgoodwin/glass/funnel")

    /** The funnel's own files, whole, comments out. */
    private fun sources(): List<Pair<String, String>> = (dir.listFiles() ?: emptyArray()).filter { it.extension == "kt" }.map { f ->
        f.name to f.readText().replace(Regex("""/\*[\s\S]*?\*/"""), "").replace(Regex("""(?m)//.*$"""), "")
    }

    /** Every call that raises one of Android's prompts, starts a sensor or a fix, or reaches the store or the network. */
    private val asks = listOf(
        "requestPermissions", "requestPermission", "checkSelfPermission", "shouldShowRequestPermissionRationale",
        "rememberLauncherForActivityResult", "registerForActivityResult", "ActivityResultContracts", "startActivityForResult",
        "getSystemService", "registerListener", "requestLocationUpdates", "getCurrentLocation", "getLastKnownLocation",
        "startRecording", "launchBillingFlow", "startConnection", "notify", "openConnection", "startForegroundService",
    )

    /** The app's own types that hold those calls, or build the glass that makes them: the funnel names none. */
    private val askers = listOf(
        "GlassView", "Motion", "InstrumentHub", "PressureSource", "WeatherSource", "BoardSource", "SeaSource", "Net",
        "PlaceSource", "PlaceCard", "Ear", "Listen", "ListenCard", "Songs", "BoardingPass", "BoardingPassHost", "Store",
        "PlayBilling", "FareScreen", "GlassWidgetProvider", "Still", "FoldWatcher", "Look", "SensesBook", "SensorManager",
        "LocationManager", "AudioRecord", "NotificationManager", "BillingClient", "Manifest",
    )

    private val imports = listOf("android.hardware", "android.location", "android.media", "android.Manifest", "android.app.Notification",
        "java.net", "javax.net", "com.android.billingclient", "androidx.camera", "android.telephony", "android.bluetooth")

    private fun names(word: String, code: String): Boolean = Regex("(?<![A-Za-z0-9_])" + Regex.escape(word) + "(?![A-Za-z0-9_])").containsMatchIn(code)

    @Test fun noPermissionApiIsReachedInTheFunnel() {
        val files = sources()
        assertTrue("the funnel's screens weren't found (run from the app module)", files.size >= 3)
        for ((file, code) in files) {
            for (api in asks) assertFalse("$file names $api: nothing in the funnel asks Android for anything", names(api, code))
            for (t in askers) assertFalse("$file names $t, which can raise a prompt or start the glass: the funnel explains, and builds no part of the glass", names(t, code))
            for (i in imports) assertFalse("$file imports $i", code.contains("import $i"))
        }
    }

    @Test fun theScanCatchesAnAsk() {
        val bad = "fun place() { activity.requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 1) }"
        assertTrue(names("requestPermissions", bad)); assertTrue(names("Manifest", bad))
        assertTrue(names("PressureSource", "val b = PressureSource(book, null)"))
        assertFalse("a word inside another isn't the type", names("Ear", "Text(\"Early\")"))
        assertFalse(names("Listen", "val listening = 1"))
    }

    /** The words of the funnel, the units and the compass's line name no other maker's phone, store or reader. */
    @Test fun theWordsNameNoOtherMakersPhone() {
        val text = File("src/main/res/values/strings_funnel_units.xml").readText().replace(Regex("""<!--[\s\S]*?-->"""), "")
        for (no in listOf("iPhone", "iPad", "iOS", "Apple", "App Store", "VoiceOver", "Siri", "WeatherKit", "Language &amp; Region"))
            assertFalse("strings_funnel_units.xml names $no", text.contains(no))
    }
}
