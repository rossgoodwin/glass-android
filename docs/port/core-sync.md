# The small drift: what changed on iOS in code already ported

From Glass for iOS at `8dd2a28`, against the first port's `85dac71`. Each iOS file below was already ported (or had
a counterpart here); this is what changed in it between the two commits and what was done about it.

## Brought across

| Here | From | What |
|---|---|---|
| `core/.../layers/Layers.kt` | `Layers.swift` | New layers, in the iOS order: `TONE_CARD` (the news tone's card, an instrument's card: let go under a higher card, never waits), `TRIP_CARD` (a first-time card, after Lines' and before the boarding pass's). Added with them, since they stood in the iOS order at the first port and were left out then: `LINES_CARD` (first-time, after the rune's) and `DOOR` (under the weather's credit, over the corners). |
| `core/.../layers/LayersTest.kt` | `LayersTests.swift` | The iOS cases that apply: the order is strict, cards under screens and over the corners, the glass's clock gives way where the system shows the time, Lines' card waits under Listen's, two first-time cards never stand at once, a first-time card waits for every other card, the instruments' cards are let go, every card is one or the other. |
| `core/.../apple/AppleIntro.kt` | `Draw/AppleIntro.swift` | `showing` (the introduction is on screen) and `placeCardMay(thisOpen, showing, sky)`: at the apple's own open the place's card may rise once the apple has landed, when the sky chosen is more than the compass's. |
| `core/.../apple/AppleTest.kt` | `AppleIntroTests.swift` | The one new case. |
| `core/.../runes/RuneKeys.kt` | `Runes/RuneKeys.swift` | `MAXKEYH`, `TALL`, `height(keyW)`: on a wide screen the keys grow taller with a whole keyboard's key width, up to 72. `keyH` is now worked out, not fixed. A phone's keys and an open foldable's stay 50. |
| `core/.../runes/RuneKeysTest.kt` | `RuneKeysTests.swift` | The two new cases, and one more here: a split keyboard keeps the whole one's height. |
| `app/.../sky/Clock.kt` | `Sky/Clock.swift` | `under`: a row the clock's reserved box grows by, for a pass's line under the time aloft. 0 until something sets it. `spokeBox()`: the box without that row. |
| `app/.../sky/Galaxy.kt` | `Sky/Clock.swift` (`spokeBox`) | One line: the plane's spokes stop short of `spokeBox()`, not `reserve()`, so the row above never shortens a spoke. With `under` at 0 the picture is the same to the pixel. |
| `app/.../ui/Theme.kt` | `App/Sources/Chrome/Chrome.swift` (`ChromeButton`, `tall`) | `TallButtonShape`: a rounded rectangle (16) for a button whose words can run to two lines. Not yet used by any screen. |

## Differs on Android, and why

- **The order's top.** Here a screen stands over the time (Android draws its own status bar over everything); iOS
  puts the time first. Unchanged from the first port. iOS's emergency-song layer, the songs' card and the notes'
  band have no layer here: none of the three is built.
- **`DOOR`.** iOS places its doors by the rune's corner (`RuneCorner.door`). Only the layer came across; the column
  (the rune's corner, Lines' door, Trip's) is laid out in `MainActivity`, and the corner is `runes/RuneCorner.kt`.
- **Tablets and keys.** The iOS rule was written for its tablet; here it answers to width alone, so a wide Android
  tablet gets the same keys.

## Changed on iOS, nothing to bring

| iOS file | What changed | Why nothing here |
|---|---|---|
| `Chrome.swift` (core), `App/Sources/Chrome/Chrome.swift` | One fixed glass look for each phone, by its system version and memory; the slider's record deleted | The chrome here is Material 3 with no glassiness stops and no such record |
| `Draw/GalaxyPicture.swift` | The Sun's dotted path now comes with the planets' layer | `Galaxy.kt` already draws it from the planets' tier up |
| `Draw/GlassPicture.swift`, `Draw/GlassScene.swift` | The zodiac by its own switch at every tier; ring marks only for bodies the sky shows | The Astrology view's, left to that feature (`Picture.kt` still draws the zodiac from the planets' tier) |
| `Draw/GlassPicture.swift`, `Draw/GlassScene.swift` | The pass's line under the clock, and its frame | The pass clock's, left to that feature; `Clock.under` is ready for it |
| `Draw/RuneCorner.swift` | `door(k, over:)` | The column is laid out in `MainActivity` (above) |
| `App/Sources/Runes/RuneShareKit.swift` | A tap on Lines' widget is heard | Lines' |
| `App/Sources/Runes/*`, `RiskScreen.swift`, `CardWords.swift`, `AppleIntroScreen.swift` (in part) | Marks for a debug-only spacing check | No such check here |
| `Apple.swift`, `Draw/ApplePicture.swift`, `Draw/Fold.swift`, `RiskNotice.swift`, `Where.swift`, `Crease.swift`, the other files under `Runes/` | Nothing between the two commits | |

## Not wired

`AppleIntro.showing` and `placeCardMay` are rules only: the activity still holds every first-time card back at the
apple's open. `TallButtonShape` is not yet on the pass buttons or the test's answers. Both are one-line changes in
files other work owns.

## The words

`docs/words/sync-2026-12.md`.
