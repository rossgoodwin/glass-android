# The Sea, the tide and the news tone: what was ported, and from where

From Glass for iOS at `8dd2a28` (the first port was from `85dac71`).

| Here | From | Notes |
|---|---|---|
| `core/.../instruments/Tide.kt` | `Core/Sources/GlassCore/Instruments/Tide.swift` | New. Figure for figure: the constituents, the compounds, the other spellings, the astronomy, the node's factors, the sum, the table's bytes, which place stands for the phone's sea, the ring's 25 hours. A wave's coefficients are a list and its node counts are maps, so two waves compare by value. A table's amplitudes and lags are held as 16-bit values read unsigned (`Table.mm(j, k)`, `Table.lag(j, k)`). `Tide.Bad` carries which of short, magic, size. `Tide.sea` returns a `Stand` (the sea and its pick). |
| `core/.../instruments/Sea.kt` | `Sea.swift` | The reach 75 km, not 25. `Tier` (NOAA, gauge, model) with the card's keys, `voiceKey`, `nearest` and `within` over any list of places, `Asking.misses` and `again()`, `wait(misses)`: a minute after a failure, doubling to half an hour. |
| `core/.../instruments/Tone.kt` | `Tone.swift` | New. Which of the board's two tones a region draws, why, and the reading's age in minutes. `STALE` is `Readings.AGE_GONE`. |
| `core/.../instruments/Board.kt` | `Board.swift` | `world` beside `tone`; `apply(r, region, now)` puts the picked tone in the holder, marks it heard, and gives back what the card shows; `newest` counts the world's time. |
| `core/.../instruments/Readings.kt` | `Readings.swift`, and `gaugeOld` from `Instruments.swift` | `Sea.from` and `Sea.tide`; `heard`; `old(id, now)`: an instrument's dots by when the phone last heard it, where the holder says. |
| `core/.../instruments/BoardVoice.kt` | `Sea.voiceKey` | `InstrumentVoice.Said.Sea` says whether it is the tide alone. |
| `app/.../instruments/BoardSource.kt` | `App/Sources/Glass/BoardSource.swift` | `BoardSource` takes the phone's region and keeps what the tone's card shows. `SeaSource` reads the two tables once, finds NOAA's place and the tide's place for each new place or copy, gives the first tier that answers, and says what the card needs (`SeaState`). A new place, the glass back on screen, or Try again asks at once while no copy is held. |
| `app/.../instruments/SeaCard.kt`, `ToneCard.kt` | `SeaCard.swift`, `ToneCard.swift` | Compose. The distance and the ages are spelled out by `CardWords` from the app's own strings, where iOS uses its formatters. `SeaCard` takes `metric` and a slot for a way to set the place when the Sea stands empty. |
| `app/.../instruments/InstrumentHub.kt` | `GlassView.swift`, `boarded` and `seaed` | The hub hands over the cards' state (`hub.sea`, `hub.tone`) with the readings, and `tryAgain()`. |
| Tests | `TideTests.swift`, `ToneTests.swift`, `SeaTests.swift`, `BoardTests.swift` | `TideTest`, `ToneTest`, `SeaTest`, `BoardTest` in core; `SeaToneTest` and `SourcesTest` in the app. |

## What differs on Android, and why

- **The ring's dots for the tone.** The glass's drawing (`sky/Instruments`) breaks an instrument into dots by one time
  for each source. `Skyward` hands it the time the tone was last heard from the board as that time, and leaves the
  tone out once its reading is past two hours by its own age. The rule is the same as on iOS; it is applied each time
  the hub hands readings over (at least once a minute), so the tone can leave up to a minute late.
- **The region.** Read from the phone's own locale (`UnitsBook.phone().region`, the one reading the units go by), on the phone, and sent nowhere.
- **The tables.** `app/src/main/assets/tide/`, read on the hub's worker thread at the first round with a place.
- **The ring's figures.** The iOS tests that read the ring's text and dots run against the holder in core
  (`Readings.old`, `Readings.have`) and against the ring itself in the app (`SeaToneTest`).
- **Words.** `docs/words/sea-tide-tone.md`.

## Files carried over byte for byte

| Here | From | sha256 |
|---|---|---|
| `core/src/test/resources/instruments/board.json` | `worker/fixtures/board.json` | `a4344bf0f4f1f2832cf8e5a0e1d1097b90dbdcc11ffdb614a8905f0c5daf4dee` |
| `core/src/test/resources/instruments/sea.bin` | `worker/fixtures/sea.bin` | `14342639c12abe133b33702d5b69b48c48ae9f5cc93783447c80cdc304cdfab4` |
| `core/src/test/resources/instruments/sea-twin.json` | `worker/fixtures/sea-twin.json` | `c3985f8cb9af89ebd75046a420977cb65f75c8e1110d79a75c12cc3de5286d83` |
| `core/src/test/resources/instruments/sea-truth.json` | `worker/fixtures/sea-truth.json` | `172afaef10b4c20a105bb678220d6f6b75d802e2d3057f02a5d0c49a39f4bd0e` |
| `core/src/test/resources/twins/tide-noaa.json` | `Core/Tests/GlassCoreTests/twins/tide-noaa.json` | `1115a3bbc10022f002764750664a864191ea961efb43ba1a1054f3bd6cd2648c` |
| `core/src/test/resources/twins/tide-noaa.bin` | `Core/Tests/GlassCoreTests/twins/tide-noaa.bin` | `fd5637b298d069b243e94e17f6952348de7d9c9e6f50f97e9d838f0a255a881a` |
| `app/src/main/assets/tide/gauges.bin` | `App/Tide/gauges.bin` | `99c645eb93be22aa8af393ab42b96e1c7de72571a8d7a50422efb019dbb7408f` |
| `app/src/main/assets/tide/coast.bin` | `App/Tide/coast.bin` | `5aca95c641e7506f69837150a74f89b0148cf17753063ab9b9b551ec41168d81` |
| `app/src/main/assets/tide/SOURCES.txt` | `App/Tide/SOURCES.txt` | `2dd7b8b3899b8a8b5b747474e5786195e8cf5404eb58f07f9a5f15a4331cdb94` |

`TideTest` reads the app's two tables from `app/src/main/assets/tide/`. The tables' sources and terms (both CC BY 4.0)
are in `SOURCES.txt` beside them and on the Sea's card.

## No new network call

The tide is worked out on the phone from the tables. The board's two addresses are the ones already in
`Declaration.calls`; the request is unchanged, and the same from every phone.
