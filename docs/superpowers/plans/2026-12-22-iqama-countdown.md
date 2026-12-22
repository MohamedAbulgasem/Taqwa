# Iqama Countdown on the Watches Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** From a prayer's adhan to its iqama, every Taqwa surface on a watch face counts down to the iqama, its arc or ring draining, whenever the phone's Iqama reminder is on.

**Architecture:** The phone works out each day's iqama instants in one new pure function and sends them, with their words, as two optional keys of the feed it already sends. One new rule, in Kotlin and Swift and held together by the vectors, says whether an instant is between an adhan and its iqama. The Wear source, the Taqwa face and the Apple Watch widgets each draw that answer in the form they already have.

**Tech Stack:** Kotlin Multiplatform (`:shared`, `:watchcore`), Wear OS complications with ProtoLayout dynamic expressions (`:wearApp`), Watch Face Format XML written by Python generators (`:watchface`), Swift/WidgetKit (`iosApp/WatchCore`, `iosApp/WatchShared`).

**Spec:** `docs/superpowers/specs/2026-12-22-iqama-countdown-design.md`. The spec decides; this plan argues from it.

## Global Constraints

- At default settings nothing changes: every existing golden in `watchcore/vectors/phone/` and every existing sample stays byte-identical, and every existing test keeps its expectations unless a step below names it.
- `WatchFeedJson.VERSION` stays 1. The new keys are written only when they hold something (`@EncodeDefault(EncodeDefault.Mode.NEVER)`).
- Never early: whole minutes, floored; a small slot never writes 0; no iqama clock time and no seconds anywhere.
- `NotificationPlanner.kt`, `NotificationSettings.kt`, the settings screens, `strings.xml` of any language, the Prayer screen, the phone widgets and `App.kt` are read and never edited. In `WatchFeedBuilder.kt` leave the Hijri lines and the city and distance lines alone.
- No version code, release note, store text, privacy text, `tools/privacy-check.py` row or `.github` file.
- `watchface.xml` is written by its generators only. `phone-forms.json`, the vectors and the goldens are written by their tests only, with `-Ptaqwa.updateVectors`. Never run `-Ptaqwa.recordTimes`: it rewrites every table.
- No new permission, dependency, plist key, entitlement or Xcode target file.
- Size limits do not move: 40,000 bytes without phrases (`TIMES_ALONE_MAX_BYTES`), 60,000 in all.
- Commits: the owner as author, no trailers, a plain sentence in the repository's style. No commas in backtick test names.

## Review Focus

1. **The date turns inside a window** (Isha at 23:52 in a London June with a 10-minute gap): the count and the drain run on across midnight with no jump, and the window ends at the iqama. Task 1's rule test, Task 2's timeline test, Task 4's timeline test.
2. **Fajr or Isha in the far north with a gap that does not fit**: no window, exactly where the phone plans no reminder. Task 1's parity test.
3. **The reminder is turned off, or its minutes change, while a window is on the wrist**: the next feed ends or moves it at once, and a feed with no `iqama` key never leaves a face saying IQAMA. Task 2's source test on a feed swapped inside a window.
4. **The watch is on another time zone than the place, or its clock is off by some seconds**: the count is the difference of two instants and the Moon's bezel is measured from its own minute hand; a clock past the iqama shows the next prayer. Task 1's rule test at the iqama's own second, Task 3's shots.
5. **The longest phrases** (`IQAMA DE L’ISHA`, `IQAMAH MAGHRIB`, `मग़रिब की इक़ामत`) in the narrowest places: the Moon's curve, a 40 mm Apple Watch's rectangular slot, a wearer's enlarged font. Task 3's fit tools, Task 4's layout test.

## File Structure

| File | What changes |
|---|---|
| `shared/src/commonMain/kotlin/world/taqwa/app/notifications/IqamaTimes.kt` | new: a day's iqamas from its times and the reminder's settings; beside the planner and not in `prayer`, which `tools/timetables` compiles whole without the reminder's settings |
| `watchcore/src/commonMain/kotlin/world/taqwa/app/watch/WatchFeed.kt` | `WatchIqama`, `WatchIqamaWords`, two fields |
| `watchcore/src/commonMain/kotlin/world/taqwa/app/watch/WatchRules.kt` | `WatchIqamaMoment`, `iqama`, `iqamaMinutes`, `spokenIqama` |
| `shared/.../watchfeed/WatchWords.kt`, `WatchFeedBuilder.kt`, `PhoneForms.kt`, `di/AppContainer.kt` | the words, the two keys, the face's forms, the reminder's settings as an input |
| `iosApp/WatchCore/Sources/WatchCore/Feed.swift`, `WatchRules.swift` | the Swift twins of both |
| `wearApp/.../complication/ComplicationFields.kt`, `ComplicationTimelines.kt`, `CountdownExpression.kt`, `NextPrayerSource.kt` | the window's step and its three forms |
| `wearApp/src/debug/.../SampleFeed.kt`, `DebugFeedReceiver.kt`, `tools/watchface/feed.sh`, `shoot.sh`, `lib.sh` | a window on the emulator |
| `tools/face-centre.py`, `face-moon.py`, `face-sun.py`, `tools/watchface/date-fit.py`, `moon-fit.py`, `phone-forms.json`, `watchface.xml` | the face's window |
| `iosApp/WatchCore/Sources/WatchCore/Glance.swift`, `NextPrayerContent.swift`, `DebugSample.swift`; `iosApp/WatchShared/NextPrayerViews.swift`; `NextPrayerWidget.swift` (the relevance's duration); `iosApp/TaqwaWatch/ComplicationGallery.swift` | the Apple Watch's window |

Tasks 2 and 4 are cut from Task 1's head and do not touch each other's files. Task 3's part a needs nothing but this plan; its part b needs Task 2.

---

### Task 1: The feed, the words and the rule (WP64)

**Files:**
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/notifications/IqamaTimes.kt`, `shared/src/commonTest/kotlin/world/taqwa/app/notifications/IqamaTimesTest.kt`
- Modify: `WatchFeed.kt`, `WatchRules.kt`, `WatchWords.kt`, `WatchFeedBuilder.kt`, `PhoneForms.kt`, `AppContainer.kt` (`watchFeedFor` only), `Feed.swift`, `WatchRules.swift`
- Test: `WatchRulesTest`, `WatchFeedBuilderTest`, `WatchWordsResourcesTest`, `WatchFeedGoldenTest`, `WatchFeedSampleTest`, `FaceFormsTest`, `VectorsTest`, `SwiftPortVectorsTest`; Swift `FeedVectorsTests`, `RulesVectorsTests`, `PhoneGoldensTests`

**Interfaces:**
- Consumes: `NotificationSettings.enabled`, `.iqama`, `.iqamaMinutesFor(prayer)`; `DayPrayerTimes.time(prayer)`; `ObligatoryPrayers`.
- Produces (later tasks rely on these names):

```kotlin
// shared, notifications/IqamaTimes.kt
object IqamaTimes {
    /** Each prayer's iqama on [date], for the prayers that have one; empty when the reminder is off. */
    fun of(times: DayPrayerTimes, date: LocalDate, nextFajr: Instant, notifications: NotificationSettings): Map<Prayer, Instant>
}

// watchcore, WatchFeed.kt
@Serializable data class WatchIqama(val fajr: Long? = null, val dhuhr: Long? = null, val asr: Long? = null, val maghrib: Long? = null, val isha: Long? = null)
fun WatchIqama.of(prayer: WatchPrayer): Long?
@Serializable data class WatchIqamaWords(
    val label: String, val fajr: String, val dhuhr: String, val asr: String, val maghrib: String, val isha: String,
    val minutes: String, val spokenIn: String, val spokenSoon: String)
fun WatchIqamaWords.of(prayer: WatchPrayer): String
// WatchDay:  @EncodeDefault(NEVER) val iqama: WatchIqama? = null
// WatchUi:   @EncodeDefault(NEVER) val iqama: WatchIqamaWords? = null

// watchcore, WatchRules.kt
data class WatchIqamaMoment(val prayer: WatchPrayer, val from: Long, val at: Long, val secondsLeft: Long, val left: Float)
fun iqama(feed: WatchFeed, now: Long): WatchIqamaMoment?
fun iqamaMinutes(feed: WatchFeed, secondsLeft: Long): String   // "7 min", never "0 min"
fun spokenIqama(feed: WatchFeed, prayer: WatchPrayer, secondsLeft: Long): String?
```

  `left` is the share of the window still to come, 1 at the adhan. Swift has the same names, `WatchIqama`, `WatchIqamaWords`, `WatchIqamaMoment`, and `WatchRules.iqama(_:now:)`, `iqamaMinutes(_:secondsLeft:)`, `spokenIqama(_:_:secondsLeft:)`.
- Test fixture for watchcore's own tests: `Fixtures.withIqama(feed: WatchFeed): WatchFeed`, which adds the reminder's default gaps (Fajr 15, Dhuhr 10, Asr 10, Maghrib 5, Isha 10; none on a Friday's Dhuhr) and the words of the feed's language, English or Arabic; and two new phone goldens, `phone-capetown-iqama-en.json` and `phone-tripoli-iqama-ar-ly12.json`, the existing `phone-capetown-friday-en` and `phone-tripoli-ar-ly12` places and clocks with the reminder on at its defaults, so that the first holds a Friday. `:wearApp` and Swift cannot see the fixture: Task 2 writes the same in its own `TestFeeds`, and Task 4 reads the goldens. A golden's last day has no `iqama`, because the next day's Fajr is past its table's end.

- [ ] **Step 1: Parity test first.** `IqamaTimesTest.theIqamasAreThePlannersOwn`: for Tripoli, London (June and December), Oslo (June), Tromsø (May and the polar night), Reykjavik (June) and 66.5° N in December, over 14 days each, with the default gaps, with every gap 30, and with one gap Off, the map equals the `NotificationKind.IQAMA` entries `NotificationPlanner.plan` gives for the same settings from the first day's start with a capacity that drops nothing, compared as (date, prayer, instant). The planner starts a day early (`NotificationPlanner.kt:101`), so what it plans for the eve is left out. `iqamasStopWithTheReminderAndWithPrayerNotifications`: empty when `iqama` is false and when `enabled` is false.
- [ ] **Step 2: Implement `IqamaTimes.of`**, the planner's own rules restated: no iqama for a Maghrib or Isha at or after [nextFajr]; none for a gap of 0; none for Dhuhr on a Friday; none unless adhan + gap is before the end (sunrise for Fajr; else the earlier of the next obligatory start and [nextFajr]; [nextFajr] for Isha). Its doc comment names the planner's lines and the parity test.
- [ ] **Step 3: The rule's tests, then the rule.** In `WatchRulesTest`, on `Fixtures.withIqama(Fixtures.capeTown(…))` (Asr 16:10, iqama 16:20):
  - 16:09:59 → null; 16:10:00 → Asr, 600 s, left 1f; 16:13:00 → 420 s, left 0.7f; 16:19:59 → 1 s; 16:20:00 → null;
  - a Friday's Dhuhr → null; no `ui.iqama` → null; no `day.iqama` → null; an iqama at or after the next start → null; an iqama at or before its adhan → null;
  - a window across midnight (an Isha moved to 23:55, iqama 00:05) → the same prayer, adhan and iqama at 23:59:59 and at 00:00:00;
  - `iqamaMinutes`: 420 → "7 min", 479 → "7 min", 59 → "1 min", 0 → "1 min", and in the feed's digits;
  - `spokenIqama`: "Maghrib iqama in 4 minutes", "Maghrib iqama in 1 minute", "Maghrib iqama in under a minute"; Arabic's counted forms (2 → دقيقتين, 3 → دقائق); null with no iqama words, and with no spoken words the phrase and the screen's countdown joined as `Glances.make` joins them.
  `moment`, `litOnList`, `litOnGlance` and `needsRefresh` answer the same with and without the keys.

  The new fields break `SwiftPortVectorsTest` as soon as they are in the model: it writes a case for every lenient field on `oneDay` (`:1819-1830`), which has no `iqama`. Give the new paths a base day that has the key, and give only the new paths their parent's name, so that the old cases keep theirs (`quotedFajr`). Put a `future` key in both new objects of `newerPhone`. The fixed lists that grow with the model: `:107`, `:978`, `:1032`, `:1388`, and `FeedVectorsTests.swift:48` and `:113-123`.
- [ ] **Step 4: The words.** `WatchWords.iqama(language: UiLanguage): WatchIqamaWords`, the spec's table and patterns. Tests in `WatchWordsResourcesTest`: `spokenIn` and `spokenSoon` are each language's `prayer_a11y_countdown` and `prayer_a11y_countdown_soon` up to the comma before the clock time; `minutes` is inside the language's own `COUNTDOWN.minutes`; for en, fr, tr, id, ms, ur, fa and hi each phrase holds `PrayerNaming.name` of its prayer; for ar it holds the name with its article; for bn it begins with the name (the genitive follows). The label, phrases and `minutes` are the face's words (`FaceScript.wordsLanguage`); the two spoken patterns are the interface language's.
- [ ] **Step 5: The builder and the wiring.** `WatchFeedInputs` gains `notifications: NotificationSettings`; `watchFeedFor` passes `settingsRepository.notificationSettings.first()`. Each day's `iqama` needs the next date's Fajr: the last date asks the engine for one more, and has none if the engine cannot give it. A day with no iqama has no key; a feed with no such day has no `ui.iqama`. Test names in `WatchFeedBuilderTest`: `theReminderOffLeavesTheFeedAsItWas` (byte-equal JSON to a build with `iqama = false`), `eachDaysIqamasArePlannedOnes`, `aFridayHasNoDhuhrIqama`, `theLastDayHasItsIsha`.
- [ ] **Step 6: Goldens and sizes.** Add the two goldens. In `WatchFeedSampleTest` run the times-alone sizes with the reminder on for all ten languages and both clocks: every one at or under 40,000 bytes; print the largest. If one is over, stop and report; do not move the limit.
- [ ] **Step 7: Forms.** `FaceFormsTest` writes each locale's `iqama` (label, five phrases, minutes) into `phone-forms.json` with `-Ptaqwa.updateVectors`. Nothing reads them yet; the face gate still passes (`scripts/face-gate.sh --fit-only`).
- [ ] **Step 8: Swift.** `Feed.swift` and `WatchRules.swift` gain the twins; `SwiftPortVectorsTest` and `VectorsTest` gain cases for the decode (present, absent, `null`, one instant missing, one malformed) and for the rule at every instant of Step 3; the Swift suites pass on them, and `PhoneGoldensTests` reads both new goldens.
- [ ] **Step 9: Run everything the change touches**, then commit in as many commits as there are ideas: `:shared:testAndroidHostTest`, `:watchcore:testAndroidHostTest`, the shared and watchcore iOS simulator tests, the WatchCore Swift tests.

---

### Task 2: The Galaxy sources (WP65), cut from Task 1's head

**Files:**
- Modify: `ComplicationFields.kt`, `ComplicationTimelines.kt`, `CountdownExpression.kt`, `NextPrayerSource.kt`, `SampleFeed.kt`, `DebugFeedReceiver.kt`, `tools/watchface/feed.sh`, `shoot.sh`, `lib.sh`, `tools/watchface/README.md`
- Test: `ComplicationTimelinesTest`, `CountdownExpressionTest`, `SpokenTest`, `TimelineShapeTest`, `NextPrayerSourceTest`, `SampleFeedTest`; `TestFeeds.withIqama`, new

**Interfaces:**
- Consumes: Task 1's rule and words.
- Produces, for the face (Task 3) and any other face, from the adhan's second to the iqama's, on API 33 and above:

| Type | Title | Text | Range and value | Said |
|---|---|---|---|---|
| RANGED_VALUE (slot 0) | `IQAMA` | `7 min`, moving | in minutes from the date's Dhuhr, each raised by 10,000: min = the adhan, max = the iqama, value = the adhan + the iqama − now, moving | "Maghrib iqama in 7 minutes", moving |
| SHORT_TEXT | `IQAMA` | `7 min`, moving | | the same |
| LONG_TEXT (slot 6) | `MAGHRIB IQAMA` | `in 7 min`, moving | | the same |

  The 10,000 (`ComplicationFields.WINDOW_MARK`) is how the face knows a window: no other range starts at 5,000 or more, which a test holds over a year of the sample and over the far-north feeds. The share any face draws is unchanged.

  Titles in capitals as the prayers' are, `uppercase(Locale.forLanguageTag(feed.ui.language))`. In every other minute both titles are the next prayer's name, as today.
- `ComplicationFields.iqama(feed: WatchFeed, now: Long): IqamaFields?`; `NextPrayerFields` gains `val iqama: IqamaFields? = null`; `ComplicationTimelines.nextPrayer(feed, now, iqama: Boolean = true)`; `CountdownExpression.drain(adhanAt, iqamaAt, dhuhrAt): DynamicFloat`, `.minutes(pattern, zero, endAt, longestSecondsLeft): DynamicString`, and a spoken form for the two iqama patterns.

- [ ] **Step 1: The timeline's tests, then the split.** On `TestFeeds.withIqama(capeTownSample)` asked at Sunday 14:58: Asr's step ends 16:10; a window step 16:10–16:20; then Maghrib's ordinary step from 16:20 whose progress at 16:20 is what it is today at 16:20. The plan still reaches ten periods (`last().from` is what it is without the keys); a Friday has no window at Dhuhr; an Isha window across midnight is two steps with one iqama; asked in the middle of a window the first step is that window; with `iqama = false` the plan equals today's. `aTimelineIsAFewEntriesAndNotAMonthsWorth`'s bound becomes 2..26 for the next prayer with the reminder on and stays 2..16 for the rest, and a new test holds the serialized timeline of the longest plan, in the largest language, under 200 KB. `nextPrayer`'s, the object's and `NextPrayerSource`'s doc comments say the new numbers.
- [ ] **Step 2: The moving values.** `drain` is `ring` run backwards, held to the range at both ends and equal to the range's end to the bit at the adhan. `minutes` never writes 0. Tests evaluate each at every edge of every minute and at 0, 200 and 999 ms into the second, as the existing ones do, against `WatchRules.iqama`, `iqamaMinutes` and `spokenIqama`, in Western, Arabic-Indic, extended Arabic-Indic and Bengali digits.
- [ ] **Step 3: The three forms.** `NextPrayerSourceTest`: on API 33 inside a window each type is the table's row; on API 30 the three are what they are today at every instant of a day with the keys; a feed swapped inside a window for one without the keys answers with no window. The picker's previews do not change.
- [ ] **Step 4: A window on the emulator.** The `DEBUG_FEED` broadcast takes `--ei iqama <minutes>`, which gives every prayer of the stored sample that gap (Friday's Dhuhr none) and the sample's language's words (the English and Arabic of the spec's table, as `TestFeeds.withIqama` has them), given after the sample's own move, which shifts only `times` and `midnight` (`SampleFeed.kt:154`); `IQAMA=10 tools/watchface/feed.sh 16:13` and `IQAMA=10 [SAMPLE=…] tools/watchface/shoot.sh <dir> <name> 16:13` use it. Without it, nothing changes. `SampleFeedTest` holds the default.
- [ ] **Step 5: Run `:wearApp:testDebugUnitTest` and `:wearApp:testReleaseUnitTest`** (the release one exists only with `-Pandroid.onlyEnableUnitTestForTheTestedBuildType=false -Ptaqwa.unsignedRelease=true`), lint, and commit.

---

### Task 3: The Taqwa face (WP66)

**Files:**
- Modify: `tools/face-centre.py` (`prayer()`, `countdown()`), `tools/face-moon.py` (`slot0()`, `slot6()`), `tools/face-sun.py` (`dial()`), `tools/watchface/date-fit.py`, `moon-fit.py` and their tests, `tools/watchface/README.md`; `watchface/src/main/res/raw/watchface.xml` through the generators; the Arabic font subset only if a letter is missing

**Interfaces:**
- Consumes: Task 2's table, `IQAMA=` in `shoot.sh`, `phone-forms.json`'s `iqama` from Task 1.
- Produces: `IQAMA_WINDOW`, one expression in `face-centre.py` that the other generators import: slot 0 is a `RANGED_VALUE` whose range starts at 5,000 or more. (`face-moon.py:596` has a `WINDOW` already, its date window.) Inside slot 0's own group it is read without the slot's number.

**Part a (before Tasks 1 and 2 are in):**

- [ ] **Step 1: See the two reads work, in a scratch build that is never committed.** With the threshold at −5,000 the window's form shows on today's data. In slot 6's group, slot 6's own title in the accent, its alpha moved by slot 0's range; awake and always-on, in English and in Arabic. Keep the shots and the runtime's log. Both are close to what the face does today, and neither is written there. If one does not work, stop part a and report: Task 2 then adds a letter to slot 7's settings. Write the result into the header comment that lists what the runtime can do. The same scratch build is the way to look at Steps 2 to 4 before the sources are in.
- [ ] **Step 2: The centre's window copies** for Arch, Ring and Sun: with `IQAMA_WINDOW`, the prayer line is one run, slot 6's title drawn in slot 6's group, in the accent in the label's font, size and tracking, on the line's own baseline (awake full, always-on `A_LABEL`); slot 0's line is hidden. The countdown is ink, always-on at mist's level (`INK_TO_MIST`): at 13.5 units (right to left 14) while it has fewer than 14 characters (`textLength`), as every minutes form has, and at today's size from 14 up, as every under-a-minute form has. Without a window, both are exactly what they are. Exactly one copy of each shows at any time.
- [ ] **Step 3: The Moon.** With `IQAMA_WINDOW`, slot 0's chapter arc is drawn from the minute hand clockwise for 6° × (value − min), its pointer at the arc's end, and the faint arc behind the hour hand (`face-moon.py:430-431`) is hidden. The hand sweeps, so the arc starts at `([SECONDS_IN_DAY] % 3600) / 10`; from `[MINUTE] * 6` the pointer would creep. The curved prayer line writes slot 6's title in the accent. The curved countdown is ink, one size up (12.5 units, right to left 13.5) under 14 characters and at today's size from 14 up, by the same rule as Step 2.
- [ ] **Step 4: The Sun.** With `IQAMA_WINDOW`, everything `dial()` reads as now is min + max − value − 10,000, so the marker and the lit stretch stay where the clock is; no prayer's mark is lit in the accent, because the raised range meets none (`face-sun.py:207`), and that is meant; and a ring 1.1 units thick, 1.5 units outside the sun's disc (outside the crescent's by night), covers 360° × the share left from twelve, clockwise in every language, at 60% always-on.
- [ ] **Step 5: Fit.** `date-fit.py` and `moon-fit.py` measure every language's five phrases in capitals and the window's larger countdown, from `phone-forms.json`'s `iqama` (until Task 1 is in, from a scratch forms file made of the spec's table). `date-fit.py` checks only the line's own box today (`:19-20`): the window's lines must also reach no farther from the face's centre than the everyday countdown does now, so that Sun's ring (from 204.3 px) and Ring's track (from 208.4) stay as clear as they are. A phrase that does not fit is scaled in a step chosen by length, as Arch's dates are, and never cut or ended in an ellipsis. The Arabic subset holds every letter (Persian's U+0654 above all). Tests: each tool fails on a phrase made too long on purpose.

**Part b (on Task 2's head):**

- [ ] **Step 6: Merge Task 2's branch, regenerate** (`phone-forms.json` comes from Task 1's test), and run `scripts/face-gate.sh` whole. Where Google's wff-validator is not at hand (the copy pinned in `lib-validators.sh` has not been published since 18 December), run the gate's other parts one by one and hold every nesting of elements and attributes in the new `watchface.xml` to one the validated file already has; CI runs the validator on the push.
- [ ] **Step 7: The emulator pass**, into the package's shots directory: each of the four styles at 16:09, 16:10, 16:13, 16:19:30 and 16:20 with `IQAMA=10`, awake and always-on, in English; 16:10 and 16:20 also reached by the clock running into them, awake and always-on, where no frame that lasts may mix the two forms; at 16:13 in Arabic for Libya and for Saudi Arabia; Arch and Moon at 16:13 with both wearer's slots filled; Ring in Pearl at 16:13; and all four at 16:13 with no `IQAMA`, pixel-equal to shots of 2dca7325. Read every shot. The drain's share is measured with `rows.py` or `lit.py` where the eye cannot tell.
- [ ] **Step 8: Lit share.** `lit.py … undither` on the always-on frames at 16:10, 16:13 and 16:19 against each style's worst frame today (the minute before a prayer). None may be higher. If one is, that style's always-on countdown keeps today's size.
- [ ] **Step 9: Commit**, with the generated file in the same commit as the generator that wrote it.

---

### Task 4: The Apple Watch (WP67), cut from Task 1's head

**Files:**
- Modify: `Glance.swift`, `NextPrayerContent.swift`, `DebugSample.swift`, `NextPrayerViews.swift`, `NextPrayerWidget.swift` (`:72`), `ComplicationGallery.swift`
- Test: `GlanceTests`, `NextPrayerContentTests`, `DebugSampleTests`

**Interfaces:**
- Consumes: Task 1's Swift twins and the two new goldens.
- Produces: `Glance.iqama: IqamaGlance?` with `label`, `phrase`, `minutes`, `countdown`, `spoken`, `left` and `at`; nil outside a window and on every entry without its countdown.

- [ ] **Step 1: The timeline's tests, then the entries.** From the golden with the reminder on: an entry at the adhan and one at each whole minute carry the window, each drawing the minute that holds after it (10 min at the adhan of a 10-minute gap is drawn "in 9 min" one second later, exactly as the prayers' countdown is today: keep the one rule); the entry exactly at the iqama has none; an entry past the hour never has one. The timeline has at most 72 entries for every golden at every minute of its days. Without the keys the timeline equals today's.
- [ ] **Step 2: Relevance.** `relevanceWindows` runs from half an hour before the adhan to the iqama; it starts from the next adhan today (`Glance.swift:203`), so asked inside a window it first gives now to the iqama; windows never overlap (a start whose half hour begins inside the last window begins where that ends), and an instant is in one exactly when its entry is `relevant`. `NextPrayerWidget`'s relevance duration follows the same end.
- [ ] **Step 3: The four places and the card**, as the spec's table: what each draws, in `NextPrayerContent` where today's lines are made, so the tests read words and not pixels. The gauge, the corner's ring and the bar draw `left`. Capitals by `WatchRules`' own rule for labels. The spoken line is `spoken`, in the feed's language.
- [ ] **Step 4: See it.** `DebugSample` and the gallery gain the window (English and Arabic; the iqamas are given after the sample's own move, `DebugSample.swift:201`), and the gallery is drawn for a 40 mm and a 49 mm watch by the test harness that already draws it; read the pictures; no line is cut in any language's longest phrase.
- [ ] **Step 5: Build the watch app and the widget extension for the simulator, run the Swift suites, commit.**

---

### Task 5: Together

- [ ] **Step 1:** Merge the four branches into `extras/1.10.0` in task order with `--no-ff`. Generated files are regenerated, never merged by hand.
- [ ] **Step 2:** The whole gate: `scripts/test.sh`, `scripts/face-gate.sh`, the release build of `:androidApp` and `:wearApp`, the iPhone app with its watch app for the simulator.
- [ ] **Step 3:** A smoke on emulators from the merged head: the phone with the Iqama reminder off sends the feed it sends today; turned on, the paired watch's face counts from an adhan to its iqama and goes back; turned off inside a window, the face goes back at once; TalkBack's sentence in English and Arabic.
- [ ] **Step 4:** The hand-off document: the commits, how to leave the feature out, the three steps before release from the spec, and what only a real watch can show.
