# Wiring: where the features meet

The features were ported one at a time, each behind its own seams. This is where each is joined to the app, and what
is still not joined. Facts as of the `feat/wiring` branch.

## The first open

`MainActivity.Flow` composes `FirstOpen` (bottom of `MainActivity.kt`), the order core's `Funnel.step` gives:

1. The risk screen. The store is not started and nothing is for sale until "I understand".
2. The general introduction (`FunnelIntroGate`).
3. The fares, until a pass is held (`store.gate.boarded`). With a pass that has ended, the glass shows dimly behind.
4. The funnel (`FunnelGate`): the sky test and its sheets, until finished or skipped. While it shows, `sky` is null
   and nothing of the glass starts (no sensors, no hub, no location).
5. The glass (`Concourse`), whose own first screen is the apple's introduction.

`FunnelGate` replaces the old sky test's branch. Retaking the test from settings still opens `GoatScreen`.
A skipped funnel is opened again from settings (`FunnelSettings` -> `FunnelResume`, at `Layer.SCREEN`).
`MainActivity.onStart` reads the sky from the records again, so a sky deleted on the declaration takes effect at the
next open and never under the open sheet.

Debug launches: `FunnelFlags`, `SensesBook.standIn` (`senses.as`), `AstrologyFlags` and `PassFlags` (`fare.as`) are
applied in `onCreate` / `boardStore` / `onNewIntent`. Each does nothing outside a Debug build.

## Records and the declaration

| Record | Key (`Book`) | Row | Deleting it (`MainActivity.forgot`) |
|---|---|---|---|
| Hours of use | `fares.meter` | `meter` | `store.meterForgot()`: Play's list is banked again at full |
| The funnel's place | `glass.funnel` | `funnel` | read again at the next open |
| Units | `units.temp` | `units` | the last readings are printed again in the phone's own units |
| Typed altitude | `altitude.typed` | `altitude` | `hub.altitudeChanged()` |
| Typed place | `place.typed` | `typedPlace` | `TypedPlaceBook.cleared`: the phone's place again |
| Tuning switches | `tuning.values` | `tuning` | `TuningDoor.forget`: defaults, in use at once |

- The `tuning` row carries `panel = true` and is listed only where the build has the panel
  (`Declaration.shown(kind, TuningDoor.HAS)`). Its words live in `app/src/tuning/res`, so the production build
  carries neither the row nor the words.
- `geocode` is a SENT row: a typed address goes to the phone's own address service (see "For the author").
- Deleting the place while a typed place stands seats the typed place again.
- `Declaration.opens` lists the addresses Glass hands to another app and never asks itself. It has one:
  `https://play.google.com/redeem`, written plainly in `FareScreen.kt`'s `Redeem`. App `DeclarationTest` holds that
  the address appears in those two files only and that `FareScreen.kt` opens it with an intent and has no network code.
- `DrugFreeTest` and `DeclarationTest` now read `src/tuning` and `src/release` too.

## Units

`UnitsBook` is the one source.

- The Air on the ring: the hub's callback sets `Readings.units` (`MainActivity.hand`). Picking a unit in settings or
  deleting the record prints the last readings again.
- The Air as TalkBack says it: `InstrumentWords` reads `UnitsBook.now`, from the unrounded figure (`Said.Air.tempC`).
- Lengths: `UnitsBook.metric()` feeds the Sea card's distance and the altitude field's first unit.
  `AltitudeBook.metric()` is gone.
- The tone's region: `UnitsBook.phone().region`. `phoneRegion(context)` is gone.

## Fares

- `Store(PlayBilling, kept = MeterBook.of(this))`; `MeterRunner(store)` in `Flow`.
- `GlassView.pass` is the `PassClockDrawer`. It draws last in `onDraw`; its tap is tested before the rune's
  (`WiringTest.aTapOnThePassesClockIsNeverTheRunes`). Its height goes to `scene.clock.under`, and the labels are placed
  again when it changes. `PassClockHost` gives TalkBack its element.
- `boarding.sync(store.access, store.banked)` in `Flow` and `onResume`.
- Settings: under Fares, "… of use left" while hours of use are what is held.
- Tester pass: core `Tuning` has `fares.testerPass` and `fares.act`. `Store.gate` applies `fares.act` only where the
  build has the panel, and the tester pass only in a Beta with both `Store.testerPass` and the knob on.
- `TallButtonShape` on the pass buttons and on the test's and the funnel's answers.

## The Sea's and the News tone's cards

- A tap on either figure: `GlassView.onInstrument` (after the pass's and the rune's tests) -> `MainActivity.instrument`
  -> `Layer.SEA_CARD` / `Layer.TONE_CARD` through `Layers`. An instrument's card under a higher card is let go
  (`Layers.letGo`), never kept waiting.
- TalkBack: `InstrumentVoices(lines, onOpen)` gives the "tide" and "tone" elements a click action; the other six have none.
- The Sea card's `place` slot holds `PlaceFold`.

## Settings

In the order of the iOS sheet: Darkly or Brightly; Units; Place (`PlaceSection`, then the row that opens the place's
card); Altitude; Fares; Listen; the risk screen; the declaration; then (`after` slot) Astrology, the rune ledger, the
wallpaper, the test again, `FunnelSettings`, `CompassNote`.

## Senses

`Senses.frame` / `Senses.leans` set `Motion.frame` / `Motion.leans` in `GlassView.resume`. The barometer is read only
where `Senses.pressure` says so; the boarding pass is offered only where `Senses.live` does.

## The apple's open

`AppleIntro.showing` is set while the introduction shows. `cards()` asks `AppleIntro.placeCardMay`: at the apple's own
open the place's card may come once the apple has landed, where the sky chosen needs a place. The boarding pass's card
waits for another open and for a clear glass.

## Tuning

`TuningDoor.load` in `onCreate`; the gear held three seconds opens `TuningDoor.Panel` (Debug and Beta only). Knobs
now read: the compass's smoothing, wobble and true north (`sky/Glass.kt`), the landscape swap (`Motion.kt`), the
tent's hold and angles (core `Tent`), the fares' split and per-day line, the tester pass. Listen's middle notice shows
on `listen.notice`.

## Shortcuts, astrology

`ShortcutHost` stands in `Concourse`. `Still.read` uses `AstrologyBook.hand`, so the widget, the screensaver and the
wallpaper draw the chart the app draws.

## Tablets

One-line fixes from the audit: the declaration and the rune ledger keep to 640 dp, the fares to 960 dp when split,
and the cards' accounts scroll inside a bounded height instead of taking a weight. The rune keyboard already takes its
height from core's layout; nothing to change.

## The funnel's Weather sheet

`FunnelFlow` has a `weather` slot at the sheet's foot. The app fills it with an "Altitude" heading and `AltitudeFold`,
only on a phone with a barometer. The funnel's own sources stay free of the senses and the instruments (its source
test holds that), which is why this is a slot.

## Not wired

- **The notes model** (shortcuts' "notes"): `NoNotesModel` stands. Which on-device model to use is the author's call.
- **The camera's sight ring**: needs drawing in `sky/` and the camera's field of view. Left out as before.
- **`docs/PLAN.md`** still lists the tuning panel under "Not in this build" and has no lines for the checks below;
  this branch does not edit it.

## For the author

- The address service (`Geocoder`) is a path off the phone on most devices. It has a SENT row; it needs your word.
- Draft words are in `docs/words/wiring.md`.

## On hardware

- Tap the pass's count under the rune: it answers (the end shows for a pass on the calendar) and the rune's
  keyboard does not open. Tap the rune: the keyboard opens.
- Tap the Sea and the News tone on the ring: each card rises. With TalkBack, double-tap either element: the same.
- Hold the gear three seconds in a Beta: the panel opens. Change "true north" and the compass's smoothing and watch the heading.
- Landscape with the swap knob on and off: the sky should turn the right way in both landscape directions on this device.
- A six-hour pass: the count runs only while Glass is in front; settings says the same time left as the glass.
- Delete "Hours of use" on the declaration with a six-hour pass partly used: the count returns to full.
- A phone with no compass (or `senses.as`): north stays at the top and settings says why.
- Funnel, Weather sheet, on a phone with a barometer: type an altitude, finish, and check Pressure uses it.
- Type a place in settings, then Refresh; then delete "Typed place" on the declaration: the glass returns to the phone's place.
- Fold a foldable to a tent after changing the tent's hold: the new hold applies.
