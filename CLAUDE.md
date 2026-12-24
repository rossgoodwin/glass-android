# Glass for Android: notes for AI sessions

A native Android Glass for Google Play: the design of Glass for iOS on Android's own tools. Started 2026-12-07.
**This repo is public.** Everything here is written to be read by anyone.

Read `docs/PLAN.md` before any work. `docs/PORT.md` maps what was ported and from where.

## What stays out of this repo

- The voice guide and the author's private plan live in the private iOS repo. Words a user reads follow that guide:
  reuse the iOS app's approved words wherever the screen is the same screen, and mark every new or changed word as a
  draft for the author in `docs/words/`.
- No secret, key, keystore or token, ever. Signing keys come from the environment.
- Nothing about the author's other projects.

## The rules the app keeps

- **Drug-free.** No drug, dose or psychedelic content, no hint of one, and no path from the app to any.
  `DrugFreeTest` reads every string, asset and source file and fails the build on the word list.
- **No server, ever.** No account, no analytics, no crash reporter that phones home, no Firebase. Purchases go
  through Play Billing and are read on the device. The network calls the app makes are listed in
  `core`'s `Declaration.calls`, and `DeclarationTest` fails on any web address in the source that isn't on that
  list. A new call is a flag to bring the author first.
- **The declaration lists everything.** Every record the app keeps has a row on the declaration screen, with what it
  drives and a way to delete it. A test holds the store's keys and the rows equal.
- **The privacy page says the same.** https://rossgoodwin.com/glass/android/privacy is the app's privacy policy; see "The privacy
  page" below.
- **Not for navigation.** The risk screen comes first, before anything for sale.
- **Music: N. Hell only.** No machine-made music in the app.
- **The compass rules the glass.** Where a look, a feel or a lag competes with holding true to the heading, the
  heading wins.
- **The page's answers first.** The sky's arithmetic is held by twin tests against recorded answers. Don't change a
  figure to make a picture look better; change it when the answers say so.

## The privacy page

The privacy policy is at https://rossgoodwin.com/glass/android/privacy, from `glass/android/privacy.html` in the public repo
`rossgoodwin/rossgoodwin.github.io`, and is listed in that repo's sitemap (`sitemap_sources.json`, then
`python3 make_sitemap.py`). It is Android's own page; `glass/privacy.html` there is the iOS app's.

- It promises that if Glass ever reads, keeps or sends anything new, the page and the declaration change first. So a
  change to `Declaration.rows` or `Declaration.calls`, to a permission, or to a library that talks to the network goes
  onto the page before a build that carries it reaches any Play track.
- Wording new to the page is a draft until the author approves it.
- The declaration screen ends with a link to the page (`declaration_privacy`), which the browser opens; the address is
  in `Declaration.opens`.
- Google Play's billing library sends Google reports on its own calls, with details of the phone. The page and the
  declaration (`declaration_googles_note`) both say so (`docs/PLAN.md`, "The privacy page"); keep the two alike.

## The terms page

The terms of service are at https://rossgoodwin.com/glass/android/terms, from `glass/android/terms.html` in the same repo and
its sitemap. Google Play shows the link on the listing.

- It describes the app as it is: what each pass buys, how passes stack, restoring, refunds, what may be shared. A
  change to `Fares`, `Meter` or `Store` that alters any of that goes onto the page, with its date at the foot, before
  a build that carries it reaches any Play track.
- It promises that a change won't take away a pass already bought.
- Wording new to the page is a draft until the author approves it.

## Pushing

- Docs, tests and CI: push when needed.
- Anything a user sees ships to no Play track without the author's word. This repo being public doesn't change that:
  a commit is not a release.
- Commit messages say what changed in plain words.

## Building

```
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```

- `core/` is plain Kotlin with no Android imports: rules, tables, arithmetic. Its tests run on any JVM.
- `app/` is the Android app. `sky/` draws the glass on a hardware canvas; `ui/` is Compose and Material 3.
- Debug for the emulator; Beta (a release build with the tuning panel) for Play's test tracks; Release for
  production, with no tuning panel.

## Unsure? It goes on the device checklist

When something can't be settled on the emulator (an axis, a sensor's behavior, a feel), build on the best guess and
add a line to `docs/PLAN.md`, "On hardware", saying what to do with the phone and what to look for.
