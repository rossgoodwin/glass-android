# Words: the funnel, the units, the compass's line

Drafts for the author. Every string in `strings_funnel_units.xml` that isn't in this table is the iOS app's
words, as they are (the keys with dots turned to underscores).

| key | iOS words | Android draft |
|---|---|---|
| `funnel_intro_p2` | The tool is the spheres. You may have seen them in the pictures on the App Store: a large one in the middle that draws the sky around you, and eight small ones around it, each with one reading of the world (the pressure, the wind, the sea, and five more). | The same, with "on Google Play". |
| `funnel_opening_p1` | A sphere that needs your location, or this iPhone's barometer, starts dark. Pressure needs both. Wind, Air, Cloud, the Sea, and the sky in the middle need your location. Kp, the news tone, and the chatter need nothing from you, so they light by themselves. | A sphere that needs your location starts dark. Pressure, Wind, Air, Cloud, the Sea, and the sky in the middle all need it. Kp, the news tone, and the chatter need nothing from you, so they light by themselves. |
| `funnel_opening_p2` | You light the rest yourself, on the glass. A card says what Glass will read and what it keeps, and then iOS asks its own question, one permission at a time. (iOS makes every app ask this way.) Say no to any of them and that sphere stays dark while the others carry on. | You light the rest yourself, on the glass. A card says what Glass will read and what it keeps, and then Android asks its own question. (Android makes every app ask this way.) Say no and those spheres stay dark while the others carry on. |
| `funnel_opening_p3` | Nothing in this paperwork asks iOS for anything. The sheets explain, and the asking waits for the glass. | The same, with "Android". |
| `funnel_skip_p1` | ... The units follow this iPhone's own settings, and the spheres go unexplained. | The same, with "this phone's". |
| `funnel_p01_place_p1` | The middle sphere draws the sky as it stands over one place, wherever this iPhone happens to be. Glass doesn't ask for your location on this sheet. On the glass, a card explains what your location gets used for, and iOS asks after it. | The same, with "this phone" and "Android". |
| `funnel_p01_units_p1` | Air reads in degrees Celsius or Fahrenheit. Until you pick, Glass goes by the Temperature set in this iPhone's Language & Region settings. | Air reads in degrees Celsius or Fahrenheit. Until you pick, Glass goes by this phone's region, and by its Temperature setting where the phone has one. |
| `funnel_p02_p2` | Pressure comes from this iPhone's own barometer, corrected to sea level with your altitude, the way weather reports give it. Wind, Air, and Cloud come from Apple's weather service, which Glass asks about the place you're in, rounded to about a kilometer. | Pressure comes from this phone's own barometer, corrected to sea level with the height of the ground where you are, the way weather reports give it. Wind, Air, and Cloud come from MET Norway, Norway's weather service, which Glass asks about the place you're in, rounded to about a kilometer. |
| `funnel_p02_p3` | All four need your location, so all four start dark. Tap Pressure on the glass and it asks for what it needs. The other three light once Glass has your location, and a tap on any of them shows where its figure comes from. | All four need your location, so all four start dark. They light once Glass has your location. |
| `funnel_p02_altitude`, `funnel_p02_ipad` | Altitude / An iPad with Wi-Fi alone has no GPS ... | (left out: no altitude field here) |
| `funnel_p03_p2` | The compass rules it. Which way the phone faces turns the sphere, and how the phone leans tilts it, so north on the glass stays north of you. A firm shake swaps the sky for the instruments, and another swaps it back. | The same without its last sentence: a shake doesn't swap anything on Android today. If that swap is ported, the sentence comes back. |
| `funnel_p03_p3` | iOS asks no permission for motion, so this part works from the first second. Glass reads it while the glass shows and keeps none of it. | The same, with "Android". |
| `funnel_p07_p2` | ... An iPhone whose Region is the United States or the United Kingdom shows the first, and any other iPhone shows the second. The phone picks by itself, from its Language & Region settings, and the board never hears which. | ... A phone whose region is the United States or the United Kingdom shows the first, and any other phone shows the second. The phone picks by itself, from its language and region settings, and the board never hears which. |
| `funnel_p10_dark_pressure` | Pressure: tap it on the glass. | (left out: Pressure lights with the location) |
| `funnel_p10_dark_place` | Wind, Air, Cloud, the Sea, and the sky itself: once Glass has your location. | Pressure, Wind, Air, Cloud, the Sea, and the sky itself: once Glass has your location. |
| `funnel_p10_no` | You can change a no to iOS later in Settings, under Glass. | You can change a no to Android later in the phone's Settings, under Apps, Glass, Permissions. |
| `settings_units_note` | Air reads in the degrees you pick here. Until you pick, Glass goes by the Temperature set in this iPhone's Language & Region settings. Wind stays in knots and Pressure in hectopascals either way. | Air reads in the degrees you pick here. Until you pick, Glass goes by this phone's region, and by its Temperature setting where the phone has one. Wind stays in knots and Pressure in hectopascals either way. |
| `declaration_units_drives` | Whether Air reads in degrees Celsius or Fahrenheit, once you've picked in Settings. Until then Glass keeps nothing here and goes by this iPhone's Temperature setting. | Whether Air reads in degrees Celsius or Fahrenheit, once you've picked in Settings. Until then Glass keeps nothing here and goes by this phone's region and Temperature setting. |
| `declaration_units_after` | Air goes back to this iPhone's Temperature setting. | Air goes back to this phone's region and Temperature setting. |
| `settings_compass_none` | This iPad reports no compass, so Glass can't tell which way you face, and north stays at the top of the glass. The Sun, the Moon, and the planets line up with the real ones while you face true north with the screen in front of you, or, with the iPad lying flat, while its top edge points north. | The same, with "This device" and "the device". |

## Two sheets that wait on other work

These two are the iOS words (platform words adapted), and they are true on Android only once the matching work
lands. Until then the drafts on the right hold.

| key | True once | Draft until then |
|---|---|---|
| `funnel_p05_p3` | The Sea reaches 75 kilometers and the phone works out a tide where no forecast place is near. | NOAA's places crowd the coasts of the United States and thin out elsewhere. With none within 25 kilometers of you, the Sea stays empty. |
| `funnel_p07_p2` | The board's copy carries the tone twice and the phone picks by its region. | Both come from the board, at board.rossgoodwin.com. It reads the tone from GDELT (a public index of the world's news), the posts from Bluesky's public feed, and Kp from NOAA, once for every Glass, and hands each phone the same copy. |

## Checked

No string in the file names another maker's phone, store or screen reader (`FunnelSourcesTest` holds it).
`weather_voice_temp_f` ("%1$d degrees Fahrenheit") is the iOS app's `weather.voice.temp.f`, here for the
instruments' spoken line.
