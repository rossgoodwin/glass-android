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

Status on 2026-12-08. "Walked" means seen working on the emulator (a Pixel 8 Pro image, Android 16), start to
finish, by hand. Nothing here has run on a real phone yet.

0. **Setup.** The Gradle project, `core/` on a plain JVM, the app shell, the emulator, CI. *Done.*
1. **The glass, native.** The sky on the app's own screen, the compass, touches. *Done, walked.*
2. **The risk screen, the declaration, settings.** *Done, walked.* The sky test and the apple (the seven days, the
   introduction) are in too, walked.
3. **The place.** The ask before Android's prompt; the place rounded to about a kilometre before it is kept.
   *Done, walked with a mock location* (the emulator's own gives none to a coarse request).
4. **Instruments.** The barometer, MET Norway, the board, the sea; a spoken line for each of the eight.
   *Done; all eight drew live readings on the emulator. TalkBack not walked.*
5. **The rune keyboard and the ledger.** *Done, walked.* A tap on the rune opens its introduction once, the
   keyboard after.
6. **Fares.** Play Billing, six passes, the boarding pass as an ongoing notification. *Built and tested against a
   stand-in for Play; the fare screen walked. No real purchase yet: that needs the Play Console (gate 9).* Debug
   builds take a pass from `--ei fare.minutes N`.
7. **Sound.** N. Hell's twelve pieces, Listen (the songs or the microphone), the graph over the glass.
   *Done; the songs walked. The microphone not walked.*
8. **Android's own.** The widget, the screensaver, a Quick Settings tile for Brightly, the live wallpaper, the looks
   following the light, foldables. *Built and unit-tested; none walked. Brightly from settings walked.*
9. **Play.** The listing, Data safety from the declaration, the content rating, test tracks. *Not started; it is
   the author's.* Nothing goes to any track without the author's word.

### Not in this build

- Lines (the story gate), the Pilot's notes, the camera sky, the tuning panel for Beta builds.
- The emergency songs and anything needing a push service.

### Waiting on the author

- **Every word.** Each feature's strings are in `docs/words/`, the iOS words where the screen is the same screen
  and new ones marked as drafts. None is approved for Android yet.
- **Buying the same timed pass twice.** Passes are one-time products left unconsumed, so Play itself restores them
  on a new phone with no server. The cost: a pass can't be bought again while it still counts. Consuming them
  would allow that and lose the restore.
- **The apple.** Kept from iOS as it is. On Google's store another fruit, or none, may suit better.
- **Listen stays on** between opens here; on iOS it starts off each time.
- **The Play Console**: the app, the six products (`glass.hours6`, `glass.day`, `glass.week`, `glass.month`,
  `glass.year`, `glass.forever`) and their prices, an upload key.

## On hardware: the first phone's checklist

- Turn the phone through a full circle on a table: N on the card stays on true north (compare a compass app).
- Hold it upright, then flat, then face down: the card leans the way the phone does, with no flip at the top.
- Allow location on a phone with no Google services: the sky should still find its place within half a minute.
- Pressure: compare the figure with a nearby airport's. Watch the arrow after three hours.
- Turn TalkBack on and swipe through the glass: eight instruments, each with one line, in order round the card.
- Buy the six-hour pass with a licence tester: the glass opens, the boarding pass notification counts down, and
  after a reinstall "Restore Purchases" brings it back.
- Listen with the microphone: the permission prompt, the graph moving to the room, the pause when a call comes in.
- Listen with the songs and headphones pulled out: the music stops.
- Add the widget, start the screensaver on a charger, add the Brightly tile, set the wallpaper: each draws the sky
  for now, and the wallpaper stops drawing when the battery is low.
- In a dark room and then in sunlight: the look eases between Darkly and Brightly without a jump.
- On a foldable: nothing sits across the crease part open; stood as a tent, the look turns.
- Leave the glass open for an hour: the phone stays cool and the battery falls no faster than a clock app's.
