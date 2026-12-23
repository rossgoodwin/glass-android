# Shortcuts, tablets and the Pilot's notes: what was ported, and from where

From Glass for iOS at `8dd2a28`. First port was at `85dac71`.

## App shortcuts

| Here | From | Notes |
|---|---|---|
| `app/.../shortcuts/GlassShortcuts.kt`, `res/xml/shortcuts.xml` | `App/Sources/Intents/GlassShortcuts.swift`, `BrightlyIntent.swift`, `InstrumentsIntent.swift`, `WhereIntent.swift` | Three static app shortcuts in place of three App Intents. `ShortcutInbox` is `IntentInbox`: a press held in memory until the glass takes it, never written down. |
| `app/.../shortcuts/ShortcutActivity.kt` | the intents' `perform()` | A landing with no screen: does the one thing, opens Glass, finishes. Not exported. Its own task, so the launcher's clear-task flag never clears Glass's. |
| `app/.../shortcuts/WhereBook.kt` | `WhereIntent.swift`, `WhereBook` | Same gates in the same order (risk screen, the sky chosen, then the place), through `core`'s `Where`, which was already ported. Differs: it reads the place Glass keeps (rounded to about a kilometer) and never asks Android for a fix. |
| `app/.../shortcuts/ShortcutCards.kt` | none | Android's own. See below. |
| `app/.../notes/NoteSkies.kt` | `Sky.altAz`, `Astro.moonPhase`, `Astro.illumination` as the callers use them | The glass's sky handed to `core` as functions, since the sky's arithmetic lives in `app/.../sky/`. |
| Tests | `IntentsTests.swift`, `WhereTests.swift` (the parts not already in `PlaceTest`) | `ShortcutsTest`. |

What differs on Android, and why:

- **An answer is a card, not a spoken line.** An App Intent returns words to Siri or Shortcuts without opening the
  app. An Android app shortcut can only start an activity. So Find in the Sky opens Glass on a card that asks which
  body and shows the same line the iOS intent returns; the body is picked on the card, where Siri takes it by voice.
- **Instruments reads, it doesn't toggle.** The iOS intent turns the instrument view on or off. This app has no
  instrument view, so the shortcut opens a card with the eight instruments, each with the one line TalkBack is given
  for it on the glass (`InstrumentWords.lines`, from `core`'s `InstrumentVoice`).
- **Brightly is offered as a shortcut.** On iOS it is hidden from Shortcuts and reached through a control. Android's
  control is the Quick Settings tile, already here; the shortcut does what the tile does, through the same one call.
- **All three are static.** Nothing is published at run time through `ShortcutManager`: a dynamic shortcut would tell
  the launcher something about the user (the sky chosen, the last body asked about), and none of the three needs it.
- **No voice phrases.** Android has no twin of an App Shortcut's phrases short of an Assistant integration, which
  would be a new party on the declaration. Left out.
- **One `shortcuts.xml` for every build.** A static shortcut's intent names its package as a literal, and the Beta
  build shares the production package, so it needs no file of its own. `ShortcutsTest` holds that there is none.

## Tablets and large screens

| Here | From | Notes |
|---|---|---|
| `tools/tablet/words.py`, `res/values-sw600dp/strings_tablet.xml`, `TabletWordsTest` | `tools/ipad/words.py`, `Localizable.stringsdict`, `IPadWordsTests.swift` | The same rule: tablet words are made from the phone's words by substitution, never typed, and a test fails when they drift. iOS picks by device; Android picks by the screen's shorter side (600dp and up). Kept as they are: `listen_card_story`, `declaration_hinge_drives`. |
| `widget/GlassWidgetProvider.kt`, `widget/Still.kt`, `res/xml/glass_widget.xml`, `res/layout/glass_widget_preview.xml` | the iOS widgets on iPad (their families and sizes) | Android has one widget that resizes freely. Changed: a widget stretched large is drawn at up to 800 pixels a side on Android 12 and later (it was 400 everywhere), with the small still as the fallback; the picker shows a preview that scales. |
| `tablet/TabletScreensTest`, `tablet/Probe` | `CardsOnItsSideUITests.swift` (in spirit) | Every screen and card composed at 840x1280, 1280x800 and 891x411, with real text measurement. |

Not ported: "Widgets: draw on the CPU" (an iOS extension's limit; Android's widget has always drawn on a plain
canvas). "The boarding pass card only where Live Activities are offered": Android's boarding pass is a notification,
which tablets have, so the card shows on both.

### Audit: where a screen assumes a phone's width

Measured by `TabletScreensTest` (widths in dp; "words" is the widest run of text, "control" the widest thing that can
be pressed). Nothing runs off the screen's sides at any of the three sizes. The glass itself draws in the square of
the screen's shorter side and reads the display's rotation, so it needs nothing.

Already held to a column, and fine: the risk screen (496), the sky test (504), the apple's introduction (560), every
`GlassCard` (372 inside a 420 card), the settings sheet (Material's bottom sheet stops at 640 by itself).

Not held, for whoever owns each file:

| File, line | At 840 wide | At 1280 wide | The fix |
|---|---|---|---|
| `declaration/DeclarationScreen.kt:140` (`LazyColumn(Modifier.fillMaxSize(), ...)`) and the rows at `:202`, `:210`, `:226` | each row's words run 800 | 1240: a line of about 200 characters | Center a column: wrap the list in `Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter)` and give the `LazyColumn` `Modifier.widthIn(max = 640.dp).fillMaxSize()` |
| `fares/FareScreen.kt:84` (`if (split) Modifier.fillMaxWidth() ...`) | words and buttons 784 | 1224: Restore Purchases is one button 1224 wide, each pass button 592 | `if (split) Modifier.widthIn(max = 960.dp).fillMaxWidth()` (the iOS cap for the two columns is 960) |
| `runes/RuneLedgerView.kt:78` (`LazyColumn(contentPadding = ...)`) | the ledger's words 753 | 1193 | `LazyColumn(Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = 640.dp), ...)`, or the same centered box as the declaration |
| `runes/RuneKeysPanel.kt:66` and `core/.../runes/RuneKeys.kt` (`RuneKeyLayout`) | the keyboard spans 840, its keys `KEYH` tall | spans 1280: keys far wider than tall | Port `RuneKeyLayout.height(keyW)` from iOS `RuneKeys.swift` (`MAXKEYH = 72`, `TALL = 2/3`: a key's height is two thirds of its width, from `KEYH` up to 72) |
| `listen/ListenCard.kt:130` (`ListenWords(Modifier.heightIn(max = 360.dp)...)`) | fine (buttons end at 512 of 1280) | fine (512 of 800) | On a phone on its side (411 tall) the buttons end at 464, off the screen: use `Modifier.weight(1f, fill = false)` in place of `heightIn(max = 360.dp)` so the words scroll and the buttons stay in sight |
| `place/PlaceCard.kt:82` and `live/BoardingPassCard.kt:68` (`heightIn(max = 240.dp)`) | fine | fine | On a phone on its side, with the account open, the card ends near 504 of 411: the same `weight(1f, fill = false)` |
| `settings/SettingsSheet.kt` | fine | fine | No line for a device with no compass. iOS added one (`settings.compass.none`); `Motion.compass` already knows. A draft is in `docs/words/shortcuts.md` |

Not settled by a test (the keyboard slides in, and the made-up device stops the animation partway): whether the rune
keyboard's foot clears the navigation bar on a tablet on its side.

## The Pilot's notes

| Here | From | Notes |
|---|---|---|
| `core/.../notes/Notes.kt` | `Core/Sources/GlassCore/Notes.swift` | The plan by tier, the facts, the key, the prompt's fact list and the whole check, rule for rule. |
| `core/.../notes/NotesTest.kt` | `NotesTests.swift` | Every case. The London sky cases run again over the real sky in the app's `NotesAppTest`. |
| `app/.../notes/NoteWriter.kt` | `App/Sources/Glass/PilotNotes.swift`, `NoteWriter` | Two tries, each checked; nothing kept. A worker thread in place of a Swift task. |
| `app/.../notes/NoteBand.kt` | `PilotNotes.swift`, `NoteBand` | The same band: title, note, the account under the title; 112dp tall. |
| `app/.../notes/NotesModel.kt` | `SystemLanguageModel` | An interface with one implementation, which answers "not available". |

What differs on Android, and why:

- **The sky comes in as functions** (`Notes.NoteSky`): `core` has no astronomy library, so the body's place, the
  Moon's phase angle and its lit share are handed in, as `Where` already takes them.
- **No model in this build.** The phone's own model on Android needs a Google library, and none was added
  (`docs/port/notes-model.md` has why, and where the band now stands). With
  `NoNotesModel`, `NoteWriter.canWrite` is false and no note is ever written. The compass sky's fixed line is not the
  model's, and has its band whether or not there is a model, as on iOS.
- **The model's standing instructions are not in the source.** `NotesBrief.read` takes them from
  `assets/notes/instructions.txt`, which this repo does not have; without it nothing is written whatever the model.
- **The check's word list is shorter here.** The words the build's first rule keeps out of every file are not spelled
  in `Notes.banned`; a build that writes notes hands them in beside the instructions (`assets/notes/held.txt`, one a
  line, passed to `Notes.fault` as `more`). Added for this platform: `google`, `android`.
- **Rounding.** A height is rounded half away from zero, as Swift's `rounded()` does and as `Where` does for a depth.
- **Not ported:** the debug log switch (`notes.log`).
