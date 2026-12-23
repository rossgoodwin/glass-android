# The flight ("Trip"): the core, and where each file came from

From Glass for iOS at `8dd2a28` (`Core/Sources/GlassCore/Transit/`, with `Draw/Pict.swift`, `Draw/SVG.swift`,
`Draw/Advances.swift`, `Draw/FaceAdvances.swift`, and `Look` from `Draw/GlassKit.swift`). Plain Kotlin in `core/`, no
Android imports. No screen is built here: the app draws from this.

## Files

All in `core/src/main/kotlin/com/rossgoodwin/glass/core/transit/` unless a path says otherwise.

| Here | From | Notes |
|---|---|---|
| `TransitSpace.kt` | `TransitSpace.swift` | `Transit` (figures), `V`, `Orb`, `TransitSky`, `Ephemeris`. `Orb` is declared here (iOS has it in its sky code). |
| `TransitClock.kt` | `TransitClock.swift` | The craft's clock, aberration, Doppler. |
| `TransitCraft.kt` | `TransitCraft.swift` | `Craft`, `Envelope`, `Controls`. |
| `TransitMoons.kt`, `TransitMoonTable.kt` | `TransitMoons.swift`, `TransitMoonTable.swift` | 24 moons, 16 numbers each. |
| `TransitBelt.kt`, `TransitBeltTable.kt`, `resources/transit/belt_dust.txt` | `TransitBelt.swift`, `TransitBeltTable.swift`, `TransitBeltDustTable.swift` | 202 charted bodies; 5,686 points of dust, 7 numbers each. |
| `TransitRings.kt` | `TransitRings.swift` | |
| `TransitPlaces.kt` | `TransitPlaces.swift` | `Body`, `Transit.place/drift/seen/struck`. The sky's defaults are on the `TransitSky` interface. |
| `TransitFlight.kt` | `TransitFlight.swift` | `Leg`, `Plan`, `Status`, `Event`, `Mark`, `Flight`. |
| `TransitNotices.kt` | `TransitNotices.swift` | `Warning`, `Notice`, `Transit.notices`, `Trip`, `Flight.trip`. |
| `TransitFigures.kt` | `TransitFigures.swift` | `Legends`, `Figures`. |
| `TransitKept.kt` | Swift's `Codable` | New: reads and writes the records as JSON in the shape the Swift writes. |
| `TransitView.kt` | `TransitView.swift` | `View`, `Spot`, `Sight`, `Transit.ahead`. |
| `TransitFaces.kt`, `resources/transit/earth_rings.txt` | `TransitFaces.swift`, `TransitEarthTable.swift` | Each body's look; the Earth's land. |
| `TransitGlobe.kt`, `TransitSurface.kt`, `TransitBodies.kt`, `TransitSmall.kt` | the Swift files of the same names | The bodies as drawn. |
| `TransitStars.kt`, `resources/transit/stars.txt`, `galaxy_band.txt`, `galaxy_near.txt` | `TransitStars.swift`, `TransitStarTable.swift`, and the galaxy's dots from `Sky/GalaxyDots.swift` | 5,080 stars, 5 numbers each. |
| `TransitHUD.kt`, `TransitDance.kt`, `TransitPicture.kt` | the Swift files of the same names | `Picture.draw` returns a `Pict`. |
| `TransitCertificate.kt`, `TransitCertificateDesk.kt`, `TransitCertificatePage.kt`, `TransitCertificateRoute.kt` | the Swift files of the same names | The page file also holds the rune's drawing as paths (from `Draw/RuneCorner.swift`). |
| `TransitWreck.kt`, `TransitWreckTable.kt` | `TransitWreck.swift`, `TransitWreckTable.swift` | The crash report and the layers of each body. |
| `TransitRecorder.kt` | `TransitRecorder.swift` | |
| `TransitPostings.kt`, `TransitFiling.kt`, `TransitDoor.kt`, `TransitDoorState.kt`, `TransitHum.kt` | the Swift files of the same names | |
| `Num.kt` | | New: rounding as Swift rounds, and the reader of the resource tables. |
| `core/.../draw/Pict.kt`, `Advances.kt`, `Look.kt` | `Draw/Pict.swift`, `Draw/Advances.swift` + `FaceAdvances.swift`, `Look` in `Draw/GlassKit.swift` | A new package: a picture as drawing operations. |
| `core/src/test/.../draw/SVG.kt` | `Draw/SVG.swift` | In the tests only: it holds a web address (the SVG namespace), which `DeclarationTest` keeps out of `src/main`. |

Tests: every `Transit*Tests.swift` has a twin `Transit*Test.kt` in `core/src/test/kotlin/.../transit/`, and
`FaceAdvancesTests.swift` has `FaceAdvancesTest.kt`. `TransitTestSkies.kt` and `TransitBSkies.kt` hold the tests' skies.

## What differs from the Swift

- **Names.** The Swift hangs every type off `Transit`; here the types stand in the package and `Transit` is an
  object holding the loose figures and functions (some written as extensions in other files). `Transit.Face` is
  `BodyFace`; `Certificate.Plan` is `RoutePlan`; `Certificate.Fact` is `CertificateFact`; `Picture.Dust` is
  `PictureDust`. Enum cases are in capitals. Argument labels are gone; the order is the Swift's.
- **Values.** `Craft`, `Flight` and `DoorState` are classes that change in place, with `copy()` where the Swift
  copies by assignment. A copy is exact, to the bit.
- **Kept records.** `Flight`, `Trip`, `Notice`, `Wreck`, `Wreck.Ringed` and `Warned` have `kept()` / `fromKept()`
  (and `toJson()` / `fromJson()` where the app keeps them). The JSON is the shape Swift's `Codable` writes; four
  flights and two reports written by the iOS build are read in the tests.
- **The sky.** `Ephemeris` asks Astronomy Engine's Kotlin library (`io.github.cosinekitty:astronomy`, which the app
  already used; `core` now depends on it too) where the Swift asks the C one.
- **Tables.** The three large tables of whole numbers are text files in `core/src/main/resources/transit/`, read
  once. Counts match the Swift: 39,802 numbers of dust, 25,400 of stars, 4,594 of the Earth's land.
- **The door.** Android's rune keyboard keeps no tier, so `Door.rune` takes the tier from the caller. The tier's
  starting rune and the Lines door's rune, which the door must never equal, are inside `TransitDoor.kt`.
- **Letters** are counted as code points where the Swift counts characters. The same for every word drawn today.
- **Words.** `Legends`, `Certificate.Words`, `Wreck.Words` and `PostingWords` carry the iOS drafts as defaults for
  the tests. The app fills them from its strings.

## How it is held

- The Swift tests, ported with their figures and tolerances: 192 tests in the transit package.
- Answers written by the Swift itself (compiled alone, outside both repos) and kept as fixtures in
  `core/src/test/resources/transit/`: `twin_flights.txt` (flights, tables, figures as words), `twin_wreck_reports.json`,
  `twin_wreck_ringed.json`, `twin_door.json`, `twin_hum.json`, `twin_postings.json`, `twin_filing.json`.
  Words, events and their order are the same; numbers agree to the last bit or to the last bit of a sine.
- The pictures: 226 frames of the view ahead and 25 certificates were written as SVG by both sides and compared,
  equal byte for byte at SVG's two decimal places. Those files are not kept in the repo.

## Not ported, and why

- `testTheRadioAndTheHumHaveTheirRow`: it reads the app's declaration and strings.
- `testTripsCardTakesItsTurnUnderLinesAndOverTheBoardingPass`: `core`'s `Layers` on this branch has no card for the
  flight or for Lines.
- `testTheTwoDoorsStandOverTheCornerAndNeverMeet`: Android has no twin of the Swift's corner placement.
- `FaceAdvancesTest.theTablesAreTheBundledFiles` skips unless the four font files are at hand (it passed once with
  them).
