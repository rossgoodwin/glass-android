# Words: the Sea, the tide and the news tone

Strings in `app/src/main/res/values/strings_sea_tide_tone.xml`: the Sea's card, the News tone's card, and what
TalkBack says for the tide alone. Every string not listed here is the iOS words unchanged (only `%@` becomes `%1$s`).
The rows below are drafts for the author.

## Changed from the iOS words

| Key | iOS words | Android draft |
|---|---|---|
| `tone_card_which_english` | This iPhone shows the tone of news written in English, since its Region is the United States or the United Kingdom. | This phone shows the tone of news written in English, since its region is the United States or the United Kingdom. |
| `tone_card_which_unset` | This iPhone shows the tone of news written in English, since it names no Region. | This phone shows the tone of news written in English, since it names no region. |
| `tone_card_which_world` | This iPhone shows the tone of news in every language GDELT reads, since its Region is neither the United States nor the United Kingdom. | This phone shows the tone of news in every language GDELT reads, since its region is neither the United States nor the United Kingdom. |
| `tone_card_which_missing` | This iPhone's Region calls for the tone of news in every language GDELT reads. The board has no such reading at the moment, so for now Glass shows the tone of news written in English. | This phone's region calls for the tone of news in every language GDELT reads. The board has no such reading at the moment, so for now Glass shows the tone of news written in English. |
| `tone_card_which_old` | This iPhone's Region calls for the tone of news in every language GDELT reads. The board's newest reading of it is more than two hours old, so for now Glass shows the tone of news written in English. | This phone's region calls for the tone of news in every language GDELT reads. The board's newest reading of it is more than two hours old, so for now Glass shows the tone of news written in English. |
| `tone_card_account` | GDELT reads the world's news as it comes out, in English and in 65 other languages that it translates by machine, and gives each article a tone: above zero for brighter words, below for darker. The board at board.rossgoodwin.com asks GDELT at least every half hour, once for every Glass, and works out two figures: one from the news written in English, and one from the news in every language together. Each figure sets the last day's average tone against the last week's, counted in the week's own usual swing, so +1.0 means a day brighter than the week by one such swing.<br><br>GDELT's figures run behind the clock, by a few minutes for the news in English and sometimes by most of an hour for the translated news, so the newest reading can run an hour old. Glass draws the sphere the same either way and gives the reading's age here. After two hours with nothing newer, the sphere goes dark.<br><br>Every Glass gets the same copy with both figures in it. Your phone picks one by its Region, set in Settings under General, Language & Region: news in English for the United States and the United Kingdom, news in every language anywhere else, and the English figure whenever the every-language figure is missing or more than two hours old. The request to the board carries nothing of yours, and the board never hears which figure your phone shows. Glass holds the reading in memory and writes none of it down. | GDELT reads the world's news as it comes out, in English and in 65 other languages that it translates by machine, and gives each article a tone: above zero for brighter words, below for darker. The board at board.rossgoodwin.com asks GDELT at least every half hour, once for every Glass, and works out two figures: one from the news written in English, and one from the news in every language together. Each figure sets the last day's average tone against the last week's, counted in the week's own usual swing, so +1.0 means a day brighter than the week by one such swing.<br><br>GDELT's figures run behind the clock, by a few minutes for the news in English and sometimes by most of an hour for the translated news, so the newest reading can run an hour old. Glass draws the sphere the same either way and gives the reading's age here. After two hours with nothing newer, the sphere goes dark.<br><br>Every Glass gets the same copy with both figures in it. Your phone picks one by its region, which comes with the language you chose in Settings under System, Languages: news in English for the United States and the United Kingdom, news in every language anywhere else, and the English figure whenever the every-language figure is missing or more than two hours old. The request to the board carries nothing of yours, and the board never hears which figure your phone shows. Glass holds the reading in memory and writes none of it down. |
| `declaration_board_drives` (in `strings_declaration.xml`) | ...Glass shows the one for this iPhone's Region setting (English for the United States and the United Kingdom, every language anywhere else). The board never hears which... | ...Glass shows the one for this phone's region setting (English for the United States and the United Kingdom, every language anywhere else). The board never hears which... |
| `declaration_location_drives` (in `strings_declaration.xml`) | ...found on this iPhone in the board's copy (Board, below), or its nearest tide gauge or stretch of coast, found in tables that come with Glass; ... | ...found on this phone in the board's copy (Board, below), or its nearest tide gauge or stretch of coast, found in tables that come with Glass; ... |

Two questions in these drafts:

- **"Region."** iOS has a setting of that name. Android has none on most phones: the region comes with the language
  chosen under Settings, System, Languages. The drafts say "region" in lower case and `tone_card_account` names that
  path. Phones differ in what they call it.
- **The two declaration rows** take the sentences iOS added for the tide's tables and the two tones, with "iPhone"
  turned to "phone" and "Region" to "region".

## New here

iOS spells a distance and an age with its own formatters. Android has these strings instead; in English they read
as the iOS card does ("59 km", "37 mi", "1 hour, 5 minutes").

| Key | iOS words | Android draft |
|---|---|---|
| `sea_card_km` | (the system's) | %1$d km |
| `sea_card_mi` | (the system's) | %1$d mi |
| `span_days` | (the system's) | %d day / %d days |
| `span_hours` | (the system's) | %d hour / %d hours |
| `span_minutes` | (the system's) | %d minute / %d minutes |
| `span_join` | (the system's) | %1$s, %2$s |
