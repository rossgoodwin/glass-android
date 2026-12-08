# Words: the two looks (Darkly, Brightly) and the fold

Strings live in `app/src/main/res/values/strings_look.xml`. The fold has no words of its own.

Both strings are the iOS control's approved words, unchanged. Where they show differs, since Android has no Control
Center: so the places are listed here for the author.

| key | iOS words | Android draft | Where it shows on Android |
|---|---|---|---|
| `brightly_control` | Brightly | Brightly (same) | The tile's name in Quick Settings and in its edit list |
| `brightly_control_description` | Opens Glass in Brightly, or back in Darkly. | Opens Glass in Brightly, or back in Darkly. (same) | The tile service's description, which Android may show in the app's system details |

Not carried over: `brightly.title` ("Darkly or Brightly") and `brightly.description`, the iOS intent's own name and
description. Android's tile has no second name to give.

Unspoken choices that touch what a user meets, for the author to change:

- The tile opens Glass as it turns the mode, as the iOS control does, so the words "Opens Glass" stay true. If it
  should turn the mode without opening Glass, the description needs new words.
- The tile shows lit while the mode is Brightly, and dim in Darkly. Android adds its own "On" and "Off" for TalkBack.
