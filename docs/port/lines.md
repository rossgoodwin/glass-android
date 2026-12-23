# Lines, the story gate: what was ported, and from where

From Glass for iOS at `8dd2a28`.

**The story is kept outside this repository.** Lines is a story, and its text is the author's to publish. This
repository holds the code that tells it and none of its words; see "Building with the author's files" below.

## Core

`core/src/main/kotlin/com/rossgoodwin/glass/core/lines/`, plain Kotlin. Swift's `Lines.X` is `LinesX` here; nested
types stay nested; functions and constants keep their names.

| Here | From (`Core/Sources/GlassCore/Lines/`) | Notes |
|---|---|---|
| `LinesJs.kt` | `LinesJs.swift`, `LinesNumbers.swift` | JavaScript's arithmetic where the JVM's differs: fdlibm's sin, cos and tan, V8's pow, numbers written as JavaScript writes them (never `Double.toString`). 32-bit unsigned values are carried in a `Long`. |
| `LinesJSON.kt` | `LinesJSON.swift` | A reader that keeps an object's keys in the file's order. |
| `LinesRoad.kt`, `LinesStory.kt`, `LinesTree.kt`, `LinesBackdrop.kt`, `LinesField.kt` | the same names | A path's length is counted in UTF-16 units, as the page counts it. The story's maps keep the file's order. |
| `LinesIcons.kt`, `LinesMotion.kt`, `LinesPath.kt` | the same names | `LinesPath` uses the platform's trigonometry, as Swift's uses Foundation's. `LinesMotion.Pose.affine` is a member. Differs: the word rules (which word of a passage gives which picture) are the story's own words, so they are not a table in `LinesIcons.kt` as they are in the Swift. They are a file kept with the story, read by `LinesIcons.words(text)`; the pictures themselves and the rules for reading a passage are in the source. |
| `LinesPrint.kt`, `LinesRecord.kt` (with `LinesWalk`), `LinesPicture.kt` | the same names | `Phase` and `Then` are enums in capitals. `LinesRecord` is a data class whose fields change in place. |
| `LinesDance.kt`, `LinesSound.kt` (with `LinesRoom`) | the same names | |
| `LinesScreen.kt` (`LinesNote`, `LinesTally`, `LinesHand`, `LinesTreePicture`, `LinesShutter`) | `LinesScreen.swift` | |
| `LinesWidget.kt` (`WidgetLines`, `LinesWidgetTree`) | `LinesWidget.swift` | The copy is written as JSON text, `{"paths":[...],"cur":"..."}`. |
| `LinesDoor.kt` (`LinesDoor`, `LinesOpening`) | `LinesDoor.swift` | Differs: see "The door" below. |
| `core/.../draw/Pict.kt`, `Advances.kt` | `Core/Sources/GlassCore/Draw/` | The drawing operations the pictures are made of: the ones the flight's core ported first, shared, not changed here. |

### The door

On iOS the door's first form is drawn with the starting rune's settings for the sky the test chose. Android's
starting rune has one set of settings for every sky (`RuneSelf.baseSettings`), so `LinesDoor` takes the settings
themselves, and `LinesDoor.rune(keyboard)` uses those. The rules are the same: the first form from Lines' own seed,
grown by the same kept runes as the user's rune, the kept runes together weighing no more than the first form, and
never the same rune as the user's.

### The twins

The answers the page gives, copied by hand from the iOS repo's `Core/Tests/GlassCoreTests/twins/lines/` at that
commit, byte for byte. The tests replay them and print a line for each (`TWIN road: 51 of 51`, and so on); every
answer matches exactly.

Nine of them are figures and geometry with none of the story's words, and are here, in
`core/src/test/resources/twins/lines/`:

| File | sha256 |
|---|---|
| `backdrop.json` | `6c1f56963f0f7c7bb91debb5c013564c95b38d0320b626f1d263e42d0d5690ec` |
| `dance.json` | `3565902d66d0843983888355b7f7699fde13c9b16ccd741c5c6c48a038f6c48a` |
| `feed.json` | `41fafa982655b94a9eb4a93a242100f5f17ba1d4fc353fbd99245d77c073ac02` |
| `field.json` | `168f573ecf0a6fe864a3efcd798aaba0128b9af4491e2c8f242c74a30ea198f3` |
| `motion.json` | `d9d0d7ec28c567bc44285bc0b932fac970339082e3af73d763593b757388cfe5` |
| `pathbox.json` | `4a790b24d636f70054ca8ece72c190477351a6e308feb78266903f019554dd76` |
| `record.json` | `61e44b5bff47b7b032dd843b79a9e41d7d3232f90633e3cfef7b3f6691a4757d` |
| `runes.json` | `780c340e34f68c53e9346c4877ba8758094b987eacb99d77f54ef58abcbf02f6` |
| `tree.json` | `1c212856e2b517d5dc018f71134c148e1540b18913f8593cb0f8f6b09a6373b4` |
| `bands/gauge.bands.bin` | `2add9ec62f563b9d8d9d527033fd103a0ca4975a44c39480d80e5d36c4d0cda1` |
| `bands/halt-2.bands.bin` | `117cc2c150210ae524a6448e92dafb083f93b2ee95a95d6699eb1ff0ac860505` |
| `bands/halt.bands.bin` | `05c7d48e5946c3d9ad09ad5b60a34c99e3ef627448a3aec3d6dd5b5712b759b2` |
| `bands/leaf.bands.bin` | `a3feff9106e03e4b1f6c6004f90f8011d22947e21d4b8ae788e9224c872c7ecf` |

`songs/*.bands.bin` there are the twelve pieces' figures (see "Sound"), for `LinesSoundTest`.

Five quote the story's passages in their cases, and are kept with the story, outside this repository:

| File | sha256 |
|---|---|
| `icons.json` | `05292e92ea3f7d1b105853888a2112dffb9ae11ad53b28cc6cdd67c7fcc6e1f6` |
| `print.json` | `4526e0ab748d2edad2e3fc86958b899369142262ae2780b7ab99cecacdd322b7` |
| `road.json` | `71aeda46512da368ed05693e35c0c2330141cd2713b35cd86dcfef52fbe91ffb` |
| `walk.json` | `bc50cd20163212cc375de09edcb955a18db4aede47b4f71be839380360cd7be9` |
| `story.json` | `cd5bafc81be169b27409a0bdd49b0f872f5f275ffe23d69028982f2d8726ee82` |

The backdrop's and the tree's twins are here, but their tests need the story's marks to run, so they run only where
the story is. The field's, the dance's, the feed's, the motions', the path boxes', the record's and the runes' need
nothing of the story's and run everywhere.

| Tests here | From (`Core/Tests/GlassCoreTests/`) |
|---|---|
| `LinesJsTest`, `LinesTwinTest`, `LinesStoryTest`, `LinesRunesTwinTest` | `LinesJsTests`, `LinesTwinTests`, `LinesStoryTests`, `LinesRunesTwinTests` |
| `LinesPicturesTest`, `LinesIconsTwinTest`, `LinesPathTest` | `LinesPicturesTests`, with its icons' and paths' cases in files of their own |
| `LinesPrintTwinTest`, `LinesPictureTest` | `LinesPrintTwinTests`, `LinesPictureTests` |
| `LinesDanceTwinTest`, `LinesSoundTest` | `LinesDanceTwinTests`, `LinesSoundTests` (the check on the audio files' names is the app's: `LinesAppTest`) |
| `LinesScreenTest`, `LinesWidgetTest` | `LinesScreenTests`, `LinesWidgetTests` |
| `LinesDoorTest` | `LinesDoorTests`, with Android's keyboards and settings |

## The story

Outside this repository. It is the iOS app's `App/Lines/story.json`, byte for byte: 91,888 bytes, sha256
`cd5bafc81be169b27409a0bdd49b0f872f5f275ffe23d69028982f2d8726ee82`, the same file as the twin's `story.json`
(`LinesAppTest` holds the two equal, where they are present). Beside it goes `words.json`, the word rules as a JSON
list of `[pattern, picture]` pairs in the page's order, 81 of them; the icons' twin holds them to the page's own.

The story's note names two sources as links. The app reads them as their words alone and follows no link
(`LinesAppTest.nothingInLinesOpensAWebPage`). `DeclarationTest` scans the author's files for web addresses whenever
they are present, and lets those two stand in that one file; it knows them by their SHA-256, so the links are not
written here either. `DrugFreeTest` reads the author's files too, whenever they are present.

As on iOS, seven of the note's paragraphs (1, 2, 3, 6, 7, 10, 11) are told in the app's own words (`lines_note_pN`),
and the file's `songs` section is read and never shown or played.

## Building with the author's files

`private/` at the top of a checkout is ignored by git. `private/assets/` joins the app's assets and
`private/test-resources/` joins core's test resources (`app/build.gradle.kts`, `core/build.gradle.kts`). Lines wants:

```
private/assets/lines/story.json
private/assets/lines/words.json
private/test-resources/twins/lines/story.json
private/test-resources/twins/lines/words.json
private/test-resources/twins/lines/icons.json
private/test-resources/twins/lines/print.json
private/test-resources/twins/lines/road.json
private/test-resources/twins/lines/walk.json
```

The author copies them in before a build that should carry Lines; a build for Play is made from a checkout that has
them.

**Without them** (any other checkout, and this repository's CI) everything builds and the app runs with no Lines:
`LinesBook.story` answers null, so `LinesGate.here` is false. No card rises, no door stands on the glass, nothing
opens Lines, no other first-time card is kept waiting for it, the declaration lists none of Lines' rows
(`Declaration.shown(kind, panel, lines = false)`), and the Tree widget, if one is placed, stays an empty square.
Trip still comes: with no Lines to wait for, its cue is the rune's record, as it was before Lines.
The tests that need a missing file are skipped, each saying which file it wanted (JUnit's assumptions:
`LinesFixtures` in core, `story()` in `LinesAppTest`, `here` in `GatesWiringTest`); the rest run and hold the build to
showing none of Lines.

## Sound

Lines plays nothing of its own. It dances to what Listen plays: N. Hell's twelve pieces, already in
`assets/songs/`, or the microphone. No audio was copied in. Each piece's figures (three bytes a frame, made from the
piece by the page's own tool) come from the iOS app's `App/Songs/<name>.bands.bin`, copied by hand into
`app/src/main/assets/lines/bands/`:

| File | sha256 |
|---|---|
| `1186.bands.bin` | `4c8e9614b5bbea84b855de1e638e67b151c8179d8ab4bc35faa3b44c1377b882` |
| `1261.bands.bin` | `ddfd99e7fa987e9da30d51a25a943583db82565c4cab41e84c20ff1499ff65f9` |
| `1366.bands.bin` | `a02071fb9b00fce86f11dfa941a834de80e361ee6e838e2bd8793783851c0d79` |
| `1370.bands.bin` | `e53a22ec70a8898c9834484f2d425d862f3d0f11075e8a9cdd1f9d2d07c4caf0` |
| `1540.bands.bin` | `b87d64ceb0975f1b80dd435510fd47025f1d783f99744f559ca23cf01e3dfe66` |
| `1541.bands.bin` | `0ddc77dbb562e71a3437782f82ddf1b017e0c751b5be4091bab62f51023342a0` |
| `s2-01.bands.bin` | `0df3898c80ac5cccb8dbb176db28720e401ea5c4fa8417b81eb89f3ee6f91d8b` |
| `s2-02.bands.bin` | `011757089610efd6ddc65e10d5c9b33fb3946080a3937a624ebedae136fe37b5` |
| `s2-03.bands.bin` | `e8f5df38cee7dcda58e7b0220faf05bebe97d1e48ade09f40ce3366cb55b2c6c` |
| `s2-04.bands.bin` | `c793c25e7d8afda39eb21dd08165437f4bfaff26e68101bb66165fef9b973e4a` |
| `s2-05.bands.bin` | `d082a012ec81d66526dfe46603aeb0598f6e8687ecad193d54d27ae0e2985d91` |
| `s2-06.bands.bin` | `961f45d862549a6d3e96fc31a4a253caf731da5a70ace685ffe45158d50b4d80` |

## The app

`app/src/main/java/com/rossgoodwin/glass/lines/`, Compose.

| Here | From (`App/Sources/`) | Notes |
|---|---|---|
| `LinesBook.kt` (`LinesBook`, `LinesWidgetBook`, `LinesGate`) | `Lines/LinesBook.swift`, `Widgets/LinesWidgetBook.swift` | Three keys in the app's one book (`Book.LINES_MET`, `LINES_RECORD`, `WIDGET_LINES`): `lines.met`, `lines.record`, `widget.lines`. The record's key is Android's own name. The widget's copy sits in the same preferences, since the widget runs inside the app. `LinesGate.here` is Android's: whether the build carries the story. A debug launch takes `--ez lines.door true` (met, the door up) and `--ez lines.come true` (the card due at this open). |
| `LinesDoor.kt` (`LinesDoorButton`, `LinesCard`) | `Lines/LinesDoor.swift` | The same glide (1.1 s), trace (2.4 s, every 21 s) and ease. Drawn with the rune keyboard's `RuneInk` and `drawRuneFrame`. |
| `LinesWalkHost.kt` | `Lines/LinesWalk.swift` | Named apart from core's `LinesWalk`. |
| `LinesListen.kt` | `Lines/LinesListen.swift` | Reads Listen's player and ear. |
| `LinesViews.kt` (`LinesPrintView`, `LinesTreeView`, `LinesSmallPicture`) | `Lines/LinesPrintView.swift`, `Lines/LinesTreeView.swift` | A Compose canvas redrawn on Compose's frame clock, in place of a Metal view. |
| `LinesScreen.kt` | `Lines/LinesScreen.swift` | A bottom sheet for a figure's working, a dialog before the tree is cut down, Listen's button and Done in a row at the top. Back closes it. |
| `LinesShot.kt` (`LinesShot`, `LinesFiles`) | `Lines/LinesShutter.swift` | The PNG is written to the cache's `lines-share` folder and lent to the app the user picks through a `FileProvider` of Lines' own. |
| `widget/LinesTreeWidget.kt`, `res/layout/lines_widget.xml`, `res/xml/lines_widget.xml` | `App/Widgets/LinesWidget.swift`, `Widgets/LinesWidgetReader.swift` | An app widget beside the glass's. Drawn again when the copy changes, and by Android once a day. |
| `LinesAppTest`, `GatesWiringTest` | `App/Tests/LinesBookTests.swift`, `LinesWidgetBookTests.swift`, and from `LinesListenTests.swift` the figures and the gate | With checks of its own: the story's file against the twin's, no link followed, a build without the story, the doors' places, one gate an open. Not ported: `LinesListenTests`' two tests that start the player, which the build machine can't play; core's `LinesSoundTest` holds the same arithmetic. |

Lines' pictures are drawn by the shared `draw/PictCanvas.kt` (core's drawing operations on an Android canvas), the
same one the flight uses.

## On the glass

| What | Where | Notes |
|---|---|---|
| The open | `MainActivity.opened()` | The app's start, and each return after Glass has left the screen (not while Lines' or Trip's own screen is up, which a share sheet covers). Lines' record is read first and handed to Trip before Lines' gate can change it, so Trip comes at a later open than Lines: one first-time gate an open. iOS counts an open the same way (each return to the front after the background). |
| The card | `Layer.LINES_CARD`, through `Layers.card` | Rises once the rune is met, the keyboard is down and no other card wants the place. Lines comes first at its open; every other first-time card waits (`LinesGate.holding`), the boarding pass's too. iOS waits a breath of 1.5 s first; here it rises as the glass comes up, as Trip's does. |
| The doors | `Layer.DOOR` | A column at the bottom start, as the gear and the camera stand at the bottom end, in iOS's order: the user's rune in the corner, 20 dp from the edges (`runes/RuneCorner.kt`), Lines' door one step (56 dp) above it, Trip's one step above that, each 44 dp. Each keeps its place whether or not the others are there, and all three go while the keyboard is up. `GatesWiringTest` holds their bounds clear of each other, the gear, the camera and the cards. |
| The screen | `Layer.SCREEN` | `LinesScreen`, over everything; Back or Done closes it. |
| The Tree widget's tap | `MainActivity.tapped` | The widget's intent carries `LinesWidgetTree.url` and nothing else, and goes to the Glass already up (its `onNewIntent`) where there is one; `LinesGate.tapped` opens Lines if it has come up. |
| The declaration | `Declaration.rows` | `linesMet`, `lines`, `linesWidget` (kept) and `linesShared` (handed on), covered until Lines has come up (`Cover.LINES`, `Found.lines`), as on iOS. Trip's five rows are covered the same way until Trip has come up (`Cover.TRIP`, `Found.trip`). `MainActivity.forgot` hands the deleted rows to `LinesGate.forgot`. |

iOS prints nothing on paper: its "print" is the frame's picture. So Android's print framework isn't used.

## Pictures

`docs/pictures/lines-door.png` (the door alone), `doors.png` (Lines' door with the flight's above it) and
`lines-tree-widget.png` (the Tree widget after ten forks), from the emulator on 2026-12-23. There is no picture of
Lines' own screen here: every view of it shows the story's words.
