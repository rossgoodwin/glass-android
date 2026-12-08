# Glass for Android: the plan

Glass for Android is the iOS app's design on Android's own tools: every screen native, nothing from a web page.
The glass itself (the sky, the compass card, the instruments) is Kotlin that already drew an Android live wallpaper;
the app around it follows Glass for iOS, whose rules and arithmetic are ported into `core/`.

## Decisions (made by the session, 2026-12-07; each one the author's to change)

| Question | Decision | Why |
|---|---|---|
| Package | `com.rossgoodwin.glass` | The iOS bundle ID. Fixed once uploaded to Play |
| Floor | Android 10 (API 29); compiled against Android 17.2, targeting 16 | Dark theme, the sensors, foldables all exist from 10 |
| Chrome | Jetpack Compose, Material 3, dynamic color off: the glass keeps its own ink | The glass's look is the app's look |
| The glass | Hardware canvas, drawn only when something changed | It already runs this way; settled, it draws nothing |
| Wind, Air, Cloud | MET Norway's Locationforecast, straight from the phone, the place rounded to about a kilometre | Free, global, allows a paid app with credit |
| Pressure | The phone's barometer, corrected to sea level | Needs no network |
| Kp, the news tone, the chatter, the sea | The board, as on iOS: one copy for every phone, requests carry nothing | Already live for iOS |
| Purchases | Play Billing, read on the device | No server |
| The battery's weight on the balls | Dropped, as on iOS | The compass rules the glass |
| The live wallpaper | Kept, off until the user sets it | Android's one thing iOS can't do |
| The emergency songs | After 1.0 | Needs a push service; a decision for the author |

## Gates

0. **Setup.** The Gradle project, `core/` on a plain JVM, the app shell, the emulator. *Done.*
1. **The glass, native.** The sky on the app's own screen, the compass, touches. *Done: it draws.*
2. **The risk screen, the store, the declaration.**
3. **The place.** The ask before Android's prompt; the place rounded before it is kept.
4. **Instruments.** The barometer, the weather, the board, the sea; TalkBack on all eight.
5. **The rune keyboard and the ledger.**
6. **Fares.** Play Billing, the passes, the boarding pass as an ongoing notification.
7. **Sound.** N. Hell's pieces, Listen, the visualizer.
8. **Android's own.** The widget, the screensaver (StandBy's twin), a Quick Settings tile for Brightly, the live
   wallpaper, foldables: the hinge and the crease.
9. **Play.** The listing, Data safety from the declaration, the content rating, test tracks. Nothing goes to any
   track without the author's word.

## On hardware: the first phone's checklist

- Turn the phone through a full circle on a table: N on the card stays on true north (compare a compass app).
- Hold it upright, then flat, then face down: the card leans the way the phone does, with no flip at the top.
