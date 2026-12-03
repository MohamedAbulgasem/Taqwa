# Sunrise on the prayer widgets (1.8.0): design

29 November 2026. Branch `widget/sunrise`, from `a11y/round-2-build` 926966f04 (on `font/manrope` 40c88498f). Built in three steps: the shared data and logic, then the Android cards, then the iPhone's. 1.8.0 is otherwise fixed: nothing else new.

## Why

A Play review asked for sunrise in the app and on the home-screen widget. The app has Settings › Prayer times › Show sunrise (`PrayerSettings.showSunrise`, off by default), which adds Sunrise to the Prayer screen's list and to the watch; the home-screen widgets have never shown it.

The owner (Mohamed, 28 November 2026, in chat): "is it something we can do and show nicely even if text is smaller a bit? if that's the case I think we should add that so people with the setting off, their widget remain as is now and then people who have it on makes sense to show on the widget too", then "Okay great, let's do that".

## Decisions

These are the Lead's, binding. Anything beyond them that changes what a person sees or hears is the owner's call, listed in the work folder's `owner-calls.md`, not built.

- **D1. Show sunrise off (the default): nothing changes, bit for bit.** The mirror's stored bytes, `WidgetContent`, every widget's pixels on both platforms (Android 4x2, 4x1, 2x2 and 1x1 at every cell and text size; iPhone small, medium and the Lock Screen accessories), the in-app widget pictures and every spoken sentence are exactly what 926966f04 produces. Proven by tests on fixed inputs (a golden of the serialised mirror, content equality) and by pixel comparisons on the devices.
- **D2. Show sunrise on: the day's list gains Sunrise after Fajr** in the cards that draw the day's list, the Android two-column card and the iPhone medium widget, and in the in-app pictures of those two cards. Nowhere else. Its name is `PrayerNaming`'s SUNRISE name for the interface language, which equals the app's own `prayer_sunrise` in all seven languages (no new translation). Its time comes through the rows' own formatter (the 12/24-hour setting, the locale's digits). Its style follows the Prayer screen's Sunrise row, in the widget's terms (below).
- **D3. Sunrise is never a prayer in the widgets' logic**: never the next prayer, the countdown's target, the current or highlighted row, the ring's interval, the Lock Screen's "then" line, or anything in the small widget, the strip, the stacked or single-cell cards and the accessories. `WidgetContent.rows` stays the five obligatory prayers exactly as today; the sunrise row travels in a field of its own, null when the setting is off or the day has none, read only by the two list cards, their pictures and the list's spoken sentence. The widgets' highlight rule is untouched (`TimelineBuilder.buildForWidgets`; the move to the screen's rule is the Ramadan release's, ruling R8).
- **D4. Data.** The mirror gains each schedule day's sunrise time, written only while Show sunrise is on, so a mirror written with it off is byte for byte today's, and an older mirror without it reads as off. The schedule's entries, which drive next, current, countdown and ring, stay obligatory prayers only. The sunrise shown is the row day's (the existing rule: the day of writing before the day's first prayer, never day −1). A day without a sunrise from the engine shows no row.
- **D5. Android fit: the five-row card decides.** `choose()` picks the card from the five-row fit exactly as today, so Sunrise never causes a give-way. The two-column card draws six rows only where, with six, every row stays at or above the row floor (11 sp and `MIN_ROW_HEIGHT_DP` on the code's line model, scaled as round 2 scales them at large text), every row's name and time fit its width (French, Urdu and Bengali included), and every other text on the card draws exactly as on the five-row card; anywhere else it draws the five-row card exactly as with the setting off. Round 2's rules hold within the six-row card.
- **D6. iPhone fit.** The medium widget draws six rows wherever they fit whole on every medium size iOS gives on the iPhones the app supports, at every Dynamic Type size the widget follows; elsewhere five, as with the setting off. With the setting on only the list changes.
- **D7. Speech.** The card's spoken sentence names exactly the rows it draws, Sunrise included where drawn, in the list's existing form; nothing else in any sentence changes.
- **D8. Refresh.** Turning Show sunrise on or off updates every widget promptly on both platforms.
- **D9. Untouched:** the watch and its feed, the Ayah widget, notifications, the Prayer screen, and the owner's open widget calls of round 2 (W6b, W7, D1 and its digits' half).

## What the code says

### The Prayer screen's Sunrise row

`PrayerTimeline.PrayerRow` draws Sunrise exactly as it draws a prayer: the same pip, the name in `TaqwaText.rowLabel` SemiBold in `textPrimary`, in a Latin-script interface the Arabic name (الشروق) beside it in `textTertiary` at 14 sp, the time in `TaqwaText.rowTime` Normal in `textSecondary`. No icon and no colour of its own. Everything that differs between rows comes from the row's status: a passed row is drawn at `passedAlpha`, the current one in the accent. Sunrise is never current (`TimelineBuilder` takes the current prayer from the obligatory five), so on the screen it reads as an ordinary prayer row, passed or upcoming.

In the widgets' terms that is an ordinary row that is not current: the widgets dim no passed row, so the sunrise row is drawn as the other not-current rows are (Android: `primaryText`, Normal; iPhone: `textArgb`, regular), never in the accent. Its drawn name follows the rows' rule (`PrayerNaming.display`: the interface's own name paired with الشروق in every interface not in Arabic script, English, French, Turkish, Indonesian and Bengali ("সূর্যোদয় · الشروق"), alone in Arabic and Urdu), as the screen's Sunrise row and every widget row are drawn; it is spoken by the interface's own name alone, as every row is.

### Whether a day can lack a sunrise

Not from the engine. `PrayerDay.sunrise` is a non-null instant and `PrayerTimesEngine.toDayPrayerTimes` always lists the six times. On a polar day (the sun does not both rise and set) the engine gives the nearest latitude's times, sunrise included, and the Prayer screen shows its Sunrise row with the polar line under the card. The widgets show their five rows on such a day without a mark, and show the sunrise the same way. A `DayPrayerTimes` built without a SUNRISE entry (only a test can make one) writes no sunrise for that day, and its rows draw without one.

### The iPhone

The app and its widget extension deploy to iOS 16.0, iPhone only (`TARGETED_DEVICE_FAMILY = 1`). The home widget offers small and medium; the Lock Screen widget, circular and rectangular. On Apple's published sizes the smallest medium widget an iOS 16 iPhone gives is 292 x 141 pt (a 320 x 568 pt screen: the iPhone SE of the second and third generations and the iPhone 8 under Display Zoom), then 321 x 148 pt (375 x 667 pt); the iPhone step confirms them on the simulator. The medium widget's rows are a fixed 12 pt (no text style), so Dynamic Type does not scale them; Bold Text draws them bolder.

### What reads `WidgetContent` and the mirror

Every reader that reads `rows` keeps reading the five obligatory prayers.

- `:widgetcore`: `WidgetInputsMirror` (wire format), `WidgetContentBuilder` (both overloads), `WidgetCountdown` (schedule and the content's label and ring), `WidgetClockMarker.carriesDayPeriodMarker` (the rows' and the next prayer's times), `PrayerWidgetSpeech.withRows` (the rows, by name).
- `shared`: `WidgetMirrorWriter` and `WidgetMirrorRefresher` (writers), `PrayerViewModel` (writer, once a second while the Prayer screen ticks), `WidgetsSettingsScreen` (the mirror through `build(snapshot)` for the pictures; `lockScreenHeadline` and `prayerAfterNext` read rows for the Lock Screen picture), `WidgetPreview` (`WideCard` draws the rows, `SmallCard` the label and countdown; `sampleWidgetContent` when there is no mirror).
- Android: `TaqwaGlanceWidget` (`readWidgetRender` builds the content at each draw; `TwoColumnCard` draws the rows; the stacked, strip and single-cell cards draw the label, countdown and clock; `prayerSentence` adds the rows on the two-column card), `PrayerWidgetFit` (sizes only, no content).
- iPhone: `TaqwaWidgetViews` (the timeline's entries; the medium widget draws the rows and says them; the Lock Screen's "then" line is the row after the next prayer; the small widget and the circular accessory read the label, countdown, clock and short name; `sampleEntry` builds a gallery content), `TaqwaWidgetPreviews` (a fixed content for the preview route).

### Refresh

The toggle writes the setting and then runs `refreshForNewTimes` (Settings › Prayer times), which rewrites the mirror from the stored settings (`WidgetMirrorRefresher`) and calls `refreshWidgets()`: Android's `TaqwaWidgets.updateAll` (the prayer widgets' redraw counter and Glance's `updateAll`), the iPhone's `WidgetCenter.reloadAllTimelines`, which reloads only when the stored mirror changed. Turning the setting on or off changes the mirror, so both redraw. `PrayerViewModel` writes the mirror with the same setting while the Prayer screen ticks, so the two writers never disagree.

## The shared step

- **The mirror.** `WidgetSnapshot.sunriseClockTimes: Map<Int, String>`, each day of the schedule that has rows (`ScheduledPrayer.dayIndex` 0 and 1) to its sunrise as a clock string from the same format as the rows. `WidgetMirrorWriter.snapshotOf` fills it only when its new `showSunrise` argument is true, which both writers pass from `PrayerSettings.showSunrise`. On the wire it is a thirteenth field, `0=…;1=…`, appended only when the map has an entry; a mirror without it, every older one included, reads as an empty map, which is off. The schedule is unchanged.
- **The content.** `WidgetContent.sunrise: WidgetPrayerRow?`: the row day's sunrise from both `WidgetContentBuilder.build` overloads (the day of writing's for `build(snapshot)`, whose rows are that day's), named and timed as a row, never current; null with the setting off, on an older mirror or on a day without one. `rows`, next, current, countdown, ring and labels are computed exactly as before.
- **The list.** `WidgetContent.listRows(withSunrise)` is the list a card draws: the rows, with the sunrise after Fajr when the card says it draws it. `PrayerWidgetSpeech.withList(sentence, content, languageTag, drawsSunrise)` says that same list in `withRows`'s form; with Sunrise not drawn it is `withRows` of the rows, word for word. Both platforms' list cards call the two with the same answer from their own fit.
- **The refresh.** `WidgetMirrorRefresher.refreshThenRedraw` is the widgets' half of `refreshForNewTimes`, moved where it can be tested: the mirror rewritten from the stored settings off the main thread, then the redraw.
- No card's drawing changes in this step: each platform's step adds the six-row list under its own fit.
