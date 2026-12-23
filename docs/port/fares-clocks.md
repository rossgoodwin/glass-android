# The usage clock, the pass's clock, codes and the tester pass: what was ported, and from where

From Glass for iOS at `8dd2a28` (what changed in the fares since the first port at `85dac71`).

| Here | From | Notes |
|---|---|---|
| `core/.../fares/Fares.kt`: `Pass.useSeconds`, `metered`, `dated`; `Purchase.key`; `Access.Hours`; `Fares.stretch`, `access(bank)`, `clock`; `PassClock`; `FareGate.tester` | `Fares.swift` | Figure for figure. A moment is milliseconds since 1970; hours of use are seconds, as on iOS. `Access.Timed` keeps its Android name (iOS: `.pass`). |
| `core/.../fares/Fares.kt`: `Meter`, `MeterRun` | `Fares.swift` | `read`, `spend`, `banked` and the run are iOS's. `listed`, `use`, `gave`, `took`, `used` are Android's own (below). |
| `core/.../fares/PassLine.kt` | `Sky/PassLine.swift` | The layout, the tap, the crossing over, the supporter's mark. It is handed the clock's places as numbers instead of the scene. |
| `core/.../live/Live.kt`: `Plan.Use`, `plan(banked, goneBank)`, `goneValue`, `gone`, `goneBank`, `leftFigures`, `Start` carrying a plan | `Live.swift` | The swipe's record is a whole number of milliseconds here, so the line between a count and a date is 100,000,000,000. |
| `app/.../fares/Store.kt` | `Store.swift` | The meter, `tick`, `hold`, `meterForgot`, `passClock`, a purchase just made counting at once, the tester pass, the pretend pass. On Play Billing. |
| `app/.../fares/MeterBook.kt` | `Fares/MeterBook.swift` | The record under `fares.meter` in the app's preferences, as JSON; `MeterRunner` reads the meter each second while the app is in front. |
| `app/.../fares/PassClockDrawer.kt` | `Fares/PassClockOverlay.swift`, and the drawing at the foot of `PassLine.swift` | Drawn over the glass after the glass's own picture, so nothing in `sky/` changes. `PassClockHost` speaks for it to TalkBack. |
| `app/.../fares/PassFlags.kt` | `Debug/PassFlags.swift` | Launch extras in place of launch arguments. Debug builds only. |
| `app/.../fares/FareScreen.kt`: `Code`, `Redeem`, the per-day figure for hours of use | `Fares/FareScreen.swift` | "Have a code?" opens Google Play's promo-code screen. |
| `app/.../live/BoardingPass.kt`: `use`, the swipe for hours of use | `Live/LiveBook.swift`, `Live/PassAttributes.swift`, `Widgets/GlassLive.swift` | A notification in place of the Live Activity. |
| Tests | `FaresTests.swift`, `MeterTests.swift`, `PassLineTests.swift`, `LiveTests.swift`, `LiveBookTests.swift` | `FaresTest`, `MeterTest`, `PassLineTest`, `LiveTest` in core, the same moments and the same answers; `StoreTest`, `MeterBookTest`, `PassClockDrawerTest`, `BoardingPassTest` in the app. |

No fixture came over: these iOS tests hold their answers in the test code.

## What differs on Android, and why

**Google Play keeps no purchase history.** iOS reads every purchase ever made, refunds marked. Play lists only what the
account holds now: a refunded purchase drops off the list, and so does one the app uses up (consumes) so the same pass
can be bought again. So:

- A purchase is known to the meter by its pass and the millisecond it was bought (`hours6@1800000000000`), since Play
  gives no number the app keeps. Several bought at once on Play's sheet are told apart by `#1`, `#2`.
- `Meter.listed` reads Play's whole list. A banked pass missing from it, which the app did not use up itself, is taken
  for a refund and its hours come out once, stopping at empty. If it is listed again (Play answered short, or another
  account was signed in for a while), exactly what was taken goes back, never the pass at full.
- A six-hour or day pass can always be bought again. Its hours are already in the bank, so the old purchase is
  consumed first, and `Meter.use` notes that the app did it, so that is no refund.
- A week, a month or a year still can't be bought twice while the first counts, as before.
- On a new phone or after a reinstall, each six-hour or day pass still on Play's list is banked at full. Hours from a
  pass already consumed are on the old phone only. On iOS every such pass ever bought comes back at full.
- When the bank is empty and its pass has been consumed, Play lists nothing. The meter's own record says a pass was
  held, so the fare screen still reads "Your pass has ended".
- With Play out of reach the bank on the phone still opens the gates.

**The steady clock** is `SystemClock.uptimeMillis()`, which stops while the phone sleeps, as iOS's does.

**The pass's clock is drawn by the app, not by the glass's own picture.** It stands in the clock's first row under the
rune and takes its type, its size and the names' strength from the scene. Not carried over: with a flight up, iOS
grows the clock's reserved box by the line's row, and fades the line under a body's glyph with the clock. The app
never has a flight up, so the first row is the only place it stands today. The tap's frame grows downward only, so
the rune above keeps its own taps.

**The boarding pass for hours of use** prints the hours and minutes left in the notification's header, with no
countdown and no timeout, and is set again each time what is held changes (once a minute while Glass is in front).

**"Have a code?"** opens `play.google.com/redeem` with no code in the address. The app asks nothing of that address;
the Play Store opens it. Play hands over the Forever it buys when the app comes back to the front.

**A Beta build's tester pass** reads the build's `BETA` flag, and `Store.testerPass` (on unless switched off) stands
where the iOS tuning panel's switch does.

**Prices** are Google Play's own; nothing in the code holds one. The iOS prices at this commit, for the Play Console:
six hours 1, a day 2, a week 7, a month 11, a year 50, forever 100 (US dollars).
