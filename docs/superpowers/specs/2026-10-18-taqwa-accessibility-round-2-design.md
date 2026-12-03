# Accessibility round 2 — design

18 October 2026. Branch `a11y-round-2` off `release-1.1.0` 9e14db59, which already holds round 1
(main 7e9fc11a, "accessibility: round 1, controls that name themselves and a Quran only the
reciters voice"). Sources: the 27 September audit (80 findings, written against main 7e6d591, so
its line numbers are stale), round 1's spec, plan and ledger, the bug hunt's verdicts
(`apps/Taqwa-bughunt/verification.md`), and the Compose Multiplatform 1.12.1, androidx Compose
1.12.1 and Glance 1.1.1 sources in `~/.gradle/caches`. Every finding below was re-read against
the code at 9e14db59, and every line number here is from that commit.

Round 2 is items 6 to 12 of the owner's ranked list: tasbeeh, Qibla, the player bar, phone-driven
high contrast, small labels, widget sentences and large-text clipping. The list's exact wording is
not in the repository; the mapping of each item to audit findings in the scope table is this
document's, and is the first thing the owner is asked to confirm.

## The owner's rules, and how each change keeps them

1. **Nothing visible changes at default settings.** Allowed: semantics-only work; work gated on
   the phone's own setting (iOS Increase Contrast and Bold Text, Android contrast level and
   high-contrast text); fixes that show only where large text is clipped today. Not allowed: new
   default colours, new visible controls, changed touch behaviour.
2. **The Quran is never voiced by TTS or a screen reader**, only by the app's reciters. Surah names
   and dhikr stay readable.

Every change in this round is one of four kinds, and each kind carries its own proof that the
default UI cannot move:

- **Semantics** (`semantics`, `clearAndSetSemantics`, `stateDescription`, `liveRegion`, roles,
  custom actions, traversal groups). Semantics never draw and never take pointer input. The label
  of a `clickable`'s action is the `clickable`'s own `onClickLabel`, so a double-tap runs the very
  lambda a tap runs. A semantic `onClick` is never placed after a `clickable` on the same node:
  Compose applies a node's modifiers tail to head (`LayoutNode.kt:468-483`), so the `clickable`'s
  `applySemantics` runs last and overwrites it with `label = onClickLabel` (`Clickable.kt:2009-2019`).
  Placed before the `clickable`, as round 1's switch rows place theirs (`TaqwaCard.kt:194-195`), it
  wins. Two shapes of node are needed for what a screen reader hears, and neither changes layout:
  a role is heard on Android only on a node with no semantics children
  (`…DelegateCompat.android.kt:631`), so a button that holds its label in a `Text` is cleared
  after its `clickable` and given the label itself (§5, "Buttons say button"); and a live region
  is a node of its own with no children (§1, §5), because on a node with children CMP can make
  the node one VoiceOver element and its children unreachable.
- **Phone-gated colour.** The two high-contrast palettes are chosen only while the phone reports
  Increase Contrast (iOS), a contrast level above standard (Android 14+) or high-contrast text
  (Android 16+). With those off, `taqwaColors()` returns today's `LightColors` and `DarkColors`,
  and a test pins their eight colours byte for byte, and the new `track` token equal to their
  `hairline` (§4).
- **Large-text layout.** Either a fixed size becomes `heightIn(min = <the old size>)` (and
  `height(IntrinsicSize.Min)` where children fill the height), which is the old size whenever the
  content fits; or the new rule sits behind `LocalDensity.current.fontScale > 1f`, so at 100 % the
  old code path runs unchanged. Each comes with a UI test at font scale 1 that asserts the old size
  exactly, and one at font scale 2 that asserts the text is no longer cut. Three more conditions
  apply, because rule 1 allows a fix "only where large text is clipped today", and most of these
  texts are not clipped at the first steps above 100 %, so a gate on "above 1" alone is not enough:
  - **A shape grows only from the size at which today's text is cut, and a letter stops only
    there.** A ring or circle that makes room for its text starts to grow when a line of today's
    text would cross its stroke or border, measured line by line at each line's own height, and
    never earlier. Each threshold is characterized on today's code with the real strings at font
    scales 1.15 and 1.3 before the rule is written (§7). The other way round, a letter drawn inside
    a drawing keeps today's size at every text size until its ink would leave the drawing, and
    only then stops growing; it is never smaller than today's where today's fits (§7, "Letters
    inside drawings").
  - **A cut that 100 % already makes by design is not a large-text cut.** Where a layout cannot
    tell the two apart from its own measurements, the fix waits for a threshold where every cut is
    fixed whole: settings values take their own line from 1.5, the audit's own threshold (§7).
  - **No scroll container at 100 %, and none that moves while its content fits.** A scroll
    container whose content fits still takes a vertical drag and hands the unused part to the
    platform's overscroll: Android's stretch, whose `applyToScroll` runs whatever the scroll
    range (`AndroidOverscroll.android.kt:539ff`), and CMP's rubber band on iOS
    (`CupertinoOverscrollEffect.ios.kt:255ff`). So a column becomes scrollable only above font
    scale 1, and then through the `verticalScroll(state, overscrollEffect = null)` overload
    (`Scroll.kt:277`), so a column that still fits does not move under a drag. A drag at 100 % on
    each such screen moving nothing is a device check (plan Task 11).
- **No new control, mark or colour at default settings, and nothing new to touch.** The two new
  nodes that are not existing elements are the 1 dp, semantics-only count announcer on iOS (§1)
  and the 1 dp search summary beside the Quran search field (§5), which draw nothing, take no
  input and sit inside a box that is the same size with or without them.

Quran: no change in this round hands Arabic Quran text to semantics. The player bar speaks the
surah's name (a name, allowed) and "Ayah 255"; the tasbeeh speaks dhikr (allowed). Nothing new is
announced while a reciter is reciting: the player bar gets no appearance announcement, and its
spoken position changes at most once a minute and is heard only while the seek line is focused
(§3).

## Scope

| # | Item | Audit findings | At 9e14db59 | Where it lands |
|---|------|----------------|-------------|----------------|
| 6 | Tasbeeh | sr-tasbeeh, sr-tasbeeh-chips, sr-landscape (tasbeeh half) | Present: the counting surface is a bare `clickable` (`TasbeehScreen.kt:328-336`, `:399-407`), the chips carry no state and edit by long-press only (`:729-741`), the plus has no role (`:512-525`) | §1, plan Task 2 |
| 7 | Qibla | sr-qibla; vm-qibla-text and vm-graphic-text (compass letters) | Present: the dial is a `Canvas` with no semantics (`QiblaDial.kt:111`), the subtitle is not live (`QiblaScreen.kt:90-114`), 210 dp reserved for text and no scroll (`QiblaScreen.kt:80-84`), letters in sp inside dp drawings (`QiblaDial.kt:82-87`, `QiblaMiniDial.kt:46`) | §2, plan Task 9 (waits for Dev 2) |
| 8 | Player bar | sr-player-bar; vm-player-bar | Present: a description replaces the visible "Al-Baqarah · Ayah 255" (`PlayerBar.kt:346-351`); the seek node has no name or spoken state and its iOS step divides by zero (`:284-290`); rows of fixed height (`:259`, `:317`) under a fixed 83 dp reservation (`RecitationUi.kt:221`, `App.kt:319`). Partly fixed: 4c37a03f gave the caption its word on a short line and the Arabic name its height | §3, plan Tasks 3 and 8 (8 waits for Dev 1) |
| 9 | Phone-driven high contrast | vm-bold-contrast, vm-accent-text, vm-tertiary, vm-passed, vm-switch-off, vm-ring-colour, vm-boundaries; pl-widget-contrast | Partly: CMP 1.12.1 already applies iOS Bold Text at launch (`FontFamilyResolver.ios.kt:24-33`), as Compose already does Android's (`AndroidFontResolveInterceptor.android.kt:34-76`). Present: one palette per theme whatever the phone says (`TaqwaTheme.kt:31`, `Palette.kt:18-38`), passed prayers at 44 % (`PrayerTimeline.kt:122`) | §4, plan Task 1; widgets in Task 10 |
| 10 | Small labels | sr-mode-button, sr-search, sr-slider, sr-noise, sr-rows, sr-steppers, sr-roles, sr-speech (references), sr-landscape (Prayer half) | Present, except: sr-roles partly fixed by round 1 (Back chevron, Adhkar and Tasbeeh glyphs); sr-noise partly (round 1 hid the ayah preview's Arabic). sr-rows has both its halves: a `TaqwaRow` with no `onClick`, `toggle` or `selected` gets no merging modifier (`TaqwaCard.kt:126-140`), so City, Country and Time zone (`LocationSettingsScreen.kt:85-98`) are two stops each, and the downloads' Delete does not say what it deletes | §5, plan Tasks 4 and 5 |
| 11 | Widget sentences | pl-prayer-widgets-android, pl-prayer-widgets-ios; pl-widget-fit | Present: no description on any prayer widget (`TaqwaGlanceWidget.kt:186-401`), no accessibility modifier in `TaqwaWidgetViews.swift:293-497`, Android fit computed for 100 % (`TaqwaGlanceWidget.kt:126-180`) | §6, plan Task 10 (waits for Dev 2) |
| 12 | Large-text clipping | vm-tabbar, vm-settings-values, vm-ring, vm-tasbeeh-size, vm-reader-title, vm-lists, vm-landscape, vm-segmented-size, vm-graphic-text (monogram) | Present, except vm-segmented-size, partly fixed by d79afde5 (`TaqwaSegmented.kt:41-49`), and vm-landscape, half fixed (the Prayer list side scrolls, `PrayerScreen.kt:286`) | §7, plan Tasks 6 and 7 |

### Not in this round

Dropped because they cannot be done without breaking a rule:
- **vm-tasbeeh-undo** (a "−1" button), **vm-page-turn** (page buttons), **vm-bookmark-undo** (an
  undo pill), **vm-mushaf-zoom** (a zoom control), **pl-haptics** (a "vibrate on completion"
  switch), **pl-deaf** (a vibration choice): each is a new visible control.
- **vm-colour-only** (a bolder tab label, underlined search hits, a pause badge, a ringed part
  dot) and **vm-ayah-tint**'s start-edge bar: new marks at default settings. They could be gated
  on iOS's Differentiate Without Colour, which no item names (owner question 8).
- **vm-arabic-lines** (1.9 em lines for Arabic-script translations): changes every Urdu and Arabic
  translation at 100 %.
- **vm-action-labels**: the ayah action labels shrink at large text but are never cut; making them
  keep their size and wrap would change the large-text layout where nothing is clipped.
- **pl-ios-type** (Apple's curve and live Dynamic Type), **pl-ayah-widget-size** and
  **pl-ios-widget-type**: these make text grow where it does not today, which is a visible change
  that fixes no clipping. Round 1 ruled iOS text size out on the same ground.
- **vm-small-targets** (a taller seek line, whole-row toggles): changes touch.
- **pl-lockscreen** (public notification visibility) and **pl-nowplaying** (the ayah on the lock
  screen): visible changes outside the app, and the notification intents are Dev 2's.
- **sr-player-bar's appearance announcement** (a pane title, "Recitation player"): TalkBack would
  speak it as the reciter's first words begin. Round 1 dropped the Mushaf's "Being read aloud" for
  the same reason.
- **sr-links**' "Open in browser" labels and **sr-speech**'s sentence-case section labels: new
  strings for a small gain; the rows already say where they go, and no engine was heard spelling a
  label.

Outside items 6 to 12, or in files another session holds:
- **sr-focus** (pane titles on screen roots, `App.kt`), **sr-follow** (`Following.kt`),
  **sr-downloads** (`DownloadSheet.kt`), **sr-feedback**'s "Copied" (wired in `ReaderScreen.kt`),
  **sr-ayah-card**'s visible Play label, **sr-links**' Mushaf pill (`MushafPageView.kt`): Dev 1
  holds those files; a later round.
- **bug-qibla-nosensor**: Dev 2's B20.
- **pl-speech-lang** (language spans in notifications): notifications are not in 6 to 12, and
  Dev 2 holds the Android notification intents.
- **vm-onboarding** (onboarding cannot scroll): its cut is at 100 % in landscape on short phones,
  not a large-text cut, so it is not item 12 as written (owner question 7).
- **vm-display-size** (Android display size): the same min-size fixes help, but nothing is
  designed for display size itself.
- **sr-search**'s custom-dhikr fields: their label sits above the field, and putting it inside
  the field's decoration (the only way Compose labels a field) would make a tap on the label focus
  the field, which is new touch behaviour.

## 1. Tasbeeh

**What happens today.** The whole middle of the page is one `clickable` with no semantics
(`TasbeehScreen.kt:328-336` upright, `:399-407` sideways), so TalkBack reads one 448 × 787 dp node
holding every text on the screen, from the Arabic dhikr to "Tap anywhere to count", and nothing
after a count: `TasbeehViewModel.tap` (`:168-187`) fires a haptic and nothing a screen reader
hears. The preset chips (`:720-762`) carry no selected state, and a custom phrase can be edited
only by a long press (`:739`), which iOS VoiceOver does not offer: CMP 1.12.1 maps custom actions
to VoiceOver but not `OnLongClick` (`SemanticConfigurationUtils.ios.kt:208-215`). The plus
(`:512-525`) has a name but no role. Sideways, the counting pane and the chip column are not
traversal groups (`:389-430`).

**Design.**

- **The counting surface** (both orientations) is one node: `clearAndSetSemantics` on the
  `clickable` Box, with
  - `contentDescription` = the dhikr's spoken name: the transliteration under a Latin-script UI,
    the Arabic phrase under an Arabic-script UI (Arabic, Urdu), the preset's own label under
    Bengali (the chip's words, `presetLabelRes`), and a phrase of the reader's own exactly as
    typed; from round 2 on, followed by the round: "SubhanAllah, round 3"
    (`tasbeeh_a11y_name_round`). The surface shows "ROUND 3" at every count
    (`TasbeehScreen.kt:585`) and today's tree reads it; the clearing would otherwise take it away,
    and the state names the round only at count 0, so at 50 of round 3 nothing would say which
    round it is. The description is spoken when the surface is focused, not on every count, so
    the counts stay three words. Round 1 is not said: it is the start, and a first-time counter
    would hear "round 1" on every visit. Dhikr is readable by the owner's rule; the meaning line
    is left out so the name stays short (owner question 4).
  - `stateDescription` = the count sentence from `TasbeehSpeech` (pure, `commonTest`):
    "13 of 100" (`tasbeeh_a11y_count`); at a part's end "33 of 100. Next, Alhamdulillah"
    (`tasbeeh_a11y_next`, the next part's spoken name); at the set's end "100 of 100. Round
    complete" (`tasbeeh_a11y_set_complete`); at the start of a later round "Round complete. 0 of
    100, round 2" (`tasbeeh_a11y_round`, see "The rollover" below). The state says the round only
    at count 0, so every other count is three words.
  - The action's label "Count" (`tasbeeh_a11y_count_action`) is the `clickable`'s own
    `onClickLabel`, so a double-tap runs the `clickable`'s own `onClick`, the screen's `count()`
    (the bump and the view model's tap), exactly as a tap does. The `clearAndSetSemantics` after
    the `clickable` carries only the description and the state: an `onClick` in it would be
    overwritten by the `clickable`'s, label and all (see "The owner's rules").
  The hint, the ring's three lines and the part reminder are inside the cleared node: the state,
  the action's label and, from round 2, the description say what they say. When the round
  changes (the rollover) the description changes in the same sync as the state; on Android that is a
  `CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION` beside the state's event, so whether TalkBack speaks
  the new description as well is on the listening checklist (the same happens at a part's end,
  where the name changes to the next part's).
- **How the count is heard.** On Android the focused node's new state is the announcement:
  Compose sends `CONTENT_CHANGE_TYPE_STATE_DESCRIPTION` for it
  (`AndroidComposeViewAccessibilityDelegateCompat.android.kt:2551-2565`), and TalkBack speaks a
  focused node's state change (expected, not yet heard: round 1's device check did not double-tap
  a switch row; see Risks). On iOS nothing is posted for a focused element whose value changes:
  CMP's layout notification names no element when focus stays put
  (`Accessibility.ios.kt:1735-1741`). A live region is what CMP announces
  (`Accessibility.ios.kt:1570-1603`), but it announces "label, value", as a plain string with no
  queueing attribute (`:1035-1043`), so a live counting surface would say "SubhanAllah, 13 of 100"
  on every count, and a fast counter would hear each announcement cut off by the next before its
  number. So on iOS only, a separate 1 dp node at the screen's bottom-end corner carries
  `liveRegion = Polite` and the same count sentence as its description;
  it draws nothing, takes no touch, and sits last in traversal. It is composed once, with the
  screen, and only its description changes, as the counting surface's state does on Android:
  every live node in this round is kept in place and changes only its text (see §2 and "Platform
  facts" for why an appearing node is not relied on). Which platform gets it is one
  `expect val focusedStateChangesAreSpoken: Boolean` (`true` on Android, `false` on iOS) in
  `design/A11yPlatform.kt`, documented with the two source references above. Haptics are
  unchanged.
- **The rollover.** After the hundredth tap, `TasbeehViewModel.holdThenRollOver` (`:302-306`)
  waits `SET_COMPLETE_HOLD_MS` = 1 000 ms (`:375`) and rolls the state to count 0 of the next
  round on its own. So "100 of 100. Round complete" is followed about a second later by a second
  state change, which TalkBack will likely speak over the first, and which CMP posts on iOS as a
  plain announcement with no queueing attribute (`Accessibility.ios.kt:1035-1043`), so VoiceOver
  is likely to cut the first off too. A sentence of about two seconds does not finish inside a
  one-second hold. The design: **the rollover's sentence says the completion itself.** Count 0 of
  a round above 1 only ever means that the last round was completed and nothing has been counted
  since, whether the hold has just rolled it over or the screen has opened on a stored rollover,
  so `NewRound` always reads "Round complete. 0 of 100, round 2", with no flag and no timing rule.
  Whichever of the two sentences is cut, the completion is heard whole in the last one. Someone
  who taps through the hold hears "1 of 100" over a cut-off "100 of 100…", as any fast counter
  hears each count cut by the next; the set haptic is unchanged. The view model is not touched.
  A view-model test on virtual time pins the sequence (the 100th tap is `SetDone`, the hold's end
  is `NewRound`, a tap inside the hold is `Plain` and no rollover lands after it), and the
  rollover is on the listening checklist.
- **Chips.** Each chip's `combinedClickable` gains `role = Role.RadioButton`, and after it a
  `clearAndSetSemantics` gives the chip its label as `text`, a semantic `selected`, its place among
  all the presets as `collectionItemInfo` (its column upright, its row sideways) and, for a custom
  chip, its action. The row and the sideways column are not a `selectableGroup()`: their lazy list
  already says how many chips there are (its `collectionInfo`), and under a selectable group Android
  counts a chip's place among the chips composed, over the chip's own (ui 1.12.1
  `CollectionInfo.android.kt`, `setCollectionItemInfo`), so a scrolled-in eighth chip of eight was
  "3 of 8" (amended after the device step). The
  clearing is what makes the role heard: Android maps a `Role` to a class name only on a node
  with no semantics children (`…DelegateCompat.android.kt:631`, "Platform facts"), and the chip
  holds its label in a `Text`, so with the role alone it would stay an `android.view.View`. The
  label as `text` keeps the node findable by its words. On Android a
  selected radio button loses its click (round 1's ledger, delegate :826-834); choosing the
  selected chip again is already a no-op (`TasbeehViewModel.select`, `:204`), so nothing is lost.
  A custom chip gets one custom action, "Edit dhikr" (`tasbeeh_custom_edit_title`, existing),
  opening the same sheet the long press opens. No Delete action: today's delete is inside that
  sheet, behind a second tap, and a one-step delete would be a new, riskier path.
- **The plus** is `Role.Button`; the screen's name beside the chevron is a heading.
- **Sideways**, the counting pane and the chip column are each `isTraversalGroup`.
- **Tests need a seam.** `TasbeehScreen` calls `KeepScreenOn()`, which cannot be composed under
  the iOS UI tests (round 1's ledger). The body moves into `internal fun TasbeehContent(...)`;
  `TasbeehScreen` keeps `KeepScreenOn()`, the leave effect and the sheets, and calls it. Nothing
  drawn moves.

**Why the default UI cannot change.** Semantics only; the extraction moves code, not layout. The
iOS announcer is 1 × 1 dp, transparent, and has no pointer input.

**Strings** (Compose, eight folders): `tasbeeh_a11y_count`, `tasbeeh_a11y_next`,
`tasbeeh_a11y_set_complete`, `tasbeeh_a11y_round` (which opens with the completion, in the same
words as `tasbeeh_a11y_set_complete`), `tasbeeh_a11y_count_action`, `tasbeeh_a11y_name_round`
(the name and the round, in the words `tasbeeh_a11y_round` ends with).

**Collides with:** nobody.

## 2. Qibla

**What happens today.** The needle is a `Canvas` with no semantics (`QiblaDial.kt:111-186`). A
screen reader reads the title, the subtitle, "118°" and the distance, and never hears which way to
turn. The subtitle (`QiblaScreen.kt:90-114`) changes between "Hold your phone flat", "Facing
qibla" and the accuracy titles but is not live, so the change is silent; the one cue is the
alignment tick (`QiblaViewModel.kt:96`). The view model's alignment has no hysteresis yet
(`QiblaViewModel.kt:94`, `QiblaMath.kt:51`): that is Dev 2's B40 (enter at 5°, leave beyond 7°).

**Design.** This lands after Dev 2's Qibla work (B20, B21, B40, B41) is on main, and builds on its
`Aligned` state rather than on a threshold of its own.

- **Turn guidance** is a pure `QiblaGuidance` (`feature/qibla/QiblaGuidance.kt`, `commonTest`):
  from the signed `QiblaMath.angleDelta(heading, bearing)` (positive is clockwise, so "turn
  right"), a direction and a bucket of 15° (15, 30, … 180; anything under 15 says 15). A
  `QiblaGuidanceTracker` holds the guidance being spoken and changes it only when the delta has
  moved more than 3° past the current bucket's edge, and at most once every 1 500 ms. The audit's
  "never announce the raw heading per frame" is the point of both rules.
- **Live nodes stay in place.** Today `Subtitle(…)` and `QiblaDial(…)` are each called from
  separate `when` branches (`QiblaScreen.kt:90-114`, `:119-181`), so every state change disposes
  the old `Text` and `Canvas` and composes new ones. A live region that appears is not a live
  region that changes: on Android, Compose's property-change events skip any node with no copy
  from the previous sync (`…DelegateCompat.android.kt:2518`), so an appearing node reaches
  TalkBack only through an ancestor's `CONTENT_CHANGE_TYPE_SUBTREE` (`:2412-2448`), and nothing in
  the sources says TalkBack speaks a live region that arrives that way. So:
  - **one `Subtitle` call site:** the `when` chooses its text, colour and weight, and the single
    `Subtitle(…)` after it is the one live `Text`, whose text alone changes;
  - **one dial call site:** every state that draws the dial (all but `NoSensor`) reaches it
    through one call after an `if (state !is NoSensor)`, with its heading, `aligned`, `dimmed` and
    `needle` chosen per state, so the dial's node survives every change between those states;
    the branch-specific parts below it (readout, figure of eight, help) stay in a `when` of their
    own. This is the same drawing in the same place: the dial is the first child of every branch
    that has it, and it remembers nothing but a text measurer (`QiblaDial.kt:81`), so keeping its
    node across a state change draws nothing differently. Task 9 rewrites it against Dev 2's
    merged `when`, and stops if the merged dial remembers anything that a kept node would carry
    across states (an animation would then continue where today it restarts).
- **The dial** carries `liveRegion = Polite` always and `contentDescription` = "Turn right about
  30 degrees" / "Turn left about 30 degrees" (`qibla_a11y_turn_right`, `qibla_a11y_turn_left`,
  plurals for Arabic's number agreement) in the `Searching` state only. In `Aligned`,
  `LowAccuracy` and `BestEffort` it has no description: there is no direction to give, or it has
  been given. A live node that loses its description posts nothing on iOS (CMP announces only
  when the new label or value is non-null, `Accessibility.ios.kt:1594`), so it cannot speak over
  the subtitle's "Facing qibla".
- **The subtitle** is `liveRegion = Polite`. Entering alignment it changes to "Facing qibla" and
  is announced, which is the spoken confirmation; the accuracy titles ("Compass needs
  calibrating", "Magnetic interference", "Compass unavailable") are announced the same way. When
  the subtitle and the dial change in the same sync (leaving alignment: "Hold your phone flat"
  and the first guidance), CMP posts only the last live-region announcement of the sync on iOS
  (`Accessibility.ios.kt:1507`, `:1598`), which is the dial's, below it. On Android both nodes now
  get a content-change event (`:2661-2667` for the dial's description, `:2836-2861` for the
  subtitle's text); whether TalkBack speaks both, and in which order, is not in the sources and is
  on the listening checklist.
- **The haptic tick stays** as Dev 2 leaves it.
- **Large text, in the same task.** Above font scale 1 only, the column becomes
  `verticalScroll(rememberScrollState(), overscrollEffect = null)` with
  `heightIn(min = maxHeight)`, so while the content fits the weighted spacers centre it exactly as
  at the same size today (a `Column`'s weights use the minimum height when the maximum is
  unbounded) and a drag moves nothing, and past that the help text scrolls into reach instead of
  being cut. At font scale 1 the column is today's `fillMaxSize()` column: no scroll container at
  all, so a drag at 100 % cannot stretch or bounce it ("The owner's rules"). The dial keeps
  today's size rule (`QiblaScreen.kt:80`). The compass letters (`QiblaDial.kt:85`, 15 sp) and the
  mini dial's N (`QiblaMiniDial.kt:46`, 7 sp) keep growing with the phone's text size, as today,
  until they would leave their drawing, and stop there: each is drawn at `drawnLetterSize`
  (§7, "Letters inside drawings"), the smaller of today's size in sp and the largest size whose
  ink still lies inside the tick ring it sits in, characterized on today's code with the four
  letters of every language, and never below today's size at 100 %. Converting them to dp, as
  the draft did, would have made them smaller than today for every large-text user from 101 %,
  where nothing overlaps, and kept the mini dial's 7 dp N unreadable for exactly the people who
  enlarged their text (audit vm-graphic-text).
- **High contrast's one Qibla line.** `QiblaDial.kt:91` decides dark by `colors == DarkColors`;
  with a high-contrast dark palette that is false. It becomes `LocalTaqwaDark.current`, which
  `TaqwaTheme` already provides, so the dark glow and tick alpha follow the theme in either
  contrast. Until this lands, a phone in high contrast and dark mode draws the light alphas on the
  Qibla dial; nobody else sees a difference.

**Why the default UI cannot change.** Semantics; the two call sites hoisted out of the `when`
draw the same thing in the same place; no scroll container at font scale 1, and above it one with
no overscroll; letter sizes equal at font scale 1, and above it equal to today's until the ink
reaches the ring; an identity check replaced by the flag it stands for.

**Strings:** plurals `qibla_a11y_turn_right`, `qibla_a11y_turn_left`.

**Collides with:** Dev 2 (the Qibla screen: B20, B21, B40, B41). Waits for that PR to reach main.

## 3. The player bar

**What happens today.**
- The surah and ayah column carries `contentDescription = "Go to the ayah being recited"`
  (`PlayerBar.kt:346-351`). Merged with its `clickable`, the description is what TalkBack and
  VoiceOver read, so a listener cannot learn what is playing.
- The seek node (`:284-290`) has a `ProgressBarRangeInfo` and `setProgress` but no name and no
  state. Android speaks the delegate's own percent (`…DelegateCompat.android.kt:3555-3565`); iOS
  speaks an unlocalized "38%" (`SemanticConfigurationUtils.ios.kt:161-166`). Because the fraction
  moves with the recitation, every tick sends a state-change event for the node
  (`…DelegateCompat.android.kt:2589-2603`), so a focused seek line talks over the reciter.
- With `steps = 0`, VoiceOver's increment is `range / steps` (`Accessibility.ios.kt:290`): a
  division by zero, so a swipe up passes +∞ to `seekToFraction`, which clamps it
  (`RecitationController.kt:953-956`) and jumps to the end of the surah. A swipe down jumps to its
  start.
- The play disc and the transport buttons have names but no role (`:534-604`).
- The bar's rows have fixed heights (`ClockRow` 26 dp at `:259`, `TransportRow` 56 dp at `:317`)
  and the reader and the Mushaf keep a fixed 83 dp clear (`RecitationUi.kt:221`, `App.kt:319`), so
  from about 130 % the ayah line is cut.

**Design (semantics, plan Task 3).**
- **The place column** speaks what it shows: `clearAndSetSemantics` with
  `contentDescription` = "Al-Baqarah, Ayah 255" (the surah name as drawn, then `quran_ayah_n`
  always in full, then the read-aloud word when the voice is reading: "…, Translation"), and the
  action labelled "Go to the ayah being recited" through the column's own
  `clickable(onClickLabel = …, onClick = onOpenPlaying)` (`PlayerBar.kt:346-350`), not through an
  `onClick` in the cleared semantics, which the `clickable` before it would overwrite. On Android
  the label is TalkBack's "Double-tap to go to the ayah being recited"; on iOS it is the hint
  (`Accessibility.ios.kt:251-252`). The visible caption's short forms (the bare "56") are layout;
  the spoken form is always whole.
- **The seek node** gets `contentDescription` = "Position" (`recitation_a11y_position`) and a
  `stateDescription` from a pure `SeekSpeech` (`commonTest`): "12 minutes of 2 hours 5 minutes"
  (`recitation_a11y_position_state`, with the durations in round 1's `a11y_hours`, `a11y_minutes`
  and `duration_hours_minutes`, moved into one `spokenDuration` helper that the Prayer ring
  shares). Its `ProgressBarRangeInfo` is quantized to whole minutes: `current` = elapsed whole
  minutes, `range` = 0 to the total rounded up, `steps` = total − 1. Compose compares the old and
  new value before sending anything (`…DelegateCompat.android.kt:2534`), so the node now changes,
  and is heard, once a minute at most.
- **A swipe on the seek line moves the spoken minute by one**, and it cannot go through the tap's
  seek. A tap lands where `seekToFraction` → `seekToSurahTime` puts it: on the **start of the ayah
  whose slot holds the target** (`RecitationPlayer.kt:146-152`, `SurahTimeline.snapToAyah`,
  `SurahTimeline.kt:72-88`, on both players: `AyahPlayer.kt:198`, `RecitationPlayer.ios.kt:882`).
  A target of the next whole minute therefore snaps back into the current one: at 12:05 a swipe
  up to 13:00 lands on the ayah that began at, say, 12:41, the spoken minute stays "12 minutes",
  and every later swipe asks for 13:00 again and restarts that ayah; a swipe down to 11:00 lands
  on the ayah that began at 10:50, two minutes back. So the swipe has a seek of its own, which
  snaps the other way:
  - **The step** (`SeekSpeech.step`, pure): the bridge's target becomes a direction and a whole
    number of minutes, at least one: `max(1, floor(|target − elapsed|))` in the target's
    direction, then held to the surah's minutes (0 to total − 1). Android's swipe is
    `range / (steps + 1)` = exactly one minute (`…DelegateCompat.android.kt:1518-1522`); iOS's is
    `range / steps` (`Accessibility.ios.kt:286-292`), just over one (126 / 125 = 1.008, so a swipe
    down from minute 12 asks for 10.992, which a truncation would read as minute 10), and on a
    three-minute surah 1.5, which a rounding would read as two; the floor reads every one of them
    as one. A non-finite target (iOS at `steps` = 0, a surah under a minute) is one minute in its
    sign's direction; NaN is no step. A step the hold brings back to the current minute is no
    step, so a swipe at either end does nothing and none jumps to the end.
  - **The landing** (`SurahTimeline.minuteStep`, pure, and a new `seekToMinute(minute, forward)`
    on the player, the port and the controller): forward, the first ayah that starts at or after
    the minute's first second, so the voice lands inside that minute when an ayah starts in it;
    back, the first ayah that starts inside the minute, or, when none does (one ayah holds the
    whole minute), the last ayah that starts before it. Either way the landing is the start of an
    ayah, never a gap, a translation or the middle of a word, as the lock screen's scrub lands,
    and it is always after the current position forward and before it back, so no swipe stands
    still. (Back, it can be the start of the ayah being heard, when that ayah began in the minute
    asked for: the spoken minute still moves by one.) Where one ayah is longer than a minute the
    step is that whole ayah, and the spoken minute moves by more than one: recitation moves by
    ayah. At the last ayah a swipe up does nothing, and in the first minute a swipe down does
    nothing.
  - **Wiring.** `PlayerBar` gains `onSeekMinute: (minute: Int, forward: Boolean) -> Unit`, which
    `App.kt`'s `PlayerBar(…)` call passes as `recitation::seekToMinute`, one argument beside
    `onSeek`. The tap keeps `onSeek` and its snap unchanged.
  - **The proof meets the snap.** A `commonTest` drives the controller through a fake player that
    holds a real `SurahTimeline` and snaps exactly as the platforms do (both seeks), and checks that
    one swipe of either bridge's size moves the spoken minute by one, up and down, on a timeline
    whose ayahs straddle the minute edges; and that the tap's route, given the next minute, would
    have stayed in the current one.
- **The bar** is `isTraversalGroup`, so its stops stay together whichever end a screen reader
  enters from. Its place in the order (after the content, before the tab bar) is unchanged (owner
  question 3).
- **The play disc and the transport buttons** gain `Role.Button` through their `clickable`s. A
  transport button holds a `Canvas` glyph and no `Text`, so it has no semantics children and
  Android names the class (`…DelegateCompat.android.kt:631`). The play disc does not: the accent
  disc under its glyph is a `background` with a shape, which foundation 1.12.1 gives a semantics
  node of its own (`Background.kt:147`, `:210-211`), so it is cleared after its `clickable` as a
  button with a `Text` is (§5).
- **No announcement** when the bar appears (see "Not in this round").

**Design (large text, plan Task 8).** The two rows become `heightIn(min = ClockRow)` and
`heightIn(min = TransportRow)`; the bar reports its measured height (`onSizeChanged`), and above
font scale 1 only, `App.kt`'s `barSpace` becomes the larger of `playerBarHeight(bar)` and that
height. Two details keep 100 % exact:
- **Measured inside the insets padding.** On a pushed screen the bar pads for the gesture area
  itself (`TaqwaTabBar.kt:72-86`, `PlayerBar.kt:222-225`), and the reader and the Mushaf pad for
  that inset on their own (`safeDrawing`, `ReaderScreen.kt:142`, `MushafScreen.kt:143`). So
  `onSizeChanged` sits after `.windowInsetsPadding(…)` in the bar's modifier chain, where it
  measures the hairline, the strip and the rows, never the 24-48 dp inset. Placed before it, the
  measured height would carry the inset and grow the reading screens' clearance by it.
- **The measurement is not used at 100 %.** Even measured in the right place, the rows round
  separately: at density 2.75 they are 3 + 72 + 154 = 229 px, where 83 dp rounds to 228 px, so
  `maxOf` would move the reader's and the Mushaf's clearance by a pixel, and that can move the
  Mushaf's `fitToHeight`. A pure `barClearance(bar, measured, fontScale, density)` in
  `RecitationUi.kt` returns `playerBarHeight(bar)` itself at font scale 1 or below, whatever was
  measured, so the reservation at 100 % is the old 83 dp (109 dp with the incoming strip), byte for
  byte. Above it, it returns the measured height only where the bar has grown: where it is taller,
  in whole pixels, than its rows at their design heights rounded one by one (`playerBarRows`);
  otherwise `playerBarHeight(bar)` again, so between 100 % and the first cut the same pixel does not
  move either (the review of Task 8). The iOS test harness has no insets, so the inset rule is a
  device check (plan Task 11) and the rounding rule a `commonTest`.

The "Back to ayah" pill (`PlayerBar.kt:630`, 32 dp) becomes `heightIn(min = 32.dp)` in Task 6,
which touches only `PlayerBar.kt`.

**Strings:** `recitation_a11y_position`, `recitation_a11y_position_state`.

**Collides with:** Task 3, Dev 1 by one line: `App.kt`'s `PlayerBar(…)` call gains
`onSeekMinute = recitation::seekToMinute` beside `onSeek`. No line of Dev 1's changes
(`openPlaying`, the lifecycle, `ReturnsToFront`, `LaunchRequests`), and `onOpenPlaying` keeps its
wiring; the line is announced to Dev 1 before the commit. `PlayerBar.kt`, `RecitationController.kt`,
`RecitationPorts.kt`, `SurahTimeline.kt` and the two `RecitationPlayer` actuals are in no one's
list. Task 8, Dev 1: it edits `App.kt`'s bar host and the space handed to `ReaderScreen` and
`MushafScreen`; it waits for Dev 1's `App.kt` and reading-screen work to reach main.

## 4. Phone-driven high contrast

**What happens today.** `TaqwaTheme` picks `LightColors` or `DarkColors` by theme alone
(`TaqwaTheme.kt:25-31`). Measured with the WCAG 2 formula from the tokens:

| Token | Light on page / card | Dark on page / card |
|---|---|---|
| `textTertiary` #A5A498 / #5A625D | 2.41 / 2.51 | 3.10 / 2.90 |
| `accent` #B5820B / #F0B429 | 3.26 / 3.41 | 10.46 / 9.77 |
| `ring` #E3A21C | 2.13 / 2.22 | 10.46 |
| `hairline` (off switch track, radio ring, card and field edges) #E7E5DD / #232825 | 1.21 / 1.26 | 1.30 / 1.22 |
| page colour on `accent` (selected chip and segment labels) | 3.26 | 10.46 |
| passed prayer, primary at 44 % / secondary at 44 % | 2.85 / 1.82 | 4.02 / 2.10 |

Bold text is already the phone's on both platforms: Compose adds Android's
`fontWeightAdjustment` (`AndroidFontResolveInterceptor.android.kt:34-76`) and CMP 1.12.1 adds 200
to every weight when iOS Bold Text is on (`FontFamilyResolver.ios.kt:24-33`). CMP reads that once,
in an object initialiser, so a change while Taqwa runs applies at the next launch; an app-side fix
would double-bold at launch, and nothing is done about it in this round. Increase Contrast and
Android's contrast settings are read by nothing.

**Design.**
- **Two palettes**, `HighContrastLightColors` and `HighContrastDarkColors`, in `Palette.kt`, and a
  pure `taqwaColors(dark, highContrast)` that returns one of the four. Only the tokens that fail
  change:

  | Token | High-contrast light | ratio (page / card) | High-contrast dark | ratio |
  |---|---|---|---|---|
  | `textSecondary` | #5C5B50 | 6.56 / 6.85 | #A9B0AB | 8.81 / 8.23 |
  | `textTertiary` | #6F6E62 (today's secondary) | 4.93 / 5.14 | #8C948F (today's secondary) | 6.26 / 5.85 |
  | `accent` | #936909 (the audit's accent-text) | 4.72 / 4.92 | #F0B429 (unchanged) | 10.46 |
  | `ring` | #A87808 | 3.76 / 3.92 | #F0B429 (unchanged) | 10.46 |
  | `hairline` | #8E8D82 | 3.20 / 3.34 | #6B746E | 4.04 / 3.77 |
  | page on `accent` | | 4.72 | | 10.46 |

  `background`, `surface` and `textPrimary` keep their values. One accent serves text and fills,
  as today: splitting it into two roles would touch every call site that draws amber, which is
  most of the app and several sessions' files. The darker light-mode accent also lifts the
  selected chip's and segment's label from 3.26 to 4.72.
- **A track token of its own.** `hairline` is also the track under every progress drawing: the
  ring's (`RingArc.kt:58`, and its part ticks at `:86`, which are drawn in the track colour so that
  they show only once the arc has passed them), the seek line's (`PlayerBar.kt:301`), the incoming
  voice's ring (`:511`), the reader header's download ring (`ReaderHeader.kt:208`), the
  continue-reading bar (`QuranRootScreen.kt:611`), the size slider's inactive track
  (`ReadingSheet.kt:122`, `:127`), the adhkar progress (`AdhkarScreen.kt:502`), the timetable
  check's (`TimetableParts.kt:243`) and the download batch's (`RecitationSettingsScreen.kt:289`).
  A darker hairline would make every one of them harder to see: the fill against the track goes
  from 1.76 to 1.17 for the light ring, from 2.70 to 1.47 for the light accent, and from 8.04 to
  2.59 in dark. No single hairline can do both jobs in light mode: an edge needs 3 : 1 against
  white, so a luminance of at most 0.30; a fill 3 : 1 darker than that would need a luminance of
  0.067 or less, an amber close to brown, and one 3 : 1 lighter, while still 3 : 1 against the
  page, would need a hairline close to black. So `TaqwaColors` gains
  `track: Color = hairline`; `LightColors` and `DarkColors` leave it at its default, so it is
  their hairline to the bit, and the high-contrast palettes, which are `copy`s, keep today's
  hairline values as their track (#E7E5DD, #232825):

  | Fill on `track` | Default light | High-contrast light | Default dark | High-contrast dark |
  |---|---|---|---|---|
  | `ring` (the rings' arc) | 1.76 | 3.11 | 8.04 | 8.04 |
  | `accent` (bars, slider) | 2.70 | 3.90 | 8.04 | 8.04 |

  The fills themselves already read against the page and the card in high contrast (ring 3.76 /
  3.92, accent 4.72 / 4.92 in light). The eleven track reads above change from `hairline` to
  `track`, and so do the download sheet's (below) and two grounds drawn after this spec, Settings ›
  Widgets' iPhone step tiles (`howToTile`) and the search drawing's field, which are pale grounds
  under marks, not edges (their outlines and small marks stay on `hairline`); at default settings
  they are the same colour. The off switch's track and the radio
  ring stay on `hairline`: there the track is the control's own edge when it is off, which is what
  vm-switch-off asks to see. The onboarding step dots stay on it too: the current dot is 20 dp
  wide where the others are 6, so its shape says which it is. `DownloadSheet.kt:270`, the download
  button that becomes its own progress bar, is Dev 1's file and stays on `hairline` until Task 8's
  rebase, where it moves to `track`; until then its bar is harder to see under the phone's
  contrast setting, and nobody else sees a difference.
- **Passed prayers.** `TaqwaColors` gains `passedAlpha: Float = 0.44f`; the high-contrast palettes
  set 0.85, at which the high-contrast secondary still makes 4.57 on the page. `PrayerTimeline.kt:122`
  reads it instead of its literal.
- **Reading the phone.** `@Composable expect fun rememberPhoneHighContrast(): State<Boolean>` in
  `design/PhoneContrast.kt`:
  - iOS: `UIAccessibilityDarkerSystemColorsEnabled()`, kept current by
    `UIAccessibilityDarkerSystemColorsStatusDidChangeNotification` on the main queue, read again
    once the observer is in place: the pattern `SystemBackHandler.ios.kt` uses for VoiceOver. Both
    symbols are in the Kotlin/Native 2.4.10 UIKit klib (checked).
  - Android: true when `UiModeManager.getContrast() > 0f` (Android 14, API 34: medium or high
    contrast) or `AccessibilityManager.isHighContrastTextEnabled()` (Android 16, API 36), each
    behind its `Build.VERSION.SDK_INT` check and kept current by `addContrastChangeListener` and
    `addHighContrastTextStateChangeListener` on the main executor, removed on dispose. Both API
    levels were read from the SDK's own `android.jar`s: `getContrast` is absent from
    `android-32`'s and present in `android-34`'s (Android 14 by its documentation),
    `isHighContrastTextEnabled` absent from `android-35`'s and present in `android-36`'s. Older
    phones never switch. The app compiles against 37.
- **TaqwaTheme** asks `rememberPhoneHighContrast()` and passes it to `taqwaColors`. Material's
  colour scheme takes its roles from the chosen palette, as now. `LocalTaqwaDark` stays the theme's
  darkness, whichever contrast.
- **Everything that reads a token follows**: the off switch track and the radio ring are drawn in
  `hairline` (`TaqwaToggle.kt:60`, `CheckMark.kt:47`), card and field edges too, the tasbeeh and
  countdown rings in `ring`, and the 47 uses of `textTertiary` in 25 files. The only call sites
  that change are the track reads, from `hairline` to `track`: the eleven above, the download
  sheet's, and the step drawings' two grounds.
- **Not in this item:** the ayah tint's alpha (`AyahCard.kt:100`, `MushafPageView.kt:378-381`) is
  in Dev 1's reading screens; the darker accent strengthens it a little by itself. The widgets'
  palette is in Task 10.

**Why the default UI cannot change.** `taqwaColors(dark, highContrast = false)` returns the very
objects `LightColors` and `DarkColors`, whose values a test pins, `track` among them (equal to
their `hairline`). `passedAlpha` defaults to 0.44, the literal it replaces. A track read that moves
from `hairline` to `track` reads the same colour in both default palettes.

**Strings:** none.

**Collides with:** nobody, except the one Qibla line held for Task 9 (§2) and the download
button's track in Dev 1's `DownloadSheet.kt:270`, held for Task 8. The other track reads are in
files no session holds (`RingArc.kt`, `PlayerBar.kt`, `ReaderHeader.kt`, `QuranRootScreen.kt`,
`ReadingSheet.kt`, `AdhkarScreen.kt`, `TimetableParts.kt`, `RecitationSettingsScreen.kt`).
`TaqwaTheme` is called from `App.kt:284`, which does not change.

## 5. Small labels

Each is semantics only, in a file no other session holds, unless it says otherwise.

- **The reader's mode button** says "Mushaf" in both modes (`ReaderHeader.kt:109-113`). It becomes
  a switch: `Role.Switch` and `toggleableState` from `mushafSelected` on `HeaderIconButton`, so
  TalkBack says "On, Mushaf, Switch" and VoiceOver its toggle trait (iOS 17+,
  `SemanticConfigurationUtils.ios.kt:126-130`). A switch keeps its click on Android (only radio
  buttons and tabs lose it). The other header buttons gain `Role.Button` (`HeaderIconButton`, `:181-203`).
  `HeaderIconButton`'s `.semantics { contentDescription }` becomes a `clearAndSetSemantics` after
  the `clickable`: the "Aa" button draws its glyph as a `Text`, and Android names a role only on a
  node with no semantics children (`…DelegateCompat.android.kt:631`), so with the role alone it
  would stay an `android.view.View`; cleared, CMP also stops reading "Aa" after the button's name.
  The book button draws a `Canvas` but needs the clearing too: every header button clips its disc
  to a circle on an inner node, and a `clip` is a graphics layer that sets `Shape` semantics (ui
  1.12.1 `Clip.kt`, `GraphicsLayerModifier.kt:992-1000`), so each has that node as a semantics child
  in either mode; the book's Mushaf halo, a background with a shape, sets its `Shape` on the same
  node.
  `ReaderHeader`'s parameters do not change, so Dev 1's `ReaderScreen` and `MushafScreen` are
  untouched.
- **The Quran search field** has no name (`QuranRootScreen.kt:528-541`: the placeholder is a
  sibling of the field). The placeholder moves into the field's `decorationBox`, inside a `Box` so
  it overlaps the text exactly as now: Compose merges a decoration's text into the field's node
  (`…DelegateCompat.android.kt:3578-3589`, "a label or a placeholder text"), which is how
  `CitySearchScreen.kt:89-98` already works. A UI test pins the placeholder's bounds to the field's
  top-start, as today.
- **Search results** arrive in silence. A live region (`liveRegion = Polite`) gives the result
  count while ayah results are shown, "12 ayahs" (round 1's plural `quran_a11y_ayah_count`;
  "100+ ayahs" when capped), or "No ayahs match" (`quran_search_empty`), and nothing otherwise.
  - **A node of its own, beside the field.** It is a 1 dp `Box` with no children, drawn after the
    field in the filter item's own `Box` (`QuranRootScreen.kt:192-196`), aligned to its bottom-end
    corner, which the field's 14 dp rounded corner leaves undrawn: the iOS tasbeeh announcer's
    pattern (§1). It draws nothing, has no pointer input, and the item's `Box` is the field's
    size whatever the 1 dp child, so nothing moves. It is not on the field's container `Row`,
    as the draft had it: there, once it had a description, CMP 1.12.1 would make the `Row` itself
    a VoiceOver element, since a speaking node with children becomes one when a traversal-group
    ancestor is reached before any merging one (`SemanticsNodeUtils.ios.kt:295-329`) and the
    `LazyColumn` is a traversal group (`LazyLayoutSemantics.kt:181`); UIKit does not descend into
    an element (`Accessibility.ios.kt:221-227`, `:576-582`), so the field inside it could not be
    reached by swiping while results showed, and the `Row`'s label would have collected the
    field's words too. Nor is it a `matchParentSize` box drawn over the field, the draft's
    fallback, which would take touch exploration away from the field.
  - **Always composed.** The live node is there whenever the filter item is, whatever the search
    shows, and only its description comes and goes: a node added only once there was a count
    would be an appearing node, which Android's property-change events skip (§2, "Live nodes stay
    in place"), so the first count of every query could go unheard. When a description arrives,
    Android sends `CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION` for it
    (`…DelegateCompat.android.kt:2661-2667`) and CMP announces it (`Accessibility.ios.kt:1594-1601`).
  - **One more stop while results show.** With no description the node is not a speaking node,
    so neither screen reader stops on it (`SemanticsNodeUtils.ios.kt:348-356`; on Android a node
    with no text, description or action; both on the listening checklist). With a count it is
    one more stop after the field, on both platforms, from which the count can be heard again
    (owner question 4).
  - **Live only once typed** (the owner's answer to A20, 28 November 2026). The node is a live
    region only once the field has been typed into on this screen, remembered inside the filter
    item. A search kept in the field fills in silently, its count still the node's description and
    still a stop: the route runs it again on the way back from a hit, under a reciter too, which
    "Nothing new is announced while a reciter is reciting" rules out, and on iOS the count was said
    again each time the list brought the filter item back after scrolling it away. The filter's
    memory goes with the item, a plain `remember` (a `rememberSaveable` flag would outlive the
    scroll in the list's saveable state), so both now fill in silently. The flag is read in
    composition, so the node turns live at the same recomposition that takes a kept count away: by
    that frame the typed change has sent the search out (Searching, or Idle under two letters). Read
    inside the semantics block, as first built, it reached the node as soon as it changed (ui 1.12.1
    `OwnerSnapshotObserver.kt:44-48`, `LayoutNode.kt:430-446`), while the description was still the
    kept count, and Android's delegate posts its check at once (`…DelegateCompat.android.kt:2295-2305`):
    TalkBack 16 said the kept count before the first typed letter's echo (the A20 review). The typed
    query's count then arrives after the search's debounce, to a node already live; Android sends it
    as a content-description change whatever the node is, TalkBack reads the live region from the
    node info built at that moment (`:814`), and CMP reads it from the node at the sync that carries
    the count. TalkBack 16 says the first typed count (the review); VoiceOver's is on the owner's
    iPhone checklist. With the focus kept in the field the list keeps the filter item composed while
    it is scrolled away, the same node with the same count, which CMP does not announce again. The
    debug harnesses' search (`LaunchRequests.search`) does not go through the field, so its count is
    not announced unless the field was typed into first, and a listening check types into it.
  The surah matches are not counted (no string for it); they are the rows directly below.
- **The search hit's reference** reads "Al-Baqarah · 2:255" (`:774`, `:786`): the "·" as a word and
  "2:255" as a clock time. Its `Text` speaks "Al-Baqarah, Ayah 255" (the name, then `quran_ayah_n`).
- **The Arabic size slider** reads a bare number with no name (`ReadingSheet.kt:131`). It gets
  `contentDescription` = "Arabic size" (`quran_sheet_size`) and `stateDescription` = the size in the
  interface's digits; the caption row above it (`:114-117`), which says the same, is cleared. Two
  existing tests read that caption row's text and are rewritten against the slider node in the
  same commit: `ReadingSheetTest.theSizeCommitsOnceWithEveryOtherSettingKept` (its "28" and "32")
  and `AdhkarScreenTest.theReadingSheetShowsTheSizeThePreviewAndTheInterfacesToggles` (its
  `quran_sheet_size` and "28", `:459-460`). `hasText` does not match a `StateDescription` or a
  `ContentDescription`, so both would go red otherwise.
- **The widget previews** in Appearance read sample times as real ones
  (`AppearanceSettingsScreen.kt:169-174`, `:192-196`). Both components are cleared from semantics
  at their own root (`WidgetPreview.kt`, `AyahWidgetPreview.kt`), not at the two call sites, so the
  component itself is what the test checks and every caller gets it: Appearance, where the
  headings above them (round 1) already say what they are, and onboarding's widget step
  (`OnboardingScreen.kt:191`), whose preview shows sample times too and whose headline ("On your
  home screen") says what the picture is.
- **Information rows** (sr-rows' first half). A `TaqwaRow` with no `onClick`, no `toggle` and no
  `selected` gets no modifier at all today (`TaqwaCard.kt:126-140`), so its label and its value are
  two stops: City, Country and Time zone at `LocationSettingsScreen.kt:85-98`, and every other
  plain value row. Such a row gains `Modifier.semantics(mergeDescendants = true) {}`, so it is one
  stop, "City, Tripoli". A clickable child in its trailing slot stays a stop of its own, since a
  merge stops at a descendant that merges itself. Rows that click, toggle or select are unchanged.
- **The reciter's monogram** letter (`RecitationUi.kt:56-77`) is decoration beside the reciter's
  name and is cleared.
- **The downloads list.** Each row's number, name and size are three stops, and "Delete" does not
  say what it deletes (`RecitationDownloadsScreen.kt:139-191`). Two stops each, with no layout
  touched: the number and size `Text`s are cleared (`clearAndSetSemantics {}`), and the name
  `Text` carries all three as its description, "36, Ya-Sin, 6.1 MB" (the number in the interface's
  digits and the size as drawn, joined as CMP joins descriptions), keeping its own text so tests
  still find it by name; the Delete box's `clickable` gains `Role.Button`, and after it
  `clearAndSetSemantics { contentDescription = "Delete Ya-Sin, 6.1 MB" }`
  (`recitation_downloads_a11y_delete`). Cleared, the box has no `Text` child, so Android names the
  role (`…DelegateCompat.android.kt:631`) and CMP, which collects a merging element's children's
  words after its own (`Accessibility.ios.kt:2040-2130`), no longer reads "Delete Ya-Sin, 6.1 MB,
  Delete". The draft's wrapper `Row` around the three texts is not used: centring in two steps
  (the row's, then the wrapper's) rounds each half pixel up once more, so where both remainders are
  odd the number and the size move down a pixel at default settings (at density 2.625: a 137 px
  row, the name 58 px, the number 53 px, placed at 43 instead of 42), which neither the
  simulator's 3x nor a 3.0 emulator would show.
- **Manual adjustments.** "−" and "+" have no prayer and confirm nothing
  (`ManualAdjustmentsScreen.kt:250-290`, `:312-329`). The label column becomes one adjustable
  node: `contentDescription` = the prayer, `stateDescription` = "+5 min, 5:17" (the drawn offset and
  the drawn time), `ProgressBarRangeInfo(minutes, −59..59, steps = 117)` and `setProgress` that
  rounds to whole minutes and calls the row's own `onChange` (so the confirm sheet for an early
  time still asks). Android steps by 118 / 118 = 1 minute, iOS by 118 / 117, which rounds to 1.
  TalkBack speaks the focused node's new state after each swipe. VoiceOver is expected to read the
  new value, but CMP 1.12.1 gives it the value cached at the last sync (`Accessibility.ios.kt`:
  `updateProgress` only calls `setProgress`, and `accessibilityValue` comes from
  `getCachedIfAlive`), so whether it says the new offset or the one before is for listening
  (listening checklist). The offset text between the buttons is
  cleared (the state says it); the two buttons keep their nodes for Voice Access and Voice Control.
- **Buttons say "button"** (sr-roles, an Android finding): `TaqwaPrimaryButton` and
  `TaqwaTextLink` (`TaqwaButton.kt:42`, `:61`), plus the reader header, transport and tasbeeh
  buttons above. A role alone is not enough where the button holds its label in a `Text`: Android
  turns a `Role` into a class name only `if (semanticsNode.isFake ||
  semanticsNode.replacedChildren.isEmpty())` (`…DelegateCompat.android.kt:631`), which round 1's
  ledger already records for rows. So each such button gets, after its `clickable`,
  `clearAndSetSemantics { text = AnnotatedString(label) }` (or its `contentDescription`, where it
  has one): the node then has no children, its words are its own, and a test still finds it by
  them. That is `TaqwaPrimaryButton`, `TaqwaTextLink`, the "Aa" header button, the downloads'
  Delete and the tasbeeh chips (`Role.RadioButton`). The buttons that draw a bare `Canvas` glyph
  (the transport, the tasbeeh plus) have no semantics children already. A glyph on a
  `background(…, shape)` or inside a `clip(…)` on a node of its own is not childless, since both
  set `Shape` semantics there, so the play disc and the header's buttons, the book switch among
  them, are cleared too.
  The clearing is after the `clickable`, so the `clickable`'s role, click, label and enabled
  state, applied after it as the chain is built tail to head, survive it ("The owner's rules").
  The tests assert the condition Android reads, that the button node has no children, not just
  the `Role` key, which the iOS harness shows whether or not Android would hear it.
- **Prayer, sideways.** The two panes of `LandscapeBody` (`PrayerScreen.kt:275-301`) are each
  `isTraversalGroup`, so the countdown is never read between timeline rows.

**Strings:** `recitation_downloads_a11y_delete`.

**Collides with:** nobody. The reading sheet and the reader header are shown by Dev 1's screens,
but their files are not in Dev 1's list and no parameter changes. `TaqwaCard.kt` draws rows on
every screen, Dev 1's `DownloadSheet` among them; the merge changes only how a plain row is read,
and `scripts/test.sh` after each rebase is the check that no other session's test counted a plain
row's label and value as two nodes. `WidgetPreview.kt` reads `:widgetcore`'s `WidgetContent`,
which Dev 2's B16 may change; the edit there is one modifier on the root `Row`.

## 6. Widget sentences

**What happens today.** The prayer widgets read as fragments: no Glance node has a description
(`TaqwaGlanceWidget.kt:186-401`), and the iOS views have no accessibility modifiers at all
(`TaqwaWidgetViews.swift:293-497`). At 130–200 % font the Android widgets' fit, computed from the
cell in dp as if text were at 100 % (`TaqwaGlanceWidget.kt:126-180`), overflows.

**Design.** This lands after Dev 2's widget work (B16 the honest countdown, B35 the ring, B36 the
minute digit, B37 the short names) is on main, and uses its derived countdown: B16's
`countdownMinutes: Int64?`, nil when the app has no honest number.

- **One sentence, built once.** `PrayerWidgetSpeech` in `:widgetcore` (`commonTest`), the twin of
  round 1's `AyahWidgetSpeech`: from the next prayer's display name, the remaining minutes (or
  null), its clock time and the platform's own pieces, it returns "Dhuhr in 1 hour 5 minutes, at
  13:42", "Dhuhr in under a minute, at 13:42", or, with no honest countdown, "Dhuhr, 13:42". The
  medium widget and the two-column Android card add the day's rows after it: ". Fajr, 5:10.
  Dhuhr, 12:52 …".
- **The words.** The templates are the app ring's own (`prayer_a11y_countdown` and `_soon`),
  copied byte for byte into Android's `values*/strings.xml` (`widget_prayer_a11y_countdown`,
  `widget_prayer_a11y_countdown_soon`, seven folders) and iOS's `Localizable.strings`
  (`prayer_widget_a11y_countdown`, `prayer_widget_a11y_countdown_soon`, seven `.lproj`), with
  `%n$s` as `%n$@` on iOS. The duration is the platform's own words in the widget's language: on
  Android `android.icu.text.MeasureFormat` (`FormatWidth.WIDE`, the mirror's language tag), on iOS
  `DateComponentsFormatter` (`.full`, hours and minutes, its calendar's locale set to the mirror's
  language). No new plurals.
- **Android.** `WidgetCard`'s clickable root gets `GlanceModifier.semantics { contentDescription =
  sentence }` (Glance 1.1.1, `androidx/glance/semantics/SemanticsModifier.kt:29`), so the one
  target reads as one sentence.
- **iOS.** Every family's root view gets `.accessibilityElement(children: .ignore)` and
  `.accessibilityLabel(sentence)`, as round 1 did for the ayah card. The rectangular lock screen
  widget adds its "then" line (`TaqwaWidgetStrings.then`, existing).
- **Large font on Android.** The fit decisions (which layout, which sizes) measure with the
  phone's own scale (`TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`) instead of assuming 100 %,
  and drop to the next simpler layout when the scaled text does not fit. At font scale 1 the
  scaled size equals today's, so every decision is today's.
  - **The stacked card again, its clock line left out where it would be cut** (the owner's answer
    of 29 November 2026 to W6, which replaces the answer of 28 November and W6b). A two-column card
    that gives way takes the stacked card, "Fajr in" over the number, as round 2 drew it. Above
    100 % each countdown block's lines are counted at their own height by their script, measured on
    the phone (`WidgetCountdownFaces.lines`: the line as the widget's TextView lays it out, never
    shorter than the 15/11 line model, which Latin keeps; on Android 16 an Arabic heading and
    Arabic-Indic digits draw 1.70 of their size, Bengali 1.47; Android 9's fonts stay within the
    model). The heading, whose Text draws two lines at most, counts its two lines wherever it is
    wider than the block or the card it is drawn in (its width measured in the bold face, 2 dp left
    for the pixels' rounding; the two lines never shorter than twice the model's line). A clock line
    that would not fit whole under the number, in a stacked card or in the two-column card's block,
    is left out rather than drawn cut; a column over its height by no more than 0.01 dp, a float's
    rounding of round 2's own exact fit, fits. The heading and the number keep the sizes their card
    gives them, and TalkBack's sentence still says the time. Where even the stacked card's heading
    and number would not fit the card whole (owner call A2, choice 3, his pick of 30 November
    2026), the stacked card is still
    drawn, with its number shrunk to what the column leaves it: the largest number, as drawn, whose
    line by its script fits the card's height inside its padding beside the heading at the size it
    is drawn (on its two lines where it wraps) and a tenth of the number between them, the sp found
    through the phone's own scale. The heading keeps the size round 2's stacked card gives it, not
    its 100 % size as round 2's own shrink draws it, since the heading is what large text is for and
    the number is the larger text by far. In wide cells 80 to 100 dp tall that size (about 11 sp,
    at or just above the stacked card's floor) is below the 12 dp heading of the two-column card
    the cell draws at 100 %; the owner kept that rather than floor the heading there too (A2, 3b,
    not built). The number never grows, and the clock line is left out by the same check. The
    number is never smaller than the larger of the card's number in that cell at 100 % and the
    single cell's card's number at the phone's size; only where it would have to be does a wide
    card give way further, to the single cell's card. On Android 14 and later (its own curves), on
    the launcher's own 4x1 (396 × 118 dp) that is the stacked card at 130, 150 and 200 %, in Latin, Arabic-Indic and Bengali
    digits alike. At 100 % and below nothing is measured and every card is the one it was; the
    two-column cells and their Sunrise rows are unchanged at every size.
  - **Android 8 and 9.** Before Android 10 Glance draws `FontWeight.Medium` bold, and Roboto Bold's
    digits are wider than the fit's 0.56 em ("3:52" is 1.99 em against the model's 1.96), so the
    stacked card's number, sized to fill its width, ended in an ellipsis. Below Android 10 every
    countdown is sized by the wider of its measured width in that face
    (`WidgetCountdownFaces.widthEm`) and the model's; the stacked card's number leaves 2 dp of its
    width for the pixels' rounding. The two-column block stays "12:34" wide by the model and 6 dp
    more wherever the measured number fits it with 2 dp to spare, Roboto Bold's "12:34" (2.56 em)
    among them, so a Latin card is the one from Android 10; it widens to the measured width only
    where the number would not fit, Bengali digits of ten hours or more ("১২:৩৪", 2.80 em). Only the
    number changes: the texts beside it (the stacked card's heading and clock line, the block's, the
    strip's label and time, the single cell's short name) are sized from the number the model's width
    gives, so they keep the sizes they have from Android 10. From Android 10 nothing changes.
- **Widget high contrast (item 9's widget half).** `WidgetPalette` gains high-contrast variants on
  the same rule as §4: 4.5 : 1 for text and 3 : 1 for edges against each widget background. The
  audit's starting values are accent text #8A6100 (5.31 : 1 on the light card), a higher
  secondary alpha than today's 0.62, and Translucent floored at 0.85; Task 10 measures each
  against the backgrounds before it fixes them. Android chooses them in
  `provideGlance` from the same two settings as §4, read at each redraw; iOS from
  `@Environment(\.colorSchemeContrast) == .increased`. The in-app preview follows the app's own
  flag.

**Why the default UI cannot change.** Descriptions and labels draw nothing; the fit is today's at
font scale 1; the palette variants exist only under the phone's setting.

**Strings:** Android `widget_prayer_a11y_countdown`, `widget_prayer_a11y_countdown_soon`; iOS
`prayer_widget_a11y_countdown`, `prayer_widget_a11y_countdown_soon`. Their translations are the
Compose ones already in the repository.

**Collides with:** Dev 2 (the widgets, B16/B35/B36/B37, and `:widgetcore`'s short names). Waits
for that branch to reach main.

## 7. Large-text clipping

Each fix shows only where text is cut today; each is proven unchanged at font scale 1 by a UI test
that asserts the old size.

- **The tab bar** is a fixed 60 dp (`TaqwaTabBar.kt:152`); "Paramètres" and "Pengaturan" lose
  their second line at 200 %. It becomes `heightIn(min = BarHeight).height(IntrinsicSize.Min)`,
  the pattern `TaqwaSegmented` already uses and tests (d79afde5). At 100 % the tallest tab is
  22 + 5 + one line, under 60, so the bar is 60.
- **Settings values** end in "…" at 150–200 % (`TaqwaCard.kt:176-185`). From font scale 1.5,
  the audit's own threshold ("At 150% and above, put the value on its own line under the label"),
  a value that would be cut on the label's line goes on its own line under the label,
  start-aligned, uncut; below 1.5 the old measuring runs unchanged, ellipsis and all. The draft's
  gate, any scale above 1, is not used: its trigger (label, gap and value wider than the row) is
  already true at 100 % for rows whose value is cut by design (the label keeps 60 % of the row,
  `TaqwaCard.kt:73-78`; Calculation method's value is one, and the plan's own test pins its
  ellipsis), so from 101 % such rows would have restacked where no large text cuts anything.
  From the row's own measurements a design cut and a large-text cut cannot be told apart, and
  measuring at 100 % does not help either, since a design-cut value loses a little more of itself
  at every scale above 1. So the rule takes the audit's threshold, from which every cut value is
  shown whole, the design cuts included (the audit's first example, "Muslim World …", is the
  calculation method, a design cut on a narrow phone), and leaves 101–149 % as it is today,
  large-text cuts in that range included (owner question 10). The rows grow taller in lists that
  already scroll; nothing else on the screen gives up room, which is the difference from the
  tasbeeh's sideways chip column (below), whose width is the counting pane's.
- **The two rings.** The countdown ring (`CountdownRing.kt:39-44`) and the tasbeeh counter
  (`TasbeehScreen.kt:581`) are fixed boxes, so their numbers run over the stroke at iOS's largest
  sizes and from 150 % in Indonesian and Turkish. The rule has three parts.
  - **When it grows: line by line.** A pure `ringDiameter` (`RingSizing.kt`, `commonTest`)
    returns the base diameter at font scale 1, and above it still the base for as long as every
    line of the text lies inside the stroke at its own height. Each line is centred on the ring's
    vertical axis, so what must fit is that line's own box: its half-width, and its edge farther
    from the block's centre. Past that it returns the smallest ring whose inside (the stroke is
    9/196 of the diameter) holds every line's box. Measuring the block as one box would grow the
    ring well before any glyph reaches the stroke: "10:00:00" is 149 dp of the 178 dp inside
    (`CountdownRing.kt:54-56`) and sits mid-height, so the corners of the block, about 149 × 86 dp,
    leave the inside at about 104 %, while the line's own ends reach the stroke only at about
    113 %. The thresholds are characterized on today's code first, with each line's longest real
    string across the eight folders at font scales 1.15 and 1.3, and the pure test's numbers are
    the ones measured there.
  - **How far it grows: never past the room its caller gives.** The result is never below the
    base and never above the room, and a caller whose room is its base gets its base. Upright
    Prayer, whose page scrolls, gives the width of the ring's row. Sideways Prayer gives the
    diameter it already shrank for the pane's height (`PrayerScreen.kt:272`), so it does not grow.
    The tasbeeh gives what its counting surface leaves: above font scale 1 only, `CounterStack`
    lays out with a `Layout` of its own (the same four blocks, the same 28, 20 and 12 dp gaps,
    centred as `Arrangement.Center` centres them) that measures the dhikr, the part line and the
    hint first and offers the ring the height that is left, never less than its base. So a grown
    ring cannot push the dhikr off the top or the hint off the bottom, upright or sideways (where
    `TasbeehScreen.kt:388` shrinks the base for height). At font scale 1 `CounterStack` is today's
    `Column`. Where the room is the base (sideways Prayer, a tasbeeh whose blocks already fill its
    surface), the ring's text can still reach the stroke at the largest sizes, as it does today.
  - **How it is drawn.** At font scale 1 `RingBox` is today's code itself, `Box(size(base),
    contentAlignment = Center) { ring(base); Column(CenterHorizontally) { lines() } }`, so no
    pixel and no rounding moves. Above it, a `SubcomposeLayout` measures each line, chooses the
    diameter, then composes `RingArc` at that diameter, so the stroke keeps its 9/196 share. The
    countdown's own font keeps scaling with the base diameter, not the grown one.
- **Tasbeeh.** The hint's box is a fixed 28 dp (`TasbeehScreen.kt:497`) and becomes
  `heightIn(min = 28.dp)`. The part reminder (`:620-639`) is a `Row` that runs off the edge; above
  font scale 1 it is a `FlowRow` with the same spacing, one line when it fits. The sideways chip
  column (`ChipColumnWidth`, 220 dp) is not changed: a reader's own long phrase is cut there at
  100 % by design, so no width rule can tell large-text cuts from those.
- **The reader's title and caption** are one line with no ellipsis (`ReaderHeader.kt:98-107`);
  at the largest sizes the title reads "Al-". Above font scale 1 both may take two lines. At 100 %
  they stay one line (owner question 6), and the Bengali title takes the 1.8.0 type's shrink
  (below).
  - **The Bengali title at 100 %** (the owner's answer to A53, 28 November 2026, built on the 1.8.0
    type, `font/manrope` 594d77dd0, which this branch now sits on). Under the Bengali interface the
    title is the surah's Latin name, and at 100 % it shrinks on its one line as it does under the
    Latin-script interfaces, so the longest names, which broke at their hyphen and showed "Al-" on a
    360 dp phone (Al-Mumtahanah on the Pixel, four names on the iPhone simulator), are whole. The
    caption, in Bengali words, is drawn as before. Above 100 % the Bengali title keeps this
    section's two lines with whole words and its held height, so the header does not move from one
    surah to the next: the shrink applies only where the header gives the title one line.
  - **The Bengali title above 100 % on Android** (the owner's answer to OB1, 29 November 2026,
    choice 2). Android's line breaker ends no line after a hyphen while hyphenation is off, Compose's
    default, so the two-line fit found no whole-word layout for a name wider than its line at the
    default size's size and drew it broken inside its word on two lines ("Al-Mumtahana" over "h" on a
    360 dp phone from 115 %; 34 to 39 names on a 320 dp one), a line taller than the Mushaf's held line,
    so a page turn into and out of Al-Mumtahanah's pages moved the page. Now a title whose line
    breaker may not end a line between its words (`latinTitleFit`) takes one line: at the size from its
    own down to the default size's at which it fits it, as before, and where none does, at the size
    the default size draws it at, in that size's own pixels (`ShrunkAsAtDefault`): whole where it is
    whole there, cut at the shrink's floor on its one line where it is cut there (Al-Mumtahanah,
    Al-Muzzammil and Al-Muddaththir on 320 dp, A53b), never smaller and never larger. "Ali 'Imran"
    still wraps at its space. This is Android's alone (`titlesStepDownOnOneLine`): the iPhone's breaker
    ends a line after a hyphen, and the iPhone keeps round 2's two lines for every name, as before. On
    a 320 pt iPhone (an SE, 12 mini or 13 mini at Display Zoom) those leave 14 names broken inside a
    word above 100 %, as since round 2 (the iOS sweep prints them): Al-'Ankabut, Al-'Adiyat and
    Muhammad, which have no break even there, and Al-Mumtahanah, Al-Munafiqun, Al-Muzzammil,
    Al-Muddaththir and Al-Ghashiyah ("Al-Mumt" over "ahanah"), every letter shown; Al-Mu'minun,
    Al-Mujadilah, At-Taghabun, Al-Mutaffifin, Al-Bayyinah and Al-Humazah take "Al-" over the word less
    its last letter. The owner's call B1 of 1.8.0. Nothing changes at 100 % or under any other
    interface. What holds it: `ReaderTitleBreaksTest` (host and iOS) holds the decision, laying the
    names out as Android breaks them from the emulator face's widths, since the iPhone simulator
    cannot, with its own model of the stepped size; the iOS test
    `aTitleWithNoWholeWordLayoutIsDrawnAsAtTheDefaultSize` turns the step-down on to hold the
    composable's side (one line, the step-down wired in) and `ShrunkAsAtDefault`'s size under iOS's
    straight-line scaling; the size in Android's own pixels under its curve (`atLeastSp`) only the
    devices step's crops of the title at 100, 130 and 200 % hold, until a host test can lay the
    header out under Android's curve.
- **The surah number circle** is a fixed 30 dp (`QuranRootScreen.kt:643-651`). Above font scale 1
  it stays today's 30 dp box until the number, measured on one line, is wider than the circle's
  inside, 28 dp (30 less its 1 dp border on both sides): from there today's digits run onto the
  border, and from 30 dp they wrap onto a second line. Past that it is a square around the number,
  so still a circle, whose inside holds the number's width and its font size:
  `max(30 dp, hypot(width, font size) + 2 dp)`. The number's line box is not the measure: its
  `Text` sets only a font size and inherits Material's `bodyLarge` from `TaqwaTypography` (24 sp
  line height), so its box can be much taller than its digits, and the box's corners would leave
  a 30 dp circle before any digit reaches the border, which is the rings' block-corner problem
  again. The threshold is characterized on today's code with "114" in the interface's digits at
  1.15 and 1.3, with the app's typography provided as `LocalTextStyle` (the iOS harness does not
  compose `MaterialTheme`). At 100 % it is 30.
- **The downloads number column** is a fixed 40 dp (`RecitationDownloadsScreen.kt:155`). Above
  font scale 1 it is as wide as "114" in the interface's digits plus its 6 dp gap, if that is more
  than 40, for every row, so the names still start on one line. It takes that width only where the
  row still has the widest size and the Delete whole after it and some width for the name; where it
  has not, the column is 40 dp and the row is today's (amended after the device step: in Urdu at
  200 % on a 360 dp phone the wider column left the name no width, so its node, which carries the
  row's words, left the tree TalkBack is given, and the Delete was cut).
- **Letters inside drawings** (vm-graphic-text): the reciter monogram's letter (`RecitationUi.kt:84`,
  half the disc in sp), the compass letters (§2) and the mini dial's N. Each is sized in sp inside
  a drawing sized in dp, so at large sizes it outgrows its drawing. Each is drawn at a pure
  `drawnLetterSize(nominal, scaled, cap)` = `min(scaled, max(nominal, cap))`, where `nominal` is
  today's size at 100 % in dp, `scaled` today's size at the phone's text size (the sp converted
  to dp, so Android 14's curve is the platform's own), and `cap` the largest size whose ink still
  lies inside the drawing: the disc for the monogram, the tick ring's inner edge for the compass
  letters and the N. So the letter is today's at 100 %, grows with the text size exactly as today
  until its ink would leave the drawing, and stops there; where the drawing is so small that even
  today's 100 % letter leaves it, the letter stays its 100 % size. The cap is a share of the
  drawing (of the disc's diameter, of the dial's), characterized on today's code from the ink
  itself: each real letter (every reciter's initial; the four cardinals in all seven languages)
  drawn alone into an image at rising sizes, and its pixels read. Not a box: a line box, and even
  the glyph path's bounding box, leave a round drawing at their corners before the ink does, the
  rings' block-corner problem again, and a cap set there would make the letter smaller than
  today's at sizes where today's still fits. The draft converted all three to dp, which equals
  today's at 100 % but is smaller for every large-text user from 101 %, where nothing overlaps, the
  very change round 1 ruled out ("for a large-text user a smaller Al-Fatihah is a change"), and it
  kept the 7 dp N unreadable for the people who enlarged their text.
- **The "Back to ayah" pill** (`PlayerBar.kt:630`) becomes `heightIn(min = 32.dp)`.
- **Prayer, sideways, and the no-location screen.** The ring's pane (`PrayerScreen.kt:276-283`) and
  `NeedsLocationBody` (`:727-735`) cannot scroll, so at large text their buttons fall off. Above
  font scale 1 only, each becomes `verticalScroll(rememberScrollState(), overscrollEffect = null)`
  inside a `BoxWithConstraints`, with `heightIn(min = maxHeight)` and its `Arrangement.Center`
  kept, which centres as at the same size today while the content fits, and a drag on a column
  that fits moves nothing. At font scale 1 both are today's code, with no scroll container
  ("The owner's rules": a scroll whose content fits still stretches on Android and bounces on
  iOS under a drag).
- **Surah | Juz | Bookmarks** was fixed in its height by d79afde5. A UI test at 360 dp and font
  scale 2 with the three Quran labels decides whether anything is still cut; if it is, each option
  gets `weight(1f)` only above font scale 1.
- **Elsewhere, with their items:** the player bar's rows (§3, Task 8, Dev 1), the Qibla column and
  compass letters (§2, Task 9, Dev 2; `drawnLetterSize` itself lands with the monogram in Task 6),
  the Android widgets (§6, Task 10, Dev 2).

**Strings:** none.

**Collides with:** nobody for Tasks 6 and 7.

## Platform facts verified in the sources

Compose Multiplatform 1.12.1 for iOS (`org.jetbrains.compose.ui:ui:1.12.1` sources, `iosMain`):
- `stateDescription` is the element's `accessibilityValue`
  (`SemanticConfigurationUtils.ios.kt:145-148`). With a `ProgressBarRangeInfo` and no
  `stateDescription`, the value is an unlocalized "NN%" (`:161-166`).
- `liveRegion` adds `UIAccessibilityTraitUpdatesFrequently`; the mode (polite or assertive) is
  ignored (`:63-68`).
- On each sync where a live-region node's label or value differs from before, including its first
  appearance, CMP posts `UIAccessibilityAnnouncementNotification` with "label, value"
  (`Accessibility.ios.kt:1570-1603`). Only the last such announcement of a sync is posted
  (`:1507`, `:1598`), after the layout notification (`:1721-1724`). The node must carry the
  property itself: CMP reads the unmerged config (`:1570`). Syncs run at most every 100 ms while
  VoiceOver reads the tree (`:1296-1301`). A live node whose new label and value are both null
  posts nothing (`:1594`), so a description taken away is silent.
- A focused element whose value changes gets no announcement: the layout notification names no
  element when focus stays (`:1735-1741`).
- A semantic `onClick`'s label is the `accessibilityHint` (`:251-252`).
- Which nodes become VoiceOver elements (`SemanticsNodeUtils.ios.kt:295-329`): a merging node
  always; a speaking node (one with a description, text, editable text, state, toggle, selection
  or range info, `:348-356`) with children when, walking up, a traversal group is reached before a
  merging node, and the `LazyColumn` is a traversal group (`foundation`, `LazyLayoutSemantics.kt:181`).
  An element's children are not offered to VoiceOver as elements of their own
  (`Accessibility.ios.kt:221-227`, `:576-582`), and a merging element's label collects its
  children's descriptions after its own, as TalkBack does (`:2040-2130`).
- An adjustable node steps by `range / steps` (`:286-292`), a division by zero at `steps = 0`.
- `isTraversalGroup` becomes a semantic-group container (`:232`). `paneTitle` is not mapped.
- `Role.Switch` adds the toggle-button trait from iOS 17 (`SemanticConfigurationUtils.ios.kt:126-130`).
- Custom actions are mapped (`SemanticConfigurationUtils.ios.kt:208-215`); `OnLongClick` is not.
- Bold Text: +200 to every weight, read once (`ui-text`, `FontFamilyResolver.ios.kt:24-33`).
- Font scale: the content size category mapped linearly to at most 1.8, read from the trait
  collection (`ui`, `Extensions.ios.kt:53-80`).

Compose UI and foundation 1.12.1, common to both (`ui` `LayoutNode.kt`, `foundation`
`Clickable.kt`, `Scroll.kt`, `AndroidOverscroll.android.kt`, `cupertino/CupertinoOverscrollEffect.ios.kt`):
- A node's semantics are built tail to head over its modifier chain (`LayoutNode.kt:468-483`), so of
  two modifiers that set the same property the one nearer the head wins. A `clickable`'s
  `applySemantics` sets `onClick(label = onClickLabel)` (`Clickable.kt:2009-2019`): a semantic
  `onClick` placed after it is overwritten, label and all, and one placed before it wins.
  `clearAndSetSemantics` clears only what is tail-ward of it and the node's children, not a
  `clickable` before it.
- `verticalScroll` is enabled by its `enabled` flag alone, not by the content's size
  (`Scroll.kt:363-394`), so a scroll whose content fits still takes a vertical drag, and the
  unused part of it goes to the overscroll effect: Android's stretch (`applyToScroll`,
  `AndroidOverscroll.android.kt:539ff`) or CMP's rubber band (`CupertinoOverscrollEffect.ios.kt:255ff`).
  `verticalScroll(state, overscrollEffect: OverscrollEffect?)` (`Scroll.kt:277`) takes `null`
  for none.

androidx Compose UI 1.12.1 for Android (`AndroidComposeViewAccessibilityDelegateCompat.android.kt`):
- `liveRegion` sets `AccessibilityNodeInfo.liveRegion` from the node's own config (`:814-818`).
- A `Role` becomes a class name or role description only on a fake node or one with no semantics
  children: `if (semanticsNode.isFake || semanticsNode.replacedChildren.isEmpty())` (`:631`).
  A button whose label is a `Text` child stays an `android.view.View` unless that child is
  cleared. A node's `Text` sets the text class first and the role's class overwrites it (`:622-646`).
- Property-change events go only to nodes that were in the previous sync:
  `previousSemanticsNodes[id] ?: return@forEachKey` (`:2518`). A node that appears gets no event
  of its own; its nearest merging ancestor gets `CONTENT_CHANGE_TYPE_SUBTREE` (`:2412-2448`).
  On a node that persists, a new or changed `contentDescription` sends
  `CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION` (`:2661-2667`), and a changed `Text` (with most other
  properties) `CONTENT_CHANGE_TYPE_UNDEFINED` (`:2836-2861`).
- A `stateDescription` change sends `TYPE_WINDOW_CONTENT_CHANGED` with
  `CONTENT_CHANGE_TYPE_STATE_DESCRIPTION`, then `UNDEFINED` (`:2551-2565`); so does any
  `ProgressBarRangeInfo` change (`:2589-2603`). Unchanged values send nothing (`:2534`).
- Without a `stateDescription`, a progress node's state is the delegate's own percent
  (`:3555-3565`).
- Scroll forward and back on a `setProgress` node step by `range / (steps + 1)`, or `range / 20`
  with no steps (`:1514-1527`).
- A text field is a merging node, and a placeholder in its decoration is part of it
  (`:3578-3589`, `:3631-3640`).
- `paneTitle` is mapped (`:1069`) with pane appear and disappear events (`:2478-2500`).
- Bold text: `Configuration.fontWeightAdjustment` added to every weight from API 31
  (`ui-text-android`, `AndroidFontResolveInterceptor.android.kt:34-76`).
- `Dp.toSp()` uses the font-scale converter's inverse, so a size converted from dp draws at that
  dp on every scale (`ui-unit-android`, `FontScaling.android.kt:39-45`, `AndroidDensity.android.kt:43-44`).

Android SDK (`platforms/android-*/android.jar`): `UiModeManager.getContrast` and
`addContrastChangeListener` absent at 32, present at 34 (API 34 by the documentation; no 33 jar is
installed); `AccessibilityManager.isHighContrastTextEnabled` and
`addHighContrastTextStateChangeListener` absent at 35, present at 36. Glance 1.1.1 has
`GlanceModifier.semantics { contentDescription }`. The Kotlin/Native 2.4.10 UIKit klib has
`UIAccessibilityDarkerSystemColorsEnabled`, its status notification, and
`UIAccessibilityIsBoldTextEnabled`.

Not verifiable from sources, so left to the listening checklist: what TalkBack and VoiceOver
actually say for each of these, whether TalkBack speaks a focused node's state change every time
(the tasbeeh relies on it), whether VoiceOver's own speech after a double-tap collides with
CMP's announcement, whether TalkBack speaks two live regions that change in the same frame (the
Qibla's subtitle and dial) and in which order, how the tasbeeh's rollover a second after the
hundredth count sounds on each, whether TalkBack also speaks the tasbeeh surface's new
description when the round or the part changes with its state, and whether a screen reader reads
the seek line's new minute after a swipe, since the seek lands when the player reports it, a
moment after the swipe returns. No design in this round relies on TalkBack speaking a live region
that appears rather than changes.

## Strings

New Compose keys go into all eight folders under `shared/src/commonMain/composeResources`
(`values`, `-ar`, `-bn`, `-fr`, `-id`, `-in`, `-tr`, `-ur`), `values-in` synced from `values-id`
with `tools/sync-indonesian.py`. Android app keys go into the seven `androidApp/src/main/res/values*`
folders and iOS keys into the seven `iosApp/TaqwaWidget/*.lproj`. No `\'` in Compose resources;
Bengali in NFC; plurals carry CLDR's categories. All translations are mine and need the owner's
native review.

| Key | en | ar | bn | fr | id, in | tr | ur |
|---|---|---|---|---|---|---|---|
| `tasbeeh_a11y_count` | %1$s of %2$s | %1$s من %2$s | %2$s-এর মধ্যে %1$s | %1$s sur %2$s | %1$s dari %2$s | %1$s, toplam %2$s | %2$s میں سے %1$s |
| `tasbeeh_a11y_next` | %1$s. Next, %2$s | %1$s. التالي: %2$s | %1$s। এরপর %2$s | %1$s. Ensuite, %2$s | %1$s. Berikutnya, %2$s | %1$s. Sıradaki: %2$s | %1$s۔ اگلا: %2$s |
| `tasbeeh_a11y_set_complete` | %1$s. Round complete | %1$s. اكتملت الجولة | %1$s। রাউন্ড সম্পূর্ণ | %1$s. Série terminée | %1$s. Putaran selesai | %1$s. Tur tamamlandı | %1$s۔ چکر مکمل |
| `tasbeeh_a11y_round` | Round complete. %1$s, round %2$s | اكتملت الجولة. %1$s، الجولة %2$s | রাউন্ড সম্পূর্ণ। %1$s, রাউন্ড %2$s | Série terminée. %1$s, série %2$s | Putaran selesai. %1$s, putaran %2$s | Tur tamamlandı. %1$s, %2$s. tur | چکر مکمل۔ %1$s، چکر %2$s |
| `tasbeeh_a11y_count_action` | Count | عُدّ | গুনুন | Compter | Hitung | Say | گنیں |
| `tasbeeh_a11y_name_round` | %1$s, round %2$s | %1$s، الجولة %2$s | %1$s, রাউন্ড %2$s | %1$s, série %2$s | %1$s, putaran %2$s | %1$s, %2$s. tur | %1$s، چکر %2$s |
| `qibla_a11y_turn_right` (plural) | Turn right about %1$s degrees | استدر يمينًا حوالي %1$s درجة; few: %1$s درجات | ডানে প্রায় %1$s ডিগ্রি ঘুরুন | Tournez à droite d’environ %1$s degrés | Belok kanan sekitar %1$s derajat | Yaklaşık %1$s derece sağa dönün | تقریباً %1$s درجے دائیں مڑیں |
| `qibla_a11y_turn_left` (plural) | Turn left about %1$s degrees | استدر يسارًا حوالي %1$s درجة; few: %1$s درجات | বাঁয়ে প্রায় %1$s ডিগ্রি ঘুরুন | Tournez à gauche d’environ %1$s degrés | Belok kiri sekitar %1$s derajat | Yaklaşık %1$s derece sola dönün | تقریباً %1$s درجے بائیں مڑیں |
| `recitation_a11y_position` | Position | الموضع | অবস্থান | Position | Posisi | Konum | مقام |
| `recitation_a11y_position_state` | %1$s of %2$s | %1$s من %2$s | %2$s-এর মধ্যে %1$s | %1$s sur %2$s | %1$s dari %2$s | %1$s, toplam %2$s | %2$s میں سے %1$s |
| `recitation_downloads_a11y_delete` | Delete %1$s, %2$s | حذف %1$s، %2$s | %1$s মুছুন, %2$s | Supprimer %1$s, %2$s | Hapus %1$s, %2$s | %1$s sil, %2$s | %1$s حذف کریں، %2$s |

Points for the reader:
- **Arabic.** Qibla buckets are 15–180, so the count noun is singular (درجة) for every bucket but
  105, which takes the plural (درجات, CLDR "few" for 103–110); the other categories repeat the
  singular. "الجولة" is the app's word for a round (`tasbeeh_round`).
- **Turkish** avoids a suffix that depends on the number ("100'de 12"): "12, toplam 100" reads
  "12, total 100". The visible "/ 100" would be spoken "bölü", divided by.
- **Bengali, Urdu** put the total first, as the language counts.
- **`tasbeeh_a11y_round`** opens with the same completion words as `tasbeeh_a11y_set_complete`
  in each language, so the rollover a second after the hundredth count repeats them (§1, "The
  rollover").
- **`tasbeeh_a11y_name_round`** is the tail of `tasbeeh_a11y_round` after the completion, in the
  same words in each language ("%1$s, round %2$s"), with the dhikr's spoken name where that one
  has the count; it is the surface's name from round 2 on (§1).
- The widget templates are copies of `prayer_a11y_countdown` and `prayer_a11y_countdown_soon`,
  already listed for review in round 1's build log.

## Verification

- **Pure rules, `commonTest`:** `TasbeehSpeech` (every moment: plain, part end, set end, a later
  round's zero), the tasbeeh rollover on virtual time (the view model's 100th tap is `SetDone`,
  the hold's end `NewRound`, a tap inside the hold `Plain` with no rollover after it),
  `SeekSpeech` (quantization, steps, either bridge's swipe read as one minute, non-finite
  targets), `SurahTimeline.minuteStep` (forward to the first ayah from the minute, back to the
  first inside it or the last before it, never a gap, never standing still) and the swipe through
  the controller and a fake player that snaps as the platforms do (one swipe, one spoken minute,
  up and down, while the tap's route would have stayed in the minute), `QiblaGuidance` and its
  tracker (buckets, direction, the 3° margin, the 1.5 s throttle, on virtual time),
  `taqwaColors` and the palettes (the default palettes pinned byte for byte, `track` equal to
  their `hairline`; every high-contrast token's ratio against page and card, and the ring and the
  accent against the track at 3 : 1), `ringDiameter` (line by line, on the characterized
  numbers, and the caller's room), `drawnLetterSize` (today's at 100 %, today's while under the
  cap, the cap past it, never below today's 100 % size), `barClearance` (the old height at font
  scale 1 whatever was measured), and `:widgetcore`'s `PrayerWidgetSpeech`.
- **Semantics, iOS simulator UI tests** (`shared/src/iosTest`, the v2 runner, `getString` for
  expected text, never `TaqwaTheme`, `SystemBarsAppearance` or `KeepScreenOn` under test): the
  tasbeeh surface (its action label is the `clickable`'s; the round in its name from round 2),
  chips and announcer; the player bar's place (the same), seek and roles; the mode switch, search
  field, results summary (one childless node beside the field, kept whether or not it has a count,
  with the field still a node of its own outside it), slider, previews, plain rows, downloads rows
  and adjustment rows; the Qibla dial and subtitle, each the same node across state changes. Every
  role a button gains is asserted with the condition Android reads, that the button node has no
  semantics children, and not by the `Role` key alone. The two existing tests that read the size
  caption row are rewritten against the slider node.
- **Layout, the same harness with `LocalDensity` overridden:** at font scale 1 every changed box
  is exactly its old size (60 dp tab bar, 30 dp circle, 40 dp column, 196 dp ring, 28 dp hint,
  32 dp pill, one-line title, the value on the label's line) and no screen has a scroll node it
  did not have; at 1.15 a ring or circle whose text the characterization found inside its stroke
  is its old size; at 1.3 a row's value cut by design is still on the label's line and cut, as
  today; at font scale 2 the text that was cut is whole
  (`TextLayoutResult.didOverflowHeight` false, `isLineEllipsized` false) and the box grew, but a
  ring never past its caller's room.
- **Gates:** `scripts/test.sh` green, `scripts/check-strings.sh` clean, `:androidApp:assembleDebug`
  and `scripts/ios-build.sh` green before each commit that touches them.
- **Devices, by the controller only** (never by an implementer; the owner's phones only with his
  OK): a throwaway read-only emulator (`-port 5558 -read-only`, stopped by serial) for pixel
  comparisons at 100 % against 9e14db59 (round 1's method: per-pixel luminance, threshold 8, status
  bar masked), uiautomator dumps, and the emulator's own TalkBack log; a vertical drag at 100 %
  (and at 115 %, where the content still fits) on Prayer sideways, the no-location screen and
  Qibla, which must move nothing; the reader's and the Mushaf's clearance under the player bar
  with a real gesture inset, which must be today's; the high-contrast palettes with the phone's
  settings on; and the listening checklist on real phones, which the merge waits for, as round
  1's does. It includes the tasbeeh's rollover and both screen readers on the live regions
  (Qibla's subtitle and guidance, a search's first count).

## Risks

- **TalkBack and focused state.** The tasbeeh's Android count relies on TalkBack speaking a
  focused node's new `stateDescription`. If it does not, the remedy is to drop the platform flag
  and use the 1 dp announcer on Android too.
- **iOS announcements and VoiceOver's own speech.** CMP posts the live-region announcement up to
  100 ms after the change. If VoiceOver's response to the double-tap cuts it off, the announcer
  needs a short delay, decided by listening.
- **The announcer on first appearance.** CMP announces a live region the first time it appears,
  so opening the tasbeeh on iOS says the current count once, and opening Qibla says its subtitle
  once. Both are useful; neither repeats. On Android an appearing live region is not known to be
  spoken (the screen's own opening is), which is why no design here waits on one.
- **The tasbeeh's rollover.** A second after the hundredth count the state changes again on its
  own. The rollover's sentence repeats the completion, so the news survives whichever sentence a
  screen reader cuts (§1); if the listening checklist finds the repetition grating where TTS is
  fast enough to finish the first, the fallback is the other design: the iOS announcer keeps the
  last counted sentence through the rollover, and Android's surface does the same for its state.
- **No overscroll on the large-text scrolls.** Above font scale 1 the three columns that now
  scroll do not stretch or bounce at their ends, unlike the app's other lists. The difference
  shows only at large text, on a screen that could not scroll at all before.
- **Phones whose default font scale is not 1.** Every large-text rule is gated on a font scale
  above 1. A phone that ships above 1 sees the fixes where its text is actually cut, which is the
  intent, but it is not "100 %".
- **High contrast and identity checks.** `QiblaDial.kt:91` compares the palette with `DarkColors`;
  the plan fixes it in Task 9. A search for `== DarkColors` and `== LightColors` at 9e14db59 finds
  no other.
- **The darker accent is a new amber.** It appears only under the phone's contrast setting, which
  the owner allows; whether it still reads as the brand is his call.
- **The seek line's step needs a timeline.** Until a player has built its clock
  (`surahDurationMs` 0) a swipe does nothing, as a tap does; and where an ayah is longer than a
  minute a swipe moves the spoken minute by more than one, because the landing is always an ayah's
  start.
- **A new player method on both platforms.** `seekToMinute` is small (the timeline already does
  the arithmetic, and each player only moves to the item it returns, as `next()` does), but it is
  new code in the two players; the device check swipes the seek line on both.
- **Reviews and merges.** Tasks 8, 9 and 10 build on other sessions' unmerged work, so their
  briefs must be rewritten against main once that work lands; the line numbers here will move.

## Owner questions

1. Confirm the mapping of items 6–12 to the audit findings in the scope table.
2. High contrast on Android: on at Medium contrast as well as High, or High only? And the four new
   colours (#936909, #A87808, #8E8D82, #6B746E, plus the secondaries), shown only under the phone's
   setting: acceptable?
3. The player bar: keep it after the content in screen-reader order, as now, or move it first
   while it is showing?
4. Two extra screen-reader stops, each a 1 dp node that says a number: on iOS the tasbeeh's
   count, always; and on both platforms the Quran search's result count, after the field, while
   results show. Acceptable? A second after the tasbeeh's hundredth count, the rollover says
   "Round complete. 0 of 100, round 2", repeating the completion so it is heard whole whichever
   sentence the screen reader cuts: acceptable? And the counting surface's name is the dhikr
   ("SubhanAllah", "SubhanAllah, round 3" from round 2) without the meaning line ("Glory be to
   Allah"), which today's tree reads, to keep it short: should the meaning be said too?
5. Qibla guidance in 15° steps, at most every 1.5 s ("Turn right about 30 degrees"): the right
   steps and words?
6. The reader title: two surah names are cut with no ellipsis at 100 % on a 360 dp phone. Round 2
   fixes only larger text; an ellipsis at 100 % would be a visible change. Fix it too?
7. Onboarding does not scroll, so in landscape on short phones its buttons are cut at 100 %. Add a
   scroll that moves only when the content overflows (with no overscroll, so a drag on a page
   that fits moves nothing)?
8. A later round for iOS's Differentiate Without Colour (marks for the selected tab, search hits,
   buffering and the tasbeeh part)?
9. The widget sentence's duration comes from the phone's own formatter ("1 hour, 5 minutes"), which
   can differ by a comma from the app ring's words: acceptable?
10. Settings values move to their own line under the label from 150 % text, the audit's threshold;
    from 101 to 149 % they keep today's "…", including values that only large text cuts. Start
    lower? (A lower start would also restack rows whose value is cut at 100 % by design, such as
    Calculation method on a narrow phone.)
11. The strings above need a native reader in each language.

## The owner's answers (26 November 2026)

Given with the build's start, against the questions above:

1. The scope table's mapping of items 6–12 stands as written.
2. Android's high contrast follows the High contrast level only, not Medium. The new colours (#936909, #A87808,
   #8E8D82, #6B746E and the secondaries), shown only under the phone's own setting, are accepted, and the owner
   sees them side by side with today's before the branch merges.
3. The player bar keeps its place after the content in screen-reader order.
4. The two extra screen-reader stops are accepted (the tasbeeh's count on iOS; the Quran search's result count on
   both). The rollover sentence that repeats the completion is accepted. The counting surface is named by the
   dhikr alone ("SubhanAllah", "SubhanAllah, round 3"), without its meaning line, so counting stays quick.
5. The Qibla's guidance in 15° steps, at most every 1.5 s ("Turn right about 30 degrees"), is accepted.
6. No ellipsis on the reader's title at 100 %: a visible change, and the 1.8.0 type already shrinks the longest
   surah names in the reader's header so they are not cut.
7. Yes to onboarding's scroll that moves only when the content overflows, with no overscroll: it acts only where
   its buttons are cut today, and nothing moves where onboarding fits.
8. iOS's Differentiate Without Colour is a later round of its own.
9. The widget sentence's duration from the phone's own formatter is accepted, a comma's difference from the ring
   and all.
10. Settings values restack under their labels from 150 %, as written. The 1.8.0 type already puts the longest
    timetable names under their label at any size; this round extends the rule, it does not replace it.
11. Every new string is read in each of the seven languages by a language review, and the owner reads the Arabic.

The build starts from `font/manrope` (8a81dade1, the 1.8.0 type, on main e81a07c47), not 9e14db59: the plan's
line references are October's and are found again in today's tree, and Tasks 8–10 no longer wait on Dev 1's and
Dev 2's branches where that work is on main. The default palettes, sizes and pixels each task holds unchanged are
the Manrope build's.
