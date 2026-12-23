# Astrology: what was ported, and from where

From Glass for iOS at `8dd2a28` (the view arrived there in `0d96d4a`).

| Here | From | Notes |
|---|---|---|
| `core/.../astrology/Astrology.kt` | `Core/Sources/GlassCore/Astrology.swift` | `BirthDate`, `ZodiacRead`, `ZodiacDraw`, `AstrologyRecord`, `ZodiacChart`, and `Astrology`'s `shows`, `chart`, `pick`, `given`, `declined`, `switched`, figure for figure. The roll is a `Long` read as 32 bits from 0 up (Kotlin has no unsigned type in common use here). The record carries `fields()` and `read(...)` in place of Swift's `Codable`; the stored JSON has the same six names and values as on iOS. |
| `app/.../astrology/AstrologyBook.kt`, `sun` | `Astrology.sun` in the same Swift file | Moved to the app: it needs the astronomy library, which `core` doesn't have. Uses the glass's own `Zodiac.lonOf` and `Zodiac.zSegs`. |
| `app/.../astrology/AstrologyBook.kt` | `App/Sources/Astrology/AstrologyBook.swift` | One JSON value under `glass.astrology` in the app's preferences. `hand(scene, book)` gives a glass its chart (iOS: `GlassFeed.chart`). No notification: the view calls `onChanged`, and the caller has the glass read again. Dates go to Material's picker as midnight UTC. |
| `app/.../astrology/AstrologyScreen.kt` | `App/Sources/Astrology/AstrologyScreen.swift` | Compose. A bottom sheet of its own with no scrim, where iOS pushes the view inside the settings sheet; either way the glass shows above it. The date is chosen in Material's date picker dialog, opened from the date's row, then "Use this date". Years offered: 1900 to this year. TalkBack hears the picked date through a live region. |
| `app/.../astrology/AstrologyFlags.kt` | `App/Sources/Debug/AstrologyFlags.swift` | Intent extras, read in a debug build only: `astrology.fresh`, `astrology.birth`, `astrology.read`, `astrology.draw`, `astrology.houses`. |
| `core/.../goat/Goat.kt` | `Goat.swift` in `0d96d4a` | The zodiac leaves the solar system tier's `adds`: no tier adds it. |
| `strings_astrology.xml` | `Localizable.strings`, the `astrology.*`, `settings.astrology` and `declaration.astrology*` keys | See `docs/words/astrology.md`. |
| `AstrologyTest` (core) | `AstrologyTests.swift` | The date, the pick, given, declined, switched, no tier adds the zodiac, the chart's values, the record through its stored shape. |
| `AstrologyBookTest`, `AstrologyScreenTest`, `AstrologyPictureTest` (app) | `AstrologyBookTests.swift`, the drawing and Sun's-sign tests of `AstrologyTests.swift`, and what `AstrologyUITests.swift` walks | Robolectric. The picture test covers all six tiers, with and without a place. |
| `GoatTest` (core) | `GoatTests.swift` in `0d96d4a` | The universe shows every layer but the zodiac. |

No twin fixture: the arithmetic here is whole-number calendar work, held by the ported tests' own figures.

## What the glass already had

`sky/Zodiac.kt`, `sky/Houses.kt` and `Scene.chart` already draw the zodiac and the houses; until now the app handed
them no chart (`GlassView.read` called `scene.chart(false, "", "", "")`).

## Wiring

Five shared files need small changes, kept out of this branch. They are in `docs/port/astrology-wiring.patch`
(`git apply docs/port/astrology-wiring.patch`, then delete the patch):

- `Book.kt`: the key `ASTROLOGY = "glass.astrology"`.
- `core/.../declaration/Declaration.kt`: the row `DeclarationRow("astrology", Kind.KEPT, listOf("glass.astrology"))`.
- `GlassView.read`: `AstrologyBook.hand(scene, book)` in place of the empty chart.
- `sky/Picture.kt`, `zodiacDraw`: the tier no longer gates the zodiac; a body's mark (on the sphere and on the flat
  ring) stays off where the tier doesn't show the body. As in iOS `GlassPicture.zodiac` at `0d96d4a`.
- `MainActivity.kt`: the settings row, the sheet, the debug extras.

`sky/Galaxy.kt` needs nothing: its dotted line for the Sun's path already comes with the planets' tier.

With the patch in, take `@Ignore` off `AstrologyPictureTest`. All three Gradle tasks were run with the patch applied
and that test on (2026-12-22): they pass.

## Not ported

- The widget, the screensaver and the live wallpaper build their own scenes and hand them no chart, so they draw no
  zodiac. On iOS the widget doesn't either.
- The view is not refreshed if the declaration deletes the record while it is open: on Android the two are never on
  screen together.
