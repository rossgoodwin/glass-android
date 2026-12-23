package com.rossgoodwin.glass.transit

import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.transit.Body
import com.rossgoodwin.glass.core.transit.Controls
import com.rossgoodwin.glass.core.transit.Ephemeris
import com.rossgoodwin.glass.core.transit.Event
import com.rossgoodwin.glass.core.transit.Filing
import com.rossgoodwin.glass.core.transit.Flight
import com.rossgoodwin.glass.core.transit.Recorder
import com.rossgoodwin.glass.core.transit.Transit
import com.rossgoodwin.glass.core.transit.TransitSky
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The flight on the screen, the clock it runs by, and the hand on it. From the iOS app's TransitDeck and TransitGate.
 *
 * The Solar System's time is the wall's, unless a debug flag runs it faster so a flight of hours can be watched in
 * minutes. Each frame works the flight forward to now: by the autopilot's own steps, or by the hand in steps of a
 * sixtieth of a second at most.
 *
 * By hand the phone is the stick. Its lean from where it was held when the controls were taken pulls and rolls the
 * craft, a full deflection at 25 degrees; a finger dragged on the view ahead does the same, so an emulator and a
 * phone with no motion sensor fly by the finger. The throttle is on the screen.
 *
 * Everything here runs on the main thread, but for the kept flight's catching up and the things TransitWork is given.
 */

/** Where Trip's slow sums go, away from the main thread: one at a time, in the order asked. */
object TransitWork {
    val pool: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "transit-work").apply { isDaemon = true } }
    val main = Handler(Looper.getMainLooper())
    /** `work` away from the main thread, then `done` with its answer on the main thread. */
    fun <T> run(work: () -> T, done: (T) -> Unit) { pool.execute { val v = work(); main.post { done(v) } } }
}

/** What has Trip's screen up over the glass, if anything: one for the whole app. */
object TransitGate {
    var deck by mutableStateOf<TransitDeck?>(null)
    /** The app is in front (the activity resumed). A notice due while the screen is up and in front is not shown. */
    @Volatile var front = false

    /** The screen goes up at once: the flight kept, flown on to now away from the main thread, or with none kept a
     *  new one holding over the Earth. Trip's door and a tapped notice both come here. */
    fun open(c: Context) {
        if (deck != null) return
        val p = Book.of(c).prefs
        val kept = TransitBook.flight(p)
        deck = if (kept != null) TransitDeck(c, kept, kept = true) else {
            val f = Flight.over(Body.earth, TransitDeck.HOME, System.currentTimeMillis() / 1000.0, Ephemeris.shared)
            TransitBook.keep(p, f)
            TransitDeck(c, f)
        }
    }

    /** The screen comes down. */
    fun shut() { deck?.let { it.left(); it.gone = true }; deck = null }

    /** The screen comes down with nothing kept: the declaration took the flight. */
    fun drop() { deck?.let { it.back(); it.gone = true }; deck = null }
}

class TransitDeck(context: Context, flight: Flight, kept: Boolean = false, val sky: TransitSky = Ephemeris.shared) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences get() = Book.of(app).prefs
    var flight: Flight = flight
    /** The moment the screen came up, by the wall and by the Solar System, and how fast the second runs. */
    var wall0 = wall()
    var t0 = flight.craft.t
    var warp = 1.0
    /** When the craft's clock began: this flight's start. */
    var began = flight.craft.t - flight.craft.own

    var hand by mutableStateOf(false); private set
    var throttle by mutableDoubleStateOf(0.0)
    /** Crashed: nothing more to fly. */
    var over by mutableStateOf(false); private set
    /** The recorder's card is up; `away` when the flight was over before the screen came up. */
    var recorder by mutableStateOf(false)
    var away = flight.crashed; private set
    /** The body the craft has just taken up a hold over, while its line shows. */
    var arrived by mutableStateOf<Body?>(null)
    /** The kept flight is still being flown on to now: the view shows it as it was kept, and nothing flies it. */
    var catching by mutableStateOf(false); private set
    /** The finger's stick, each -1 to 1, while a finger is down. */
    var finger: Pair<Double, Double>? = null
    /** The radio and the engine hum while the screen is up; the frame asks it each time. */
    var radio: TransitRadio? = null
    /** Told when the flight goes into the book, so what Android holds for the craft follows it. */
    var onKept: (() -> Unit)? = { TransitNotices.of(app).refresh() }
    /** The screen has come down: nothing more is kept from this deck. */
    @Volatile var gone = false
    /** What is up over the view that takes the user's eyes (the plan, a card): the stick rests meanwhile. */
    private val covers = HashSet<String>()

    init {
        if (flight.crashed) { over = true; recorder = true }
        else if (kept) {
            catching = true
            val now = wall()
            TransitWork.run({ flight.copy().also { it.advance(now, sky) } }) { caughtUp(it) }
        }
    }

    private fun wall(): Double = System.currentTimeMillis() / 1000.0

    private fun caughtUp(f: Flight) {
        if (gone) return
        flight = f
        // the clock is the wall's from here: the flight's own time stops at its last whole step
        wall0 = wall(); t0 = wall0
        began = f.craft.t - f.craft.own
        away = f.crashed
        catching = false
    }

    fun cover(what: String, up: Boolean) { if (up) covers.add(what) else covers.remove(what) }

    val now: Double get() = t0 + (wall() - wall0) * warp

    // ---------------------------------------------------------------- the phone as the stick
    private val sensors: SensorManager? = app.getSystemService(SensorManager::class.java)
    /** Gravity across the screen and into it, as a share of one g: x to the screen's right, z out of its face. */
    @Volatile private var gravity: DoubleArray? = null
    private var neutral: DoubleArray? = null
    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.values.size < 3) return
            gravity = lean(e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble(), rotation())
        }
        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
    }
    /** The screen's turn from the phone's own upright, as Android counts it: set by the view. */
    var rotation: () -> Int = { Surface.ROTATION_0 }
    private var sensing = false

    private fun sense(on: Boolean) {
        if (on == sensing) return
        sensing = on
        try {
            if (on) sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            else { sensors?.unregisterListener(listener); gravity = null }
        } catch (e: RuntimeException) { /* no sensor: the finger flies it */ }
    }

    /** The hand takes the craft as it is this instant, at the speed it has. */
    fun take() {
        if (flight.crashed || catching) return
        flight.catchUp(now, sky)
        throttle = flight.craft.speed / Transit.topSpeed
        neutral = null
        sense(true)
        hand = true
        // the kept flight is the craft as taken; left now, it would go back to its plan
        keep()
    }

    /** Back to the autopilot: the plan's next leg from wherever the craft is; with no leg left it carries on as it is. */
    fun back() {
        sense(false)
        finger = null
        if (!hand) return
        hand = false
        keep()
    }

    internal fun controls(): Controls {
        // a sheet or a card is up: the stick rests in the middle, whatever the phone's lean
        if (covers.isNotEmpty()) return Controls(throttle = throttle)
        finger?.let { return Controls(pitch = it.first, roll = it.second, throttle = throttle) }
        val g = gravity ?: return Controls(throttle = throttle)
        val n = neutral ?: g.also { neutral = it }
        return stick(g, n, throttle)
    }

    /** One frame: by hand in steps of a sixtieth of a second at most, or the autopilot's own steps. */
    fun frame(): List<Event> {
        if (catching) return emptyList()
        val now = this.now; val from = flight.log.size
        if (hand) {
            var left = min(now - flight.craft.t, 2.0 * max(1.0, warp))
            val c = controls()
            while (left > 1e-6 && !flight.crashed) {
                val dt = min(left, max(1.0 / 60, left / 240))
                flight.fly(c, dt, sky)
                left -= dt
            }
            if (flight.craft.t < now - 1) flight.craft.t = now   // never left behind by a stall in the frames
        } else {
            flight.advance(now, sky)
        }
        if (flight.crashed && !over) { over = true; recorder = true; back() }
        val events = if (flight.log.size > from) ArrayList(flight.log.subList(from, flight.log.size)) else emptyList()
        if (events.isNotEmpty()) { keep(); noted(events) }
        return events
    }

    /** The flight goes into the book as it stands: at each thing that happens to it, and when the screen is left.
     *  A hurried clock is a debug run ahead of the real time and is never kept. */
    fun keep() {
        if (warp != 1.0 || catching || gone) return
        TransitBook.keep(prefs, flight)
        onKept?.invoke()
    }

    /** The screen is left, or Glass leaves the front: the autopilot has the craft, and the flight is kept. */
    fun left() { back(); keep() }

    // ---------------------------------------------------------------- what the screen does besides flying
    /** A new craft holding over the Earth, in place of the flight that is over. It replaces the flight kept. */
    fun restart() {
        back()
        val t = wall()
        flight = Flight.over(Body.earth, HOME, t, sky)
        wall0 = t; t0 = t; began = t
        throttle = 0.0
        away = false; arrived = null; recorder = false; over = false
        keep()
    }

    /** Files a plan on the craft as it is this instant, for the autopilot, and keeps the flight. No legs clears the
     *  plan: a craft holding stays where it is, and one under way carries on as it was with nobody steering. */
    fun file(choices: List<Filing.Choice>) {
        if (flight.crashed) return
        back()
        flight.file(Filing.plan(choices))
        keep()
    }

    private fun noted(events: List<Event>) { for (e in events) if (e is Event.Reached) arrived = e.body }

    /** The read-back for the flight, once it is over. */
    fun record(): Recorder? = Recorder.of(flight, sky, TransitWords.legends(app), TransitWords.wreck(app))

    companion object {
        /** The hold every new craft starts in: over the Earth, as high as a geostationary satellite. */
        const val HOME = 35_786.0
        /** The lean that is a full deflection: 25 degrees. */
        val FULL = sin(25.0 * Math.PI / 180)

        /**
         * Gravity as the stick reads it, from Android's gravity sensor (m/s², the phone's own axes) and the screen's
         * turn: a share of one g along the screen's right edge (positive: the right edge down) and out of its face.
         */
        fun lean(ax: Double, ay: Double, az: Double, rotation: Int): DoubleArray {
            val k = -1 / SensorManager.GRAVITY_EARTH.toDouble()
            val x = when (rotation) { Surface.ROTATION_90 -> -ay; Surface.ROTATION_180 -> -ax; Surface.ROTATION_270 -> ay; else -> ax }
            return doubleArrayOf(x * k, az * k)
        }

        /** The stick for a lean `g` held from `n`: leaning the right edge down rolls right; tipping the top away
         *  pushes the nose down. */
        fun stick(g: DoubleArray, n: DoubleArray, throttle: Double): Controls = Controls(
            pitch = max(-1.0, min(1.0, (n[1] - g[1]) / FULL)), roll = max(-1.0, min(1.0, (g[0] - n[0]) / FULL)), throttle = throttle)
    }
}
