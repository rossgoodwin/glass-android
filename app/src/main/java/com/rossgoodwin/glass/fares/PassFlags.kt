package com.rossgoodwin.glass.fares

import android.content.Intent
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.fares.Meter
import com.rossgoodwin.glass.core.fares.Pass
import com.rossgoodwin.glass.core.fares.Purchase

/*
 * Debug-only launch extras for the pass clocks; they do nothing in a Beta or a production build. They give the store
 * purchases that were never made, in memory only: nothing is asked of Play, nothing is kept, and the meter runs as it
 * would, so the glass and the boarding pass show what a user holding that pass sees.
 *
 *   --es fare.as hours6|day|week|month|year|forever   the pass held
 *   --es fare.used 0.3     with hours6 or day: hours of use already spent (default 0.3, so the count reads 05:42)
 *   --es fare.since 3.2    with week, month or year: days since the pass began (default 3.2)
 *   --ez fare.bank true    with week, month or year: a six-hour pass also in the bank, to see it wait under the pass
 *
 *   adb shell am start -n <package>/.MainActivity --es fare.as week --es fare.since 3.2
 */
object PassFlags {
    const val AS = "fare.as"
    const val USED = "fare.used"
    const val SINCE = "fare.since"
    const val BANK = "fare.bank"
    private const val DAY = 86_400_000L

    /** True if the launch asked for a pretend pass and the store took it. */
    fun apply(intent: Intent?, store: Store, now: Long = System.currentTimeMillis(), debug: Boolean = BuildConfig.DEBUG): Boolean {
        if (!debug || intent == null) return false
        val pass = Pass.ofRaw(intent.getStringExtra(AS) ?: return false) ?: return false
        fun number(key: String, otherwise: Double): Double =
            intent.getStringExtra(key)?.toDoubleOrNull() ?: intent.extras?.get(key)?.let { (it as? Number)?.toDouble() } ?: otherwise
        val bought = ArrayList<Purchase>()
        val meter = Meter()
        if (pass.metered) {
            bought.add(Purchase(pass, now - DAY, id = 1))
            meter.read(bought)
            meter.spend(number(USED, 0.3) * 3600)
        } else {
            bought.add(Purchase(pass, now - (number(SINCE, 3.2) * DAY).toLong(), id = 1))
            if (intent.hasExtra(BANK)) {
                bought.add(Purchase(Pass.HOURS, now - 10 * DAY, id = 2))
                meter.read(bought)
            }
        }
        store.pretend(bought, meter, debug)
        return true
    }
}
