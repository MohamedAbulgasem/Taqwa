# Manrope across the app (1.8.0): design

23 November 2026. Branch `font/manrope`, from 1.7.0 (46)'s commit 825be46b3.

## Why

The design spec has always said Latin-script text is Manrope (`2026-09-06-taqwa-prayer-times-qibla-design.md` §3). Since the type scale landed on 6 September 2026 most of it has not been: the `TaqwaText` styles carry no font family, and a Material `Text` given an explicit `style =` ignores the `LocalTextStyle` where `TaqwaTypography()` puts Manrope. So about 220 call sites draw in the system font (Roboto or the maker's font on Android, SF on the iPhone), while buttons, links, some controls, the Qibla dial, the watch apps, the watch face, the Android Ayah widget and taqwa.world draw in Manrope.

On 21 November 2026 Mohamed compared the two side by side (`Taqwa-work/font-compare/`, the throwaway spike `font/manrope-spike` d9300312d) and chose Manrope for 1.8.0: "I really like Manrope so let's move to it in the next release 1.8.0". He liked the taller lines he saw.

## What 1.8.0 does

Every Latin-script word Taqwa draws itself is Manrope, on Android and the iPhone, in English, French, Turkish and Indonesian. Nothing else about the type changes: the sizes, weights, colours, tracking and the Arabic, Urdu and Bengali rules stay as they are.

### Rules

1. **Latin-script interface (en, fr, tr, id): Manrope.** Every `TaqwaText` style, all fifteen Material typography slots, every ad-hoc `TextStyle`, `BasicText` and `BasicTextField` (typed text and placeholder alike), and text measured or drawn on a canvas.
2. **Arabic, Urdu and Bengali interfaces: unchanged.** The OS face, no tracking, exactly as 1.7.0. These screens must stay identical to the pixel.
3. **Arabic-script content in any interface: unchanged.** The Quran in the Hafs face, the Arabic of the adhkar and the Tasbeeh dhikr, the Arabic prayer names beside Latin ones: the OS face or Hafs as today.
4. **Text the reader types, or a phrase of their own, follows the interface** (Manrope in a Latin interface). A character Manrope lacks is drawn by the system font in its place, as the platforms already do for the narrow space French puts before : ; ? ! and the ʿ in Jumuʿah; so an Arabic search in an English interface must show Arabic letters, never empty boxes. If a platform shows boxes, the field keeps the OS face on that platform and the plan's ledger says why.
5. **Bold is Bold.** The app ships Manrope Bold (700) beside Light, Regular, SemiBold and ExtraBold, so code that asks for Bold stops drawing ExtraBold. The file is `site/assets/fonts/Manrope-Bold.ttf`, the same Google Fonts release (Version 4.504, the same metrics and the same 678 mapped characters as the four the app ships). No Medium file: nothing of Taqwa's own asks for Medium. The Material slots whose default is Medium draw SemiBold, the nearest weight shipped.
6. **Line height: Manrope's own.** No line height is added to the styles; a line is 1.366 em instead of Roboto's 1.172 em (about a sixth taller), as Mohamed saw and liked. Styles that set a line height keep it.
7. **Pictures of something else keep that thing's face.** The Widgets screen's pictures of a widget draw it in the face the real widget uses on that phone (rule 9), and the Lock Screen picture's big clock is the phone's own clock, so it is the system face.

### Widgets and the watch

8. **iPhone widgets: Manrope.** The home-screen, Lock Screen and Ayah widgets draw their Latin-script text in Manrope like the app and the Apple Watch (whose app and widgets already do), with the same sizes, layout and hierarchy. Each text takes the Manrope weight nearest today's (regular → Regular, medium → SemiBold, semibold → SemiBold, bold → Bold, heavy → ExtraBold), except the big countdown, SF Rounded Medium today, which becomes Manrope Regular with tabular figures, as the Widgets screen's picture of the widget already draws it. A size that is fixed today stays fixed; a size that follows the reader's text size today still does. A name with Arabic beside it ("Maghrib · المغرب") draws its Arabic in the system font, as the app does. Arabic, Urdu and Bengali interfaces keep the system font, and the Ayah widget's Hafs is untouched. The Lock Screen's inline widget is drawn in the system's font whatever the app asks.
9. **The Android prayer-times widget keeps the system font.** Android lays a widget out in the launcher's process from a restricted context, in which `TextView` does not load an app's font resources, and Glance can only name system font families. The only way round is to draw the text as a picture, which would silence TalkBack and stop the countdown ticking. The Android Ayah widget is a picture already and has drawn its translation in Manrope since September.
10. **Watch: nothing to do.** The watch face, the Galaxy watch app and the Apple Watch app and widgets are Manrope already. Tiles, complications the system draws, notifications and system sheets are the OS's.

### Layout holds

At 1×, 1.3× and 2× text on Android (a 360 dp Galaxy S23 shape) and at the iPhone's default and larger text sizes, in en, fr, tr and id:

- nothing is clipped, nothing overlaps, nothing that fits whole in 1.7.0 is cut;
- **Settings › Prayer times:** the timetable's name shows whole (the spike estimated these would be cut: "Cape community calendar", "Egyptian Survey Authority", "Islamic Foundation Toronto", "Egyptian General Authority", "Communauté du Cap", "Muftiat du Tatarstan", "Diyanet İşleri Başkanlığı");
- **the countdown ring:** the label, the countdown (up to eight characters, "10:23:45") and the clock time stay inside the stroke at every text size, in the Prayer tab, landscape included (at 2× "MAGHRIB IN" runs into the ring in 1.7.0 already);
- **Quran tab's Surah · Juz · Bookmarks control:** no word breaks inside itself at 2× (it does in 1.7.0 already);
- Mohamed's accessibility rule: a fix for larger text leaves the default size looking as it does with Manrope alone.

## Not in this branch

- Store screenshots (64: 8 Play and 8 App Store in each of en, fr, id, tr) and the 20 Latin-script app pictures on taqwa.world are re-shot at the 1.8.0 cut, once the rest of 1.8.0 is in. Arabic, Urdu, Bengali and watch pictures stay.
- Store release notes: written at the cut.
- No Manrope Medium, variable font, subsetting or new characters; no copy changes.

## Done means

- `scripts/test.sh` green; a check in the suite fails when new code builds a `TextStyle` or picks a font family without saying which face it means.
- Before/after sheets (1.7.0 against this branch) for every screen above on Android and the iPhone, the iPhone widgets included, and pixel diffs showing the ar, ur and bn screens unchanged.
- A whole-branch review with every finding fixed or answered.
- The branch is not pushed; it merges at the 1.8.0 cut with Mohamed's OK.
