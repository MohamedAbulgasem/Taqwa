# Manrope across the app (1.8.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every Latin-script word the phone app and the iPhone widgets draw is Manrope, and nothing else about the type changes.

**Architecture:** One face rule in `design/Type.kt` (pure, tested in commonTest), applied by every `TaqwaText` style and all fifteen Material typography slots; the call sites that build their own style go through it or say in a `// face:` comment why not, and a suite check holds them to that. The iPhone widget extension bundles the app's own Manrope files and picks the face from the mirror's language, as the Apple Watch already does.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.12 resources (`Res.font.*`), Material3; SwiftUI WidgetKit; bash checks in `scripts/`.

**Spec:** `docs/superpowers/specs/2026-11-23-taqwa-manrope-design.md` (rules 1–10 are cited by number below).

## Global Constraints

- Branch `font/manrope` in `.claude/worktrees/font-manrope`, based on 825be46b3 (1.7.0 (46)). Never push, never touch another worktree's files.
- Commits: author and committer Mohamed Abulgasem <mohamed.abulgasem.ly@gmail.com> (the worktree's config); no Co-Authored-By, no mention of AI anywhere; the repo's message style ("Type: …", a plain sentence saying what changed and why).
- Gradle only through `~/Desktop/Workspace/apps/Taqwa-work/font-manrope/gradle-locked.sh <step> <gradle args…>` or `… <step> --test-sh` (the Mac's one heavy-job lock, the simulator lock for simulator tests, `--no-daemon`, JDK 21, waits for 25 % free memory). Never run `./gradlew` or `scripts/test.sh` directly. At most two lanes at once.
- Devices: the Android emulator AVD `Shots_Pixel_8` on port 5556 only, addressed as `adb -s emulator-5556`; never `emulator-5558` (another session's watch) or the plugged-in phone KB2604110095; stop only your own emulator by serial. iPhone: a simulator you create for this lane (`Font iPhone 17 Pro`, iOS 27.0 runtime); never a physical device, never TestFlight.
- No copy changes in any language. If a fix seems to need new words, stop and report.
- Arabic, Urdu and Bengali interfaces: identical to 1.7.0 to the pixel (rules 2–3).
- Sizes, weights, colours and tracking of the spec's styles (`TaqwaText.Latin`) do not change; no line height is added (rule 6).
- The Manrope files: every weight's copies in the repo are byte-identical; the app ships Light, Regular, SemiBold, Bold, ExtraBold; Bold is `site/assets/fonts/Manrope-Bold.ttf` copied (sha256 4aed5d180a4f…); nothing is downloaded.
- Mohamed's accessibility rule: a fix for larger text leaves the default text size looking as it does with Manrope alone.
- Ledger: `~/Desktop/Workspace/apps/Taqwa-work/font-manrope/ledger.md` — each task appends what it did, its commits, its test runs and anything it could not settle.

## Review Focus

1. **Arabic typed into a Latin-interface field** (Quran search, city search, the Tasbeeh phrase) on the iPhone and on Android: Arabic letters, never boxes (rule 4) — Task 2's test and Task 6's check.
2. **Arabic-script content inside a Latin interface** (prayer names beside Latin ones, the Quran list's Arabic surah names, adhkar Arabic, "Maghrib · المغرب" in the widgets): drawn exactly as 1.7.0 — Task 2's sweep, Task 6's diffs.
3. **Larger text** (Android 1.3× and 2×, the iPhone's larger sizes) on the countdown ring, Settings rows, segmented controls, the Home watch card, onboarding, the widget pictures — Task 5's tests and Task 6's sheets.
4. **The interface's language changes** (per-app language on Android, the iPhone's language): the face follows at once; nothing cached keeps Manrope on an Arabic screen or the system font on an English one — Task 1's test of the composition-level family.
5. **Widgets agree with their pictures:** the Android prayer widget stays the system font and its picture on the Widgets screen draws it that way on Android; the iPhone widgets and their pictures are Manrope; the Lock Screen picture's clock is the system face — Tasks 3–4.

---

### Task 1: The face rule in the type system

**Files:**
- Create: `shared/src/commonMain/composeResources/font/Manrope-Bold.ttf` (copy of `site/assets/fonts/Manrope-Bold.ttf`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/Type.kt`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/TaqwaTheme.kt:52`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/i18n/DisplayNames.kt:59-65` (KDoc only, if the rule moves)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/AboutScreen.kt:271` (`TaqwaText.Latin.caption` → `TaqwaText.caption`, as the spike did)
- Test: `shared/src/commonTest/kotlin/world/taqwa/app/design/TypeTest.kt`; `shared/src/iosTest/kotlin/world/taqwa/app/design/TypeFaceTest.kt` (new)

**Interfaces:**
- Produces:
  - `internal val ManropeWeights: List<Pair<FontResource, FontWeight>>` — Light 300, Regular 400, SemiBold 600, Bold 700, ExtraBold 800, in that order; `@Composable fun manropeFamily(): FontFamily` builds from it.
  - `fun TaqwaText.inScript(style: TextStyle, latin: Boolean, latinFamily: FontFamily): TextStyle` — pure. Latin: the style with `fontFamily = latinFamily` when the style names no family (an explicit family always wins). Not Latin: `forScript(style, arabic = true)` and the family left as the style has it.
  - `@Composable fun TaqwaText.faced(style: TextStyle): TextStyle` — `inScript` for the interface's language; the family comes from `LocalLatinFamily` (provided once by `TaqwaTheme`), and is resolved on the spot when no theme is above.
  - `val LocalLatinFamily: ProvidableCompositionLocal<FontFamily?>` (default `null`).
  - `TaqwaText.countdown | screenTitle | rowLabel | rowTime | sectionLabel | caption` = `faced(Latin.x)`.
  - `fun taqwaTypography(base: Typography, latin: Boolean, latinFamily: FontFamily): Typography` — pure: all fifteen slots get `inScript`; under a Latin face a slot whose weight is `FontWeight.Medium` (or unset where Material's default is Medium) gets `FontWeight.SemiBold`. `@Composable fun TaqwaTypography()` delegates to it.

- [ ] **Step 1: Write the failing tests** in `TypeTest.kt` (keep the four existing ones):
  - `manropeShipsFiveWeights`: `ManropeWeights.map { it.second } == listOf(Light, Normal, SemiBold, Bold, ExtraBold)`.
  - `latinStylesTakeTheLatinFamily`: for each of the six `Latin` styles, `inScript(it, latin = true, F).fontFamily == F` and `inScript(it, true, F).copy(fontFamily = null) == it`.
  - `anExplicitFamilyWins`: `inScript(TextStyle(fontFamily = G), true, F).fontFamily == G`.
  - `otherScriptsKeepTheSystemFaceAndNoTracking`: `inScript(Latin.screenTitle, false, F).fontFamily == null` and its `letterSpacing == TextUnit.Unspecified`.
  - `everyMaterialSlotTakesTheFace`: build `taqwaTypography(Typography(), true, F)` and assert all fifteen slots (`displayLarge` … `labelSmall`) have `fontFamily == F`; with `latin = false` none has `F`.
  - `mediumBecomesSemiBoldUnderManrope`: `labelLarge`, `labelMedium`, `labelSmall`, `titleMedium`, `titleSmall` are `SemiBold` under `latin = true` and keep Material's weight under `latin = false`.
  (`F`/`G`: two distinct `FontFamily` values, e.g. `FontFamily.Serif` and `FontFamily.Monospace`.)
- [ ] **Step 2: Run them and see them fail:** `gradle-locked.sh t1-red :shared:testAndroidHostTest --tests 'world.taqwa.app.design.TypeTest'` (use the host-test task name `scripts/test.sh` runs) → compile errors for the missing names.
- [ ] **Step 3: Implement** the interfaces above in `Type.kt`; copy the Bold file; `TaqwaTheme` provides `LocalLatinFamily provides manropeFamily()` (only when the interface is Latin; `null` otherwise) and `typography = TaqwaTypography()`. Keep `forScript` and `Latin` exactly as they are. Correct the KDoc that claims the styles were already Manrope.
- [ ] **Step 4: Write `TypeFaceTest.kt` (iosTest)**: under `TaqwaTheme`, a `Text("Fajr", style = TaqwaText.rowLabel)` lays out with a non-null `fontFamily` in English, and inside `inLanguage("ar") { … }` (helper in `feature/prayer/InLanguage.kt`) with `fontFamily == null`; the same `Text` with no theme above is still Manrope in English. Read the family from `SemanticsActions.GetTextLayoutResult` (`layoutInput.style.fontFamily`).
- [ ] **Step 5: Run both test classes** (`gradle-locked.sh t1-green :shared:testAndroidHostTest --tests '…TypeTest' :shared:iosSimulatorArm64Test --tests '…TypeTest' --tests '…TypeFaceTest'`) → PASS.
- [ ] **Step 6: Commit** `Type: Manrope in every TaqwaText style and Material slot under a Latin-script interface, with Manrope Bold for Bold`.

### Task 2: Every text that builds its own style

**Files:**
- Create: `scripts/check-fonts.sh`, `scripts/test-check-fonts.sh`
- Modify: `scripts/test.sh` (run `scripts/test-check-fonts.sh` then `scripts/check-fonts.sh` in its first, Gradle-free section, as it runs the other checks)
- Modify (each `TextStyle(`, `FontFamily.Default`, `BasicText(`, `BasicTextField(` in `shared/src/commonMain/kotlin`, outside `design/Type.kt`): at least `feature/settings/CitySearchScreen.kt:85`, `feature/tasbeeh/TasbeehScreen.kt:541,753,865`, `feature/prayer/PrayerTimeline.kt:240,272`, `feature/adhkar/AdhkarPage.kt:190,234`, `feature/adhkar/AdhkarScreen.kt:575`, `feature/quran/AyahActions.kt:285`, `feature/quran/MushafPageView.kt:260,267,367,635,637`, `feature/quran/QuranRootScreen.kt:540`, `feature/qibla/QiblaDial.kt:82`, `feature/qibla/QiblaMiniDial.kt:43`, `feature/recitation/PlayerBar.kt:145`, `feature/settings/AyahWidgetPreview.kt:287`, `feature/settings/MatchMyMosqueScreen.kt:312`, `feature/settings/WidgetsSettingsScreen.kt:966`, `design/MushafFont.kt:34`.
- Test: `shared/src/iosTest/kotlin/world/taqwa/app/design/FieldFaceTest.kt` (new)

**Interfaces:**
- Consumes: `TaqwaText.faced(style)`, `LocalLatinFamily` (Task 1).
- Produces: `scripts/check-fonts.sh` (exit 0 clean; exit 1 with `file:line: <reason>` lines) checking:
  1. each Manrope weight's copies are byte-identical across `shared/src/commonMain/composeResources/font/`, `site/assets/fonts/`, `wearApp/src/main/res/font/`, `watchface/src/main/res/font/` (names differ: `Manrope-SemiBold.ttf` / `manrope_semibold.ttf`);
  2. `composeResources/font/` holds exactly the five Manrope weights and `uthmanic_hafs.ttf`;
  3. in `shared/src/commonMain/kotlin` outside `design/Type.kt`, every line with `TextStyle(`, `FontFamily.Default`, `BasicText(` or `BasicTextField(` has a `// face: <reason>` comment on it or on one of the four lines above;
  4. in `iosApp/TaqwaWidget/*.swift`, every `.font(.system(` and `.font(.<text style>)` has a `// face:` comment on it or on one of the two lines above (Task 4 leaves only SF Symbol sizing and Arabic-script text so marked).

- [ ] **Step 1: Write `scripts/test-check-fonts.sh`** — runs `check-fonts.sh` against a scratch copy (`mktemp -d`, `git worktree`-free: `rsync` of the five paths) with one planted fault per rule (a differing byte in `wearApp/…/manrope_light.ttf`; an extra `Manrope-Medium.ttf`; a `TextStyle(fontSize = 12.sp)` without a comment; a `.font(.system(size: 12))` without a comment) and expects exit 1 naming that file each time, then the untouched copy → exit 0 once the sweep is done. `check-fonts.sh` takes the repository root as `$1` (default: its own repo).
- [ ] **Step 2: Run it** → fails (no `check-fonts.sh`).
- [ ] **Step 3: Write `scripts/check-fonts.sh`** (bash + the system `shasum`; no Python needed).
- [ ] **Step 4: Sweep** each listed site and any other the check finds. Decide by the spec's rules and write the `// face:` line saying which face and why:
  - Latin-interface text with no family of its own → `TaqwaText.faced(…)` or a `TaqwaText` style (rule 1): the city search field (typed text, as its placeholder), the Tasbeeh preset pills (remove `fontFamily = FontFamily.Default`) and the Tasbeeh phrase field (rule 4).
  - Arabic-script content → keep `FontFamily.Default` / Hafs (rule 3): the dhikr, the dua Arabic and istiʿadhah, the Arabic prayer names, the Mushaf, the ayah widget picture's Arabic.
  - Already through `LocalTextStyle.current.merge(…)` or `manropeFamily()` → keep, comment only.
- [ ] **Step 5: Write `FieldFaceTest.kt` (iosTest)** under `TaqwaTheme` in English: the city search field with "القاهرة" typed, the Quran search field with "الرحمن" and the Tasbeeh phrase field with "سبحان الله" each lay out with no glyph missing — every character's `getBoundingBox` has a non-zero width and the line's width is within 25 % of the same text measured with `FontFamily.Default`. If a platform draws boxes, keep the OS face for that field on that platform (`// face:` says why) and write the finding in the ledger.
- [ ] **Step 6: Run** `scripts/test-check-fonts.sh`, `scripts/check-fonts.sh` and `gradle-locked.sh t2 :shared:iosSimulatorArm64Test --tests '…FieldFaceTest'` → PASS.
- [ ] **Step 7: Commit** `Type: every text that builds its own style says which face it draws, and the suite checks it`.

### Task 3: Pictures of widgets and of the Lock Screen

**Files:**
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/WidgetPreview.kt`, `WidgetsSettingsScreen.kt:876-966` (`LockScreenStage`, `LockScreenAccessory`, `AccessoryLine`), `AyahWidgetPreview.kt`
- Modify: the platform seam the Widgets screen already uses to tell the iPhone from Android (find it from `bodyKey(isIos)` in `WidgetsSettingsScreen.kt:382`); add one value there if none fits.
- Test: `shared/src/commonTest/kotlin/world/taqwa/app/feature/settings/WidgetFaceTest.kt` (new)

**Interfaces:**
- Consumes: `TaqwaText.inScript`, `LocalLatinFamily` (Task 1).
- Produces: `fun widgetPictureFamily(widgetDrawsAppFont: Boolean, latinFamily: FontFamily?): FontFamily?` — `latinFamily` when the real widget on this phone draws the app's font (the iPhone, after Task 4), `FontFamily.Default` otherwise (Android's prayer widget, rule 9).

- [ ] **Step 1: Write `WidgetFaceTest`**: `widgetPictureFamily(true, F) == F`; `widgetPictureFamily(false, F) == FontFamily.Default`; `widgetPictureFamily(true, null) == null` (non-Latin interface: the system face as before).
- [ ] **Step 2: Run it** → FAIL (missing function).
- [ ] **Step 3: Implement** and apply: the home-screen widget picture (`WidgetPreview.kt`) and the Lock Screen accessory picture use `widgetPictureFamily(…)`; the Lock Screen picture's big clock is `FontFamily.Default` (rule 7, `// face:` says it is the phone's clock); the Ayah widget picture's translation and footer are Manrope on both phones (both real Ayah widgets draw Manrope after Task 4). Weights and sizes stay.
- [ ] **Step 4: Run** `gradle-locked.sh t3 :shared:testAndroidHostTest --tests '…WidgetFaceTest'` and `scripts/check-fonts.sh` → PASS.
- [ ] **Step 5: Commit** `Widgets: each picture of a widget draws it in the face that widget has on this phone`.

### Task 4: The iPhone widgets in Manrope (its own lane, Swift only)

**Files:**
- Create: `iosApp/TaqwaWidget/TaqwaWidgetFont.swift`
- Modify: `iosApp/TaqwaWidget/TaqwaWidgetViews.swift`, `TaqwaAyahWidget.swift`, `TaqwaWidgetPreviews.swift`, `iosApp/TaqwaWidget/Info.plist` (`UIAppFonts`: `Manrope-Light.ttf`, `Manrope-Regular.ttf`, `Manrope-SemiBold.ttf`, `Manrope-Bold.ttf`, `Manrope-ExtraBold.ttf`, beside `uthmanic_hafs.ttf`)
- Modify: `iosApp/iosApp.xcodeproj/project.pbxproj` — the "Manrope (shared)" group gains file references for `Manrope-Regular.ttf` and `Manrope-Bold.ttf` (paths like the three it has, into `shared/src/commonMain/composeResources/font/`); the TaqwaWidget target's Resources phase gains the five; its Sources phase gains `TaqwaWidgetFont.swift`. Never copy a font file into `iosApp/`.

**Interfaces:**
- Consumes: `UiLanguage.Companion.of(code).latinScript` from the widgetcore framework the widget already links (`widgetcore/src/commonMain/kotlin/world/taqwa/app/i18n/UiLanguage.kt`); the entry's `languageTag` (`TaqwaWidgetViews.swift:105`), `""` for the placeholder (then `Locale.current`).
- Produces:
  ```swift
  enum TaqwaWidgetFont {
      enum Weight { case light, regular, semiBold, bold, extraBold }   // PostScript names Manrope-Light … Manrope-ExtraBold
      static func latin(languageTag: String) -> Bool
      static func fixed(_ weight: Weight, _ size: CGFloat, latin: Bool) -> Font      // .custom(name, fixedSize:) or .system(size:weight:)
      static func relative(_ weight: Weight, _ size: CGFloat, to style: Font.TextStyle, latin: Bool) -> Font  // .custom(name, size:relativeTo:) or the system style
  }
  ```

- [ ] **Step 1:** Check each PostScript name from the files themselves (`CGFont`/`fc-scan` or fontTools in a scratch venv), as `TaqwaHafs` did — never guess.
- [ ] **Step 2:** Replace every text font per spec rule 8: `.system(size:)` → `fixed`; `.headline`/`.caption`/`.caption2` → `relative` with the same text style and its point size (17 / 12 / 11); nearest weight (regular → regular, medium → semiBold, semibold → semiBold, bold → bold, heavy → extraBold); the two big countdowns (`TaqwaWidgetViews.swift:339,364`) → `fixed(.regular, 34 / 36)` keeping `.monospacedDigit()`; `TaqwaHafs` and any SF Symbol sizing stay, marked `// face:`.
- [ ] **Step 3:** Build the widget extension for the simulator through `scripts/ios-build.sh` (or the `xcodebuild` it runs, under the heavy lock) → BUILD SUCCEEDED; `scripts/check-fonts.sh` → PASS.
- [ ] **Step 4:** On the lane's simulator, install the debug app, add the small and medium prayer widgets, the Ayah widget and the Lock Screen widgets, and screenshot them in English and Arabic (Arabic must match 1.7.0's build of the same widgets); put the pictures in the ledger's folder.
- [ ] **Step 5: Commit** `iPhone widgets: Manrope for Latin-script text, from the app's own files, as on the Apple Watch`.

### Task 5: Layout at every text size

**Files (each change only where Task 6 or these tests show a fault):**
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/CountdownRing.kt`; the Settings root's Prayer times row (`feature/settings/SettingsRootScreen.kt`); the Quran tab's Surah · Juz · Bookmarks control (`design/components/TaqwaSegmented*.kt` or its caller in `feature/quran/QuranRootScreen.kt`); any screen Task 6 lists.
- Test: `shared/src/iosTest/kotlin/world/taqwa/app/design/components/CountdownRingTextTest.kt`, `…/feature/settings/PrayerTimesRowTest.kt`, extend `…/design/components/TaqwaSegmentedTest.kt` (all new tests under `TaqwaTheme`, English, at 360 dp, fontScale 1, 1.3 and 2 unless said).

- [ ] **Step 1: Write the failing tests:**
  - `ringTextsStayInsideTheStroke`: `CountdownRing` at 196 dp and at the smallest landscape diameter it is given, label "MAGHRIB IN", countdown "10:23:45", clock "19:27": every text's bounds lie inside the circle of radius (diameter/2 − stroke) at all three scales; at fontScale 1 the three texts' sizes equal 1.7.0's styles (11 sp, 36 sp, caption).
  - `prayerTimesRowShowsTheWholeName`: the Settings Prayer times row with each of "Cape community calendar", "Egyptian Survey Authority", "Islamic Foundation Toronto", "Egyptian General Authority", "Communauté du Cap" (fr), "Muftiat du Tatarstan" (fr), "Diyanet İşleri Başkanlığı" (tr) passes `assertWhole` (`feature/prayer/WatchCardFixtures.kt:158`).
  - `segmentLabelsNeverBreakInsideAWord`: "Surah", "Juz", "Bookmarks" at 2×: no line of a label ends inside a word (`TextLayoutResult.getLineEnd` lands on a space or the text's end).
- [ ] **Step 2: Run** → the failures the spike predicted.
- [ ] **Step 3: Fix** with the smallest change that holds at every scale and leaves fontScale 1 as Manrope alone draws it: the ring's texts shrink to fit inside the stroke past the default size (e.g. `BasicText` with `TextAutoSize.StepBased`, `maxFontSize` = today's size, merging `LocalTextStyle` as `AdhkarScreen.kt:575` does), never below 1.7.0's default size; the row lets the name wrap under or beside its label rather than cutting it; the segmented control sizes its labels to fit whole words.
- [ ] **Step 4: Run** the three tests and the existing `TaqwaSegmentedTest`, `ControlSemanticsTest`, `PrimaryButtonLabelTest` → PASS. Update `PrimaryButtonLabelTest.atTheDefaultTextSizeALabelThatFitsThePillStaysOnOneLine` to measure with the label's real style under `TaqwaTheme` (it measures the system font today).
- [ ] **Step 5: Commit** one commit per fixed place, e.g. `Prayer: the countdown ring's words stay inside its stroke at every text size`.

### Task 6: Before and after, on Android and the iPhone

**Files:**
- Create: `~/Desktop/Workspace/apps/Taqwa-work/font-manrope/{scripts,apk,shots,sheets,diffs}/` (outside the repo). Start from the spike's `Taqwa-work/font-compare/scripts/` (`setup-device.sh`, `lib.sh`, `pass.sh`, `make_sheets.py`, `side_by_side.py`), pointed at this lane's emulator, worktrees and folders.
- "Before": a detached worktree `.claude/worktrees/font-manrope-before` at 825be46b3, built once (Android debug APK, iOS simulator app).

- [ ] **Step 1:** Shape `emulator-5556` as the spike did (1080×2340 at 480 dpi, 360 dp wide, 24-hour clock, demo status bar, clock held at 17:25 Cape Town; Africa/Johannesburg zone) and the iPhone simulator the same way (status bar override, `SIMCTL_CHILD_TZ`).
- [ ] **Step 2:** Shoot both builds, same steps: every screen in spec "Layout holds" plus onboarding, Prayer (top, cards, Jumuʿah pill, notices), Quran (list, search with Arabic typed, reader, Mushaf header), Adhkar (list, card), Tasbeeh (presets, phrase field), Qibla, Settings (root, Prayer times, Notifications, Appearance, Widgets, About, city search with Arabic typed, Match my mosque), the player bar and download sheet, Home's watch card (Android) — en at 1×, 1.3×, 2×; fr, tr, id at 1×; ar, ur, bn at 1× (controls). The iPhone: the same in en at the default and the two largest non-accessibility sizes, fr/tr/id default, ar control, and Task 4's widgets.
- [ ] **Step 3:** Sheets (before left, after right) and pixel diffs for ar, ur, bn (expect 0 differing pixels outside the status bar); a findings list: every clip, overlap, cut, word broken inside itself, wrong face, box glyph — each with its picture.
- [ ] **Step 4:** Each finding → a Task 5 fix (with its test) or a ledger note saying why it stands; re-shoot the affected screens after the fixes.

### Task 7: Docs

**Files:**
- Modify: `docs/superpowers/specs/2026-09-06-taqwa-prayer-times-qibla-design.md:76` (a dated note: since 1.8.0 every Latin-script style carries Manrope; the app ships five static weights, not the variable font), `docs/ATTRIBUTION.md:16-17` (the app's five files incl. Bold; the iPhone widget extension and the Apple Watch carry the app's own files; the site's Bold is the app's Bold), `docs/STORE-CHECKLIST.md` (the 1.8.0 re-shoot: the 64 store shots and the 20 Latin-script site pictures).
- [ ] **Step 1:** Write them; `scripts/check-strings.sh` and `site/build.py --check` still pass (nothing on the site changes).
- [ ] **Step 2: Commit** `Docs: Manrope across the app from 1.8.0`.

### Finish

- [ ] `gradle-locked.sh final --test-sh` → exit 0 (whole suite incl. the Swift WatchCore tests and the new checks).
- [ ] Whole-branch review (correctness and i18n, layout and accessibility, iOS/Swift and the project file) → every finding fixed or answered in the ledger.
- [ ] Ledger closed with: commits, tests, sheets, and the decisions Mohamed should see.
