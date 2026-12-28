# Taqwa prayer times that are never early — design

**Approved 27 September 2026** (draft 3 with Mohamed's answers in §10) · implemented on branch
`prayer-engine` the same day and completed 28 September 2026 (the pending decisions, rulings
R73–R92 in §12); tested by the owner on his phones on 28 September 2026 and squashed into main.
Draft 2 holds the full investigation. The engine does the heavy work, the app stays as simple as it
is today, the website shows the detail later.

Mockups: https://claude.ai/artifact/Dk3p2Upgwn2DfhsJTjiJfP · Research: `docs/research/2026-09-prayer-times/`
· Official data: `tools/timetables/official/` (MANIFEST.tsv, 658 tables).

## 1. The promise

1. **Never early.** No prayer is shown beginning before the local Sunni authority begins it, or,
   where there is none, before the timetable most local mosques follow. Sunrise and the end of eating
   are never after theirs (the end of eating is shown in About until the Ramadan release).
2. **Close.** Measured at each place's reference point against its authority's own timetable: at most
   1 minute late where the method is rebuilt exactly (class A), 2 where a detail is still unverified
   (B), 3 where Taqwa uses the authority's method before a full proof (D with data). Where mosques
   differ with no majority, 1 minute after the latest of them. Places not yet measured say so. The
   known exceptions are in §6.3.
3. **Simple.** The Prayer screen keeps its design. What a curious user wants to know is one tap away;
   what a user wants to change is in Settings.
4. **One engine** for the app and taqwa.world, with identical times.
5. **Sunni only.**

## 2. The app (launch release)

### 2.1 Prayer screen

Unchanged: the header, the ring, the five times, the Qibla card, the exact-alarms card, portrait and
landscape, and the widgets and notifications (they show the new times). One time per prayer, one Asr.

| Element | Shows | What it is |
|---|---|---|
| **ⓘ after the date** | Everywhere | A glyph at the end of the date text, adding no line; the city-and-date block is the 48 dp touch target. Opens a small card: "Diyanet timetable · Diyanet's times for İstanbul, reproduced and checked by Taqwa · About these times ›" (or "Cautious times", "{Authority} method, not yet fully checked", "Calculated by Taqwa"). |
| **Source label** | Wherever the times are not an authority's own checked timetable: cautious-times places (§3.6), an authority's method not yet proven against its timetable (class D with an authority), Taqwa's own calculation (no authority known) | Set into the prayer list card's top hairline, saying where the times come from: "CAUTIOUS TIMES ›", "PUBLISHED METHOD ›" or "CALCULATED BY TAQWA ›"; its words start where the prayer names start (under Arabic, at the right), 8 dp more air above Fajr and nothing else added; 48 dp touch height; opens About. No label means a checked timetable. Where it cannot fit that edge (a long language at a large text size on a narrow phone) it falls back to one tertiary line below the list. (Decision §10.1; on the edge since 22 Oct 2026 so the Qibla card keeps its place, and on the two D classes since the same day, the owner's call: people are told whenever the times are not a checked timetable.) |
| **Set by rule** | Where a high-latitude rule set a time (§3.8) | The outlined pill Jumuʿah uses, inline after the prayer's name; no extra height. On a polar day, one line under the list instead: today's translated sentence ("The sun does not rise or set here today…"), opening About. (Decision §10.6.) |
| **Sunni times card** | Once, in the registry's Shia-regions list (Iran, Iraq, Bahrain, Azerbaijan, Lebanon, Kuwait, Saudi Arabia's Eastern Province, northern Yemen, Gilgit-Baltistan, Kurram, Hazarajat) | "These are Sunni prayer times. In Shia (Ja'fari) practice, Maghrib and iftar are later." Below the prayer list, then gone. The site uses the same list. |
| **Cautious-times card** | Once, in cautious-times places (§10.9) | "Mosques here follow different timetables. Taqwa shows each prayer once they have all begun it." Actions "Match my mosque" and "OK". Below the prayer list; if the Sunni card also applies, this one comes first and the other waits for the next launch. |
| **Watch card** (1.7.0) | Android, while Settings › Watch offers "Install on your watch" or "Add the Taqwa face", until its x | In the one-time cards' slot below the prayer list, with their gaps, so it pushes the Qibla card down (the owner's call, 19 Nov 2026). One card per launch: a once-only card goes first and the watch card waits for a later launch. Put in only if the watch's reading comes before the first touch or scroll on Home, so the Qibla card never moves under a thumb. Watch spec §5. |
| **Clock line** | Only when the phone's zone data or hand-set clock disagrees with a change the app knows (§3.9) | One line above the ring, "Prayer times may be an hour off ›", opening a sheet with the fix. Landscape: top of the right pane. |
| **Other Asr** | When "Show both Asr times" is on | "Standard {time}" under Asr. |
| **Where timetables differ** | When that switch is on, in cautious-times places | Under the current prayer, before the earliest next start: "Islamic Foundation's Isha begins at {its time}"; after it: "Islamic Foundation's Isha has begun · Taqwa shows it from {Taqwa's time}", about 20 min later in Toronto in October. |
| **Current prayer** | Everywhere | Today's rule (the latest prayer that has begun is highlighted), except that Fajr stops being highlighted at sunrise and Asr at sunset. On the Prayer screen only; widgets change in the Ramadan release. (Decision §10.7.) |

Removed: the "AT THIS LATITUDE" card and its copy (Set by rule replaces it). Not in this release:
suhoor, iftar, imsak, suhoor alerts, Ramadan widgets (§7). No times-changed card and no "prayers I
already prayed" text: only closed testers ever saw the old times, and build 33's tester notes explain
the change.

### 2.2 Settings › Prayer times

| Row | What it does |
|---|---|
| **Timetable** (was "Calculation method") | Automatic first, naming what it uses ("Automatic · London Unified"). Then the timetables used near the user, each with today's Fajr, Maghrib and Isha; then "Other methods" (MWL, ISNA, Umm al-Qura …); then **Match my mosque**. Stored as `Automatic` or `Entry(id)`; each entry has a scope (unit, city, country or global). Outside a scoped entry's area Automatic applies, with one line in Settings, and the choice returns when the user does. Choosing a timetable that begins any prayer before Automatic in the next year shows: "Its {prayer} begins {n} minutes before {Automatic's name} on some days. Follow it only if your mosque does." |
| **Pray Fajr 5 minutes later** | Saudi Arabia only, off, inside the Timetable card: "Some scholars advise waiting a few minutes after Umm al-Qura's Fajr. The Fajr shown and its alert move; stop eating at Umm al-Qura's Fajr, 5 minutes before." Only while the effective timetable is Umm al-Qura in Saudi Arabia. |
| **High latitude rule** | Only when Timetable is one of the Other methods (authority timetables bring their own rule): Automatic, middle of the night, one-seventh, twilight angle. |
| **Asr** | Automatic, Standard, Hanafi; the note names the school by its shadow ("Automatic: twice the shadow, the later time, because Toronto's majority school isn't known"). |
| **Show both Asr times** | Off by default. |
| **Show where timetables differ** | Cautious-times places only, off by default. |
| **Manual adjustments** | Rows keep today's clock time. The first step below the timetable asks once per prayer: "Show Maghrib before Diyanet's time? A prayer prayed before its time must be repeated, and a fast broken before it must be made up. Only do this if your mosque's timetable is earlier." Buttons "Keep Diyanet's time" (primary) and "Use −2 min"; {source} is the authority, "the cautious time" or "Taqwa's time"; the fast sentence only for Maghrib. It asks again, more strongly, when the value passes the timetable's own margin. Stored with the registry entry; under another entry the row reads "−2 min · paused (set for Diyanet) ›" until re-confirmed. Floors: Maghrib at sunset, Dhuhr after transit, Asr at the Standard Asr. |
| Hijri date, Show sunrise | Unchanged. |
| **About these times** | New, at the foot. |

**Match my mosque.** Fields "Fajr begins" and "Isha begins", note "use the adhan time, not the
jamāʿah". Candidates: the place's listed timetables and Other methods. A match is both times equal or
at most 1 minute later, never earlier; an exact match wins, then the latest. It shows that timetable's
Dhuhr, Asr and Maghrib for today ("check these against the board") and the earlier-than warning before
"Use this timetable". One time matches: it names the timetable and the time that differs. Both off by
exactly 60 minutes: "your board may show winter time". None: "No timetable Taqwa knows matches both
times", with the list and Manual adjustments.

### 2.3 About these times

One screen, filled from the registry and the proof stamp:

- **Authority, checked** (Diyanet, Umm al-Qura, London Unified …): who publishes the times; how Taqwa
  reproduces them; how it was checked and through which date, or, for a unit with no official days,
  "not measured for {district}"; what is not verified; timetables some local mosques follow instead;
  "Taqwa is not affiliated with {authority}."
- **Authority, not yet fully checked** (class D with an authority): "{Authority} publishes the prayer
  times for {place}. Taqwa calculates them the way {authority} does, with a few safety minutes." With
  data: "Checked on {n} days so far: never before {authority}'s, up to {worst} minutes after." Without:
  "Taqwa has not yet compared them with {authority}'s own timetable."
- **Cautious times**: the timetables combined, by name; each prayer once all have begun it, Maghrib
  too (R155); on a day the far-north guard sets a later Maghrib aside, a sentence naming the timetable
  whose Maghrib is followed and the later ones, and saying so where the sun does not set (R157); today's
  table saying which timetable decides each time; Match my mosque.
- **Calculated by Taqwa** (no authority known): the method in plain words, the Asr school and why,
  "check your mosque".

Each has "If you are fasting: stop eating by {endOfEating}" (in İstanbul, Diyanet's imsak) and the
Sunni note where it applies, and "Prayer times settings ›" after its own section (under Match my
mosque where that shows), hidden when About was opened from Prayer times settings itself.

### 2.4 Words and access

- French Standard Asr: "Majoritaire" becomes "Standard". Notes name the school by its shadow.
- Terms Mohamed approves before translation: Cautious times (ar الأحوط, ur احتیاطی اوقات, tr İhtiyatlı
  vakitler), Set by rule (ar تقديري, ur تقدیری, tr takdirî), Calculated by Taqwa, Published method (ar
  الطريقة المعتمدة, ur جاری کردہ طریقہ, tr Yayımlanan yöntem; approved 22 Oct 2026). Other new strings go
  through the usual native review.
- The ⓘ and the source line have one screen-reader label ("Times by Diyanet, İstanbul. Opens whose
  times these are"), isolated segments for right-to-left, mirrored chevrons.
- Checked at 200 % font on 360 dp and 408×760 dp screens, in en and ar: the ⓘ adds no line to the date
  block; the line, pills and Asr control wrap cleanly.

## 3. The engine

### 3.1 Shape

- **Pure Kotlin in `shared/commonMain`** (`world.taqwa.app.prayer`), no dependencies. It replaces
  adhan2 for prayer times; adhan2 stays for the Qibla bearing until ported.
- **One entry point** for the Prayer screen, notifications, widget mirror, Tahajjud and
  `tools/timetables`: `dayTimes(place: Place, date: LocalDate, settings: PrayerSettings)`; `Place` is
  lat, lon, time zone and the units resolved for that point (§3.5).
- **One bounded, thread-safe cache inside the engine**, keyed on the point, date, the settings that
  change times and the registry-plus-core hash. The one-second tick only redraws.
- **Budget**: the worst cautious-times place-day in at most 2 ms on a low-end Android phone, asserted by
  a benchmark test.

### 3.2 Astronomy core

NOAA/Meeus apparent solar position iterated to each event's own moment, with the sun models
authorities use: `EXACT` (default), `DAILY(0h UT)` (Diyanet, Oman, Jamiatul Ulama), `CLASSIC` (noon
declination: MUIS, JAKIM), Umm al-Qura's declination bias, ESA's and MARW's Asr. Horizons per place
(−0°50′ default; Kemenag −1°/−2°; Jordan; JAKIM highland zones; Habous and INM by elevation, with
INM's and JAKIM's dip also applied to the Fajr and Isha angles). Deterministic on every target: tests
in `shared/commonTest` run on the JVM, Android and iOS against a committed golden vector of about 2,000
place-days.

### 3.3 The day

| Field | Meaning |
|---|---|
| `fajr`, `sunrise`, `dhuhr`, `asr`, `maghrib`, `isha` | What the app shows: when each prayer begins in the authority's own words. Where it prints one morning time, that time; where it says the prayer begins at a later column, that column (Kosovo: "Sabahu … fillon 20 min. pas imsakut", so Fajr = imsak + 20); never a column it labels as a mosque or congregation time (DUM RT: "Совершается в мечетях"). DUM RT's Dhuhr is its printed 12:00 until the meaning is confirmed (slice 2), since that is never early. |
| `sunset` | The astronomical sunset, for the invariants. |
| `asrOther`, `ishaOther` | The other school's time. |
| `earliestStart` | Per prayer, the earliest member's start (cautious places), for "Show where timetables differ". |
| `endOfEating` | The authority's printed column where it has one (Kosovo imsak, Tatarstan end of suhoor, Bangladesh sehri, Jamiatul Ulama's Fajr − 5), otherwise its dawn without its start margin at the earliest point of its zone; never after `fajr`. In About now; on the Prayer screen from the Ramadan release. |
| `imsak` | The authority's printed precaution, for the Ramadan release and the site. Only where the authority prints it (ruling R188): Tunisia's INM prints none in anything held, and the Singapore method outside Singapore has no table that prints one, so none is shown there and the end of eating stands alone. Brunei's MORA prints one (Suboh − 10, its page and its Taqwim), so it stays and the gate reads it. |
| `ends` | For the screen's highlight (Fajr and Asr only, §2.1), About and the site: Fajr at sunrise, Dhuhr at the Standard Asr, Asr at sunset, Maghrib at the earlier of the earliest Isha in play and red twilight (17°), Isha at `endOfEating`. |
| flags, provenance | Set by rule (which), Ramadan rule, adjustment; registry entry, version, class and the timetables that decided each time. |

- **A day** is the prayers that belong to date D: Fajr to Maghrib fall on D; Isha may fall after local
  midnight (Edmonton in early May, Santiago de Compostela in June) but before D+1's end of eating.
  TimelineBuilder, NotificationPlanner and the widget mirror work across yesterday, today and tomorrow,
  so an Isha after midnight still shows as next. Tests: Edmonton 4 May, Santiago 21 June.
- **Rounding**, once, inside the engine: a start is ⌈model + m⌉; sunrise, `endOfEating`, `imsak` and
  `ends` are ⌊model − m⌋; m is a signed margin in seconds fitted to reproduce the authority's minutes
  and rounding. Every instant is a whole minute; everything downstream prints it.
- **Invariants** (`endOfEating ≤ fajr < sunrise`, `maghrib ≥ sunset`, `isha > maghrib`, previous
  `isha < endOfEating`) are asserted in tests and the gate on the unadjusted day. At runtime a violation
  never throws: it resolves to the safe side, sets a flag and keeps the order.
- **Adjustments** apply after, with the floors of §2.2 and the order kept. They never move
  `endOfEating` or sunrise later.

### 3.4 Methods as data

The registry (`prayer/authority/`) holds each authority's published method: short name (≤ 20
characters, translated), angles, horizon, sun model, the authority's minutes and rounding, our margins
with the core hash they were fitted on, Asr and Isha school, end-of-eating kind, Ramadan rules,
high-latitude rule, reference points, scope, `validFrom`/`validTo` per version (JAKIM 2019, Diyanet
Europe 2023, ESA 2025, Uzbekistan 2026 …), each printed column's meaning quoted from the authority, and
a monitor source. Large tables are compact resources.

Two kinds of table say so in their method (track T4, 11 October 2026). A table the authority prints
the same every year, month and day for month and day on a fixed clock (the Islamic Foundation of
Ireland's, the IZ BiH vaktija, BIK's Takvimi), is computed as the year it was fitted on and moved onto
the date at the same moment of the UTC day (`fixedTableYear`), so that each year shows the table's
own times and the leap cycle cannot drift a start early. The date's own sun still bounds what the
table's year cannot know (the review of track T4): no sunrise after the sun's, no Maghrib before the
minute after its sunset, the date's own sunset, Asr's end and red twilight; and a 29 February the
table's year lacks is the later start and earlier end of its 28 February and of the day after read as
February. Where no table is held and Taqwa keeps the real dawn (IZ BiH's edge), Fajr is also never
before the date's own (`fixedTableOwnDawn`). A table that holds the day before's times on
known dates says so in its day rule, starts the later of the two days and ends the earlier: Umm
al-Qura's lag dates, MUIS's neighbours, and Kemenag's step at the March equinox (21 and 22 March).

### 3.5 Places

- **Store only the point** (lat, lon, zone; the city id for a picked city). Resolve country, admin-1
  and each authority's unit (JAKIM zone, Kemenag kab/kota, Diyanet ilçe, INM delegation, Algerian
  wilaya …) from a spatial index built at build time, memoised per data version. The registry entry is
  looked up on every call, never stored.
- **Where the time is computed**: the unit's reference point; the zone's latest point for starts where
  the authority works that way (JAKIM, Bahrain); Umm al-Qura at the city and the user's point. Always
  also at the user's own point: a start never earlier, sunrise and end of eating never later.
  *R118 note (3 Oct 2026, for the owner to confirm):* where the authority itself defines a town's
  times as its table point's plus a printed figure (the PA's al-Aqsa table and its town offsets), the
  printed times (every start, sunrise, the end of eating) are taken at the table's point alone, plus
  the figure, so the town carries the table's proven bound exactly; the user's own point still bounds
  the ends the authority never prints (Asr's end at the sunset, Maghrib's red twilight).
  *City points (9 Oct 2026, ruling R44):* "the city and the user's point" is now each place of the
  authority's own city list as a unit. Umm al-Qura has KACST's 173 places (ummulqura.org.sa's
  `cities.json`) within a minute's reach each. QMDB has every place of its own list, 5,676 points
  (the owner's decisions, 9 Oct 2026). Inside the reach of an app city's place the city's wins (the
  nearer city where two reach), elsewhere the nearest place whose reach holds the user. Each reach is
  measured by the engine's own rule: every time stays within 3 min of the place's own day and of the
  user's own point alone (`QmdbReach`, its fingerprint kept with the places and tested). Only the 86
  measured places claim a figure (Zhenis, inside Zhetysay's reach, is Zhetysay's). The unit's point
  rides beside the user's, the user's own band and curves beside the unit's (Kazakhstan's 46° and
  48° N), so no time is earlier than at the user's own point alone. Each measured unit's own tables
  are gated across its reach too, on a grid and at each event's worst point of a dense sweep, and
  checked on a third grid offset from both (the reviews of 9 and 10 Oct 2026). So its figure and its
  late limits hold for the whole unit, and each own-point row stays held to its own worst.
  Beyond every unit, a point table's edge with no end bound (a user there is beyond every reach,
  where R45's bound would cost more than a unit's own): the user's own point a minute later, with
  no figure.
  *Tables at their own points (the city-point audit, 10–11 Oct 2026):* an entry or a cautious member
  that is computed at the user's point, but checked against tables printed each for its own point,
  now carries those tables as units (`tablesAtTheirPoints`, rulings R30, R40 and R44). They are ISNA's
  mosques in the United States (35) and Canada (18), Canada's three families (6 mosques), Chicago's
  18° block (3), Manchester Central's Wifaqul table, the city tables of Delhi, Karachi, Tashkent,
  Bishkek, Gaza, Beirut, Damascus (two) and Baghdad, and BIK's base point. The nearest
  table whose reach holds the user rides as the fixed point beside the user's own, so the time shown is
  never before that nearest table, nor any end after it, and never earlier than the user's own point
  alone. *Round 2 (11 Oct 2026, the owner's rule "rather late, never early"):* every other table of
  the set within R40's class reach of the user (three minutes, 52 to 72 km) rides beside it too, the
  envelope (`TimetableMethod.envelopePoints`): every start the latest and every end the earliest over
  all of them, each end never after any of them alone; the Ottawa-Abrar-Kanata overlap is clean. The Syrian Awqaf's two Damascus samples are one
  table, so each of their units reads the other's point for the starts too (`startPoints`). A mosque's
  or a city's table reaches a minute of longitude, 17 to 24 km, its neighbourhood; beyond that a user's
  own mosque prints for its own point, as the method computes. That narrows R40, whose reach is the
  entry's class limit (three minutes, about 61 km, for these class D entries and class C members): a
  proposed ruling, for the owner. BIK, which applies one base table to the whole of Kosovo with
  whole-minute town offsets, reaches as far as class D. The Canadian families' night-fraction curves are
  read at every latitude in play. Beyond every minute's reach but within a table's class reach, the
  nearest such table rides as the fixed point and the rest beside it, for the starts too (round 2: the
  review's probe had found Calgary's north-east, Delhi's edge and the Wifaqul towns a minute or two
  before the nearest table). *The owner's decision of 17 Oct 2026 (Q1):* beyond every class reach the
  nearest such table still rides, out to five of its reaches (five minutes of longitude at the table's
  latitude, 83 to 126 km; `TableEnvelope.rideKm`), as a day alongside (`TimetableMethod.alongside`):
  the user's own day exactly as before, the table's own day at its own point, each read with its own
  curves, variants and margins, and the day shown their safe side (each start the later, each end the
  earlier), so nothing is later than the later of the two asks. Rabita's Helsinki calendar rides the
  same way across its ride (69 km; its region's margins stay on the user's own day), Helsinki's own day
  with its Asr a minute later past Diyanet's Helsinki unit. ISNA's Montréal and Ottawa mosques ride beside
  Canada's cautious times wherever those are followed (`Units.crossRide`, `Resolution.alongside`): just
  outside the two cities Automatic is the western families' cautious times, which no ISNA table had
  bounded. Manchester Central's Wifaqul table rides where Wifaqul is chosen, but keeps its bound as the
  UK's cautious most-followed member (`UnitSet.outsideAsMember`): its reach is the owner's question 2,
  accepted at the bound for now, and Automatic there is already never before its printed days. Just past
  the bound the times had run up to 4 to 5 min before the nearest table on some days (Winchester and
  Martinsburg against ADAMS, Angren against Tashkent, Drummondville against CCML, Porvoo against Rabita).
  Beyond the ride the method stands at the user's own point as before, with no edge minute. No figure is claimed beyond the minute's reach,
  but a cautious convention member keeps its own measured reach. BIK's own town list (the Takvimi's "Diferenca e vendeve": Sharri
  T + 2, five towns T − 1, Presheva T − 2, every other town T) is carried as start and end points beside
  the base point, which rides everywhere in Kosovo (rulings R118 and R120's construction, beside the
  user's own point). A named table chosen outside its area rides its table's point: London Unified as the
  fixed point within R45's three reaches (103.81 km), IACAD its nearest table's anywhere, with Dubai's main
  table beside it; Rabita's calendar is held across the Helsinki region (45 km) by wider margins (the fix
  round of 11 Oct 2026). Those three reaches are also London Unified's area when chosen, a proposed ruling
  (the owner's decision of 17 Oct 2026): an entry's own countries can be narrowed to an area
  (`RegistryEntry.area`, read only by `Registry.inScope`'s own-countries branch, so where Automatic follows
  or lists an entry it applies whatever its area), and beyond London Unified's it is out of scope (§2.2):
  Automatic applies, with Settings' one line, the stored choice kept for the user's return. That ended
  round 2's ride of London's point beside the user's own as far as Scotland. It is the one sanctioned
  exception to "never earlier than before": a stored London Unified there now shows Automatic's own day,
  whose starts can come before London's table and whose ends after it (the farther north and west, the
  more), and whose cautious Fajr and Isha come later than the choice showed before, from just past the
  area's edge (the south coast, Kent and Suffolk too); the comparison with the earlier engine holds those
  cells to its Automatic instead. The envelope, the nearest table's ride and these named claims are
  gated as promise-only rows (`official/gate/<group>-envelope.tsv`):
  an early start or a late end there breaks the gate, but their lateness is no unit's figure and no limit's. The app's own cities inside each new unit are gated at their own points, and the units
  that show a figure (ISNA's, BIK's) are gated across their reach as Umm al-Qura's and QMDB's are. Where
  such a table rides for the starts too, the ends shown are also never after those the same method shows
  at the user's point alone (`DayComputer`'s point 7, `TimetableMethod.endsBoundAtUserPoint`): the end of
  eating is held to the Fajr shown, the later of the two points', which under a Fajr margin below the
  end's had let it come a minute late. Only there: an authority's own unit keeps its table's ends, since
  its user's point alone can read a rule its table does not (DUM RT's white nights, up to two hours).
- **Unknown reference point or horizon**: the unit's safe edge and the deepest plausible horizon; no
  "at most" figure is claimed for that unit.
- **Near a unit or country border**: the envelope over the candidates within the location's
  uncertainty (the fix's reported accuracy, or 15 km for a picked city); the gate measures the lateness
  this adds at edge samples.
- **Before the index answers** (receivers at boot): the country authority's method at the point, with a
  margin covering its largest unit.

### 3.6 Majorities and cautious times

- **A clear majority** (a timetable followed by about two-thirds or more of a place's Sunni mosques,
  with evidence) is followed alone, like an authority (decision §10.2): London follows London Unified
  (37 of 55 sampled mosques), Montreal ISNA (12 of 16), Ottawa ISNA (6 of 6).
- **No majority**: cautious times over the **members**, published timetables in the manifest each
  followed by roughly a tenth or more of the place's mosques. Each prayer starts at the latest member;
  sunrise and the end of eating at the earliest. **Maghrib** (R155, the owner's decision of 24 Oct 2026,
  replacing the 26 Sep cap at the most-followed member's own minutes) is the latest time any member gives
  from the sun, never before the most-followed member's own Maghrib, and never before the real sunset at
  the user's point. South of about 62.6° that is the latest member's, like every other prayer; further
  north a member's far-north or winter rule time (Diyanet's five-hour winter day, a time borrowed on a
  polar day, a clock rule's estimate) counts only when that member is the most followed.
- Where members agree within 2 minutes over the whole year, the place shows the most-followed
  member's name; the times stay the latest.
- Example at launch: Toronto (no majority; the Islamic Foundation of Toronto, the Islamic Institute of
  Toronto and MAC Masjid Toronto).

### 3.7 Asr school

The local majority's, per region, each with its evidence, checked by the gate against every mosque
table held for the place: the authority's where there is one (Diyanet's is the Standard time although
most Turks are Hanafi); Hanafi in South Asia, Afghanistan, Central Asia, Bashkortostan, Gauteng and
KwaZulu-Natal, Iran's Sistan-Baluchestan, Golestan and Khorasan, and the Chicago metro (all eight
tables held are Hanafi, Arab mosques included); Standard in the Arab world, South-east Asia, the rest
of the US, Montreal, Ottawa and the Cape (MJC). Where the majority school is not known (the UK, the rest
of Canada), the later time: it is within Asr in all four schools, though late in the preferred time
for Shafi'is and Hanbalis, so Standard is one tap away.

### 3.8 High latitudes

1. The authority's own rule exactly where and when it applies it (Diyanet Europe's 2021 rule, EMB,
   DUM RT's summer window, DUM RF, IRN, QMDB, London Unified), fitted on its tables.
2. Otherwise the real time whenever the sign occurs.
3. A missing Fajr or Isha: the MWL Fiqh Council's proportion from 45° (1986), ramped so no start jumps
   earlier overnight.
4. No sunrise or sunset: the nearest latitude where they occur.

Two forms of rule 1 were added while building. An **authority clock rule** (`ClockRule`, ruling R82)
is an authority's own times for a date where its calendar leaves the sun in a place's polar seasons:
IRN's Tromsø calendar keeps Makkah's times ("Makkah time") where the sun gives none. The engine
applies it last, after the rate limit, at every point it computes at; a time the rule gives that no
day in order can show (a Fajr after the sun has risen, a "sunrise" at the sun's lowest point) is
declared in `notFollowed`, the gate counts that cell as declared, and About says so. A
**DawnOrMiddle end of eating** (rulings R75, R87) is an authority's own dawn angle where the sun
reaches it and the middle of the night where it does not (the practice of the UK's Karachi-family
and Germany's 18° calendars), instead of the MWL proportion, so the fast never begins after theirs.

Today's app applies one-seventh of the night every day above 48°, which puts Isha up to about 2 hours
before the real nightfall in summer; this ends that.

### 3.9 Time zones and clocks

The engine returns instants; the screen draws them in the phone's zone. A small table shared with the
site lists each change with its direction (Morocco −1 h from 20 Sep 2026, British Columbia, Alberta and
Manitoba +1 h from 1 Nov 2026, Kazakhstan −1 h from 1 Mar 2024) and expires. A row warns only on a phone
running a build that carries it, so a new row is due in a store build that users have before its date
(Alberta's and Manitoba's came after 1.1.0 (37)). Places that stopped going back an hour years ago have
rows too, for phones before Android 10 (Android 9 ships tzdata 2018e), which draw every winter an hour
early and get newer zone data only from their maker: Yukon from 1 Nov 2020, Syria and Jordan from
28 Oct 2022, Chihuahua from 30 Oct 2022 and Paraguay from 15 Oct 2024, all +1 h until 1 Nov 2029 with the
2026 rows; such a row is due before old data next goes back (Chihuahua 25 Oct 2026, Syria and Jordan
30 Oct 2026). Places whose true offset still changes in the year (Egypt, Palestine, Moldova, the Chihuahua
border, Greenland, Norfolk Island) cannot be a row of one offset and have none. The clock line shows
when the phone's offset under its own zone data differs from the true one, or when the clock was set
by hand (Android's automatic-time setting; on both platforms the server's `Date` header when online).
The sheet says which way the times are off ("may be an hour early" for British Columbia, "late" for
Morocco) and how to fix it, and says alerts are right only when the clock is automatic; when it cannot tell (iOS offline): "If
you set the clock by hand, prayer times may be an hour {early/late}. Turn on automatic date and time."
Tests: British Columbia and Casablanca, each with stale data plus a hand-set clock, and with automatic
time.

## 4. Rules and their basis

| Rule | Basis (details in `fiqh-rulings.md`) |
|---|---|
| A start is never before the authority's or the local majority's. | A prayer before its time must be repeated in all four schools (al-Mughni 1/237; al-Majmu' 3/79); Ibn Uthaymeen: invalid even by a minute. |
| Where trusted timetables differ with no majority, pray at the latest. | Ibn Uthaymeen, Jalasat Ramadaniyya. |
| Stop eating at the earliest, called a precaution. | IslamQA 311727, 221219; the doubt rule allows eating while unsure (al-Mughni 3/35). |
| Follow the local authority or majority; Taqwa makes no rulings. | IslamQA 66891; Ibn Baz 15636. |
| Safety minutes are small and physical, never at Maghrib for their own sake. | MWL Fiqh Council 1986 (Dhuhr, Asr, Maghrib, Isha +2; Fajr and sunrise −2); Ibn Hajar, Fath al-Bari 4/199. |
| The optional later Fajr in Saudi Arabia. | Ibn Uthaymeen (about the calendar before its December 2008 move to 18.5°); islamweb 294715, 296551. |
| Sunni only; say so where Shia are many. | Owner's decision; Sistani, Islamic Laws 722. |
| Say whose times they are and how sure Taqwa is. | The muezzin is entrusted (Abu Dawud 517); calendars are probable (Ibn Baz 1620). |

No scholar has reviewed these; Mohamed asked and found no one. About cites the sources, the app follows
only published authority methods and local majorities, and corrections are invited through
support@taqwa.world.

## 5. Proving it

- **Data.** `tools/timetables/official/`; the repository is public, so only the manifest and openly
  licensed sets (MUIS, DUM RT, London Prayer Times) are committed. The manifest becomes typed (entry,
  point, zone, method version, each column's meaning quoted from the authority, status) with a
  validation test. The Levant and Iraq captures are normalised into it.
- **Fitting** runs on the shipping Kotlin core, up to a cut-off date; the **proof** uses only later
  data. Perpetual tables are proven over a leap cycle.
- **The gate**, per unit, on every valid official day: each start at or after the official, sunrise and
  end of eating at or before, lateness within the unit's `lateLimit` (the class default or a recorded
  exception with its reason, §6.3). A cautious entry's starts, Maghrib among them, are checked against
  the latest member's printed time (R38, R155); a far-north guard day's Maghrib against a held member's
  time from the sun, with the gap stamped (R156); a cautious day with no Maghrib end is recorded too (R158). It also samples GPS points inside each unit, near its edges, for
  never-early and lateness; checks each Automatic Asr against the place's mosque tables; and checks that
  no class-D Fajr begins before the Fajr of most mosque tables held for the place.
- **Stamps** per unit: places, dates, place-days, Ramadan coverage, worst minutes, class,
  `provenThrough`, keyed on a hash of the engine and registry that a CPU's last bits do not move (the
  methods in canonical words, every double as whole millionths; only a value within its last bits of a
  rounding edge could, BUILD-LOG 10–11 October). A unit with no official days has no "at most" figure.
  About states the range and, after it, "not yet checked after {date}". `release.sh` and
  `ios-release.sh` refuse to build on a stale or red stamp; the Ramadan release also refuses unless every
  A/B unit's proof covers Ramadan 1448 or the gate has demoted it. Covers means the unit's own checked
  runs of its Fajr, its end of eating and its Maghrib each hold every day of the tabular month and a day
  each side (7 February to 10 March 2027 for 1448: the eve of the first tarawih and the last fast of a
  country that begins a day late, as the engine's own Ramadan for every authority but Umm al-Qura is the
  tabular month within a day), never the stamp's `first`..`last` envelope (ruling R145) nor the unit's days as a whole
  (ruling R148: the stamp writes each event's runs, `checkedByEvent`, for the entry and each unit; a table
  without a Suhoor column proves no end of eating, and a proven Fajr does not bound an end counted back from
  it); the check is `checkStamps -Pramadan=1448`, opted into for that build as
  `TAQWA_RAMADAN=1448 scripts/release.sh` and the same for `ios-release.sh` (ruling R146), and from eight
  weeks before the month a plain `checkStamps` says so. A timetable whose Ramadan days
  are not in the gate yet counts as covered (ruling R185, the owner's O4 of 12 November 2026) when all three
  are read from the files, never taken on trust, however its authority publishes: (a) its method is proven
  on the months held, a Ramadan among them (a green stamp; at every unit short of the month at least 28
  days of each of the three events inside the twelve months before, and at least 10 of each in one of the
  five Ramadans before; and of the entry at least 10 Ramadan place-days held out of the fit); (b) the
  monitor fetches the authority's own publication on its cadence and every day fetched is in the gate (an
  automatic source whose captures of the authority's own site, never a mirror's, the recipes turn into the
  entry's own gate rows; no fetched day waiting outside the gate, no unchecked day already printed in a
  capture held, and the source's newest fetch on record ended well, within 8 days for a weekly source and
  32 for a monthly one, bringing current days) — a check on the monitor's cadence, weekly at most, not on
  the day of publication;
  (c) the monitor demotes the entry by itself on the first failing day of the authority's own capture — prove writes a `@demoted` line
  into the gate file, the stamp carries it, the unit's city pages are held, the cover is lost and every
  release is refused until a person has proven the days or lowered the entry's class. The guard says of
  each entry short of the month `covered under O4` or names it with the conditions it fails
  (`docs/MONITOR.md`, "Prove"). An installed app's label is the registry's class and changes only with a
  new build.
- **The monitor** (slice 2): a scheduled local job, not public CI, that fetches each entry's newest
  published table (and Tripoli's daily from api.ifta.ly) and runs the gate on it; a failure opens a task,
  and a registry-only release follows within days.

| Class | Evidence | Shown as (ⓘ card) | Most after the authority |
|---|---|---|---|
| A | method rebuilt or open table; a year incl. Ramadan at 3+ spread places; never early on held-out data | "{Authority} timetable" | 1 |
| B | as A, with a reference point or season not yet verified | "{Authority} timetable" | 2 |
| C | cautious times over proven members, no majority | "Cautious times" (and the source line) | 1 after the latest member |
| D, authority known | its method with the tested safety minutes | "{Authority} method" | 3 where measured; otherwise not claimed |
| D, none | §6.2 (c) | "Calculated by Taqwa" | not claimed |

## 6. The registry at launch

### 6.1 Expected classes

| Class | Places |
|---|---|
| A / B | Saudi Arabia (Umm al-Qura), Türkiye (Diyanet), Singapore (MUIS), Malaysia's checked JAKIM zones, Indonesia's kab/kota with a fitted horizon (Kemenag), Egypt (ESA), Dubai (IACAD), Qatar (Doha: the later of the calendar and the ministry API, Maghrib + 3 all year), Morocco's fitted Habous cities, Algiers, Djelfa and Adrar (MARW), Tatarstan (Dhuhr B until §3.3's question is answered), Bosnia, Kosovo, Gauteng and KwaZulu-Natal (Jamiatul Ulama), London (London Unified's open table, and beyond its published years a curve fitted to past years with margins) |
| C | Toronto and Canada outside Montreal and Ottawa, the UK outside London, Ireland, France, Belgium, the Netherlands, the Nordics, Cape Town, Australia, Gaza |
| D | Everywhere else, per §6.2 |

### 6.2 What class D computes

| Case | Places | Method | ⓘ card |
|---|---|---|---|
| (a) An authority's unit not yet checked | Other JAKIM zones, Kemenag kab/kota without a fitted horizon, Diyanet ilçe beyond the checked districts, Algerian wilayas (per §10.4), DUM RF, the Uzbek Board | That authority's method at the unit's safe edge | "{Authority} method" |
| (a) A known authority, data thin | Jordan (18°/18°, sunrise −7, Maghrib +8), the PA (Maghrib +7), Lebanon (Asr +2, Maghrib +7, Isha 18° +1), Iraq (Dhuhr +5, Asr +5, Maghrib +4), Oman (18°/18°, Dhuhr, Asr, Maghrib +5, rounded up), Libya (national method at each city: Isha 18.5° +1, Dhuhr +4, Maghrib +5; in the east and south the end of eating at the 19.5° dawn mosques there use), Kuwait, Bahrain, Tunisia (INM's elevation), Bangladesh (Islamic Foundation: dawn at the district's east edge, adhan and iftar at the west), Kyrgyzstan, Dagestan, Montenegro, Sana'a's published points | The minutes tested never earlier in the research, refitted on the Kotlin core | "{Authority} method" |
| (b) A majority convention, no authority | The US (ISNA 15°/15°; Chicago metro 18°/15°, Hanafi), Ottawa and Montreal (ISNA), Pakistan and India (Karachi 18°/18°, Hanafi) | The convention with the MWL 1986 minutes | "{Method} method" |
| (c) Nothing known | Iran, most of Africa south of the Sahara, China … | Fajr prayer at the latest dawn convention in use in the region (18° where none is known), end of eating 2 minutes before the earliest; Isha at the latest convention + 2; sunrise −2; Dhuhr, Asr, Maghrib +2 | "Calculated by Taqwa" |
| (d) Always | Everywhere in D | Every published data point for the place (authority or mosque table) is a floor for starts and a ceiling for sunrise | — |

Asr per §3.7; high latitudes per §3.8.

### 6.3 Where 3 minutes can't be met

| Case | At launch | How late | What closes it |
|---|---|---|---|
| Cautious times | Yes | After the earliest member by up to about 20 min in Toronto (Isha, the latest member's against the earliest's, in early October); within 1 of the latest | By design; Match my mosque gives one timetable. |
| Morocco sunrise and Maghrib | No: slice 3 fits each city's horizon from Habous's tables | Until then up to about 8 min (sunrise as early) | Slice 3. |
| Indonesia, kab/kota without a fitted horizon | No: slice 3 fits them from the open myQuran API | Until then Maghrib about 4, sunrise about 4 early | Slice 3. |
| Algeria outside the base cities | Per §10.4 | Fallback: Oran up to 7 (Fajr, Isha), 6 (Maghrib), 5 (Asr); Tamanrasset up to 25, 22, 24; sunrise up to 6 and 22 early. Recommended fit: Oran 0–3; Tamanrasset 0–3, Asr up to 6. Other wilayas not measured | Slice 3, re-proven on the 1449 calendar. |
| Western Libya, Lebanon (D) | Yes | Up to about 5 (Libya), 4 (Lebanon) | A full Tripoli year from the monitor; Lebanon's perpetual table as parameters. |
| Tatarstan Dhuhr | Yes | Up to about 14 if 12:00 turns out to be a mosque time | The slice 2 question. |
| Bosnia south of Sarajevo | Yes | Up to about 16 at Fajr: IZ's town offsets have a sign error, so its printed dawn is before the real one; Taqwa keeps the real dawn and About says so | None: the authority's error. (Decision §10.8.) |
| High-latitude estimated days | Yes | Depends on the rule | The authority's own rule where one exists. |
| Hanafi and Standard Asr | Yes | 45–80 min apart | Not lateness: a school. |

## 7. Releases

**Launch release** (build 32 stays on manual release until it ships). Rough effort, for planning:

1. **Engine core** (about 1 week): astronomy, the day model, rounding, methods as data, goldens,
   benchmark; adhan2 out of prayer times. No visible change.
2. **Proof** (about 2 weeks): typed manifest, Levant and Iraq normalised, fitting on the Kotlin core,
   held-out proof, per-unit stamps, release checks, the monitor, the DUM RT Dhuhr question.
3. **Registry and places** (about 2 weeks): spatial index and unit tables, reference points, majority
   and cautious members, Asr regions, high-latitude rules, the class D table, Shia-regions list, Tehran
   removed; Kemenag horizons, Moroccan city horizons, Algerian wilayas (per §10.4).
4. **App** (about 1–2 weeks): ⓘ and card, source line, Set by rule and the polar line, Sunni card, clock
   line, the highlight change, About, Settings (Timetable, Match my mosque, Saudi option, high-latitude
   picker for Other methods, Asr, the two switches, adjustment dialog), migration, strings in seven
   languages; a new build and a fresh App Store submission.

Earliest launch: mid-November 2026. To launch sooner: Match my mosque's type-in and the "where
timetables differ" switch can follow in a point release; the Moroccan, Indonesian and Algerian fits can
ship as class D with their lateness stated.

**Ramadan release** (a few weeks before 1 Ramadan 1448, about 8 February 2027): "Suhoor ends" on the
Prayer screen before dawn in the fasting window, iftar, the printed imsak as a precaution, the suhoor
alert, Ramadan widgets and the widget highlight change, Tahajjud ending at the end of eating, "I'm
fasting today".

**Website** (after the app): city pages only for proven places, each saying "{Authority} timetable ·
reproduced and checked by Taqwa · Taqwa is not affiliated with {authority}" and a proof sentence from
the stamp; the "How Taqwa checks" page from the stamps; the detailed view (both Asr, suhoor, "rule"
marks); no link to the other month; past days folded at every width; "Print or save as PDF" for each
month from a print stylesheet, so every script prints correctly. Built 29 September 2026 (design and
details in `docs/superpowers/specs/2026-09-29-city-pages-design.md`): "proven" means every day a page
shows lies inside the days the gate actually checked, for the place's unit or, for cautious times,
every member there (ruling R115; the stamps record those days); a cautious place shows two proof
tiles — days checked, and "0 starts before the timetable that decides it" — with no "at most" figure
and a sentence without a date (rulings R105, R111, R112), in the app's About screen as on the site.

## 8. Migration (launch release)

Versioned, run before any reader, per-field writes, each case tested:

- **Method.** If `calculation_method_user_chosen` is not true: Automatic, whatever is stored (today's
  app writes a country default on every location save). If true: TEHRAN and the authority stand-ins
  (SINGAPORE in SG, MY, ID, BN; KARACHI in BD; TURKEY in TR; UMM_AL_QURA in SA; EGYPTIAN in EG; DUBAI,
  KUWAIT, QATAR at home; ISNA in US and CA) become Automatic; any other becomes `Entry(global id)`.
  Tests: UK with MWL and no flag → Automatic; PK with KARACHI and no flag → Automatic; flag with
  TEHRAN → Automatic; flag with MWL → Entry(MWL).
- **Remove** `applyCountryDefaultMethod`, `CalculationMethodDefaults` and their three call sites, so a
  location save never writes a method.
- **Asr**: a stored Hanafi stays; Standard or nothing becomes Automatic.
- **Kept overrides that begin earlier** (a chosen timetable or a negative adjustment) stay stored but
  are applied no earlier than Automatic's times until re-confirmed; Settings shows them as paused.
- The high-latitude preference is kept for Other methods and ignored otherwise.
- Notifications rescheduled on first launch, `MY_PACKAGE_REPLACED` and iOS background refresh; on iOS
  the old build's pending alerts can fire until the app next runs (testers only).

## 9. Decided

| Question | Decision |
|---|---|
| Indonesia's Fajr | Kemenag, the majority; Muhammadiyah is a named timetable. |
| Maghrib minutes | The latest timetable's from the sun, never before the most-followed one's own (R155, 24 Oct 2026; capped at the most-followed one's own until then). |
| Later Fajr after Umm al-Qura | "Pray Fajr 5 minutes later", Saudi Arabia only, off by default. |
| Scholar review | None available; sources in About, corrections invited. |
| Suhoor, iftar, imsak, alerts, Ramadan widgets | Ramadan release; About gives the end of eating until then. |
| Both Asr times; "ends by" lines | Two switches, off by default. |
| "Your adjustment" tag | Dropped. |
| Sunni card, clock warning | Kept, each only where it applies. |

## 10. Answered (27 September 2026)

1. **Source line**: the ⓘ everywhere, and "Cautious times" only where mosques differ with no majority.
2. **Clear majorities**: a timetable followed by about two-thirds or more of mosques is followed alone
   (London = London Unified).
3. **Eastern and southern Libya**: Mohamed got the adhan times on 27 September: Benghazi Fajr 5:02,
   Maghrib 18:31; Sabha Fajr 5:28, Maghrib 18:54. These are a 19.5° dawn (5:02:21 and 5:28:52) and
   sunset + 1 minute (18:30:02 and 18:53:14), earlier than the national calendar (in Benghazi by about 5 min at Fajr
   and 3 at Maghrib). So the east and south do not pray later; the national method computed at each city is
   never early there, and the 19.5° dawn in use there is taken as the end of eating (Ramadan release).
   No + 20 interim. Superseded on 28 September by ruling R73 (§12): the east and south follow the
   local adhan for Fajr and Maghrib too.
4. **Algeria**: each wilaya is calculated at its own seat with the ministry's rebuilt method, checked
   against its tables.
5. **Fasting before the Ramadan release**: accepted; About shows the end of eating.
6. **Set by rule**: kept, inline after the name.
7. **Current prayer**: Fajr stops being highlighted at sunrise and Asr at sunset, on the Prayer screen
   now and in the widgets in the Ramadan release.
8. **Southern Bosnia** (left to Claude): keep the real dawn and say so in About.
9. **Where mosques disagree**: C. In cautious-times places a once-only card below the prayer list:
   "Mosques here follow different timetables. Taqwa shows each prayer once they have all begun it.
   Match my mosque ›" with "OK".

## 11. Risks

- **Size.** Four slices before launch (about six weeks), and much of the world starts at class D:
  honest, a little later than the mosque, never earlier.
- **Thin data** in most of the Arab world outside Saudi Arabia, Türkiye, Egypt and the Maghreb, and in
  South Asia.
- **Big moves** for testers who update: Hanafi Asr in South Asia, Chicago and the UK (45–80 min later
  than today), summer Isha above 48° (up to about 2 hours later), Maghrib in Iran. New users see the right
  times from the start.
- **Copying**: the engine rebuilds methods from published tables and ships none, except openly
  licensed data (MUIS, DUM RT, London Prayer Times).

## 12. What changed while building (27–28 September 2026)

Rulings made against the gate and the archive while implementing this design, each refining or
replacing a point above. R-numbers refer to the build ledger
(`.superpowers/sdd/2026-09-27-prayer-engine/progress.md`). R73 onwards are the completion of
28 September, when the owner delegated the pending decisions ("make the best judgement calls";
never early first, good accuracy where most Muslims live).

- **R17/R22/R24**: §3.8's 7-day "ramp" is replaced by a flat rate limit — a missing sign's Isha
  estimate may not move earlier than the day before by more than 20 minutes, nor the end of eating
  later by more than 20 minutes, checked over the full lookback and applied to a value borrowed
  from a substitute latitude as much as to a local estimate; Fajr moving later stays uncapped.
- **R18/R19/R23**: polar-day handling (§3.8) triggers only when the place itself has no sunrise or
  no sunset that day, not a broader condition; a place's own real sign always wins over the
  substitute latitude's estimate, and a place computes its own Fajr or Isha independently whenever
  its own night gives it one.
- **R28**: every day-of-year curve (twilight curves, LUPT, IFI) is indexed on a 366-slot leap-year
  reference and stored as an envelope over neighbouring days, so the four-year leap cycle can never
  drift a start early.
- **R30/R44/R45**: a "point table" concept — a cautious member or single-authority timetable
  carries its own reference point (`fixedPoint`); past its proven reach, the point still bounds the
  ends only (`ENDS_ONLY`) while starts fall back to the user's own point at the entry's edge margin.
- **R37/R41/R57**: §6.3's late-limit exceptions live in the registry itself, per event, per unit or
  entry, each with a reason, so the figure shown in About and the figure the gate checks are the
  same one; an exception needed on most of an entry's events demotes the whole entry's class
  instead.
- **R39**: an authority whose Fajr follows a curve or a night rule gets its own end-of-eating rule
  from a separately fitted curve, never derived from the late-start curve.
- **R40**: a unit's radius (§3.5) is set from how far its own point can be later than a nearby point
  before crossing the entry's class limit, not the much smaller reading a literal application of
  §3.5 gave, which had put some of the app's own reference cities a class too low.
- **R42**: a fitted per-day curve is recorded as the derived parameter it is (the authority's
  effective twilight angle per day), never as the printed table itself; each curve file states its
  source and that the underlying table is not committed.
- **R50**: §2.2's "Other methods" are global by design; every other registry entry is in scope only
  where Automatic would offer it nearby or in its own countries, so a named timetable is not offered
  somewhere it was never meant to reach.
- **R52/R70**: §8's paused-timetable behaviour is a stored key (`prayer_timetable_confirmed`) plus
  the Automatic entry it was confirmed against (`prayer_timetable_confirmed_under`); travelling to a
  place whose Automatic entry differs re-pauses the choice until it is confirmed there too.
- **R58**: the astronomy core's twilight search retries from the sun's lower culmination before
  reporting a crossing missing, and DUM RT's summer rule (§3.8) is keyed to each town's own missing
  dawn rather than a fixed calendar window.
- **R61/R65**: at DUM RT's edge (no fixed point), a night whose lowest sun sits within about
  two-tenths of a degree of 18° takes the safe side of the values either side of that band, rather
  than whichever the raw search happened to land on.
- **R62**: a rate-limited Isha is never held later than the next day's end of eating, and never
  earlier than the rule's own unlimited estimate.
- **R63**: About's "at most N minutes" (§2.3) reads the stamp's own measured worst per event, not
  just the class or a registry constant, so it updates itself as the proof does.
- **R64**: Norway is split from Sweden in the Nordic cautious group (§6.1) — `no.cautious` pairs
  Diyanet Europe with IRN, `se.cautious` with Rabita — instead of one shared Nordic entry.
- **R67**: an authority's own stated clock-time rule (a fixed Dhuhr, a floor) is a method parameter
  that may be committed with a KDoc citing the authority's rule, distinct from a copied table row.
- **R69**: withdraws this design's earlier "already public" exception for a restricted table's
  printed time (§5): nothing in the tree, including this document, may show one — the spec is not
  public until it is pushed.
- **R71**: Umm al-Qura's Ramadan/lag date list (§6.2) runs out after 2030; past it, the engine takes
  the later of that day and the day before for starts and the earlier for ends.
- **R73**: eastern and southern Libya (§10.3) follow the local adhan the owner observed, not the
  national calendar: Fajr at the 19.5° dawn and Maghrib at sunset + 1 min (an exact fit at Benghazi
  and Sabha, 700 km apart), Dhuhr, Asr and Isha the national method, the end of eating the 19.5°
  dawn; those units are class D, checked only at the owner's two observations, which the gate holds
  as an open table; About claims no figure for a start not checked at a unit.
- **R74**: Sudan keeps 18.3°/18.0° (an exact fit to the one verified government table) and gains a
  Ramadan-only Isha floor of Maghrib + 90 min on the entry's Ramadan dates (a 2026 imsakiya
  circulating under the Fiqh Academy's name), recorded as a late limit of 13–19 min.
- **R75**: the UK outside London (`gb.cautious`) is never early against every non-faulty calendar of a
  62-calendar Mawaqit survey: families followed by about a tenth or more become members (§3.6) — a
  late-dawn member (a 366-slot curve from the latest printed Fajr of the nine-calendar late-dawn
  family, about 12.4° in winter to 8° in summer), Karachi's end of eating at the 18.6° dawn or the
  middle of the night where it is not reached, a Scotland variant with Glasgow's Asr minutes;
  Hanafi stays the default; outliers are recorded. Cost: summer Fajr 15–28 min later in England
  (Plymouth 33–37), the end of eating 47–147 min earlier from May to August.
- **R76/R77/R78**: the US and Montreal/Ottawa mosque-table floors stay (never early against every
  held mosque outranks 5–7 min at Dhuhr and Maghrib); Chicago stays cautious (four of seven tables
  at 15°, no majority); Canada's three families stay and apply beyond the held tables; IISC Calgary
  (one mosque, 10°/10°) is not a member and is recorded as a known early case.
- **R79**: France's 15° family (summer Isha up to 38 min later) and the Nordic summer lateness
  (Diyanet Europe's takdir beyond its city tables) stay: never early, the cost recorded; Timetable
  and Match my mosque are the user's way out.
- **R80**: the end of eating under GMP and ICCI is the authority's own dawn as an end (§3.3: its
  printed Fajr without the start margin, an end curve fitted to no late end), floored at the
  Moonsighting rule's own dawn across the GMP reach, instead of R39's 18° dawn.
- **R81**: R42's per-day envelope curves stay; harmonics would only add lateness.
- **R82**: Tromsø follows IRN's Makkah-time rule as an authority clock rule (§3.8): IRN wherever the
  sun allows, IRN's whole Makkah day where the sun neither rises nor sets, Fajr kept before a real
  sunrise on about fifty summer days and declared not followed, Maghrib never before a real sunset,
  the rule's dates widened a day either way until IRN's 2027 calendar is held; the rule lives in the
  Tromsø unit only and Automatic follows IRN within its reach. The rule's own dawn ends the fast
  where its Fajr is shown; a whole rule day is not polar; a paused timetable pairs Fajr with its own
  day's sunrise. Cost: summer Maghrib up to 314 and Isha 238 min after IRN's (the real sunset).
- **R83**: the notification planner skips a Maghrib or Isha start whose window the next Fajr has
  already closed (R72's nights), and "next" on the Prayer screen is never a passed instant there.
- **R84/R85/R86**: the golden vector (§3.2) is about 2,000 place-days at invented grid points, every
  entry kind, generated on the JVM and checked on Android and iOS, in minutes from UTC midnight; the
  benchmark (§3.1) is a host guard on the worst cautious place-days plus an emulator measurement;
  `release.sh` and `ios-release.sh` refuse to build on a stale or red stamp (`checkStamps`, which
  needs no archive).
- **R87/R88**: a continental spot check (54 Mawaqit calendars in France, Belgium, the Netherlands,
  Germany and Canada, each survey repeatable): the Netherlands gains a Maghrib floor by month,
  France gains Diyanet Europe as a member, Belgium's near-horizon "Fajr family" were congregation
  times (faults), Germany gains a late-dawn member and an 18° DawnOrMiddle member. Belgium's Maghrib
  keeps §3.6's cap at EMB's own minutes (EMB is followed by 42 of 64 Brussels mosques); the Diyanet
  calendars' earlier Maghrib is recorded. Recorded, not fixed: Diyanet Europe beyond its city tables.
- **R89**: a point table's final end, after every clamp, bounds the ends at every point in its reach.
- **R90**: no repair pulls Fajr before a real dawn. At the polar edge an authority's sunrise
  precaution comes before another member's dawn, and IRN's summer rule puts its own Fajr after its
  sunrise; the engine keeps Fajr before the sunrise it shows, moving the sunrise later to the minute
  after Fajr (never past the sun's own) before it moves Fajr, and where the sun has risen by that
  Fajr it moves Fajr to the minute before and declares it not followed; a cautious day pairs the Fajr
  shown with its own member's sunrise. What remains: on up to nine days a place in the week the sun
  stops setting the sun has risen by every member's Fajr (declared), and the members' sun models can
  disagree on whether it set at all.
- **R91**: About's cautious text names the Maghrib cap on a day it decided the Maghrib (§2.3, §3.6):
  the most-followed timetable's own minutes rather than the later Maghrib of the members named.
  Superseded by R155 and R157 (24 Oct 2026).
- **R92**: R62's cap on a limited Isha reads the next day's end of eating as shown, after that day's
  clock rule, band, table bound and R90, so a limited Isha never lands on the end shown.

## 13. What changed after launch

R93–R129 are in the build log. R130–R154 are the parked engine waves' (W1 R130–R134, W5 R135–R139,
W6 R140–R144, W3 R145–R147, the monitor's W9/W8 R150–R154), recorded in their own branches. From R155 on,
the rulings are listed here too. (The cautious-Maghrib branch's first commits, up to d8aeba25, called
R155–R157 R130–R132.)

- **R155** (owner, 24 Oct 2026, option B with the far-north guard (a)): cautious Maghrib is one rule with
  the other prayers. "Cautious Maghrib is the latest time any of the place's timetables gives from the
  sun, never before the most-followed timetable's own Maghrib, and never before the real sunset." Each
  member counts at its Maghrib from the sun (its sunset plus its own minutes, before its own day-length
  rule holds it later; `PrayerDay.maghribBySun`); a Maghrib a member's rule sets instead (Diyanet's
  five-hour winter day, `PrayerDay.maghribHeld`; a polar day's borrowed time or a clock rule's estimate,
  `setByRule`) counts only when that member is the most followed; on a day the real sun does not set at
  the user's point no member's Maghrib counts as from the sun; and Maghrib is never before the minute
  after the real sunset at the user's point (`DayPipeline.realSunset`, the exact sun at −0.8333°: the
  Lapland fix). The 26 Sep cap (`Cautious.MAGHRIB_AGREEMENT`) is gone; it amends R38's Maghrib exception,
  supersedes R88's cap half (Belgium's Maghrib is Diyanet's) and R91, and takes away R87's Dutch floor and
  Task 7g's MJC Maghrib margin, which existed for the cap. The Dutch floor, on the exact sun, also covered
  the minute by which Mawaqit's exact-sun rendering of Diyanet's rule can follow Diyanet's own daily-sun
  table: without it Mevlana Moskee Amsterdam's calendar is a minute after the Maghrib shown (Diyanet's own)
  on 8 days from January to April, recorded in the Dutch survey as El-Gazali, Fatih and Lyon's DITIB are in
  the Belgian and French ones. The owner chose this over a smaller Dutch floor on 25 Oct 2026, having seen
  the measured size: Dutch Maghrib 1 to 3 min earlier than under the floor on about 73% of place-days at
  254 cities (1 min on 47,915, 2 on 18,758, 3 on 1,218), never before Diyanet's own. A minute the sun gives that is no member's own Maghrib shown is real: it
  marks nothing set by rule or polar. The guard acts wherever Diyanet's winter day binds, from about 62.6°
  north (Molde, Kristiansund, Trondheim, Levanger, Namsos, Bodø, Svalbard, Lapland, Iceland); there a
  Diyanet-following family sees Maghrib before its mosque's printed winter time (Trondheim up to 13 min,
  Namsos 31), and the owner accepts it. That is not quite "as before", the premise he accepted it on. On
  most of those days the cap had shown the same minute, but where Diyanet's held Maghrib is within 2 min of
  the other member's, as the hold starts or ends, the cap showed Diyanet's held minute and the guard shows
  the later of the sun times, 1 to 2 min earlier; and on a day the real sun does not set the guard shows the
  most-followed member's own, where the cap showed Diyanet's 1 to 2 min later. The review probe of 25 Oct
  2026 (app cities, Oct 2026 to Sep 2027) found 23 place-days earlier than the cap: 8 winter days at the
  hold's edges (Molde 2, Kristiansund, Trondheim, Stjørdal, Levanger, Bodø and Harstad 1 each) and 15
  without a real sunset (Alta 6, Harstad 3, Rovaniemi 3, Bodø 2, Longyearbyen 1); the final verification
  of the same day found 29, the other 6 being Kiruna's days without a real sunset (4 and 9 to 13 June 2027),
  every one at most 2 min earlier; never before a member's Maghrib from the sun, the most-followed member's
  own, or the minute after the real sunset. The owner confirmed the 29 days on 25 Oct 2026, having seen the
  guard's measured size: the shown Maghrib comes before Diyanet's winter-rule Maghrib by up to 124 min at
  Bodø (89 days), 138 at Harstad, 141 at Alta, 142 at Longyearbyen, 75 at Mo i Rana and 18 at Levanger (the
  engine's own Diyanet method where no Diyanet table is held), never before IRN's Maghrib or the real
  sunset.
- **R156** (owner, 24 Oct 2026, following from R155's far-north guard; item B of the adversarial check): the
  gate checks a cautious Maghrib like every start, against the latest member's printed time, and reads each
  member's printed Maghrib as the guard counts it. The most-followed member's, and any member's whose Maghrib
  follows the sun that day, as printed. A member that is not the most followed and whose own day-length rule
  holds its Maghrib later than the sun (Diyanet's five-hour winter day, `PrayerDay.maghribHeld`) at its
  Maghrib from the sun (`maghribBySun`; no table prints it). A member whose Maghrib a rule sets outright (a
  polar day's borrowed time, a clock rule's estimate), or any member but the most followed on a day the real
  sun does not set at the point, not at all. Each such member's days, how many were checked at the sun, and
  the shown Maghrib less its printed one go in the report and the stamp's `maghribGuard`, with the cells no
  member's time checks; recorded, never broken. Diyanet's Trondheim table on 1–5 January and 9–31 December
  2027 is the one held case: 28 days, shown 0 to 13 min before its printed winter Maghrib, as R155 accepts.
  Every Maghrib column the cap had set to `-` is checked again (`M`), and each cautious entry's Maghrib late
  limit was measured anew (gate of 25 Oct 2026): Australia 9 (the TURKEY preset's sunset + 7 against LMA's),
  France 6, Canada 8, Toronto 7, Norway 50 (Diyanet's nineteen-hour summer day at Trondheim), the Nordics
  126 as before (Luleå's), Cape Town 2, Ireland 3 as before; the Netherlands' 8 is gone (1, the class's).
  A cautious entry has no unit late limits, so Norway's 50 holds at every Norwegian point: Oslo, Bergen,
  Kristiansand and Stavanger, whose measured worst is 5, 4, 1 and 1, would pass up to 50 min late, as Sweden's
  126 (Luleå's) already does at Stockholm. Scoping it to Diyanet's Trondheim rows needs late limits by member
  unit on a cautious entry, which is left for later. One engine fix came out of that run: Rabita's member
  takes its Helsinki calendar's Maghrib month by month; the cap had hidden that it ran up to 2 min before the
  calendar, which showed past Diyanet's Helsinki unit (5,286 early cells at the envelope's points 42 to 69 km
  out). Rabita's Maghrib is fitted, a derived parameter as R42 records one, not the printed table: the
  calendar's rule is the sun at about −1.22° rounded to the minute (−1.2183° + 7 s gives 354 of 2026's 365
  printed minutes, the other 11 a minute either side), and `Europe.RABITA_MAGHRIB_SECONDS` (0 to 120 s past
  sunset + 3½, by month) is the least half minute per month that keeps the member at or after that calendar on
  every day of the leap cycle 2026–2033, whether Mawaqit keeps its year-agnostic 2026 calendar as it is or
  regenerates it by the rule (the Lead's review of 25 Oct 2026; the first fit, to 2026 alone, ran a minute
  before the kept calendar on September and October days of 2028 and 2032). A table by month, not the
  calendar's depression, since −1.22° would leave a band with no Maghrib near midsummer at about 65.3–65.7°
  north, which the member reaches. On its own at Helsinki in 2026 it is on the calendar's minute on 42 days, a
  minute after on 195 and two on 128; never before it at Helsinki 2026–2035 nor at the gate's 309 Rabita
  points 2026–2033. `CityPointsEnvelopeTest` walks both calendars day by day from 2026 to 2033 at Helsinki
  and across its ride; the monitor's `fi-rabita-helsinki` (manual, due 2027-01) asks for the calendar to be
  captured again in January 2027 and the fit checked against it.
- **R157** (owner, 24 Oct 2026, item D; replaces R91): About and the site keep a sentence for the far-north
  guard, since on its days "each prayer once all have begun it" does not hold for Maghrib. Where some member's
  own Maghrib is later than the one shown: `about_cautious_maghrib_guard` ("it follows the sun, as {the member
  whose Maghrib from the sun is shown} calculates it, rather than the later Maghrib of {the later members}, set
  by a high-latitude rule") where the real sun sets at the user's point, else `about_cautious_maghrib_no_sunset`
  (it follows the most-followed timetable, as there is no sunset here): never "it follows the sun" on a day the
  sun does not set. "Which timetable decides" names a member whose Maghrib from the sun is the minute shown, so
  Trondheim in December names Diyanet, never no one. The site says the same per day (`guard`, `maghribBySun`,
  `sunSets` in the document; app = site, R117). South of about 62.6° nothing is said: over every class C city
  from Oct 2026 to Sep 2027 (the sweep of 24 Oct 2026) the guard decided Maghrib on 755 place-days, 330 with a sunset (Trondheim, Bodø
  and nearby in winter) and 425 without (the midnight sun and the polar night).
- **R158** (not the owner's; the gate of 25 Oct 2026, as R26; confirmed in the Lead's review of the same day): a
  cautious Maghrib end not after the Maghrib shown is left out, as R26 leaves out an Isha end not after the
  latest Isha (in the pipeline R26 acts through `Ends.withNextDay`, the members coming without Isha ends). By
  that member's timetable Maghrib's time is over when it is shown, so a later member's end would be a late end,
  which no gate event checks. Its reach over the app's class C cities, Oct 2026 to Sep 2027 (measured 25 Oct
  2026, after Rabita's leap-cycle fit): 127 city-days at 12 places show no Maghrib end, from Haukipudas (65.2°N)
  to Longyearbyen (78.2°N), 17 April to 26 August 2027 (Norway 81, the Nordics 46: Haukipudas 1, Akureyri 2,
  Kemi 10, Boden 8, Tornio 6, Mo i Rana 4, Rovaniemi 6, Bodø 11, Kiruna 13, Harstad 15, Alta 16, Longyearbyen
  35). On 20 of them main showed an end, after its earlier Maghrib under the cap; on the other 107 main showed
  none either, as it repaired the day into order and dropped the end, and 88 of those are now in order without a
  repair. At Haukipudas on 4 June 2027 Diyanet's Isha (23:57) comes a minute after its own Maghrib and a minute
  before Rabita's Maghrib shown (23:58). With Rabita's first fit it was 129 days at 13 places, 22 of them
  differing from main, Luleå on 30 May 2027 among them, where the gate found it (now Rabita's Maghrib 23:02,
  Diyanet's Isha 23:03: an end).
  Not every such day is in order without a repair: 24 of the 127 are repaired. 5 newly, where main showed an end
  and needed none: Boden 15 and 26 June, Kemi 18 and 23 June and Tornio 27 June 2027, where the Maghrib shown is
  not before the latest member's Isha and the repair puts Isha a minute after it (1 to 5 min later than on
  main). The other 19 were repaired on main too (Bodø 3, Harstad 4, Kemi 1, Alta 4, Longyearbyen 7), as are 385
  far-north class C city-days in all (473 on main): left for later.
  The gate records each cautious entry's own place-days with no Maghrib end, with their dates, in its report and
  in the stamp's `maghribNoEnd`, as `maghribGuard` records R156's: recorded, never broken. The gate of 25 Oct
  2026, after the leap-cycle fit, records none: no cautious gate point has such a day (Luleå on 30 May 2027,
  where the gate found the rule, now ends at Diyanet's Isha), so no stamp carries the key yet.
  A future "ends by" line (when a prayer's time ends, if the app or the site shows one) shows, on a day with no
  Maghrib end, nothing for Maghrib, or "{the member}'s Isha has begun", never a later member's end.
- **R159** (not the owner's; found by the November round's scratch gate of 25 Oct 2026): Kharga's Dhuhr
  margin is +48 s, not +40. ESA prints Kharga's table from a point about 0.29° west of the town, so its noon there
  runs 68 to 70 s after the town's every day, and ESA's own sun (an almanac formula) puts noon up to 4 s after this
  core's in early November each year. Fitted on Kharga's 45 held days, none of them in early November, Dhuhr +40 came
  before ESA's printed Dhuhr in early November 2026. ESA's rule asks up to 43 s over 2026–2028; +48 adds
  the Conventions' 5 s. Nothing else moves. `GulfEgyptProofTest` holds every day of 2026–2028 at or after the town's
  noon plus 74 s to the nearest minute, with no printed time (R69). The follow-ups ESA's 2026 page leaves (Rafah's
  Fajr, Sidi Barrani's Isha and end of eating, Kharga's other starts, Taba) and their deadlines are in the build log.
- **R160** (not the owner's; the gate, as R159; the owner said yes to ESA's tables for the two towns on 25 Oct 2026):
  Rafah's Fajr margin is +11 s (the national +2), Sidi Barrani's Isha +15 s (the national −4) and its end of eating
  −20 s (the national +5). ESA's own daily page, read by hand for every day of 2026 on 26 Oct 2026 (2027 is not
  served), prints the same minutes as Dar al-Ifta's pinned September and October at all 29 towns, and shows these two
  towns' tables computed off the town: Rafah's from about 0.06° south and west, Sidi Barrani's from about 0.16°
  north. With the national margins Rafah's Fajr was a minute early on 2 days in June and Sidi Barrani's Isha on 14
  days and its end of eating a minute late on 20, from late April to early August 2026; their rows had held 52 Wayback
  days and September to November. Fitted on each town's whole year with the Conventions' 5 s (needs 6, 10 and −15);
  nothing else moves. ESA's rule at the fitted points, with its own almanac sun, asks no more in 2027 and 2028 than
  in 2026. `GulfEgyptProofTest` holds every day of 2026–2028 against the sun at ESA's point with its allowance (5 s
  after at Rafah's dawn, 3 s after at Sidi Barrani's dusk, 4 s before at its dawn), to the nearest minute, with no
  printed time (R69): red at the national margins, green from +8, from +14 and at −20.
- **R161** (not the owner's; found by `prove` of 1 Nov 2026, which left za.mjc's own November row out; the margin
  is the Lead's measured decision of 1 Nov 2026): za.mjc's Asr margin is 0 s, the model's own Asr with no early
  margin, not −60 (Task 7g's one month). The MJC states no method. Its Asr ran about a minute before the exact one
  in September 2026, but it moves later against the exact one by about 1.0 s a day through October and November
  (1.02 s fitted over those 61 days), so −60 showed Asr a minute before the MJC's on 15 and 30 November 2026. A
  day's need is the least margin that keeps Asr at or after the MJC's; the worst need of each seven days from the
  1st is −98..−81 s in September, −103..−87 in October and −73..−53 in November, with about ±35 s of rounding
  scatter about the trend. Projected forward, the worst need is about −24 s by 15 December and about −8 s by
  31 December, so 0 s, with the Conventions' 5 s, covers the trend through 31 December 2026; −48 (the 91 days'
  −53 plus 5 s) would very likely leave December Asr times a minute early. The same line passes −5 s about
  3 January 2027. What 0 s costs: za.mjc's own row (91 days) goes from 49 exact and 42 a minute late at −48 to
  2 exact, 63 a minute late and 26 two minutes late, its worst 2 min against a late limit of 3. za.cape (Cape
  Town's page) keeps its worst: its Asr goes from 29 exact and 62 a minute late to 21 exact and 70 a minute late,
  worst 1, at its limit. No other entry moves. No sun model could project instead, as R159 projected Kharga's: none
  tried puts the MJC's Asr within one rounding window over the 91 days (an MWL sun at the Cape Town point, tried
  with the Asr's sun taken at any hour, a latitude from 36° to 33° S, a declination bias up to 1°, a shadow factor
  from 0.97 to 1.03 or any year's phase from 2019 to 2030, each alone: the best spreads 82 s), though its Dhuhr is
  the noon there to the nearest minute. Follow-up: when the MJC's December capture arrives (~1 Dec), refit on
  September–December and project January; if January needs more than 0, a patch must ship before 1 January 2027.
  If the MJC publishes a 2027 year calendar, fit on that. `MjcAsrTest` holds every day of the pinned November 2026
  at or after the MJC's printed Asr, with no printed time (R69).
- **R331** (owner, 2 Dec 2026, the margin: +20 s, not the +15 s first built; the refit itself is R161's follow-up of 2
  Dec 2026 on the MJC's December, not the owner's): from 1 January 2027 za.mjc's Asr margin is +20 s, 0 s before it, a
  dated change as R330's (`TimetableMethod.since`, in Africa/Johannesburg's solar day); every other margin is its own.
  The MJC's page computes its month when it is read, and only Asr moves from one read to another, by a minute on some
  days and never by two. The captures held: September a night read (the night of 29 September), October the monitor's
  midday read of 1 October (the Wayback copy of the night of 9 October has Asr a minute later on 12 days, about 22 s
  later throughout), November a night read, and December twice: the Lead's hand read at the month's turn (the night of
  30 November) and the cloud monitor's evening read of 1 December, which has 7 December a minute earlier and 27, 29 and
  31 December a minute later (a read on the morning of 2 December gave the hand read's again). September's, the Wayback
  October, November's and the hand December (the night reads below) fit one line within about ±30 s (the exact Asr plus
  an offset rising 0.414 s a day): the steps at the month turns that R161's figures suggest come from October's midday
  read. At 0 s no day of either December is before the MJC's Asr. The basis: each December day the worse of the two
  reads, carried on the least-squares line of October to December's daily needs (the Fitter's bound, 0.864 s a day) with
  R161's ±35 s of scatter, plus the Fitter's 1 s and the Conventions' 5 s, asks more than 0 from 15 January and +15 s by
  31 January 2027. The window's own largest residual is 36.1 s, against R161's 35, so the Conventions alone would ask
  +16. What 31 January asks depends on the basis, each on its least-squares line: −16 s on the night reads, −4 on the
  worse of every October to December read each day (the Wayback October in place of the midday one), +15 on R331's basis
  (October's midday read, and the worse of the two December reads each day), +41 on the evening December alone. The
  owner's trade: at +15 a January read that runs about 22 s later, as October's night read ran against its midday read
  (the line + 22 s), leaves 24 January a displayed minute early; +20 clears the four simulated Januaries (the line, a
  flat −15 s, the line + 22 s, on which 24 January then lands on the printed minute with nothing to spare, and the
  evening December's tilt), while the tilt read later still (+22 s) leaves 5 days early at +20 and 7 at +15. Its cost:
  on the flat January za.cape sits 2 min after its latest member on one day (10 January) against its limit of 1, which
  under `Prove`'s class C and D rule only leaves that row out of a proof (R185 demotes only a class A or B timetable's
  own row), never a demotion, and nothing is early: rather late, never early (the owner's rule of 11 Oct 2026; "never
  early first", his delegation of 28 September). 2026 keeps 0 s exactly: a flat margin would put za.cape over its limit
  on 4 days of September–December 2026 at +15 and on 15 at +20 (on the cloud's December), hence the date. January at +20
  is a projection; the MJC's January capture of 1 January 2027 is the check: if any of its days is before the MJC's Asr
  at +20, a patch ships at once. February asks more: on R331's line +16 on 1 February, +22 on 8 February (Ramadan's
  first day), +28 on 15 February and +40 on 1 March. The change has no end date, so a second step must ship before 1
  February 2027: the MJC's January capture of 1 January 2027, read at several hours of the day, refits it. A method
  holds one `since` today, so the step is a second dated change or a higher value, that refit's call. If the MJC
  publishes a 2027 year calendar, fit on that (R161's lead; none was found on its site, though a secondary source says
  it prints a yearly wall calendar). Installs not updated keep 0 s: on the line no simulated January day is early for
  them, on the later-read January 5 are, and February is early on either. `MjcAsrTest` holds every day of the pinned
  November and of both December reads (the cloud's, pinned at the landing, and the hand read, kept as a manual capture)
  at or after the MJC's printed Asr, and every January 2027 day's margin at or above the October to December line's ask
  on the larger of the two December reads' bounds each day: red at 0 s (from 15 January) and at +14 s (31 January),
  green at +20, with no printed time (R69).
- **R335** (the Ramadan 1448 build's London lane, 14–15 Dec 2026, under the owner's never-early standard; the owner has
  not ruled on it): from 1 January 2027 gb.london.lupt follows LUPT's 2027 table, a dated change as R330's
  (`TimetableMethod.since`, in Europe/London's solar day), and a dated change may now carry its own sun model, Asr
  model, Fajr and Isha curves and end of eating, each a field the method has and reads on the day alone. The weekly
  monitor's capture of 7 Dec 2026 holds the year. Against it the 1.8.0 and 1.9.0 engine is early at Asr on 319 days
  (Standard) and 307 (Hanafi), by a minute and on 10 and 12 of them by two, early at Fajr on 15 days, Maghrib on 22 and
  Isha on 10, and ends sunrise on 65 days and the end of eating on 56 a minute after the table (13 and 14 of them among
  Ramadan's guarded days). LUPT 2027 keeps 2026's gaps but Isha's on four days; its sunrise and Maghrib lie within one
  minute's rounding of the sun read once a day at its transit (`SunModel.CLASSIC_NOON`), where on the sun at each moment
  they spread about two minutes through the year (later than the table in spring, earlier in late summer, as the
  declination moves between the transit and the moment), and both its Asr within one minute's width of the shadow read
  with the declination at 12:00 UTC (`AsrModel.UTC12_ONE_SHOT`, at most a quarter of an hour from London's transit); its
  Dhuhr is the same on either sun. So from that date the method reads that sun and that shadow, its curves are R28's and
  R49's rule on that sun (`LondonUnifiedCurve`'s `fajr2027`, `isha2027` and `endOfEating2027`: 2026's gaps and 2027's on
  the fit's days, every year from 2025 to 2040), and its margins are the Fitter's on 2027's days outside Ramadan 1448's
  guarded days with the Conventions' 5 s (sunrise +23 s, Dhuhr −24, Asr +96, Maghrib −24, Isha −25, the end of eating
  +24), Fajr's two seconds below the Fitter's (−26, not −24; below). 2026 keeps its own fit exactly. The split is
  R330's: fit, LUPT 2027 but the guarded days (7 February to 10 March 2027) at the table's point; held out, the guarded
  days at the point and at the ten points the 2026 rows read the M25's edges and corners at, as the Ramadan guard counts
  held-out days alone (R246); the edges read the fit's file too, each a replay of the table the point reads (R214). The
  table is the monitor's capture, pinned as it is and cut in two beside it
  (`archive/code/manual/gb-london-lupt/r335_split.py`). Nothing in 2027 is early or ends late at the point, the edges,
  the M25's sweep (R297) or the envelope's cities; at the point 2027's worst is 2 min (Fajr, Isha, the end of eating)
  and 1 min for every other event, on the guarded days 1 min, and at the edges and across the sweep every event is
  within its recorded limit. Fajr's margin: at the Fitter's −24 the sweep found one day at one point of the M25's far
  south-west a second past Fajr's recorded 5 min (the user's own dawn there, as R44 has it, on a day a step of LUPT's
  gaps leaves the point itself late by most of a minute). R270 would record 6 min as the unit's reach limit, over the
  4-min ceiling that waits for the owner and until then holds a release and London's page. A second less margin still
  leaves that day at 6; two seconds less, 3 s of safety in place of the Conventions' 5, keeps the sweep's worst at 5.
  The owner may instead accept 6 (R270) and take −24. Five of the 2027 rows west of the table's point read a minute past
  2026's rows at the same places, the user's own sun as R44 has it (Fajr 4 at Uxbridge, Heathrow, Kings Langley and
  London Colney, Asr Hanafi 3 at Cobham), each within the unit's limits, so the 22 rows join `own-points-worst.tsv` as
  `generateOwnPointWorst` measures them. The change has no end date: LUPT 2028's capture (the monitor's December run,
  `Horizons`) is its check. `LondonUnifiedCurveTest` derives both years' curves again from the held tables; `SinceTest`
  and `LondonUnifiedTest` hold the rule (every 2026 day the method's own, the change's fields from its date and never
  before), with no printed time (R69).
- **R337** (the 2027 tables' Egypt round, 25 Dec 2026, under the owner's never-early standard; the owner has not ruled
  on it): ESA's day pages of 1 January to 10 March 2027 are held at all 78 towns, every row held out, and Taba and
  Berenice change from 1 January 2027, a dated change as R330's (`TimetableMethod.since`, in Africa/Cairo's solar day);
  every other margin and every day of 2026 is as it was. ESA prints 70 towns of 2027 from 2026's points and eight from
  another, five of them the town itself. At Taba, whose own later starts were sized for a 2026 point 49 km west of it,
  those starts would run 3 minutes after the 2027 table on 42 event-days, over class B's 2, so it takes the national
  margins, fitted on none of the 2027 days. Berenice's unit stands at 2026's point, 22 km south of 2027's: no held day
  is early there, but by ESA's rule projected at the new point (R160's and R172's practice: ESA's own sun, the widest
  offsets its 2026 minutes show, every day of 2027 and 2028, 5 s over) Asr, Isha and the end of eating would be a
  minute wrong from spring on, so from that date Asr is +15 s, Maghrib +7, Isha +18 and the end of eating −13. The other
  six keep their margins, never early on the held days nor by the same projection (`GulfEgyptProofTest`). No limit
  moves. ESA's tables from 11 March on are still to be read; April's to September's settle Berenice.
- **R338** (the 2027 tables' Dublin round, 25 Dec 2026, under the owner's never-early standard; the owner has not ruled
  on it): the ICCI's end of eating is its own rule worked out on each date at each point
  (`EndOfEating.DawnOrNightFraction`, the later of 18° and 18/60 of the night before sunrise) and its Fajr and Isha
  curves are that rule (Isha's the earlier of 17° and 17/60 of the night after sunset) read on each month and day itself
  (`TwilightCurves.fajrByYears`, `ishaByYears`), in every year. R80's curve by month and day has to hold for a whole
  leap cycle, and 2027 is the year furthest from that cycle's earliest dawn: against the ICCI's 2027 table the end of
  eating was a minute late on 5 February, and Ireland's cautious entry passed three limits (Fajr 3 min in June, the end
  4 min in July and August, Isha 6 min on 30 July and 4 and 5 August). The limits stand, and four are now tighter (the
  ICCI's Fajr 7 to 4 and Isha 5 to 4; the cautious end 3 to class C's 1 and Isha 5 to 4). The 2027 table is computed 5
  km south of the entry's point, so three margins are the Fitter's on both years (the end +14 s, sunrise +1, Maghrib
  −18) and do not count as held out. On 165 days the ICCI's 2027 feed prints two Ishas, its congregation's fixed time
  and, never before it, the one its own rule gives: the second is the start the gate reads and the app keeps, on every
  day of the year. The proof is 7g.
- **R339** (the 2027 tables' Tatarstan round, 25 Dec 2026, under the owner's never-early standard; the owner has not
  ruled on it): Zainsk's unit stands at the point DUM RT computes its table for (55.29° N, 52.01° E, fitted on the 2026
  table alone, 5 km south-west of the app's city point, which its tables are gated at too) and takes DUM RT's common
  margins; Mendeleyevsk keeps its own Fajr and Asr margins (+23 s and +81 s, the Fitter's on its 2027 table, so not
  counted as held out). Before, three Fajrs of 2027 were early on nights the sun only just reaches 18°. The white-night
  figures 2027 raises at 15 towns past those of R291 are measured (R270) and wait for the owner; none is Kazan's. The
  proof is 7b.
- **R342** (owner, 25 Dec 2026, "Yes I accept for Morocco": his exit under R185, and R270's figures over 4 min): Habous's
  winter rounding is recorded as the measured limit, and no place is demoted for it. Habous prints whole minutes, and in
  winter one minute stands in its table for several days while the sun moves on; Taqwa's time follows the sun, so toward
  the edge of a place's reach it steps a minute further from the table before the table steps too. The December 2026 table
  reads one minute past the limit at 15 places, always on the safe side (a start late, a sunrise or end of eating early):
  Rabat's, Beni Drar's and Ksar El Kebir's Isha 3 min, Ouezzane's Isha 5, Larache's Maghrib 3, Arbaoua's 4, Saidia's 5,
  Farkhana's sunrise 3, Bouznika's 4, Tangier's and Nador's 5, El Jebha's 7, and Ifrane's, Chefchaouen's and El Aioun's
  end of eating 3. Nine were the unit's own limit or the class's and are by hand (`Maghreb.habousWinterMinutes`, held to
  the stamp's measured worst); six were their reach's and are generated (`ReachLimits.kt`), the five over 4 of them in
  `ReachRows.RULED`. The baseline of the tables' own points takes El Gara's sunrise 3 (`generateOwnPointWorst`). It is not a refit: a margin
  fitted on December would govern every later month (R330's date lasts), and a seasonal margin would need every held month
  proven again; and nothing is early for it, because a limit bounds lateness alone: the golden vector and every time of 1
  December 2026 to 31 March 2027 at the 187 units and Morocco's app towns are the same. **Not in the ruling, and left out
  of the gate:** the reach sweep (`generateReachRows`, about 1,700 points a place, where the table he was shown came
  from `CityUnitsTest`'s grids of at most 216) reads 25 more events at 21 places one minute past their limit in the same December, never early:
  their December row is not in the gate (`ma-habous.tsv` names them), so those places say the published method in December.
  Ait Ourir is one of them, by its Isha, so its own-point Maghrib of 4 is not recorded either.
  **Manual adjustments stay as they were** (R270, R289): the nine by hand are figures of the reach, not of the place's own
  point, so the point where a prayer moved earlier asks its stronger question keeps the place's earlier limit
  (`Maghreb.habousMinutesBeforeWinter`, read by `marginMinutes`), 2 min for the Isha of Rabat, Beni Drar and Ksar El Kebir and
  for Larache's Maghrib. **Measured figures that rose under a limit already recorded,** so no limit moved and none was
  in the table he was shown: Fes's Maghrib 5 min (limit 5 since R199, 4 measured until now), which Fes's page and About now
  say, and which is over 4 and so is put to him by itself; Azemmour's Dhuhr and the Fajr of Khemis Sidi Abdeljalil and of
  Souk El Arbaa 2 (1 before), inside class B's 2.
- **R349** (the monitor's run of 28 Dec 2026, under the owner's never-early standard; the owner has not ruled on it): a
  coming year's table read weeks before the year begins is provisional, and Tunisia has one method for every year. The
  2027 that INM's site printed on 26 November had Fajr later and Isha earlier than its 2026, more where a delegation
  stands higher, and R330 (the owner's "yes follow INM 2027", 27 Nov 2026) followed it from 1 January 2027. On 28 December
  the monitor read 1 to 3 January otherwise, and the whole year, read again that day at all six delegations, is INM's 2026
  rule: the same dates differ by a minute at most. The answer stands and the tables have changed: INM's 2027 is still what
  is followed. So the dated change is taken out, Tataouine's and Tala's dip is in their twilight in every year, and of
  R330 the owner's refit stays (Dhuhr and Maghrib 2 s later), now for 2026 too; Fajr is refitted with them, 5 s later, as
  the fitter asks over both years. From now on a table from which a method changes on a date is read again in the last
  ten days before that date, and the change is held to that second reading. London Unified's 2027, read so on 28 December
  2026, was the same as before; ESA's was read first on 25 December; the MJC's page shows the current month alone, so its
  January is read on 1 January. `sources.tsv` asks for INM's and London's next year.
