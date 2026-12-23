# The Beta build, the tuning panel, and Listen in Battery Saver: what was ported, and from where

From Glass for iOS at `8dd2a28`.

| Here | From | Notes |
|---|---|---|
| `core/.../tuning/Tuning.kt` | `Core/Sources/GlassCore/Tuning.swift` | The table of switches, their ranges and defaults, the record, the file, the short form, the kept form. A `Tuning` here never changes once made (`with` gives a new one) where the Swift one is a value changed in place. The file is written by hand, with the same keys in the same order, since `core` carries no JSON writer. |
| `core/.../tuning/TuningTest.kt` | `Core/Tests/GlassCoreTests/TuningTests.swift` | The same five checks, on the switches Android has. |
| `app/src/tuning/.../TuningBook.kt`, `TuningPanel.kt` | `App/Sources/Tuning/TuningPanel.swift` | Compose, a Material 3 bottom sheet with no scrim. |
| `app/src/tuning/.../TuningDoor.kt`, `app/src/release/.../TuningDoor.kt` | the `#if TUNING` lines in `GlassApp.swift` and `GlassView.swift` | Kotlin has no conditional compiling, so the panel lives in a folder only Debug and Beta compile, and Release compiles an empty stand-in with the same names. |
| `app/build.gradle.kts` | `project.yml`, the three configurations | `TUNING` true in Debug and Beta; `BETA` true in Beta alone. |
| `app/src/test/.../tuning/TuningBuildTest.kt` | `TuningTests.swift`, its last two checks | Reads the Gradle file and the source folders. |
| `core/.../listen/ListenPower.kt`, `ListenPowerTest.kt` | `Core/Sources/GlassCore/Music/ListenPower.swift`, `ListenPowerTests.swift` | Figure for figure; Low Power Mode is Battery Saver. |
| `app/.../listen/Listen.kt`, `ListenCard.kt` | `App/Sources/Listen/Listen.swift`, the changes since `85dac71` | `held`, `notice`, the hold's timer; `PowerManager.isPowerSaveMode` and `ACTION_POWER_SAVE_MODE_CHANGED`. |
| `core/.../listen/Hyper.kt`, `app/.../listen/Visualizer.kt`, `Ear.kt` | `Hyper.swift`, `Ear.swift` | The nine Listen figures now read `Tuning.now` where they were constants at the iOS defaults. |

## The three builds

| | Debug | Beta | Release |
|---|---|---|---|
| `BuildConfig.TUNING` | true | true | false |
| `BuildConfig.BETA` | false | true | false |
| Compiles `src/tuning` | yes | yes | no (`src/release` instead) |
| Debuggable | yes | no | no |
| Signed with | the debug key | the environment's key, else the debug key | the environment's key, else unsigned |

The environment's key: `GLASS_KEYSTORE` (a path), `GLASS_KEYSTORE_PASSWORD`, `GLASS_KEY_ALIAS`, `GLASS_KEY_PASSWORD`.
Beta is `initWith` Release, so whatever shrinking Release takes on, Beta takes too (neither shrinks today).
Beta's package is `com.rossgoodwin.glass`, the same as Release: Play's test tracks take only the listing's own package.
Its version name ends `-beta`.

## The switches

Android has nineteen of the iOS panel's forty-three.

| Section | Keys | Read by |
|---|---|---|
| Compass | `compass.landscapeSwap`, `compass.trueNorth`, `compass.headingSmooth`, `compass.headingWobble`, `compass.leanSmooth` | Waiting to be wired into `Motion.kt` and `sky/Glass.kt` |
| Tent | `tent.faceDown`, `tent.still`, `tent.hold` | Waiting to be wired into `core/.../fold/Tent.kt` |
| Listen | `listen.sensitivity`, `listen.pace`, `listen.back`, `listen.holdMax`, `listen.weight`, `listen.veil`, `listen.arrow`, `listen.heading`, `listen.dance` | `Ear.kt`, `Hyper.kt`, `Visualizer.kt` |
| Fares | `fares.split`, `fares.perDay` | Waiting to be wired into `FareScreen.kt` |

Left out, and why:

- `compass.layout`, `compass.openTurn`: they answer doubts about iOS's attitude matrix and one iPhone's open screen.
  Android's rotation vector and `Display.rotation` raise neither.
- `camera.*` (nine): Android has no camera sky.
- `shake.*` (three): Android has no firm shake.
- `haptics.*` (two): the keys' feel here is the system's own keyboard haptics, which have no strength to scale.
- `fares.endFade`, `fares.priceWait`, `fares.keepRoom`, `fares.missingTop`: the Android fare screen has no fade when
  a pass ends, no wait on prices, always keeps the per-day line's room, and has one place for the missing-prices line.
- `fares.testerPass`, `fares.act`: nothing on Android reads either yet. They belong with the fare gate's own port;
  each is one row in `Tuning.knobs`.
- `live.turn`, `live.cardWait`: the boarding pass here is a notification with no Moon to turn and no wait before its card.
- The panel's first row on iOS, which opens a screen Android doesn't have yet (the second file in `App/Sources/Tuning`).
- The QR code: iOS draws it with a system filter. Android has none, and a QR encoder would be a new dependency. The
  short form it would carry is still made (`Tuning.short`), and tested.
- The iOS Debug launch flags that pretend Low Power Mode: the emulator can turn Battery Saver on for real.

## What differs on Android

- **The file's `about`** says `model`, `android`, `build`, `screen` (iOS: `model`, `ios`, `build`, `screen`).
- **Send settings** hands the file to the share sheet as text, not as an attached file: a file would need a content
  provider in the manifest.
- **A held choice and the kept choice.** On iOS Listen is never on at launch. Here the choice is kept, so the glass
  can come onto the screen with Listen on and Battery Saver on: that is the pause, and the notice stands as long as
  it does. A choice made while Battery Saver is on is held back and keeps nothing.
- **TalkBack** reads the notice as it comes because it is a polite live region; iOS posts an announcement.
- **The panel's record** (`tuning.values` in the app's preferences) is deleted when every switch is back at its
  default.
