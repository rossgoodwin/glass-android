# Listen: words that differ from iOS, or are new

Drafts for the author. Everything in `strings_listen.xml` not listed here is the iOS line, word for word
(`listen_button`, `listen_on`, `listen_off`, `listen_card_title`, `listen_card_line`, `listen_card_story`,
`listen_card_more`, `listen_card_not`, `listen_card_ask`, `listen_songs`, `listen_room`, `listen_refused`,
`listen_refused_open`, `listen_failed`, `listen_paused_small`).

| Key | iOS words | Android draft |
|---|---|---|
| `listen_card_next` | iOS will ask for the microphone next. | Android will ask for the microphone next. |
| `listen_paused_big` | Low Power Mode on | Battery Saver on |
| `listen_card_account`, paragraph 1 | N. Hell's music comes with Glass and plays from inside it. While it plays, Glass reads the music itself, not your microphone, into the same four numbers as below, and keeps none of it. iOS isn't asked for anything. Music from another app stops while it plays, as it would for any music app. In Lines, N. Hell's music moves the frame and the tree by figures that come with each piece, matched to where the piece has got to. | The same, with "Android isn't asked for anything." and without the sentence about Lines. |
| `listen_card_account`, paragraph 2 | With the microphone, Glass reads it about 20 times a second. [...] Glass holds no more than a tenth of a second of sound in memory at once, and each piece is gone once it has become numbers. [...] With the rune keyboard up, the lows and the low middles also set its keys dancing, unless you've turned that off. In Lines, they also move the frame and the tree. Nothing heard moves the sky [...] | The same, with "no more than a fraction of a second" (Android sets the length of its own microphone buffer, phone by phone, so a tenth can't be promised), and without the sentence about Lines. The sentence about the rune keyboard stays; it is true once the keyboard reads Listen's levels and has its own switch. |
| `listen_card_account`, paragraph 3 | Listen stops when you turn it off, when the glass leaves the screen and when Glass goes to the background. It keeps going in Lines, which opens over the glass. While the microphone is on, iOS shows its orange dot. It doesn't come back on by itself the next time you open Glass, and it pauses in Low Power Mode. | Listen stops when you turn it off, when the glass leaves the screen and when Glass goes to the background. While the microphone is on, Android shows its green indicator. If you leave Listen on, it picks up again the next time the glass is on the screen. It pauses in Battery Saver. |
| `listen_card_account`, paragraph 4 | Music from another app keeps playing while Glass listens to the microphone. With headphones on, the microphone hears the room and not your music, so the graph follows the room. (iOS lets no app hear what another app plays, Glass included.) | The first two sentences the same, then: Glass never reads what the phone itself plays. (Android can let an app do that; Glass doesn't.) |
| `listen_card_account`, paragraph 5 | The microphone is on the declaration with everything else Glass reads. Glass keeps nothing from it. The one thing it keeps is that you've seen this card, and the declaration can delete that too. | The microphone is on the declaration with everything else Glass reads. Glass keeps nothing from it. What it keeps is that you've seen this card, whether Listen is on and which of the two it draws to, and the declaration can delete that too. |

## Where Android behaves differently, behind those words

- **The choice is kept.** On iOS whether Listen was on is kept nowhere, and it never comes back on by itself. Here
  the on/off choice is kept (the Book's `listen`), so Listen left on picks up when the glass is next on screen, and
  Android's green indicator shows. If the author wants the iOS behavior, paragraphs 3 and 5 go back to the iOS lines.
- **The card has two buttons while asking.** iOS shows only Continue before its prompt. Here "Not now" stands beside
  it (the iOS words, from its refused card).
- **The row is a switch in settings**, not a button on the glass. Off, a press offers "Music by N. Hell" and "The
  microphone" (the iOS menu's two lines); on, the row shows which under its name.
