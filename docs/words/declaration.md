# Words: the declaration

Drafts for the author. Every string here differs from the iOS words or is new; every other string in
`app/src/main/res/values/strings_declaration.xml` is the iOS app's, as it is (iOS source at commit `85dac71`).

## Changed only in the platform's word

| key | iOS words | Android draft |
|---|---|---|
| `declaration_confirm` | Delete from this iPhone? | Delete from this phone? |
| `declaration_kept` | Kept on this iPhone | Kept on this phone |
| `declaration_sent` | Sent off this iPhone | Sent off this phone |
| `declaration_barometer_drives` | The air pressure where your iPhone is, while the glass is on screen. Pressure shows it at sea level. | The air pressure where your phone is, while the glass is on screen. Pressure shows it at sea level. |
| `declaration_googles` (iOS `declaration.apples`) | Kept by Apple | Kept by Google |
| `declaration_purchases_drives` | ...whenever Apple reports a change... | Which passes you bought, when, and whether any was refunded. Glass reads it each time it opens and whenever Google Play reports a change, and works out from it how long your glass runs. |

## Changed because the app differs

| key | iOS words | Android draft |
|---|---|---|
| `declaration_kept_note` | Glass sends none of these anywhere but the songs' push token, which goes to its board. Your iPhone's backups include them, as they include every app's settings. | Glass sends none of these anywhere. Your phone's backups include them, as they include every app's settings. |
| `declaration_googles_note` (iOS `declaration.apples.note`) | Apple keeps your purchase history, and Glass can't delete it. To see it, open Settings, tap your name, then Media & Purchases, View Account, Purchase History. StoreKit, Apple's part of Glass, also keeps a note of when it last checked for purchases. You're on Apple's side of the wall here. To see or delete what Siri keeps, open Settings, Siri, Siri & Dictation History. | Google keeps your purchase history, and Glass can't delete it. To see it, open Google Play, tap your picture, then Payments & subscriptions, Budget & history. Google's billing library, which Google requires in any app that sells through Google Play, also sends Google its own reports on how its calls went, with details of your phone: its make and model, its version of Android, its language, country, and carrier, and the version of Glass. Glass gives those reports nothing about you, doesn't see them, and can't turn them off. You're on Google's side of the wall here. |
| `declaration_sky` (iOS `declaration.goat`) | Your sky | Your sky |
| `declaration_sky_drives` | The sky you chose, who chose it, and the day. Your answers are never kept. (shortened here) | The sky you chose. |
| `declaration_sky_after` | The test comes back the next time you open Glass. | Glass goes back to its first sky. |
| `declaration_runeSeed_drives` | The number your rune grew from, the sky it was drawn for, and whether you've met it. | The number your rune grew from. |
| `declaration_runeSeed_after` | Glass picks a new starting rune the next time you open it, and introduces it again. | Glass picks a new starting rune the next time you open it. |
| `declaration_runes` (iOS `declaration.runeKept` and `declaration.runeKeys`, one record here) | Runes you kept / Rune keyboard | Runes you kept |
| `declaration_runes_drives` | Each one moves your rune a little toward it. Glass keeps your latest 300 whole, and parts of older ones, back to your first. / Lines, grid, curves, rings, dots, mirror, line ends and weight, and whether the keys dance. | Each rune you kept moves your rune a little toward it. The rune keyboard's settings are kept with them. |
| `declaration_runes_after` | Your rune goes back to its starting rune. / The keyboard goes back to its first settings. | Your rune goes back to its starting rune, and the keyboard goes back to its first settings. |
| `declaration_motion_drives` | Which way the phone faces and how it leans turn the compass and tilt the glass. A firm shake turns the instrument view on and off. | Which way the phone faces and how it leans turn the compass and tilt the glass. A shake moves the balls. |
| `declaration_location_drives` | Where you are, for the sky the glass and your widgets draw, the way the Moon turns on your boarding pass, and the compass's true north; for Find in the Sky's answer in Shortcuts and Siri; your altitude, to bring the barometer's reading to sea level; the Sea's nearest forecast place, found on this iPhone in the board's copy (Board, below); and, rounded to about a kilometer, the weather Glass asks Apple for (Weather, below). Glass keeps none of it. | Where you are, for the sky the glass draws and the compass's true north; your altitude, to bring the barometer's reading to sea level; the Sea's nearest forecast place, found on this phone in the board's copy (Board, below); and, rounded to about a kilometer, the weather Glass asks for (Weather, below). Glass keeps only the rounded place (Your place, above). |
| `declaration_microphone_drives` | What your microphone hears, turned into four loudness numbers about 20 times a second while Listen uses it. They set the graph's pace, the rune's dance, the keys' dance, (and one thing the Android app doesn't have), and nothing else. Glass keeps none of it. | What your microphone hears, turned into four loudness numbers about 20 times a second while Listen uses it. They set the graph's pace, the rune's dance and the keys' dance, and nothing else. Glass keeps none of it. |
| `declaration_camera_drives` | What your back camera sees, drawn behind the glass while Camera is on. Glass keeps none of it. | What your camera sees, drawn behind the glass while the camera is on. Glass keeps none of it. |
| `declaration_weather_drives` | Your location, rounded to about a kilometer, goes to Apple's weather service for Wind, Air and Cloud, and nothing else of yours goes with it. Glass asks when the glass comes on screen and Apple's last answer has run out, then no more than once every ten minutes while it stays there, and again when you've moved 5 kilometers. Glass holds the answer in memory and writes none of it down. | Your location, rounded to about a kilometer, goes to MET Norway, Norway's weather service, at api.met.no for Wind, Air and Cloud, and nothing else of yours goes with it. MET Norway sees your phone's internet address, as any website does. Glass asks only while the glass is on screen, holds the answer in memory and writes none of it down. |

## New

| key | iOS words | Android draft |
|---|---|---|
| `declaration_place` | (none: iOS keeps no place) | Your place |
| `declaration_place_drives` | (none) | Where you were when Glass last looked, rounded to about a kilometer, and when. The glass draws its sky for it. |
| `declaration_place_after` | (none) | Glass looks for where you are again the next time you open it. |
| `declaration_back` | (none: iOS draws its own back button) | Back |
| `declaration_cancel` | (none: iOS adds its own Cancel) | Cancel |
| `declaration_privacy` | (none: iOS has no such link) | Privacy policy |
| `declaration_purchases_count` | %lld read | %1$d read (same words; Android's own number mark) |

## Notes for the author

- `declaration_googles_note` gained its lines on the billing library's reports on 2026-12-23. The author approved adding
  them; the words come from the approved privacy page.
- `declaration_privacy` is new on 2026-12-24, a draft: the link at the declaration's foot, which the author asked for.
- The keys `declaration_googles` and `declaration_googles_note` stand where iOS has `declaration.apples`.
- iOS words left out because the app has no such row yet: the widgets, the boarding pass, the Listen card, the
  Location card, the songs, runes you share, Siri.
- The weather's words say only what is sure today. How often Glass asks belongs in them once the weather is built.
- The words for the hinge, the microphone and the camera describe features whose Android side may still change.

| `declaration_live_drives` | Your pass's time left and the Moon on the Lock Screen. While it shows, iOS holds when the pass ends, the Moon's phase, and which way its lit side turns, worked out from where you are. Glass keeps whether you've seen the boarding pass card, and the end of any pass you swiped away. | Your pass's time left, in a notification. While it shows, Android holds when the pass ends and the Moon's phase. Glass keeps whether you've seen the boarding pass card, and the end of any pass whose notification you swiped away. |
| `declaration_live_after` | Any boarding pass on the Lock Screen goes away now. The card comes back before the next one shows. | Any boarding pass in your notifications goes away now. The card comes back before the next one shows. |
| `declaration_listen` | (new: iOS keeps nothing for Listen) | Listen |
| `declaration_listen_drives` | (new) | Whether Listen is on, whether you've seen its card, and whether it draws to the songs or the microphone. Nothing it hears is kept. |
| `declaration_listen_after` | (new) | Listen goes off, and its card comes back the next time you turn it on. |
