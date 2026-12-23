# The flight ("Trip"): the app's side, and where each file came from

From Glass for iOS at `8dd2a28` (`App/Sources/Transit/`, `App/Sources/Tuning/TuningTrip.swift`,
`App/Sources/Debug/TransitFlags.swift`). Compose and a hardware canvas over `core`'s `transit` package
(`docs/port/transit.md`). Words: `docs/words/transit.md`.

Nothing here is wired into the app's shared files on this branch. `docs/port/transit-wiring.patch` is the wiring, made
against this branch's base and built once with it applied.

## Files

All in `app/src/main/java/com/rossgoodwin/glass/transit/` unless a path says otherwise.

| Here | From | Notes |
|---|---|---|
| `TransitBook.kt` | `TransitBook.swift` | The records, in the app's own preferences. One more than iOS: `transit.asked`. |
| `TransitWords.kt` | (the Swift passes core's drafts) | Fills core's `Legends` and `PostingWords` from the strings. |
| `TransitDeck.kt` | `TransitDeck`, `TransitGate` in the view's Swift file, and the deck's part of `TransitRecorder.swift` | The flight on screen, its clock, the hand on it. `TransitWork` is the one thread the slow sums go to. |
| `TransitAhead.kt` | the view's Swift file | `TransitAheadView` (the view ahead), `TransitScreen`, the throttle, the chip the controls are drawn as. |
| `TransitExtras.kt` | `TransitRecorder.swift` | The Plan control, the arrival's line, the cut to white, the recorder's card. |
| `TransitPlanSheet.kt` | `TransitPlanSheet.swift` | A full-screen dialog; the place picker is a page of it. |
| `TransitNotices.kt` | `TransitNotices.swift` | `TransitNoticeCenter` stands between Trip and Android so a test can stand in. `TransitNotices.Due` is the receiver. |
| `TransitNoticeCard.kt` | `TransitNoticeCard.swift` | |
| `TransitCertificateCard.kt` | `TransitCertificateCard.swift` | |
| `TransitCertificatePdf.kt` | `TransitCertificatePDF.swift` | `android.graphics.pdf.PdfDocument`; `TransitShareFiles` is the FileProvider. |
| `TransitRadio.kt`, `TransitRadioLayer.kt` | `TransitRadio.swift` | The radio presses the app's one `Listen`; nothing in `listen/` is changed. |
| `TransitHumPlayer.kt` | `TransitHumPlayer.swift` | An `AudioTrack` fed from a thread of its own. |
| `TransitDoor.kt` | `TransitDoor.swift` | `TransitDoorGate`, `TransitDoorButton`, `TransitMark`, `TransitCard`. |
| `TransitFlags.kt` | `Debug/TransitFlags.swift` | Launch extras in place of launch arguments; they do nothing unless the build is a debug one. |
| `app/src/tuning/.../tuning/TuningTrip.kt`, `src/tuning/res/values/strings_tuning_trip.xml` | `Tuning/TuningTrip.swift` | Debug and Beta only. |
| `app/.../draw/PictCanvas.kt` | (Android's own; iOS draws a `Pict` on the GPU) | Core's drawing operations on an Android canvas, for the screen, a bitmap and the PDF. |
| `res/values/strings_transit.xml` | `Localizable.strings`, `transit.*` and `declaration.trip*` | |
| `res/xml/transit_share_paths.xml`, two entries in `AndroidManifest.xml` | | The certificate's FileProvider (`${applicationId}.transit`) and the notices' receiver. |

Tests, in `app/src/test/.../transit/`: `TransitBookTest` (the records, the rows' deletes, the words handed to core,
Trip's card in the cards' order), `TransitDoorGateTest` (the gate, the debug extras), `TransitNoticesTest` (the
planning against a stand-in for Android, then Android's own alarms and the receiver), `TransitPicturesTest` (a frame
and the certificate drawn to a bitmap, the text rule, the PDF).

## What differs from iOS

- **Drawing.** iOS turns each frame's `Pict` into triangles for the GPU. Here `PictCanvas.Player` replays it on the
  view's hardware canvas. A path that is only circles (the stars, the dust) is drawn as round points or circles, with
  nothing allocated. The picture is made on the main thread each frame, as on iOS; the belt's dust is worked out apart.
- **Text.** Core lays words out with letter spacing after every letter and counts the last letter's spacing in a
  centered line's width. Android puts half of each letter's spacing before it, so the player starts each line half a
  spacing to the left. Kerning is on only for the certificate's faces set with no letter spacing, as on iOS.
- **The stick.** Android's gravity sensor (`TYPE_GRAVITY`), turned by the screen's rotation, stands in for Core
  Motion's gravity. A finger on the view is the stick too, a full deflection at 110 dp.
- **Notices.** A notice waits as two alarms (no exact-alarm permission, no WorkManager). One has a window that ends
  at the notice's time (`AlarmManager.setWindow`); the other is plain, set for the notice's time and allowed while
  the phone idles (`setAndAllowWhileIdle`). "A notice's window" below has the arithmetic. When the time is reached
  Android wakes `TransitNotices.Due`, which posts it. The alarms carry the notice's
  words, so nothing is worked out then. Which notices are waiting is found by asking for each name's pending intents,
  so no list is kept. A restart of the phone drops the alarms; they are left again the next time Glass opens.
  Android cannot say whether its prompt was ever shown, so `transit.asked` keeps that the card was seen.
- **The certificate's file.** Android's PDF writer embeds the faces and writes its own maker's line and dates into the
  file; those are blanked afterwards, byte for byte, as iOS blanks its own. The writer takes no title or author. To
  reach the share sheet the file is written to `cache/transit-share/` and lent through the FileProvider; it is deleted
  the next time Trip opens or a certificate is shared.
- **The hum** stops by falling to nothing over core's own ramp before its track is let go; iOS stops its engine.
- **The radio's panel** is a card under its control, not a popover. Listen's card, note and Battery Saver notice are
  shown over the view by the radio's layer, since the app's own stand under the screen.
- **The plan sheet** has no Edit mode or swipe: each leg has "Move earlier", "Move later" and "Remove this leg".
- **The way out** is always on the screen (iOS shows it where the screen was put up by something that can take it
  down), and the back gesture takes the screen down too.
- **System bars** are hidden while the view is up and come back with a swipe.
- **Tuning.** A row of the panel's Trip section closes the panel and opens the screen at once (iOS waits 600 ms for
  its sheet).
- **Left out:** the two debug flags iOS has for its own sound checks (`transit.shut`, `transit.panel`).

## The certificate's faces

Copied by hand from the iOS checkout's `App/Fonts/` into `app/src/main/assets/fonts/`, each with its licence. All
three families are under the SIL Open Font License 1.1, which allows bundling and redistribution with the licence
text alongside. `PictFaces` reads them from the assets when a certificate is first drawn. With the files here,
`core`'s `FaceAdvancesTest.theTablesAreTheBundledFiles` runs (it skipped before) and passes.

| File | Face | Licence | sha256 |
|---|---|---|---|
| `eb-garamond-400.ttf` | EB Garamond Regular | OFL 1.1 | `80306746facbf18b356aeb4e5adc3b738ef1c463fe2ccf5d7fc757d9c9e3fedf` |
| `eb-garamond-400-italic.ttf` | EB Garamond Italic | OFL 1.1 | `10fb5f9e9498c9c0613ecf246a6ac90ad4e1472c9c8f7e10212cef0caf8a7342` |
| `manufacturing-consent-400.ttf` | Manufacturing Consent Regular | OFL 1.1 | `1b973412ad4474aeba92884f8295547b9065e09c0219d3e25d6f6e6f8660c045` |
| `pinyon-script-400.ttf` | Pinyon Script Regular | OFL 1.1 | `f87092b9cf245bfd518d9247582b02c99fb5ddd8b23805ca568f60f9f9438acd` |
| `OFL-EB-Garamond.txt` | licence | | `0985066662eb755ed3683ae5482a81a9195b49ce3f7e165cc2388b3dbece7dd7` |
| `OFL-Manufacturing-Consent.txt` | licence | | `31393d59b62390cf4660fdeaff749e375d21e0135fd7ddfe55307de7d5d59ac1` |
| `OFL-Pinyon-Script.txt` | licence | | `61d07cb0eaa943943648df2b11d0c2210e772053c192871e13f680b53fe0b77e` |

## Records

In the app's preferences, each under the declaration row that deletes it:

| Key | Holds | Row |
|---|---|---|
| `transit.met` | that Trip has come up | `tripMet` |
| `transit.flight` | the flight as JSON | `trip` |
| `transit.warning` | the crash warning, minutes | `trip` |
| `transit.warned` | the crash warning last left with Android, as JSON | `tripNotices` |
| `transit.asked` | that the notices card was seen (Android's own) | `tripNotices` |
| `transit.radio` | the radio's choice: 0 off, 1 the songs, 2 the microphone | `tripSound` |
| `transit.hum` | the engine hum's switch | `tripSound` |

`tripShared` is a row with no key: the certificate handed to the share sheet.

## Network

None. Trip makes no network call.

## Not settled without a phone

- The PDF itself. The JVM the tests run on has no PDF writer behind `android.graphics.pdf`, so the test that reads
  the file back (one page, 612 by 792, no maker's line or date) is skipped there; the page's size, its plain vector
  art and its drawing are tested. On a phone: share a certificate, open it, and check the four faces, the letter
  spacing of the small capitals, and that the file's properties show no producer and no date.
- The stick's directions: take the controls and lean the phone's right edge down (the craft should roll right), then
  tip its top away (the nose should go down). Try it with the phone on its side, both ways round.
- The frame's time: run with `--ez transit.frametime true` and read the log near a large body and in the belt.
- The hum: that it starts and stops without a click, and sits under the radio's music.
- Notices: file a plan, leave Glass, and see the arrival's notice come; how late it comes with the phone asleep.
  With the screen on, or off for under ten minutes, each should come within ten seconds before its time and never
  after it. Left still on a table for an hour or more, unplugged (Doze): note how late.
- The text on the display against iOS, side by side: the half-spacing shift on spaced lines.
- The system bars coming back when the screen is closed, and the display's words clear of a camera cutout.

## From the walk (2026-12-22, emulator, Android 16, 1344 by 2992)

Fixed, each seen before and after:

- The door was drawn in the default content color, black, on the dark glass. It takes the glass's ink.
- The cut to white at a crash stopped short of the status bar's strip. It covers the whole screen.
- On its side, the throttle stood over the height's figure. It stands at the foot of the right edge there.
- A hold reached while the card before Android's prompt was up put the certificate's card over it. It waits.
- At a text size of 2.0 the controls over the view stood on each other. Their words grow to 1.3 times.
- The picture was in TalkBack's tree as a nameless thing to press. TalkBack passes over it.

The PDF, read back from the phone (the check the JVM cannot make): one page, 612 by 792 points, no image in it, no
maker's line, no dates, an empty information dictionary. Five faces embedded as subsets: EB Garamond Regular and
Italic, Manufacturing Consent, Pinyon Script, and DM Mono for the fine print. 857,595 bytes. The file in
`cache/transit-share/` is the same file, byte for byte, as the one made for the card.

Frame times in the log on the emulator's software renderer: the picture 2.5 to 3.6 ms in cruise and 7.8 ms with the
Earth filling a third of the screen (p95 12.6 ms), the drawing about 1 ms. The emulator showed about 15 frames a
second all the same, its own renderer's doing; a phone settles it.

Notices, as Android kept them (`dumpsys alarm`): an alarm set for 32 s off had a window of 21 s, one for 1 min 50 s
a window of 1 min 25 s, one for 41 min a window of 31 min. `setAndAllowWhileIdle` is inexact, and Android may hold
it back by three quarters of the wait. The warning "in 5 minutes" came with about 3 min 30 s left. Changed since
(the author's ruling, 2026-12-22: a tighter window, no new permission): see "A notice's window".

## A notice's window

`core/.../transit/NoticeWindow.kt` (tests: `NoticeWindowTest`), used by `TransitSystemCenter.leave` and
`TransitNotices.Due`. Android's own, nothing from iOS.

What Android allows, from the `AlarmManager` reference and the platform's `AlarmManagerService`:

- `setWindow(type, start, length, ...)` delivers no earlier than `start` and no later than `start + length`.
- For an app that targets Android 12 (API 31) or later, a window shorter than the platform's floor is made as long
  as the floor. The floor is ten minutes, or three quarters of the time from now to the window's start, whichever is
  less. (The reference says to expect ten minutes, and that the system does its best for an alarm due soon; the
  three quarters is the platform's code, and a phone maker can set the ten minutes otherwise.)
- No alarm starts sooner than five seconds from now.
- `setWindow` has no "while idle" form. In Doze its alarm waits for the phone to wake or for a maintenance window.
- `setAndAllowWhileIdle` does come in Doze, not before its time, and late by up to three quarters of the wait (an
  hour at most); in Doze Android gives an app such alarms far apart (the reference says "such as 15 minutes").

What Glass does with it:

- The window always **ends** at the notice's time, and is the shortest Android lets stand: ten minutes long for a
  notice more than 23 min 20 s off, 3/7 of the wait for a nearer one (it opens at 4/7 of the wait).
- An alarm that comes before the last ten seconds is not the notice. The receiver leaves it again with a new,
  shorter window that ends at the same time. Each early wake leaves at most 3/7 of the wait, so from ten minutes
  out there are at most seven wakes (10 min, 4 min 17 s, 1 min 50 s, 47 s, 20 s, 9 s). Inside the last ten seconds
  the notice is shown. So, with the phone awake or lightly asleep, a notice lands no later than its time and at
  most ten seconds before it. This holds for every notice, the crash warning too.
- A notice less than ten seconds off when it is left (a crash nearer than the warning chosen, warned of at once)
  has no window: the plain alarm is the notice. Android does not put off an alarm that near; it comes five seconds
  from now, its soonest.
- The plain alarm is for Doze. Whichever alarm comes first with the time reached posts the notification and takes
  the other back; the notification also alerts once only, should both get through.
- In Doze a notice can still come late: by minutes, up to the plain alarm's hour at the very most. The notices
  card's "One can come a few minutes late while the phone is saving power" stays as it is.

