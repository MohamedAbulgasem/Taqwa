<p align="center">
  <img src="docs/screenshots/icon.png" width="96" alt="Taqwa app icon: a mihrab arch with an amber dot">
</p>

<h1 align="center">Taqwa</h1>

<p align="center">
  Prayer times, Qibla and the Quran.<br>
  Free forever. No ads, no account, offline by design.
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=world.taqwa.app">Google Play</a> ·
  <a href="https://apps.apple.com/app/id6814975544">App Store</a> ·
  <a href="https://taqwa.world">taqwa.world</a> ·
  <a href="https://taqwa.world/ar/">العربية</a> ·
  <a href="PRIVACY.md">Privacy</a> ·
  <a href="https://taqwa.world/support/">Support</a>
</p>

<p align="center">
  <img alt="Kotlin Multiplatform" src="https://img.shields.io/badge/Kotlin_Multiplatform-2.4-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Compose Multiplatform" src="https://img.shields.io/badge/Compose_Multiplatform-1.12-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="iOS 16+" src="https://img.shields.io/badge/iOS-16%2B-000000?logo=apple&logoColor=white">
  <img alt="Offline by design" src="https://img.shields.io/badge/offline-by_design-B5820B">
  <img alt="GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-blue">
</p>

<p align="center">
  <img src="docs/screenshots/prayer-light.png" width="200" alt="Prayer screen: a countdown ring to Maghrib, the day's five prayer times with Asr current, and the Qibla card">
  &nbsp;
  <img src="docs/screenshots/mushaf.png" width="200" alt="Mushaf mode: Al-Fatihah on its page, in the Madinah Mushaf typeface">
  &nbsp;
  <img src="docs/screenshots/recitation.png" width="200" alt="Recitation playing: the current ayah lit, and a player bar with the surah clock">
  &nbsp;
  <img src="docs/screenshots/prayer-dark.png" width="200" alt="Prayer screen in the dark theme">
</p>

---

Taqwa is an Islamic app for Android and iPhone, built from one Kotlin Multiplatform codebase. It does a few things and tries to do them properly: tell you the prayer times where you are, call you to them, point you to Makkah, and carry the Quran with recitation and the morning and evening adhkar. Everything is computed on the phone. There is no server, no sign-in, no analytics and nothing to pay for, now or later.

## What it does

- **Prayer times** for anywhere on Earth, from your location or a bundled offline database of cities. The default, Automatic, follows the timetable the local mosques use: where Taqwa holds that timetable it reproduces it on the phone, and before every release a gate replays every published day it holds, so on every day checked no prayer starts before the published time; where an authority publishes a method but Taqwa has not yet proven it against that authority's timetable it follows the method with a few safety minutes; where mosques follow different timetables it shows each prayer once all have begun it; where no timetable is known, or Taqwa holds too little of one to check it, it calculates on the safe side. Wherever the times are not a checked timetable, a label set into the top edge of the prayer list says which kind they are (Cautious times, Published method or Calculated by Taqwa), and [How Taqwa checks](https://taqwa.world/prayer-times/how-taqwa-checks/) explains all four kinds. The (i) on the Prayer screen and About these times (which links to Prayer times settings) say whose times they are and how they were checked, and Match my mosque looks for a mosque's timetable from two times on its board. The classic methods (Muslim World League, Umm al-Qura, Egyptian, Karachi, ISNA and more) are still there under Other methods, and so are Hanafi or Standard Asr, high-latitude rules and per-prayer adjustments. Friday's Dhuhr carries a Jumuʿah pill. Times are shown on a 24-hour clock by default, or on a 12-hour one under Settings › Prayer times › Time format. Where a region has changed its clocks, or started keeping one time all year, and the phone has not caught up (or its clock is set by hand), the Prayer screen says the times may be an hour off and how to put it right.
- **A live countdown** to the next prayer, on the Prayer screen and in home-screen widgets on both platforms. The widgets keep counting across prayers without the app being opened.
- **Adhan.** A notification for each prayer, with a choice per prayer between silence, a clear tone, a takbir, or the adhan in a choice of five voices, Makkah and Madinah among them, or a recording from the phone itself. Android plays the whole adhan; an iPhone plays its first 30 seconds, the longest iOS allows a notification sound. Optional reminder a few minutes before, and an optional notification for Tahajjud when the last third of the night begins. Two more reminders, both off until turned on: an Iqama reminder a chosen number of minutes after each prayer's adhan (each prayer has its own, and there is none on Friday's Dhuhr, as the khutbah comes first), and a Duha reminder each morning, at its best time midway between sunrise and Dhuhr or once its time is in, at least 50 minutes after sunrise.
- **Qibla compass** corrected to true north, with the great-circle distance to Makkah and honest calibration guidance when the phone's compass needs it, instead of a needle that pretends.
- **Hijri date** from the tabular (arithmetic) Islamic calendar, which can differ by a day from Umm al-Qura and from local moonsighting, with a one-day adjustment to match your community; shown beside the Gregorian date.
- **The Quran** with the Uthmani text in the Madinah Mushaf typeface, ten translations and a transliteration, a page-accurate Mushaf mode, search in Arabic or in the chosen translation with the matched words lit in the verse, bookmarks, a continue-reading card, and copy or share of any ayah. All of it offline. The Quran's Latin transliteration is not offered under the Malay interface or in Malaysia.
- **Recitation** by ten reciters, downloaded a surah at a time (or the whole Quran for a reciter) and then played offline with the ayah lit and the page following the voice, in the background with lock-screen controls and a surah clock. A speaker button in the reader that starts where you are reading, a Play action on any ayah, previous and next by surah, and a picker with a fifteen-second preview of each voice.
- **Read-aloud.** During recitation, the phone's own text-to-speech voice can read the translation or tafsir after each ayah, where the phone has an offline voice for that language; on Android, Get the voice opens the speech engine's own download when it lacks one. The Quran itself is only ever recited, never read by a phone voice.
- **Adhkar.** The morning and evening adhkar of *Hisn al-Muslim*, nineteen items from the OpenDua dataset (CC BY 4.0), behind the horizon icon beside the misbaha on the Prayer screen's header. Each is in Arabic with its references, and with a translation under every interface but Arabic: the supplications in the interface language, the Quran in the translation chosen in the reader; under a Latin-script interface the supplications can show a transliteration too. Tap anywhere on the page to count; each is said its own number of times, from once to a hundred. The Quranic ones, Ayat al-Kursi and the three Quls, are recited by your chosen reciter and never read by a phone voice. An optional reminder comes half an hour after Fajr for the morning set and after Asr for the evening one, unless that set has already been said.
- **Tasbeeh.** A dhikr counter behind the misbaha icon on the Prayer screen: tap anywhere to count, the post-prayer set runs to a hundred with the dhikr changing at each part and a distinct pulse in the hand, a completed set rolls over on its own, your own phrases can be added, and nothing is ever totted up.
- **An ayah widget** showing one verse a day, in the same Uthmani typeface and translation as the reader, from a curated pool of 365, in which no ayah repeats within a 365-day round. Tapping it opens that ayah in the app.
- **Privacy you can check.** Settings › About Taqwa says what stays on your own devices and what the internet is used for, and links the website, the policy, the source and the licence. If the app ever closes unexpectedly, it keeps a technical report on the phone and offers, once, to email it to support; nothing is sent unless you choose to. Rate Taqwa and Share Taqwa, two buttons under the app's name and version on that page, do nothing until tapped; the app never asks for a review.
- **Ten languages.** Arabic, English, French, Turkish, Indonesian, Urdu, Bengali, Persian, Malay and Hindi, following the phone's language or a per-app choice. Arabic, Urdu and Persian are laid out right to left with the locale's own digits, not translated over an English layout; Bengali keeps its own digits too.
- **Accessibility.** Taqwa works with TalkBack on Android and VoiceOver on iPhone. Controls say what they are and which option is chosen, each prayer is read as one line with its state, the countdown is one sentence that changes once a minute, and on iPhone VoiceOver's two-finger scrub goes back. In the Quran an ayah is read as its number and its translation, with Play, Bookmark, Copy and Share among its actions; each ayah on a Mushaf page is one stop, named by its number, and the ayah widget reads its reference and translation. The Quran's Arabic is never given to a screen reader, so the Quran is voiced only by your reciter. The Mushaf page keeps every word whole whatever the phone's text size.
- **Light and dark**, following the system or fixed, in one amber accent.

## On your wrist

Taqwa comes to the watch too, on Galaxy Watch and other Wear OS watches and on Apple Watch. The phone sends the watch its own prayer times a month ahead, so the watch calculates nothing, always agrees with the phone and the site, and keeps working for weeks away from the phone.

- **Wear OS, Galaxy Watch among them:** the Taqwa watch face in four styles (Arch, Ring, Sun and Moon) and four colours, with two slots of your own; complications for any face, Samsung's included; a Tile with the day's prayers; and three screens: Today, Tasbeeh counted with the rotating bezel or the crown, and Qibla on the watch's own compass. Install it from Settings › Watch on the phone or from the watch's Play Store, then choose Add the Taqwa face on the watch. The face needs Wear OS 6; the complications, the Tile and the screens work from Wear OS 3, where a complication's countdown moves only at each prayer.
- **Apple Watch:** complications for the watch face, a Smart Stack widget, and the same three screens, with tasbeeh on the Digital Crown. The watch app comes with the iPhone app.
- **The phone's words.** The watch speaks the phone app's language, with its digits (Western ones under Persian, on both watches) and its 12- or 24-hour clock; the watch's own menus, such as the face editor, follow the watch's, and the Taqwa face's own words there (its name, styles, colours and slots) come in all ten languages. TalkBack and VoiceOver read every screen and the face.
- **Only your own devices can see your location.** Neither watch app asks for it, and the phone never gives the watch your coordinates. What it does give the watch, and who may carry it, is in the privacy policy's [Your watch](PRIVACY.md#your-watch) section.

## On your home screen

<p align="center">
  <img src="docs/screenshots/widgets.png" width="300" alt="Three home-screen widgets on a Samsung phone: a small countdown to the next prayer, a medium one with the countdown and the day's five times, and an ayah card with the Arabic and its translation">
  &nbsp;
  <img src="docs/screenshots/settings-widgets.png" width="200" alt="Settings › Widgets: the widget background choice, then each widget with its preview and a button to add it to the home screen">
</p>

Three widgets, on Android and iOS: a **small** one with the next prayer and a live countdown, a **medium** one that adds the day's five times (and Sunrise, where it fits, with Show sunrise on), and the **ayah of the day** in the reader's own typeface with its translation. They update on their own, all day, without the app being opened, and their background can follow the system, stay light or dark, or blend into the wallpaper. Settings › Widgets holds that choice and shows each widget with its preview, adding it in one tap where the phone allows and giving the steps where it does not. Tapping a prayer widget opens the Prayer screen; tapping the ayah opens that verse in the reader.

## More screens

<p align="center">
  <img src="docs/screenshots/qibla.png" width="200" alt="Qibla compass: the dial turned to true north, the Kaaba marker on the rim, the bearing beneath">
  &nbsp;
  <img src="docs/screenshots/quran-list.png" width="200" alt="The Quran tab: search, a continue-reading card, and the surah list with Arabic names">
  &nbsp;
  <img src="docs/screenshots/reader.png" width="200" alt="The reader: each ayah in the Mushaf typeface with the translation beneath">
  &nbsp;
  <img src="docs/screenshots/tasbeeh.png" width="200" alt="Tasbeeh at 40 of 100 on the post-prayer set, the dhikr now Alhamdulillah">
</p>

<p align="center">
  <img src="docs/screenshots/settings.png" width="200" alt="Settings: location, prayer times method, notifications, recitation, appearance showing the theme and language, widgets, and About Taqwa">
  &nbsp;
  <img src="docs/screenshots/notifications.png" width="200" alt="Notification settings: the master switch alone at the top, the five prayers with a sound each, remind-before, the adhan voice and the Iqama reminder, then the voluntary Tahajjud, Duha and adhkar reminders">
  &nbsp;
  <img src="docs/screenshots/about.png" width="200" alt="About Taqwa: the icon, name and version, the Rate and Share buttons, the privacy promises, and links to the policy, the source, the licence, the credits, help and the website">
  &nbsp;
  <img src="docs/screenshots/reader-dark.png" width="200" alt="The reader in the dark theme">
</p>

<p align="center">
  <img src="docs/screenshots/adhkar.png" width="200" alt="The evening adhkar: an ayah in the Mushaf typeface with its translation, and the count">
  &nbsp;
  <img src="docs/screenshots/adhkar-arabic.png" width="200" alt="The evening adhkar under the Arabic interface, the ayah without a translation">
</p>

<p align="center">
  <img src="docs/screenshots/prayer-arabic.png" width="200" alt="Prayer screen in Arabic, laid out right to left with Arabic-Indic digits">
  &nbsp;
  <img src="docs/screenshots/quran-list-arabic.png" width="200" alt="The Quran tab in Arabic">
  &nbsp;
  <img src="docs/screenshots/mushaf-arabic.png" width="200" alt="Mushaf mode under the Arabic interface">
  &nbsp;
  <img src="docs/screenshots/tasbeeh-arabic.png" width="200" alt="Tasbeeh in Arabic, the count in Arabic-Indic digits">
</p>

All screenshots are from a Samsung Galaxy S23 Ultra running the current build.

## Principles

- **Zero recurring cost.** Nothing in the app contacts a server of ours; there is none. The app's only network use is recitation downloads from a public GitHub repository, on request; the link to the person's own watch is Google's or Apple's. This is a hard constraint on every feature, not a preference.
- **Offline first.** Prayer times and Qibla are mathematics; the city database and the Quran ship inside the app; recitations are downloaded once and kept.
- **Your language, including the map.** The bundled city list carries names in Arabic, Indonesian, Urdu, Bengali, Turkish and French as well as English, so a city can be searched and read in either its own language or English, and the Prayer header follows the phone.
- **Nothing to sell.** No ads, no premium tier, no data collection, no account.
- **One design, both platforms.** The same Compose UI on Android and iOS, with native widgets, notifications, sensors, audio and location behind small `expect`/`actual` seams.
- **Arabic is first-class.** Names, dates, digits and layout direction are all locale-driven.

## Get it

Taqwa is on [Google Play](https://play.google.com/store/apps/details?id=world.taqwa.app) for Android and the [App Store](https://apps.apple.com/app/id6814975544) for iPhone, and anyone can build it from source (below). The website at [taqwa.world](https://taqwa.world) links both stores.

## Roadmap

Taqwa is built in slices. Each slice ships as a complete, usable app.

| Slice | Scope | Status |
|---|---|---|
| 1 | Prayer times, notifications, Qibla, widgets, settings, Arabic | **Done** |
| 2 | Quran reader: Arabic text with translations, Mushaf mode, search, bookmarks, share; bundled offline | **Done** |
| 3 | Quran audio: ten reciters, per-surah downloads, background playback with the page following | **Done** |
| 4 | Dhikr: tasbeeh counter, morning and evening adhkar | **Done** |
| 5 | On your wrist: the Taqwa face, complications, a Tile, Today, Tasbeeh and Qibla on Wear OS; complications, the Smart Stack and the same three screens on Apple Watch, all from the phone's own times | **Done** |

Deliberately out of scope: mosque finder, zakat calculator, hadith collections, community features, anything that needs a server.

## Building

**Requirements**

- JDK 21 (Android Studio's bundled JetBrains Runtime is fine)
- Android Studio with the Android SDK, `compileSdk` 37
- Xcode 26 or later for iOS builds and the iOS test targets; the scripts use the Xcode `xcode-select` chose, or `DEVELOPER_DIR` when it is set
- macOS for anything iOS; Android builds work on any OS

**Android**

```bash
./gradlew :androidApp:installDebug
```

**iOS**

Open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme, or from the terminal:

```bash
./scripts/ios-build.sh
```

The script builds for the simulator and checks the widget extension stays under its memory budget. Signing for a physical device needs your own team in Xcode.

**The watches**

The Wear OS app and the Taqwa face are two builds. The face is a Watch Face Format package, resources and no code, and is always signed with a key of its own, never the app's.

```bash
./scripts/face-debug-key.sh          # once: the face's throwaway debug key, in ~/.android
./scripts/wear-emulator.sh           # the Wear OS 6 emulator, always emulator-5558
./tools/watchface/install.sh         # builds the watch app with the face inside it, and installs the app there: the system installs the face
./scripts/watch-build.sh             # the Apple Watch app, for the watch simulator
```

`scripts/face-gate.sh` is the face's gate before a release: the face's generators write exactly the committed `watchface.xml` and pictures, every form the phone can send fits it (the fit tools, measured on the watch's own fonts, which `tools/watchface/get-system-fonts.sh` takes once from Android Studio's layoutlib fonts or the emulator and pins by hash), and Google's wff-validator and Watch Face Push validator pass it. The face's release key is the owner's alone: `scripts/make-face-key.sh` makes it once, and `scripts/release-face.sh` signs each release's face with it, asking for its password every time. [`tools/watchface/README.md`](tools/watchface/README.md) lists every face tool.

**Tests**

```bash
./scripts/test.sh
```

Runs the shared, widget and watch test suites on the JVM and on the iOS simulator, and the Wear OS app's unit tests on the JVM. All the domain logic (prayer times, Qibla, Hijri conversion, notification planning, widget content, the recitation library and downloader) lives in `commonMain` and is tested there without a device. `scripts/check-strings.sh` checks every language's string files against English: the same keys and placeholders, the plural categories each language needs, bold marks that come in pairs, the widget names the Widgets screen's steps point to matching the Android picker and the iPhone gallery, the iPhone buttons those steps name being the words iOS shows, apostrophes written the way each resource system prints them, and the Indonesian twin (`values-in`) matching `values-id`. The `Tests` workflow runs the shared, widget and watch suites, the Wear OS app's unit tests, debug builds of the Android and Wear OS apps and the string check on every push and pull request, and builds the Taqwa face (`:watchface`) as a release: it fails if the face holds any code, if a block of `watchface.xml` is not what its generator in `tools/` writes, or if Google's wff-validator rejects the face at its declared format version. `tools/watchface/validate.sh` also runs Watch Face Push's own validator on the debug and release faces, on the Mac, where the face's test key is. The `iOS` workflow runs the shared, widget and watch suites on the iOS simulator and builds the iOS app with its widget-size check, on GitHub's macOS runner, whenever a change can reach the iOS app.

**Website**

The site at taqwa.world lives in `site/` and is built by `site/build.py` from the page fragments under `site/pages/<lang>/` and the ten policy files at the repository root; a GitHub Pages workflow deploys it on every push that touches it. The build also writes the sitemap (every page with its language alternates), `robots.txt`, a `404.html`, and structured data describing the app on each language's home page, and `site/build.py --check` fails on dangling links, missing images, invalid structured data or a sitemap that disagrees with the pages. Email addresses on the site are wrapped in Cloudflare's `email_off` comments so they are never rewritten into `[email protected]` on the way to a reader. The pages load nothing from any other host: the Manrope type is the app's own font files, which the build copies beside the site's stylesheet with their licence, and `--check` fails on any page or stylesheet that would fetch something from elsewhere.

The download links at `taqwa.world/get/<channel>/`, one per channel in `site/campaigns.json` (a poster, a post, a creator, the code on the printed Ramadan timetable), send a phone straight on to its store with that channel's campaign tags and show a computer both badges; the site's own badges carry tags for where they sit too, so each store's own report can tell where installs began. The pages themselves count no one: no cookie, no analytics, nothing stored and nothing reported; the stores count, in aggregate, in their own consoles. Adding a channel is one line, described in [docs/STORE-CHECKLIST.md](docs/STORE-CHECKLIST.md); the Ramadan timetable's stays for good, since paper keeps its code.

The site also has a prayer-times page per city, in English and the languages spoken there, with this month (and next month too once every day of it is checked), the Hijri date and the Qibla. The times are the app's own: `tools/timetables` is a small Gradle build that compiles the app's prayer-time, Qibla and Hijri source files unchanged, runs the app's tests for them, and writes `_data/timetables.json` with every value already formatted as the app formats it for a reader in that city. `site/build.py` renders the pages from it, and the Pages workflow runs both every six hours, so nobody has to touch it for the pages to stay current. The cities are listed in `site/cities.tsv`, and a city has a page only where the gate's proof stamps prove every day the page shows (rulings R101, R115 and R116 in the [city pages' design](docs/superpowers/specs/2026-09-29-city-pages-design.md)): its timetable is reproduced or combined, measured at the city itself, and checked on every day of this month; next month joins the page only once every day of it is checked too, whole months only. `tools/timetables` applies that rule on every build and holds any city it rejects, so a city whose proof runs out stops showing times by itself: its page keeps its address and says so until every day of the month is checked again (ruling R341); held cities wait in `cities.tsv`, commented out, with the reason. Each language's [How Taqwa checks](https://taqwa.world/prayer-times/how-taqwa-checks/) page prints the gate's figures and the timetables that have pages.

```bash
./gradlew -p tools/timetables generate   # needs JDK 21; then python3 site/build.py
```

Screenshots on the site are WebP: drop a PNG into `site/assets/img` and run `tools/site-webp.sh`. The share cards shown when a page is posted to WhatsApp, X or Facebook are drawn from each language's hero by `tools/site-og.py`; re-run it after changing a hero. The Ramadan pages have their own, from `tools/site-og.py --ramadan`.

## Project layout

```
shared/       Compose UI, domain logic, view models, expect/actual platform seams
widgetcore/   Compose-free widget model, linked by the iOS widget extension
watchcore/    Compose-free watch feed and the rules every watch surface applies to it
androidApp/   Android entry point, Glance widgets, alarm and boot receivers, the recitation service
wearApp/      Wear OS app: keeps the feed the phone sends and serves the complications, the Tile and its three screens from it
watchface/    The Taqwa watch face, in Watch Face Format (resources and no code): drawn from the watch app's complication sources
iosApp/       iOS entry point (SwiftUI shell), WidgetKit extension
  WatchCore/  The Apple Watch's core: watchcore's feed and rules in Swift, tested against its vectors
  TaqwaWatch/ The Apple Watch app (Today, Tasbeeh, Qibla), with TaqwaWatchWidgets/ (its complications and Smart Stack widget) and WatchShared/ (what both draw)
site/         The website in ten languages, built by site/build.py
assets/       Source audio and generators for the bundled sounds
docs/         Design specs, implementation plans, build log, attribution, store answers
scripts/      Test and build helpers
tools/        City database builder, Quran database pipeline, the recitation audio pipeline, the site's prayer timetables, the watch face's pictures and its emulator checks
```

The design specs the app is built from are in [`docs/superpowers/specs`](docs/superpowers/specs), and [`docs/BUILD-LOG.md`](docs/BUILD-LOG.md) is the narrative of every iteration since, including what was found on real devices and why things are the way they are.

## Contributing

Contributions are welcome, from a typo in the Arabic strings to an authority's timetable. Open an issue first for anything beyond a small fix, keep the constraints (no network calls beyond the recitation downloads the person asked for and the link to the person's own watch, no third-party SDKs that phone home (Google's Wear OS library, for the person's own watch, is the one exception)), and run `./scripts/test.sh`. [CONTRIBUTING.md](CONTRIBUTING.md) has the whole guide: the constraints, the prayer-time gate, translations and the licence. Report a prayer time that differs from your mosque with the [prayer times form](https://github.com/MohamedAbulgasem/Taqwa/issues/new?template=prayer-times.yml), and a security problem privately, as [SECURITY.md](SECURITY.md) describes.

## Privacy

Taqwa asks for your location only to compute prayer times and the Qibla, and only if you choose to allow it; picking a city from the built-in list works just as well. Only your own devices can see your location. The app itself makes no network request until you use Quran recitation; the link to your own watch may be relayed by Google or Apple, encrypted. Recitations are downloaded one surah at a time from Taqwa's public data repository on GitHub, only when you ask; that request shows GitHub your IP address and the file you asked for, and nothing else. There are no analytics, no crash-reporting SDKs and no third-party SDKs that talk to the internet, apart from Google's watch link on Android; if the app crashes it keeps a report on the phone and only ever emails it when you choose to. Full policy in [PRIVACY.md](PRIVACY.md), also in [Arabic](PRIVACY.ar.md), [French](PRIVACY.fr.md), [Turkish](PRIVACY.tr.md), [Indonesian](PRIVACY.id.md), [Urdu](PRIVACY.ur.md), [Bengali](PRIVACY.bn.md), [Persian](PRIVACY.fa.md), [Malay](PRIVACY.ms.md) and [Hindi](PRIVACY.hi.md), and on the website at [taqwa.world/privacy](https://taqwa.world/privacy/). Questions go to support@taqwa.world.

## Attribution

Prayer times from Taqwa's own engine, the Qibla bearing by [Adhan](https://github.com/batoulapps/adhan-kotlin) (MIT), city data from [GeoNames](https://www.geonames.org/) (CC BY 4.0), the Manrope typeface (SIL OFL 1.1), and five adhan and takbir recordings from Wikimedia Commons — "Beautiful adhan" by Adam-synagda (CC0), "Adhan, Great Mosque of Mecca" by Seyfula Islam (CC BY 3.0), "Call to prayer from the Prophet's Mosque" by ejaz215 (CC BY 3.0), "The Adhan – Muslim Call to Prayer – Aaqib Azeez" (CC BY-SA 4.0) and "Eid al-Fitr Fajr azan at Malmö Mosque" by Islamic Center Malmö (CC BY 3.0). The Quran text and its translations are from the [Tanzil Project](https://tanzil.net), the reading font is KFGQPC Uthmanic Script Hafs from the King Fahd Glorious Quran Printing Complex, and the Mushaf page layout comes from the Quranic Universal Library data. The translations are by Saheeh International (English), the King Fahd Complex (al-Tafsir al-Muyassar, Arabic), Kementerian Agama Republik Indonesia (Indonesian), Muhammad Junagarhi (Urdu), Muhiuddin Khan (Bengali), Diyanet İşleri Başkanlığı (Turkish), Muhammad Hamidullah (French), Mostafa Khorramdel (Persian), Abdullah Muhammad Basmeih (Malay) and Muhammad Farooq Khan and Muhammad Ahmed (Hindi). The recitations are the [Islamic Network](https://alquran.cloud) per-ayah recordings, licensed to them by the reciters for free, non-commercial redistribution at the bitrates they publish and mirrored unmodified — Alafasy, Abdul Basit, Maher Al Muaiqly, Al-Husary, Al-Minshawi, As-Sudais, Ash-Shuraim, Ash-Shatri, Al-Hudhaify and Al-Ajmi, each credited by name in the app. Four of Alafasy's clips (Ayat al-Kursi and the three Quls) are bundled, unmodified, for the adhkar's first run, before those surahs are downloaded. The morning and evening adhkar are based on *Hisn al-Muslim* by Saʿid ibn ʿAli ibn Wahf al-Qahtani, through the [OpenDua](https://opendua.org) dataset by the Human Development Fund (CC BY 4.0). Full details in [`docs/ATTRIBUTION.md`](docs/ATTRIBUTION.md) and in the app under Settings › About Taqwa › Attribution & licences.

## Licence

Taqwa is free software under the [GNU General Public License v3.0](LICENSE). You may use, study, share and modify it, and anything you distribute that is built from it must stay under the same licence with its source available. That is deliberate: it keeps a free, ad-free app from being repackaged as neither. The bundled Quran text, translations, adhkar texts, typefaces, city data and audio are third-party works under their own licences, not the GPL, listed above and in the app; see [NOTICE](NOTICE) and [docs/ATTRIBUTION.md](docs/ATTRIBUTION.md).

Copyright © 2026 Mohamed Abulgasem.
