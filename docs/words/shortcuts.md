# Words: shortcuts, Find in the Sky, the instruments' card, the Pilot's notes, and tablets

Strings live in `app/src/main/res/values/strings_shortcuts.xml` and, for tablets,
`app/src/main/res/values-sw600dp/strings_tablet.xml`. Everything here is a draft for the author unless marked "same".

## Shortcuts (new: Android's own)

A shortcut has two names: a short one (under the icon when it is dragged to the home screen; Android suggests about
10 characters) and a long one (in the list a long press on the app's icon opens; about 25).

| key | iOS words | Android draft |
|---|---|---|
| `shortcut_where_short` | Find in the Sky (the intent's title) | Find in the Sky (same; 15 characters, so a launcher may cut it. "Find" would fit) |
| `shortcut_where_long` | Find in the Sky | Find in the Sky (same) |
| `shortcut_instruments_short` | none | Instruments |
| `shortcut_instruments_long` | Show or Hide Instruments (the intent's title) | Read the Instruments (the shortcut shows readings; there is no view to show or hide) |
| `shortcut_brightly_short` | Brightly (the control's name) | Brightly (same) |
| `shortcut_brightly_long` | Darkly or Brightly (the intent's title) | Darkly or Brightly (same) |
| `shortcut_done` | none | Done |

## Find in the Sky

| key | iOS words | Android draft |
|---|---|---|
| `where_title` | Find in the Sky | same |
| `where_ask` | Which one? The Sun, the Moon, a planet or Pluto. | same. On iOS Siri asks it; here it is the card's first line, above ten buttons |
| `where_body_sun` ... `where_body_pluto` | Sun, Moon, Mercury, Venus, Mars, Jupiter, Saturn, Uranus, Neptune, Pluto | same |
| `where_point_north` ... `where_point_northwest` | north ... northwest | same |
| `where_up` | %1$@ is in the %2$@, %3$lld° above the horizon. | same |
| `where_down` | %1$@ is below the horizon in the %2$@, %3$lld° down. | same |
| `where_risk` | Open Glass first. There's a screen to read before it shows you any sky. | same. The card only stands over the glass, so in practice this line never shows |
| `where_noSky` | Open Glass and take the GOAT first. It decides how much sky you get. | same. As above |
| `where_past` | %@ isn't in your sky. The GOAT decides how far it reaches. | same |
| `where_noPlace` | Glass has no location for you yet. If location is on for Glass in Settings, open the app once, then ask again. | Glass has no location for you yet. If location is on for Glass in Settings, give it a moment, then ask again. (The app is already open when the card shows.) |

Not carried over: `where.description` (Android's shortcut has no description), `where.body`, `where.body.sun.the`,
`where.body.moon.the` (Siri's).

## The instruments' card (new)

| key | iOS words | Android draft |
|---|---|---|
| `instruments_card_title` | none | Instruments |

Each line on the card is an instrument's name and its reading, in the words already approved for TalkBack
(`docs/words/instruments.md`). No new words.

Not carried over: `instruments.title`, `instruments.description` (they describe a toggle).

## The Pilot's notes (no build shows these yet)

| key | iOS words | Android draft |
|---|---|---|
| `notes_title` | The Pilot's notes | same |
| `notes_fold` | Written on this phone by Apple's on-device language model, from where things stand in your sky right now and what the instruments read. Glass keeps none of it; the note goes when Glass closes. The model can get a word wrong, so the glass itself is the reading. (It needs Apple Intelligence turned on.) | Written on this phone by its own on-device language model, from where things stand in your sky right now and what the instruments read. Glass keeps none of it; the note goes when Glass closes. The model can get a word wrong, so the glass itself is the reading. (The last sentence is dropped until there is a model to name a setting for.) |
| `notes_voiceover` | The Pilot's note | same (read by TalkBack before the note) |
| `notes_compass` | Your sky holds only the compass for now, and it finds north without any help from me. Whenever you'd like me to have more to write about, the GOAT is always open for another go. | same |

Not carried over yet: `declaration.notes`, `declaration.notes.drives`. The declaration needs the row when a model
lands; its iOS words name Apple's model and will need a draft then.

## Tablets

On a screen whose shorter side is 600dp or more, every string that names the phone reads "tablet" instead. The
tablet words are made by `tools/tablet/words.py` from the phone's words, by these rules and no others:

- "every phone" becomes "every Glass" (the board's one copy is for every user's device)
- "the / your / this / a / each phone" becomes "the / your / this / a / each tablet"

Kept as they are: `listen_card_story` (the Pilot's own story, about his phone) and `declaration_hinge_drives` (a
folding phone).

One thing for the author to weigh: a folding phone opened flat is also 600dp or more on its shorter side, so it reads
"tablet" while open and "phone" while shut. iOS picks by the kind of device, which Android does not offer as a
resource rule. If that reads wrong, "device" in place of "tablet" is one line in the tool.

Twenty keys have tablet words today (`python3 tools/tablet/words.py --list` prints each pair):

| key | Phone | Tablet draft |
|---|---|---|
| `declaration_confirm` | Delete from this phone? | Delete from this tablet? |
| `declaration_kept` | Kept on this phone | Kept on this tablet |
| `declaration_sent` | Sent off this phone | Sent off this tablet |
| `declaration_kept_note` | ... Your phone's backups include them ... | ... Your tablet's backups include them ... |
| `declaration_motion_drives` | Which way the phone faces ... | Which way the tablet faces ... |
| `declaration_barometer_drives` | The air pressure where your phone is ... | The air pressure where your tablet is ... |
| `declaration_location_drives` | ... found on this phone in the board's copy ... | ... found on this tablet in the board's copy ... |
| `declaration_weather_drives` | ... MET Norway sees your phone's internet address ... | ... your tablet's internet address ... |
| `declaration_board_drives` | ... the same copy for every phone, from which your phone picks ... | ... the same copy for every Glass, from which your tablet picks ... |
| `fares_asterisk` | No data leaves your phone.* | No data leaves your tablet.* |
| `fares_asterisk_note` | each "your phone" / "the phone" | "your tablet" / "the tablet" |
| `fares_ended` | Everything Glass keeps is still on your phone ... | ... still on your tablet ... |
| `listen_card_account` | each "your phone" / "the phone" | "your tablet" / "the tablet" |
| `live_card_account` | No update reaches it from outside the phone ... | ... from outside the tablet ... |
| `widget_description` | ... the place Glass keeps on this phone ... | ... on this tablet ... |
| `dream_description` | The glass while your phone charges ... | The glass while your tablet charges ... |
| `wallpaper_description` | ... It rests when your phone is still ... | ... when your tablet is still ... |
| `place_card_line` | ... from where this phone is ... | ... from where this tablet is ... |
| `place_card_account` | each "your phone" / "the phone" | "your tablet" / "the tablet" |
| `notes_fold` | Written on this phone by its own ... | Written on this tablet by its own ... |

### Proposed, not in the app: a device with no compass

iOS added a line to Settings for a device that reports no compass. Android has none yet (the settings sheet is
another feature's file). A draft, should it be wanted:

| key | iOS words | Android draft |
|---|---|---|
| `settings_compass_none` | This iPad reports no compass, so Glass can't tell which way you face, and north stays at the top of the glass. The Sun, the Moon, and the planets line up with the real ones while you face true north with the screen in front of you, or, with the iPad lying flat, while its top edge points north. | This tablet reports no compass, so Glass can't tell which way you face, and north stays at the top of the glass. The Sun, the Moon, and the planets line up with the real ones while you face true north with the screen in front of you, or, with the tablet lying flat, while its top edge points north. (On a phone: "This phone reports no compass ...", "with the phone lying flat".) |
