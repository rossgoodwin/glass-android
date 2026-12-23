package com.rossgoodwin.glass

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.platform.testTag
import com.rossgoodwin.glass.apple.AppleBook
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.instruments.Tone
import com.rossgoodwin.glass.core.senses.Senses
import com.rossgoodwin.glass.fares.MeterBook
import com.rossgoodwin.glass.fares.ReviewBook
import com.rossgoodwin.glass.fares.MeterRunner
import com.rossgoodwin.glass.fares.PassClockHost
import com.rossgoodwin.glass.fares.PassFlags
import com.rossgoodwin.glass.fares.PassWords
import com.rossgoodwin.glass.funnel.FunnelBook
import com.rossgoodwin.glass.funnel.FunnelFlags
import com.rossgoodwin.glass.funnel.FunnelGate
import com.rossgoodwin.glass.funnel.FunnelIntroGate
import com.rossgoodwin.glass.funnel.FunnelResume
import com.rossgoodwin.glass.funnel.FunnelSettings
import com.rossgoodwin.glass.instruments.AltitudeFold
import com.rossgoodwin.glass.instruments.AltitudeSection
import com.rossgoodwin.glass.instruments.SeaCard
import com.rossgoodwin.glass.instruments.SeaState
import com.rossgoodwin.glass.instruments.ToneCard
import com.rossgoodwin.glass.place.PlaceFold
import com.rossgoodwin.glass.place.PlaceSection
import com.rossgoodwin.glass.place.TypedPlaceBook
import com.rossgoodwin.glass.senses.CompassNote
import com.rossgoodwin.glass.senses.SensesBook
import com.rossgoodwin.glass.shortcuts.ShortcutHost
import com.rossgoodwin.glass.shortcuts.ShortcutInbox
import com.rossgoodwin.glass.sky.Readings
import com.rossgoodwin.glass.tuning.TuningDoor
import com.rossgoodwin.glass.tuning.TuningDoor.tuningHold
import com.rossgoodwin.glass.units.UnitsBook
import com.rossgoodwin.glass.units.UnitsRow
import com.rossgoodwin.glass.astrology.AstrologyFlags
import com.rossgoodwin.glass.astrology.AstrologySheet
import com.rossgoodwin.glass.apple.AppleIntroScreen
import com.rossgoodwin.glass.camera.CameraButton
import com.rossgoodwin.glass.camera.CameraCardHost
import com.rossgoodwin.glass.camera.CameraSky
import com.rossgoodwin.glass.feel.Knock
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.apple.AppleIntro
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.layers.Layer
import com.rossgoodwin.glass.core.layers.Layers
import com.rossgoodwin.glass.fares.FareScreen
import com.rossgoodwin.glass.fares.PlayBilling
import com.rossgoodwin.glass.fares.Store
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.goat.GoatScreen
import com.rossgoodwin.glass.instruments.InstrumentHub
import com.rossgoodwin.glass.instruments.InstrumentVoices
import com.rossgoodwin.glass.instruments.InstrumentWords
import com.rossgoodwin.glass.live.BoardingPass
import com.rossgoodwin.glass.live.BoardingPassHost
import com.rossgoodwin.glass.place.PlaceBook
import com.rossgoodwin.glass.place.PlaceCard
import com.rossgoodwin.glass.place.PlaceSource
import com.rossgoodwin.glass.risk.RiskBook
import com.rossgoodwin.glass.risk.RiskScreen
import com.rossgoodwin.glass.settings.SettingsHost
import com.rossgoodwin.glass.settings.SettingsRow
import com.rossgoodwin.glass.transit.TransitCard
import com.rossgoodwin.glass.transit.TransitDoorButton
import com.rossgoodwin.glass.transit.TransitDoorGate
import com.rossgoodwin.glass.transit.TransitFlags
import com.rossgoodwin.glass.transit.TransitGate
import com.rossgoodwin.glass.transit.TransitNotices
import com.rossgoodwin.glass.transit.TransitScreen
import com.rossgoodwin.glass.ui.BarIcons
import com.rossgoodwin.glass.ui.GlassTheme
import com.rossgoodwin.glass.fold.FoldWatcher
import com.rossgoodwin.glass.listen.Listen
import com.rossgoodwin.glass.listen.ListenCard
import com.rossgoodwin.glass.listen.ListenNote
import com.rossgoodwin.glass.listen.ListenPaused
import com.rossgoodwin.glass.listen.ListenRow
import com.rossgoodwin.glass.core.lines.LinesDoor
import com.rossgoodwin.glass.core.lines.LinesWidgetTree
import com.rossgoodwin.glass.lines.LinesBook
import com.rossgoodwin.glass.lines.LinesCard
import com.rossgoodwin.glass.lines.LinesDoorButton
import com.rossgoodwin.glass.lines.LinesGate
import com.rossgoodwin.glass.lines.LinesScreen
import com.rossgoodwin.glass.widget.LinesTreeWidget
import com.rossgoodwin.glass.look.Look
import com.rossgoodwin.glass.notes.NoteFlags
import com.rossgoodwin.glass.notes.NoteFoot
import com.rossgoodwin.glass.notes.NoteSkies
import com.rossgoodwin.glass.notes.NoteWriter
import com.rossgoodwin.glass.notes.NotesBrief
import com.rossgoodwin.glass.core.notes.Notes
import com.rossgoodwin.glass.core.look.Mode
import com.rossgoodwin.glass.runes.RuneCornerButton
import com.rossgoodwin.glass.runes.RuneIntroCard
import com.rossgoodwin.glass.runes.RuneKeys
import com.rossgoodwin.glass.runes.RuneKeysPanel
import com.rossgoodwin.glass.runes.RuneLedgerScreen
import com.rossgoodwin.glass.runes.RuneMeeting
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.wallpaper.openWallpaperPicker
import com.rossgoodwin.glass.widget.GlassWidgetProvider
import com.rossgoodwin.glass.widget.Still

/*
 * The app's one screen and the order things come in (core's Funnel.step; FirstOpen below): the risk screen, the
 * general introduction, the fares until a pass is held, the funnel (the sky test and its sheets) until it is finished
 * or skipped, the apple's introduction the first time, then the glass at the sky the funnel chose. Over the glass,
 * one card at a time, by the one order in core's Layers.
 */
class MainActivity : ComponentActivity() {
    private lateinit var book: Book
    private lateinit var glass: GlassView
    private lateinit var hub: InstrumentHub
    private lateinit var place: PlaceSource
    internal val store by lazy { Store(PlayBilling(this), kept = MeterBook.of(this), reviewKept = ReviewBook.of(this)) }
    private val boarding by lazy { BoardingPass(this) }
    private val notes by lazy { NoteWriter(brief = NotesBrief.read(this)) }   // the Pilot's note, kept nowhere

    private var risk by mutableStateOf(false)               // the risk screen has been accepted
    private var sky by mutableStateOf<GoatTier?>(null)      // the sky the funnel chose, or null: the funnel still shows, and nothing of the glass starts
    private var intro by mutableStateOf(false)              // the apple's introduction is due
    private var under by mutableStateOf(false)              // the glass is built under the introduction
    private lateinit var look: Look
    private lateinit var fold: FoldWatcher
    private lateinit var listen: Listen
    private lateinit var runes: RuneKeys
    private val meeting = RuneMeeting(met = { runes.met }, firstOpen = { AppleIntro.thisOpen }, clear = { quiet() }, meet = { want(Layer.RUNE_CARD) })
    private var runeLater = false                           // the declaration deleted the rune at this open: the new one is met at the next
    private lateinit var camera: CameraSky
    private lateinit var gate: LinesGate                    // Lines: whether it has come up, its card, its screen
    private lateinit var trip: TransitDoorGate
    private var away = false                                // Glass left the screen: the next start is an open
    private var keys by mutableStateOf(false)               // the rune keyboard is open
    private var ledger by mutableStateOf(false)
    private var settings by mutableStateOf(false)
    private var retake by mutableStateOf(false)
    private var faresSheet by mutableStateOf(false)
    private var astrology by mutableStateOf(false)          // the Astrology view is open
    private var resuming by mutableStateOf(false)           // a skipped funnel, opened again from settings
    private var tuning by mutableStateOf(false)             // a Debug or Beta build's tuning panel is open
    private var appleOpen by mutableStateOf(false)          // the apple was introduced at this open (AppleIntro.thisOpen, where the screen can see it change)
    private var seaState by mutableStateOf(SeaState())      // what the Sea's card says, as the hub last handed it over
    private var toneShown by mutableStateOf<Tone.Shown?>(null)   // the tone the ring holds, for the News tone's card
    private var lastSky: Readings? = null                   // the readings as last handed over, to print again when the units change
    private var wanting by mutableStateOf(setOf<Layer>())   // the cards that want the one place
    private var touchedAt by mutableStateOf(0L)
    private var lines by mutableStateOf(emptyList<InstrumentWords.Line>())
    private var resumed = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        book = Book.of(this)
        // a debug launch's records and stand-ins, before anything reads them
        FunnelFlags.apply(intent, book, BuildConfig.DEBUG)
        SensesBook.standIn(intent.getStringExtra("senses.as"), BuildConfig.DEBUG)
        AstrologyFlags.apply(intent, book)
        TuningDoor.load(this) { glass.frames() }   // a Beta's kept switches, in use before anything draws
        glass = GlassView(this, book)
        glass.onTouch = { touchedAt = System.currentTimeMillis() }
        hub = InstrumentHub(this, book); place = PlaceSource(this, book)
        GlassWidgetProvider.watch(this)
        risk = !RiskBook.of(this).mustShow()
        sky = FunnelBook.sky(book)
        intro = AppleIntro.due(AppleBook.record(book))
        look = Look(book); fold = FoldWatcher(this); listen = Listen.of(this); runes = RuneKeys.of(this)
        look.calm = glass.scene.glass.calm; fold.calm = glass.scene.glass.calm
        look.onRedraw = { inks(); glass.frames(); glass.invalidate() }
        camera = CameraSky(this, glass.scene, { glass.frames() }, { window.decorView.announceForAccessibility(it) })
        glass.moving = { look.moving || camera.moving() }
        fold.onTent = { look.turn() }
        fold.onChange = { glass.invalidate() }
        glass.scene.extra = listen.visualizer; inks()
        listen.onChange = { glass.frames(); if (listen.listening) runes.dance(listen.levels()[0], listen.levels()[1]) }
        runes.onChanged = { glass.read(); gate.kept() }
        glass.onRune = { openKeys() }
        glass.onInstrument = { id -> instrument(id) }
        // Lines and Trip: an open begins (opened), then a debug launch's extras (each gate's), the Tree widget's tap, a tapped notice
        LinesTreeWidget.hook()
        gate = LinesGate(this, book); trip = TransitDoorGate(this); opened(); gate.debug(intent); trip.debug(intent); tapped(intent)
        TransitFlags.apply(intent, this); TransitNotices.of(this).tapped(intent)
        NoteFlags.apply(intent, notes, BuildConfig.DEBUG)
        if (risk) boardStore()
        setContent {
            val paper = look.brightly && !camera.on
            BarIcons(dark = paper && trip.screen == null)   // the view ahead is black in either look
            GlassTheme(paper) { Flow() }
        }
    }

    /** Nothing reaches Play before "I understand". */
    private fun boardStore() {
        store.start()
        Store.debugMinutes(intent)?.let { store.grant(System.currentTimeMillis() + it * 60_000L) }
        PassFlags.apply(intent, store)
    }

    /**
     * An open begins: the app's start, and each return after Glass has left the screen. Whether Lines comes up is read
     * before anything else this sitting, and Trip reads Lines' record at the same moment, before Lines' gate can
     * change it, so Trip never comes up in the sitting Lines does: one first-time gate an open. A build that carries
     * no Lines (LinesGate.here) cues Trip by the rune's record instead.
     */
    private fun opened() {
        runes.opened(); runeLater = false
        val linesMet = if (gate.here) LinesBook.met(book) else runes.met
        gate.opened(); trip.opened(linesMet = linesMet)
    }

    /** The Tree widget's tap: Lines opens, if it has come up. */
    private fun tapped(i: android.content.Intent?) { if (i?.dataString?.let { LinesWidgetTree.taps(it) } == true) gate.tapped() }

    /** A card asks for the one place. The instruments' cards under a higher one are let go, never kept waiting (core's Layers). */
    private fun want(l: Layer) { val w = wanting + l; wanting = w - Layers.letGo(w) }

    /** The rune keyboard, from the rune, its corner or the ledger: the first time, with the rune's introduction on it. */
    internal fun openKeys() { if (!runes.met) want(Layer.RUNE_CARD) else keys = true }

    /** Whether the rune's introduction may rise now: the glass alone, with no card, no screen and no keyboard over it. */
    private fun quiet(): Boolean = store.gate.boarded && Layers.clear(Layer.RUNE_CARD, wanting) && boarding.asking == null &&
        !(keys || ledger || settings || retake || faresSheet || astrology || resuming || tuning || gate.open || listen.card) &&
        trip.screen == null && camera.card == null && ShortcutInbox.showing == null

    /** The rune's 8 seconds count only while the glass shows with the app in front, and not under the place's card. */
    private fun meetRune() = meeting.showing(resumed && risk && sky != null && !intro && !runeLater && Layer.PLACE_CARD !in wanting)

    /** A touch on an instrument that has a card of its own (the glass's tap, or TalkBack's action on its element). */
    private fun instrument(id: String) {
        if (intro || keys) return
        when (id) { "tide" -> want(Layer.SEA_CARD); "tone" -> want(Layer.TONE_CARD) }
    }

    /** The place in the book changed: the glass and the instruments read it again. */
    private fun placed() { glass.read(); hub.placed() }

    /** Listen's graph takes the glass's ink, as the look stands. */
    private fun inks() {
        val v = listen.visualizer
        val p = Picture.palette
        v.ink = p.cur; v.accent = p.acc; v.textA = p.textA.toFloat(); v.mono = Picture.mono
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (AstrologyFlags.apply(intent, book)) glass.read()
        TransitFlags.apply(intent, this); TransitNotices.of(this).tapped(intent); tapped(intent)
        Store.debugMinutes(intent)?.let { store.grant(System.currentTimeMillis() + it * 60_000L) }
        PassFlags.apply(intent, store)
    }

    @Composable private fun Flow() {
        MeterRunner(store)   // the usage clock: read each second while Glass is in front
        LaunchedEffect(store.access, store.banked) { boarding.sync(store.access, store.banked) }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            FirstOpen(
                risk = risk, boarded = store.gate.boarded,
                onSky = { sky = it },
                weather = { FunnelAltitude() },
                riskScreen = { RiskScreen(onAccept = { risk = true; boardStore() }) },
                fares = {
                    if (store.loaded) {
                        if (store.gate == FareGate.Ended) AndroidView(factory = { glass }, modifier = Modifier.fillMaxSize().alpha(0.28f))
                        FareScreen(store, onBoarded = {})
                    }
                },
                glass = { Concourse() },
            )
        }
    }

    /** The foot of the funnel's Weather sheet: the typed altitude, folded, where this phone has a barometer for it to
     *  matter to. The hub isn't running yet; Pressure reads the kept figure when it starts. */
    @Composable private fun ColumnScope.FunnelAltitude() {
        if (!Senses.pressure(SensesBook.report(this@MainActivity))) return
        Text(stringResource(R.string.funnel_p02_altitude), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        AltitudeFold(metric = UnitsBook.metric(), changed = { hub.altitudeChanged() })
    }

    /** The glass, and everything over it. */
    @Composable private fun Concourse() {
        val showGlass = !intro || under
        LaunchedEffect(showGlass, sky) { if (showGlass) glassOn() }
        Box(Modifier.fillMaxSize()) {
            if (showGlass) {
                AndroidView(factory = { glass }, modifier = Modifier.fillMaxSize().zIndex(Layers.z(Layer.GLASS)))
                // over the glass's own view, or the view covers TalkBack's elements and none of them is ever found
                Box(Modifier.zIndex(Layers.z(Layer.FIGURES))) { InstrumentVoices(lines, onOpen = { id -> instrument(id) }) { id -> InstrumentWords.frame(glass, id) } }
                PassClockHost(store, glass.pass)
            }
            if (intro) AppleIntroScreen(
                onWarm = { AppleIntro.thisOpen = true; appleOpen = true; AppleIntro.showing = true; under = true },
                onDone = { intro = false; AppleIntro.showing = false; cards() },
                modifier = Modifier.zIndex(Layers.z(Layer.SCREEN)).pointerInput(Unit) { detectTapGestures { } })   // no tap reaches the glass warming underneath
            else {
                // the gear's corner: it comes up with the glyphs on a touch and fades with them
                val up = System.currentTimeMillis() - touchedAt < 7000 || settings
                LaunchedEffect(touchedAt) { kotlinx.coroutines.delay(7100); touchedAt = touchedAt }
                val word = stringResource(R.string.settings_button)
                if (up || true) FilledTonalIconButton(
                    onClick = { settings = true },
                    // held three seconds, in a build that has it: the tuning panel (nothing more in the production build)
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp)
                        .zIndex(Layers.z(Layer.CORNERS)).alpha(if (up) 1f else 0.35f).tuningHold { settings = false; tuning = true }
                        .testTag("settings.button").semantics { contentDescription = word },
                ) { Text("⚙", fontSize = 20.sp) }
                // the camera's corner, above the gear
                CameraButton(camera, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 76.dp)
                    .zIndex(Layers.z(Layer.CORNERS)).alpha(if (up || camera.on) 1f else 0.35f))
                CameraCardHost(camera, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.CAMERA_CARD)))

                when (Layers.card(wanting)) {
                    // the instruments' cards, called by a touch on the figure
                    Layer.SEA_CARD -> SeaCard(
                        state = seaState, metric = UnitsBook.metric(),
                        onTryAgain = { hub.tryAgain() }, onDone = { wanting = wanting - Layer.SEA_CARD },
                        // the keyboard lifts the card, so the place typed into it stays in sight
                        modifier = Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.SEA_CARD)).testTag("sea.card"),
                        // the Sea standing empty may mean the place is wrong: a way to type one
                        place = { PlaceFold(onPlaced = { placed() }, source = place) })
                    Layer.TONE_CARD -> ToneCard(
                        shown = toneShown, have = hub.latest?.have("tone", System.currentTimeMillis()) == true,
                        onDone = { wanting = wanting - Layer.TONE_CARD },
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.TONE_CARD)).testTag("tone.card"))
                    Layer.PLACE_CARD -> PlaceCard(
                        onDone = { wanting = wanting - Layer.PLACE_CARD; fixPlace(); cards() },
                        refused = !place.allowed() && PlaceBook.asked(book),
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.PLACE_CARD)))
                    Layer.RUNE_CARD -> RuneIntroCard(onDone = { wanting = wanting - Layer.RUNE_CARD }, modifier = Modifier.zIndex(Layers.z(Layer.RUNE_CARD)))
                    Layer.LINES_CARD -> LinesCard(
                        onLater = { wanting = wanting - Layer.LINES_CARD; gate.close(open = false); cards() },
                        onOpen = { wanting = wanting - Layer.LINES_CARD; gate.close(open = true) },
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.LINES_CARD)).testTag("lines.card"))
                    Layer.TRIP_CARD -> TransitCard(
                        onLater = { wanting = wanting - Layer.TRIP_CARD; trip.close(open = false); cards() },
                        onOpen = { wanting = wanting - Layer.TRIP_CARD; trip.close(open = true) },
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.TRIP_CARD)))
                    else -> {}
                }
                // the rune and the doors, a column at the bottom start as the gear and the camera stand at the end: the
                // user's rune in the corner, once they have met it; Lines' door above it, once Lines has come up; and
                // Trip's above that, once Trip has. Each keeps its place whether or not the others are there, and all
                // three go while the keyboard is up. Then their screens, over everything.
                val typing = keys || Layers.card(wanting) == Layer.RUNE_CARD
                if (runes.met && !typing) { runes.version; val core = AppleBook.taken(book) >= Apple.bites
                    RuneCornerButton(runes.user, runes.settings.ends, runes.settings.lineWeight, ledger = core, onOpen = { if (core) ledger = true else openKeys() },
                        modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 20.dp, bottom = 20.dp).size(44.dp)
                            .zIndex(Layers.z(Layer.CORNERS)).alpha(if (up) 1f else 0.35f)) }
                if (gate.met && !typing) { runes.version; LinesDoorButton(LinesDoor.rune(runes.keyboard), runes.settings.ends, runes.settings.lineWeight, glass.scene.glass.calm, onOpen = { gate.show() },
                    modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 20.dp, bottom = 76.dp).size(44.dp)
                        .zIndex(Layers.z(Layer.DOOR)).alpha(if (up) 1f else 0.35f).testTag("lines.door"),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f)) }
                if (trip.met && !typing) { runes.version; TransitDoorButton(trip.rune(runes), runes.settings.ends, runes.settings.lineWeight, glass.scene.glass.calm, onOpen = { trip.open() },
                    modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 20.dp, bottom = 132.dp).size(44.dp)
                        .zIndex(Layers.z(Layer.DOOR)).alpha(if (up) 1f else 0.35f)) }
                if (gate.open) gate.walk(still = glass.scene.glass.calm)?.let { walk -> runes.version
                    LinesScreen(walk, door = LinesDoor.rune(runes.keyboard), ends = runes.settings.ends, weight = runes.settings.lineWeight,
                        onClose = { gate.shut() }, modifier = Modifier.zIndex(Layers.z(Layer.SCREEN)).testTag("lines.screen")) }
                trip.screen?.let { deck -> TransitScreen(deck, onClose = { trip.shut() }, modifier = Modifier.zIndex(Layers.z(Layer.SCREEN)),
                    rune = trip.rune(runes), ends = runes.settings.ends, weight = runes.settings.lineWeight) }
                if (keys) RuneKeysPanel(onDone = { keys = false }, modifier = Modifier.zIndex(Layers.z(Layer.KEYBOARD)))
                if (ledger) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN)).background(MaterialTheme.colorScheme.background)) {
                    RuneLedgerScreen(onKeyboard = { ledger = false; openKeys() }, onDone = { ledger = false })
                }
                // Listen's card comes from its row in settings: the sheet goes, or the card stands behind it unseen
                LaunchedEffect(listen.card) { if (listen.card) settings = false }
                if (listen.card) ListenCard(onDone = {}, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.LISTEN_CARD)))
                if (listen.notice) ListenPaused(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp).zIndex(Layers.z(Layer.NOTICE)))
                if (listen.note) ListenNote(Modifier.align(Alignment.Center).zIndex(Layers.z(Layer.NOTICE)))
                // a first-time card: on a clear glass only, and never at the open the apple was introduced at
                if (!appleOpen && Layers.clear(Layer.LIVE_CARD, wanting) && !listen.card && !gate.holding && !trip.holding)
                    BoardingPassHost(boarding, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.LIVE_CARD)))
                // what an app shortcut opened: Find in the Sky, or the instruments read out
                ShortcutHost(lines, Modifier.align(Alignment.TopCenter).statusBarsPadding().navigationBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.PLACE_CARD)),
                    // the Pilot's note under the instruments read out, for the sky as it stands
                    foot = { NoteFoot(notes, sky) { ms -> sky?.let { Notes.facts(it, book.place(), ms, NoteSkies.glass, lastSky?.wx?.baro, lastSky?.wx?.trend) } ?: Notes.Facts() } })

                if (retake) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN)).background(MaterialTheme.colorScheme.background)) {
                    GoatScreen(onChosen = { sky = it; retake = false; glassOn() }, onClose = { retake = false })
                }
                // a skipped funnel, at the place left, from settings
                if (resuming) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN))) {
                    FunnelResume(onClose = { resuming = false }, onFinished = { sky = it; resuming = false; glassOn() }, weather = { FunnelAltitude() })
                }
                // the Astrology view: a sheet of its own, the glass showing above it, each change drawn at once
                if (astrology) AstrologySheet(onClose = { astrology = false }, onChanged = { glass.read() })
                if (faresSheet) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN)).background(MaterialTheme.colorScheme.background)) {
                    androidx.activity.compose.BackHandler { faresSheet = false }
                    FareScreen(store, onBoarded = { faresSheet = false }, inSheet = true, onClose = { faresSheet = false })
                }
                Box(Modifier.zIndex(Layers.z(Layer.SCREEN))) { SettingsHost(
                    open = settings, brightly = look.brightly,
                    onMode = { look.set(if (it) Mode.BRIGHTLY else Mode.DARKLY) },
                    onClose = { settings = false },
                    found = Found(core = AppleBook.taken(book) >= 6, rune = true, lines = gate.met, trip = trip.met),
                    purchasesRead = store.read,
                    onForgot = { forgot(it) },
                    // in the order of the iOS sheet: units, place, altitude, fares; then the screens to read; then the test
                    extra = {
                        UnitsRow(onPicked = { again() })
                        PlaceSection(onPlaced = { placed() }, source = place)
                        SettingsRow(stringResource(R.string.settings_place), onClick = { settings = false; want(Layer.PLACE_CARD) })
                        AltitudeSection(state = { hub.pressureState() }, metric = UnitsBook.metric(), changed = { hub.altitudeChanged() })
                        // hours of use (a six-hour or day pass): what is left in the bank, to the minute
                        SettingsRow(stringResource(R.string.settings_fares), onClick = { settings = false; faresSheet = true },
                            note = (store.access as? Access.Hours)?.let { stringResource(R.string.settings_fares_hours, PassWords.span(it.left)) })
                        ListenRow(Modifier.padding(horizontal = 8.dp))
                    },
                    after = {
                        SettingsRow(stringResource(R.string.settings_astrology), onClick = { settings = false; astrology = true })
                        SettingsRow(stringResource(R.string.rune_ledger_title), onClick = { settings = false; ledger = true })
                        SettingsRow(stringResource(R.string.settings_wallpaper), onClick = { openWallpaperPicker(this@MainActivity) })
                        SettingsRow(stringResource(R.string.settings_goat), onClick = { settings = false; retake = true }, note = stringResource(R.string.settings_goat_note))
                        // a skipped funnel's way back in, or why a sky holds only the compass
                        FunnelSettings(onResume = { settings = false; resuming = true })
                        // a device that reports no compass: why north stays at the top
                        CompassNote()
                    },
                ) }
            }
            // a Debug or Beta build's tuning panel, over everything
            TuningDoor.Panel(open = tuning, onClose = { tuning = false })
        }
    }

    /**
     * The first-time cards that want to stand: each rises only on a clear glass, and never with the introduction on
     * screen. At the apple's own open the place's card may still come once the apple has landed, where the sky chosen
     * draws something that needs a place (AppleIntro.placeCardMay); every other first-time card waits for the next open.
     */
    private fun cards() { rise(); meetRune() }
    private fun rise() {
        if (intro) return
        // Lines comes first at the open where it comes up, and Trip at its own: every other first-time card waits
        if (!AppleIntro.thisOpen) {
            if (gate.due && runes.met && !keys && Layers.clear(Layer.LINES_CARD, wanting)) { gate.rise(); if (gate.card) wanting = wanting + Layer.LINES_CARD }
            if (gate.holding) return
            if (trip.due && runes.met && !keys) { trip.rise(); if (trip.card) wanting = wanting + Layer.TRIP_CARD }
            if (trip.holding) return
        }
        val tier = sky ?: Goat.sky(GoatBook.record(book))
        if (AppleIntro.placeCardMay(AppleIntro.thisOpen, AppleIntro.showing, tier) && PlaceBook.wants(this, book) && Layers.clear(Layer.PLACE_CARD, wanting))
            wanting = wanting + Layer.PLACE_CARD
    }

    /** The glass takes its sky, its apple and its readings, and starts. */
    private fun glassOn() {
        glass.scene.tier = (sky ?: Goat.sky(GoatBook.record(book))).ordinal
        glass.scene.labels.placed = false
        notes.drop()                                            // a new sky: the next note is written afresh
        glass.apple = Knock.opened(this)
        glass.read()
        if (resumed) { glass.resume(); camera.shown(true); listen.shown(true); startHub(); fixPlace(); cards() }
    }
    private fun startHub() { hub.start { r -> hand(r) } }

    /** The readings to the glass, the widget and TalkBack's lines, the Air in the units in use (UnitsBook), and the cards' state. */
    internal fun hand(r: Readings) {
        lastSky = r
        r.units = UnitsBook.now(this).units
        glass.readings(r); Still.readings(this, r); lines = InstrumentWords.lines(this, hub.latest)
        seaState = hub.sea; toneShown = hub.tone
    }
    /** The units changed: what was last handed over, printed again. */
    private fun again() { lastSky?.let { hand(it) } }
    private fun fixPlace() { if (place.allowed()) place.fix { moved -> if (moved) { glass.read(); hub.placed() } } }

    /**
     * The declaration deleted these rows: each starts over. A row with no line here needs none: the funnel's and the
     * sky's are read again at the next open (FunnelGate), so nothing jumps under the open sheet.
     */
    internal fun forgot(ids: Set<String>) {
        if ("listen" in ids) listen.forget()
        if ("runes" in ids || "runeSeed" in ids) runes.reload()
        if ("runeSeed" in ids) { runeLater = true; meetRune() }
        if ("pressure" in ids) hub.forgot()
        if ("live" in ids) boarding.forget()
        if ("apple" in ids) glass.apple = AppleBook.opened(book)
        if ("meter" in ids) store.meterForgot()                 // the bank starts over from Play's list
        if ("review" in ids) store.reviewForgot()               // what Google Play lists is what is held again
        if ("units" in ids) again()                             // the phone's own units again
        if ("altitude" in ids) hub.altitudeChanged()            // Pressure back to the ground's height
        if ("typedPlace" in ids) TypedPlaceBook.cleared(book, place) { placed() }   // the phone's own place again
        if ("tuning" in ids) TuningDoor.forget(this)            // every switch at the build's default, in use at once
        if ("place" in ids && TypedPlaceBook.seat(book, System.currentTimeMillis())) hub.placed()   // a typed place still stands: it is the place
        gate.forgot(ids); if ("linesMet" in ids) wanting = wanting - Layer.LINES_CARD
        trip.forgot(ids)
        notes.drop()                                            // nothing written from a record now deleted stands
        glass.read()
    }

    override fun onResume() {
        super.onResume(); resumed = true
        TransitGate.front = true; TransitNotices.of(this).refresh()
        if (risk) { store.resume(); boarding.sync(store.access, store.banked) }
        look.start(); inks()
        if (risk && sky != null && (!intro || under)) { glass.apple = Knock.opened(this); glass.resume(); camera.shown(true); listen.shown(true); startHub(); fixPlace(); cards() }
    }
    override fun onPause() { resumed = false; meetRune(); TransitGate.front = false; TransitNotices.of(this).refresh(); camera.shown(false); Knock.left(this); listen.shown(false); look.stop(); hub.stop(); place.cancel(); glass.pause(); super.onPause() }
    override fun onStart() {
        super.onStart()
        // back after leaving the screen: an open, unless a gate's own screen is up (its share sheet covered it)
        if (away && ::gate.isInitialized && !gate.open && trip.screen == null) opened()
        away = false
        // the sky as the records stand at this open (the declaration may have deleted it): null, and nothing of the glass starts
        if (::book.isInitialized) sky = FunnelBook.sky(book)
    }
    override fun onStop() { away = true; AppleIntro.thisOpen = false; AppleIntro.showing = false; appleOpen = false; super.onStop() }
    override fun onDestroy() { store.end(); super.onDestroy() }
}

/**
 * The order of the first open, as core's Funnel.step has it: the risk screen; the general introduction; the fares
 * until a pass is held; the funnel until it is finished or skipped; then the glass (the apple's introduction is the
 * glass's own first screen). Nothing is for sale before the risk screen, and nothing of the glass is composed before
 * the funnel's end.
 *
 * @param risk the risk screen has been accepted. @param boarded a pass is held (FareGate.boarded).
 * @param onSky the sky the glass stands at, or null while the funnel shows (FunnelGate).
 * @param weather the foot of the funnel's Weather sheet, if anything.
 */
@Composable
internal fun FirstOpen(
    risk: Boolean,
    boarded: Boolean,
    onSky: (GoatTier?) -> Unit,
    weather: (@Composable ColumnScope.() -> Unit)? = null,
    riskScreen: @Composable () -> Unit,
    fares: @Composable () -> Unit,
    glass: @Composable () -> Unit,
) {
    if (!risk) riskScreen()
    else FunnelIntroGate {
        if (!boarded) fares()
        else FunnelGate(onSky = onSky, weather = weather) { glass() }
    }
}
