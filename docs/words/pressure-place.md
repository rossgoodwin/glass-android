# Words: Pressure's altitude and the typed place

Strings in `app/src/main/res/values/strings_pressure_place.xml`. Every row here differs from the words of Glass for
iOS, or is new, and is a **draft for the author**. Strings not listed are the iOS words unchanged: `altitude_field`,
`altitude_unit`, `altitude_unit_feet`, `altitude_unit_meters`, `altitude_clear`, `altitude_more`,
`settings_altitude`, `place_typed_using`, `place_typed_field`, `place_typed_find`, `place_typed_missed`,
`place_typed_more`, `place_refresh`, `place_refresh_done`, `declaration_altitude`, `declaration_typedPlace`,
`declaration_geocode`.

## Only "iPhone" became "phone"

| Key | iOS words | Android draft |
|---|---|---|
| `place_typed_device` | Glass uses this iPhone's location. | Glass uses this phone's location. |
| `place_typed_clear` | Use this iPhone's location | Use this phone's location |
| `declaration_typedPlace_after` | Glass goes back to this iPhone's location. | Glass goes back to this phone's location. |

## Changed, because the facts differ on Android

| Key | iOS words | Android draft |
|---|---|---|
| `altitude_closer` | Apple's weather covers the whole area your Wi-Fi places you in, so the altitude Glass works out from it can miss yours by several meters. If you know your altitude, type it here, in feet or meters, to make Pressure more precise. Glass uses it in place of the one it works out, and you can change it later in Settings. | Glass takes the height of the ground at your place, rounded to about a kilometer, from MET Norway's weather, so it can miss yours by several meters, and by more in a tall building or on a hillside. If you know your altitude, type it here, in feet or meters, to make Pressure more precise. Glass uses it in place of the ground's height, and you can change or clear it here. |
| `settings_altitude_note` | Pressure needs your altitude to bring the barometer's reading to sea level. Where this iPhone gives none of its own, Glass works one out from Apple's weather, or uses the one you type here, in feet or meters, which comes first and is more precise. Glass keeps it on this iPhone until you change or clear it, and it's on the declaration. | Pressure needs your altitude to bring the barometer's reading to sea level. Android gives Glass none with an approximate location, so Glass uses the height of the ground at your place, from MET Norway's weather, or the one you type here, in feet or meters, which comes first and is more precise. Glass keeps it on this phone until you change or clear it, and it's on the declaration. |
| `pressure_card_none` | This iPhone has no barometer Glass can read, so Pressure stays empty. | This phone has no barometer Glass can read, so Pressure shows MET Norway's sea-level pressure for your place, from the same answer that gives Wind, Air and Cloud. |
| `pressure_card_altitude_typed` | Pressure uses the altitude you typed in, since this iPhone gives none of its own. Glass keeps it on this iPhone, on the declaration, until you change or clear it. | Pressure uses the altitude you typed in. Glass keeps it on this phone, on the declaration, until you change or clear it. |
| `pressure_card_altitude_weather` | This iPhone gives Glass no altitude, so Glass works one out from Apple's sea-level pressure for your place and the barometer's own reading, and the barometer moves the needle from there. | Glass has no altitude for this phone, so it works one out from MET Norway's sea-level pressure for your place and the barometer's own reading, and the barometer moves the needle from there. |
| `pressure_card_altitude_none` | This iPhone hasn't given Glass an altitude, and Pressure needs one to bring the barometer's reading to sea level. Type yours in, or wait for Apple's weather to give Glass one. | Glass has no altitude for this phone yet, and Pressure needs one to bring the barometer's reading to sea level. Type yours in, or wait for MET Norway's weather to give Glass one. |
| `settings_place_note` | Glass draws the sky and asks for the weather and the Sea for where this iPhone says it is. If that's off, type an address, or a latitude and longitude, and Glass uses it instead. Figures stay on this iPhone; an address goes to Apple's maps service, which finds it. Glass keeps the place it finds, to about a kilometer, until you clear it, and it's on the declaration. Refresh location has this iPhone look again. | Glass draws the sky and asks for the weather and the Sea for where this phone says it is. If that's off, type an address, or a latitude and longitude, and Glass uses it instead. Figures stay on this phone; an address goes to the address service Android has on this phone (Google's, on most phones), which finds it. Glass keeps the place it finds, to about a kilometer, until you clear it, and it's on the declaration. Refresh location has this phone look again. |
| `declaration_altitude_drives` | The altitude you typed in, in whole meters, for Pressure. Glass uses it only while this iPhone gives no altitude of its own, and it never holds your location. | The altitude you typed in, in whole meters, for Pressure. Glass uses it in place of the height of the ground at your place, and it never holds your location. |
| `declaration_altitude_after` | Pressure goes back to the altitude this iPhone gives, or works one out from Apple's weather. | Pressure goes back to the height of the ground at your place, from MET Norway's weather. |
| `declaration_typedPlace_drives` | The place you typed, as a latitude and longitude rounded to about a kilometer, for the sky, the weather, and the Sea. Glass uses it in place of this iPhone's location until you clear it, and never keeps the address. | The place you typed, as a latitude and longitude rounded to about a kilometer, for the sky, the weather, and the Sea. Glass uses it in place of this phone's location until you clear it, and never keeps the address. While it stands, Your place holds the same place. |
| `declaration_geocode_drives` | An address you type for your place goes to Apple's maps service, which finds it, once each time you press Find, and nothing else of yours goes with it. A latitude and longitude typed as figures never leave this iPhone. Glass keeps none of the address, only the place Apple finds, rounded, under Typed place. | An address you type for your place goes to the address service Android has on this phone (Google's, on most phones), which finds it, once each time you press Find. The words you typed and this phone's language go, and nothing else of yours. A latitude and longitude typed as figures never leave this phone. Glass keeps none of the address, only the place the service finds, rounded, under Typed place. |

## New on Android

| Key | iOS words | Android draft |
|---|---|---|
| `pressure_card_altitude_ground` | (none: iOS has no ground height) | Pressure uses the height of the ground at your place, from MET Norway's weather, to bring the barometer's reading to sea level. |
| `settings_place_header` | Place (`settings.place`; the key `settings_place` is already Android's "Location" row, which opens the Location card) | Place |
| `settings_place_note_figures` | (none: for a phone with no address service) | Glass draws the sky and asks for the weather and the Sea for where this phone says it is. If that's off, type a latitude and longitude, and Glass uses it instead. The figures stay on this phone. Glass keeps the place, to about a kilometer, until you clear it, and it's on the declaration. Refresh location has this phone look again. |
| `place_typed_field_figures` | (none: for a phone with no address service) | Latitude, longitude |
| `place_typed_missed_figures` | (none: for a phone with no address service) | Glass couldn't read that. Type a latitude and longitude such as 40.71, -74.01. |
| `place_typed_off` | (none: iOS always shows `place.typed.device`) | Location is off for Glass. Type a place here and Glass uses it. |

## Not carried over

`pressure.card.allowed` and the rest of the Pressure card: Android asks no permission for the barometer, so there
is no card. The altitude's line and its field are in Settings' Altitude section.

## Existing words these changes make less than exact (not changed here; for the author)

- `declaration_place_drives` ("Where you were when Glass last looked...") also holds a typed place while one
  stands. `declaration_typedPlace_drives` says so.
- `declaration_location_drives` and `place_card_account` say the ground's height brings the barometer to sea
  level; a typed altitude now comes first.
- `declaration_weather_drives` could add that the same answer gives Pressure's figure on a phone with no barometer.
