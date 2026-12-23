package com.rossgoodwin.glass

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.rossgoodwin.glass.apple.AppleBook
import com.rossgoodwin.glass.astrology.AstrologyFlags
import com.rossgoodwin.glass.astrology.AstrologySheet
import com.rossgoodwin.glass.apple.AppleIntroScreen
import com.rossgoodwin.glass.camera.CameraButton
import com.rossgoodwin.glass.camera.CameraCardHost
import com.rossgoodwin.glass.camera.CameraSky
import com.rossgoodwin.glass.feel.Knock
import com.rossgoodwin.glass.core.apple.AppleIntro
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.fares.Step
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
import com.rossgoodwin.glass.ui.GlassTheme
import com.rossgoodwin.glass.fold.FoldWatcher
import com.rossgoodwin.glass.listen.Listen
import com.rossgoodwin.glass.listen.ListenCard
import com.rossgoodwin.glass.listen.ListenNote
import com.rossgoodwin.glass.listen.ListenPaused
import com.rossgoodwin.glass.listen.ListenRow
import com.rossgoodwin.glass.look.Look
import com.rossgoodwin.glass.core.look.Mode
import com.rossgoodwin.glass.runes.RuneIntroCard
import com.rossgoodwin.glass.runes.RuneKeys
import com.rossgoodwin.glass.runes.RuneKeysPanel
import com.rossgoodwin.glass.runes.RuneLedgerScreen
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.wallpaper.openWallpaperPicker
import com.rossgoodwin.glass.widget.GlassWidgetProvider
import com.rossgoodwin.glass.widget.Still

/*
 * The app's one screen and the order things come in: the risk screen, then the fares until a pass is held, then the
 * sky test until it is first finished, then the apple's introduction the first time, then the glass at the sky the
 * test chose. Over the glass, one card at a time, by the one order in core's Layers.
 */
class MainActivity : ComponentActivity() {
    private lateinit var book: Book
    private lateinit var glass: GlassView
    private lateinit var hub: InstrumentHub
    private lateinit var place: PlaceSource
    private val store by lazy { Store(PlayBilling(this)) }
    private val boarding by lazy { BoardingPass(this) }

    private var risk by mutableStateOf(false)               // the risk screen has been accepted
    private var sky by mutableStateOf<GoatTier?>(null)      // the sky the test chose, or null: the test is due
    private var intro by mutableStateOf(false)              // the apple's introduction is due
    private var under by mutableStateOf(false)              // the glass is built under the introduction
    private lateinit var look: Look
    private lateinit var fold: FoldWatcher
    private lateinit var listen: Listen
    private lateinit var runes: RuneKeys
    private lateinit var camera: CameraSky
    private var keys by mutableStateOf(false)               // the rune keyboard is open
    private var ledger by mutableStateOf(false)
    private var settings by mutableStateOf(false)
    private var retake by mutableStateOf(false)
    private var faresSheet by mutableStateOf(false)
    private var astrology by mutableStateOf(false)          // the Astrology view is open
    private var wanting by mutableStateOf(setOf<Layer>())   // the cards that want the one place
    private var touchedAt by mutableStateOf(0L)
    private var lines by mutableStateOf(emptyList<InstrumentWords.Line>())
    private var resumed = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        book = Book.of(this)
        AstrologyFlags.apply(intent, book)   // a debug launch's record, before the glass reads it
        glass = GlassView(this, book)
        glass.onTouch = { touchedAt = System.currentTimeMillis() }
        hub = InstrumentHub(this, book); place = PlaceSource(this, book)
        GlassWidgetProvider.watch(this)
        risk = !RiskBook.of(this).mustShow()
        sky = GoatBook.record(book).sky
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
        runes.onChanged = { glass.read() }
        glass.onRune = { if (!runes.met) wanting = wanting + Layer.RUNE_CARD else keys = true }
        if (risk) boardStore()
        setContent { GlassTheme(look.brightly && !camera.on) { Flow() } }
    }

    /** Nothing reaches Play before "I understand". */
    private fun boardStore() {
        store.start()
        Store.debugMinutes(intent)?.let { store.grant(System.currentTimeMillis() + it * 60_000L) }
    }

    /** Listen's graph takes the glass's ink, as the look stands. */
    private fun inks() {
        val v = listen.visualizer
        val p = Picture.palette
        v.ink = p.cur; v.accent = p.acc; v.textA = p.textA.toFloat(); v.mono = Picture.mono
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (AstrologyFlags.apply(intent, book)) glass.read()
        Store.debugMinutes(intent)?.let { store.grant(System.currentTimeMillis() + it * 60_000L) }
    }

    @Composable private fun Flow() {
        LaunchedEffect(store.access) { boarding.sync(store.access) }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            when (Step.now(risk, store.gate)) {
                Step.RISK -> RiskScreen(onAccept = { risk = true; boardStore() })
                Step.FARES -> if (store.loaded) {
                    if (store.gate == FareGate.Ended) AndroidView(factory = { glass }, modifier = Modifier.fillMaxSize().alpha(0.28f))
                    FareScreen(store, onBoarded = {})
                }
                Step.REST -> when {
                    sky == null -> GoatScreen(onChosen = { sky = it })
                    else -> Concourse()
                }
            }
        }
    }

    /** The glass, and everything over it. */
    @Composable private fun Concourse() {
        val showGlass = !intro || under
        LaunchedEffect(showGlass, sky) { if (showGlass) glassOn() }
        Box(Modifier.fillMaxSize()) {
            if (showGlass) {
                AndroidView(factory = { glass }, modifier = Modifier.fillMaxSize().zIndex(Layers.z(Layer.GLASS)))
                InstrumentVoices(lines) { id -> InstrumentWords.frame(glass, id) }
            }
            if (intro) AppleIntroScreen(
                onWarm = { AppleIntro.thisOpen = true; under = true },
                onDone = { intro = false; cards() },
                modifier = Modifier.zIndex(Layers.z(Layer.SCREEN)).pointerInput(Unit) { detectTapGestures { } })   // no tap reaches the glass warming underneath
            else {
                // the gear's corner: it comes up with the glyphs on a touch and fades with them
                val up = System.currentTimeMillis() - touchedAt < 7000 || settings
                LaunchedEffect(touchedAt) { kotlinx.coroutines.delay(7100); touchedAt = touchedAt }
                val word = stringResource(R.string.settings_button)
                if (up || true) FilledTonalIconButton(
                    onClick = { settings = true },
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp)
                        .zIndex(Layers.z(Layer.CORNERS)).alpha(if (up) 1f else 0.35f).semantics { contentDescription = word },
                ) { Text("⚙", fontSize = 20.sp) }
                // the camera's corner, above the gear
                CameraButton(camera, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 76.dp)
                    .zIndex(Layers.z(Layer.CORNERS)).alpha(if (up || camera.on) 1f else 0.35f))
                CameraCardHost(camera, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.CAMERA_CARD)))

                when (Layers.card(wanting)) {
                    Layer.PLACE_CARD -> PlaceCard(
                        onDone = { wanting = wanting - Layer.PLACE_CARD; fixPlace(); cards() },
                        refused = !place.allowed() && PlaceBook.asked(book),
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.PLACE_CARD)))
                    Layer.RUNE_CARD -> RuneIntroCard(onDone = { wanting = wanting - Layer.RUNE_CARD }, modifier = Modifier.zIndex(Layers.z(Layer.RUNE_CARD)))
                    else -> {}
                }
                if (keys) RuneKeysPanel(onDone = { keys = false }, modifier = Modifier.zIndex(Layers.z(Layer.KEYBOARD)))
                if (ledger) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN)).background(MaterialTheme.colorScheme.background)) {
                    RuneLedgerScreen(onKeyboard = { ledger = false; keys = true }, onDone = { ledger = false })
                }
                if (listen.card) ListenCard(onDone = {}, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.LISTEN_CARD)))
                if (listen.paused) ListenPaused(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp).zIndex(Layers.z(Layer.NOTICE)))
                if (listen.note) ListenNote(Modifier.align(Alignment.Center).zIndex(Layers.z(Layer.NOTICE)))
                BoardingPassHost(boarding, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).zIndex(Layers.z(Layer.LIVE_CARD)))

                if (retake) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN)).background(MaterialTheme.colorScheme.background)) {
                    GoatScreen(onChosen = { sky = it; retake = false; glassOn() }, onClose = { retake = false })
                }
                // the Astrology view: a sheet of its own, the glass showing above it, each change drawn at once
                if (astrology) AstrologySheet(onClose = { astrology = false }, onChanged = { glass.read() })
                if (faresSheet) Box(Modifier.fillMaxSize().zIndex(Layers.z(Layer.SCREEN)).background(MaterialTheme.colorScheme.background)) {
                    androidx.activity.compose.BackHandler { faresSheet = false }
                    FareScreen(store, onBoarded = { faresSheet = false }, inSheet = true)
                }
                Box(Modifier.zIndex(Layers.z(Layer.SCREEN))) { SettingsHost(
                    open = settings, brightly = look.brightly,
                    onMode = { look.set(if (it) Mode.BRIGHTLY else Mode.DARKLY) },
                    onClose = { settings = false },
                    found = Found(core = AppleBook.taken(book) >= 6, rune = true),
                    purchasesRead = store.read,
                    onForgot = { forgot(it) },
                    extra = {
                        ListenRow(Modifier.padding(horizontal = 8.dp))
                        SettingsRow(stringResource(R.string.rune_ledger_title), onClick = { settings = false; ledger = true })
                        SettingsRow(stringResource(R.string.settings_fares), onClick = { settings = false; faresSheet = true })
                        SettingsRow(stringResource(R.string.settings_goat), onClick = { settings = false; retake = true }, note = stringResource(R.string.settings_goat_note))
                        SettingsRow(stringResource(R.string.settings_place), onClick = { settings = false; wanting = wanting + Layer.PLACE_CARD })
                        SettingsRow(stringResource(R.string.settings_astrology), onClick = { settings = false; astrology = true })
                        SettingsRow(stringResource(R.string.settings_wallpaper), onClick = { openWallpaperPicker(this@MainActivity) })
                    },
                ) }
            }
        }
    }

    /** The first-time cards that want to stand: each rises only on a clear glass, and never with the introduction. */
    private fun cards() {
        if (intro || AppleIntro.thisOpen) return
        if (PlaceBook.wants(this, book)) wanting = wanting + Layer.PLACE_CARD
    }

    /** The glass takes its sky, its apple and its readings, and starts. */
    private fun glassOn() {
        glass.scene.tier = (sky ?: Goat.sky(GoatBook.record(book))).ordinal
        glass.scene.labels.placed = false
        glass.apple = Knock.opened(this)
        glass.read()
        if (resumed) { glass.resume(); camera.shown(true); listen.shown(true); startHub(); fixPlace(); cards() }
    }
    private fun startHub() {
        hub.start { r -> glass.readings(r); Still.readings(this, r); lines = InstrumentWords.lines(this, hub.latest) }
    }
    private fun fixPlace() { if (place.allowed()) place.fix { moved -> if (moved) { glass.read(); hub.placed() } } }

    /** The declaration deleted these rows: each starts over. */
    private fun forgot(ids: Set<String>) {
        if ("listen" in ids) listen.forget()
        if ("runes" in ids || "runeSeed" in ids) runes.reload()
        if ("pressure" in ids) hub.forgot()
        if ("live" in ids) boarding.forget()
        if ("sky" in ids) { sky = null }
        if ("apple" in ids) glass.apple = AppleBook.opened(book)
        glass.read()
    }

    override fun onResume() {
        super.onResume(); resumed = true
        if (risk) { store.resume(); boarding.sync(store.access) }
        look.start(); inks()
        if (risk && sky != null && (!intro || under)) { glass.apple = Knock.opened(this); glass.resume(); camera.shown(true); listen.shown(true); startHub(); fixPlace(); cards() }
    }
    override fun onPause() { resumed = false; camera.shown(false); Knock.left(this); listen.shown(false); look.stop(); hub.stop(); place.cancel(); glass.pause(); super.onPause() }
    override fun onStop() { AppleIntro.thisOpen = false; super.onStop() }
    override fun onDestroy() { store.end(); super.onDestroy() }
}
