# Pressure's altitude and the typed place: what was ported, and from where

From Glass for iOS at `8dd2a28` (the changes since `85dac71`).

| Here | From | Notes |
|---|---|---|
| `core/.../instruments/TypedAltitude.kt` | `Core/Sources/GlassCore/Instruments/TypedAltitude.swift` | The range, the foot, whole meters kept, `unit`, `meters`, `shown`, `read`, `used`, figure for figure. Added here: `unit(metric)`, `From` and `pick` (the order on Android, below), `WAIT` (20 s, from the iOS `BarometerSource.WAIT`). |
| `core/.../instruments/Barometer.kt`, `altitude` | `Core/Sources/GlassCore/Instruments/Barometer.swift`, `altitude(station:seaLevel:)` | The reduction turned round, the same figures. |
| `core/.../instruments/Weather.kt`, `Weather.seaLevel`, `Met.Forecast.pressure` | `Core/Sources/GlassCore/Instruments/Weather.swift`, `Reading.seaLevelHPa` | The same check (850 to 1,100 hPa). Here it is a function the forecast's pressure goes through, not a field of the reading: MET Norway's answer already carried its pressure beside the reading. |
| `core/.../place/TypedPlace.kt` | `Core/Sources/GlassCore/TypedPlace.swift` | `rounded`, `coordinates` (the same pattern and cases), `read`, `shown`. The kept form is JSON text written by `json`. |
| `core/.../place/Place.kt`, `AGE`, `fresh`, `good` | `Core/Sources/GlassCore/Place.swift` | The same 120 seconds. `good` uses Android's wider `HORIZONTAL`. The older `FRESH` (30 minutes) is gone. |
| `app/.../instruments/AltitudeBook.kt` | `App/Sources/Glass/AltitudeBook.swift`, `AltitudeBook` | The record (`altitude.typed`, a whole number) and what the field does with what was typed (`commit`, `number`). |
| `app/.../instruments/AltitudeField.kt` | `App/Sources/Glass/AltitudeBook.swift`, `AltitudeField`, `AltitudeFold`; `Barometer.swift`, `altitudeKey`; `SettingsSheet.swift`, the Altitude section | Compose. `AltitudeSection` is Settings' section; `pressureLine` picks the words. |
| `app/.../instruments/PressureSource.kt` | `App/Sources/Glass/Barometer.swift`, `station`, `weather(seaLevel:)`, `placeMoved`, `typedChanged`, `altitudeFrom`, `wantsAltitude` | See "What differs". |
| `app/.../instruments/InstrumentHub.kt` | `App/Sources/Glass/GlassView.swift`, where it tells the barometer of a moved place or a typed altitude | `altitudeChanged`, `pressureState`; `Works` tells Pressure when the rounded place changes. |
| `app/.../place/PlaceField.kt` | `App/Sources/Glass/PlaceField.swift` | `TypedPlaceBook` (the record, `find`), `PlatformAddresses` (the address service), `PlaceField`, `PlaceFold`, and `PlaceSection` (from `SettingsSheet.swift`'s Place section). |
| `app/.../place/PlaceSource.kt` | `App/Sources/Glass/Barometer.swift`, `refreshPlace` and the fresh-fix filter; `GlassView.swift`, `refreshPlace`, `typedPlaceChanged` | `refresh`, `retake`, `fresh`; a typed place stops the location being read. |
| Tests | `TypedAltitudeTests.swift`, `TypedPlaceTests.swift`, `DeclarationTests.swift` (`testATypedAddressGoesToAppleFromOneFile`) | `TypedAltitudeTest`, `WeatherAltitudeTest`, `TypedPlaceTest` in core; `AltitudeTest`, `PlaceFieldTest`, `PressurePlaceScreensTest` in the app. |

## What differs on Android, and why

- **Which altitude.** iOS takes the device's own altitude first, then the typed one, then one worked out from the
  weather's sea-level pressure. Android gives an approximate location no altitude, and Glass asks for no finer one.
  So the order here is: the typed one; the height of the ground at the rounded place, which MET Norway's answer
  carries (this was the only source before); then one worked out from MET Norway's sea-level pressure and the
  barometer's own reading, for an answer with no ground height. The typed one comes before the ground's height
  because the ground's height is for a square kilometer, not for a floor of a building.
- **No barometer.** A phone with none shows MET Norway's sea-level pressure, as before. It comes with the answer
  already asked for Wind, Air and Cloud: no call is made for it. A typed altitude changes nothing there, so
  Settings' Altitude section only says where Pressure comes from.
- **No Pressure card.** Android asks no permission for the barometer, so there is no card for it. The words iOS
  puts on its card ("allowed", and the altitude's line) have no screen here; the altitude's line and field are in
  Settings' Altitude section instead, on every phone with a barometer (iOS shows the section on an iPad, or where
  one has been typed).
- **The typed place is written to the book's place too.** The sky, the weather, the Sea, the widget and the
  wallpaper all read the book's `place`. So keeping a typed place also writes it there, and `PlaceSource.fix`
  takes no fix while one stands (it puts the typed place back if the declaration deleted the book's). Cleared: where
  Android allows the location, the place stays until the phone's next good fix, taken as Refresh takes it; where it
  doesn't, the place goes from the book as well, since nothing would replace it.
- **A stale fix.** Android hands back the last fix it had. One older than two minutes was taken before (up to half
  an hour old, and any age when nothing new came). It is never taken now: Glass asks for a current one, and takes
  nothing if none comes.
- **The address service.** iOS asks Apple's maps service. Android has no one service: `android.location.Geocoder`
  hands the words to whichever service the phone carries (Google's, on most phones). Glass gives it the words typed,
  asks for one answer, and names the phone's language. Where `Geocoder.isPresent()` says there is none, the field
  takes a latitude and longitude only and says so.
- **Units.** The field starts in feet or meters by `metric: Boolean`, a parameter. The app hands it
  `UnitsBook.metric()`: feet where the phone measures the US way, meters everywhere else.
- **Not kept as iOS keeps it.** iOS keeps the typed place as encoded data; here it is JSON text, two decimals.
