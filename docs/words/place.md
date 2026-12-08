# Words: the place

Strings in `app/src/main/res/values/strings_place.xml`. Every row here differs from the words of Glass for iOS, or is
new, and is a draft for the author. Strings not listed are the iOS words unchanged (`place_card_title`,
`place_card_more`, `place_card_ask`).

| Key | iOS words | Android draft |
|---|---|---|
| `place_card_line` | Glass draws the sky as it stands over you, from where this iPhone is, turns the compass to true north, and asks Apple for the weather there. iOS will ask for your location next. | Glass draws the sky as it stands over you, from where this phone is, turns the compass to true north, and asks MET Norway for the weather there. Android will ask for your location next. |
| `place_card_account` | (the iOS account: a fix good to a kilometer, the place held in memory only, Apple's weather service, no more than once every ten minutes, widgets and Find in the Sky) | When the glass comes on screen, Glass asks Android for your approximate location, once. Android gives it to within a couple of kilometers, and Glass rounds it to about a kilometer before keeping it. Glass draws the sky for that place and moves it only once you've gone 5 kilometers, since a new place starts the sky over. The same place turns the compass from magnetic to true north, and picks the Sea's nearest forecast place, on this phone.<br><br>One use of it leaves the phone: for Wind, Air and Cloud, Glass sends the rounded place to MET Norway, Norway's weather service, while the glass is on screen and no more than once every 15 minutes. MET Norway's answer also gives the height of the ground there, which brings the barometer's reading to sea level. Glass has no server, so nothing goes anywhere else.<br><br>Glass keeps the rounded place on this phone, so the sky is ready the next time you open it. It's on the declaration, where you can delete it. Android works out where you are, as it does for every app, and may use Google's services to do it (that part is between you and Google).<br><br>Without your location, the Sun, the Moon and everything past them wait for a place, the compass runs on magnetic north, and Wind, Air, Cloud and the Sea stay empty. |
| `place_card_not` | (new on this card; iOS has one button. The words are iOS's `pressure.card.not`) | Not now |
| `place_card_refused` | (new; nearest iOS words, `pressure.card.refused`: "Pressure needs your location and Motion & Fitness, and one of them is off for Glass. You can turn both on in Settings.") | Location is off for Glass, so the Sun, the Moon and everything past them wait for a place. You can turn it on in Settings. |
| `place_card_settings` | (new on this card. The words are iOS's `pressure.card.settings`) | Open Settings |

What differs in fact, behind the words: Android's app asks for the approximate location only, keeps the rounded place
(iOS keeps none), asks MET Norway where iOS asks Apple, and no more than once every 15 minutes where iOS says ten.
