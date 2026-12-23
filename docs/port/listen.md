# Listen, the visualizer and the songs: what was ported, and from where

From Glass for iOS at `85dac712d572c8e95d3f6cefbcfaf8a5315c29e8`.

| Here | From | Notes |
|---|---|---|
| `core/.../listen/Hear.kt`, `Hear` | `Hear.swift` | Figure for figure: the bands' edges, ceilings (the microphone's and the songs'), falls, spans, the knee, the gate, sensitivity; the radix-2 transform under a Hann window. Held by `HearTwinTest`. |
| `core/.../listen/Hear.kt`, `Slices` | `Ear.swift`, `feed` and `slice` | The last 1,024 samples, twenty slices a second. The plain transform is used on the phone too (iOS runs a system one and holds the two together in a test). |
| `core/.../listen/Hyper.kt` | `Hyper.swift`, and the older Kotlin glass's hypercube | The graph and the pen, every figure kept. The tuning panel's figures read `core`'s `Tuning` (see `tuning-beta.md`). |
| `core/.../listen/ListenRules.kt` | `Listen.swift`, `ListenControl` | Rewritten as rules with no platform in them. Differs: the choice is kept (see `docs/words/listen.md`). |
| `core/.../listen/Songs.kt`, `app/.../listen/Songs.kt` | `Songs.swift` | The order, a random start, round again; the samples the player decodes go to the same ear. Android's decoder and track in place of iOS's engine. |
| `app/.../listen/Ear.kt` | `Ear.swift` | The microphone through `AudioRecord`, unprocessed where the phone has it. Never the phone's own output. |
| `app/.../listen/Visualizer.kt` | `Hyper.swift`'s drawing, and the older Kotlin glass's | Drawn through the glass's `Stage`, as an `Extra`. |
| `app/.../listen/ListenCard.kt` | `Listen.swift`'s views | Compose. |
| Tests | `MusicTests.swift`, `SongsTests.swift`, and the older Kotlin glass's hypercube tests | `HearTest`, `HearTwinTest`, `SlicesTest`, `HyperTest`, `SongsTest`, `ListenRulesTest`, `FirewallTest`, `ListenTest`. |

## The twin

`core/src/test/resources/twins/hear.json` (sha256 `82d20a2e0258d74bb6771199cf6f5358925ed3bc50b98fbc6842364af2e2c0b4`)
holds what the Swift `Hear` at that commit answers, capture by capture, for made-up captures built from whole numbers
(so both sides build them bit for bit): four bands in dB, four figures, the gate and the beat, for 240 captures in each
of six runs (three sensitivities, a sound that stays the same, and two with the songs' ceilings). It was written on
2026-12-08 by compiling `Hear.swift` alone with a short driver that builds the same captures as `HearTwinTest.made`
and prints the rows. To refresh: do the same against the newer `Hear.swift`, and update the sha256 here.

Not twinned: the hypercube's pen. Its Swift original reads the iOS tuning panel, so it doesn't compile alone; its
tests are ported instead.

## The songs

N. Hell's twelve pieces, as they are in the iOS app: copied by hand into `app/src/main/assets/songs/`, 2026-12-08.

| File | sha256 |
|---|---|
| `1186.mp3` | `7554280c70ba64959450b8cc4258b00a986741ae924eba96aa3c4d71e3e4c4a8` |
| `1261.mp3` | `28d64c2d5a2203b8f01622cab02e31efc55d8d14f60afb1c4ae312f04cc6f12b` |
| `1366.mp3` | `2df037004db2f9b42ddcbcd8c3b4fcfc6e221210b0948664e90a23f3e2d63912` |
| `1370.mp3` | `c12170611dafe38b497fabde055585698f7952a23534db6effd50065d58e6e9b` |
| `1540.mp3` | `d016416d3a52a09cd8c2532195aa2cff3a9813b865f3375cf1389d1154b0031d` |
| `1541.mp3` | `6e24c6ab648ed80d0b11c823a589892ddaca3dd492c300514ddc721c162003a5` |
| `s2-01.mp3` | `43a72b47703267c3a25ab728c81524c3521a2948e172b8d579ff864f1d526d34` |
| `s2-02.mp3` | `0d3ad074cb5aa6951c0622cf4b4421c3032070a97398c122ed9b4f0bb46ede13` |
| `s2-03.mp3` | `fd79c07867822853eb94d0b562b3e4eb04bb68ee597a2bf64258d4a3ebeb7333` |
| `s2-04.mp3` | `1e644521325ce377876336fc2c131ba518adc227d220176893ccea850d2c8a8b` |
| `s2-05.mp3` | `06842134a608c0df312961e95161b61d8f0faa3faabeb4742e784fea31086548` |
| `s2-06.mp3` | `4fd2287c63fcc4cc6a985e0a9716d7aa950e8c2c2722c733d5060accfe31d563` |

Not carried over: the figures that come with each piece for another screen's dancing, and the emergency songs.
