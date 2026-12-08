# Words: runes

The rune keyboard, its settings, the ledger, the tally and the shared text use the iOS app's approved words as they
stand, under the same keys with dots turned to underscores, in `app/src/main/res/values/strings_runes.xml`. Ported
from the iOS app at commit 85dac71.

No word was rewritten. The only changes are the ones Android's string format forces, and the lines left behind.

## Changed

| key | iOS words | Android draft |
| --- | --- | --- |
| `rune_key` | Rune, lines: %lld | Rune, lines: %1$d |
| `rune_set_fewest` | Fewest lines: %lld | Fewest lines: %1$d |
| `rune_set_most` | Most lines: %lld | Most lines: %1$d |
| `rune_ledger_of` | Stands for %lld runes | Stands for %1$d runes |
| `rune_tally_noisy` | With only %lld kept, these figures are mostly noise. They start to mean something around twenty. | With only %1$d kept, these figures are mostly noise. They start to mean something around twenty. |
| `rune_tally_whole` | These count the %lld runes Glass keeps whole, your latest. | These count the %1$d runes Glass keeps whole, your latest. |
| `rune_tally_partial` | Older runes wear down as you type. Glass keeps parts of them, standing for %lld more, back to your first. | Older runes wear down as you type. Glass keeps parts of them, standing for %1$d more, back to your first. |
| `rune_share_text_rune` | My rune: %@ | My rune: %1$s |

The words are the same; only the placeholder is Android's.

## Not carried

| key | iOS words | Android draft |
| --- | --- | --- |
| `rune_share_text_foot` | (the line that points at the file of runes sent beside the text) | none: Android shares the text file alone, so there is no second file to point at |
| `rune_intro_behind` | (the second line of the introduction card) | none: the card shows `rune_intro_line` alone |
| the arrivals sheet and the overflow page | (their titles, buttons and notes) | none: neither screen is built on Android yet |

## New

None.
