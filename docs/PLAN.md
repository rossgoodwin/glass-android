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
| The emergency songs | After 1.0; the files wait in `siren/` | Needs a push service |

## Gates

Status on 2026-12-08, for the first port; the catch-up of 2026-12-22 is in its own section below. "Walked" means seen working on the emulator (a Pixel 8 Pro image, Android 16), start to
finish, by hand. Nothing here has run on a real phone yet.

0. **Setup.** The Gradle project, `core/` on a plain JVM, the app shell, the emulator, CI. *Done.*
1. **The glass, native.** The sky on the app's own screen, the compass, touches. *Done, walked.*
2. **The risk screen, the declaration, settings.** *Done, walked.* The sky test and the apple (the seven days, the
   introduction) are in too, walked.
3. **The place.** The ask before Android's prompt; the place rounded to about a kilometre before it is kept.
   *Done, walked with a mock location* (the emulator's own gives none to a coarse request).
4. **Instruments.** The barometer, MET Norway, the board, the sea; a spoken line for each of the eight.
   *Done; all eight drew live readings on the emulator. TalkBack not walked.*
5. **The rune keyboard and the ledger.** *Done.* The rune's introduction comes by itself 8 seconds into the
   second open; from then the user's rune stands at the bottom start, and a tap there, or on the rune at the middle,
   opens the keyboard. (Version codes 1 and 2 had only the tap at the middle, under the apple, so nobody met the rune
   and neither Lines nor the flight, which wait on it, ever came.)
6. **Fares.** Play Billing, six passes, the boarding pass as an ongoing notification. *Built and tested against a
   stand-in for Play; the fare screen walked. No real purchase yet: that needs the Play Console (gate 9).* Debug
   builds take a pass from `--ei fare.minutes N`.
7. **Sound.** N. Hell's twelve pieces, Listen (the songs or the microphone), the graph over the glass.
   *Done; the songs walked. The microphone not walked.*
8. **Android's own.** The widget, the screensaver, a Quick Settings tile for Brightly, the live wallpaper, the looks
   following the light, foldables. *Built and unit-tested. Brightly from settings and the wallpaper's preview walked;
   the rest not.*
9. **Play.** The listing, the privacy policy (https://rossgoodwin.com/glass/android/privacy), Data safety from the
   declaration and that page, the content rating, test tracks. *The privacy page is written; the rest is the author's.* Nothing goes to any track without the author's word.

## The catch-up, 2026-12-22

Glass for iOS moved on after the first port (2026-12-07). On 2026-12-22 this app was brought level with it, feature
by feature, each on its own branch with its tests, then wired into the one flow. `docs/port/` has a file for each,
saying what came from where; `docs/words/` lists every word that is new or changed, all drafts for the author.
Walked on the emulator the same day (a Pixel image, Android 16, a fresh install, start to finish): everything in
the table but Lines, the flight on a walk of its own. Twelve faults were seen and fixed on the two walks. Nothing has run on a real phone.

| What | Where it stands |
|---|---|
| The funnel: the first open's sheets, their saved place, the way back in from settings | In, wired |
| Units from the phone, with a switch; the sensors by what the phone lists | In, wired |
| The Astrology view: the birth date asked there, the zodiac on its own switch at every sky | In, wired |
| The Sea's three tiers, the tide worked out on the phone, the reach to 75 km; the Sea's card | In, wired |
| The world's news tone outside the US and the UK; the tone's card | In, wired |
| Pressure's altitude: typed, or the weather's ground height; a phone with no barometer | In, wired |
| The place typed as an address or coordinates; refresh; no stale fix | In, wired. An address goes to the phone's own address service: waiting on the author |
| Hours of use for the six-hour and day passes; the pass's clock under the rune; "Have a code?" | In, wired. No real purchase yet |
| The Beta build and its tuning panel; Listen under Battery Saver | In, wired |
| The camera sky; what the keys, the apple and the hinge feel like | In, wired. No sight ring yet |
| App shortcuts; tablets and large screens; a larger widget | In, wired |
| The Pilot's notes | The band is wired at the foot of the Instruments card; the compass sky's line shows. No note is written: Google's library for the phone's model reports its own use to Google, so it was left out (`docs/port/notes-model.md`). Settled by the author, 2026-12-23: the notes stay off |
| The flight (the newest gate): its door, plan, view ahead, notices, certificate, radio and hum | In, wired. Its card comes at an open after Lines' has; its door stands above Lines', which stands above the rune, at the bottom start |
| Lines (the story gate): its card, door, screen, shutter and Tree widget | In, wired, where the build has the story. The story is kept outside this repository and copied in for the author's builds (`docs/port/lines.md`); a build without it has no Lines |

### Not in this build

- The emergency songs and anything needing a push service.
- Spoken phrases for an assistant.
- The camera's sight ring.

### Settled by the author, 2026-12-08

- **The words** are approved as they stood (see `docs/words/README.md`). None names Apple or its products.
- **Passes** stay unconsumed: a different pass stacks behind the one running; the same pass can be bought again
  once it has run out.
- **The apple** stays for 1.0. It may become a pear on Android later.
- **Listen stays on** between opens. Nothing the microphone hears is stored.
- **The emergency songs** may be public: they are in `siren/`, outside the app, for a later release.
- **The live wallpaper** is in, as a quiet row at the end of settings. It is not what the app is for.

### Waiting on the author

- **The Play Console**: the app, the six products (`glass.hours6`, `glass.day`, `glass.week`, `glass.month`,
  `glass.year`, `glass.forever`) and their prices. The privacy policy's address, under App content:
  https://rossgoodwin.com/glass/android/privacy.
- **The declaration's words on Google Play** ("The privacy page", below).

## The reviewers' code

Google asks for a reusable way past the fares for its reviewers (Play Console, App content, Sign in details), and Play's
promo codes work once each. So "Have a code?" also takes one code of the app's own (core's `ReviewCode`), checked on the
device against a SHA-256 in the source. The code itself is in no repository; the author holds it. Changing the digest
shuts every device the old code opened, at that update, and the Play Console's sign in details must change with it.

- The author approved the words (`docs/words/review.md`) and the privacy page's line for `fares.review`, 2026-12-23.
- Version code 1, the first Beta, is without it; version code 2 is the first build with it.

## The privacy page

https://rossgoodwin.com/glass/android/privacy, written 2026-12-23 from the code: `Declaration.rows` and `Declaration.calls`, the
manifest, and the libraries in the build. Android has a page of its own, apart from the iOS app's. `CLAUDE.md` says how
to keep it true.

- **Play Billing reports to Google.** `com.android.billingclient:billing:9.1.0` brings in Google's `datatransport`
  libraries and uses them: a log source of its own, sent with the phone's make, model, build, Android version, language,
  country and carrier, and the app's version. Read from the library's compiled classes, not watched on the network.
  The page says so. The app doesn't yet: `declaration_googles_note` speaks only of the purchase history.
- **Data safety.** The form's answers should match the page. To weigh: the rounded location that goes to MET Norway, a
  typed address, the purchase history, and the billing library's reports.
- **A way to the page from the app.** Google Play's policy asks for a link to the privacy policy, or its text, in the
  app as well as on the listing. The declaration may count as the text; the app has no link to the page. A link would
  be an address handed to the browser: a new entry in `Declaration.opens`.

## To fix in the next version

- **The status bar in Brightly** (seen 2026-12-23 on the emulator, version code 2's code). With the phone in dark mode
  and Glass in Brightly, the clock and the battery stay white on Brightly's white ground, so they can't be read. With
  the phone in light mode they're dark, as they should be. Likely cause: `enableEdgeToEdge()` in `MainActivity.onCreate`
  picks the icons' color from the phone's theme, not from the look. The fix: set the icons from the look each time it
  changes (dark in Brightly, light in Darkly and over the camera). The other way round is wrong too (seen
  2026-12-23, version code 3): the phone in light mode and Glass in Darkly, the clock is black on Darkly's black.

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
- The funnel on a fresh install: every sheet, the unit picker, the altitude on the Weather sheet (a phone with a
  barometer); leave part way and come back to the same sheet. On a foldable part open, see what the crease does.
- Android 14 or later, Regional preferences, Temperature: Air follows it.
- A phone with no compass: north stays at the top and settings says why.
- Tap the Sea and the News tone on the ring: each card rises; with TalkBack a double-tap does the same.
- On a coast outside the US: the Sea's card names a tide gauge or the open coast's model and a distance, and the Sea
  draws before the board's copy lands. In airplane mode at a fresh launch the tide stands in.
- Leave the glass up half an hour with the network on: the News tone stays whole. Cut the network: Kp, the tone and
  the chatter go to dots together after 30 minutes.
- Settings, Place: type an address and press Find; type coordinates; Refresh; "Use this phone's location".
- A fresh install indoors, location long idle: the sky still finds its place within half a minute (a fix older than
  two minutes is never taken; this may be too strict).
- Settings, Altitude: type one; Pressure shifts at once, about 1 hPa for 8 m.
- A six-hour pass: the count under the rune falls only while Glass is in front; tap it and the keyboard stays shut;
  buy six hours again while some remain; refund one from the Play Console and see its hours leave once.
- "Have a code?": the Play Store's redeem screen, and Glass open on the pass when you come back.
- The reviewers' code, on a Release build: Fares, "Have a code?", type it: the funnel follows, then the glass, and it
  is still open after a restart and in airplane mode. The declaration's "Review code" delete brings the fares back.
- A Beta: opens past the fares; hold the gear three seconds for the panel; a short tap still opens settings.
- Battery Saver on, then choose Listen: it stays off and the notice shows about six seconds.
- Camera: the card, then Android's prompt, the picture fading in behind the glass and out again; ten minutes on,
  the phone's warmth.
- The keys' click, the kept rune's thud, the apple's knock on a new day, the hinge's ticks.
- Long-press the icon: three shortcuts, each with Glass closed and open.
- A tablet: the widget stretched to 4 by 4 stays sharp; the rune keyboard on its side clears the navigation bar.
- Astrology: the sheet at half height with the glass above it; flip Read, Draw and Houses.
- The flight: share a certificate and open the PDF (four faces, no producer, no date); take the controls and lean
  the phone; the hum with no click under the radio; an arrival's notice with the phone asleep, and how late it is.
- The rune: at the second open, touch nothing. Its introduction rises about 8 seconds in; close it and the rune
  stands at the bottom start. A tap there opens the keyboard.
- Lines (a build with the story): keep a first rune, leave Glass and come back: Lines' card. Open it, answer a few
  forks; Listen from its top row and watch the frame and the tree move; the shutter and its
  share sheet; the Tree widget before and after a walk, and its tap. Leave again and come back: the flight's card.
- The rune and the two doors at the bottom start: each easy to hit with a thumb, neither under the gesture bar's swipe, and
  whether they read as doors at all. With TalkBack: "Lines" and the flight's, each a button.
- The flight's notices, timed: set a crash warning of 5 minutes on a course into a body about 20 minutes off and
  leave Glass, the screen on. The warning should come within ten seconds before "5 minutes" and never after; the
  crash's notice the same at the crash. Then the same with the phone left still and unplugged for an hour before
  an arrival (Doze): the notice still comes, and note how many minutes late.
- The Pilot's note: long-press the icon, Instruments. At the compass sky the card ends with "The Pilot's notes" and
  its one line; touch the title for the account and again to go back. At any other sky the card has no band (no
  model is in the build). With TalkBack: the title is a heading, and the line is read.
- If a model comes in later: it needs a phone that has Gemini Nano through AICore (Google's
  docs list the devices), bootloader locked, the model already fetched. Open Instruments at a sky with the Moon:
  a note within a few seconds, true to the glass, no band and no wait on a phone without the model.
- The screensaver starting by itself on a charger; the widget's half-hourly redraw over a day.
- TalkBack reading each instrument's value aloud, and the rune keys.
- Leave the glass open for an hour: the phone stays cool and the battery falls no faster than a clock app's.
