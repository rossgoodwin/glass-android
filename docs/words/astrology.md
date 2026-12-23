# Words: the Astrology view

Drafts for the author. Every string is in `app/src/main/res/values/strings_astrology.xml`: 24 for the view and its
row in settings, 3 for its row on the declaration. On iOS every one of these is itself still marked a draft.

## Strings that differ from iOS

| key | iOS words | Android draft |
|---|---|---|
| `astrology_birth_ask` | No zodiac shows without a birth date. Glass keeps yours on this iPhone and sends it nowhere. | No zodiac shows without a birth date. Glass keeps yours on this phone and sends it nowhere. |
| `astrology_kept` | Glass keeps this page’s switch, date, and choices as one record on this iPhone. The Declaration lists it and can delete it. | Glass keeps this page’s switch, date, and choices as one record on this phone. The Declaration lists it and can delete it. |

The other 25 are the iOS words as they are, key for key (dots turned to underscores). Two iOS keys carry their
placeholder in the name: `astrology.birth.picked %@` is `astrology_birth_picked` and `astrology.sun %@` is
`astrology_sun`, each with `%1$s` where iOS has `%@`.

## Notes for the author

- No new string was written. The sheet's "Done" is the settings sheet's own (`settings_done`).
- The date picker is Android's (Material's dialog): its own words ("Select date" and the like) and the system's "OK"
  and "Cancel" come with it, in the phone's language.
- The date is written in the phone's own long form ("March 14, 1984"), as on iOS.
- `astrology_kept` says "this page" for a view that is a sheet here. Left as iOS has it.
- The Sun's sign is named as the glass names it: among the constellations that can be "Scorpius" or "Ophiuchus".
