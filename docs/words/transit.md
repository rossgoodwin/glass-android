# Words: Trip

Drafts for the author. Every other string in `strings_transit.xml` is the iOS app's, word for word (iOS `8dd2a28`),
with its key's dots turned to underscores: the first-time card, the door, the plan sheet, the places, the warning, the
recorder's card, the certificate's card, the radio and the hum, the notifications themselves, and the declaration's
rows `tripMet`, `trip`, `tripSound`.

| key | iOS words | Android draft |
|---|---|---|
| `transit_notices_card_line` | The flight goes on while Glass is closed, so the craft can send word. Glass can leave these notifications with iOS: one each time the craft takes up a hold on your plan, one if it crashes, and one before a crash if you set a crash warning. Glass works out their times on your phone from the flight itself. Nothing is sent anywhere, and nothing runs while Glass is closed. iOS holds them on your phone until they are due, and the declaration lists them. Without notifications, the flight recorder still tells you everything when you open Trip. | The flight goes on while Glass is closed, so the craft can send word. Glass can leave these notifications with Android: one each time the craft takes up a hold on your plan, one if it crashes, and one before a crash if you set a crash warning. Glass works out their times on your phone from the flight itself. Nothing is sent anywhere. Android holds their times on your phone and wakes Glass for a moment to show each one when it is due, and the declaration lists them. One can come a few minutes late while the phone is saving power. Without notifications, the flight recorder still tells you everything when you open Trip. |
| `transit_notices_card_next` | iOS will ask about notifications next. | Android will ask about notifications next. |
| `transit_notices_denied` | Notifications are off for Glass in iOS's Settings, so the craft tells you what happened only when you open Trip. | Notifications are off for Glass in Android's settings, so the craft tells you what happened only when you open Trip. |
| `declaration_tripNotices_drives` | The notifications Glass has left with iOS for your craft: one at each hold on your plan, one at a crash, and the one crash warning. Glass also keeps which crash it last warned you of, so each gets one warning. iOS holds them on your phone until they are due, and nothing leaves the phone. | The notifications Glass has left with Android for your craft: one at each hold on your plan, one at a crash, and the one crash warning. Glass also keeps which crash it last warned you of, so each gets one warning, and that you've seen the card that comes before Android's question. Android holds their times on your phone until they are due, and nothing leaves the phone. |
| `declaration_tripNotices_after` | iOS drops the notices still waiting, and Glass forgets the warning it gave. Glass leaves new ones the next time your craft's flight changes or you leave Glass. | Android drops the notices still waiting, and Glass forgets the warning it gave and that you saw the card. Glass leaves new ones the next time your craft's flight changes or you leave Glass. |
| `declaration_tripShared_drives` | When you share a certificate from Trip, Glass hands iOS the PDF, and you choose where it goes. | When you share a certificate from Trip, Glass hands Android the PDF, and you choose where it goes. Glass writes the file in its own cache to hand it over, and deletes it the next time Trip opens. |
| `transit_done` | ("Done", written in the iOS app's code) | Done |
| `transit_channel` | (new: the notification channel's name in Android's settings) | Notices from your craft |
| `transit_channel_about` | (new: the channel's description in Android's settings) | A hold reached on your plan, a crash, and the crash warning if you set one. |
| `transit_places_search` | (new: iOS's own search field has no word of the app's) | Search |
| `transit_places_back` | (new: iOS's own back button) | Back |
| `transit_plan_earlier` | (new: iOS's own Edit mode moves a leg) | Move earlier |
| `transit_plan_later` | (new: iOS's own Edit mode moves a leg) | Move later |
| `transit_plan_remove` | (new: iOS's own swipe deletes a leg) | Remove this leg |
| `transit_plan_higher` | (new: iOS's own stepper has no words) | Higher |
| `transit_plan_lower` | (new: iOS's own stepper has no words) | Lower |

## The display's words

The iOS app holds these in its code, not its strings. Here they are strings, so they can be changed with the rest;
each is the same word the iOS app shows.

| keys | words |
|---|---|
| `transit_legend_sun` … `transit_legend_pluto` | Sun, Mercury, Venus, Earth, Moon, Mars, Jupiter, Saturn, Uranus, Neptune, Pluto |
| `transit_legend_c`, `_km_per_second`, `_km`, `_thousand_km`, `_million_km`, `_au` | c, km/s, km, thousand km, million km, AU |
| `transit_legend_seconds`, `_minutes`, `_hours`, `_days` | s, min, h, d |
| `transit_legend_ago`, `_to_go`, `_ahead`, `_system`, `_own`, `_behind` | ago, to go, ahead, UTC, ship, behind |

## Words that are not strings

- The certificate's sheet (its statement, its table's labels, its fine print) and the crash report's sentences are long
  texts the iOS app holds in its code. Here they are `core`'s `Certificate.Words.draft` and `Wreck.Words.draft`, the
  same texts. The sheet's title and office line are taken from `transit_certificate_title` and
  `transit_certificate_kicker`, which say the same.
- The tuning panel's Trip section (Debug and Beta only, `strings_tuning_trip.xml`) is the iOS panel's, word for word.

## Notes for the author

- `transit_notices_card_line`: iOS says "nothing runs while Glass is closed. iOS holds them on your phone until they
  are due". Android keeps a notice as an alarm and wakes Glass for a moment to post it, so the draft says that, and
  that one can come a few minutes late while the phone saves power (no exact-alarm permission is asked).
- `transit_notices_card_next` shows only where Android has its own prompt still to come (Android 13 and later).
- `declaration_tripNotices_*`: Android cannot say whether its prompt has been shown before, so Glass keeps that the
  card was seen (`transit.asked`); the draft names it.
- `declaration_tripShared_drives`: Android's share sheet takes a file, so the PDF is written to the app's cache to be
  handed over and deleted the next time Trip opens or a certificate is shared; the draft says so.
- `declaration_trip_drives` keeps iOS's "since nothing runs while Glass is closed": true of the flight here too.
- `declaration_microphone_drives_trip` is iOS's, word for word, and names Lines. No screen uses it yet: the
  declaration has no way to swap a row's words once Trip is found.
- The radio's three choices are Listen's own words (`listen_off`, `listen_songs`, `listen_room`), as on iOS.
- The radio's control is the word "Radio" on a chip, where iOS shows a waveform symbol.
