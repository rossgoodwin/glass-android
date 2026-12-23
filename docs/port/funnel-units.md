# The funnel, the units and the sensors: what was ported, and from where

From Glass for iOS at `8dd2a28` (the catch-up of 2026-12-22; the first port stood at `85dac71`).

| Here | From | Notes |
|---|---|---|
| `core/.../funnel/Funnel.kt` | `Core/Sources/GlassCore/Funnel.swift` | Rule for rule: the sheets (1, 2, 3, 4, 5, 7, 10), the steps, the record, `settled`, `inside`, `step`, `order`, `progress`, and every change (`read`, `answer`, `askThePilot`, `retake`, `finish`, `skip`, `resume`, `leave`, `compassWhy`). `FunnelStep` is a sealed interface; `finish` and `skip` return a `FunnelEnd`, `progress` a `FunnelProgress` (Swift's tuples). |
| `FunnelRecord.json()` / `FunnelRecord.read()` | `FunnelRecord`'s `Codable` | The same JSON names (`intro`, `opening`, `sheets`, `answers`, `pilot`, `skipped`, `done`), written and read by hand with core's own `Json`, so `core` needs no library. A missing field takes its default; an unknown one is passed over; a wrong type reads as nothing kept. |
| `core/.../units/Units.kt` | `Core/Sources/GlassCore/Units.swift` | `TempUnit`, `RegionFacts`, `Units.phone`, `Units.now`, the Fahrenheit regions. Added here: `Units.miles` and `Units.distance` (the rule the iOS Sea card keeps in its view: miles where the phone measures the US way, kilometers elsewhere, 1 at least). |
| `core/.../senses/Senses.kt` | `Core/Sources/GlassCore/Senses.swift` | The same five facts and the same answers. `live` means the boarding pass (an ongoing notification here). `Frame` maps to Android's two rotation vectors: `magneticNorth` is the rotation vector, `arbitrary` the game rotation vector. |
| `app/.../funnel/FunnelBook.kt` | `App/Sources/Funnel/FunnelBook.swift` | The record under `glass.funnel` in the app's preferences, as a string of JSON. `FunnelBook.step` answers `Funnel.step` from the phone's records. |
| `app/.../funnel/FunnelFlow.kt` | `App/Sources/Funnel/FunnelFlow.swift` | Compose. The same steps, names for tests (`funnel-opening`, `funnel-q1`, `funnel-p1`, `funnel-skip`), the half second before a step takes a touch, the skip's warning in the funnel's own place, Checks with the sky's picture (`GoatPreview`). |
| `app/.../funnel/FunnelGate.kt` | `App/Sources/Funnel/FunnelGate.swift`, `FunnelSettings.swift` | `FunnelIntroGate`, `FunnelGate`, `FunnelIntro`, `FunnelResume`, `FunnelSettings`. The gates read the records when they first show and at each start of the activity, so the declaration's delete acts on the next open (the iOS gates hold a value until the scene goes to the background). |
| `app/.../funnel/FunnelFlags.kt` | `App/Sources/Debug/FunnelFlags.swift` | `funnel.at` and `funnel.answers` as intent extras, for a Debug build. `funnel.old` is left out: clearing the funnel's key does the same. |
| `app/.../units/UnitsBook.kt` | `App/Sources/Chrome/UnitsBook.swift` | The choice under `units.temp`. The phone's facts from the locale: the `mu` keyword for the temperature, the `ms` keyword or ICU's `LocaleData.getMeasurementSystem` for the system, the locale's country for the region. `UnitsBook.distance` prints with ICU's `MeasureFormat`. |
| `app/.../units/UnitsPicker.kt` | The settings sheet's and the funnel's pickers (`SettingsSheet.swift`, `FunnelFlow.swift`) | One composable for both, and `UnitsRow` for the settings sheet. |
| `app/.../senses/SensesBook.kt` | `App/Sources/Glass/SensesBook.swift` | Which sensors the sensor manager lists (rotation vector, game rotation vector, magnetic field, pressure), the vibrator, the notification manager. `gyroscope()` is Android's own extra. `CompassNote` is the settings sheet's line. |
| Tests | `FunnelTests.swift`, `UnitsTests.swift`, `SensesTests.swift`, `DeclarationBookTests.swift` (the units' part) | `core`: `FunnelTest`, `UnitsTest`, `SensesTest`. `app`: `FunnelBookTest`, `FunnelScreensTest`, `FunnelSourcesTest`, `UnitsBookTest`, `SensesBookTest`. |

## What differs on Android, and why

- **Pressure asks nothing of its own.** Android has no permission for the barometer, and the altitude comes with
  the weather's answer, so Pressure lights with the location like the weather's three. The opening page, the
  Weather sheet and Checks say so (see `docs/words/funnel-units.md`).
- **No altitude field on the Weather sheet.** On iOS it shows on an iPad with no GPS only.
- **The crease.** The iOS funnel keeps to one side of a fold part open. This port doesn't yet.
- **"Ask the Pilot"** draws its choices in `FunnelFlow.kt` with a copy of the sky test's grid, since that one is
  private to `GoatScreen.kt`.
- **The sources test** (`FunnelSourcesTest`) bans Android's own asking calls and the app's own types that hold
  them, in place of the iOS list.
- **The temperature setting** exists from Android 14 (Regional preferences). Before that the region decides.
- **The ring's test** (`UnitsBookTest.theRingPrintsTheAirInTheUnits`) is in `app`, where the ring is drawn.

## Not twinned

Nothing here is arithmetic with recorded answers: the three rules are held by their ported tests.
