# Words: the apple

Drafts for the author. Every string the apple shows is in `app/src/main/res/values/strings_apple.xml`. Where the
screen is the same screen as on Glass for iOS, the words are the iOS words, unchanged; only what differs is listed.

## Open question for the author: an apple, or Android's own fruit?

On Glass for iOS the fruit at the middle of the glass is an apple, and it is also a gentle joke about the platform
it runs on. On Android that joke has no platform to land on. Whether Android keeps the apple or gets a fruit of its
own is the author's call, and nothing here decides it.

What is built: the apple, as on iOS, shape for shape. So that the answer costs little either way, the drawing sits
behind one small interface, `Fruit` (`app/src/main/java/com/rossgoodwin/glass/apple/Fruit.kt`): a fruit draws
itself after so many bites and says what TalkBack reads for it. The record (a first day and a latest day), the week
of six bites and the introduction's script don't change with the fruit. Another fruit would need:

- its drawing, whole through six bites to what is left at the end, as a second `Fruit`;
- its own words for the eight strings below, since six of them say "apple" or "core".

## Strings that differ from iOS

| key | iOS words | Android draft |
|---|---|---|
| `apple_intro_bitten` | An apple with %lld bites taken | one: "An apple with %d bite taken"; other: "An apple with %d bites taken" |
| `apple_intro_day` | Day %lld | Day %d |

`apple_intro_bitten` is a plural on Android, so TalkBack says "1 bite" on the second day; the wording is otherwise
the same. `apple_intro_day` changes only the number's placeholder.

## Strings the same as iOS

`apple_intro_line1`, `apple_intro_line2`, `apple_intro_line3`, `apple_intro_ask`, `apple_intro_whole`,
`apple_intro_core`.
