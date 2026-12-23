# Words: the usage clock, the pass's clock, codes, the boarding pass for hours of use

Drafts for the author. Compared with Glass for iOS at `8dd2a28`.

## The iOS words, word for word

`fares_timed_note`, `fares_pending`, `fares_perDay_use`, `fares_code`, `fares_code_open`, `fares_code_closed`,
`fares_code_redeem`, `pass_until`, `pass_voice`, `pass_voice_down`, `pass_voice_up`, `pass_voice_hint`, `live_use`.
The first two changed on iOS and are changed in place in `strings_fares.xml`; the rest are new, in
`strings_fares_clocks.xml`.

## Differ from iOS

| key | iOS words | Android draft |
|---|---|---|
| `fares_code_note` | A code opens Forever, the same as buying it. You type it into Apple's own sheet, and from then on it's a purchase on your Apple Account like any other, so Restore Purchases brings it back on any device you sign in to. | A code opens Forever, the same as buying it. You type it into Google Play's own screen, and from then on it's a purchase on your Google Account like any other, so Restore Purchases brings it back on any device you sign in to. |
| `live_card_line` | While your pass has eight hours or less to run, Glass shows its time left on the Lock Screen, beside the Moon as it looks from where you are. A six-hour or one-day pass shows its hours of use left instead. | While your pass has eight hours or less to run, Glass shows its time left in your notifications, beside the Moon's phase. A six-hour or one-day pass shows its hours of use left instead. |
| `live_card_account` | (the iOS account gained two things: "when your pass ends (or, for a six-hour or one-day pass, the hours of use it has left)", and "A six-hour or one-day pass shows from the start, with its hours of use left as they stood when you last had Glass open; nothing counts them down while you're away from Glass.") | The Android account as it stood in `docs/words/live.md`, with the same two additions, word for word. |

These two `live_card_*` rows replace the same rows in `docs/words/live.md`.

## Notes for the author

- `fares_timed_note` is the iOS line unchanged. Its last clause, "a second one bought on top starts when the first
  runs out", holds on Android for a different pass bought on top (a month on a week). The same pass twice is what
  `fares_held` already answers: Google Play won't sell a week while a week still counts. Six hours and a day can
  always be bought again, and add up, as the line says.
- `fares_pending` is the iOS line unchanged. Whether Play stamps a slow payment with the time it was asked for is
  still on the hardware list.
- The declaration's words for the meter are not here: the row belongs to the declaration. The iOS words, for whoever
  adds it: "Hours of use" / "How many hours of use you have left from six-hour and one-day passes, and which of your
  purchases Glass has already counted, so each pass goes in once. The meter runs only while Glass is open on your
  screen. Glass keeps it on this iPhone and nowhere else." / "Glass reads your purchases from Apple again and starts
  every six-hour and one-day pass on record at full." On Android: "this phone", "from Google Play", and "every
  six-hour and one-day pass Google Play still lists", since Play keeps no history.
- The settings sheet's line for hours of use on iOS is "%@ of use left" (`settings.fares.hours`); the settings sheet
  is not changed here.
- The boarding pass for hours of use reads "Hours of use left" with the figure ("5:42") in the notification's header.
