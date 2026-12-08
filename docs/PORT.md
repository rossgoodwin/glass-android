# What came from where

Glass for Android follows Glass for iOS. The iOS app's rules and arithmetic are plain Swift with recorded answers;
here they are plain Kotlin in `core/`, held by the same answers. Nothing is fetched or shared at build time: each
piece was carried across by hand.

| Here | What it is | From |
|---|---|---|
| `app/.../sky/` | The glass: the sky, the card, the instruments, drawn on a canvas | Kotlin that already drew an Android live wallpaper |
| `core/.../layers` | Which card or screen stands over which | The iOS rule, ported |
| `core/.../declaration` | Every record kept and every address called | The iOS rule, with Android's records |
| `risk/`, `settings/`, `declaration/` | The first screen, settings, the declaration | The iOS screens, in Compose |
| `goat/`, `apple/` | The sky test; the seven days | The iOS design, ported |
| `place/` | The ask, the rounding | The iOS design on Android's location service |
| `instruments/` | Readings and their spoken lines | iOS's shape; MET Norway and the phone's barometer in place of Apple's weather |
| `runes/` | The rune, its keyboard, the ledger | The iOS engine, ported with its answers |
| `fares/`, `live/` | Passes; the boarding pass | The iOS store's rules on Play Billing; a notification in place of a Live Activity |
| `listen/` | The songs, the microphone, the graph | The iOS design; see `docs/port/listen.md` |
| `look/`, `fold/` | Darkly and Brightly with the light; the hinge | New here, after the iOS rulings |
| `widget/`, `dream/`, `wallpaper/` | Android's own surfaces | New here |

Left behind on purpose: any web view, any page, any form, and the battery's weight on the instruments.
