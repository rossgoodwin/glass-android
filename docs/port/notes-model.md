# The Pilot's notes and the phone's own model: what is in, and what stopped

From Glass for iOS at `8dd2a28`: `App/Sources/Glass/PilotNotes.swift`, `Core/Sources/GlassCore/Notes.swift`, the
band's place in `App/Sources/Glass/GlassView.swift`, and `DeclarationTests.swift` (the model stays on the phone).
Looked into on 2026-12-22. `docs/port/shortcuts.md` has the first port (the rule, the check, the writer, the band).

## Where it stands

- **No model is in the build.** Google's library for the phone's own model was tried and taken back out, because it
  brings usage analytics of its own (below). `NoNotesModel` is still the only `NotesModel`, so no note is written.
- **The band is wired**, so the compass sky's fixed line now shows, as it does on iOS on a phone with no model.
- **The model's instructions and the held words** exist, outside this repository. A checkout that has them under
  `private/assets/notes/` carries them into the app; the public build has none. The tests pass both ways.

## The library, and why it is not in

Asked for: Google's ML Kit GenAI Prompt API, which hands a prompt to the phone's own system service (AICore) and
its on-device model (Gemini Nano).

| | |
|---|---|
| Artifact | `com.google.mlkit:genai-prompt:1.0.0` (Google's Maven; the newest listed there on 2026-12-22; the docs call it GA) |
| Its floor | Android 8 (API 26); Kotlin 2.0. Under this app's 29, so no gate is needed |
| Calls a notes model would use | `Generation.getClient()`, `checkStatus()` (`FeatureStatus.AVAILABLE`, `DOWNLOADABLE`, `DOWNLOADING`, `UNAVAILABLE`), `generateContent(generateContentRequest(TextPart(...)) { temperature; topK; maxOutputTokens })`. `download()` exists and would not be called |
| Resolves with Gradle | yes |
| Release APK | 61,612,711 bytes without it, 66,406,003 with it (4.8 MB more) |

What it adds to the app, from `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` and the merged
manifest:

| Added | What it is |
|---|---|
| `com.google.mlkit:genai-prompt`, `genai-common`, `genai-schema` | the API itself |
| `com.google.mlkit:common:18.11.1` | ML Kit's shared part. Its manifest adds a start-up provider (`MlKitInitProvider`) and a service (`MlKitComponentDiscoveryService`) |
| `com.google.firebase:firebase-components`, `firebase-annotations` | Firebase's component container, which ML Kit starts itself with. Not a Firebase service, but Firebase's code |
| `com.google.android.datatransport:transport-api`, `-backend-cct`, `-runtime`; `firebase-encoders`, `-json` | Google's telemetry transport: it batches events and sends them to Google over the network. **Already in the app** through Play Billing, which uses it for its own logging |
| `com.google.android.gms:play-services-basement`, `-tasks`, `-base` | Google Play services' client base. Already in through Play Billing |
| `androidx.appcompat` and what it needs, `com.google.guava:guava`, `kotlinx-coroutines-guava` | plain libraries; no network |
| manifest: `<queries>` for `com.google.android.aicore`, permission `com.google.android.apps.aicore.service.BIND_SERVICE` | to reach the system service |

**Why it stopped.** Google's own page on what ML Kit's Android libraries collect
(developers.google.com/ml-kit/android-data-disclosure) says every ML Kit library collects, "for diagnostics and usage
analytics": the device's make, model and OS build; the app's package name and version; a per-installation
identifier; performance figures such as latency; the API's configuration; the size of each input and output; the
feature's version; the type of each event (start-up, a model download, a use, a release); and error codes. For the
GenAI libraries it adds user, device or other identifiers and the languages configured. It is sent over HTTPS, and
the page describes no way to turn it off. The prompt and the note are not on its list.

That is analytics, sent from inside Glass by a library Glass ships, and it would start with the app (the provider),
not with the first note. The app's rule is no analytics. So the dependency was taken out again and nothing of it is
in this branch. Whether the rule bends for this is the author's call, not a build's.

What the docs say about the service itself, and no more than they say: input, inference and output are processed
on the device; AICore is an Android system service that holds the model and fetches it and its configuration from a
server itself; it limits each app's use, and blocks most use from the background; it is not offered on a device with
an unlocked bootloader. Which languages it writes is not listed ("may vary depending on the particular device").

## If the library comes in later

What was decided here so it need not be decided twice:

- **Only a model already on the phone.** A note is written only when `checkStatus()` says `AVAILABLE`. Glass never
  calls `download()`: on iOS the model is one the phone already has, and a fetch of that size is not Glass's to
  start. `DOWNLOADABLE`, `DOWNLOADING` and `UNAVAILABLE` all mean no note and no band, as with no model at all.
- **Temperature 0.7, 160 tokens at most**, as on iOS. Two tries, each checked (`NoteWriter.write`, already here).
- **The instructions go first in the prompt**, then a blank line, then the facts, unless the library's own slot for
  standing instructions is used.
- **The language.** iOS asks the model whether it writes the phone's language. This library has no such question,
  so the rule would be: the phone's language is English, and otherwise no note. A draft; iOS is looser.
- **The declaration** gets a row then, kind "read on the phone, kept nowhere", as on iOS. Its words are drafted in
  `docs/words/notes-model.md`. If the library's own analytics come with it, the declaration has to say that too.
- **The test that holds the model on the phone** is in already: `NotesAppTest.noModelOffThePhoneIsNamedAnywhere`
  fails on any hosted model's library, address or key in the code, the build files or the manifest.

Another way, not tried: Google's older `com.google.ai.edge.aicore:aicore` (0.0.1-exp02) talks to the same service
and lists no telemetry transport among its dependencies. It is marked experimental, Google points to ML Kit in its
place, and what it logs was not looked into.

## Where the note shows

On iOS the note stands in a band under the instrument view's grid: at any sky once one is chosen, the compass sky
with its fixed line, and only while no card is up. A change of sky drops the note.

This app has no instrument view. What stands in for it is the Instruments card (the app shortcut that reads the
eight instruments out; `shortcuts/ShortcutCards.kt`). So the band stands at the foot of that card:

| Here | From | Notes |
|---|---|---|
| `notes/NoteBand.kt`, `NoteFoot` | `GlassView.swift`, the band's place; `turned()` | Nothing where no band is kept (no sky, or a sky to write about and no model). The note is asked for as the card comes up, for the sky, the place kept, and the pressure and trend last read. |
| `shortcuts/ShortcutCards.kt`, `foot` | | A slot under the instruments' lines. |
| `MainActivity.kt` | `GlassView.swift` (`feed.notes`, `.onChange(of: sky)`) | One `NoteWriter` for the activity. Dropped when the glass takes a new sky, and when the declaration deletes anything. |
| `notes/NoteFlags.kt` | none (iOS has only a log switch) | Debug builds only: `--es notes.as "..."` stands a fixed note in the band at any sky but the compass's; `--ez notes.card true` opens the Instruments card at launch. |

Nothing is kept and nothing is sent: the note and its facts are in memory and go when Glass closes.

Not ported: the debug log switch (`notes.log`); the fade as a note arrives.
