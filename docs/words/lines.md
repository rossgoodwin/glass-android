# Lines: words that differ from iOS, or are new

Drafts for the author. Everything in `strings_lines.xml` not listed here is the iOS line, word for word: the card,
the door's name, the title, the lede, "Skip to the question", "Done", the tree's label, the real tree's line, the
three lines that ask before the tree is cut down, the share title, "How it's worked out", `lines_how`, the note's
paragraphs 1, 2, 3, 6, 7 and 10, the widget's name and description, and the declaration's rows apart from the two
below. The story's own words come from the story's file, as on iOS; it is kept outside this repository (see
`docs/port/lines.md`). Listen's button reuses Listen's
words (`listen_button`, `listen_on`, `listen_off`, `listen_songs`, `listen_room`). No string is new.

| Key | iOS words | Android draft |
|---|---|---|
| `lines_door_hint` | Opens Lines. | open Lines |
| `lines_kicker` | A story, told as a tool · Kept on this iPhone only | A story, told as a tool · Kept on this phone only |
| `lines_frame` | The frame: %@ | The frame: %1$s |
| `lines_note_p11` | The forks you’ve answered are kept on this iPhone, so a walk can be put down and picked up again. The declaration lists them and can delete them. The shutter hands its picture to iOS’s share sheet, and you choose where it goes. Nothing goes anywhere else. | The forks you’ve answered are kept on this phone, so a walk can be put down and picked up again. The declaration lists them and can delete them. The shutter hands its picture to Android’s share sheet, and you choose where it goes. Nothing goes anywhere else. |
| `declaration_linesWidget_drives` | A copy of the ways you’ve walked and the walk in progress, for the Tree widget, which can’t read Glass’s own records. It draws your tree on the Home Screen and in StandBy. | A copy of the ways you’ve walked and the walk in progress, for the Tree widget. It draws your tree on the Home screen. |
| `declaration_linesShared_drives` | When the shutter fires and you keep the picture, Glass hands iOS the picture, and you choose where it goes. | When the shutter fires and you keep the picture, Glass hands Android the picture, and you choose where it goes. |

## Where Android behaves differently, behind those words

- **`lines_door_hint`.** TalkBack reads a button's action after "Double-tap to", so the hint is the action alone.
- **`lines_frame`.** The same words; only the placeholder is written Android's way.
- **`declaration_linesWidget_drives`.** iOS says its widget can't read Glass's own records, and names StandBy.
  Neither is true here: the widget runs inside the app and reads the same book, and Android has no StandBy. The copy
  is still kept, so the widget stays empty until Lines has come up, and so it has a row and a delete of its own.
- **`lines_widget_description`** is the iOS line. Beside the copy, the widget reads the story the app carries (for
  the tree's shape) and whether Brightly is on (for its ground and ink), as the iOS widget does.
- **The dialog before the tree is cut down** has a Cancel button in Android's own word (`android.R.string.cancel`).
- **The rows on the declaration** (`declaration_linesMet`, `declaration_lines`, `declaration_linesWidget`,
  `declaration_linesShared`, each with `_drives` and, where kept, `_after`) are in `strings_lines.xml`.
- **"Keep the picture"** is the story's own label for the first answer once the shutter has fired, as on iOS. The
  share sheet's title is `lines_share_title`.
- **`lines_card_line`, a question for the author.** The card is the iOS card, word for word, and it ends "Its door
  stands over your rune". On iOS that is where the door is. Here the rune stands in the middle of the glass and the
  doors are a column at the bottom start, so the line is not true on this screen. A draft, if it should change:
  "Its door stands in the corner of the glass, a rune of its own that grows from the runes you keep, as yours does."
  Not changed without the author's word.
