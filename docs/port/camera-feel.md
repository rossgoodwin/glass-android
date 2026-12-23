# The camera sky and the feel: what was ported, and from where

From Glass for iOS at `8dd2a28`.

## The camera sky

| Here | From | Notes |
|---|---|---|
| `core/.../camera/CameraSky.kt`, `CameraFade` | `Compass.swift`, `CameraFade` | Figure for figure: in over four seconds from the first picture, out over four, a restart from wherever the fade out had got to. The length is a constant here (iOS reads its tuning panel). `moving` is new, for the glass's frames. |
| `core/.../camera/CameraSky.kt`, `CameraAsk` | `GlassView.swift`, `cameraPressed` | iOS asks its system whether the camera was never asked for, allowed or refused. Android gives no such three-way answer, so the rule reads three things: allowed now, the app's own record that its card brought the prompt once, and whether Android says a reason should be shown. |
| `app/.../sky/Camera.kt`, `Lens` | `GlassView.swift`'s camera section (`cameraStart`, `cameraOff`, `pictured`, `cameraFailed`, `under`) | Rewritten from the older Kotlin glass's two-camera `Lens` to the iOS behavior: the back camera only, no switching by pose, the last picture kept until it has faded out and then dropped. The glass's drawing reads it as before. |
| `app/.../sky/Camera.kt`, `Camera` | `Camera.swift`, `CameraSource` | CameraX image analysis (already a dependency of this app; none added) in place of a capture session: 1280 by 720 or the nearest, the latest frame only, each copied into a bitmap and closed at once. At most 20 pictures a second reach the glass (iOS: up to 30). A critical camera error ends it with the same few words as a refusal. The picture's filter was already here. |
| `app/.../camera/CameraSky.kt` | `GlassView.swift`'s camera section | The one object the screen talks to: the press, Android's answer, the glass shown or not. Off when the glass leaves the screen; never back on by itself. |
| `app/.../camera/CameraCard.kt` | `CameraCard.swift` | Compose. The button, and the card before the prompt (one button) or pointing to Settings (two). The few words when no camera comes through are drawn by the glass itself, as the older Kotlin glass drew them, and spoken for TalkBack. |
| Tests | `CompassTests.swift` (the fade), `DeclarationTests.swift` (the picture goes no further than the screen) | `core`: `CameraSkyTest`. `app`: `CameraSkyTest`. |

Not ported:

- **The camera's sight**, the faint ring on the sphere marking the part of the sky the picture shows (`Compass.swift`,
  `Sight`; `GlassPicture.swift`). It needs the camera's field of view and a line drawn inside the glass's own
  drawing, which this change does not touch. The card's account leaves its sentence out.
- **The compass from device motion** (`Compass.swift`, the pose from axes): Android's glass already turns by the
  rotation vector and true north.
- **The tuning panel's camera knobs** and the debug replay.

What differs in fact:

- Android keeps one record for the camera, `camera.asked` (iOS keeps none), with its own row on the declaration.
- On a phone with no back camera the front one is used, unflipped. On a phone with no camera at all the button isn't
  offered; the manifest marks the camera as not required, so such a phone still installs the app.
- Android 12 and later show the green camera dot; Android 10 and 11 show nothing of their own.

## The feel

| Here | From | Notes |
|---|---|---|
| `core/.../feel/Feel.kt`, `Tap`, `Feel`, `HingeFeel` | `Feel.swift` | Figure for figure. `HingeFeel.name` is new (the names the iOS app builds in `GlassView.swift`, `feelHinge`). |
| `core/.../feel/FeelTest.kt` | `FeelTests.swift` | Every test, with the fold's own shapes from `FoldTest`. The test that reads the iOS key player's source is replaced by one in the app (`HapticsTest`, "the player keeps no figure of its own"). |
| `app/.../feel/Haptics.kt`, `Haptics` | `Haptics.swift` | The phone's vibrator in place of the iOS haptic engine. iOS plays any intensity and sharpness; Android plays named primitives at an intensity, so each tap becomes one primitive by its sharpness (click, tick, low tick, thud), and a short continuous tap right under a transient is taken as that primitive's own body. Three tiers by what the vibrator reports: primitives, predefined effects, nothing. The thresholds are this port's. |
| `app/.../feel/Haptics.kt`, `KeyFeel` | `KeyFeel.swift` | The five kinds, played from core's table. |
| `app/.../feel/Haptics.kt`, `HingePlayer` | `GlassView.swift`, `feelHinge` and its two call sites | |
| `app/.../feel/Haptics.kt`, `Knock` | `AppleBook.swift`, `felt` and `open`; `GlassView.swift`, `opened` | The bites knocked for, under `apple.felt`, kept only where a knock can play. |

What differs in fact:

- Every pattern is played as touch feedback, so Android's own touch-feedback setting scales it or turns it off.
- The app declares the `VIBRATE` permission, which Android grants at install and never asks the user about.
- No tuning panel scales for strength and sharpness.
