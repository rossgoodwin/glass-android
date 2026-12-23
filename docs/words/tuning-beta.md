# The Beta build's tuning panel: words that differ from iOS, or are new

Drafts for the author. Only testers see these: they are in the Debug and Beta builds and not in Release.

On iOS the panel's words are written in its code, not in the strings file. Here the panel's own words are in
`app/src/tuning/res/values/strings_tuning_beta.xml` and the switches' labels and hints are in `core`'s `Tuning.knobs`.
Everything not listed here is the iOS line, word for word (`tuning_title`, `tuning_title_changed`, `tuning_done`,
`tuning_default`, `tuning_send`, `tuning_paste`, `tuning_paste_none`, `tuning_pasted`, `tuning_reset`, and every
label and hint of the Compass, Tent and Listen switches and of `fares.perDay`).

| Key | iOS words | Android draft |
|---|---|---|
| `tuning_footer` | %d changed from the build's defaults. Beta only; the App Store build has none of this. | %d changed from the build's defaults. Beta only; the production build has none of this. |
| `fares.split`, label | Split around the crease | Split when wide |
| `fares.split`, hint | Open: timed left of the crease, untimed right; off for one column | Wide: timed on the left, untimed on the right; off for one column |

## Listen in Battery Saver

No new words. The notice a held choice shows is the one the pause already shows: `listen_paused_big` ("Battery Saver
on", the draft already recorded in `docs/words/listen.md` against the iOS "Low Power Mode on") and
`listen_paused_small` ("Listen paused", the iOS line).

One thing for the author to weigh: when a choice is held back, Listen is off and was never on, and the second line
still reads "Listen paused". iOS shows the same two lines for the same case.
