package com.rossgoodwin.glass.lines

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.lines.LinesNote
import com.rossgoodwin.glass.core.lines.LinesPrint
import com.rossgoodwin.glass.core.lines.LinesStory
import com.rossgoodwin.glass.core.lines.LinesTally
import com.rossgoodwin.glass.core.listen.ListenRules
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.listen.Listen
import com.rossgoodwin.glass.listen.ListenCard
import com.rossgoodwin.glass.listen.ListenNote
import com.rossgoodwin.glass.listen.ListenPaused
import com.rossgoodwin.glass.runes.RuneFace
import com.rossgoodwin.glass.sky.Picture
import kotlinx.coroutines.launch

/*
 * Lines' screen, from the page, in Glass's own look (the palette's ground and ink) and with the phone's text size on
 * every word:
 *
 *   the head      the door's rune, the kicker, "Lines", the lede, "Skip to the question"
 *   the fable     story.json's pages, the question set apart in italic
 *   the old road  "The old road" and how it goes (lines_how)
 *   the print     the frame (LinesPrintView), the passage, the two answers with their small pictures; at the end the
 *                 camera's question, its reading, and the shutter: the flash, and "Keep the picture" through
 *                 Android's share sheet (LinesShot); "Start this walk over" under it
 *   the tree      LinesTreeView, the hand on it, and the table beside it (LinesTally): this fork, walks finished, ways
 *                 found, and the real tree, whose working opens on a tap; "Cut the tree down…", asked first
 *   the note      "What this is and isn't", story.json's paragraphs with some in the app's own words
 *                 (lines_note_pN), every figure opening its working as the page's buttons do
 *
 * Listen: its button at the top, the glass's own (the same two choices, N. Hell's music or the microphone, the same
 * card first), and what it plays moves the frame and the tree (LinesListen).
 *
 * Nothing here opens a web page: a link in the story's note is read as its words alone.
 */
object LinesScreenRules {
    /** Notes the app tells in its own words, by paragraph (lines_note_pN). */
    val ownNotes: Set<Int> = setOf(1, 2, 3, 6, 7, 10, 11)

    /** The app's own words for paragraph i, by its resource. */
    fun ownNote(i: Int): Int? = when (i) {
        1 -> R.string.lines_note_p1; 2 -> R.string.lines_note_p2; 3 -> R.string.lines_note_p3; 6 -> R.string.lines_note_p6
        7 -> R.string.lines_note_p7; 10 -> R.string.lines_note_p10; 11 -> R.string.lines_note_p11
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinesScreen(
    host: LinesWalkHost,
    door: Rune?,
    ends: RuneEnds,
    weight: Double,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    listen: Listen = Listen.of(LocalContext.current),
    ground: Color = Color(Picture.palette.ground),
    ink: Color = MaterialTheme.colorScheme.onBackground,
    line: Color = Color(Picture.palette.cur),
) {
    val context = LocalContext.current
    val story = host.story
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val still = host.still
    var roadY by remember { mutableFloatStateOf(0f) }
    var noteY by remember { mutableFloatStateOf(0f) }
    var figure by remember { mutableStateOf<LinesNote.Figure?>(null) }
    var cutting by remember { mutableStateOf(false) }
    val flash = remember { Animatable(0f) }
    val large = LocalDensity.current.fontScale >= 1.5f

    fun go(y: Float) { scope.launch { if (still) scroll.scrollTo(y.toInt()) else scroll.animateScrollTo(y.toInt(), tween(600)) } }

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { host.listen(listen) }
    LaunchedEffect(host.turns) { if (host.then == LinesPrint.Then.NOTE) go(noteY) }
    LaunchedEffect(host.flashes) {
        if (host.flashes > 0 && !still) { flash.snapTo(0.95f); flash.animateTo(0f, tween(620)) }
    }

    val serif = TextStyle(fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 25.sp)
    val small = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)

    @Composable fun heading(s: String) = Text(s.uppercase(), style = small, letterSpacing = 1.8.sp, color = ink.copy(alpha = 0.7f), modifier = Modifier.semantics { heading() })
    @Composable fun rule(a: Float = 0.18f) = Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = a)))

    CompositionLocalProvider(LocalContentColor provides ink) {
        Box(modifier.fillMaxSize().background(ground)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                // the top: Listen, and Done
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    LinesListenButton(listen, ink)
                    TextButton(onClick = onClose) { Text(stringResource(R.string.lines_done), color = ink) }
                }
                Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 56.dp).navigationBarsPadding()) {
                        // ---------------------------------------------------------------- the head and the fable
                        Spacer(Modifier.height(12.dp))
                        if (door != null) {
                            RuneFace(door, ends, weight, Modifier.size(56.dp).clearAndSetSemantics {}, color = line.copy(alpha = 0.9f))
                            Spacer(Modifier.height(20.dp))
                        }
                        Text(stringResource(R.string.lines_kicker).uppercase(), fontSize = 12.sp, letterSpacing = 1.6.sp, color = ink.copy(alpha = 0.7f))
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(R.string.lines_title), fontFamily = FontFamily.Serif, fontSize = 34.sp, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(14.dp))
                        Text(stringResource(R.string.lines_lede), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 20.sp, lineHeight = 27.sp, color = ink.copy(alpha = 0.8f))
                        Spacer(Modifier.height(18.dp))
                        Text(stringResource(R.string.lines_skip), fontSize = 13.sp, textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable(role = Role.Button) { go(roadY) }.padding(vertical = 8.dp))

                        Spacer(Modifier.height(28.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            for (p in story.fable) when (p) {
                                is LinesStory.Fable.P -> Text(p.text, style = serif)
                                is LinesStory.Fable.Q -> Text(p.text, style = serif, fontStyle = FontStyle.Italic)
                            }
                        }

                        // ---------------------------------------------------------------- the old road
                        Spacer(Modifier.height(44.dp).onGloballyPositioned { roadY = it.positionInParent().y })
                        heading(story.howTitle)
                        Spacer(Modifier.height(14.dp))
                        Text(stringResource(R.string.lines_how), style = serif)

                        // ---------------------------------------------------------------- the print
                        Spacer(Modifier.height(24.dp))
                        val P = host.print
                        host.turns   // the print's words are read again at every answer
                        Surface(color = MaterialTheme.colorScheme.surface, contentColor = ink, shape = RoundedCornerShape(6.dp), modifier = Modifier.shadow(14.dp, RoundedCornerShape(6.dp))) {
                            Column(Modifier.padding(16.dp)) {
                                Box {
                                    LinesPrintView(host, ground, line, Modifier.fillMaxWidth().border(1.dp, ink.copy(alpha = 0.22f), RoundedCornerShape(2.dp)))
                                    if (flash.value > 0f) Box(Modifier.matchParentSize().alpha(flash.value).background(Color.White))
                                }
                                Text(P.say, style = serif, lineHeight = 26.sp, modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp).padding(top = 18.dp, start = 2.dp, end = 2.dp))
                                rule(0.13f)
                                val done = P.phase == LinesPrint.Phase.DONE && P.verdict?.ok == true && P.verdict?.pressed == true
                                val shot = host.shot
                                val first: @Composable (Modifier) -> Unit = { m ->
                                    if (done) {
                                        if (shot != null) AnswerFace(P.labelA, line, m.clickable(role = Role.Button) { LinesShot.share(context, shot) })
                                        else AnswerFace(P.labelA, line, m.alpha(0.4f))
                                    } else AnswerFace(P.labelA, line, m.clickable(role = Role.Button) { host.choose('a') })
                                }
                                val second: @Composable (Modifier) -> Unit = { m -> AnswerFace(P.labelB, line, m.clickable(role = Role.Button) { host.choose('b') }) }
                                if (large) Column {
                                    first(Modifier.fillMaxWidth())
                                    rule(0.14f)
                                    second(Modifier.fillMaxWidth())
                                } else Row(Modifier.height(IntrinsicSize.Min)) {
                                    first(Modifier.weight(1f).fillMaxHeight())
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(ink.copy(alpha = 0.14f)))
                                    second(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(story.ui["over"] ?: "", style = small, textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable(role = Role.Button) { host.over() }.padding(vertical = 8.dp))

                        // ---------------------------------------------------------------- the tree and the table
                        Spacer(Modifier.height(40.dp))
                        heading(story.ui["tree"] ?: "")
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            LinesTreeView(host, line, { scroll.value / density.density.toDouble() }, Modifier.widthIn(max = 260.dp).fillMaxWidth())
                        }
                        Spacer(Modifier.height(22.dp))
                        heading(story.ui["sofar"] ?: "")
                        Spacer(Modifier.height(10.dp))
                        val t = LinesTally(host.record, story.tree, host.tags)
                        TallyRow(story.ui["fork"], t.fork, ink, large)
                        TallyRow(story.ui["walks"], t.walks, ink, large)
                        TallyRow(story.ui["found"], t.found + " " + t.all, ink, true)
                        val working = stringResource(R.string.lines_working); val realSay = stringResource(R.string.lines_real_say)
                        TallyRow(story.ui["real"], t.pct, ink, large, underlined = true, modifier = Modifier.clickable(onClickLabel = working, role = Role.Button) {
                            figure = LinesNote.Figure("real", t.pct, LinesNote.figure("real", story, mapOf("st-run" to t.run, "st-pct" to t.pct))?.rows ?: emptyList(), realSay, "")
                        })
                        rule()
                        Spacer(Modifier.height(22.dp))
                        Text(story.ui["clear"] ?: "", style = small, textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable(role = Role.Button) { cutting = true }.padding(vertical = 8.dp))

                        // ---------------------------------------------------------------- the note
                        Spacer(Modifier.height(52.dp).onGloballyPositioned { noteY = it.positionInParent().y })
                        rule()
                        Spacer(Modifier.height(24.dp))
                        heading(story.noteTitle)
                        story.note.forEachIndexed { i, runs ->
                            val own = LinesScreenRules.ownNote(i)
                            val text = if (own != null) stringResource(own) else LinesNote.text(runs)
                            Spacer(Modifier.height(16.dp))
                            NoteParagraph(text, story, serif.copy(color = ink)) { figure = it }
                        }
                    }
                }
            }

            // Listen's card and its lines, as on the glass, over Lines
            if (listen.card) ListenCard(onDone = {}, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp, start = 16.dp, end = 16.dp))
            if (listen.note) ListenNote(Modifier.align(Alignment.Center))
            if (listen.paused) Surface(color = ground.copy(alpha = 0.9f), shape = RoundedCornerShape(22.dp), modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp)) {
                ListenPaused(Modifier.padding(vertical = 14.dp, horizontal = 22.dp))
            }
        }
    }

    figure?.let { f ->
        ModalBottomSheet(onDismissRequest = { figure = null }, containerColor = ground, contentColor = ink) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (f.shown.isNotEmpty()) Text(f.shown, fontSize = 20.sp)
                Text(f.say, style = serif)
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (r in f.rows) Text(r, fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
        }
    }

    if (cutting) AlertDialog(
        onDismissRequest = { cutting = false },
        title = { Text(stringResource(R.string.lines_clear_title)) },
        text = { Text(stringResource(R.string.lines_clear_line)) },
        confirmButton = { TextButton(onClick = { cutting = false; host.clear() }) { Text(stringResource(R.string.lines_clear_yes), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { cutting = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun AnswerFace(l: LinesPrint.Label, ink: Color, modifier: Modifier = Modifier) {
    Column(modifier.heightIn(min = 88.dp).padding(vertical = 10.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        if (l.pics.isNotEmpty()) Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in l.pics) LinesSmallPicture(k, ink, Modifier.size(24.dp))
        }
        Text(l.text.uppercase(), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 1.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TallyRow(label: String?, value: String, ink: Color, stack: Boolean, modifier: Modifier = Modifier, underlined: Boolean = false) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.18f)))
        val deco = if (underlined) TextDecoration.Underline else null
        if (stack) Column(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label ?: "", fontSize = 15.sp, color = ink.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth())
            Text(value, fontSize = 15.sp, textAlign = TextAlign.End, textDecoration = deco)
        } else Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Text(label ?: "", fontSize = 15.sp, color = ink.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
            Text(value, fontSize = 15.sp, textAlign = TextAlign.End, textDecoration = deco)
        }
    }
}

/** A paragraph's words, each figure a figure to tap (the screen itself answers it, never a web page). */
@Composable
private fun NoteParagraph(text: String, story: LinesStory, style: TextStyle, onFigure: (LinesNote.Figure) -> Unit) {
    val figures = ArrayList<Triple<Int, Int, LinesNote.Figure>>()
    val words: AnnotatedString = buildAnnotatedString {
        for (piece in LinesNote.pieces(text)) when (piece) {
            is LinesNote.Piece.Text -> append(piece.text)
            is LinesNote.Piece.Fig -> {
                val f = LinesNote.figure(piece.name, story) ?: continue
                val from = length
                pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                append(f.shown.replace(" ", " "))
                pop()
                figures.add(Triple(from, length, f))
                append(f.after)
            }
        }
    }
    if (figures.isEmpty()) Text(words, style = style)
    else @Suppress("DEPRECATION") ClickableText(words, style = style) { at -> figures.firstOrNull { at >= it.first && at < it.second }?.let { onFigure(it.third) } }
}

/** Listen's button at the top of Lines: the glass's choices and words. On: a press turns it off. Off: a press offers
 *  the two sources. */
@Composable
fun LinesListenButton(listen: Listen, ink: Color, modifier: Modifier = Modifier) {
    val on = listen.on
    val says = stringResource(if (on) R.string.listen_on else R.string.listen_off)
    var choosing by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { if (on) listen.press() else choosing = true }, modifier = Modifier.semantics { stateDescription = says }) {
            Text(stringResource(R.string.listen_button), color = ink, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (on) TextDecoration.Underline else null)
        }
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.listen_songs)) }, onClick = { choosing = false; listen.press(ListenRules.Source.SONGS) })
            DropdownMenuItem(text = { Text(stringResource(R.string.listen_room)) }, onClick = { choosing = false; listen.press(ListenRules.Source.ROOM) })
        }
    }
}
