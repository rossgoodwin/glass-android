package com.rossgoodwin.glass.camera

import android.Manifest
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.sky.Lens
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.ui.GlassTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/*
 * The camera sky on a made-up phone, with a stand-in for the camera itself: what a press does before and after
 * Android's answer, that the camera stops when the glass leaves and never comes back by itself, the fade and the last
 * picture's going, the card's words and buttons as TalkBack meets them, and that nothing in the camera's code could
 * take a picture further than the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h6000dp")
class CameraSkyTest {
    private class FakeCam : Lens.Cam {
        var open = 0; var closed = 0; var dropped = 0; var isOpen = false
        override fun open(rear: Boolean) { assertTrue("the back camera", rear); open++; isOpen = true }
        override fun close() { closed++; isOpen = false }
        override fun drop() { dropped++ }
    }

    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val book get() = Book.of(activity)
    private val cam = FakeCam()
    private val scene = Scene(null, null)
    private var frames = 0
    private val said = ArrayList<String>()
    private lateinit var sky: CameraSky

    @Before fun start() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        book.prefs.edit().clear().commit()
        shadowOf(activity.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, true)
        sky = CameraSky(activity, scene, { frames++ }, { said.add(it) }, book, cam)
        sky.shown(true)
    }

    /**
     * The camera sky's state is Compose's (the button and the card read it), so a test that changes it leaves Compose a
     * message on the main thread. Each test runs it out, or the next screen composed in this run would never hear of
     * a change.
     */
    @After fun drain() { settle() }

    private fun allow() = shadowOf(activity.application).grantPermissions(Manifest.permission.CAMERA)

    // ---------------------------------------------------------------- the press

    @Test fun theSceneGetsItsLens() { assertSame(sky.lens, scene.lens) }

    @Test fun theFirstPressBringsTheCardAndStartsNoCamera() {
        sky.pressed(activity)
        assertEquals(CameraCardKind.ASK, sky.card)
        assertFalse(sky.on); assertEquals(0, cam.open)
        assertFalse("the card alone keeps nothing", CameraBook.asked(book))
    }

    @Test fun allowedThePressTurnsItOnAndTheNextTurnsItOff() {
        allow()
        sky.pressed(activity)
        assertNull(sky.card); assertTrue(sky.on); assertTrue(cam.isOpen); assertTrue(scene.lens!!.on)
        sky.pressed(activity)
        assertFalse(sky.on); assertFalse(cam.isOpen); assertFalse(scene.lens!!.on)
    }

    @Test fun androidsYesTurnsItOnAndKeepsThatItAsked() {
        sky.pressed(activity)
        allow(); sky.answered(true, activity)
        assertNull(sky.card); assertTrue(sky.on); assertTrue(CameraBook.asked(book))
    }

    @Test fun aYesWhileThePromptCoversTheGlassTurnsItOnWhenTheGlassIsBack() {
        sky.pressed(activity)
        sky.shown(false)                      // Android's prompt is in front
        allow(); sky.answered(true, activity)
        assertFalse(cam.isOpen)
        sky.shown(true)
        assertTrue(sky.on); assertTrue(cam.isOpen)
        // only that once: leaving and coming back again starts nothing
        sky.shown(false); sky.shown(true)
        assertFalse(sky.on); assertFalse(cam.isOpen)
    }

    @Test fun aLastingNoBringsTheCardForSettingsNowAndOnEveryLaterPress() {
        sky.pressed(activity)
        sky.answered(false, activity)         // Robolectric's Android gives no reason to ask again: a lasting no
        assertEquals(CameraCardKind.REFUSED, sky.card)
        sky.card = null
        sky.pressed(activity)
        assertEquals(CameraCardKind.REFUSED, sky.card)
        assertEquals(0, cam.open)
        // the record deleted on the declaration: the first card again
        sky.card = null; sky.forget()
        sky.pressed(activity)
        assertEquals(CameraCardKind.ASK, sky.card)
    }

    @Test fun aNoThatStillLetsTheAppAskClosesTheCardAndTheNextPressAsksAgain() {
        sky.pressed(activity)
        shadowOf(activity.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, true)
        sky.answered(false, activity)
        assertNull(sky.card); assertFalse(sky.on)
        sky.pressed(activity)
        assertEquals(CameraCardKind.ASK, sky.card)
    }

    // ---------------------------------------------------------------- leaving, failing

    @Test fun itStopsWhenTheGlassLeavesAndDoesNotComeBackByItself() {
        allow(); sky.pressed(activity)
        sky.shown(false)
        assertFalse(sky.on); assertFalse(cam.isOpen)
        assertTrue("the last picture goes at once, off the screen", cam.dropped > 0)
        sky.shown(true)
        assertFalse(sky.on); assertEquals(1, cam.open)
    }

    @Test fun offTheScreenAPressStartsNothing() {
        allow(); sky.shown(false)
        sky.pressed(activity)
        assertFalse(cam.isOpen)
    }

    @Test fun noCameraComingThroughSaysSoOnceAndTurnsItOff() {
        allow(); sky.pressed(activity)
        val failed = CameraSky::class.java.getDeclaredMethod("failed").apply { isAccessible = true }
        failed.invoke(sky)
        assertFalse(sky.on); assertFalse(cam.isOpen)
        val words = activity.getString(R.string.camera_failed)
        assertEquals(words, scene.lens!!.msg)
        assertEquals(listOf(words), said)
        assertTrue(sky.moving())
        failed.invoke(sky)
        assertEquals("only while on", 1, said.size)
    }

    // ---------------------------------------------------------------- the fade (Lens on a clock of its own)

    @Test fun thePictureFadesInFromTheFirstOneAndTheLastGoesOnceFadedOut() {
        var now = 0L
        val c = FakeCam(); val L = Lens(c) { now }
        assertEquals(0f, L.glassA(0)); assertFalse(L.showing)
        L.start(); now = 1000
        assertEquals("nothing shows before a picture", 0f, L.glassA(now)); assertTrue(L.on)
        L.frame()
        now = 3000; assertEquals(0.5f, L.glassA(now), 1e-6f)
        now = 5000; assertEquals(1f, L.glassA(now), 1e-6f); assertFalse(L.moving(now))
        now = 10000; L.stop()
        assertFalse(L.on); assertTrue("the last picture still shows", L.showing); assertEquals(0, c.dropped)
        now = 12000; assertEquals(0.5f, L.glassA(now), 1e-6f); assertTrue(L.moving(now))
        now = 14000; assertEquals(0f, L.glassA(now), 1e-6f)
        assertEquals("faded out, the last picture is dropped", 1, c.dropped); assertFalse(L.showing); assertFalse(L.moving(now))
        L.glassA(15000); assertEquals(1, c.dropped)
        // the words: in over 1.1 seconds, shown 3.5, out over 1.1, then gone
        now = 20000; L.say("words")
        assertEquals(1f, L.msgA(21100), 1e-6f); assertEquals(1f, L.msgA(23500), 1e-6f)
        assertEquals(0f, L.msgA(24600), 1e-6f); assertNull(L.msg)
    }

    // ---------------------------------------------------------------- the button and the card

    private fun settle() { repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun nodes(): List<SemanticsNode> = roots(activity.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun SemanticsNode.words(): String =
        (config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "") +
            (config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "")
    private fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
    private fun List<SemanticsNode>.tagged(tag: String) = firstOrNull { it.tag() == tag } ?: throw AssertionError("nothing tagged $tag among ${mapNotNull { it.tag() }}")
    private fun SemanticsNode.press() { assertTrue(config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()); settle() }
    private fun string(id: Int) = activity.getString(id)

    @Test fun theButtonSaysWhatItIsAndWhetherItIsOnAndThePressBringsTheCard() {
        activity.setContent { GlassTheme { CameraButton(sky); CameraCardHost(sky) } }; settle()
        val b = nodes().tagged("camera.button")
        assertEquals(string(R.string.camera_button), b.words())
        assertEquals(string(R.string.camera_off), b.config.getOrNull(SemanticsProperties.StateDescription))
        b.press()
        // before Android's prompt: the line, the fold, and one button
        val all = nodes().map { it.words() }
        assertTrue(all.contains(string(R.string.camera_card_title)))
        assertTrue(all.contains(string(R.string.camera_card_line)))
        assertTrue(all.contains(string(R.string.camera_card_ask)))
        assertFalse("a no is said in Android's own prompt", all.contains(string(R.string.camera_card_not)))
        assertFalse(all.contains(string(R.string.camera_card_account)))
        nodes().tagged("camera.more").press()
        assertTrue(nodes().map { it.words() }.contains(string(R.string.camera_card_account)))
        // on: the button says so
        sky.card = null; allow(); sky.pressed(activity); settle()
        assertEquals(string(R.string.camera_on), nodes().tagged("camera.button").config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test fun theCardForSettingsKeepsItsNotNow() {
        sky.card = CameraCardKind.REFUSED
        activity.setContent { GlassTheme { CameraCardHost(sky) } }; settle()
        val all = nodes().map { it.words() }
        assertTrue(all.contains(string(R.string.camera_refused)))
        assertTrue(all.contains(string(R.string.camera_refused_open)))
        nodes().tagged("camera.not").press()
        assertNull(sky.card)
        assertTrue(nodes().none { it.tag() == "card.camera" })
    }

    @Test fun aPhoneWithNoCameraIsOfferedNoButton() {
        shadowOf(activity.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, false)
        val none = CameraSky(activity, Scene(null, null), {}, {}, book, FakeCam())
        assertFalse(none.offered)
        activity.setContent { GlassTheme { CameraButton(none) } }; settle()
        assertTrue(nodes().none { it.tag() == "camera.button" })
    }

    @Test fun theWordsNameNoOtherMakersPhone() {
        for (id in listOf(R.string.camera_card_line, R.string.camera_card_account, R.string.camera_refused, R.string.camera_failed,
            R.string.declaration_cameraAsked, R.string.declaration_cameraAsked_drives, R.string.declaration_cameraAsked_after))
            for (no in listOf("iPhone", "Apple", "iOS", "Siri", "VoiceOver")) assertFalse("\"${string(id)}\" names $no", string(id).contains(no))
    }

    // ---------------------------------------------------------------- the picture goes no further than the screen

    /** Every way a camera's picture could go further than the screen: a photo, a movie, a file, a writer, the gallery. */
    private val pictureOut = listOf(
        "ImageCapture", "VideoCapture", "Recorder", "MediaRecorder", "MediaMuxer", "MediaCodec", "ImageWriter", "MediaStore",
        "FileOutputStream", "openFileOutput", ".compress(", "ACTION_IMAGE_CAPTURE", "ACTION_VIDEO_CAPTURE", "ACTION_SEND",
        "HttpURLConnection", "Socket", "ContentResolver", "putString(", "Preview.Builder",
    )

    @Test fun nothingInTheCamerasCodeTakesAPictureFurtherThanTheScreen() {
        val files = listOf("src/main/java/com/rossgoodwin/glass/sky/Camera.kt") +
            File("src/main/java/com/rossgoodwin/glass/camera").listFiles()!!.map { it.path }
        assertTrue(files.size >= 3)
        for (f in files) {
            val code = File(f).readLines().filterNot { it.trim().startsWith("*") || it.trim().startsWith("/*") || it.trim().startsWith("//") || it.startsWith("import ") }.joinToString("\n")
            for (api in pictureOut) assertFalse("$f names $api: the camera's picture goes no further than the screen", code.contains(api))
        }
        // the one use case is image analysis, and the one record is a flag
        val cam = File("src/main/java/com/rossgoodwin/glass/sky/Camera.kt").readText()
        assertTrue(cam.contains("ImageAnalysis.Builder()"))
        assertEquals("one use case bound", 1, Regex("bindToLifecycle\\(").findAll(cam).count())
        assertEquals("camera.asked", CameraBook.ASKED)
    }

    @Test fun aPhoneWithNoCameraStillInstalls() {
        val m = File("src/main/AndroidManifest.xml").readText()
        assertTrue(m.contains("<uses-permission android:name=\"android.permission.CAMERA\" />"))
        assertTrue(m.contains("<uses-feature android:name=\"android.hardware.camera\" android:required=\"false\" />"))
        assertTrue(m.contains("<uses-feature android:name=\"android.hardware.camera.any\" android:required=\"false\" />"))
    }
}
