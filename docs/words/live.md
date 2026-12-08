# Words: the boarding pass

Drafts for the author. `live_card_title`, `live_card_more`, `live_card_ask`, `live_pass` and the eight `live_moon_*`
names are the iOS app's, word for word. The iOS "Gate closed" and "Time left" aren't used: Android clears the
notification at the pass's end, and the countdown needs no label.

| key | iOS words | Android draft |
|---|---|---|
| `live_channel` | (new: the notification channel's name in Android's settings) | Boarding pass |
| `live_channel_about` | (new: the channel's description in Android's settings) | Your pass's time left, in its last eight hours. |
| `live_card_line` | While your pass has eight hours or less to run, Glass shows its time left on the Lock Screen, beside the Moon as it looks from where you are. | While your pass has eight hours or less to run, Glass shows its time left in your notifications, beside the Moon's phase. |
| `live_card_account` | Glass puts your boarding pass on the Lock Screen as a Live Activity, and in the Dynamic Island on an iPhone that has one. iOS counts the time down by itself. No update reaches it from outside the phone; Glass has no server to send one from. / While it shows, iOS holds three things for Glass: when your pass ends, the Moon's phase, and which way its lit side turns. Glass works out the turn on the phone from where you are, the same way it turns the Moon on the glass, and gives iOS the angle alone. Without your location, the Moon shows as the Northern Hemisphere sees it. Glass sets the phase and the turn again each time you open it. iOS may also show the pass on your paired Apple Watch, or on your Mac through iPhone Mirroring; Glass sends it nowhere itself. / A pass with more than eight hours left shows the first time you open Glass in its last eight (iOS ends a Live Activity after eight hours). Untimed glass has no time left, so it gets none. Swipe it away and it stays away for that pass; a pass bought on top brings it back. Settings, Glass, Live Activities turns it off altogether. / It's all on the declaration, which can delete it: that you've seen this card, and the end of any pass you swiped away. | Glass puts your boarding pass in your notifications, where it stays until your pass ends. Android counts the time down by itself. No update reaches it from outside the phone; Glass has no server to send one from. / While it shows, Android holds two things for Glass: when your pass ends, and the Moon's phase. Glass works out the phase on the phone and sets it again each time you open it. Android may also show the pass on a paired watch; Glass sends it nowhere itself. / A pass with more than eight hours left shows the first time you open Glass in its last eight. Untimed glass has no time left, so it gets none. Swipe it away and it stays away for that pass; a pass bought on top brings it back. Settings, Apps, Glass, Notifications turns it off altogether. / It's all on the declaration, which can delete it: that you've seen this card, and the end of any pass you swiped away. |
| `live_card_next` | iOS will ask on the Lock Screen whether to allow it. | Android will ask whether Glass may send notifications. |

Notes for the author:

- The notification shows the Moon's phase by name, not a picture, so the place plays no part and the card's account
  doesn't mention location.
- `live_card_next` shows only where Android has its own prompt (Android 13 and later).
- On Android 16 and later the notification also carries a progress bar over the pass's last eight hours; the account
  doesn't name it.
