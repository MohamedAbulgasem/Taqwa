# Persian, Malay and Hindi: design (3 December 2026)

Taqwa grows from seven interface languages (English, Arabic, French, Turkish, Indonesian, Urdu, Bengali) to ten:
**Persian** (`fa`), **Malay** (`ms`) and **Hindi** (`hi`), each with a Quran translation, on branch `i18n/fa-ms-hi`.
The owner chose the three on 2 December 2026 (research: `Taqwa-work/languages-2026-12/report.md`,
`persian-malay.md`) and asked on 3 December for the whole of it on a branch, "across the website, README etc", with
Malaysia handled "with no transliteration the way you suggested" (`Taqwa-work/languages-2026-12/reports/Malaysian law
on Quran apps.md`, route B). The owner's own calls are marked **(owner)**; the rest are the Lead's, made while the owner
was away, and are marked **(Lead)** for the owner to check. The map of every place a language is wired is in
`Taqwa-work/i18n-fa-ms-hi/map/` (app-ui, platforms, content, site-docs-store, malaysia-rule, sources).

## Goals

- Every surface that speaks the seven languages today speaks the three: the shared interface, Android's and the
  iPhone's shells, the widgets, notifications, the Apple Watch app and the Wear OS app, the website, the privacy
  policy, the store texts and the README.
- Each language's Quran translation, from Tanzil, under the app's present terms (non-commercial, verbatim except
  documented repairs, credited).
- The Malaysia rule (below) in code, tests and every Malay text.

## Non-goals

- No change to prayer times: Persian is **Sunni only, as the app is** (owner, 2 December). No Ja'fari method.
- No Solar Hijri calendar for Persian (Lead): the Hijri date stays as for every language.
- The Galaxy watch **face**'s own resources (its name and editor words) were left in the seven languages it shipped
  in, the three seeing them in English, until the owner's go-ahead of 7 December 2026 brought them to the three for
  1.9.0: the styles and colours as each language's website names them, in its own words (Malay's and Hindi's in
  Latin until the owner's call of 8 December, now: Gerbang, Cincin, Matahari, Bulan, Ambar, Mutiara, Hijau
  sage, Malam; मेहराब, घेरा, सूरज, चाँद, एम्बर, मोती, हल्का हरा, रात), and the other words from their watch app,
  phone and website (`watchface/src/main/res/values-fa`, `-ms`,
  `-hi`), but for three new to the app's texts: Persian's «فاز» and Malay's «fasa», a moon's phase, since «ماه» and
  «bulan» alone also read as month (Turkish «ay evresi» and Indonesian «fase bulan» say the phase for the same
  reason), and Hindi's «बायाँ» and «दायाँ», the direct forms of the watch's «बाएँ» and «दाएँ» (its Qibla turns),
  agreeing with «कॉम्प्लिकेशन» as the Hindi site does. The slot names composed in the three (date and moon, the
  countdown, the day dial, left, right) wait for a native reader with the three languages' other texts
  (`docs/STORE-CHECKLIST.md`). The words the phone sends the face are each language's own: option (a) of the
  plumbing review (4 December 2026), the owner's call of 7 December for 1.9.0, after option (b) (Hindi's face words
  in English, `FaceScript.IN_ENGLISH`) stood from build 7. Persian and Malay draw in the face's own fonts (its Noto
  Sans Arabic subset, Manrope), and Hindi in the watch's own Noto Sans Devanagari UI, which
  `tools/watchface/get-system-fonts.sh` pins by SHA-256 from Android Studio's layoutlib copy (byte for byte the
  Wear OS 6 image's), so no step needs emulator-5558; the face gate measures all three (`date-fit.py`,
  `window-fit.py`, `hijri-fit.py`, `moon-fit.py`), and `FaceScript.IN_ENGLISH` is empty. The feed is one for every
  watch, so a Hindi phone's Wear OS app, Tile and Apple Watch show its Hindi words too. The Moon's date window drew
  Persian's longest weekday (چهارشنبه) at 0.51 of its size and Hindi's Friday (शुक्र) at 0.50 on the face's per-letter
  estimate; since the same go-ahead it estimates Persian's, Hindi's and Bengali's weekdays by name and Bengali's
  figures by their own advance, so every Hindi weekday keeps its full size, and Persian's longest is drawn at 0.64
  beside its widest day and Bengali's (বৃহস্পতি, at 0.50 since 1.6.0) at 0.58, all the room each day leaves them. The
  Wear OS app's strings do ship.
- Store screenshots in the three languages are a follow-up unless time allows (Lead). City names in Persian and
  Hindi script came in build 8b (the owner's answer of 5 December): Wikidata's labels of the items that carry each
  city's GeoNames id, 12,363 Persian and 11,469 Hindi names of the 34,134 cities, the rest in English
  (`tools/build-city-db.py`, `WIKIDATA_LANGS`); the website's 73 cities read the same in the app and on the site.
  A second pass the same day (a wrong name is worse than none) set aside labels that add a word for city or give two
  forms (`PLACE_WORDS`), corrected or dropped names another city's label gave or that do not spell the city's
  name (`NAME_FIXES`, `NAME_DROPS`, from a consonant screen judged by hand), and gave the 300 most populous cities
  and the capitals still without a name their own item's (the snapshot's second match): 12,385 Persian and
  11,391 Hindi names (Burao dropped by build 8b's review: its label wrote a letter Hindi does not use), 95 and 94 of the 100 most populous cities.

## Languages

| | Persian `fa` | Malay `ms` | Hindi `hi` |
|---|---|---|---|
| Script, direction | Arabic script, right to left; `arabicScript` true, as Urdu | Latin (Manrope), left to right | Devanagari, left to right |
| Typeface | the phone's own Arabic face, as Arabic and Urdu (Lead) | Manrope | the phone's own Devanagari face, as Bengali (Lead) |
| Register | one neutral `values-fa`, Iranian standard that Afghans read; a Dari reviewer later (Lead) | Malaysian standard (Bahasa Melayu), not Indonesian | standard Hindi, plain words |
| Prayer names | صبح، طلوع آفتاب، ظهر، عصر، مغرب، عشاء (Lead) | JAKIM's: Subuh, Syuruk, Zohor, Asar, Maghrib, Isyak (Lead) | फ़ज्र, सूर्योदय, ज़ुहर, अस्र, मग़रिब, इशा (native check) |
| Digits | Persian digits ۰–۹ and ٫ in sizes and counts where Urdu uses its own (new NumberStyle case); the Prayer ring's countdown and the watches in Western digits, as ar-EG and bn (Lead) | Western; decimal point, comma grouping (not Indonesian's comma decimal) | Western (Lead) |
| App name | تقوا | Taqwa | तक़वा |
| Quran text | Tanzil `fa.khorramdel` (Khorramdel, Sunni), its `[[...]]` footnote blocks stripped (Lead) | Tanzil `ms.basmeih` (Basmeih, Tafsir Pimpinan ar-Rahman), 81 damaged rows repaired in three kinds, each listed (Lead; two of the kinds await the owner: Content, Malay repairs) | Tanzil `hi.farooq` (Sunni), typing slips with a clear source repaired, nukta to NFC (Lead) |
| Read-aloud | offered only where the phone has a Persian voice (likely none) | where a Malay voice exists | where a Hindi voice exists |
| Store | Play `fa` only: the App Store has no Persian localization; the Persian listing and home page say plainly that prayer times are Sunni (Lead) | Play `ms`, App Store Malay | Play `hi-IN`, App Store Hindi |

## The Malaysia rule (route B)

- `QuranTransliteration.offered(ui, location)` is false when the interface is Malay, or when the location's country
  or its second country (R259) is Malaysia; with no stored location, a device time zone of `Asia/Kuala_Lumpur` or
  `Asia/Kuching` counts as Malaysia (Lead). A device region alone (`en-MY`) does not.
- When not offered, the reader and the Mushaf neither load nor draw the Quran's transliteration, the reading sheet
  has no switch for it, and the attribution screen drops its credit row; `docs/ATTRIBUTION.md` keeps the credit.
  The stored choice is kept, so leaving Malaysia or the Malay interface brings it back (hide, not switch off).
- The adhkar's du'a transliteration gets its own setting (`adhkar_transliteration`), seeded from today's shared key
  on first write, so every user keeps both choices. Du'a lines, tasbeeh dhikr labels and Latin surah names stay: they
  are not verses.
- No Malay text offers a transliteration: the Malay listing, site pages and release notes leave the word out, and
  `tools/store-listing-check.py` and `site/build.py` refuse "transliterasi" and "rumi" in Malay texts. English
  texts (README, App Review notes) say the line is not offered in Malay or in Malaysia. Other languages' site
  line "and a transliteration" stays (owner's call later).

## Content

- **Quran DB:** three rows in `TRANSLATIONS`, `USER_VERSION` and `QuranDb.VERSION` 6 to 7, damage scans, the
  default text per interface language, credits in `docs/ATTRIBUTION.md` and the attribution screen. The same bump
  strips every tag from `en.transliteration` (746 rows showed `<i>`/`<strong>` literally since the reader's first
  version).
- **Malay repairs** (Lead; the second and third kinds need the owner's call before merge). The decision of
  3 December was Basmeih's text as Tanzil carries it, and the law report route B rests on warns that a repair pass
  moves the Malay further from Tanzil's verbatim term and from any JAKIM edition (`Malaysian law on Quran apps.md`,
  line 32). The build changes 84 rows, each listed in `TRANSLATION_REPAIRS` and `docs/ATTRIBUTION.md`, in three
  kinds: (1) 24 take another copy's reading at the same place, 23 QuranEnc's (`malay_basumayyah`) and 92:11
  Quran.com's; (2) 59 take the translation's own spelling where no copy has it at that place: 54 rows of slips all
  three copies share ("tldak", "lblis"), 2:255's lowercase "yang" and missing full stop, 22:62's missing full stop and 19:63's stray one (the owner's calls of 5 December), 6:93's "wahyupun" (QuranEnc writes "wahipun") and 12:50's "tatkala"
  (QuranEnc keeps the slip there and reads it so in 29:28); (3) 3:183 is rebuilt from the fragment Tanzil's 3:180
  carries, a wording no copy has, which still lacks the Arabic's "why" (mengapa), so the verse's question is
  lost. For the Malay reader: complete 3:183 as "maka mengapa kamu membunuh mereka" (Kemenag's Indonesian 3:183
  has that clause), or ship the gap `docs/ATTRIBUTION.md` discloses.
- **Adhkar:** no licensed Persian, Malay or Hindi text exists, so the du'a translations are drafted from the Arabic
  with the English beside it, checked by a native reader, and ship with `reviewed=false`: the app shows the Arabic
  alone until the owner flips them (Lead).
- **Search:** the Arabic search folds Persian-keyboard letters (ی to ي, ک to ك; ۀ and ة to ه in the surah filter);
  `CityText.fold` folds Persian yeh and kaf and the Devanagari nukta, and under Persian and Hindi the city search
  first takes the translation search's fold (`CityText.fold` with the language), so a Persian city name is found
  with or without its non-joiner and harakat, on either keyboard. The translation search
  (`TranslationSearchFold`) drops the nukta from a Hindi query and row alike, and from a Persian one the harakat,
  the superscript alef, the tatweel and the zero-width non-joiner, with an Arabic keyboard's ي ى ك read as ی ک.
  A hit's snippet lights the words the folded search found (`TranslationSearchFold.matchedRanges`), each whole with
  its marks, so a Hindi word typed without its nukta or a Persian one without its harakat is lit too. The site's
  city search (`site/timetables.py` for the keys, `site/assets/timetable.js` for what is typed, one fold) folds the
  Persian letters as the app's searches do (ی and ى to ي, ک to ك, ۀ and ة to ه) and drops the Devanagari
  nukta, the tatweel, the Quran's small marks and the zero-width non-joiner.
- **Surah meanings** stay English under Malay and Hindi, as under French, Turkish, Indonesian and Bengali.

## Platforms

- Android: `values-fa`, `values-ms`, `values-hi` in the shared resources, the phone app and Wear OS; the Gradle
  locale filters and `locales_config.xml`; Glance and notification texts; `LocalizedNotificationCopy`,
  `DownloadCopy`, `WatchWords`, `WatchDigits`, `HijriMonthNames` and `PrayerNaming` rows land with the enum entries
  (each is read with `getValue` and would throw on a new-language phone otherwise).
- iPhone: `fa.lproj`, `ms.lproj`, `hi.lproj` in all four sets (app, widgets, Apple Watch, its widgets), the project's
  known regions and variant groups (through the store-target scripts' language lists), `CFBundleLocalizations`.
- Watches: Wear OS app strings and the Apple Watch tables ship; the Galaxy face's own resources ship in the ten
  since 1.9.0's go-ahead (above), and every one of the ten sends it its own words, Hindi's in Devanagari (above).

## Website, policy, store, README

- The site gains `/fa/`, `/ms/`, `/hi/` (meta.json, home, support, privacy), the city pages its language rule gives
  each language, hreflang and the sitemap; `tools/timetables` emits labels for the three.
- `PRIVACY.fa.md`, `PRIVACY.ms.md`, `PRIVACY.hi.md`, with their rows in `tools/privacy-check.py` **awaiting the
  owner's approval** (M3): until he approves, the privacy gate in `scripts/test.sh` fails on this branch by design.
  The three languages' app strings and iPhone location prompt (the eight lines per language the seven have rows
  for: items 1, 4a and 4f) got their rows on 4 December 2026, awaiting him the same way, and the gate lists the
  three policies, so it also failed while they were missing. He approved all 101 of the three languages' lines on
  7 December 2026, so every row is approved and the gate passes strict.
- `docs/store/listing/fa.md`, `ms.md`, `hi.md` (Play for all three, App Store for Malay and Hindi).
- README: ten languages, the three translations credited, and the Malaysia note.

## Order of work

1. Plumbing: the enum, every language table with real rows, digits, faces, voices, search folds, defaults, the
   check scripts' language lists, and the tests that enumerate languages.
2. The Malaysia rule, test first.
3. The Quran DB.
4. Platform shells (Android, iPhone, watches).
5. The interface strings in the three languages, each checked by a native reader; the adhkar drafts.
6. Website, policy, store texts, README.
7. The whole suite under the Mac's locks, then a whole-branch review and its fixes.

Rules that bind every step: commits as Mohamed Abulgasem with no AI trailer; no clock-time shapes in commits,
comments or docs (R69); no printed time with its place and day in public text (R327); the Quran is never voiced by a
phone voice; accessibility never changes the default look; no analytics; no comma in a backtick test name; every
Gradle run under the Mac's one heavy-job lock.
