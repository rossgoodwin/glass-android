# The Pilot's notes and the phone's own model: words

No word in the app changed. The band's four strings (`strings_shortcuts.xml`) are as they were; the compass sky's
line now shows, at the foot of the Instruments card.

Drafts for the author, **not in the app**: they wait on whether a model comes in (`docs/port/notes-model.md`).

| Key | iOS words | Android draft |
|---|---|---|
| `declaration_notes` | The Pilot's notes | same |
| `declaration_notes_drives` | Written on the phone by Apple's on-device model from the sky Glass draws for you and the instruments' readings. No place, no coordinates: only which way things stand and how high. Kept nowhere. | Written on the phone by its own on-device model, which is Google's, from the sky Glass draws for you and the instruments' readings. No place, no coordinates: only which way things stand and how high. Kept nowhere. |
| `notes_fold` | Written on this phone by Apple's on-device language model, from where things stand in your sky right now and what the instruments read. Glass keeps none of it; the note goes when Glass closes. The model can get a word wrong, so the glass itself is the reading. (It needs Apple Intelligence turned on.) | In the app now: "Written on this phone by its own on-device language model, ..." with no last sentence. With Google's model it could say: Written on this phone by Google's on-device language model, from where things stand in your sky right now and what the instruments read. Glass keeps none of it; the note goes when Glass closes. The model can get a word wrong, so the glass itself is the reading. (It needs a phone that has the model.) |

If Google's library is used as it is, one more line is needed, because the library reports its own use to Google.
A draft, for the declaration's row:

> Google's library for the model tells Google how it is used: the phone's model and Android version, Glass's
> version, an identifier for this installation, how long a note took and how long it was, and any error. Not the
> note, and not what it was written from.

(Google's page lists what is collected; the note and its facts are not on the list. It does not say so in as many
words.)

Trip's notices: no word changed. `transit_notices_card_line` still says "One can come a few minutes late while the
phone is saving power", which is still so in a deep sleep (`docs/port/transit-app.md`, "A notice's window").
