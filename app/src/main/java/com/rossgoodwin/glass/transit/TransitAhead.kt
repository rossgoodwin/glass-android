package com.rossgoodwin.glass.transit

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.transit.Legends
import com.rossgoodwin.glass.core.transit.Picture
import com.rossgoodwin.glass.core.transit.PictureDust
import com.rossgoodwin.glass.draw.PictCanvas
import com.rossgoodwin.glass.draw.PictFaces
import kotlin.math.max
import kotlin.math.min

/*
 * Trip's view ahead on screen: core's Picture drawn each frame on a hardware canvas, in a view of its own, at the
 * display's own rate. Each frame works the flight forward to now and draws it from where the craft is.
 *
 * The picture is made and drawn on the main thread, as the iOS app makes it; the belt's dust (six thousand orbits)
 * is worked out away from it, and the frame draws the dust it has. A finger dragged on the view is the stick while
 * the hand has the craft.
 */
@SuppressLint("ViewConstructor")
class TransitAheadView(context: Context, val deck: TransitDeck) : View(context) {
    private val player = PictCanvas.Player(PictFaces.of(context))
    private val legends: Legends = TransitWords.legends(context)
    private val look = Look()
    private val ground = PictCanvas.color(look.ground)
    private val options = Picture.Options()
    /** Room at each edge for what the phone puts there, dp: left, top, right, bottom. */
    var insets = floatArrayOf(0f, 0f, 0f, 0f)
    /** Glass is in front: the frames run. */
    var running = false
        set(v) { if (field != v) { field = v; if (v) postInvalidateOnAnimation() } }
    private var dust: PictureDust? = null
    private var making = false
    private val clock = TransitClockLog()
    private var downX = 0f
    private var downY = 0f

    init {
        deck.rotation = { display?.rotation ?: 0 }
        // a picture, with nothing of its own to press: TalkBack passes over it to the controls that stand on it
        // (a touch still reaches onTouchEvent, which takes every one)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Asks for the dust again when it is due (PictureDust.stale). */
    private fun refreshDust(now: Double) {
        if (making || dust?.stale(now, deck.flight.craft.at) == false) return
        making = true
        TransitWork.run({ PictureDust(now) }) { dust = it; making = false }
    }

    override fun onDraw(canvas: Canvas) {
        val k = resources.displayMetrics.density
        if (width <= 0 || height <= 0) return
        val t0 = SystemClock.elapsedRealtimeNanos()
        // a kept flight still being flown on to now is drawn as it was kept
        val now = if (deck.catching) deck.flight.craft.t else deck.now
        val events = deck.frame()
        if (events.isNotEmpty()) clock.say(events)
        options.look = look
        options.left = insets[0].toDouble(); options.top = insets[1].toDouble(); options.right = insets[2].toDouble(); options.bottom = insets[3].toDouble()
        options.began = deck.began
        refreshDust(now)
        options.dust = dust
        // the hum follows the craft, and the display moves to the radio's figures
        options.levels = deck.radio?.frame(deck.flight)
        val g = Picture.draw(deck.flight, deck.sky, (width / k).toDouble(), (height / k).toDouble(), now, legends, options)
        val t1 = SystemClock.elapsedRealtimeNanos()
        canvas.drawColor(ground)
        canvas.save()
        canvas.scale(k, k)
        player.draw(canvas, g.ops)
        canvas.restore()
        clock.frame(t1 - t0, SystemClock.elapsedRealtimeNanos() - t1, g.ops.size)
        if (running) postInvalidateOnAnimation()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; if (deck.hand) deck.finger = 0.0 to 0.0 }
            MotionEvent.ACTION_MOVE -> if (deck.hand) {
                val full = FINGER * resources.displayMetrics.density
                fun k(x: Float): Double = max(-1.0, min(1.0, (x / full).toDouble()))
                // a finger drawn down pulls the nose up, as a stick does
                deck.finger = k(e.y - downY) to k(e.x - downX)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> deck.finger = null
        }
        return true
    }

    companion object {
        /** The finger's drag that is a full deflection, dp. */
        const val FINGER = 110f
    }
}

/** In a debug run: the frame's time every 240 frames (transit.frametime), each event as it happens (transit.log). */
class TransitClockLog {
    private val picture = ArrayList<Long>(); private val drawn = ArrayList<Long>()

    fun say(events: List<Any>) { if (TransitFlags.log) for (e in events) Log.i("TRANSIT", e.toString()) }

    fun frame(p: Long, d: Long, ops: Int) {
        if (!TransitFlags.frametime) return
        picture.add(p); drawn.add(d)
        if (picture.size < 240) return
        fun f(name: String, x: List<Long>): String {
            val s = x.sorted(); val mean = x.sum() / 1e6 / x.size; val p95 = s[min(s.size - 1, (s.size * 0.95).toInt())] / 1e6
            return "%s %.2f/%.2f/%.2f".format(java.util.Locale.US, name, mean, p95, s.last() / 1e6)
        }
        Log.i("TRANSIT", "TRANSIT-FRAME ms mean/p95/max: ${f("picture", picture)}  ${f("draw", drawn)}  | $ops ops")
        picture.clear(); drawn.clear()
    }
}

/** The display's own line color, for what stands over the view. */
val TransitInk = Color(0xFFD9CDB8)

/** A control over the view ahead: a dark pill with the display's ink, a full finger high. */
@Composable
fun TransitChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, prominent: Boolean = false, lead: (@Composable () -> Unit)? = null) {
    Row(
        modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).clip(CircleShape)
            .background(if (prominent) TransitInk.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.55f))
            .border(1.dp, TransitInk.copy(alpha = if (prominent) 0f else 0.46f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        lead?.invoke()
        Text(text, color = if (prominent) Color.Black else TransitInk, fontFamily = FontFamily.Monospace, maxLines = 1,
            // the line's height with the size: the theme's own is in sp and would go on growing
            fontSize = transitChipSize(LocalDensity.current.fontScale).sp, lineHeight = (transitChipSize(LocalDensity.current.fontScale) * 1.4f).sp)
    }
}

/** The most a control's words over the view grow with the phone's text size. The controls stand at fixed places
 *  round the display, a finger apart, so past this they would stand on each other; the display's own figures
 *  don't grow at all. */
const val TRANSIT_CHIP_GROWS = 1.3f

/** A control's text size in sp for the phone's text scale: 14 as it looks at a scale of one, growing to
 *  TRANSIT_CHIP_GROWS times that and no further. */
fun transitChipSize(fontScale: Float): Float = if (fontScale <= 0f) 14f else 14f * min(fontScale, TRANSIT_CHIP_GROWS) / fontScale

/** A quiet line in the display's color, with the ground's color behind it so it reads over a bright body. */
@Composable
fun TransitLine(text: String, modifier: Modifier = Modifier) {
    Text(text, color = TransitInk, fontFamily = FontFamily.Monospace, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.padding(horizontal = 20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp))
}

/** Whether the phone asks for no animation. */
fun transitCalm(c: Context): Boolean =
    try { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } catch (e: Exception) { false }

/**
 * The whole screen: the view ahead edge to edge, the throttle down the right side while the hand has the craft, the
 * button that takes the controls or gives them back, and the way out. `rune` is the door's, shown on the way out so
 * it is the same mark as the way in.
 */
@Composable
fun TransitScreen(deck: TransitDeck, onClose: () -> Unit, modifier: Modifier = Modifier, rune: Rune? = null, ends: RuneEnds = RuneEnds.ANGLED, weight: Double = 1.0) {
    // a new deck (a start from the tuning panel) is a new screen
    androidx.compose.runtime.key(deck) { TransitScreenOf(deck, onClose, modifier, rune, ends, weight) }
}

@Composable
private fun TransitScreenOf(deck: TransitDeck, onClose: () -> Unit, modifier: Modifier, rune: Rune?, ends: RuneEnds, weight: Double) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var front by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val calm = remember { transitCalm(context) }
    val radio = remember(deck) { TransitRadio(context).also { it.still = calm } }

    DisposableEffect(owner, deck) {
        TransitCertificatePdf.sweep(context)
        val watch = LifecycleEventObserver { _, _ ->
            val now = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (front && !now) deck.left()   // Glass leaves the front: the autopilot has the craft, and the flight is kept
            front = now
            radio.showing(now)
        }
        owner.lifecycle.addObserver(watch)
        deck.radio = radio
        radio.showing(front)
        onDispose { owner.lifecycle.removeObserver(watch); radio.showing(false); deck.radio = null; deck.keep() }
    }
    // the phone's own bars step aside while the view is up
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    BackHandler(onBack = onClose)

    val safe = WindowInsets.safeDrawing.asPaddingValues(); val dir = LocalLayoutDirection.current
    val left = safe.calculateStartPadding(dir).let { if (dir == androidx.compose.ui.unit.LayoutDirection.Ltr) it else safe.calculateEndPadding(dir) }
    val right = safe.calculateEndPadding(dir).let { if (dir == androidx.compose.ui.unit.LayoutDirection.Ltr) it else safe.calculateStartPadding(dir) }
    val top = safe.calculateTopPadding(); val bottom = safe.calculateBottomPadding()

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).testTag("transit.screen")) {
        val tall = maxHeight > maxWidth
        AndroidView(factory = { TransitAheadView(it, deck) }, modifier = Modifier.fillMaxSize(),
            update = { v -> v.insets = floatArrayOf(left.value, top.value, right.value, bottom.value); v.running = front })
        // the cut to white at a crash, edge to edge, under the controls and the cards
        TransitFlash(deck, calm, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().padding(start = left, top = top, end = right, bottom = bottom)) {
            if (deck.hand) TransitThrottle(deck, this@BoxWithConstraints.maxHeight * 0.36f,
                // on its side it stands at the foot, clear of the height's figure on the horizon's line
                if (tall) Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).offset(y = 150.dp) else Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp))
            // the way out, below the heading tape
            TransitChip(stringResource(R.string.transit_done), onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 56.dp).testTag("transit.done"),
                lead = rune?.let { r -> { TransitMark(r, ends, weight, Modifier.size(20.dp), color = TransitInk) } })
            if (!deck.over) TransitChip(stringResource(if (deck.hand) R.string.transit_auto else R.string.transit_hand),
                onClick = { if (deck.hand) deck.back() else deck.take() },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp).testTag("transit.hand"))
            // the Plan control, an arrival's line, and the recorder when the flight is over
            TransitExtras(deck, calm, tall)
            // the card before Android's notification prompt
            TransitNoticeLayer(deck, Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
            // the radio's control and panel, and Listen's card over the view
            TransitRadioLayer(deck, radio)
            // the certificate's card at a plan's last hold, and the control that brings it back
            TransitCertificateLayer(deck, rune, ends,
                button = Modifier.align(Alignment.TopEnd).padding(end = 20.dp, top = 108.dp),
                card = Modifier.align(Alignment.Center).padding(horizontal = 20.dp).widthIn(max = 460.dp))
        }
    }
}

/** The throttle: a track down the right edge, the limit at the top. */
@Composable
fun TransitThrottle(deck: TransitDeck, tall: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.transit_throttle)
    fun set(v: Double) { deck.throttle = max(0.0, min(1.0, v)) }
    Box(
        modifier.width(64.dp).height(tall).testTag("transit.throttle")
            .semantics {
                contentDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(deck.throttle.toFloat(), 0f..1f, 9)
                setProgress { v -> set(v.toDouble()); true }
            }
            .pointerInput(Unit) { detectTapGestures { set(1.0 - it.y / size.height) } }
            .pointerInput(Unit) { detectDragGestures(onDragStart = { set(1.0 - it.y / size.height) }) { change, _ -> change.consume(); set(1.0 - change.position.y / size.height) } },
        contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.width(34.dp).height(tall).border(1.dp, TransitInk.copy(alpha = 0.46f), CircleShape))
        Box(Modifier.width(34.dp).height(maxOf(34.dp, tall * deck.throttle.toFloat())).clip(CircleShape).background(TransitInk.copy(alpha = 0.16f)))
        Box(Modifier.offset(y = -((tall - 6.dp) * deck.throttle.toFloat())).width(34.dp).height(6.dp).clip(CircleShape).background(TransitInk.copy(alpha = 0.85f)))
    }
}
