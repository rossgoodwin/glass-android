# Words: the fare screen

Drafts for the author. Every other `fares_*` string in `strings_fares.xml` is the iOS app's, word for word.

| key | iOS words | Android draft |
|---|---|---|
| `fares_asterisk_note` | \*Except what Glass has to ask for, and none of it says who you are. A pass goes through Apple, and from then on you're dealing with Apple, on their side of the wall; to show these prices and check which passes you hold, Glass asks Apple's App Store each time it opens. While the glass is on screen, Glass sends your location, rounded to about a kilometer, to Apple's weather service for Wind, Air and Cloud. For the Sea, Kp, the news tone and the chatter it asks the board at board.rossgoodwin.com, which hands every Glass the same copy and gets nothing from Glass; your phone finds its own sea in that copy, so your location stays put. The board sees only your phone's internet address, as any website does, and keeps none of it. If you turn on the songs, Glass sends the board the push token iOS gives it, and the board keeps it only to send the songs. The declaration lists every one of these. | \*Except what Glass has to ask for, and none of it says who you are. A pass goes through Google Play, and from then on you're dealing with Google, on their side of the wall; to show these prices and check which passes you hold, Glass asks Google Play each time it opens. While the glass is on screen, Glass sends your location, rounded to about a kilometer, to MET Norway's weather service for Wind, Air and Cloud. For the Sea, Kp, the news tone and the chatter it asks the board at board.rossgoodwin.com, which hands every Glass the same copy and gets nothing from Glass; your phone finds its own sea in that copy, so your location stays put. The board sees only your phone's internet address, as any website does, and keeps none of it. The declaration lists every one of these. |
| `fares_noPrices` | Apple's prices didn't come through this time. | Google Play's prices didn't come through this time. |
| `fares_restore_none` | Apple has no passes for Glass on this Apple Account. | Google Play has no passes for Glass on this Google Account. |
| `fares_held` | (new) | You hold this pass now. You can buy it again when it ends. Any other pass adds to it today. |

Notes for the author:

- `fares_asterisk_note`: Apple became Google Play and Google; the weather service became MET Norway (the plan's
  choice); the sentence about the songs' push token is dropped, since the songs come after 1.0 on Android. It must
  be checked against the declaration once the weather and the board are wired.
- `fares_noPrices` also shows when Google Play can't be reached at all, and when the products aren't set up yet.
- `fares_held` is new: Google Play won't sell the same pass twice while the first still counts (see the comment at
  the top of `fares/Store.kt`), so pressing a pass you hold says this instead of opening Play's sheet.
- `fares_pending` is the iOS line unchanged ("The pass's time counts from your request."). Whether that is true on
  Google Play is on the hardware list: if Play stamps a slow payment with the time it was asked for, it's true.
- `fares_perDay` is the iOS "%@ a day" with Android's placeholder.
