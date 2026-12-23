package com.rossgoodwin.glass.instruments

import com.rossgoodwin.glass.senses.SensesBook
import com.rossgoodwin.glass.core.senses.Senses
import android.content.Context
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Tone
import com.rossgoodwin.glass.core.instruments.Weather
import com.rossgoodwin.glass.units.UnitsBook
import com.rossgoodwin.glass.sky.Readings as SkyReadings

/*
 * The eight instruments' sources, run together: the phone's barometer, MET Norway's weather, the board's three and
 * the sea. They run only between start and stop (while the glass shows), on one worker thread of the hub's own, and
 * the readings are handed over on the main thread.
 *
 * The place is read from the book on every round, already rounded to about a kilometer, so nothing here ever holds a
 * finer one. It goes to MET Norway (rounded) and nowhere else; the sea's nearest forecast place is found on the phone.
 *
 * The sources live as long as the hub does, so what each knows about when it last asked outlasts the glass leaving the
 * screen and coming back: a visit a minute later asks nothing again.
 */
class InstrumentHub(
    context: Context,
    private val book: Book,
    net: Net = Http,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val app = context.applicationContext
    // where no barometer reports (core's Senses, by the app's SensesBook), Pressure has no sensor to read
    val pressure = PressureSource(book, if (Senses.pressure(SensesBook.report(app))) app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager else null)
    private val works = Works(WeatherSource(net, BuildConfig.VERSION_NAME), BoardSource(net) { UnitsBook.phone().region }, SeaSource(net) { TideTables.read(app.assets) }, pressure)
    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private var run = 0                      // counts starts, so a stopped run's late answer is dropped
    private var onReadings: ((SkyReadings) -> Unit)? = null

    /** The readings as last handed over, for TalkBack's words (InstrumentWords). Main thread. */
    var latest: Readings? = null; private set
    /** What the Sea's card says, and the tone the ring holds for the News tone's card, as last handed over. Main thread. */
    var sea: SeaState = SeaState(); private set
    var tone: Tone.Shown? = null; private set

    /** Starts the sources. `onReadings` is called on the main thread with a new holder each time a figure changes,
     *  and about once a minute so the ring can age what it has. Call from the main thread. */
    fun start(onReadings: (SkyReadings) -> Unit) {
        stop()
        this.onReadings = onReadings
        val mine = ++run
        val t = HandlerThread("instruments").also { it.start() }; val h = Handler(t.looper)
        thread = t; worker = h
        h.post {
            works.fresh()
            pressure.start(h) { if (works.pressed(book.place(), clock())) deliver(mine) }
            round(mine, h)
        }
    }

    /** Stops them: nothing is read or asked until the next start. Call from the main thread. */
    fun stop() {
        run++; onReadings = null
        val h = worker; val t = thread; worker = null; thread = null
        pressure.stop()
        if (h != null && t != null) { h.removeCallbacksAndMessages(null); t.quitSafely() }
    }

    /** The place in the book changed: look now rather than at the next round. */
    fun placed() { val h = worker ?: return; val mine = run; h.post { round(mine, h, again = false) } }

    /** The Sea's card's Try again: with no copy yet, ask now. */
    fun tryAgain() { val h = worker ?: return; val mine = run; h.post { works.again(); round(mine, h, again = false) } }

    /** The typed altitude changed or went: Pressure uses what stands, now. */
    fun altitudeChanged() { val h = worker ?: return; val mine = run; h.post { if (works.typed(clock())) deliver(mine) } }

    /** Where Pressure's figure comes from now, for the app's words (PressureSource.State). */
    fun pressureState(): PressureSource.State = pressure.state()

    /** The declaration deleted the pressure record. */
    fun forgot() { val h = worker; if (h != null) h.post { pressure.forgot() } else pressure.forgot() }

    private fun round(mine: Int, h: Handler, again: Boolean = true) {
        if (mine != run) return
        try { if (works.round(book.place(), clock())) deliver(mine) } catch (e: RuntimeException) { android.util.Log.w("Glass", "instruments", e) }
        if (again && mine == run) h.postDelayed({ round(mine, h) }, ROUND_MS)
    }

    private fun deliver(mine: Int) {
        val now = clock()
        val held = works.copy(); val sky = Skyward.sky(held, now); val cards = works.cards()
        main.post { if (mine == run) { latest = held; sea = cards.first; tone = cards.second; onReadings?.invoke(sky) } }
    }

    companion object {
        /** How often the worker looks at what is due. A look asks nothing unless a source's own rule says it is time. */
        const val ROUND_MS = 20_000L
    }
}

/*
 * The hub's work without its threads: each round asks whichever source is due, puts every source's figures into one
 * holder, and says whether anything the ring draws has changed. One thread at a time (it locks itself).
 */
class Works(private val weather: WeatherSource, private val board: BoardSource, private val sea: SeaSource, private val pressure: PressureSource) {
    private val held = Readings()
    private var told: String? = null
    private var seaState = SeaState()
    private var spot: Weather.Spot? = null   // the place the last round was for, rounded

    /** One round at `now` for the place (rounded, or null: none yet). True when the readings should be handed over:
     *  a figure changed, or the minute did. */
    @Synchronized fun round(place: Pair<Double, Double>?, now: Long): Boolean {
        weather.poll(place, now)
        board.poll(now)
        sea.poll(place, now)
        return gather(place, now)
    }

    /** The barometer reported a change between rounds. */
    @Synchronized fun pressed(place: Pair<Double, Double>?, now: Long): Boolean = gather(place, now)

    /** The typed altitude changed between rounds. */
    @Synchronized fun typed(now: Long): Boolean { if (!pressure.typedChanged(now)) return false; pressure.into(held); return tell(now) }

    private fun gather(place: Pair<Double, Double>?, now: Long): Boolean {
        val here = place?.let { Weather.Spot(it.first, it.second) }
        if (here != spot) { spot = here; pressure.placeMoved() }
        weather.into(held, place, now)
        pressure.altitude(weather.altitude(place), now)
        weather.pressure(place, now)?.let { pressure.fallback(it.first, it.second, now) }
        pressure.into(held)
        board.into(held)
        sea.into(held, place, now)
        seaState = sea.state(place, now)
        return tell(now)
    }

    private fun tell(now: Long): Boolean {
        val sig = "${now / 60000} ${held.wx} ${held.kp} ${held.tone} ${held.hush} ${held.sea?.state} ${held.got.filterKeys { it != "gnd" }.toSortedMap()}" +
            " ${held.heard["tone"]} ${board.shown} ${seaState.copy(km = seaState.km?.let { Math.round(it).toDouble() })}"
        if (sig == told) return false
        told = sig; return true
    }

    /** The next round hands the readings over whatever they are: a glass just come on screen has none yet. */
    @Synchronized fun fresh() { told = null; sea.again() }

    /** The Sea's card's Try again. */
    @Synchronized fun again() { sea.again() }

    /** What the Sea's card and the News tone's card say, as of the last round. */
    @Synchronized fun cards(): Pair<SeaState, Tone.Shown?> = seaState to board.shown

    /** A copy of the holder as it stands, safe to hand to another thread. */
    @Synchronized fun copy(): Readings = Readings().also {
        it.wx = held.wx; it.kp = held.kp; it.tone = held.tone; it.hush = held.hush; it.sea = held.sea; it.got.putAll(held.got); it.heard.putAll(held.heard)
    }
}

/*
 * The holder as the glass's own drawing reads it. The ring ages Pressure, Wind, Air and Cloud by one time between
 * them ("wx"), where the sources here each have their own. So a figure gone past two hours by its own time is left
 * out, and the one time handed over is the oldest among the figures still standing: the four break into dots together
 * when the stalest of them does. Each instrument's own time goes along under its own name as well, for a ring that
 * reads it.
 *
 * The news tone: the ring breaks an instrument into dots by its one time, and the tone's dots go by when the phone
 * last heard it from the board, not by the reading's age (core's Readings.old). So the time handed over for the tone
 * is when it was last heard, and a tone past two hours by its reading's own age is left out here.
 */
object Skyward {
    private val WX = listOf("baro", "wind", "temp", "cloud")

    fun sky(r: Readings, now: Long): SkyReadings {
        val s = SkyReadings()
        val w = r.wx
        if (w != null) {
            val b = r.have("baro", now); val wi = r.have("wind", now); val t = r.have("temp", now); val c = r.have("cloud", now)
            if (b || wi || t || c) {
                s.wx = SkyReadings.Wx(baro = if (b) w.baro else null, trend = if (b) w.trend else null, windDir = if (wi) w.windDir else null,
                    windKt = if (wi) w.windKt else null, tempC = if (t) w.tempC else null, cloud = if (c) w.cloud else null)
                val times = WX.filter { r.have(it, now) }.mapNotNull { r.got[it] }
                times.minOrNull()?.let { s.got["wx"] = it }
                for (id in WX) if (r.have(id, now)) r.got[id]?.let { s.got[id] = it }
            }
        }
        s.kp = r.kp; s.tone = if (r.have("tone", now)) r.tone else null; s.hush = r.hush
        s.sea = r.sea?.let { SkyReadings.Sea(it.sl, it.i, it.state) }
        for (k in listOf("gnd", "spc", "tone", "hush")) r.got[k]?.let { s.got[k] = it }
        r.heard["tone"]?.let { if (s.tone != null) s.got["tone"] = it }
        return s
    }
}
