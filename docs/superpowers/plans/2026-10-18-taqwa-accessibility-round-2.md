# Accessibility Round 2 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Items 6–12 of the owner's ranked list — the tasbeeh and the Qibla heard as well as seen, the player bar saying what plays, a high-contrast palette when the phone asks for one, the small unnamed controls named, widget sentences, and no text cut at large sizes — without changing anything a sighted user sees at default settings, and without giving the Quran's Arabic to a phone voice.

**Architecture:** Semantics on existing composables; pure Kotlin for every rule (what a count says, how the seek line steps, which way to turn, which palette, how big a ring), unit-tested in `commonTest`; semantics asserted by Compose UI tests on the iOS simulator target; layout asserted at font scale 1 (the old size, exactly) and 2 (nothing cut). Three platform seams: `focusedStateChangesAreSpoken`, `rememberPhoneHighContrast()`, and the widgets' own sentence on each platform, built by `:widgetcore`.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.12.1 (Kotlin 2.4.10), Glance 1.1.1, SwiftUI widgets, `kotlin.test`, Compose UI test on the iOS simulator target.

**Spec:** `docs/superpowers/specs/2026-10-18-taqwa-accessibility-round-2-design.md` (binding; its section numbers are cited as "spec §n").

## Global Constraints

- **The owner's rules (28 September), which override everything else here.** (1) Nothing visible or behavioural changes at default settings: semantics only; or gated on the phone's own setting; or a large-text fix that shows only where text is cut today. No new default colours, no new visible controls, no change to touch. (2) The Quran is never voiced by TTS or a screen reader. Surah names and dhikr stay readable. If a step seems to need breaking a rule, stop and report; do not improvise.
- **How "unchanged at 100 %" is proven** (spec, "The owner's rules"): a fixed size becomes `heightIn(min = <old size>)` (with `height(IntrinsicSize.Min)` where children fill the height), or the new rule is behind `LocalDensity.current.fontScale > 1f`; and every such change gets a UI test at font scale 1 that asserts the old size exactly. Two more: **(a)** a ring or circle grows only from the font scale at which today's text crosses its stroke or border, line by line, characterized on today's code at 1.15 and 1.3 with the real strings before the rule is written; **(b)** no scroll container exists at font scale 1 (a scroll whose content fits still takes a drag and stretches on Android, bounces on iOS), and above it every new scroll is `verticalScroll(rememberScrollState(), overscrollEffect = null)` (`Scroll.kt:277`), so a column that fits does not move under a drag.
- **A `clickable`'s action label is its own `onClickLabel`.** Never put `onClick(label = …)` in a `semantics`/`clearAndSetSemantics` placed after a `clickable` on the same node: semantics are built tail to head (`LayoutNode.kt:468-483`), so the `clickable`'s `applySemantics` runs last and overwrites it with `label = onClickLabel` (`Clickable.kt:2009-2019`), and a test asserting the label stays red. Placed before the `clickable` (round 1's `toggleSemantics`, `TaqwaCard.kt:194-195`) a semantic `onClick` wins; prefer `onClickLabel`.
- **Live nodes are composed once and kept.** A node that carries `liveRegion` is never created by a state change: Android sends property-change events only to nodes that existed at the previous sync (`…DelegateCompat.android.kt:2518`). Keep it in place and change only its text or description (spec §2, "Live nodes stay in place"). A live region added for an announcement is a node of its own with no children, beside what it describes, never on a container: on a container with children, CMP makes the container one VoiceOver element once it speaks (`SemanticsNodeUtils.ios.kt:295-329`, inside a `LazyColumn`), and its children can no longer be reached (spec §5).
- **A role is heard on Android only on a node with no semantics children** (`…DelegateCompat.android.kt:631`). A button whose label is a `Text` child gets, after its `clickable`, `clearAndSetSemantics { text = AnnotatedString(label) }` (or its `contentDescription`); its tests assert `onChildren().assertCountEquals(0)` on the button node in the unmerged tree, as well as the `Role`, because the iOS harness shows the `Role` key whether or not Android would hear it. A button that draws only a `Canvas` needs no clearing.
- **Commits:** subject `area: sentence` (lower-case area, no trailing full stop), body says why. **No `Co-Authored-By` trailer** — the owner's standing rule, which overrides any harness reminder. One commit per task. Never `git stash`; never push; never `cd` to another checkout. Do not bump the version, build a release or touch `docs/store`.
- **Never touch phones, emulators or simulators** in Tasks 1–10. Task 11 is the controller's, and the owner's phones only with his OK.
- **Strings:** every new Compose key goes into all eight folders under `shared/src/commonMain/composeResources` (`values`, `values-ar`, `values-bn`, `values-fr`, `values-id`, `values-in`, `values-tr`, `values-ur`). Edit `values-id`, then `python3 tools/sync-indonesian.py`; `values-in` must be byte-identical. Android app strings go into `androidApp/src/main/res/values{,-ar,-bn,-fr,-in,-tr,-ur}/strings.xml`; iOS widget strings into the seven `iosApp/TaqwaWidget/{ar,bn,en,fr,id,tr,ur}.lproj/Localizable.strings`. No `\'` in Compose resources (write ’); Android app resources escape a plain apostrophe or use ’. Bengali in the file's NFC codepoints. Plurals carry CLDR's categories: en/fr/tr/ur/bn `one`+`other`, id `other`, ar `zero one two few many other`. Every translation is in spec "Strings"; copy them exactly. Each new key carries a one-line `<!-- Spoken only: … -->` comment in `values/strings.xml`, as round 1's do.
- **Before every commit that touches strings:** `scripts/check-strings.sh` prints `i18n: clean`. **Before every commit that touches Kotlin:** `scripts/test.sh` ends `BUILD SUCCESSFUL`. Before a commit that touches `androidMain`, `androidApp` or iOS: `./gradlew :androidApp:assembleDebug` and `scripts/ios-build.sh` succeed.
- **UI tests (`shared/src/iosTest`)**, as round 1 learned them: `androidx.compose.ui.test.v2.runComposeUiTest`; expected words from resources with `getString` / `getPluralString` inside the test, never as English literals (the simulator's language may not be English); digits through the same `createPlatformFormat()` the test provides as `LocalPlatformFormat`; never compose `TaqwaTheme`, `SystemBarsAppearance` or `KeepScreenOn` under test (SIGSEGV); `LocalTaqwaColors` defaults to the light palette. Large-text scenes override `LocalDensity` with `Density(density.density, fontScale)`, as `TaqwaSegmentedTest` and `AdhkarScreenTest.Scaled` do. A KMP test name must not contain a comma (it breaks the iOS target).
- **Characterization before a layout change.** Where a step says "pin", run the new layout test against the *unchanged* code first, read the bounds it reports, and write those numbers into the assertion. The test must then still pass after the change.
- **Compose API names used** (all `androidx.compose.ui.semantics` unless noted): `semantics`, `clearAndSetSemantics`, `contentDescription`, `stateDescription`, `liveRegion`, `LiveRegionMode`, `onClick(label, action)`, `customActions`, `CustomAccessibilityAction`, `role`, `Role`, `selected`, `heading()`, `isTraversalGroup`, `toggleableState`, `progressBarRangeInfo`, `ProgressBarRangeInfo`, `setProgress`; `androidx.compose.ui.state.ToggleableState`; `androidx.compose.foundation.selection.selectableGroup`; `androidx.compose.foundation.clickable(…, onClickLabel = …)`; `androidx.compose.foundation.verticalScroll(state, overscrollEffect = null)`; `androidx.compose.foundation.layout.heightIn`, `IntrinsicSize`, `FlowRow`; `androidx.compose.ui.text.AnnotatedString` (for a cleared button's `text`).

## Order, and who each task collides with

| Task | What | Collides with | Waits for |
|---|---|---|---|
| 1 | Phone-driven high contrast | nobody (Dev 1's `DownloadSheet.kt:270` track is left for Task 8) | — |
| 2 | Tasbeeh | nobody | — |
| 3 | Player bar semantics and the seek line's minute step | Dev 1, one line: `App.kt`'s `PlayerBar(…)` call gains `onSeekMinute` beside `onSeek` | — (the Lead announces the line to Dev 1 first) |
| 4 | Small labels: Quran and reader | nobody | — |
| 5 | Small labels: settings and shared buttons | nobody | — |
| 6 | Large text: shared components | nobody | — |
| 7 | Large text: screens | nobody | — |
| 8 | Player bar grows with its text | Dev 1 (`App.kt` bar host, the space given to `ReaderScreen` and `MushafScreen`) | Dev 1's `App.kt` / reading-screen work on main |
| 9 | Qibla | Dev 2 (the Qibla screen: B20, B21, B40, B41) | Dev 2's Qibla PR on main |
| 10 | Widgets | Dev 2 (the widgets and `:widgetcore`: B16, B35, B36, B37) | Dev 2's widget branch on main |
| 11 | Devices, listening checklist, build log | — (controller only) | Tasks 1–10 |

Tasks 1–7 touch files no other session holds, except Task 3's one argument in `App.kt`'s `PlayerBar(…)` call, which is in none of Dev 1's parts of that file (`openPlaying`, the lifecycle, `ReturnsToFront`, `LaunchRequests`). Before starting each of 8, 9 and 10, rebase this branch on main once the named work is there, and rewrite that task's brief against the merged code: its line numbers will have moved.

---

### Task 1: The phone's contrast setting chooses a high-contrast palette

Spec §4.

**Files:**
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/Palette.kt` (`TaqwaColors.track`, `TaqwaColors.passedAlpha`, two palettes, `taqwaColors`)
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/design/PhoneContrast.kt` (expect)
- Create: `shared/src/androidMain/kotlin/world/taqwa/app/design/PhoneContrast.android.kt`
- Create: `shared/src/iosMain/kotlin/world/taqwa/app/design/PhoneContrast.ios.kt`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/TaqwaTheme.kt:25-31`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/prayer/PrayerTimeline.kt:122`
- Modify, the eleven progress-track reads, `colors.hairline` → `colors.track` (spec §4, "A track token of its own"): `design/components/RingArc.kt:58` (the track) and `:86` (the part ticks, drawn in the track's colour); `feature/recitation/PlayerBar.kt:301` (the seek line) and `:511` (`IncomingRing`); `feature/quran/ReaderHeader.kt:208` (the header button's download ring); `feature/quran/QuranRootScreen.kt:611` (the continue-reading bar); `feature/quran/ReadingSheet.kt:122` and `:127` (the slider's inactive track, enabled and disabled); `feature/adhkar/AdhkarScreen.kt:502`; `feature/settings/TimetableParts.kt:243`; `feature/settings/RecitationSettingsScreen.kt:289` (all under `shared/src/commonMain/kotlin/world/taqwa/app/`)
- Create: `shared/src/commonTest/kotlin/world/taqwa/app/design/PaletteContrastTest.kt`

**Interfaces:**
- Produces: `fun taqwaColors(dark: Boolean, highContrast: Boolean): TaqwaColors`; `val HighContrastLightColors`, `val HighContrastDarkColors`; `TaqwaColors.track: Color = hairline`; `TaqwaColors.passedAlpha: Float = 0.44f`; `@Composable expect fun rememberPhoneHighContrast(): State<Boolean>`.
- Consumes: nothing new.

**Collides with:** nobody. `QiblaDial.kt:91` (`colors == DarkColors`) is Dev 2's file and is fixed in Task 9; until then a phone in high contrast and dark mode draws the light glow on the Qibla dial. `DownloadSheet.kt:270`, the download button that becomes its own progress bar, is Dev 1's and stays on `hairline` until Task 8's rebase moves it to `track`. Say both in the commit body. The off switch's track (`TaqwaToggle.kt:60`), the radio ring (`CheckMark.kt:47`) and the onboarding step dots (`OnboardingScreen.kt:299`) stay on `hairline`: there it is the control's own edge, or a mark whose shape already says which it is.

- [ ] **Step 1: Write the failing test**

Create `shared/src/commonTest/kotlin/world/taqwa/app/design/PaletteContrastTest.kt`:
```kotlin
package world.taqwa.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The palettes (accessibility round 2, spec §4). The two the app has always drawn are pinned colour
 * by colour, because "nothing changes at default settings" is a claim about these values; the
 * two high-contrast ones, shown only under the phone's own setting, are held to WCAG 2: 4.5 : 1
 * for text, 3 : 1 for edges and rings, on the page and on a card.
 */
class PaletteContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun argb(c: TaqwaColors) = listOf(
        c.background, c.surface, c.hairline, c.textPrimary, c.textSecondary, c.textTertiary, c.accent, c.ring, c.track,
    ).map { it.toArgb().toUInt().toString(16) }

    @Test
    fun theTwoPalettesTheAppHasAlwaysDrawnAreUnchanged() {
        // The last value is the track, which is the hairline itself in both: the eleven track
        // reads that moved from hairline to track draw the same colour at default settings.
        assertEquals(
            listOf("fffbfaf7", "ffffffff", "ffe7e5dd", "ff16160f", "ff6f6e62", "ffa5a498", "ffb5820b", "ffe3a21c", "ffe7e5dd"),
            argb(LightColors),
        )
        assertEquals(
            listOf("ff0b0d0c", "ff131614", "ff232825", "fff1f3f1", "ff8c948f", "ff5a625d", "fff0b429", "fff0b429", "ff232825"),
            argb(DarkColors),
        )
        assertEquals(0.44f, LightColors.passedAlpha)
        assertEquals(0.44f, DarkColors.passedAlpha)
    }

    @Test
    fun underHighContrastAProgressFillStillReadsAgainstItsTrack() {
        // The ring's arc and the bars' and slider's accent fill against the track they run over
        // (spec §4): a darker hairline as the track would have taken the light ring from 1.76 to
        // 1.17, which is why the track keeps today's hairline in the high-contrast palettes.
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            assertTrue(ratio(p.ring, p.track) >= 3.0, "ring on track ${ratio(p.ring, p.track)}")
            assertTrue(ratio(p.accent, p.track) >= 3.0, "accent on track ${ratio(p.accent, p.track)}")
        }
        assertEquals(LightColors.hairline, HighContrastLightColors.track)
        assertEquals(DarkColors.hairline, HighContrastDarkColors.track)
    }

    @Test
    fun withThePhonesContrastOffThePaletteIsTheThemesOwn() {
        assertSame(LightColors, taqwaColors(dark = false, highContrast = false))
        assertSame(DarkColors, taqwaColors(dark = true, highContrast = false))
    }

    @Test
    fun withItOnThePaletteIsTheHighContrastOne() {
        assertSame(HighContrastLightColors, taqwaColors(dark = false, highContrast = true))
        assertSame(HighContrastDarkColors, taqwaColors(dark = true, highContrast = true))
    }

    @Test
    fun everyHighContrastTextTokenReadsAtFourAndAHalfToOne() {
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            for (ground in listOf(p.background, p.surface)) {
                for (text in listOf(p.textPrimary, p.textSecondary, p.textTertiary, p.accent)) {
                    assertTrue(ratio(text, ground) >= 4.5, "$text on $ground is ${ratio(text, ground)}")
                }
            }
            // A selected chip's or segment's label is the page colour on the accent.
            assertTrue(ratio(p.background, p.accent) >= 4.5)
        }
    }

    @Test
    fun everyHighContrastEdgeAndRingReadsAtThreeToOne() {
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            for (ground in listOf(p.background, p.surface)) {
                assertTrue(ratio(p.hairline, ground) >= 3.0, "hairline ${ratio(p.hairline, ground)}")
                assertTrue(ratio(p.ring, ground) >= 3.0, "ring ${ratio(p.ring, ground)}")
            }
        }
    }

    @Test
    fun aPassedPrayerStillReadsUnderHighContrast() {
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            for (text in listOf(p.textPrimary, p.textSecondary)) {
                val drawn = text.copy(alpha = p.passedAlpha).compositeOver(p.background)
                assertTrue(ratio(drawn, p.background) >= 4.5, "passed $text is ${ratio(drawn, p.background)}")
            }
        }
    }
}
```
Run: `scripts/test.sh :shared:iosSimulatorArm64Test --tests 'world.taqwa.app.design.PaletteContrastTest'`
Expected: compilation fails (`taqwaColors`, `HighContrastLightColors`, `passedAlpha` do not exist).

- [ ] **Step 2: The palettes**

In `Palette.kt`, add to `TaqwaColors`, after `ring`:
```kotlin
    /**
     * The track a progress drawing fills over: the rings, the seek line, the progress bars, the
     * slider. The hairline at default settings, the very value; the high-contrast palettes darken
     * the hairline for edges and keep this at today's value, so the fill still reads against it
     * (accessibility round 2, spec §4). A control's own edge (the off switch, the radio ring) is
     * the hairline, not this.
     */
    val track: Color = hairline,
    /**
     * How much of a passed prayer's row is drawn. 44 % is the design; the high-contrast palettes,
     * chosen only under the phone's own contrast setting, raise it so a passed time still reads at
     * 4.5 : 1 (accessibility round 2, spec §4).
     */
    val passedAlpha: Float = 0.44f,
```
`LightColors` and `DarkColors` do not pass `track`, so it is their `hairline` (`TaqwaColors` is a `data class` whose `hairline`, `Palette.kt:10`, is declared before the new parameter, which is what lets the default read it). The high-contrast palettes below are `copy`s that change `hairline` and not `track`, and `copy` keeps every field it is not given, so they keep today's hairline as their track.
and after `DarkColors`:
```kotlin
/**
 * The light palette for a phone that asks for more contrast (iOS Increase Contrast, Android's
 * contrast level or high-contrast text). Shown only then (spec §4): the tokens that fail WCAG 2 on
 * the page or a card change, and nothing else does. The accent is the audit's accent-text, #936909,
 * 4.72 : 1 on the page, and it serves fills as well, so a selected chip's label rises from 3.26 to
 * 4.72 too.
 */
val HighContrastLightColors = LightColors.copy(
    hairline = Color(0xFF8E8D82),
    textSecondary = Color(0xFF5C5B50),
    textTertiary = Color(0xFF6F6E62),
    accent = Color(0xFF936909),
    ring = Color(0xFFA87808),
    passedAlpha = 0.85f,
)

/** The dark palette's high-contrast twin: the accent already reads at 10 : 1 and stays. */
val HighContrastDarkColors = DarkColors.copy(
    hairline = Color(0xFF6B746E),
    textSecondary = Color(0xFFA9B0AB),
    textTertiary = Color(0xFF8C948F),
    passedAlpha = 0.85f,
)

/**
 * The palette for the theme and the phone's contrast setting. With the setting off it is the very
 * object the app has always used, which is what keeps the default screens pixel-identical.
 */
fun taqwaColors(dark: Boolean, highContrast: Boolean): TaqwaColors = when {
    dark && highContrast -> HighContrastDarkColors
    dark -> DarkColors
    highContrast -> HighContrastLightColors
    else -> LightColors
}
```
Run the test from Step 1 → PASS.

- [ ] **Step 3: Reading the phone's setting**

Create `PhoneContrast.kt` (commonMain):
```kotlin
package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State

/**
 * Whether the phone itself asks for more contrast, kept current while the app runs (spec §4): iOS
 * Increase Contrast; on Android a contrast level above standard (Android 14+) or high-contrast
 * text (Android 16+). Older Android phones always answer false.
 */
@Composable
expect fun rememberPhoneHighContrast(): State<Boolean>
```
Create `PhoneContrast.ios.kt`, on the pattern of `nav/SystemBackHandler.ios.kt`'s `rememberVoiceOverRunning`:
```kotlin
package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityDarkerSystemColorsEnabled
import platform.UIKit.UIAccessibilityDarkerSystemColorsStatusDidChangeNotification

/** Settings › Accessibility › Display & Text Size › Increase Contrast, kept current by its notification. */
@Composable
actual fun rememberPhoneHighContrast(): State<Boolean> {
    val on = remember { mutableStateOf(UIAccessibilityDarkerSystemColorsEnabled()) }
    DisposableEffect(Unit) {
        val centre = NSNotificationCenter.defaultCenter
        val observer = centre.addObserverForName(
            name = UIAccessibilityDarkerSystemColorsStatusDidChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _: NSNotification? -> on.value = UIAccessibilityDarkerSystemColorsEnabled() }
        // Read again once the observer is in place: a toggle in between would otherwise be missed.
        on.value = UIAccessibilityDarkerSystemColorsEnabled()
        onDispose { centre.removeObserver(observer) }
    }
    return on
}
```
Create `PhoneContrast.android.kt`:
```kotlin
package world.taqwa.app.design

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Android's two contrast settings: the contrast level (`UiModeManager.getContrast`, API 34; above 0
 * is medium or high) and high-contrast text (`AccessibilityManager.isHighContrastTextEnabled`,
 * API 36). Both API levels were read from the SDK's own android.jar files.
 */
@Composable
actual fun rememberPhoneHighContrast(): State<Boolean> {
    val context = LocalContext.current
    val on = remember(context) { mutableStateOf(readHighContrast(context)) }
    DisposableEffect(context) {
        val undo = mutableListOf<() -> Unit>()
        if (Build.VERSION.SDK_INT >= 34) {
            val uiMode = context.getSystemService(UiModeManager::class.java)
            val listener = UiModeManager.ContrastChangeListener { on.value = readHighContrast(context) }
            uiMode.addContrastChangeListener(context.mainExecutor, listener)
            undo += { uiMode.removeContrastChangeListener(listener) }
        }
        if (Build.VERSION.SDK_INT >= 36) {
            val a11y = context.getSystemService(AccessibilityManager::class.java)
            val listener = AccessibilityManager.HighContrastTextStateChangeListener { on.value = readHighContrast(context) }
            a11y.addHighContrastTextStateChangeListener(context.mainExecutor, listener)
            undo += { a11y.removeHighContrastTextStateChangeListener(listener) }
        }
        on.value = readHighContrast(context)
        onDispose { undo.forEach { it() } }
    }
    return on
}

private fun readHighContrast(context: Context): Boolean {
    val level = Build.VERSION.SDK_INT >= 34 &&
        context.getSystemService(UiModeManager::class.java).contrast > 0f
    val text = Build.VERSION.SDK_INT >= 36 &&
        context.getSystemService(AccessibilityManager::class.java).isHighContrastTextEnabled
    return level || text
}
```
If lint flags `NewApi` despite the guards, move each call into a `@RequiresApi` object, as `FontWeightAdjustmentHelperApi31` does in Compose; do not raise `minSdk`.

- [ ] **Step 4: The theme and the passed rows**

In `TaqwaTheme.kt`, add `import androidx.compose.runtime.getValue` and replace line 31
```kotlin
    val colors = if (dark) DarkColors else LightColors
```
with
```kotlin
    // The phone's own contrast setting (spec §4); off, this is LightColors or DarkColors itself.
    val highContrast by rememberPhoneHighContrast()
    val colors = taqwaColors(dark, highContrast)
```
`LocalTaqwaDark provides dark` stays as it is. In `PrayerTimeline.kt:122` replace `0.44f` with `colors.passedAlpha` (`colors` is already `LocalTaqwaColors.current` at `:100`).

Then the eleven track reads in the Files list: `colors.hairline` → `colors.track` at each, and nothing else on those lines (in `RingArc.kt` the KDoc's "a 1 dp mark in the *track* colour" now names the token). `grep -n 'hairline' RingArc.kt PlayerBar.kt` afterwards shows only the bar's top hairline (`PlayerBar.kt:238`) and the incoming strip's (`:482`), which are edges.

- [ ] **Step 5: Build, test, commit**

Run: `scripts/test.sh && ./gradlew :androidApp:assembleDebug && scripts/ios-build.sh`
Expected: `BUILD SUCCESSFUL` ×2, `** BUILD SUCCEEDED **`.
```bash
git add shared/src/commonMain/kotlin/world/taqwa/app shared/src/androidMain/kotlin/world/taqwa/app/design shared/src/iosMain/kotlin/world/taqwa/app/design shared/src/commonTest/kotlin/world/taqwa/app/design/PaletteContrastTest.kt
git commit -m "design: the phone's own contrast setting chooses a high-contrast palette

Tertiary text read at 2.4 : 1, light-mode amber text at 3.3, passed prayers at 1.8 to 2.9, and an
off switch's track at 1.3 (audit vm-tertiary, vm-accent-text, vm-passed, vm-switch-off). With iOS
Increase Contrast, an Android contrast level above standard (14+) or high-contrast text (16+) on,
the theme now draws a palette whose text tokens make 4.5 : 1 and whose edges and rings make 3 : 1
on the page and on a card, and passed rows at 85 %. The hairline was also the track of every
progress drawing, and a darker one would have hidden the fill (the light ring at 1.17 : 1 on it),
so the tracks read a token of their own that keeps today's hairline under high contrast, where
the ring and the amber fill make 3.1 and 3.9 : 1 on it. With the setting off it is LightColors or
DarkColors itself, pinned colour by colour by the new test, the track equal to the hairline, so
nothing at default settings moves. Bold Text was already honoured on both platforms by Compose.
Until Task 9, the Qibla dial draws its light glow in high-contrast dark mode, because it compares
the palette with DarkColors; until Task 8, the download sheet's button, Dev 1's, keeps the
hairline as its track."
```

---

### Task 2: The tasbeeh is heard: the count, the next dhikr, the end of a round

Spec §1.

**Files:**
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/design/A11yPlatform.kt`, `shared/src/androidMain/kotlin/world/taqwa/app/design/A11yPlatform.android.kt`, `shared/src/iosMain/kotlin/world/taqwa/app/design/A11yPlatform.ios.kt`
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehSpeech.kt`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehScreen.kt` (extraction `:194-296`, surfaces `:328-336` and `:399-407`, `ScreenName` `:443-454`, `GlyphButton` `:512-525`, chips `:647-762`, landscape panes `:389-430`)
- Modify: 8 × `strings.xml` (6 keys)
- Create: `shared/src/commonTest/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehSpeechTest.kt`
- Modify: `shared/src/commonTest/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehViewModelTest.kt` (one test: the rollover as a screen reader hears it, on virtual time)
- Create: `shared/src/iosTest/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehSemanticsTest.kt`

**Interfaces:**
- Produces: `internal expect val focusedStateChangesAreSpoken: Boolean`; `internal sealed interface CountMoment` and `internal fun countMoment(count: Int, round: Int, ends: List<Int>): CountMoment`; `internal fun TasbeehContent(...)` (the screen without `KeepScreenOn`); `@Composable internal fun spokenDhikr(dhikr: Dhikr): String`; `@Composable internal fun tasbeehName(state: TasbeehUiState): String` (the surface's description: the dhikr, and the round from round 2); `@Composable internal fun tasbeehStateText(state: TasbeehUiState): String`.
- Consumes: `TasbeehEngine.partEnds`, `TasbeehUiState.count`/`currentPart`, `presetLabelRes`, `isLatinScriptUi()`, `uiLanguage().arabicScript`.

**Collides with:** nobody.

- [ ] **Step 1: The pure rule, test first**

Create `TasbeehSpeechTest.kt` (commonTest, package `world.taqwa.app.feature.tasbeeh`; imports `kotlin.test.Test`, `kotlin.test.assertEquals`):
```kotlin
class TasbeehSpeechTest {
    private val afterPrayer = listOf(33, 66, 100)
    private val single = listOf(100)

    @Test fun anOrdinaryCountIsJustTheCount() = assertEquals(CountMoment.Plain, countMoment(13, 1, single))
    @Test fun theThirtyThirdNamesTheSecondPart() = assertEquals(CountMoment.PartDone(1), countMoment(33, 1, afterPrayer))
    @Test fun theSixtySixthNamesTheThird() = assertEquals(CountMoment.PartDone(2), countMoment(66, 1, afterPrayer))
    @Test fun theHundredthEndsTheRound() {
        assertEquals(CountMoment.SetDone, countMoment(100, 1, afterPrayer))
        assertEquals(CountMoment.SetDone, countMoment(100, 3, single))
    }
    @Test fun aLaterRoundIsSaidOnlyAtItsStart() {
        assertEquals(CountMoment.NewRound, countMoment(0, 2, single))
        assertEquals(CountMoment.Plain, countMoment(1, 2, single))
        assertEquals(CountMoment.Plain, countMoment(0, 1, single))
    }
    @Test fun aSinglePartSetHasNoPartEnd() = assertEquals(CountMoment.Plain, countMoment(33, 1, single))
    @Test fun aPresetWithNoPartsIsPlain() = assertEquals(CountMoment.Plain, countMoment(0, 1, emptyList()))
}
```
Run: `scripts/test.sh :shared:iosSimulatorArm64Test --tests 'world.taqwa.app.feature.tasbeeh.TasbeehSpeechTest'` → FAIL (does not compile).

Create `TasbeehSpeech.kt`:
```kotlin
package world.taqwa.app.feature.tasbeeh

/**
 * What a count means for the sentence a screen reader hears (accessibility round 2, spec §1). [ends]
 * is `TasbeehEngine.partEnds(preset)`: the cumulative count each part ends on, the last being the
 * total. The round is named only at a later round's zero, so every other count stays three words.
 */
internal sealed interface CountMoment {
    data object Plain : CountMoment
    /** A part has just ended; [nextPart] is the one the next count belongs to. */
    data class PartDone(val nextPart: Int) : CountMoment
    data object SetDone : CountMoment
    data object NewRound : CountMoment
}

internal fun countMoment(count: Int, round: Int, ends: List<Int>): CountMoment {
    val total = ends.lastOrNull() ?: 0
    val partEnd = ends.dropLast(1).indexOf(count)
    return when {
        total > 0 && count >= total -> CountMoment.SetDone
        count > 0 && partEnd >= 0 -> CountMoment.PartDone(partEnd + 1)
        // Count 0 of a later round only ever follows a completed round with nothing counted since
        // (the hold's rollover, or a stored one), so its sentence opens with the completion: the
        // rollover lands a second after "100 of 100. Round complete" and cuts it (spec §1).
        count == 0 && round > 1 -> CountMoment.NewRound
        else -> CountMoment.Plain
    }
}
```
Run → PASS.

Then the rollover as it is heard, in `TasbeehViewModelTest` (its fakes and its `viewModel(…)` helper; imports `CountMoment`, `countMoment`, `TasbeehEngine`):
```kotlin
    /**
     * The rollover as a screen reader hears it (accessibility round 2, spec §1): the hundredth tap
     * is the set's end; the hold's own rollover a second later is a new round, whose sentence
     * repeats the completion, so the first sentence being cut loses nothing; and a tap inside the
     * hold is a plain count, with no rollover landing after it.
     */
    @Test
    fun theRolloverIsHeardAsANewRoundAndATapThroughItAsACount() = runTest {
        val vm = viewModel(TasbeehStore(dataStore()))
        runCurrent()
        fun moment() = vm.state.value.let { countMoment(it.count, it.state.round, TasbeehEngine.partEnds(it.preset)) }

        repeat(100) { vm.tap() }
        assertEquals(CountMoment.SetDone, moment())
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS + 1)
        runCurrent()
        assertEquals(CountMoment.NewRound, moment())

        repeat(100) { vm.tap() }
        assertEquals(CountMoment.SetDone, moment())
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS / 2)
        vm.tap()
        assertEquals(CountMoment.Plain, moment())
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS * 2)
        runCurrent()
        assertEquals(CountMoment.Plain, moment(), "no rollover lands on a tap through the hold")
    }
```
Run `scripts/test.sh :shared:iosSimulatorArm64Test --tests 'world.taqwa.app.feature.tasbeeh.TasbeehViewModelTest'` → PASS (the view model is not changed; this pins the sequence the sentences rely on).

- [ ] **Step 2: Strings**

Add to `values/strings.xml` after `tasbeeh_custom_delete`, each with a `<!-- Spoken only: … -->` comment naming its placeholders: `tasbeeh_a11y_count`, `tasbeeh_a11y_next`, `tasbeeh_a11y_set_complete`, `tasbeeh_a11y_round`, `tasbeeh_a11y_count_action`, `tasbeeh_a11y_name_round`, with the values of spec "Strings", and the same keys in the other six folders (then `sync-indonesian.py`). `tasbeeh_a11y_round` opens with the completion ("Round complete. %1$s, round %2$s"); its comment says why (the rollover cuts the set's-end sentence). `tasbeeh_a11y_name_round` ("%1$s, round %2$s") is the counting surface's name from round 2, the dhikr then the round; its comment says the visible "ROUND 3" is otherwise cleared away. Run `scripts/check-strings.sh` → `i18n: clean`.

- [ ] **Step 3: The platform flag**

`A11yPlatform.kt` (commonMain):
```kotlin
package world.taqwa.app.design

/**
 * Whether a screen reader speaks a focused node's new state without being told (spec §1). Android:
 * yes — Compose sends CONTENT_CHANGE_TYPE_STATE_DESCRIPTION for the node
 * (AndroidComposeViewAccessibilityDelegateCompat.android.kt:2551-2565, ui-android 1.12.1) and
 * TalkBack speaks a focused node's state change. iOS: no — CMP 1.12.1 posts no notification for a
 * focused element whose value changes (Accessibility.ios.kt:1735-1741); only a live region is
 * announced (:1570-1603). Where this is false, a screen that must be heard after each activation
 * adds a live-region node of its own.
 */
internal expect val focusedStateChangesAreSpoken: Boolean
```
`A11yPlatform.android.kt`: `internal actual val focusedStateChangesAreSpoken: Boolean = true` (with a one-line KDoc pointing at the common one). `A11yPlatform.ios.kt`: `= false`.

- [ ] **Step 4: Write the failing UI test**

Create `shared/src/iosTest/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehSemanticsTest.kt`. It composes `TasbeehContent` (Step 5) inside `CompositionLocalProvider(LocalPlatformFormat provides format)` with `format = createPlatformFormat()`, in `Box(Modifier.size(400.dp, 800.dp))` (upright) unless a test says otherwise. Use a custom preset so the spoken name is the typed phrase in every interface language: `TasbeehPreset("custom-1", listOf(DhikrPart(Dhikr("custom-1", "My phrase"), 33)), custom = true)`, in `TasbeehUiState(preset = it, state = TasbeehState("custom-1", 12, 1), custom = listOf(it))`. Cases (each name without commas):

1. `theCountingSurfaceIsOneNodeWithTheDhikrItsCountAndACountAction` — `onNode(hasContentDescription("My phrase") and hasClickAction())` exists once; its `StateDescription` equals `getString(Res.string.tasbeeh_a11y_count, format.localizedDigits(12), format.localizedDigits(33))`; its `OnClick` label equals `getString(Res.string.tasbeeh_a11y_count_action)`; `performSemanticsAction(SemanticsActions.OnClick)` calls `onTap` once; `onAllNodesWithText(getString(Res.string.tasbeeh_hint), useUnmergedTree = true).assertCountEquals(0)` (the hint is inside the cleared node).
2. `aPartsEndNamesTheDhikrThatComesNext` — the built-in `after_prayer` preset at count 33: capture `val next = spokenDhikr(TasbeehPresets.byId("after_prayer", emptyList())!!.parts[1].dhikr)` inside `setContent`; the surface's state equals `getString(Res.string.tasbeeh_a11y_next, <count 33 of 100>, next)`.
3. `theLastCountEndsTheRound` — count 33 of the 33 custom preset: state equals `getString(Res.string.tasbeeh_a11y_set_complete, <count 33 of 33>)`.
4. `aChipSaysWhetherItIsTheOneBeingCounted` — the custom chip's node (`hasText("My phrase")` among nodes with `Role` defined) has `Selected = true` and `Role.RadioButton`; a built-in chip has `Selected = false`. Each chip node, in the unmerged tree, has no children (`onChildren().assertCountEquals(0)`), and `onAllNodesWithText("My phrase", useUnmergedTree = true).assertCountEquals(1)`: the chip's own node carries the words, and the label `Text` that used to be its child is gone (the dhikr block that shows the phrase too is inside the cleared counting surface). Android names the role only on a node with no semantics children (Global Constraints).
5. `aCustomChipOffersEditDhikr` — the custom chip's `CustomActions` contain one labelled `getString(Res.string.tasbeeh_custom_edit_title)`; invoking its action shows a node with that text (the sheet's title).
6. `thePlusIsAButton` — `onNodeWithContentDescription(getString(Res.string.tasbeeh_add_custom))` has `Role.Button`.
7. `theScreensNameIsAHeading` — `onNodeWithText(getString(Res.string.tasbeeh_title))` has `Heading`.
8. `onIosALiveNodeSaysTheCount` — exactly one node has `LiveRegion = LiveRegionMode.Polite`; its content description equals the surface's state; after the test updates the state to count 13 (a `mutableStateOf` the test owns) it equals the count-13 sentence, and it is the same node (`fetchSemanticsNode().id` unchanged): the announcer is kept, never recomposed into a new node.
9. `sidewaysTheTwoPanesAreTraversalGroups` — in `Box(Modifier.size(800.dp, 400.dp))`, `onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true))` counts at least 2.
10. `aLaterRoundsZeroSaysTheLastRoundEnded` — the custom preset at `TasbeehState("custom-1", 0, 2)`: the surface's state equals `getString(Res.string.tasbeeh_a11y_round, <0 of 33>, format.localizedDigits(2))`, the template that opens with the completion; switching the test's state from count 33 of round 1 to count 0 of round 2 (the rollover) changes the state, and the description to `getString(Res.string.tasbeeh_a11y_name_round, "My phrase", format.localizedDigits(2))`, on the same node.
11. `theRoundIsInTheNameFromRoundTwo` — the custom preset at `TasbeehState("custom-1", 12, 3)`: the surface (the node with a click action and a `StateDescription`) has content description `getString(Res.string.tasbeeh_a11y_name_round, "My phrase", format.localizedDigits(3))` and state `getString(Res.string.tasbeeh_a11y_count, format.localizedDigits(12), format.localizedDigits(33))`, the count still three words; at round 1 (case 1) the description is "My phrase" alone. The round shown at every count ("ROUND 3") is inside the cleared node, so without this a screen-reader user at 12 of round 3 could not learn the round.

Run: `scripts/test.sh :shared:iosSimulatorArm64Test --tests 'world.taqwa.app.feature.tasbeeh.TasbeehSemanticsTest'` → FAIL (no `TasbeehContent`).

- [ ] **Step 5: The extraction**

In `TasbeehScreen.kt`, rename the body of `TasbeehScreen` (everything after `KeepScreenOn()`, i.e. `:213-295`) into
```kotlin
/** The screen without [KeepScreenOn], which cannot be composed under the iOS UI tests. */
@Composable
internal fun TasbeehContent(
    state: TasbeehUiState,
    onBack: () -> Unit,
    onTap: () -> Unit,
    onSelect: (String) -> Unit,
    onReset: () -> Unit,
    onAddCustom: (String, Int) -> Unit,
    onUpdateCustom: (String, String, Int) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onLeave: () -> Unit,
) { /* the moved lines, unchanged */ }
```
and leave `TasbeehScreen` as `KeepScreenOn()` (with its comment) followed by a call to `TasbeehContent` with the same arguments. Move nothing else.

- [ ] **Step 6: The surface, the announcer, the chips, the plus, the name**

In `TasbeehScreen.kt`:
- Add the composables (beside `dhikrLabel`):
```kotlin
/**
 * A dhikr as a screen reader says it (spec §1): the transliteration under a Latin-script UI, the
 * Arabic under an Arabic-script one, the chip's own words under Bengali, a phrase of the reader's
 * own as typed. Dhikr is readable by the owner's rule; the meaning is left out to keep it short.
 */
@Composable
internal fun spokenDhikr(dhikr: Dhikr): String = when {
    isLatinScriptUi() -> dhikr.transliteration ?: presetLabelRes(dhikr.id)?.let { stringResource(it) } ?: dhikr.arabic
    uiLanguage().arabicScript -> dhikr.arabic
    else -> presetLabelRes(dhikr.id)?.let { stringResource(it) } ?: dhikr.arabic
}

/**
 * The counting surface's name (spec §1): the dhikr being counted, and from round 2 the round, which
 * the ring shows at every count ("ROUND 3") and the cleared surface would otherwise hide. Spoken on
 * focus only, so the counts stay three words. Round 1 is the start and is not said.
 */
@Composable
internal fun tasbeehName(state: TasbeehUiState): String {
    val name = spokenDhikr(state.preset.parts[state.currentPart].dhikr)
    val round = state.state.round
    return if (round > 1) {
        stringResource(Res.string.tasbeeh_a11y_name_round, name, LocalPlatformFormat.current.localizedDigits(round))
    } else {
        name
    }
}

/** The counting surface's state (spec §1), from [countMoment]. */
@Composable
internal fun tasbeehStateText(state: TasbeehUiState): String {
    val format = LocalPlatformFormat.current
    val count = stringResource(
        Res.string.tasbeeh_a11y_count,
        format.localizedDigits(state.count),
        format.localizedDigits(state.preset.total),
    )
    return when (val moment = countMoment(state.count, state.state.round, TasbeehEngine.partEnds(state.preset))) {
        CountMoment.Plain -> count
        is CountMoment.PartDone -> stringResource(Res.string.tasbeeh_a11y_next, count, spokenDhikr(state.preset.parts[moment.nextPart].dhikr))
        CountMoment.SetDone -> stringResource(Res.string.tasbeeh_a11y_set_complete, count)
        CountMoment.NewRound -> stringResource(Res.string.tasbeeh_a11y_round, count, format.localizedDigits(state.state.round))
    }
}
```
- In `TasbeehContent`, resolve once: `val countName = tasbeehName(state)`, `val countState = tasbeehStateText(state)`, `val countAction = stringResource(Res.string.tasbeeh_a11y_count_action)`, and pass all three to `PortraitBody` and `LandscapeBody` (new parameters). In both bodies, the counting `Box`'s `.clickable(interactionSource = …, indication = null, onClick = onCount)` gains `onClickLabel = countAction`, and after it append:
```kotlin
                    // One node for a screen reader (spec §1): the dhikr and the count as its state. The
                    // action and its label "Count" are the clickable's own (onClickLabel above), so a
                    // double-tap runs exactly what a tap runs. No onClick here: the clickable is nearer
                    // the head of the chain, so its semantics are applied last and would overwrite it.
                    .clearAndSetSemantics {
                        contentDescription = countName
                        stateDescription = countState
                    },
```
- In `TasbeehContent`'s root `Box`, after `BoxWithConstraints { … }`:
```kotlin
        // iOS only: VoiceOver is told nothing when a focused element's value changes, so the count is
        // announced by a live region of its own (spec §1). 1 dp, drawn nothing, last in traversal.
        if (!focusedStateChangesAreSpoken) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(1.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = countState
                },
            )
        }
```
- `LandscapeBody`: add `.semantics { isTraversalGroup = true }` to the counting `Column(Modifier.weight(1f).fillMaxHeight())` and to the chip `Column(Modifier.width(ChipColumnWidth).fillMaxHeight())`.
- `ScreenName`: append `.semantics { heading() }` to its modifier (after the padding).
- `GlyphButton`: `.clickable(onClick = onClick)` → `.clickable(role = Role.Button, onClick = onClick)`.
- `ChipRow` / `ChipColumn`: add `.selectableGroup()` to the `LazyRow` and `LazyColumn` modifiers.
- `PresetChip`: resolve `val editLabel = stringResource(Res.string.tasbeeh_custom_edit_title)` and `val label = presetLabel(preset)` (pass `label` to the `Text` too, so it is resolved once); add `role = Role.RadioButton` to `combinedClickable`, and after it:
```kotlin
            // The chip as one childless node (spec §1, §5): Android names a role only on a node
            // with no semantics children (…DelegateCompat.android.kt:631), and the label is a Text
            // child, so it is cleared and the words set here. The chosen preset, and the long press
            // as a named action: VoiceOver offers custom actions but not a long press. Choosing the
            // chosen chip again is a no-op (TasbeehViewModel.select), so the click a selected radio
            // button loses on Android costs nothing. The combinedClickable's role, click and long
            // click are applied after this, as the chain is built tail to head, and survive it.
            .clearAndSetSemantics {
                text = AnnotatedString(label)
                this.selected = selected
                if (preset.custom) customActions = listOf(CustomAccessibilityAction(editLabel) { onLongPress(preset); true })
            }
```
Run the UI test → PASS. Run `scripts/test.sh` → `BUILD SUCCESSFUL` (TasbeehViewModelTest's existing tests unchanged, its one new test from Step 1 green).

- [ ] **Step 7: Commit**

Run `scripts/check-strings.sh && scripts/test.sh && ./gradlew :androidApp:assembleDebug && scripts/ios-build.sh`.
```bash
git add shared/src
git commit -m "tasbeeh: the count, the next dhikr and the end of a round are spoken

The counting surface was one node holding every text on the screen and said nothing after a count
(audit sr-tasbeeh). It is now one node: the dhikr's name (with the round from round 2, which the
ring shows at every count), the count as its state (\"13 of 100\"; \"33 of 100. Next,
Alhamdulillah\"; \"100 of 100. Round complete\"), and a double-tap that counts as a tap does,
labelled through the clickable's own onClickLabel. The rollover a second after the hundredth count
would cut that sentence off, so a later round's zero says \"Round complete. 0 of 100, round 2\"
itself. TalkBack speaks a focused node's new state; VoiceOver is told nothing when one changes, so
on iOS a 1 dp live region, composed once, carries the count. The chips are radio buttons that say
which is chosen, each one childless node so that Android names the role, and a custom one offers
Edit dhikr, which VoiceOver could not reach by long press (sr-tasbeeh-chips); the plus is a
button, the name a heading, and the sideways panes are read one at a time. Nothing drawn changes;
the body moved into TasbeehContent so it can be tested without KeepScreenOn."
```

---

### Task 3: The player bar says what is playing, and its line moves by the minute

Spec §3 (semantics).

**Files:**
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/feature/recitation/SeekSpeech.kt`
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/i18n/SpokenDuration.kt`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/recitation/SurahTimeline.kt` (a pure `minuteStep`, beside `snapToAyah` `:72-88`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/recitation/RecitationPlayer.kt` (expect `seekToMinute`, beside `seekToSurahTime` `:146-152`), `shared/src/androidMain/kotlin/world/taqwa/app/recitation/RecitationPlayer.android.kt` (actual, beside `:290-294`), `shared/src/iosMain/kotlin/world/taqwa/app/recitation/RecitationPlayer.ios.kt` (actual, beside `:878-883`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/recitation/RecitationPorts.kt` (`PlayerPort.seekToMinute` `:61`, `asPort` `:153`) and `RecitationController.kt` (`seekToMinute`, beside `seekToFraction` `:953-957`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/recitation/PlayerBar.kt` (`:199-212` resolve, `:214` the Column, `:268-293` seek, `:342-353` place, `:374-378` moved up, `:534-604` roles, a new `onSeekMinute` parameter)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/App.kt:358` (one argument: `onSeekMinute = recitation::seekToMinute`, after `onSeek`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/prayer/PrayerScreen.kt:551-561` (use `spokenDuration`)
- Modify: 8 × `strings.xml` (`recitation_a11y_position`, `recitation_a11y_position_state`)
- Create: `shared/src/commonTest/kotlin/world/taqwa/app/feature/recitation/SeekSpeechTest.kt`
- Modify: `shared/src/commonTest/kotlin/world/taqwa/app/recitation/SurahTimelineTest.kt` (the pure landing) and `shared/src/commonTest/kotlin/world/taqwa/app/feature/recitation/RecitationControllerTest.kt` (`FakePlayer` snaps; the swipe through the controller)
- Create: `shared/src/iosTest/kotlin/world/taqwa/app/feature/recitation/PlayerBarSemanticsTest.kt`

**Interfaces:**
- Produces: `internal data class SeekMinutes(val elapsed: Int, val total: Int) { val steps: Int }`; `internal data class SeekStep(val minute: Int, val forward: Boolean)`; `internal object SeekSpeech { fun minutes(positionMs: Long, durationMs: Long): SeekMinutes; fun step(target: Float, at: SeekMinutes): SeekStep? }`; `SurahTimeline` gains the member `fun minuteStep(positionMs: Long, minute: Int, forward: Boolean, isGap: (Int) -> Boolean): Int?`; `fun seekToMinute(minute: Int, forward: Boolean)` on `RecitationPlayer` (expect/actual), `PlayerPort` and `RecitationController`; `PlayerBar(…, onSeekMinute: (minute: Int, forward: Boolean) -> Unit = { _, _ -> })`; `@Composable internal fun spokenDuration(totalMinutes: Int): String`.
- Consumes: round 1's `a11y_hours`, `a11y_minutes`, `duration_hours_minutes`, `quran_ayah_n`, `recitation_a11y_go_to_playing`; the players' own `queue` and `timeline` (`RecitationPlayer.android.kt:68`, `:76`; `RecitationPlayer.ios.kt:145`).

**Collides with:** Dev 1, by one line: `App.kt:358`'s `PlayerBar(…)` call gains `onSeekMinute = recitation::seekToMinute` after `onSeek = recitation::seekToFraction`. It is in none of Dev 1's parts of `App.kt` (`openPlaying`, the lifecycle, `ReturnsToFront`, `LaunchRequests`), and `onOpenPlaying`'s wiring is untouched; the Lead announces the line to Dev 1 before this commit and rebases on main first if Dev 1's `App.kt` work has landed. Every other file here is in no session's list. Why the swipe cannot use `onSeek`: the tap's seek lands on the start of the ayah that holds the target (`RecitationPlayer.kt:146-152`, `SurahTimeline.snapToAyah`), so the next minute snaps back into the current one (spec §3).

- [ ] **Step 1: The seek rule, test first**

`SeekSpeechTest.kt` (commonTest, package `world.taqwa.app.feature.recitation`; imports `kotlin.test.*`):
```kotlin
class SeekSpeechTest {
    private val minute = 60_000L

    @Test fun elapsedTruncatesAndTheTotalRoundsUp() =
        assertEquals(SeekMinutes(12, 126), SeekSpeech.minutes(12 * minute + 59_000, 125 * minute + 30_000))

    @Test fun aSurahUnderAMinuteIsOneMinuteLongWithNoSteps() {
        val at = SeekSpeech.minutes(20_000, 40_000)
        assertEquals(SeekMinutes(0, 1), at)
        assertEquals(0, at.steps)
    }

    @Test fun oneAndroidSwipeIsOneMinute() {
        // The delegate steps by range / (steps + 1) (ui-android 1.12.1, :1518-1522): 126 / 126.
        val at = SeekMinutes(12, 126)
        assertEquals(SeekStep(13, forward = true), SeekSpeech.step(at.elapsed + at.total.toFloat() / (at.steps + 1), at))
        assertEquals(SeekStep(11, forward = false), SeekSpeech.step(at.elapsed - at.total.toFloat() / (at.steps + 1), at))
    }

    @Test fun oneIosSwipeIsOneMinuteThoughItIsLonger() {
        // CMP 1.12.1 on iOS steps by range / steps (Accessibility.ios.kt:286-292): 126 / 125 = 1.008, so
        // a swipe down from 12 asks for 10.992, which a truncation would read as minute 10.
        val at = SeekMinutes(12, 126)
        assertEquals(SeekStep(13, forward = true), SeekSpeech.step(at.elapsed + at.total.toFloat() / at.steps, at))
        assertEquals(SeekStep(11, forward = false), SeekSpeech.step(at.elapsed - at.total.toFloat() / at.steps, at))
        // A three-minute surah: 3 / 2 = 1.5, which a rounding would read as two minutes.
        val short = SeekMinutes(0, 3)
        assertEquals(SeekStep(1, forward = true), SeekSpeech.step(short.elapsed + short.total.toFloat() / short.steps, short))
    }

    @Test fun anInfiniteTargetIsOneMinuteInItsDirection() {
        // At steps = 0 CMP's iOS increment divides by zero: the swipe arrives as ±∞.
        assertEquals(SeekStep(13, forward = true), SeekSpeech.step(Float.POSITIVE_INFINITY, SeekMinutes(12, 126)))
        assertEquals(SeekStep(11, forward = false), SeekSpeech.step(Float.NEGATIVE_INFINITY, SeekMinutes(12, 126)))
    }

    @Test fun aTargetFarAwayIsThatMinute() =
        assertEquals(SeekStep(50, forward = true), SeekSpeech.step(50f, SeekMinutes(12, 126)))

    @Test fun noStepLeavesTheSurah() {
        assertNull(SeekSpeech.step(Float.POSITIVE_INFINITY, SeekMinutes(0, 1)))
        assertNull(SeekSpeech.step(126f, SeekMinutes(125, 126)))
        assertNull(SeekSpeech.step(-1f, SeekMinutes(0, 126)))
        // iOS's 2 / 1 on a two-minute surah: held to its last minute.
        assertEquals(SeekStep(1, forward = true), SeekSpeech.step(2f, SeekMinutes(0, 2)))
    }

    @Test fun notANumberOrTheSameMinuteIsNoStep() {
        assertNull(SeekSpeech.step(Float.NaN, SeekMinutes(1, 2)))
        assertNull(SeekSpeech.step(12f, SeekMinutes(12, 126)))
    }
}
```
Run → FAIL. Create `SeekSpeech.kt`:
```kotlin
package world.taqwa.app.feature.recitation

import kotlin.math.abs
import kotlin.math.floor

/**
 * The seek line as a screen reader hears and moves it (accessibility round 2, spec §3): in whole
 * minutes, so its state changes once a minute rather than with every tick of the recitation, and
 * one swipe is one minute on both bridges.
 */
internal data class SeekMinutes(val elapsed: Int, val total: Int) {
    /** Android steps by range / (steps + 1), exactly a minute; iOS by range / steps, a little more. */
    val steps: Int get() = (total - 1).coerceAtLeast(0)
}

/** A swipe on the seek line: the minute of the surah it asks for, and which way it went. */
internal data class SeekStep(val minute: Int, val forward: Boolean)

internal object SeekSpeech {
    private const val MINUTE_MS = 60_000L

    fun minutes(positionMs: Long, durationMs: Long): SeekMinutes {
        val total = ((durationMs + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(1L).toInt()
        val elapsed = (positionMs.coerceAtLeast(0L) / MINUTE_MS).toInt().coerceAtMost(total)
        return SeekMinutes(elapsed, total)
    }

    /**
     * The minute a bridge's target asks for, or null for no step. Every swipe is read as a whole
     * number of minutes, at least one, in its direction: Android's is exactly one, iOS's a little
     * more (126 / 125) or, on a short surah, half as much again (3 / 2), and a non-finite target is
     * CMP's iOS increment at steps = 0, a division by zero (Accessibility.ios.kt:286-292). The minute
     * is held inside the surah, and a step the hold brings back to the current minute is no step, so
     * none jumps to the end. Where the voice lands in that minute is the player's
     * ([world.taqwa.app.recitation.SurahTimeline.minuteStep]), not this.
     */
    fun step(target: Float, at: SeekMinutes): SeekStep? {
        if (target.isNaN()) return null
        val delta = target - at.elapsed
        if (delta == 0f) return null
        val forward = delta > 0f
        val distance = if (delta.isInfinite()) 1 else maxOf(1, floor(abs(delta)).toInt())
        val minute = (at.elapsed + if (forward) distance else -distance).coerceIn(0, at.steps)
        return if (minute == at.elapsed) null else SeekStep(minute, forward)
    }
}
```
(`at.steps` is `total − 1`, the surah's last minute.) Run → PASS.

- [ ] **Step 1b: Where a swipe lands, through a player that snaps**

The step says which minute; the player says where in it the voice lands. It cannot be the tap's seek: `seekToSurahTime` lands on the start of the ayah that *holds* the target (`RecitationPlayer.kt:146-152`, `SurahTimeline.snapToAyah`, `SurahTimeline.kt:72-88`), so the next minute's first moment snaps back to an ayah that began in this one (spec §3).

In `SurahTimelineTest` (its style: backtick names, no commas), on a clock of 41 s ayahs with a second's gap between them, so an ayah starts every 42 s and they straddle every minute's edge (`private fun spaced(ayahs: Int) = SurahTimeline(List(ayahs * 2 - 1) { if (it % 2 == 0) 41_000L else 1_000L })`, `private val gap: (Int) -> Boolean = { it % 2 == 1 }`):
```kotlin
    @Test
    fun `a step forward lands on the first ayah that starts in the minute asked for`() {
        val clock = spaced(100)
        // From 12:05 to minute 13: the ayah at 13:18 (19 × 42 s), item 38. snapToAyah(13:00) would
        // have landed on the one that began at 12:36.
        assertEquals(38, clock.minuteStep(725_000, 13, forward = true, isGap = gap))
        assertEquals(36, clock.snapToAyah(780_000, gap))
    }

    @Test
    fun `a step back lands on the first ayah that starts inside the minute asked for`() =
        // From 12:05 to minute 11: the ayah at 11:12 (16 × 42 s), item 32.
        assertEquals(32, spaced(100).minuteStep(725_000, 11, forward = false, isGap = gap))

    @Test
    fun `an ayah longer than a minute is stepped over whole`() {
        // 0:00 a 30 s ayah, 0:30 a gap, 0:31 a 150 s ayah, 3:01 a gap, 3:02 a 30 s ayah.
        val clock = SurahTimeline(listOf(30_000L, 1_000L, 150_000L, 1_000L, 30_000L))
        val gaps: (Int) -> Boolean = { it % 2 == 1 }
        assertEquals(4, clock.minuteStep(40_000, 1, forward = true, isGap = gaps))
        // Back from 3:10 to minute 2, which the long ayah holds whole: the last ayah that starts before it.
        assertEquals(2, clock.minuteStep(190_000, 2, forward = false, isGap = gaps))
    }

    @Test
    fun `a step never lands on a gap even one that starts on the minute`() {
        val clock = SurahTimeline(listOf(60_000L, 3_000L, 40_000L))
        assertEquals(2, clock.minuteStep(10_000, 1, forward = true, isGap = { it == 1 }))
    }

    @Test
    fun `at the last ayah a step forward is nothing`() =
        assertNull(spaced(3).minuteStep(100_000, 2, forward = true, isGap = gap))
```
Run → FAIL. Add to `SurahTimeline`, after `snapToAyah`:
```kotlin
    /**
     * Where a screen reader's swipe on the bar's seek line lands (accessibility round 2, spec §3):
     * the start of an ayah, never a gap or a translation ([isGap]), and never where the voice already
     * is. Forward, the first ayah that starts at or after minute [minute]'s first moment, and after
     * [positionMs]; back, the first ayah that starts inside that minute, or, when one ayah holds the
     * whole minute, the last ayah that starts before it. Null when there is none that way.
     *
     * Not [snapToAyah], which lands on the ayah that *holds* a moment: asked for the next minute, it
     * lands on the ayah that began in this one, and the spoken minute never moves.
     */
    fun minuteStep(positionMs: Long, minute: Int, forward: Boolean, isGap: (Int) -> Boolean): Int? {
        val from = minute * MINUTE_MS
        val ayahs = itemsMs.indices.filter { !isGap(it) }
        return if (forward) {
            ayahs.firstOrNull { starts[it] >= maxOf(from, positionMs + 1) }
        } else {
            ayahs.firstOrNull { starts[it] >= from && starts[it] < minOf(from + MINUTE_MS, positionMs) }
                ?: ayahs.lastOrNull { starts[it] < minOf(from, positionMs) }
        }
    }
```
with `private const val MINUTE_MS = 60_000L` in the companion. Run → PASS.

Then the seek on each player, the port and the controller, each beside `seekToSurahTime`:
- `RecitationPlayer.kt` (expect), after `seekToSurahTime`:
```kotlin
    /**
     * A screen reader's swipe on the bar's seek line (accessibility round 2, spec §3): to the start of
     * the ayah [SurahTimeline.minuteStep] picks for [minute], so the spoken minute moves by one. Not
     * [seekToSurahTime], whose snap to the ayah holding a moment keeps the next minute in this one.
     * Ignored until the player has a timeline, and when there is no ayah that way.
     */
    fun seekToMinute(minute: Int, forward: Boolean)
```
- `RecitationPlayer.ios.kt`, after `seekToSurahTime` (`:878-883`), the same shape as it:
```kotlin
    actual fun seekToMinute(minute: Int, forward: Boolean) {
        val built = queue ?: return
        val clock = timeline ?: return
        go(clock.minuteStep(surahPositionMs, minute, forward) { !built.isAyah(it) } ?: return)
    }
```
- `RecitationPlayer.android.kt`, after `seekToSurahTime` (`:290-294`), moving to the item as `next()` does (`:296-300`), on the app side's own clock, held to the queue as `:417` holds it:
```kotlin
    actual fun seekToMinute(minute: Int, forward: Boolean) {
        val bound = live ?: return
        val built = queue ?: return
        val clock = timeline?.takeIf { it.size == built.size } ?: return
        val index = clock.minuteStep(_state.value.surahPositionMs, minute, forward) { !built.isAyah(it) } ?: return
        bound.seekTo(index, 0L)
    }
```
- `RecitationPorts.kt`: `PlayerPort` gains `fun seekToMinute(minute: Int, forward: Boolean)` after `seekToSurahTime`; `asPort` gains `override fun seekToMinute(minute: Int, forward: Boolean) = this@asPort.seekToMinute(minute, forward)`.
- `RecitationController.kt`, after `seekToFraction`:
```kotlin
    /**
     * A screen reader's swipe on the bar's seek line (accessibility round 2, spec §3): [minute] is
     * what [SeekSpeech.step] read the swipe as. The tap is [seekToFraction], which snaps to the ayah
     * holding its moment and so cannot move the spoken minute; with no clock yet, nothing happens.
     */
    fun seekToMinute(minute: Int, forward: Boolean) {
        if (player.state.value.surahDurationMs <= 0L) return
        player.seekToMinute(minute, forward)
    }
```

The proof through the controller, in `RecitationControllerTest`. `FakePlayer` learns to snap as the platforms do, without changing what the existing tests see (with no `clock` it records and moves nothing, as now):
```kotlin
        /** Set, both seeks land on an ayah's start on this clock, as the players' do (spec §3). */
        var clock: SurahTimeline? = null
        var gaps: (Int) -> Boolean = { false }
        val minuteSeeks = mutableListOf<Pair<Int, Boolean>>()
        override fun seekToSurahTime(positionMs: Long) {
            surahSeeks += positionMs
            clock?.let { land(it.startOf(it.snapToAyah(positionMs, gaps))) }
        }
        override fun seekToMinute(minute: Int, forward: Boolean) {
            minuteSeeks += minute to forward
            val c = clock ?: return
            c.minuteStep(_state.value.surahPositionMs, minute, forward, gaps)?.let { land(c.startOf(it)) }
        }
        private fun land(ms: Long) { _state.value = _state.value.copy(surahPositionMs = ms) }
```
and two tests:
```kotlin
    @Test
    fun `a screen reader's swipe on the line moves the spoken minute by one each way`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        // Ayahs of 41 s a second apart: one starts every 42 s, across every minute's edge.
        val clock = SurahTimeline(List(199) { if (it % 2 == 0) 41_000L else 1_000L })
        harness.player.clock = clock
        harness.player.gaps = { it % 2 == 1 }
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 18, surahPositionMs = 725_000L, surahDurationMs = clock.totalMs))
        fun spoken() = SeekSpeech.minutes(harness.player.state.value.surahPositionMs, clock.totalMs)
        // Android's swipe, range / (steps + 1), then iOS's, range / steps.
        val sizes = listOf<(SeekMinutes) -> Float>({ it.total.toFloat() / (it.steps + 1) }, { it.total.toFloat() / it.steps })
        for (size in sizes) {
            repeat(10) {
                val at = spoken()
                SeekSpeech.step(at.elapsed + size(at), at)!!.let { controller.seekToMinute(it.minute, it.forward) }
                assertEquals(at.elapsed + 1, spoken().elapsed)
            }
            repeat(10) {
                val at = spoken()
                SeekSpeech.step(at.elapsed - size(at), at)!!.let { controller.seekToMinute(it.minute, it.forward) }
                assertEquals(at.elapsed - 1, spoken().elapsed)
            }
        }
        assertTrue(harness.player.surahSeeks.isEmpty(), "a swipe never goes through the tap's seek")
    }

    @Test
    fun `the tap's seek given the next minute stays in this one`() = runTest(UnconfinedTestDispatcher()) {
        // Why the swipe has a seek of its own: from 12:05, the tap's route to 13:00 lands on the
        // ayah that began at 12:36, so the spoken minute would stay 12 and every swipe would restart it.
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        val clock = SurahTimeline(List(199) { if (it % 2 == 0) 41_000L else 1_000L })
        harness.player.clock = clock
        harness.player.gaps = { it % 2 == 1 }
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 18, surahPositionMs = 725_000L, surahDurationMs = clock.totalMs))

        controller.seekToFraction(13 * 60_000f / clock.totalMs)

        assertEquals(756_000L, harness.player.state.value.surahPositionMs)
        assertEquals(12, SeekSpeech.minutes(756_000L, clock.totalMs).elapsed)
    }
```
Run `scripts/test.sh :shared:iosSimulatorArm64Test --tests 'world.taqwa.app.feature.recitation.*' --tests 'world.taqwa.app.recitation.SurahTimelineTest'` → PASS, the existing seek tests unchanged.

- [ ] **Step 2: One duration helper**

Create `i18n/SpokenDuration.kt` with the duration block from `PrayerScreen.kt:553-560`, unchanged in its output:
```kotlin
/** "4 hours 10 minutes", "45 minutes", "2 hours", "0 minutes": round 1's spoken durations, in the interface's digits. */
@Composable
internal fun spokenDuration(totalMinutes: Int): String {
    val format = LocalPlatformFormat.current
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val h = pluralStringResource(Res.plurals.a11y_hours, hours, format.localizedDigits(hours))
    val m = pluralStringResource(Res.plurals.a11y_minutes, minutes, format.localizedDigits(minutes))
    return when {
        hours == 0 -> m
        minutes == 0 -> h
        else -> stringResource(Res.string.duration_hours_minutes, h, m)
    }
}
```
In `PrayerScreen.kt`'s `Countdown`, replace the `hours`/`minutes`/`duration` lines with `val duration = spokenDuration(parts.hours * 60 + parts.minutes)`. `PrayerSpeechTest` must stay green unchanged.

- [ ] **Step 3: Strings** — `recitation_a11y_position`, `recitation_a11y_position_state` in eight folders (spec "Strings"), after `recitation_a11y_preview`. `scripts/check-strings.sh` → clean.

- [ ] **Step 4: Write the failing UI test**

`PlayerBarSemanticsTest.kt` composes `PlayerBar` bare inside `LocalPlatformFormat provides format`, with the `Reciter` of `RecitationStateTest` and `BarState(reciter, surah = 2, ayah = 255, ayahCount = 286, fraction = 0.1f, playing = true, buffering = false, positionMs = 12 * 60_000L + 5_000, durationMs = 125 * 60_000L + 30_000)`, `surahName = "Al-Baqarah"`, recording `onOpenPlaying`, `onSeek` and `onSeekMinute` calls. Cases:
1. `thePlaceSaysTheSurahAndTheAyah` — a node with content description `"Al-Baqarah, " + getString(Res.string.quran_ayah_n, format.localizedDigits(255))` exists, its `OnClick` label is `getString(Res.string.recitation_a11y_go_to_playing)`, and its action calls `onOpenPlaying`. No node's content description is the go-to-playing label alone.
2. `whileTheVoiceReadsThePlaceSaysSo` — with `readingAloud = TextKind.TRANSLATION` the description ends `", " + getString(Res.string.recitation_bar_translation)`.
3. `theSeekLineIsAPositionInWholeMinutes` — the node with `SetProgress` has content description `getString(Res.string.recitation_a11y_position)`, state `getString(Res.string.recitation_a11y_position_state, <12 minutes>, <2 hours 6 minutes>)` (durations built in the test from the same plurals), and `ProgressBarRangeInfo(12f, 0f..126f, steps = 125)`.
4. `aSwipeAsksForTheNextMinuteNotAFraction` — `performSemanticsAction(SemanticsActions.SetProgress) { it(13f) }` (Android's swipe up) calls `onSeekMinute(13, true)`; `it(Float.POSITIVE_INFINITY)` the same; `it(12f - 126f / 125f)` (iOS's swipe down) calls `onSeekMinute(11, false)`; `it(Float.NaN)` returns false and calls nothing; and `onSeek`, the tap's, is never called by any of them. Where the voice then lands is Step 1b's, proven there through a player that snaps.
5. `aSecondInsideTheSameMinuteChangesNothing` — moving `positionMs` from 12:05 to 12:50 leaves the state and the range info equal.
6. `theBarIsOneTraversalGroup` — the bar's root node has `IsTraversalGroup = true`.
7. `theTransportAreButtons` — the nodes described `recitation_a11y_previous`, `recitation_a11y_next`, `recitation_a11y_close` and `recitation_a11y_pause` each have `Role.Button` and, in the unmerged tree, no children (`onChildren().assertCountEquals(0)`), which is what Android needs to name the role.

Run → FAIL.

- [ ] **Step 5: The bar's semantics**

In `PlayerBar.kt`:
- Move `val number`, `val ayahCaption`, `val reading` (`:374-378`) up beside `goToPlayingLabel` (`:210`) and add
```kotlin
    // What the place column says (spec §3): the name as drawn, the ayah always in full, the read-aloud
    // word while the voice reads. It used to say only "Go to the ayah being recited", which hid what
    // was playing (audit sr-player-bar); that is now the action's label.
    val spokenPlace = listOfNotNull(surahName.takeIf { it.isNotBlank() }, ayahCaption, reading).joinToString(", ")
    val seekMinutes = SeekSpeech.minutes(bar.positionMs, bar.durationMs)
    val positionLabel = stringResource(Res.string.recitation_a11y_position)
    val positionState = stringResource(
        Res.string.recitation_a11y_position_state,
        spokenDuration(seekMinutes.elapsed),
        spokenDuration(seekMinutes.total),
    )
```
- The outer `Column` (`:214`): append `.semantics { isTraversalGroup = true }` after `.background(colors.surface)`.
- The seek `semantics { … }` (`:284-290`) becomes:
```kotlin
                                .semantics {
                                    contentDescription = positionLabel
                                    stateDescription = positionState
                                    // Whole minutes, so the node changes, and is heard, once a minute.
                                    progressBarRangeInfo = ProgressBarRangeInfo(
                                        seekMinutes.elapsed.toFloat(),
                                        0f..seekMinutes.total.toFloat(),
                                        steps = seekMinutes.steps,
                                    )
                                    // A swipe is a minute of its own, never the tap's onSeek: the tap
                                    // lands on the ayah holding its moment, which keeps the next
                                    // minute in this one (spec §3). The player picks the ayah.
                                    setProgress { target ->
                                        val step = SeekSpeech.step(target, seekMinutes) ?: return@setProgress false
                                        onSeekMinute(step.minute, step.forward)
                                        true
                                    }
                                }
```
- `PlayerBar` gains the parameter `onSeekMinute: (minute: Int, forward: Boolean) -> Unit = { _, _ -> }`, after `onSeek`, with a KDoc saying it is a screen reader's swipe on the line (spec §3) and the tap stays `onSeek`. In `App.kt:358`, after `onSeek = recitation::seekToFraction,` add `onSeekMinute = recitation::seekToMinute,` and nothing else.
- The place `Column` (`:342-352`): its `.clickable(interactionSource = …, indication = null, onClick = onOpenPlaying)` gains `onClickLabel = goToPlayingLabel`, and `.semantics { contentDescription = goToPlayingLabel }` after it becomes
```kotlin
                        // What is playing, where it used to say only where a tap goes (spec §3). The
                        // action's label is the clickable's own onClickLabel: an onClick here, after
                        // the clickable, would be overwritten by it, label and all.
                        .clearAndSetSemantics { contentDescription = spokenPlace }
```
- `PlayPauseDisc` and both `TransportButton` branches: add `role = Role.Button` to `clickable` / `combinedClickable`. Each draws a `Canvas` glyph and has no `Text`, so nothing needs clearing; case 7 asserts each node has no children all the same (Global Constraints).
Run the UI test → PASS; `scripts/test.sh` → `BUILD SUCCESSFUL`; `./gradlew :androidApp:assembleDebug` and `scripts/ios-build.sh` (both players changed).

- [ ] **Step 6: Commit** — the Lead has announced the one `App.kt` line to Dev 1 (Collides with).
```bash
git add shared/src
git commit -m "player bar: the bar says what is playing, and its line moves by the minute

The place column's description replaced its own text, so a listener heard \"Go to the ayah being
recited\" and never which ayah (audit sr-player-bar); it now says \"Al-Baqarah, Ayah 255\", with the
old words as the action's label. The seek line had no name and spoke a bare percentage that
changed with every tick, over the reciter; it is now \"Position, 12 minutes of 2 hours 6 minutes\",
quantized to whole minutes so it changes once a minute. A swipe on it moves the spoken minute by
one: it cannot use the tap's seek, which lands on the start of the ayah holding its moment, so the
next minute would snap back into this one and the swipe would restart the same ayah. It has a
seek of its own, to the first ayah that starts in the minute asked for, through a new
seekToMinute on both players, proven through a fake player that snaps as they do. On iOS a swipe
had jumped to the surah's end, because CMP divides by the step count and it was zero. The bar is
one traversal group and its buttons are buttons. Nothing drawn moves, the tap is unchanged, and
nothing is announced when the bar appears, which would land on the reciter's first words. App.kt
gains one argument, the swipe's wiring."
```

---

### Task 4: Small labels — the Quran screens and the reader

Spec §5.

**Files:**
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/quran/ReaderHeader.kt` (`:109-113`, `HeaderIconButton` `:181-203`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/quran/QuranRootScreen.kt` (`QuranSearchField` `:500-542`, the filter item `:192-196`, `SearchHitRow` `:774-791`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/quran/ReadingSheet.kt` (`:114-117`, `:131`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/recitation/RecitationUi.kt:63-76`
- Create: `shared/src/iosTest/kotlin/world/taqwa/app/feature/quran/QuranLabelsTest.kt`
- Modify: `shared/src/iosTest/kotlin/world/taqwa/app/feature/quran/ReadingSheetTest.kt:68`, `:72` and `shared/src/iosTest/kotlin/world/taqwa/app/feature/adhkar/AdhkarScreenTest.kt:459-460` (they read the size caption row that Step 5 clears)

**Interfaces:** `HeaderIconButton` gains `toggled: Boolean? = null` (private); the filter item's body becomes `@Composable internal fun QuranSearchFilter(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, resultsSummary: String?)` (the field and, beside it, the summary's live node), so the test can compose it; `QuranSearchField` is unchanged in its parameters. No public signature changes.

**Collides with:** nobody. `ReaderHeader` and `ReadingSheet` are called by Dev 1's `ReaderScreen` and `MushafScreen`; their parameters do not change.

- [ ] **Step 1: Write the failing UI test** — `QuranLabelsTest.kt`, cases:
1. `theModeButtonIsASwitchThatSaysWhichModeIsOn` — `ReaderHeader(title = "Al-Fatihah", caption = "Juz 1", mushafSelected = true, …)`: the node described `getString(Res.string.quran_reader_mushaf)` has `Role.Switch` and `ToggleableState.On`; with `mushafSelected = false`, `Off`. The node described `getString(Res.string.quran_reader_aa)` has `Role.Button`, its description alone (not followed by "Aa"), and, in the unmerged tree, no children; `onAllNodesWithText("Aa", useUnmergedTree = true).assertCountEquals(0)`: the glyph's `Text` child, which kept Android from naming the role, is gone. The book button has no children either.
2. `theSearchFieldIsNamedByItsPlaceholder` — the node with `SetText` has, in its merged `Text`, `getString(Res.string.quran_search_hint)`. Compose the private field through `QuranRootScreen` or make `QuranSearchField` `internal` (preferred; no other change).
3. `thePlaceholderSitsWhereItAlwaysHas` — pin: the placeholder's `getUnclippedBoundsInRoot()` left and top relative to the field node's, recorded on the old code first (Global Constraints, "Characterization").
4. `resultsAreSummarisedInALiveRegionBesideTheField` — compose `QuranSearchFilter(value, {}, resultsSummary)` in a 360 dp box. With `resultsSummary = null` exactly one node has `LiveRegion` and it has no `ContentDescription`; after the test's own `mutableStateOf` moves the summary to `<the plural "12 ayahs">` and then to `getString(Res.string.quran_search_empty)`, that same node (`fetchSemanticsNode().id` unchanged) has each as its description, and back at `null` it is still there with none. The node is kept whether or not there is a count, so the first count of a query is a change to a node Android already knows (spec §5). With the summary set: the live node has no children (`onChildren().assertCountEquals(0)`) and is 1 × 1 dp at the field's bottom-end corner; the field (the node with `SetText`) is not among its descendants and has no `LiveRegion` and no `ContentDescription` (no ancestor of the field carries the summary, so on iOS nothing above the field becomes the element that hides it, spec §5); and the filter's bounds equal the field's, as with no summary node at all.
5. `aHitsReferenceSaysSurahAndAyah` — a search hit for 2:255 with surah "Al-Baqarah": a node's description is `"Al-Baqarah, " + getString(Res.string.quran_ayah_n, format.localizedDigits(255))`, and no node's text contains `":"` between digits.
6. `theSizeSliderIsNamedAndSaysItsSize` — `ReadingSizeSlider(settings with arabicSizeSp = 28, enabled = true, onChange = {})`: the `SetProgress` node has content description `getString(Res.string.quran_sheet_size)` and state `format.localizedDigits(28)`; no other node has the text `getString(Res.string.quran_sheet_size)`.
7. `aMonogramIsDecoration` — `ReciterMonogram(reciter, 40.dp)` has no node with text.
Run → FAIL.

- [ ] **Step 2: The mode switch and the header buttons**

`HeaderIconButton` gains `toggled: Boolean? = null`. Its `clickable` gains `role = if (toggled == null) Role.Button else null`, and its `.semantics { contentDescription = description }` becomes:
```kotlin
            // Cleared, so the button is one node with no semantics children: Android names a role
            // only then (…DelegateCompat.android.kt:631), and the "Aa" glyph is a Text child. The
            // clickable's role and click are applied after this (tail to head) and survive it.
            .clearAndSetSemantics {
                contentDescription = description
                // The Mushaf button is a switch between two modes (spec §5): "On, Mushaf, Switch",
                // where it used to say "Mushaf" in both. A switch keeps its click on Android. The
                // clickable passes no role for it, so this one stands.
                if (toggled != null) {
                    role = Role.Switch
                    toggleableState = ToggleableState(toggled)
                }
            },
```
Pass `toggled = mushafSelected` at the mode button's call (`:109-113`).

- [ ] **Step 3: The search field and its results**

In `QuranSearchField`, replace the `Box(Modifier.weight(1f)) { if (empty) Text(hint); BasicTextField(…) }` with
```kotlin
        Box(Modifier.weight(1f)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TaqwaText.caption.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
                // The placeholder inside the field's decoration, as city search has it: Compose merges
                // it into the field's node, so the field is named (audit sr-search). Drawn where it was.
                decorationBox = { inner ->
                    Box {
                        if (value.text.isEmpty()) {
                            Text(stringResource(Res.string.quran_search_hint), style = TaqwaText.caption, color = colors.textTertiary)
                        }
                        inner()
                    }
                },
            )
        }
```
The field's `Row` and its modifiers are not touched. The results' live region is a node of its own beside the field: the filter item (`:192-196`, `Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { QuranSearchField(query, onQueryChange) }`) becomes a call to
```kotlin
/**
 * The filter item: the field, and beside it the results' live region (spec §5). The live node is a
 * childless 1 dp box at the field's bottom-end corner, which the field's 14 dp rounded corner leaves
 * undrawn; it draws nothing, takes no touch, and the Box is the field's size with or without it. It
 * is not on the field's Row: once that Row spoke, CMP would make it one VoiceOver element inside
 * the LazyColumn's traversal group (SemanticsNodeUtils.ios.kt:295-329), and the field inside it
 * could no longer be reached. Always composed, so a count is a change to a live node Android
 * already has: it sends no change events for a node that appears (…DelegateCompat.android.kt:2518).
 * Only the description comes and goes; with none, the node says nothing and is no stop.
 */
@Composable
internal fun QuranSearchFilter(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    resultsSummary: String?,
) {
    Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
        QuranSearchField(value, onValueChange)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(1.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    if (resultsSummary != null) contentDescription = resultsSummary
                },
        )
    }
}
```
with the item's own `Box` moved into it unchanged (the same modifiers, in the same order). The caller computes `resultsSummary` in `QuranRootScreen` from `ready.search`: `Results` with hits → `pluralStringResource(Res.plurals.quran_a11y_ayah_count, hits.size, LRI + digits + (if capped "+" else "") + PDI)` (the same count string the section label builds at `:252-253`); `Results` with no hits → `stringResource(Res.string.quran_search_empty)`; anything else → `null`. With a count the node is one more stop after the field on both platforms (spec owner question 4).

- [ ] **Step 4: The hit's reference** — in `SearchHitRow` (`:785-791`), add to the reference `Text`: `modifier = Modifier.clearAndSetSemantics { contentDescription = spokenReference }` where `spokenReference = if (surah != null) "${surah.displayName(arabic)}, " + stringResource(Res.string.quran_ayah_n, format.localizedDigits(hit.ayah)) else stringResource(Res.string.quran_ayah_n, …)`. The row stays one clickable node; its text is now the spoken reference and the translation.

- [ ] **Step 5: The size slider** — in `ReadingSizeSlider`: give the caption `TaqwaRow` a `Modifier.clearAndSetSemantics {}` wrapper (a `Box`) — it says what the slider now says — and add to the `Slider`'s `modifier`: `.semantics { contentDescription = sizeLabel; stateDescription = format.localizedDigits(liveSize.roundToInt()) }`, with `sizeLabel = stringResource(Res.string.quran_sheet_size)`. (The caller's `modifier` is the head of the `Slider`'s chain, so these are applied after the slider's own semantics and win.)

  Two existing tests read the caption row's text, which this step takes out of the tree, and `hasText` matches neither a `StateDescription` nor a `ContentDescription`, so rewrite them in this commit against the slider node (`val slider = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)`, already in `ReadingSheetTest`):
  - `ReadingSheetTest.theSizeCommitsOnceWithEveryOtherSettingKept` (`shared/src/iosTest/kotlin/world/taqwa/app/feature/quran/ReadingSheetTest.kt:68`, `:72`): `onNodeWithText("28").assertIsDisplayed()` → `onNode(slider).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "28"))`, and the same for `"32"` after the commit (the scene's `EnglishPlatformFormat` gives Western digits; keep the comment that the number follows the slider before the store does).
  - `AdhkarScreenTest.theReadingSheetShowsTheSizeThePreviewAndTheInterfacesToggles` (`shared/src/iosTest/kotlin/world/taqwa/app/feature/adhkar/AdhkarScreenTest.kt:459-460`): `onNodeWithText(getString(Res.string.quran_sheet_size)).assertIsDisplayed()` and `onNodeWithText("28").assertIsDisplayed()` → one `onNode(slider and hasContentDescription(getString(Res.string.quran_sheet_size))).assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "28"))`, with `slider` declared in that test file the same way.

- [ ] **Step 6: The monogram** — in `ReciterMonogram`, add `.clearAndSetSemantics {}` to the letter `Text`'s modifier (the reciter's name beside it is what is read).

- [ ] **Step 7: Run and commit** — UI test → PASS; `scripts/test.sh` → `BUILD SUCCESSFUL`; `scripts/ios-build.sh`.
```bash
git add shared/src
git commit -m "quran: the mode switch, the search field and its results, and the size slider say what they are

The reader's mode button said Mushaf in both modes (audit sr-mode-button); it is a switch now, and
the header's buttons are childless nodes so that Android names their role (sr-roles). The search
field was an unnamed edit box and results arrived in silence (sr-search): its placeholder is in
the field's decoration, as city search's is, and a 1 dp live region of its own beside the field,
kept in place whether or not there is a count, gives the ayah count or \"No ayahs match\"; on the
field's row it would have made the row one VoiceOver element and hidden the field. A hit's \"Al-Baqarah · 2:255\" is
spoken \"Al-Baqarah, Ayah 255\" (sr-speech). The Arabic size slider has a name and its size
(sr-slider), so the caption row that said the same is cleared, and the two tests that read that
row now read the slider. The reciter monogram's letter is decoration (sr-noise). Semantics only;
the placeholder is drawn where it was."
```

---

### Task 5: Small labels — settings, the downloads list, adjustments and shared buttons

Spec §5.

**Files:**
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/WidgetPreview.kt` (the root `Row`, `:64-71`) and `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/AyahWidgetPreview.kt` (the root `Box`, `:99-104`); `AppearanceSettingsScreen.kt` and `OnboardingScreen.kt` are not touched
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/TaqwaCard.kt:126-140` (a plain row merges)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/RecitationDownloadsScreen.kt` (`:139-191`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/ManualAdjustmentsScreen.kt` (`:250-290`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/TaqwaButton.kt:42`, `:61`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/prayer/PrayerScreen.kt:275-301`
- Modify: 8 × `strings.xml` (`recitation_downloads_a11y_delete`)
- Create: `shared/src/iosTest/kotlin/world/taqwa/app/feature/settings/SettingsLabelsTest.kt`

**Collides with:** nobody by file. `TaqwaCard.kt` draws rows on every screen, Dev 1's `DownloadSheet` among them: the merge changes only how a plain row is read, and `scripts/test.sh` after each rebase is the check that no other session's test counts a plain row's label and value as two nodes. `WidgetPreview.kt` reads `:widgetcore`'s `WidgetContent`, which Dev 2's B16 may change; the edit here is one modifier on the root `Row`.

- [ ] **Step 1: Strings** — `recitation_downloads_a11y_delete` in eight folders; clean.

- [ ] **Step 2: Write the failing UI test** — `SettingsLabelsTest.kt`:
1. `theWidgetPreviewsAreNotRead` — `WidgetPreview(background, systemIsDark = false, content = <a WidgetContent with times>)` and `AyahWidgetPreview(…)`, each composed on its own: no node has text or a content description. (This composes the components, so the clearing must be inside them, not at Appearance's call sites.)
2. `aDownloadedSurahIsTwoStopsAndItsDeleteSaysWhat` — `SurahRow` (make it `internal`) for `DownloadedSurah(36, "Ya-Sin", 6_100_000)`, the size string captured in composition from `dataSize(6_100_000)`: the node with text "Ya-Sin" has content description `format.localizedDigits(36) + ", Ya-Sin, " + <size>`; no node has the number's text or the size's (`onAllNodesWithText(<size>, useUnmergedTree = true).assertCountEquals(0)`, the same for the number); the clickable node has `Role.Button`, content description `getString(Res.string.recitation_downloads_a11y_delete, "Ya-Sin", <size>)` and, in the unmerged tree, no children, so neither Android's role nor CMP's label meets the "Delete" `Text` (`onAllNodesWithText(getString(Res.string.recitation_downloads_delete), useUnmergedTree = true).assertCountEquals(0)`). No layout is touched, so there is nothing to pin: the three `Text`s keep their places in the one `Row`.
3. `anAdjustmentRowIsOneAdjustableNode` — the manual adjustments row for Fajr at +5 with clock "5:17": a node described with the prayer's name has state `<formatOffset(5)>, 5:17` (capture `formatOffset(5)` in composition), `ProgressBarRangeInfo(5f, -59f..59f, steps = 117)`; `SetProgress { it(6.0085f) }` calls `onChange(6)`; `it(Float.NaN)` returns false and calls nothing. The two stepper buttons still exist as clickable nodes.
4. `theSharedButtonsAreButtonsOnAndroidToo` — `TaqwaPrimaryButton("Continue", {})` and `TaqwaTextLink("Not now", {})`: `onNodeWithText("Continue")` (and "Not now") has `Role.Button` and a click, and, in the unmerged tree, no children (`onNode(hasText("Continue"), useUnmergedTree = true).onChildren().assertCountEquals(0)`) and is the only node with that text (`onAllNodesWithText("Continue", useUnmergedTree = true).assertCountEquals(1)`): the label is the button's own, not a `Text` child, which is what lets Android name the role (Global Constraints). `TaqwaPrimaryButton("Continue", {}, enabled = false)` is still disabled (`assertIsNotEnabled()`).
5. `prayerSidewaysIsTwoTraversalGroups` — `PrayerScreen` (Ready state of `PrayerSpeechTest`) in `Box(Modifier.size(800.dp, 400.dp))`: at least two nodes with `IsTraversalGroup = true`, the countdown's node inside the first.
6. `aPlainRowIsOneStop` — `TaqwaRow("City", value = "Tripoli")` (no `onClick`, `toggle` or `selected`): in the merged tree exactly one node holds both texts and it has no `OnClick`; `TaqwaRow("City", value = "Tripoli", trailing = { TaqwaTextLink("Change", {}) })`: the link is still a node of its own with its click; `TaqwaRow("Show both Asr times", onClick = {})` and the toggle row of `ControlSemanticsTest` are as before (that test stays green unchanged).
Run → FAIL.

- [ ] **Step 3: Implement**
- The previews: append `.clearAndSetSemantics {}` to the root modifier inside `WidgetPreview` (after `.padding(14.dp)` on the root `Row`) and inside `AyahWidgetPreview` (after `.padding(14.dp)` on its root `Box`), with the comment that its sample times are not times (audit sr-noise) and that every caller says what it is: Appearance by the heading above it, onboarding's widget step (`OnboardingScreen.kt:191`) by its headline. The call sites do not change.
- `TaqwaRow` (`TaqwaCard.kt:126-140`): the `onClick == null -> Modifier` branch of `clickModifier` becomes
```kotlin
        // A plain information row is one stop, "City, Tripoli", where it was two (audit sr-rows).
        // Semantics only; a clickable in its trailing slot stays a stop of its own, since a merge
        // stops at a descendant that merges itself. A toggle row already merges in toggleSemantics.
        onClick == null -> if (toggle == null) Modifier.semantics(mergeDescendants = true) {} else Modifier
```
- Downloads `SurahRow`, semantics only, no new layout node (a wrapper `Row` would centre in two steps and, where both remainders are odd, move the number and the size down a pixel at default settings; spec §5): resolve `val number = format.localizedDigits(surah.number)`, `val size = dataSize(surah.bytes)` (each passed to its `Text` in place of the inline call), `val rowLabel = "$number, ${surah.name}, $size"` and `val deleteLabel = stringResource(Res.string.recitation_downloads_a11y_delete, surah.name, size)`; then
  - the number `Text`'s modifier: `Modifier.width(40.dp).padding(end = 6.dp).clearAndSetSemantics {}`;
  - the name `Text`'s: `Modifier.weight(1f).semantics { contentDescription = rowLabel }` (its own text stays, so it is still found by name; a description is what both screen readers say in its place);
  - the size `Text`'s: `Modifier.padding(horizontal = 10.dp).clearAndSetSemantics {}`;
  - the delete `Box`: `role = Role.Button` on its `clickable`, and after the `clickable` `.clearAndSetSemantics { contentDescription = deleteLabel }`, so it is one childless node: Android names the role, and CMP no longer appends the "Delete" `Text`'s word to the label (spec §5).
- `AdjustmentRow`: the label `Column(Modifier.weight(1f))` gains
```kotlin
            .clearAndSetSemantics {
                // One adjustable node per prayer (audit sr-steppers): its name, "+5 min, 5:17", and a
                // swipe (or volume key) that moves a minute and is spoken on both platforms.
                contentDescription = label
                stateDescription = listOfNotNull(offset, clock).joinToString(", ")
                progressBarRangeInfo = ProgressBarRangeInfo(minutes.toFloat(), -59f..59f, steps = 117)
                setProgress { target ->
                    if (target.isNaN()) return@setProgress false
                    val next = target.roundToInt().coerceIn(-ADJUSTMENT_LIMIT, ADJUSTMENT_LIMIT)
                    if (next != minutes) onChange(next)
                    true
                }
            }
```
  with `val offset = formatOffset(minutes)` resolved above, and the offset `Text` between the buttons gains `.clearAndSetSemantics {}` (the row says it). The buttons are unchanged. A target of ±∞ (iOS cannot produce one here, since `steps` is 117) rounds to the limit, which `onChange` already accepts.
- `TaqwaButton.kt`: `clickable(enabled = enabled, onClick = onClick)` → `clickable(enabled = enabled, role = Role.Button, onClick = onClick).clearAndSetSemantics { this.text = AnnotatedString(text) }`; `clickable(onClick = onClick)` → `clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { this.text = AnnotatedString(text) }`, each with the comment that Android names a role only on a node with no semantics children (`…DelegateCompat.android.kt:631`) and the label is a `Text` child, so it is cleared and set here; the `clickable`'s role, click and enabled state are applied after it and survive. `this.text` is the semantics property, `text` the button's parameter. Before committing, `grep -rn 'useUnmergedTree = true' shared/src/iosTest` for a lookup of a primary button's or text link's label (none at 9e14db59): such a lookup now finds the button's node, not a `Text`.
- `PrayerScreen.kt` `LandscapeBody`: append `.semantics { isTraversalGroup = true }` to both `Column` modifiers.
Run → PASS; `scripts/test.sh` green.

- [ ] **Step 4: Commit** — subject `settings: plain rows, the downloads, the adjustments and the previews read as one thing each`, body naming sr-rows (both halves: plain rows merged, deletes named), sr-steppers, sr-noise (the previews cleared inside the components, so onboarding's too), sr-roles (the shared buttons and the delete are childless nodes, since Android names a role only on one) and sr-landscape, and "semantics only; the downloads row's layout is untouched".

---

### Task 6: Large text — the shared components

Spec §7.

**Files:**
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/RingSizing.kt`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/CountdownRing.kt:24-63` (a trailing `room` parameter, `RingBox`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehScreen.kt:465-508` (`CounterStack`: its own layout above font scale 1) and `:574-606` (`Counter`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/prayer/PrayerScreen.kt:537-575` (`Countdown` passes its room; the upright call at `:236`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/TaqwaTabBar.kt:152`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/TaqwaCard.kt:176-237` (`TaqwaRow`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/recitation/RecitationUi.kt:66`, `:84`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/recitation/PlayerBar.kt:630`
- Create: `shared/src/commonMain/kotlin/world/taqwa/app/design/components/LetterSizing.kt` (`drawnLetterSize`, used by the monogram here and by the Qibla's letters in Task 9)
- Create: `shared/src/commonTest/kotlin/world/taqwa/app/design/components/RingSizingTest.kt`, `shared/src/commonTest/kotlin/world/taqwa/app/design/components/LetterSizingTest.kt`
- Create: `shared/src/iosTest/kotlin/world/taqwa/app/design/components/LargeTextComponentsTest.kt`

**Interfaces:** `internal data class RingLine(val width: Float, val top: Float, val bottom: Float)`; `internal fun ringDiameter(base: Float, lines: List<RingLine>, fontScale: Float, room: Float): Float`; `@Composable internal fun RingBox(base: Dp, room: Dp, modifier: Modifier = Modifier, ring: @Composable (diameter: Dp) -> Unit, lines: @Composable () -> Unit)`; `CountdownRing` gains a trailing `room: Dp = diameter`; `Counter` passes `room = Dp.Infinity` and `CounterStack` caps it. `RingArc` is unchanged: it draws at `requiredSize(diameter)`, so `RingBox` must hand it the diameter it chose. `internal fun drawnLetterSize(nominal: Dp, scaled: Dp, cap: Dp): Dp`; `internal const val MONOGRAM_LETTER_CAP: Float` (a share of the disc, characterized in Step 1).

**Collides with:** nobody.

Why the rule is line by line and capped by the caller (spec §7): the previous draft grew the ring as soon as the corners of the text block's bounding box left the stroke's inside, which happens before any glyph touches it ("10:00:00" is 149 dp of the 178 dp inside and sits mid-height: the ~149 × 86 dp block's corners leave at about 104 %, the line's own ends reach the stroke at about 113 %), so the ring would have grown at sizes where nothing is cut. It capped only at `constraints.maxWidth`, so the sideways rings, already shrunk for height (`TasbeehScreen.kt:388`, `PrayerScreen.kt:272`), and the upright tasbeeh, whose counting surface does not scroll, would have grown past the room they were sized for and pushed the dhikr and the hint out. And at font scale 1 it placed the text at `(d - w) / 2` where `Box`'s `Alignment.Center` rounds `(d - w) / 2f`, a pixel apart whenever the difference is odd; at font scale 1 `RingBox` is now today's code itself.

- [ ] **Step 1: Characterize today's rings (no code change)** — in `LargeTextComponentsTest.kt`, on the unchanged code, compose each ring with its text visible to the test and its longest real strings, read from the eight folders and written in as literals: `CountdownRing(0.4f, label = <the longest prayer_next_in>, countdown = "10:00:00", clockTime = <the longest 12-hour clock form>, description = null)`, and the tasbeeh `Counter` (make it `internal`) with the longest `tasbeeh_round` at round 10, "100" and the longest `tasbeeh_of` at 100. At font scales 1, 1.15 and 1.3 (`Density(density.density, fontScale)`, as `TaqwaSegmentedTest` does), print each line's bounds (`onNodeWithText(…, useUnmergedTree = true).getUnclippedBoundsInRoot()`) relative to the ring's centre, and whether its box crosses the stroke's inside (radius `diameter × (1 − 18/196) / 2`, 89 dp at 196). Do the same for the surah number circle of Task 7: "114" in the scene's digits, with `LocalTextStyle provides TaqwaTypography().bodyLarge` (the app's `MaterialTheme` provides it and the harness does not), recording its one-line width against 28 dp. Write the numbers into the task's notes: they are Step 2's characterization inputs and the thresholds Step 3 asserts. The spec's arithmetic expects the countdown line to reach the stroke at about 113 %. On Android 14+ large sizes scale less than linearly, so the thresholds come later there; the rule reads measured lines, so it holds on both.

  **The monogram's letter, on its ink.** In the same test file, for every reciter's initial (`Reciter.monogram` over the catalogue the app ships, as `RecitationStateTest` reads reciters; if the iOS test cannot load it, the distinct initials of `tools/quran-audio`'s reciter list written in as literals), at the three disc sizes the app draws (56, 44 and 40 dp): measure the letter with a `rememberTextMeasurer()` captured in `setContent`, in the monogram's own style (`mushafFamily()`, the size it is given), at font sizes from today's 100 % size (half the disc) upwards in steps of 2.5 % of it; draw each alone, at the position `ReciterMonogram` draws it (centred in the disc, lifted by 9 % of the disc), into an `ImageBitmap` of the disc's size through `CanvasDrawScope`, and read `toPixelMap()`; record the largest size at which no pixel with alpha above 25 % lies outside the disc's circle (distance from the centre greater than the radius plus half a pixel). Measure the ink, not a box: a line box, and even the glyph path's bounds, leave a round drawing at their corners before the ink does, and a cap set there would make the letter smaller than today's where today's still fits (spec §7, "Letters inside drawings"). The smallest of those sizes over every initial and disc, as a share of the disc, is `MONOGRAM_LETTER_CAP`; write it and the letter and disc that set it into the notes. If today's 100 % letter already leaves a disc, record that too: there the rule keeps today's size. Task 9 characterizes the compass letters and the mini dial's N the same way.

- [ ] **Step 2: The ring rule, test first** — `RingSizingTest.kt` (commonTest; `kotlin.math.hypot`):
```kotlin
class RingSizingTest {
    private val inside = 1f - 18f / 196f

    // Lines from the block's centre, in dp: a label above, the number across the middle, a caption below.
    private fun lines(numberWidth: Float) = listOf(
        RingLine(100f, -43f, -28f),
        RingLine(numberWidth, -28f, 21f),
        RingLine(90f, 21f, 43f),
    )

    @Test fun atTheDefaultSizeTheRingIsItsBaseWhateverTheText() =
        assertEquals(196f, ringDiameter(196f, lines(400f), 1f, 400f))

    @Test fun eachLineIsMeasuredAtItsOwnHeightNotTheBlocksCorners() =
        // The block's box is 160 × 86: its corners, hypot(80, 43) = 90.8, are outside the 89 dp
        // inside, but no line is: the widest line's corner is hypot(80, 28) = 84.8.
        assertEquals(196f, ringDiameter(196f, lines(160f), 1.2f, 400f))

    @Test fun whereTodaysTextIsInsideTheStrokeTheRingStays() =
        // Step 1's countdown-ring lines at 1.15, as measured; replace the placeholder with them.
        assertEquals(196f, ringDiameter(196f, MEASURED_AT_1_15, 1.15f, 400f))

    @Test fun aLineThatCrossesTheStrokeGrowsTheRingJustEnough() =
        assertEquals(2f * hypot(110f, 28f) / inside, ringDiameter(196f, lines(220f), 2f, 400f), 0.01f)

    @Test fun theRingNeverPassesTheRoomItsCallerGives() =
        assertEquals(230f, ringDiameter(196f, lines(300f), 2f, 230f))

    @Test fun aCallerWhoseRoomIsItsBaseGetsItsBase() =
        assertEquals(150f, ringDiameter(150f, lines(300f), 2f, 150f))

    @Test fun aRoomBelowTheBaseNeverShrinksTheRing() =
        assertEquals(196f, ringDiameter(196f, lines(300f), 2f, 120f))
}
```
Add `whereTodaysTextCrossesTheStrokeTheRingGrows` with Step 1's lines at 1.3 if Step 1 found a crossing there (otherwise at the first scale it found one). Run → FAIL. Create `RingSizing.kt`:
```kotlin
package world.taqwa.app.design.components

import kotlin.math.abs
import kotlin.math.hypot

/** The ring's stroke as a share of its diameter: 9 dp at 196 dp (RingArc). */
internal const val RING_STROKE_SHARE = 9f / 196f

/**
 * One line of a ring's text as laid out: its width, and its top and bottom measured from the text
 * block's centre (up is negative). The block is centred in the ring and each line on its vertical axis.
 */
internal data class RingLine(val width: Float, val top: Float, val bottom: Float)

/**
 * The diameter a ring needs for the lines inside it (accessibility round 2, spec §7). At the phone's
 * default text size and below it is [base], whatever the text. Above it, still [base] for as long as
 * every line's own box lies inside the stroke at its own height, which is where today's fixed ring
 * cuts nothing; past that, the smallest ring whose inside holds every line's box. Never below [base],
 * and never above [room], the most the caller's layout can give; a caller whose room is no more than
 * [base] gets [base].
 */
internal fun ringDiameter(base: Float, lines: List<RingLine>, fontScale: Float, room: Float): Float {
    if (fontScale <= 1f) return base
    // A line's farthest point from the centre is a corner of its own box, not of the block's.
    val radius = lines.maxOfOrNull { hypot(it.width / 2f, maxOf(abs(it.top), abs(it.bottom))) } ?: 0f
    val needed = 2f * radius / (1f - 2f * RING_STROKE_SHARE)
    return minOf(maxOf(base, needed), maxOf(base, room))
}

/**
 * A ring sized by [ringDiameter] around [lines], each of them one direct child (one `Text`). At the
 * default text size this is the old fixed ring itself: a `size(base)` box centring a column over
 * [ring] at [base], so no pixel and no rounding moves. Above it, each line is measured on its own,
 * the diameter chosen, and [ring] composed at it, with the lines stacked and centred over it as the
 * column stacked them. [room] is the most the caller can give (`Dp.Infinity`: the incoming
 * constraints alone); the incoming constraints cap it as well.
 */
@Composable
internal fun RingBox(
    base: Dp,
    room: Dp,
    modifier: Modifier = Modifier,
    ring: @Composable (diameter: Dp) -> Unit,
    lines: @Composable () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    if (fontScale <= 1f) {
        Box(modifier.size(base), contentAlignment = Alignment.Center) {
            ring(base)
            Column(horizontalAlignment = Alignment.CenterHorizontally) { lines() }
        }
        return
    }
    SubcomposeLayout(modifier) { constraints ->
        val basePx = base.roundToPx()
        val roomPx = minOf(
            if (room == Dp.Infinity) Constraints.Infinity else room.roundToPx(),
            constraints.maxWidth,
            constraints.maxHeight,
        )
        // A line wraps only where even the widest ring the room allows could not hold it on one.
        val widest = (maxOf(roomPx, basePx) * (1f - 2f * RING_STROKE_SHARE)).toInt()
        val placeables = subcompose("lines", lines).map { it.measure(Constraints(maxWidth = widest)) }
        val blockHeight = placeables.sumOf { it.height }
        var y = -blockHeight / 2f
        val boxes = placeables.map { p -> RingLine(p.width.toFloat(), y, y + p.height).also { y += p.height } }
        val d = ringDiameter(basePx.toFloat(), boxes, fontScale, roomPx.toFloat()).roundToInt()
        val rings = subcompose("ring") { ring(d.toDp()) }.map { it.measure(Constraints.fixed(d, d)) }
        layout(d, d) {
            // Placed first, so drawn first: the ring under its text, as the old Box drew them.
            rings.forEach { it.place(0, 0) }
            var top = (d - blockHeight) / 2
            placeables.forEach {
                it.place((d - it.width) / 2, top)
                top += it.height
            }
        }
    }
}
```
Run → PASS.

- [ ] **Step 2b: Letters inside drawings, test first** — `LetterSizingTest.kt` (commonTest, package `world.taqwa.app.design.components`; `androidx.compose.ui.unit.dp`):
```kotlin
class LetterSizingTest {
    @Test fun atTheDefaultSizeTheLetterIsTodays() =
        assertEquals(20.dp, drawnLetterSize(nominal = 20.dp, scaled = 20.dp, cap = 24.dp))

    @Test fun belowTheCapItGrowsExactlyAsToday() =
        assertEquals(23.dp, drawnLetterSize(nominal = 20.dp, scaled = 23.dp, cap = 24.dp))

    @Test fun pastTheCapItStopsWhereItsInkWouldLeaveTheDrawing() =
        assertEquals(24.dp, drawnLetterSize(nominal = 20.dp, scaled = 40.dp, cap = 24.dp))

    @Test fun aDrawingTooSmallForTodaysLetterKeepsTodaysLetter() {
        // Today's 100 % letter already leaves it: never smaller than that, and no larger.
        assertEquals(20.dp, drawnLetterSize(nominal = 20.dp, scaled = 20.dp, cap = 16.dp))
        assertEquals(20.dp, drawnLetterSize(nominal = 20.dp, scaled = 30.dp, cap = 16.dp))
    }
}
```
Run → FAIL. Create `LetterSizing.kt`:
```kotlin
package world.taqwa.app.design.components

import androidx.compose.ui.unit.Dp

/**
 * A letter drawn inside a drawing sized in dp (a reciter's monogram, the compass letters, the mini
 * dial's N; accessibility round 2, spec §7). [nominal] is its size at the phone's default text size,
 * [scaled] its size at the phone's text size now (its sp in dp, so Android's own curve applies), and
 * [cap] the largest size whose ink still lies inside the drawing, characterized on the ink itself.
 * It is today's letter at 100 %, grows exactly as today until its ink would leave the drawing, and
 * stops there; it is never smaller than today's 100 % letter, so a drawing too small for even that
 * keeps it. Converting the letter to dp instead would shrink it for every large-text user from 101 %.
 */
internal fun drawnLetterSize(nominal: Dp, scaled: Dp, cap: Dp): Dp = minOf(scaled, maxOf(nominal, cap))
```
and, beside it, `internal const val MONOGRAM_LETTER_CAP = <Step 1's share of the disc>f` with a comment naming the letter and disc that set it. Run → PASS.

- [ ] **Step 3: Write the failing layout test** — `LargeTextComponentsTest.kt`, beside Step 1's characterization (helper `Scaled(fontScale) { … }`):
1. `theCountdownRingIsItsOwnSizeAtTheDefault` — Step 1's scene at 1f, tagged: 196 × 196 dp, and each line's bounds equal to Step 1's at 1f.
2. `theCountdownRingKeepsItsSizeWhereItsTextFits` — at 1.15, or the largest scale at which Step 1 found no line crossing: exactly 196 dp.
3. `theCountdownRingHoldsItsTextAtTwiceTheSize` — at 2f, `room = Dp.Infinity`, in a 400 dp box: wider than 196 dp, every line's box inside the stroke's inside (from the bounds), the countdown's layout `lineCount == 1`, no text's layout `didOverflowHeight`.
4. `aRingSizedForItsRoomDoesNotGrow` — `CountdownRing(…, diameter = 150.dp)` (`room` defaults to the diameter, as sideways Prayer calls it) at 2f: exactly 150 dp.
5. `theTasbeehRingGrowsOnlyIntoTheHeightItsStackLeaves` — `CounterStack` (make it `internal`) at 2f in a 400 × 800 surface: the dhikr's top ≥ the surface's top and the hint's bottom ≤ the surface's bottom; in a 400 × 520 surface, where the other blocks leave less than the base, the ring is exactly 196 dp.
6. `theTabBarIsSixtyDpAtTheDefault` — `TaqwaTabBar(Tab.PRAYER, {}, Modifier.testTag("bar"))` in a 400 dp box: height 61 dp (hairline + 60).
7. `theTabBarGrowsToItsLabelsWhenTheyWrap` — at 2f in a 240 dp box: height > 61 dp, and each label's layout has no `didOverflowHeight`.
8. `aRowsValueStaysOnTheLabelsLineAtTheDefault` — `TaqwaRow("Calculation method", value = "Muslim World League, Fajr 18° and Isha 17°", onClick = {})` in 320 dp: the value's centre y lies within the label's bounds, and its layout `isLineEllipsized(0)` is true (as today: a cut by design).
9. `aRowsValueCutByDesignIsTodaysBelowTheAuditsThreshold` — the same row at 1.15 and at 1.3: the value's centre y within the label's bounds and `isLineEllipsized(0)` true, the row's height and the value's bounds equal to today's at the same scale (pin them on the unchanged code first, Characterization). Also `TaqwaRow("City", value = "Tripoli")` at 1.3, whose value fits: on the label's line, not ellipsized, as today.
10. `aRowsValueTakesItsOwnLineFromTheAuditsThreshold` — the Calculation method row at 1.5 and at 2f: the value's top ≥ the label's bottom, and `isLineEllipsized(0)` is false.
11. `theBackToAyahPillIsThirtyTwoDpAtTheDefaultAndGrowsAtTwice` — `BackToAyahPill(153, {})`: 32 dp at 1f; at 2f taller and its text has no `didOverflowHeight`.
Run → FAIL on 3, 7, 10 and 11. The others pass on today's code and must still pass after Step 4: they are what "only where cut", "a design cut waits for the threshold" and "never past the room" mean. The monogram's letter is not read through the tree (Task 4 cleared its semantics): `drawnLetterSize` is Step 2b's test, its cap is Step 1's ink measurement, and the 200 % screenshot in Task 11 is the device evidence.

- [ ] **Step 4: Implement**
- `CountdownRing`: add a trailing `room: Dp = diameter` and replace the `Box(modifier.size(diameter).then(…semantics…), contentAlignment = Center) { RingArc(…); Column { … } }` with `RingBox(base = diameter, room = room, modifier = modifier.then(<the same semantics>), ring = { d -> RingArc(progress = progress, diameter = d) }) { <the three Texts, unchanged, as direct children> }`. The countdown's `fontSize = 36.sp * (diameter / CountdownRingSize)` keeps using `diameter`.
- `PrayerScreen.Countdown`: gains `room: Dp = diameter` and passes it on; the upright `PortraitBody` calls it with `room = Dp.Infinity` (its page scrolls, so the row's width is the room); the sideways call stays as it is, so its ring, shrunk for the pane's height, never grows.
- `TasbeehScreen.Counter`: the same, `RingBox(base = diameter, room = Dp.Infinity, ring = { d -> RingArc(progress = progress, diameter = d, ticks = state.partEnds) }) { <the three Texts> }`; its room is what `CounterStack` offers it.
- `CounterStack`: at font scale 1, today's `Column`, untouched. Above it, the same children in a `Layout` of its own:
```kotlin
    // Above the default text size (spec §7): the same blocks and gaps, centred as Arrangement.Center
    // centres them, but the ring is offered only the height the other blocks leave (never less than
    // its base), so a grown ring cannot push the dhikr off the top or the hint off the bottom. Both
    // bodies give the stack a bounded height (it fills its counting surface).
    Layout(
        content = {
            DhikrBlock(state.preset.parts[state.currentPart].dhikr, Modifier.padding(horizontal = 24.dp))
            Counter(state, progress, scale, diameter)
            /* the part reminder's Box, as today */
            /* the hint's Box, as today */
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gaps = listOf(28.dp, 20.dp, 12.dp).map { it.roundToPx() }
        val (dhikr, reminder, hint) = listOf(measurables[0], measurables[2], measurables[3]).map { it.measure(loose) }
        val spare = constraints.maxHeight - dhikr.height - reminder.height - hint.height - gaps.sum()
        val ring = measurables[1].measure(loose.copy(maxHeight = maxOf(spare, diameter.roundToPx())))
        val stack = listOf(dhikr, ring, reminder, hint)
        val total = stack.sumOf { it.height } + gaps.sum()
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = ((constraints.maxHeight - total) / 2f).roundToInt()
            stack.forEachIndexed { i, p ->
                p.place(((constraints.maxWidth - p.width) / 2f).roundToInt(), y)
                y += p.height + (gaps.getOrNull(i) ?: 0)
            }
        }
    }
```
  When the other blocks already leave less than the base, the ring is its base and the stack overflows as today's `Column` does at that size.
- `TaqwaTabBar.kt:152`: `.height(BarHeight)` → `.heightIn(min = BarHeight).height(IntrinsicSize.Min)`, with the comment `TaqwaSegmented` carries for the same pattern.
- `TaqwaRow`'s measure policy, after `valueGap`:
```kotlin
        // From the audit's 150 %, a value that would be cut on the label's line gets a line of its
        // own under the label (spec §7). Not from 101 %: this trigger is already true at 100 % for a
        // value cut by design (LABEL_MIN_SHARE), and the row cannot tell that cut from one large
        // text makes, so below the threshold the old measuring runs unchanged, ellipsis and all.
        val stacked = fontScale >= VALUE_OWN_LINE_FROM_SCALE && valueMeasurable != null &&
            labelWanted + valueGap + valueWanted > available
        if (stacked) {
            val labelPlaceable = labelMeasurable.measure(Constraints(maxWidth = available))
            val valuePlaceable = valueMeasurable!!.measure(Constraints(maxWidth = available))
            val gapPx = RowSubtitleGap.roundToPx()
            val textHeight = labelPlaceable.height + gapPx + valuePlaceable.height
            val height = max(constraints.minHeight, max(textHeight, trailingPlaceable?.height ?: 0))
            return@Layout layout(width, height) {
                val top = (height - textHeight) / 2
                labelPlaceable.placeRelative(0, top)
                valuePlaceable.placeRelative(0, top + labelPlaceable.height + gapPx)
                trailingPlaceable?.placeRelative(width - trailingPlaceable.width, (height - trailingPlaceable.height) / 2)
            }
        }
```
  with `val fontScale = LocalDensity.current.fontScale` read in the composable, `private const val VALUE_OWN_LINE_FROM_SCALE = 1.5f` beside `LABEL_MIN_SHARE` (its KDoc: the audit's "At 150% and above, put the value on its own line under the label"; owner question 10), and the value `Text`'s `maxLines = if (fontScale >= VALUE_OWN_LINE_FROM_SCALE) 3 else 1`, the same gate, so that from 101 to 149 % a cut value is still one ellipsized line, as today.
- `RecitationUi.kt`: `fontSize = monogramSize(size)` becomes
```kotlin
            // Today's size, half the disc in sp, until the letter's ink would leave the disc
            // (spec §7, "Letters inside drawings"); then it stops. Equal to today's at 100 %.
            fontSize = with(LocalDensity.current) {
                val nominal = size * 0.5f
                drawnLetterSize(nominal, nominal.value.sp.toDp(), size * MONOGRAM_LETTER_CAP).toSp()
            },
```
  and `monogramSize` goes, its KDoc moved to the line. At font scale 1 `nominal.value.sp.toDp()` is `nominal`, so the letter is today's; above it the letter is today's `(size × 0.5).sp` until the cap. Not `(size * 0.5f).toSp()`, which equals today's at 100 % but is smaller than today's for every large-text user from 101 %.
- `PlayerBar.kt:630`: `.height(32.dp)` → `.heightIn(min = 32.dp)`.
Run → PASS; `scripts/test.sh` green (`TaqwaSegmentedTest`, `PrayerSpeechTest`, `AdhkarScreenTest` unchanged).

- [ ] **Step 5: Commit** — subject `design: rings, the tab bar, row values and the monogram make room for large text`, body: audit vm-ring, vm-tabbar, vm-settings-values, vm-graphic-text (monogram); "every rule is the old size at 100 %, pinned by the new tests; a ring grows only where today's text crosses its stroke, measured line by line and characterized at 1.15 and 1.3, and never past the room its caller gives; a row's value takes its own line from 150 %, the audit's threshold, since a value cut by design at 100 % cannot be told from one large text cuts; the monogram's letter grows as today until its ink would leave the disc, measured on the ink".

---

### Task 7: Large text — the screens

Spec §7.

**Files:**
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/quran/ReaderHeader.kt:98-107`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/quran/QuranRootScreen.kt:643-651`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/settings/RecitationDownloadsScreen.kt:155`
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/tasbeeh/TasbeehScreen.kt:497-506` (hint), `:612-640` (`PartReminder`)
- Modify: `shared/src/commonMain/kotlin/world/taqwa/app/feature/prayer/PrayerScreen.kt:276-283`, `:726-754`
- Create: `shared/src/iosTest/kotlin/world/taqwa/app/feature/LargeTextScreensTest.kt`

**Collides with:** nobody.

- [ ] **Step 1: Write the failing layout test** — `LargeTextScreensTest.kt` (font scale 1 and 2, as Task 6):
1. `theReaderTitleIsOneLineAtTheDefault` / `andWholeAtTwiceTheSize` — `ReaderHeader(title = "Al-Mumtahanah", caption = "Juz 28 · Page 549", …)` in 360 dp: at 1f title `lineCount == 1`; at 2f no `didOverflowHeight` and `lineCount <= 2`.
2. `theSurahNumberIsAThirtyDpCircleAtTheDefault` / `andWhileItsNumberFitsTheBorder` / `andHoldsItsNumberAtTwice` — the surah row for 114 (make `SurahRow` `internal` if needed; reach its texts with `useUnmergedTree = true`, since the row merges them), with `LocalTextStyle provides TaqwaTypography().bodyLarge` as the app's `MaterialTheme` gives it: at 1f the name's start is the row's start + 14 + 30 + 12 dp (padding, circle, gap), pinned; at 1.15, or the largest scale at which Task 6 Step 1 measured "114" no wider than 28 dp, the same 30 dp; at 2f the name starts further in, the number's layout has one line, and the number's bounds are centred in a square of width (name start − 14 − 12 dp) at least 30 dp.
3. `theDownloadsNumberColumnIsFortyDpAtTheDefault` / `andHoldsOneHundredAndFourteenAtTwice` — 40 dp at 1f (the name's left edge 16 + 40 from the row's start); at 2f "114" has `lineCount == 1`.
4. `theTasbeehHintAndPartLineAreWholeAtTwiceTheSize` — make `PartReminder` and a new `TasbeehHint(visible: Boolean)` (`:497-506` extracted, unchanged) `internal`; at 1f the hint box is 28 dp and the part line one row; at 2f in 320 dp neither text overflows.
5. `noLocationCentresAsBeforeAtTheDefault` — `PrayerScreen(PrayerUiState.NeedsLocation, …)` in 400 × 800: pin the title's top and the link's bottom (Characterization), and no node has `VerticalScrollAxisRange`: at 100 % there is no scroll container to take a drag.
6. `noLocationScrollsToItsLinkAtTwiceTheSizeSideways` — in 800 × 360 at 2f: `onNodeWithText(getString(Res.string.prayer_location_settings)).performScrollTo().assertIsDisplayed()`. (RED today: no scrollable parent.)
7. `prayerSidewaysTheRingPaneScrollsAtTwiceTheSize` — Ready state in 800 × 360 at 2f: the city's node can `performScrollTo()` within the ring pane; at 1f pin the ring's top (Characterization), and exactly one node has `VerticalScrollAxisRange`, the timeline pane's, as today.
8. `theQuranSwitchKeepsItsThreeLabelsWholeAtTwiceTheSize` — `TaqwaSegmented(<getString of quran_tab_surah, quran_tab_juz, quran_tab_bookmarks>, 0, {})` in a 328 dp box at 2f: each label's layout has no `didOverflowHeight` and no label's bounds pass the switch's right edge. If this passes on today's code, keep it as a regression test and change nothing; if it fails, give each option `Modifier.weight(1f)` only when `fontScale > 1f`.
Run → FAIL where expected.

- [ ] **Step 2: Implement**
- `ReaderHeader`: `val lines = if (LocalDensity.current.fontScale > 1f) 2 else 1`; `maxLines = lines` on both title branches and on the caption.
- `QuranRootScreen` surah number: replace `Modifier.size(30.dp).border(1.dp, colors.hairline, CircleShape)` with
```kotlin
            if (LocalDensity.current.fontScale > 1f) {
                // Above the default size (spec §7): today's 30 dp box until the number, on one line, is
                // wider than the circle's inside (28 dp: 30 less the border on both sides), where
                // today's digits start to run onto the border; past that a square, so still a circle,
                // whose inside holds the number's width and its 12 sp font size. Not the number's line
                // box: it inherits bodyLarge's line height, and its corners would leave the circle long
                // before a digit reaches the border.
                Modifier.border(1.dp, colors.hairline, CircleShape).layout { measurable, _ ->
                    val box = 30.dp.roundToPx()
                    if (measurable.maxIntrinsicWidth(Constraints.Infinity) <= 28.dp.roundToPx()) {
                        val number = measurable.measure(Constraints(maxWidth = box, maxHeight = box))
                        layout(box, box) {
                            number.place(((box - number.width) / 2f).roundToInt(), ((box - number.height) / 2f).roundToInt())
                        }
                    } else {
                        val number = measurable.measure(Constraints())
                        val side = max(box, ceil(hypot(number.width.toFloat(), 12.sp.toPx())).toInt() + 2.dp.roundToPx())
                        layout(side, side) { number.place((side - number.width) / 2, (side - number.height) / 2) }
                    }
                }
            } else {
                Modifier.size(30.dp).border(1.dp, colors.hairline, CircleShape)
            },
```
  The previous draft grew the circle by the `hypot` of the number's measured box from any font scale above 1; that box carries the inherited line height, so the circle would have grown at sizes where no digit is near the border (spec §7).
- `RecitationDownloadsScreen`: `val numberColumn = if (fontScale > 1f) max(40.dp, <measured width of format.localizedDigits(114) in TaqwaText.caption with rememberTextMeasurer> + 6.dp) else 40.dp`, used for every row (computed once in the screen, passed to `SurahRow`).
- `TasbeehHint`: `Box(Modifier.height(28.dp)…)` → `Box(Modifier.heightIn(min = 28.dp)…)`.
- `PartReminder`: above font scale 1, the same children inside `FlowRow(horizontalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically)`; at 1, today's `Row`, untouched.
- `PrayerScreen.LandscapeBody` ring pane and `NeedsLocationBody`: `if (LocalDensity.current.fontScale > 1f) { <the scrolling form> } else { <today's Column, untouched> }`, with the column's children in one local `ColumnScope` lambda that both forms call, so they are written once. At font scale 1 there is no scroll container at all: a scroll whose content fits still takes a vertical drag and hands it to Android's stretch or iOS's rubber band, which would be new touch behaviour at default settings (spec, "The owner's rules"). The scrolling form wraps in a `BoxWithConstraints` that takes the modifiers placing the pane, those before `fillMaxHeight()`/`fillMaxSize()` (the ring pane's `weight(1f)`; the no-location screen's `fillMaxSize().windowInsetsPadding(…safeDrawing)`), and fills its room; the `Column` inside takes `Modifier.verticalScroll(rememberScrollState(), overscrollEffect = null).heightIn(min = maxHeight)` followed by the rest of its old modifiers in their order (`contentWidth()`, the padding; the ring pane keeps Task 5's `isTraversalGroup`), and keeps `verticalArrangement = Arrangement.Center`. `overscrollEffect = null` (`Scroll.kt:277`) is what keeps a column that still fits, at 110 % say, from stretching or bouncing under a drag.
Run → PASS; `scripts/test.sh` green.

- [ ] **Step 3: Commit** — subject `screens: the reader title, the surah numbers, the tasbeeh lines and the no-location screen stay whole at large text`, body naming vm-reader-title, vm-lists, vm-tasbeeh-size, vm-landscape, vm-segmented-size, and "at 100 % each is pinned to its old size; the two panes scroll only above it, with no overscroll, so a drag at 100 % moves nothing; the surah circle grows only once its number would run onto the border".

---

### Task 8: The player bar grows with its text (waits for Dev 1)

Spec §3 (large text).

**Collides with:** Dev 1 — `App.kt` (the bar host `:344-361` and `barSpace` `:319`), and the space it hands `ReaderRoute`/`MushafRoute` for Dev 1's `ReaderScreen` and `MushafScreen`. **Waits for** Dev 1's `App.kt` (openPlaying, lifecycle, ReturnsToFront, LaunchRequests) and reading-screen work to reach main. Then rebase and rewrite this brief against main; the steps below are the design.

**Files:** `PlayerBar.kt` (`:259`, `:317`, a new `onHeightChanged: (Dp) -> Unit = {}`), `RecitationUi.kt` (a pure `barClearance`), `App.kt` (`barSpace`), `shared/src/commonTest/kotlin/world/taqwa/app/feature/recitation/BarClearanceTest.kt`, `shared/src/iosTest/kotlin/world/taqwa/app/feature/recitation/PlayerBarLargeTextTest.kt`; and, carried from Task 1, Dev 1's `DownloadSheet.kt:270`: the download button's track `colors.hairline` → `colors.track` (spec §4), the same colour at default settings, so that under the phone's contrast setting its 30 % amber fill still shows on it.

Two things keep 100 % exact (spec §3), and the previous draft had neither. On a pushed screen the bar pads for the gesture area itself (`TaqwaTabBar.kt:72-86`, `PlayerBar.kt:222-225`) while the reader and the Mushaf pad for it on their own (`safeDrawing`), so a measurement taken outside the insets padding would carry the 24-48 dp inset into their clearance; the iOS harness has zero insets, so no test there can see it. And even measured inside it, the rows round one by one: at density 2.75 they are 3 + 72 + 154 = 229 px, where 83 dp rounds to 228, so `maxOf(playerBarHeight(bar), measured)` would move the clearance by a pixel at default settings, which can move the Mushaf's `fitToHeight`.

- [ ] **Step 1: Write the failing tests** — `BarClearanceTest` (commonTest), for `barClearance(bar: BarState?, measured: Dp, fontScale: Float): Dp`: `barClearance(null, 120.dp, 2f) == 0.dp`; at `fontScale = 1f` it is `playerBarHeight(bar)` exactly whatever is measured (`83.27.dp`, the 229 px case at density 2.75, gives `83.dp`; with `incoming`, `109.dp`; `0.dp` measured, before the first measurement, gives `83.dp`); at `1.3f` it is the larger (`131.dp` measured gives `131.dp`; `80.dp` gives `83.dp`). `PlayerBarLargeTextTest`: `PlayerBar` (Task 3's scene) tagged: 83 dp tall at 1f, 109 dp with `incoming` set; at 2f taller than 83, and the surah name's and the ayah caption's layouts have no `didOverflowHeight`; `onHeightChanged` reports the bar's measured height in dp.
- [ ] **Step 2: Implement** — `.height(ClockRow)` → `.heightIn(min = ClockRow)`; `.height(TransportRow)` → `.heightIn(min = TransportRow)`. The outer `Column`'s modifier chain gains `.onSizeChanged { onHeightChanged(with(density) { it.height.toDp() }) }` **after** `.windowInsetsPadding(…)` (and after the `pointerInput`), with a comment saying why: there it measures the hairline, the strip and the rows, never the gesture-area inset the reading screens already pad for. In `RecitationUi.kt`:
```kotlin
/**
 * The clearance the reading screens keep under the player bar (accessibility round 2, spec §3): the
 * bar's design height at the default text size, whatever was measured, because the rows round one by
 * one and would move it by a pixel; above it, the bar's measured height when that is larger.
 */
fun barClearance(bar: BarState?, measured: Dp, fontScale: Float): Dp = when {
    bar == null -> 0.dp
    fontScale <= 1f -> playerBarHeight(bar)
    else -> maxOf(playerBarHeight(bar), measured)
}
```
  In `App.kt`: `var measuredBar by remember { mutableStateOf(0.dp) }`, `val barSpace = barClearance(bar, measuredBar, LocalDensity.current.fontScale)`, and `PlayerBar(…, onHeightChanged = { measuredBar = it })`. At 100 % `barSpace` is `playerBarHeight(bar)` itself, the old 83 / 109 dp.
- [ ] **Step 3: Run** `scripts/test.sh`, `:androidApp:assembleDebug`, `scripts/ios-build.sh`; **commit** `player bar: the bar grows with its text, and the reader keeps it clear` (audit vm-player-bar; the body says the height is measured inside the insets padding and used only above font scale 1, so the clearance at 100 % is the old 83 / 109 dp to the pixel, and that the download sheet's button now reads the track token Task 1 gave the other progress tracks). The inset half has no harness test; it is Task 11's device check.

---

### Task 9: The Qibla says which way to turn (waits for Dev 2)

Spec §2.

**Collides with:** Dev 2 — the Qibla screen (`QiblaScreen.kt`, `QiblaDial.kt`, `QiblaViewModel.kt`, `QiblaMiniDial.kt`; B20 NoSensor readout, B21 keep the screen on, B40 alignment hysteresis enter 5 exit 7, B41 no needle at low accuracy). **Waits for** Dev 2's Qibla PR to reach main. Then rebase and rewrite this brief against main: guidance must use Dev 2's `Aligned` state (its 5°/7° hysteresis), never a threshold of its own.

**Files:** Create `shared/src/commonMain/kotlin/world/taqwa/app/feature/qibla/QiblaGuidance.kt`, `shared/src/commonTest/kotlin/world/taqwa/app/feature/qibla/QiblaGuidanceTest.kt`, `shared/src/iosTest/kotlin/world/taqwa/app/feature/qibla/QiblaSemanticsTest.kt`; modify `QiblaViewModel.kt`, `QiblaScreen.kt`, `QiblaDial.kt`, `QiblaMiniDial.kt`, 8 × `strings.xml` (plurals `qibla_a11y_turn_right`, `qibla_a11y_turn_left`).

- [ ] **Step 1: The rule, test first** — `QiblaGuidanceTest.kt`:
  - `of(28.0) == Guidance(RIGHT, 30)`, `of(-44.0) == Guidance(LEFT, 45)`, `of(6.0) == Guidance(RIGHT, 15)`, `of(179.9) == Guidance(RIGHT, 180)`, `of(-179.9) == Guidance(LEFT, 180)`.
  - Tracker, on virtual milliseconds: the first `update(0, 31.0)` is `RIGHT 30`; `update(100, 34.0)` and `update(200, 27.0)` stay `RIGHT 30`; `update(500, 46.0)` stays `RIGHT 30` (inside 1 500 ms) and `update(1_600, 46.0)` is `RIGHT 45`; from `RIGHT 45`, `update(3_200, 36.0)` stays (|36 − 45| ≤ 10.5) and `update(3_300, 33.0)` is `RIGHT 30`; `update(t, null)` is null and the next non-null update speaks at once; a sign change after the interval turns `LEFT`.
  Run → FAIL. Implement:
```kotlin
internal enum class Turn { LEFT, RIGHT }
internal data class Guidance(val turn: Turn, val degrees: Int)

/** Which way to turn, in 15° steps (spec §2): from QiblaMath.angleDelta(heading, bearing), positive = clockwise = right. */
internal object QiblaGuidance {
    const val STEP = 15
    fun of(delta: Double): Guidance =
        Guidance(if (delta >= 0) Turn.RIGHT else Turn.LEFT, ((abs(delta) / STEP).roundToInt() * STEP).coerceIn(STEP, 180))
}

/**
 * The guidance being spoken: it changes only when the delta is more than 3° past its step's edge,
 * and at most once every 1 500 ms, so a hand that wobbles is not narrated (spec §2). Null while there
 * is no direction to give; the next direction after that is spoken at once.
 */
internal class QiblaGuidanceTracker {
    private var spoken: Guidance? = null
    private var spokenAt = 0L

    fun update(nowMillis: Long, delta: Double?): Guidance? {
        if (delta == null) { spoken = null; return null }
        val candidate = QiblaGuidance.of(delta)
        val current = spoken
        val take = when {
            current == null -> true
            candidate == current -> false
            nowMillis - spokenAt < MIN_INTERVAL_MS -> false
            candidate.turn != current.turn -> true
            else -> abs(abs(delta) - current.degrees) > QiblaGuidance.STEP / 2.0 + MARGIN_DEGREES
        }
        if (take) { spoken = candidate; spokenAt = nowMillis }
        return spoken
    }

    private companion object {
        const val MIN_INTERVAL_MS = 1_500L
        const val MARGIN_DEGREES = 3.0
    }
}
```
- [ ] **Step 2: The view model** — `QiblaUiState.Searching` gains `val guidance: Guidance? = null`; the view model owns a `QiblaGuidanceTracker` and an injectable `nowMillis: () -> Long` (default a monotonic clock), feeds it `QiblaMath.angleDelta(smoothed, bearing)` in `Searching` and `null` in every other state, and resets it with the filter on each `collectWhileActive`. Extend `QiblaViewModelTest` with a fake clock: a run of headings produces the expected `guidance` sequence.
- [ ] **Step 3: Strings** — the two plurals (spec "Strings"; Arabic `few` = the plural noun, every other category the singular); clean.
- [ ] **Step 4: Write the failing UI test** — `QiblaSemanticsTest.kt`, driving one composition through the states with a `mutableStateOf<QiblaUiState>` the test owns: `Searching(…, guidance = Guidance(RIGHT, 30))` → one node described `getPluralString(Res.plurals.qibla_a11y_turn_right, 30, format.localizedDigits(30))` with `LiveRegion = Polite`; `Aligned` → no node with either turn text, and the node with text `getString(Res.string.qibla_facing_qibla)` has `LiveRegion = Polite`; `LowAccuracy(CALIBRATION)` → the subtitle `qibla_needs_calibrating` is live and there is no turn node. **The live nodes are kept:** across Searching → Aligned → LowAccuracy → Searching, the subtitle's node and the dial's node each keep their `fetchSemanticsNode().id` (today each branch composes its own, so both are new nodes on every change, which Android's property-change events skip: `…DelegateCompat.android.kt:2518`), and the dial's node keeps `LiveRegion` with no description outside `Searching`. Large text: `LowAccuracy` at 2f in 360 × 640 → `onNodeWithText(getString(Res.string.qibla_calibration_help)).performScrollTo().assertIsDisplayed()`; at 1f in 400 × 800, pin the dial's top and the help's bottom (Characterization), and no node has `VerticalScrollAxisRange`.
- [ ] **Step 5: Implement** — first check the merged `QiblaDial` for remembered state: at 9e14db59 it remembers only a text measurer (`QiblaDial.kt:81`), so keeping its node across states draws nothing differently; if Dev 2's work added an animation or other remembered state, stop and report, because a kept node would carry it across states where today it restarts. Then:
  - **One `Subtitle` call site.** The `when` (`QiblaScreen.kt:90-114`) becomes an expression that chooses the subtitle's text, colour and weight; the one `Subtitle(text, colour, weight)` after it has `modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }`, so a state change changes the text of one node.
  - **One dial call site.** `if (state !is QiblaUiState.NoSensor) QiblaDial(heading, state.bearingDegrees, aligned, dimmed, needle, diameter = dialSize, description = guidance)` with the per-state values chosen as the branches choose them today (`QiblaScreen.kt:119-181`: heading 0 and dimmed in `LowAccuracy` and `BestEffort`, no needle in `BestEffort`), followed by a `when` with only the parts below the dial (the readout, the 12 dp spacer and figure of eight, the help). The dial is the first child of every branch that has one, so the column lays out exactly as before.
  - `QiblaDial` gains `description: String? = null`, and its `Canvas` modifier gains `.semantics { liveRegion = LiveRegionMode.Polite; if (description != null) contentDescription = description }`, always present; `QiblaScreen` passes the resolved plural in `Searching` only. (CMP posts nothing for a live node whose label goes away, `Accessibility.ios.kt:1594`, so the dial cannot speak over "Facing qibla".)
  - The column, above font scale 1 only: `Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), overscrollEffect = null).heightIn(min = maxHeight).contentWidth()` in place of `fillMaxSize().contentWidth()`, the weighted spacers unchanged; at font scale 1, today's `fillMaxSize().contentWidth()` column with no scroll container, so a drag at 100 % cannot stretch or bounce it, and `overscrollEffect = null` keeps a column that still fits above 100 % from moving under a drag (spec §2). Write the column's children once, in a local `ColumnScope` lambda both forms call.
  - **The letters, characterized first.** Before changing them, characterize on the merged code, as Task 6 Step 1 does the monogram, on the ink: in `QiblaSemanticsTest.kt`'s file (or a `QiblaLettersTest.kt` beside it), for the four cardinals of every language (`qibla_cardinal_north` … `_west` from each of the seven folders, written in as literals) in the dial's own style (`manropeFamily()`, SemiBold) at font sizes from 15 dp upwards in steps of 2.5 %, draw each alone into an `ImageBitmap` of the dial's size through `CanvasDrawScope`, at the place `drawCardinal` puts it (radius `r × LabelR`, its own angle), and read `toPixelMap()`: the largest size at which no pixel with alpha above 25 % lies at or beyond the tick ring's inner edge (`r × TickRingR` less half the tick stroke). Do the same for the mini dial's N at 7 dp upwards, against its `TICKS` ring, at its 52 dp. Each result, as a share of its dial's diameter, is `DIAL_LETTER_CAP` and `MINI_DIAL_N_CAP` (constants beside each drawing, with the letter that set them). Not a box, for the reason Task 6 Step 1 gives.
  - `QiblaDial.kt:85` `fontSize = 15.sp` → `with(LocalDensity.current) { drawnLetterSize(15.dp, 15.sp.toDp(), diameter * DIAL_LETTER_CAP).toSp() }`; `QiblaMiniDial.kt:46` `7.sp` → `with(LocalDensity.current) { drawnLetterSize(7.dp, 7.sp.toDp(), size * MINI_DIAL_N_CAP).toSp() }` (Task 6's `drawnLetterSize`). At font scale 1 each is today's size; above it, today's until its ink would reach the tick ring, and never below today's 100 % size, so a sideways dial too small for even that keeps today's letter. Not `15.dp.toSp()` / `7.dp.toSp()`, which equal today's at 100 % and are smaller than today's for every large-text user from 101 % (spec §2, §7), and would keep the 7 dp N unreadable for exactly the people who enlarged their text. Each size is computed in a small `@Composable internal fun` (`dialLetterSize(diameter: Dp): TextUnit`, `miniDialNorthSize(size: Dp): TextUnit`) that the drawing calls, so a test in the same file can read it under an overridden `LocalDensity`: at font scale 1 it is 15 sp and 7 sp, today's; at 1.3 it is today's 1.3 size or its cap, whichever is smaller (`drawnLetterSize`'s own cases are Task 6's). `QiblaDial.kt:91` `val dark = colors == DarkColors` → `val dark = LocalTaqwaDark.current` (and drop the `DarkColors` import).
- [ ] **Step 6: Run and commit** — `scripts/check-strings.sh`, `scripts/test.sh`, both builds; subject `qibla: the compass says which way to turn, and that you face the qibla`, body naming sr-qibla, vm-qibla-text, vm-graphic-text (the letters grow as today until their ink would reach the tick ring, measured on the ink, and are never smaller than today's), and the high-contrast dark fix carried from Task 1.

---

### Task 10: The widgets say one sentence (waits for Dev 2)

Spec §6.

**Collides with:** Dev 2 — the widgets (`TaqwaGlanceWidget.kt`, `TaqwaWidgetViews.swift`, `TaqwaAyahWidget.swift`) and `:widgetcore` (B16 iOS countdown label, B35 ring, B36 minute digit, B37 short Arabic names). **Waits for** Dev 2's widget branch to reach main, and builds on its derived `countdownMinutes: Int64?` (nil = no honest countdown). Rebase and rewrite this brief against main first.

**Files:** Create `widgetcore/src/commonMain/kotlin/world/taqwa/app/widget/PrayerWidgetSpeech.kt`, `widgetcore/src/commonTest/kotlin/world/taqwa/app/widget/PrayerWidgetSpeechTest.kt`; modify `TaqwaGlanceWidget.kt` (`WidgetCard` `:416-433`, the fit `:126-180`), `TaqwaWidgetViews.swift` (every family's root), `WidgetPalette.kt` (high-contrast variants), Android `values*/strings.xml` ×7, iOS `*.lproj/Localizable.strings` ×7.

- [ ] **Step 1: The sentence, test first** — `PrayerWidgetSpeechTest`:
  - `fill("%1$s in %2$s, at %3$s", "Dhuhr", "1 hour, 5 minutes", "13:42") == "Dhuhr in 1 hour, 5 minutes, at 13:42"`, and the same with `%1$@`-style placeholders (iOS templates). In Kotlin source the dollar must be escaped: `"%1\$s"`.
  - `sentence(name = "Dhuhr", clock = "13:42", remainingMinutes = null, …) == "Dhuhr, 13:42"`; with 0 → the soon template; with 65 → `parts(65) == Parts(1, 5)` and the template filled with the caller's duration.
  - `withRows(sentence, rows)` joins `"Fajr, 5:10"`-style rows after the sentence with ". ".
  Implement `PrayerWidgetSpeech` (an `object`, Compose-free like `AyahWidgetSpeech`; `NoComposeOnClasspathTest` must stay green) with `parts`, `fill` (replaces `%n$s` and `%n$@`), `sentence` and `withRows`.
- [ ] **Step 2: Strings** — Android `widget_prayer_a11y_countdown`, `widget_prayer_a11y_countdown_soon` (seven folders) and iOS `prayer_widget_a11y_countdown`, `prayer_widget_a11y_countdown_soon` (seven `.lproj`), each copied byte for byte from the same language's Compose `prayer_a11y_countdown` / `_soon`, `%n$s` → `%n$@` on iOS.
- [ ] **Step 3: Android** — in `TaqwaWidgetContent`, build the sentence (duration from `android.icu.text.MeasureFormat.getInstance(ULocale.forLanguageTag(render.languageTag), MeasureFormat.FormatWidth.WIDE).formatMeasures(…hours, minutes…)`, omitting a zero part) and pass it to `WidgetCard`, whose root gains `GlanceModifier.semantics { contentDescription = sentence }`; the two-column card adds its rows. The fit: every size decision that assumes text at 100 % takes the phone's scale (`context.resources.configuration.fontScale` through `TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`) and falls back to the next simpler card when the scaled text does not fit; at font scale 1 every decision is today's — test the decision function in `androidHostTest` at 1.0 (today's choices, pinned) and 2.0.
- [ ] **Step 4: iOS** — every family's root view: `.accessibilityElement(children: .ignore).accessibilityLabel(<sentence>)`, the duration from `DateComponentsFormatter` (`.full`, `[.hour, .minute]`, `calendar.locale = Locale(identifier: entry.languageTag)`); the rectangular lock screen adds the "then" line.
- [ ] **Step 5: Widget high contrast** — `WidgetPalette` gains high-contrast variants (spec §6 values); Android chooses them in `provideGlance` from the same two settings as Task 1 (read at each redraw); iOS from `@Environment(\.colorSchemeContrast) == .increased`. `WidgetPaletteTest` pins today's palettes byte for byte and holds the variants to 4.5 : 1 text, 3 : 1 edges.
- [ ] **Step 6: Run and commit** — `scripts/check-strings.sh`, `scripts/test.sh`, `:androidApp:assembleDebug`, `scripts/ios-build.sh` (the appex stays under 15 MB); subject `widgets: each prayer widget is one sentence, and the Android cards fit large text`, body naming pl-prayer-widgets-android, pl-prayer-widgets-ios, pl-widget-fit, pl-widget-contrast.

---

### Task 11: Devices, the listening checklist, the build log (controller only)

**Files:** `docs/BUILD-LOG.md` (append); scratchpad only for dumps and screenshots.

- [ ] **Step 1: Android, a throwaway emulator** — `emulator -avd Pixel_8_Pro -port 5558 -no-window -gpu swiftshader_indirect -no-snapshot -read-only -no-audio`, adb only as `-s emulator-5558`, stopped with `emu kill`. Builds: 9e14db59 (before) and this branch (after).
  - At font scale 1.0 and default contrast, pixel-compare (round 1's method: per-pixel luminance, threshold 8, status bar masked, live regions such as the countdown digits masked) Prayer upright and sideways, no-location, Settings, Notifications, Appearance, Prayer times, Manual adjustments, the downloads list, the Quran root and a search, the reader with the player bar, the Mushaf, the tasbeeh upright and sideways, the reading sheet. Every pair must be identical.
  - At font scale 2.0: screenshots of the same, each previously cut text whole. At 1.3, against 9e14db59 at 1.3: Settings (a value cut by design, such as Calculation method on the emulator's width, still on its label's line with its "…", as the audit's threshold is 1.5), the reciter picker's monograms and the Prayer card's mini dial (letters no smaller than before; pixel-identical where the characterization found the ink inside its drawing at 1.3).
  - **A drag at 100 % moves nothing.** At font scale 1.0, on Prayer sideways (the ring pane), the no-location screen (upright and sideways) and Qibla: `adb -s emulator-5558 shell input swipe <x> <y1> <x> <y2> 600` slowly up and then down across the column, a screenshot taken mid-swipe (`input motionevent DOWN` / `MOVE` without `UP`, then `screencap`, then `UP`) compared with one at rest: identical, no stretch. The same at font scale 1.15, where those columns still fit and now sit in a scroll with `overscrollEffect = null`. On the iOS simulator, the same drag with the pointer on Qibla and the no-location screen: no rubber band.
  - **The bar's clearance at 100 %.** With gesture navigation (a 24-48 dp inset at the bottom) and the player bar showing, the reader's last ayah and the Mushaf page sit exactly as at 9e14db59 (pixel comparison of the reader scrolled to a surah's end and of a Mushaf page), so the measured height carries no inset and is not used at font scale 1.
  - High contrast: `settings put secure high_text_contrast_enabled 1` and the contrast level (Settings › Accessibility › Color and motion › Color contrast; if adb is wanted, try `settings put secure contrast_level 1.0` and confirm by reading `cmd uimode` or the app) → the high-contrast palette, light and dark, with the rings', the seek line's, the continue-reading bar's and the slider's fill still clear on their track (the track keeps today's hairline); both off → the default palette back.
  - uiautomator dumps and the emulator's TalkBack 16 (`ttsOutput` in logcat) for: the tasbeeh surface ("SubhanAllah", "13 of 100" after a double-tap, and the double-tap's "Count" label; "SubhanAllah, round 3" on focus in a later round), a part's end, the round's end and the rollover a second later (is "100 of 100. Round complete" cut, is "Round complete. 0 of 100, round 2" heard whole, and is the surface's new name, which changes in the same sync, spoken as well); a chip ("Radio button" in the dump's class); the player bar's place (its "go to the ayah being recited" label) and seek, and swipes on the seek, up and down, from a minute whose next minute starts inside an ayah (each swipe moves the spoken minute by one and never restarts the same ayah twice; is the new minute read after the swipe); the mode switch; the "Aa" button, the primary buttons, the text links and the downloads' Delete (each "Button" in the dump's class, which TalkBack says; before this round they were `android.view.View`); the search results (the first count of a new query, which comes to a live node that was already there; the field still reachable by swiping while results show; the count a stop of its own after it); the slider; an adjustment row with a volume-key step; a plain row (City, one stop); the downloads row ("36, Ya-Sin, 6.1 MB", then "Delete Ya-Sin, 6.1 MB, Button"); Qibla (the emulator has a virtual compass: turn it, hear the guidance once a step and "Facing qibla", and leaving alignment, whether both the subtitle and the first guidance are spoken, and in which order); a prayer widget placed on the launcher.
- [ ] **Step 2: iOS simulator** — a dedicated simulator; the accessibility-tree dumper of round 1 (kept out of the repository); `xcrun simctl ui <udid> increase_contrast enabled` for the palette; the largest content size after a relaunch for the rings, the tab bar and the Qibla text.
- [ ] **Step 2b: The listening checklist (the merge waits for it)** — on the owner's phones, with his OK: VoiceOver on the tasbeeh (is the 1 dp announcer heard after each double-tap, is it cut off by VoiceOver's own speech, is it heard when the screen opens, and the rollover a second after the hundredth count: is the completion heard whole, and is its repetition grating where the first sentence finishes), the Qibla (guidance every step and no more, alignment once, leaving alignment), a search's first count (and the field reachable by swiping while results show, which on the draft's design it would not have been), the seek line (one swipe one minute, up and down, never the end, never the same ayah again), an adjustment row (swipe up/down), the mode switch ("on"), the widgets (one element each); TalkBack on the same, plus whether it speaks the tasbeeh's state change on every double-tap (spec Risks) and whether "Edit dhikr" is in its actions menu.
- [ ] **Step 3: The build log** — a section "Accessibility round 2" in the file's own voice: the rules, what each task did with its commits, what was verified where, what was not, the strings for review (spec "Strings"), the owner questions still open, and what is left (spec "Not in this round").
- [ ] **Step 4: Final checks and the report** — `scripts/check-strings.sh && scripts/test.sh && git status --short`; the report to Mohamed with the evidence, the strings per language, and the offer to merge (squashed, no Co-Authored-By) after the listening checklist.
