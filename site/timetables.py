"""The prayer-time pages of taqwa.world: a page per city and language, an index per language, the
"How Taqwa checks" page per language, and the section at the bottom of every home page.

They are rendered from the one document tools/timetables writes (_data/timetables.json) with the
app's own prayer-time engine. Every time, date, number and name about a city in that document is
already written the way the app writes it for a reader there, in the page's language and that
country's digits; this module only places them in the site's sentences (each language's
meta.json, under "timetable") and markup, and formats nothing about a city itself.

A page shows whole months only (ruling R116): this month, whose every day the gate checked, and
the next only once every day of that is checked too; until then this month stands alone. The
document carries exactly those months, and nothing here assumes a second. A page is complete
without script: every day of its months is in the markup, today's row is lit for the day the page
was built, and the Today card shows that date. assets/timetable.js then makes it live in the
city's own time zone (see that file).

A city that has had its page and whose current month is not wholly checked (the document's "waiting",
ruling R341) keeps its address: its page says there are no times, why, and what to do until they are
back, and holds no time, no table and no script.

A city whose thirty days of Ramadan are all checked has them on a page of their own under its page
(the document's "ramadan", spec §13): the sheet's nine columns, one line on the first day, and the
picked crescent. The browser's print of that page is the picked sheet (assets/ramadan.css). The city's page links to it
from two months before the month to its thirtieth day, and one page per language, /<lang>/ramadan/, lists them all by
country, as the index lists the cities, whose index leads there with one line (spec §13.7).

Every sentence on a city page is one of two things: an app string the generator filled for the
city in the page's language (`pages[lang].strings`, so the page says exactly what the app's About
screen says), or a site sentence from meta.json. A site sentence may carry a "|" where its opening
words are set in bold (the card's foot, the app section's points): the mark is the site's own and
is never shown.
"""
import datetime
import hashlib
import html
import importlib.resources
import json
import math
import os
import re
import unicodedata
import zoneinfo

import campaigns
from stores import block as store_block

SECTION = "prayer-times/"
# Under a city's page: its Ramadan page, at the same address every year. Under a language's home: the list of them.
RAMADAN = "ramadan/"
# A city's page links to its Ramadan page from so many days before the month's first day, two Hijri months, to its last.
RAMADAN_LINK_DAYS = 60
RAMADAN_DAYS = 30
# The app's version from which it has every time a Ramadan page shows, the end of suhoor among them, and the file the release
# cut writes the app's version into (scripts/version-files.sh). Until then the pages say of the app only what it does have.
RAMADAN_APP = (1, 10, 0)
# How many days before the month's first day the app opens the month's timetable, so that it can be printed in time (Mohamed, 26 December
# 2026): at the start of that day in the app, 24 January 2027 for 8 February, and here from the day's Maghrib, never before the app.
# Until then, and again from the later Eid day's Maghrib, the app's card says what the app has all year. When the app's day moves, this
# one number moves with it.
RAMADAN_APP_OPENS = 15
APP_BUILD_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "androidApp", "build.gradle.kts")
CHECKS_PAGE_SLUG = "how-taqwa-checks"  # reserved for the "How Taqwa checks" page; no city may use it
# The index's section of the cities with no page in its language, and the prefix of its countries' ids
# (the regions' countries take the bare codes, which the city pages' breadcrumbs link to).
OTHERS_ID = "others"
OTHERS_PREFIX = "o-"
# The index's last section, of the cities waiting for their month's check (ruling R341), and its countries' prefix.
WAITING_ID = "waiting"
WAITING_PREFIX = "w-"
# Where the checks page sends a reader who wants to see the proof for themselves (spec §5.6).
STAMPS_URL = "https://github.com/MohamedAbulgasem/Taqwa/tree/main/tools/timetables/official/stamps"
DESIGN_URL = "https://github.com/MohamedAbulgasem/Taqwa/blob/main/docs/superpowers/specs/2026-09-26-taqwa-prayer-times-engine-design.md"
HOME_MARKER = "<!-- prayer-times -->"
OBLIGATORY = [0, 2, 3, 4, 5]  # the prayers of the countdown, as in the app: Sunrise is never "next"
DHUHR = 2
FAJR, SUNRISE, ASR, MAGHRIB, ISHA = 0, 1, 3, 4, 5
NEARBY_KM = 900
AT_KAABA_KM = 5
MAX_SAME_COUNTRY = 14
FOLD_FROM = 3  # as many days gone get a control that folds them away; fewer stay in place (timetable.js has the same)
MAX_NEARBY = 6
SUPPORT_EMAIL = "support@taqwa.world"

MIHRAB = ('<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M4.56 12.6V8.13c0-2.32 1.38-3.94 3.44-4.75 '
          '2.06.81 3.44 2.43 3.44 4.75v4.47" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" '
          'stroke-linejoin="round"/><circle cx="8" cy="6.3" r="0.95" fill="currentColor"/></svg>')
# The same glyph with the app icon's amber dot: the card's foot and the app section's tile.
MIHRAB_LIT = MIHRAB.replace('r="0.95" fill="currentColor"', 'r="0.95" fill="var(--ring)"')
CHEVRON = ('<svg class="chev" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.8" '
           'stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4.5 2.5 8 6l-3.5 3.5"/></svg>')
CHECK = ('<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" '
         'stroke-linejoin="round" aria-hidden="true"><path d="M5 12.5 10 17.5 19 7"/></svg>')
# The Taqwa mark (the arch and its amber dot, as on the home page) for the foot of a printed month.
PRINT_MARK = ('<svg class="pf-mark" viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M4.56 12.6V8.13c0-2.32 '
              '1.38-3.94 3.44-4.75 2.06.81 3.44 2.43 3.44 4.75v4.47" stroke="currentColor" stroke-width="1.4" '
              'stroke-linecap="round" stroke-linejoin="round"/><circle cx="8" cy="6.3" r="0.95" fill="#E3A21C"/></svg>')
SEARCH = ('<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="6.5" fill="none" stroke="currentColor" '
          'stroke-width="1.8"/><path d="M16 16l4.5 4.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>')
PRINTER = ('<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" '
           'stroke-linejoin="round" aria-hidden="true"><path d="M7 8V4h10v4"/><rect x="4" y="8" width="16" height="8" rx="2"/>'
           '<path d="M7 14h10v6H7z"/></svg>')
RING_R = 88
RING_C = 2 * math.pi * RING_R
RULER_W = 342
# The CSS counter style of a page's digits, for the numbers the stylesheet draws itself (the
# explainer's steps): one digit set per page (R107, review I1). Western digits need none.
COUNTER_STYLES = {"٠١٢٣٤٥٦٧٨٩": "arabic-indic", "۰۱۲۳۴۵۶۷۸۹": "persian", "০১২৩৪৫৬৭৮৯": "bengali"}


class DataError(Exception):
    pass


def app_version(path: str = APP_BUILD_FILE) -> tuple:
    """The version of the app in the tree the site is built from, as numbers: "1.10.0" is after "1.9.0"."""
    with open(path, encoding="utf-8") as f:
        found = re.findall(r'^\s*versionName = "(\d+)\.(\d+)\.(\d+)"\s*$', f.read(), re.M)
    if len(found) != 1:
        raise DataError(f"{path} has {len(found)} versionName lines like 1.9.0, not one: the Ramadan pages cannot tell what the app has")
    return tuple(int(n) for n in found[0])


def _zone(name: str) -> zoneinfo.ZoneInfo:
    """The zone from the tzdata package where it is installed (the Pages workflow installs the
    newest), else from the system's zone files."""
    try:
        ref = importlib.resources.files("tzdata").joinpath("zoneinfo", *name.split("/"))
        with ref.open("rb") as f:
            return zoneinfo.ZoneInfo.from_file(f, key=name)
    except (ModuleNotFoundError, FileNotFoundError):
        return zoneinfo.ZoneInfo(name)


def clock_text(hour: int, minute: int, digit_set: str) -> str:
    """The app's clock, as the generator's Formats.clock writes it: the hour unpadded, the minute
    padded, in the page's digits."""
    return digits(hour, digit_set) + ":" + digits(minute, digit_set).rjust(2, digit_set[0])


def offset_text(seconds: int, digit_set: str) -> str:
    """"UTC+2", "UTC+5:30", "UTC−4" or "UTC", as the generator's Formats.utcOffset writes it."""
    if seconds == 0:
        return "UTC"
    sign = "+" if seconds > 0 else "−"
    hours, minutes = divmod(abs(seconds) // 60, 60)
    tail = "" if minutes == 0 else ":" + digits(minutes, digit_set).rjust(2, digit_set[0])
    return f"UTC{sign}{digits(hours, digit_set)}{tail}"


def minutes_of(text: str, digit_set: str) -> int:
    hour, minute = text.translate({ord(d): str(i) for i, d in enumerate(digit_set)}).split(":")
    return int(hour) * 60 + int(minute)


def day_clocks(facts: dict, day: dict) -> list:
    """Every clock a page's day writes beside the instant it is read from, as (epoch, text) pairs:
    the six times, the other school's Asr, the end of eating, imsak where the country's calendar
    has one, and each cautious member's seven. The generator writes all of them with one clock
    (spec §9.1), so the site reads all of them again, never the six alone."""
    pairs = list(zip(facts["epochs"], day["times"]))
    pairs.append((facts["asrOther"], day["asrOther"]))
    pairs.append((facts["endOfEating"], day["endOfEating"]))
    if facts.get("imsak") is not None and day.get("imsak") is not None:
        pairs.append((facts["imsak"], day["imsak"]))
    for epochs, clocks in zip(facts.get("members") or [], day.get("members") or []):
        pairs.extend(zip(epochs, clocks))
    return pairs


def correct_clocks(city: dict) -> bool:
    """Rewrites a city's clocks, offsets and clock-change notes from the newest tzdata where the
    generator's differ, and says whether it had to. Every clock of a day is rewritten, not the six
    times alone (see day_clocks): the end of eating under Fajr, the other school's Asr, imsak and a
    cautious place's members' own times are the same instants read on the same clock.

    The instants are the app's engine's and do not depend on any time-zone data; only reading them
    on the local clock does, and the generator reads them with the JDK's copy of the database,
    which is only as new as the JDK. Morocco left UTC+1 for good on 20 September 2026 and Alberta
    stopped changing its clocks after 2026 (tzdata 2026c) before any JDK knew, so a page built on
    the JDK alone would print their times an hour out. Phones get new zone data within weeks; the
    page follows the newest there is. A difference that is not a different clock (the same minute
    written differently) would be a bug in one of the two formatters, and stops the build."""
    zone = _zone(city["timeZone"])
    utc = datetime.timezone.utc
    moments = {}

    def moment(epoch: int) -> datetime.datetime:
        if epoch not in moments:
            moments[epoch] = datetime.datetime.fromtimestamp(epoch, tz=utc).astimezone(zone)
        return moments[epoch]

    def ours(epoch: int, ds: str) -> str:
        m = moment(epoch)
        return clock_text(m.hour, m.minute, ds)

    days = city["days"]
    wrong = False
    for lang, page in city["pages"].items():
        ds = page["digits"]
        for facts, day in zip(days, page["days"]):
            for epoch, theirs in day_clocks(facts, day):
                if ours(epoch, ds) == theirs:
                    continue
                m = moment(epoch)
                if minutes_of(theirs, ds) == m.hour * 60 + m.minute:
                    raise DataError(f"{city['slug']} {lang}: the generator wrote {theirs!r} where the site writes "
                                    f"{ours(epoch, ds)!r} for the same minute; the two clock formats have drifted apart")
                wrong = True
    if not wrong:
        return False

    for day in days:
        day["offset"] = int(moment(day["epochs"][DHUHR]).utcoffset().total_seconds())
    first = days[0]["date"].split("-")
    midnight = datetime.datetime(int(first[0]), int(first[1]), int(first[2]), tzinfo=zone)
    before = [int(midnight.utcoffset().total_seconds())] + [d["offset"] for d in days[:-1]]
    dates = [d["date"] for d in days]
    for page in city["pages"].values():
        ds = page["digits"]
        for facts, day in zip(days, page["days"]):
            day["times"] = [ours(e, ds) for e in facts["epochs"]]
            day["asrOther"] = ours(facts["asrOther"], ds)
            day["endOfEating"] = ours(facts["endOfEating"], ds)
            if facts.get("imsak") is not None and day.get("imsak") is not None:
                day["imsak"] = ours(facts["imsak"], ds)
            if facts.get("members") and day.get("members"):
                day["members"] = [[ours(e, ds) for e in member] for member in facts["members"]]
        if "clockChanges" not in page:
            continue  # a Ramadan page says no offset
        page["offset"] = offset_text(days[dates.index(city["today"])]["offset"], ds)
        page["clockChanges"] = [
            {"index": i, "date": page["days"][i]["date"], "offset": offset_text(days[i]["offset"], ds)}
            for i in range(len(days)) if days[i]["offset"] != before[i]
        ]
    return True


def load(path: str) -> dict:
    if not os.path.exists(path):
        raise SystemExit(
            f"No prayer timetables at {os.path.relpath(path)}. They are written by the app's own engine:\n"
            "    ./gradlew -p tools/timetables generate\n"
            "(JDK 21; the Pages workflow does this on every build)."
        )
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def esc(text: str) -> str:
    return html.escape(str(text), quote=False)


def attr(text: str) -> str:
    return html.escape(str(text), quote=True)


# French writes "à" and a city's own article as one word: "au Caire", "aux Lilas", where every other name, "La Mecque" among them,
# stays after "à". The app's rule word for word (French.kt), on every sentence a value is put into: no other language has the "à".
BEFORE_AN_ARTICLE = re.compile("([àÀ]) (\u2068?)(Les?) ")


def placed(sentence: str) -> str:
    return BEFORE_AN_ARTICLE.sub(lambda m: ("Au" if m[1] == "À" else "au") + ("x" if m[3] == "Les" else "") + " " + m[2], sentence)


def fill(sentence: str, **values) -> str:
    """One of the site's sentences with the city's values put in, escaped for HTML."""
    out = esc(sentence)
    for key, value in values.items():
        out = out.replace("{" + key + "}", esc(value))
    if re.search(r"\{[a-z_]+\}", out):
        raise DataError(f"unfilled placeholder in: {sentence}")
    return placed(out)


def plain(sentence: str, **values) -> str:
    """The same, unescaped, for titles and descriptions that the page writer escapes itself."""
    for key, value in values.items():
        sentence = sentence.replace("{" + key + "}", str(value))
    return placed(sentence)


def lead(sentence: str, **values) -> str:
    """A site sentence whose opening words are set in bold: the part before its "|" is the lead,
    the rest follows it in the running weight. A sentence without the mark is filled as it is."""
    head, mark, rest = sentence.partition("|")
    if not mark:
        return fill(sentence, **values)
    return f"<b>{fill(head, **values)}</b>{fill(rest, **values)}"


# French writes "de" as "d’" before a word that begins with a vowel: "chaque jour d’octobre",
# "Près d’Anvers". A sentence in meta.json says "de {month}" or "de {city}" because the word that
# follows is known only once the page is built, so the choice is made on the filled sentence, with
# the typographic apostrophe the French pages use everywhere. An h is left as it is written, since
# the word decides (d’Helsinki, de Hambourg), and so are a y (de Yaoundé) and a digit (de 41 villes).
# A city's own article goes into the same word: "Près du Caire", "des Lilas". French's own text is
# already elided where it should be, so only the junctions with a value change.
ELISIONS = {"fr": ((re.compile(r"\b([Dd])e Le "), r"\1u "), (re.compile(r"\b([Dd])e Les "), r"\1es "),
                   (re.compile(r"\b([Dd])e (?=[aeiouàâäéèêëîïôöùûüœæAEIOUÀÂÄÉÈÊËÎÏÔÖÙÛÜŒÆ])"), r"\1’"))}
# The French site sentences that put a value which can begin with a letter after "de"; every other
# "de {…}" in French is followed by a number. test_timetables.py holds meta.json to this list, so
# a new one cannot go out unelided.
ELIDED = ("description_checked", "description_checked_copy", "description_checked_part", "description_cautious", "nearby")


def elide(lang: str, sentence: str) -> str:
    """A filled sentence with the page language's elisions made (French alone has any here)."""
    for pattern, replacement in ELISIONS.get(lang, ()):
        sentence = pattern.sub(replacement, sentence)
    return sentence


def list_comma(lang: str) -> str:
    """The comma between the members of a list, as the app joins them (MethodWords.listComma): the
    Arabic comma in the languages written in the Arabic script (UiLanguage.arabicScript)."""
    return "، " if lang in ("ar", "ur", "fa") else ", "


def full_stop(lang: str) -> str:
    """What ends a sentence, for the one place that puts two together where the first has no end of its own."""
    return {"ur": "۔", "bn": "।", "hi": "।"}.get(lang, ".")


def named_once(sentence: str, city: str, country: str) -> str:
    """A sentence that says "{city}, {country}", without the country where that is the city's own name (Singapore)."""
    return re.sub(r"\{city\}[,،] \{country\}", "{city}", sentence) if city == country else sentence


def ruler_svg(shares: dict, rtl: bool, words: dict, digit_set: str) -> str:
    """B's minute ruler (spec §3.3.1): the hatched "before" box holding the one true count of
    early starts, 0, and four bars for the checked days whose Fajr fell on the authority's own
    minute, one, two, or three or more minutes after it — drawn and labelled as shares of that
    event's checked count, so the only day total on the page is the tile's. On an RTL page the
    layout is mirrored: every x is measured from the right, and the text, which the SVG lays out
    in the page's direction, is never flipped.

    Every numeral is in the page's own digits (`digit_set`, the country's: Western on an Arabic
    page in the UAE, Tunisia or Algeria), the labels' too: "0 days", "1 min", "3 or more" are
    templates filled here. The authority's label hangs above the drawing (y 10) and the bars
    stand on a baseline at y 82, so the tallest bar's percentage (its top at y 34) clears the
    label in every script (review M1)."""
    order = ["0", "1", "2", "3+"]
    values = [float(shares.get(key, 0.0)) for key in order]
    top = max(values) or 1.0
    percents = [plain(words["percent"], n=digits(round(value * 100), digit_set)) for value in values]
    base = 82  # the bars' baseline; the label line above them ends at y 12

    def x(left: float, width: float = 0) -> str:
        at = RULER_W - left - width if rtl else left
        return f"{at:g}"

    def label(key: str, n: int) -> str:
        return esc(plain(words[key], n=digits(n, digit_set)))

    alt = plain(words["alt"], p0=percents[0], p1=percents[1], p2=percents[2], p3=percents[3])
    parts = [f'<svg viewBox="0 0 {RULER_W} {base + 28}" role="img" aria-label="{attr(alt)}">',
             '<defs><pattern id="ruler-hatch" width="6" height="6" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">'
             '<line x1="0" y1="0" x2="0" y2="6" stroke="var(--hair)" stroke-width="2"/></pattern></defs>',
             f'<rect x="{x(0, 66)}" y="{base - 54}" width="66" height="54" fill="url(#ruler-hatch)"/>',
             f'<text x="{x(33)}" y="{base - 24}" font-size="11" font-weight="800" fill="var(--t1)" text-anchor="middle">{label("none", 0)}</text>',
             f'<text x="{x(33)}" y="{base + 18}" font-size="11" fill="var(--t2)" text-anchor="middle">{esc(words["before"])}</text>']
    labels = [label("same", 0), label("one", 1), label("two", 2), label("three", 3)]
    for i, value in enumerate(values):
        left = 76 + 60 * i
        height = 48 * value / top
        parts.append(f'<rect x="{x(left, 40)}" y="{base - height:.1f}" width="40" height="{height:.1f}" rx="2" fill="var(--accent)"/>')
        parts.append(f'<text x="{x(left + 20)}" y="{base - height - 4.5:.1f}" font-size="10.5" font-weight="700" fill="var(--t1)" '
                     f'text-anchor="middle">{esc(percents[i])}</text>')
        parts.append(f'<text x="{x(left + 20)}" y="{base + 18}" font-size="11" fill="var(--t2)" text-anchor="middle">{labels[i]}</text>')
    parts.append(f'<line x1="{x(0)}" y1="{base}" x2="{x(RULER_W)}" y2="{base}" stroke="var(--t3)" stroke-width="1"/>')
    for tick in (126, 186, 246, 306):
        parts.append(f'<line x1="{x(tick)}" y1="{base}" x2="{x(tick)}" y2="{base + 5}" stroke="var(--t3)" stroke-width="1"/>')
    parts.append(f'<line x1="{x(66)}" y1="12" x2="{x(66)}" y2="{base + 5}" stroke="var(--accent)" stroke-width="2"/>')
    # Anchored at its start: on an RTL page the start is the right end, so the label still hangs
    # off the amber line towards the bars.
    parts.append(f'<text x="{x(71)}" y="10" font-size="10.5" font-weight="700" fill="var(--t1)" text-anchor="start">{esc(words["minute"])}</text>')
    parts.append("</svg>")
    return "".join(parts)


def sun_gives(facts: dict, k: int, p: int) -> bool:
    """Whether member `k` gives the shown Maghrib from the sun (ruling R155): its Maghrib before
    its own far-north or winter rule held it later ("maghribBySun", null where its Maghrib is set
    by rule or the real sun does not set at the place that day). On a guard day the minute shown
    can be such a member's sun time, which is no member's own Maghrib."""
    return p == MAGHRIB and facts["maghribBySun"][k] == facts["epochs"][p]


def deciders(facts: dict, p: int) -> list:
    """The members of a cautious place that decide prayer `p` on a day (spec §3.3): those whose own
    instant is the one shown — the latest to begin it, for sunrise the earliest — and, for Maghrib,
    those whose Maghrib from the sun is the one shown (sun_gives; the app's CautiousTable reads the
    same equalities). Where the day was repaired into order, or Maghrib was held to the real
    sunset, and no member's instant is the shown one, the latest (for sunrise the earliest) member
    stands, so a row never lacks a deciding chip."""
    shown = facts["epochs"][p]
    members = facts["members"]
    on = [k for k, member in enumerate(members) if member[p] == shown or sun_gives(facts, k, p)]
    if not on:
        pick = min(member[p] for member in members) if p == SUNRISE else max(member[p] for member in members)
        on = [k for k, member in enumerate(members) if member[p] == pick]
    return on


def at_kaaba(city: dict) -> bool:
    """Whether the city is Makkah itself, where the Qibla is the Kaaba in front of you."""
    return city["qibla"]["km"] < AT_KAABA_KM


def heading(title: str) -> str:
    """A CLDR month title as a heading: French and others write "septembre 2026" in lower case."""
    return title[:1].upper() + title[1:]


# The mark between two parts of a line, as the app's LineSeparator chooses it: beside Eastern Arabic
# digits the middle dot reads as a zero (Persian's U+06F0 and Arabic's U+0660 are small dots), so a
# bar, held to the part before it by a no-break space, under Persian always and under Arabic and Urdu
# where the page's digits are Arabic-Indic or Extended Arabic-Indic (the owner's ruling of 5 December
# 2026); the dot everywhere else, as before.
DOT = " " + chr(0xB7) + " "
BAR = chr(0xA0) + "| "


def line_sep(lang: str, digit_set: str) -> str:
    """The separator a line of [lang] drawn in [digit_set] takes."""
    if lang == "fa" or (lang in ("ar", "ur") and digit_set[:1] in (chr(0x660), chr(0x6F0))):
        return BAR
    return DOT


# What Android's own print service sends of a job's name, in bytes (BuiltInPrintService, MAX_ID_STRING_LENGTH).
PRINT_NAME_BYTES = 64


def print_title(title: str) -> str:
    """A page's title as a browser can hand it to a printer. Printed from a phone, the title is the job's name, and Android
    sends its first PRINT_NAME_BYTES bytes without asking where a letter ends. Arabic letters take two bytes and Bengali and
    Hindi ones three; where the cut falls inside one, the printer is sent broken text and refuses the whole job. A no-break
    space takes one byte more than a space and looks the same, so the last space before the cut becomes one, until the cut
    falls between two letters."""
    while True:
        sent = title.encode()[:PRINT_NAME_BYTES]
        whole = sent.decode(errors="ignore")
        space = whole.rfind(" ")
        if whole.encode() == sent or space < 0:
            return title
        title = title[:space] + chr(0xA0) + title[space + 1:]


def separated(text: str, sep: str) -> str:
    """[text] with each dot written as [sep]."""
    return text if sep == DOT else text.replace(DOT, sep)


def digits(number: int, digit_set: str) -> str:
    return "".join(digit_set[int(c)] for c in str(number))


def fold(text: str) -> str:
    """What the index filter compares, and what the checks page orders its timetables by
    (checks_body): lowercase, without accents and Arabic diacritics, and with Persian and Hindi
    read as the app's searches read them. Persian's and Urdu's ی and ک and an Arabic keyboard's ى
    are ي and ك, and ة is ه, as in CityText.fold; ۀ is ه too, as in the surah filter
    (QuranText.normaliseSurahName), by way of NFKD, which writes it ە and the hamza above: the
    hamza goes with the marks and ە, which none of the ten languages writes alone, is read as ه.
    The tatweel, the Quran's small marks (U+0610 to U+061A and U+06D6 to U+06ED), the zero-width
    non-joiner and Devanagari's nukta are left out (NFKD writes a precomposed nukta letter as the
    letter and the nukta). The page script folds what the reader types the same way."""
    text = unicodedata.normalize("NFKD", text.lower())
    text = re.sub("[\u0300-\u036f\u0610-\u061a\u0640\u064b-\u065f\u0670\u06d6-\u06ed\u093c\u200c]", "", text)
    return (text.replace("\u0629", "\u0647").replace("\u06d5", "\u0647").replace("\u0649", "\u064a")
            .replace("\u06cc", "\u064a").replace("\u06a9", "\u0643").replace("\u2019", "'"))


def km_between(a: dict, b: dict) -> float:
    rad = math.radians
    dlat, dlon = rad(b["latitude"] - a["latitude"]), rad(b["longitude"] - a["longitude"])
    h = math.sin(dlat / 2) ** 2 + math.cos(rad(a["latitude"])) * math.cos(rad(b["latitude"])) * math.sin(dlon / 2) ** 2
    return 6371.0 * 2 * math.asin(math.sqrt(h))


def ring(fraction: float) -> str:
    return (f'<svg class="ring" viewBox="0 0 200 200" aria-hidden="true">'
            f'<circle cx="100" cy="100" r="{RING_R}" fill="none" stroke="var(--track)" stroke-width="9"/>'
            f'<circle class="ring-arc" cx="100" cy="100" r="{RING_R}" fill="none" stroke="var(--ring)" stroke-width="9" '
            f'stroke-linecap="round" stroke-dasharray="{fraction * RING_C:.1f} {RING_C:.1f}" transform="rotate(-90 100 100)"/></svg>')


def dial(bearing: float) -> str:
    """The app's mini Qibla dial: north up, the needle on the bearing, the Kaaba at its tip."""
    return ('<svg class="dial" viewBox="0 0 48 48" aria-hidden="true">'
            '<circle cx="24" cy="24" r="21.5" fill="var(--surface)" stroke="var(--hair)"/>'
            '<circle cx="24" cy="24" r="17" fill="none" stroke="var(--t3)" stroke-width="1" stroke-dasharray="1 3.45"/>'
            '<text x="24" y="12.2" text-anchor="middle" font-size="6.5" font-weight="800" fill="var(--t2)" font-family="Manrope, sans-serif">N</text>'
            f'<g transform="rotate({bearing:.1f} 24 24)"><line x1="24" y1="24" x2="24" y2="11" stroke="var(--t1)" stroke-width="1.7" stroke-linecap="round"/>'
            '<rect x="21.3" y="6.2" width="5.4" height="5.4" rx="1" fill="var(--t1)"/><rect x="21.3" y="7.6" width="5.4" height="1.3" fill="var(--ring)"/></g>'
            '<circle cx="24" cy="24" r="2" fill="var(--ring)"/></svg>')


class Timetables:
    def __init__(self, langs: dict, doc: dict, app: tuple = None):
        """`app` is the app's version, the tree's own where none is given."""
        self.langs = langs
        self.doc = doc
        self.cities = doc["cities"]
        if "waiting" not in doc:
            raise DataError("the document has no list of waiting cities: it is older than the site; "
                            "regenerate it with ./gradlew -p tools/timetables generate")
        # The cities that keep their address while their current month's check is awaited (ruling R341).
        self.waiting = doc["waiting"]
        if "ramadan" not in doc:
            raise DataError("the document has no Ramadan pages: it is older than the site; "
                            "regenerate it with ./gradlew -p tools/timetables generate")
        self.app_has_ramadan = (app or app_version()) >= RAMADAN_APP
        self.written = datetime.datetime.fromisoformat(doc["generated"][:19] + "+00:00").timestamp()  # whole seconds, whatever Kotlin adds
        self.sheet = doc["ramadan"]["sheet"]
        self.ramadan = doc["ramadan"]["cities"]
        self.after_ramadan = doc["ramadan"]["after"]
        # The list of the Ramadan pages (spec §13.7) is of one Hijri year: the earliest any city has its days for, while the
        # world's pages turn from one to the next over some hours, each at its own city's midnight.
        self.list_year = min((c["year"] for c in self.ramadan or self.after_ramadan), default=None)
        self.listed = [c for c in self.ramadan if c["year"] == self.list_year]
        # The cities whose month of the list's year is over: those already at the next year's, with days or without, and those
        # that never had the days of the list's year and whose thirtieth is past ("over", which the generator reads at the city).
        others = self.after_ramadan + doc["ramadan"]["without"]
        if any("over" not in c for c in others):
            raise DataError("the document does not say whose Ramadan is over: it is older than the site; "
                            "regenerate it with ./gradlew -p tools/timetables generate")
        if any("asrSchool" not in page for c in self.ramadan for page in c["pages"].values()):
            raise DataError("the document does not say whose Asr its Ramadan pages show: it is older than the site; "
                            "regenerate it with ./gradlew -p tools/timetables generate")
        self.done = ({c["slug"] for c in self.ramadan + others if self.list_year and c["year"] > self.list_year}
                     | {c["slug"] for c in others if c["year"] == self.list_year and c["over"]})
        self.by_slug = {c["slug"]: c for c in self.cities}
        self.waiting_by_slug = {c["slug"]: c for c in self.waiting}
        self.ramadan_by_slug = {c["slug"]: c for c in self.ramadan}
        self.arabic = doc["prayersArabic"]
        self.page_count = 0
        for lang, cfg in langs.items():
            if "timetable" not in cfg:
                raise DataError(f"site/pages/{lang}/meta.json has no \"timetable\" sentences")
        for city in self.cities + self.waiting:
            for lang in city["languages"]:
                if lang not in langs:
                    raise DataError(f"{city['slug']} has a {lang} page but the site has no {lang}")
            # Every index lists every city, by these names where it has no page in the index's language.
            unnamed = [lang for lang in langs if lang not in (city.get("labels") or {})]
            if unnamed:
                raise DataError(f"{city['slug']} has no labels for {', '.join(unnamed)}: the document is older than the site; "
                                "regenerate it with ./gradlew -p tools/timetables generate")
        self.corrected = [c["slug"] for c in self.cities if correct_clocks(c)]
        self.corrected += [c["slug"] + "/ramadan" for c in self.ramadan if correct_clocks(c)]
        for slug in self.corrected:
            # A GitHub Actions notice, so the run summary says which pages the JDK was behind on.
            print(f"::notice::{slug}: clock times taken from the newest tzdata; the JDK's zone data is older")

    # ---------------------------------------------------------------- addresses

    def index_dir(self, lang: str) -> str:
        return self.langs[lang]["prefix"] + SECTION

    def city_dir(self, lang: str, slug: str) -> str:
        return self.index_dir(lang) + slug + "/"

    def cities_in(self, lang: str) -> list:
        return [c for c in self.cities if lang in c["pages"]]

    def cities_without(self, lang: str) -> list:
        """The published cities with no page in `lang`, which its index and checks page link to their English pages
        (the owner's decision of 25 November 2026: every index reaches every city)."""
        return [c for c in self.cities if lang not in c["pages"]]

    def name_in(self, city: dict, lang: str) -> tuple:
        """A city's name on `lang`'s pages, and whether that is its English name standing in: its page's in `lang`,
        else the generator's label for it in `lang` (the same rule), else its English name, which the markup then
        marks as English."""
        if lang in city["pages"]:
            return city["pages"][lang]["city"], False
        label = city["labels"][lang]["city"]
        return (label, False) if label else (city["pages"]["en"]["city"], True)

    def country_in(self, city: dict, lang: str) -> str:
        """The city's country in `lang`, as its page there prints it or, where it has none, as the generator's label."""
        return city["pages"][lang]["country"] if lang in city["pages"] else city["labels"][lang]["country"]

    def country_anchor(self, city: dict, lang: str) -> str:
        """The id of the city's country on `lang`'s index: the bare code in the regions, or, for a waiting city whose
        country has no city with times in this language, the code in the waiting cities' section."""
        code = city["country"].lower()
        if city["slug"] in self.by_slug or any(c["country"] == city["country"] for c in self.cities_in(lang)):
            return code
        return WAITING_PREFIX + code

    def english_page(self, from_dir: str, slug: str, under: str = "") -> str:
        """The address of a city's English page, or of the one `under` it, relative to the page in `from_dir`: up to the
        site root, where English lives, then down into the section ("../../prayer-times/london-uk/" from "fr/prayer-times/")."""
        return "../" * from_dir.count("/") + self.city_dir("en", slug) + under

    def english_link(self, city: dict, lang: str, from_dir: str, *, keys: bool = False, under: str = "") -> str:
        """A city with no page in `lang`, linked from the page in `from_dir` to its English page, by its name in
        `lang` where the generator has one, else by its English name marked as English (and, on a right-to-left page,
        laid out left to right, so the name never reorders). With `keys`, the names the index filter finds it by."""
        name, english = self.name_in(city, lang)
        mark = (' lang="en"' + (' dir="ltr"' if self.langs[lang]["dir"] == "rtl" else "")) if english else ""
        found = f' data-k="{attr(self.keys(city, lang))}"' if keys else ""
        return f'<a href="{self.english_page(from_dir, city["slug"], under)}" hreflang="en"{mark}{found}>{esc(name)}</a>'

    def picker_to_city(self, city: dict) -> dict:
        """Where each language's name leads from a city page: the twin, or that language's index."""
        return {lang: self.city_dir(lang, city["slug"]) if lang in city["pages"] else self.index_dir(lang)
                for lang in self.langs}

    # ---------------------------------------------------------------- building

    def build(self, template: str, write_page) -> None:
        if not self.cities:
            return  # every row of site/cities.tsv is held: no index either, the section is off
        for lang in self.langs:
            self.build_index(lang, template, write_page)
            self.build_checks(lang, template, write_page)
        for city in self.cities:
            twins = {lang: self.city_dir(lang, city["slug"]) for lang in city["languages"]}
            for lang in city["languages"]:
                self.build_city(city, lang, template, write_page, twins)
        for city in self.waiting:
            twins = {lang: self.city_dir(lang, city["slug"]) for lang in city["languages"]}
            for lang in city["languages"]:
                self.build_waiting(city, lang, template, write_page, twins)
        self.build_ramadan(template, write_page)
        if self.has_hub():
            for lang in self.langs:
                self.build_hub(lang, template, write_page)

    def build_index(self, lang: str, template: str, write_page) -> None:
        t = self.langs[lang]["timetable"]
        count = digits(len(self.cities), t["digits"])  # every index reaches every city (index_body)
        twins = {other: self.index_dir(other) for other in self.langs}
        meta = {
            "title": plain(t["index_title"], count=count),
            "og_title": plain(t["index_og_title"], count=count),
            "description": plain(t["index_description"], count=count),
        }
        write_page(self.langs, lang, template, out_dir=twins[lang], meta=meta, body=self.index_body(lang),
                   twins=twins, picker=twins, current="prayer_times")
        self.page_count += 1

    def checks_dir(self, lang: str) -> str:
        return self.index_dir(lang) + CHECKS_PAGE_SLUG + "/"

    def build_checks(self, lang: str, template: str, write_page) -> None:
        """The "How Taqwa checks" page (spec §5), one per language, with twins in every other."""
        t = self.langs[lang]["timetable"]
        twins = {other: self.checks_dir(other) for other in self.langs}
        meta = {"title": t["checks_title"], "og_title": t["checks_og_title"], "description": t["checks_description"]}
        write_page(self.langs, lang, template, out_dir=twins[lang], meta=meta, body=self.checks_body(lang),
                   twins=twins, picker=twins, current="prayer_times")
        self.page_count += 1

    def build_city(self, city: dict, lang: str, template: str, write_page, twins: dict) -> None:
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        month = page["months"][0]["title"]
        values = self.sentence_values(city, lang)
        # A timetable checked against a republisher's copy says whose (finding F26 of the audit of
        # 12 Nov 2026): "checked by Taqwa" alone would be read as checked against the authority.
        # Where only some of the place's tables were a copy, the rest the authority's own, "partly" (ruling R276).
        republisher = city.get("republisher")
        partly = city.get("partlyRepublisher")
        described = ("description_cautious" if city["entryClass"] == "C"
                     else "description_checked_copy" if republisher
                     else "description_checked_part" if partly else "description_checked")
        description = elide(lang, plain(t[described], **values, month=month, republisher=republisher or partly or ""))
        if not at_kaaba(city):
            description += plain(t["description_qibla"], **values)
        meta = {
            "title": separated(plain(t["title"], **values, month=month, brand=cfg["brand"]), line_sep(lang, page["digits"])),
            "og_title": separated(plain(t["og_title"], **values), line_sep(lang, page["digits"])),
            "description": separated(description, line_sep(lang, page["digits"])),
        }
        write_page(self.langs, lang, template, out_dir=twins[lang], meta=meta, body=self.city_body(city, lang),
                   twins=twins, picker=self.picker_to_city(city), current="prayer_times",
                   head=self.breadcrumbs(city, lang))
        self.page_count += 1

    def build_waiting(self, city: dict, lang: str, template: str, write_page, twins: dict) -> None:
        """The page of a city waiting for its month's check (ruling R341), at the address and in the languages it has
        when it shows times. Its title names no month, and its description leads with there being no times."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        mark = line_sep(lang, city["pages"][lang]["digits"])
        values = self.waiting_values(city, lang)
        og_title = plain(t["og_title"], **values)
        description = plain(t["waiting_description"], **values)
        if not at_kaaba(city):
            description += plain(t["description_qibla"], **values)
        meta = {
            "title": separated(og_title + DOT + cfg["brand"], mark),
            "og_title": separated(og_title, mark),
            "description": separated(description, mark),
        }
        write_page(self.langs, lang, template, out_dir=twins[lang], meta=meta, body=self.waiting_body(city, lang),
                   twins=twins, picker=self.picker_to_city(city), current="prayer_times",
                   head=self.breadcrumbs(city, lang))
        self.page_count += 1

    def waiting_values(self, city: dict, lang: str) -> dict:
        """What a site sentence may name on a waiting city's page: never a prayer, a clock or an offset."""
        page = city["pages"][lang]
        return dict(city=page["city"], country=page["country"], method=page["method"],
                    qibla=separated(page["qiblaDetail"], line_sep(lang, page["digits"])),
                    bearing=page["bearing"], distance=page["distance"])

    def sentence_values(self, city: dict, lang: str) -> dict:
        page = city["pages"][lang]
        names = page["prayers"]
        return dict(
            city=page["city"], country=page["country"], method=page["method"], madhab=page["madhab"],
            qibla=separated(page["qiblaDetail"], line_sep(lang, page["digits"])), bearing=page["bearing"], distance=page["distance"], offset=page["offset"],
            fajr=names[FAJR], sunrise=names[SUNRISE], dhuhr=names[DHUHR], asr=names[ASR],
            maghrib=names[MAGHRIB], isha=names[ISHA],
        )

    def breadcrumbs(self, city: dict, lang: str) -> str:
        """The same trail the page shows: the index, the country on it, the city."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        index = "https://taqwa.world/" + self.index_dir(lang)
        data = {
            "@context": "https://schema.org",
            "@type": "BreadcrumbList",
            "itemListElement": [
                {"@type": "ListItem", "position": 1, "name": t["nav"], "item": index},
                {"@type": "ListItem", "position": 2, "name": page["country"], "item": f'{index}#{self.country_anchor(city, lang)}'},
                {"@type": "ListItem", "position": 3, "name": page["city"]},
            ],
        }
        text = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
        return f'  <script type="application/ld+json">{text}</script>\n'

    def crumbs(self, city: dict, lang: str) -> str:
        """The trail over a city page's heading: the index, the country on it, the city."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        sep = "‹" if cfg["dir"] == "rtl" else "›"
        return (f'<nav class="crumbs" aria-label="{attr(t["crumbs"])}"><a href="../">{esc(t["nav"])}</a>'
                f'<span aria-hidden="true">{sep}</span><a href="../#{self.country_anchor(city, lang)}">{esc(page["country"])}</a>'
                f'<span aria-hidden="true">{sep}</span><span aria-current="page">{esc(page["city"])}</span></nav>')

    # ---------------------------------------------------------------- the page of a waiting city (ruling R341)

    def waiting_body(self, city: dict, lang: str) -> str:
        """The city page without its times: the heading, the card that says why there are none, the Qibla, which
        depends on no timetable, the app and the links. It holds no script and none of the day's own parts."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        values = self.waiting_values(city, lang)
        return f'''<main class="wrap city">
  <div class="city-hero">
    <div class="city-copy">
      {self.crumbs(city, lang)}
      <h1>{fill(t["h1"], **values)}</h1>
      <p class="city-meta"><span>{esc(page["country"])}</span></p>{self.ramadan_link(city, lang)}
    </div>
    {self.waiting_card(city, lang)}
    {self.qibla_line(city, lang, values)}
  </div>
  <div class="app-row">
    {self.app_section(city, lang, values, title="cta_button", body="waiting_app_body")}
    {self.after(city, lang, values, nearby=False)}
  </div>
</main>
'''

    def waiting_card(self, city: dict, lang: str) -> str:
        """What stands where the Today card does: that there are no times and why, what to do now, how the app works out
        the times of such a day (its own sentence or, for a city of several timetables, the page's, since the app's says
        as a fact what only a checked day proves), and in small print the timetable, a dated line kept by hand where there is
        one, and through when it was checked."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        words = page["strings"]
        mark = line_sep(lang, page["digits"])
        cautious = city["entryClass"] == "C"
        label = f'<a href="../{CHECKS_PAGE_SLUG}/">{esc(t["checks_kind_cautious" if cautious else "checks_kinds_published"])}</a>'
        app = f'{esc(t["waiting_app"]).replace("{label}", label)} {esc(words["appSays"] or t["waiting_app_cautious"])}'
        notes = [f'<p>{fill(t["waiting_not_out"], **line_values)}</p>'
                 for line_values in ({"date": n["looked"], "authority": n["authority"], "period": n["period"]} for n in page["notOut"])]
        if cautious:
            source = [f'{esc(t["members_intro"])} <b>{esc(list_comma(lang).join(page["members"]))}</b>', esc(t["not_affiliated_any"])]
        else:
            copied = [fill(t[key], republisher=city[whose]) for whose, key in
                      (("republisher", "reproduced_copy"), ("partlyRepublisher", "reproduced_part")) if city.get(whose)]
            source = [f'{esc(t["waiting_source"])} <b>{esc(page["method"])}</b>', *copied[:1], esc(words["notAffiliated"])]
        notes.append(f"<p>{mark.join(source)}</p>")
        if page["through"] and page["partly"]:
            notes.append(f'<p>{fill(t["waiting_partly"], date=page["through"])}</p>')
        elif page["through"]:
            notes.append(f'<dl class="waiting-through"><dt>{esc(t["checks_head_through"])}</dt><dd>{esc(page["through"])}</dd></dl>')
        return f'''<section class="waiting" aria-labelledby="waiting-h">
      <h2 id="waiting-h">{fill(t["waiting_heading"], month=page["month"])}</h2>
      <p>{esc(t["waiting_body"])}</p>
      <p class="waiting-until">{esc(t["waiting_until"])}</p>
      <div class="today-foot">{MIHRAB_LIT}<span class="foot-text">{app}</span><a class="pill quiet small" href="#app">{esc(t["cta_button"])}</a></div>
      <div class="waiting-notes">{"".join(notes)}</div>
    </section>'''

    # ---------------------------------------------------------------- the city page

    def city_body(self, city: dict, lang: str) -> str:
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        values = self.sentence_values(city, lang)
        dates = [d["date"] for d in city["days"]]
        today = dates.index(city["today"])
        mark = line_sep(lang, page["digits"])
        # The pitch shows on desktop beside the card; on phones the app section carries it (CSS).
        pitch = (f'<div class="pitch"><p><b>{esc(t["pitch_title"])}</b> <span>{esc(t["pitch_body"])}</span></p>'
                 f'{store_block(cfg, lang, beta_anchor=False, channel=campaigns.CITY)}</div>')
        hero = f'''<div class="city-hero">
    <div class="city-copy">
      {self.crumbs(city, lang)}
      <h1>{fill(t["h1"], **values)}</h1>
      <p class="city-meta"><span>{esc(page["country"])}</span>{mark}<span data-tt="full">{esc(page["today"]["full"])}</span>{mark}<span data-tt="hijri">{esc(page["today"]["hijri"])}</span></p>{self.ramadan_link(city, lang)}
    </div>
    {self.today_card(city, lang, today)}
    {self.qibla_line(city, lang, values)}
    {pitch}
  </div>'''

        data = self.live_data(city, lang, today)
        counter = COUNTER_STYLES.get(page["digits"])
        return f'''<main class="wrap city"{f' data-digits="{counter}"' if counter else ""}>
  {hero}
  {self.whence(city, lang, today)}
  {self.months_section(city, lang, today)}
  <div class="app-row">
    {self.app_section(city, lang, values)}
    {self.after(city, lang, values)}
  </div>
  {self.print_foot(city, lang)}
</main>
<script type="application/json" id="tt-data">{data}</script>
<script src="{{root}}assets/timetable.js?v={{script_version}}" defer></script>
'''

    def today_card(self, city: dict, lang: str, today: int) -> str:
        """The app's Prayer screen in a card: the ring, the six times with sunrise, the pill after a
        prayer the high-latitude rule set, the polar line, and the foot that says so. Without
        script it is a calendar leaf for the day the page was built and that day's times; the
        script turns the ring into the countdown and follows the reader's day."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        words = page["strings"]
        day = page["days"][today]
        facts = city["days"][today]
        arabic_script = cfg["dir"] == "rtl"
        items = []
        for p, name in enumerate(page["prayers"]):
            pair = "" if arabic_script else f'<em lang="ar">{esc(self.arabic[p])}</em>'
            tags = ""
            if p == DHUHR:
                tags = f'<span class="tag" data-tt="jumuah"{"" if facts["friday"] else " hidden"}>{esc(page["jumuah"])}</span> '
            tags += f'<span class="tag" data-rule="{p}"{"" if p in facts["setByRule"] else " hidden"}>{esc(words["setByRule"])}</span>'
            sun = ' class="sun"' if p == SUNRISE else ""
            # The spaces are for screen readers: layout ignores them between the row's flex items.
            items.append(f'<li data-p="{p}"{sun}><i></i><b>{esc(name)}</b> {pair} {tags} <span class="t">{esc(day["times"][p])}</span></li>')
        month_title = heading(page["months"][0]["title"])
        # A cautious place's card carries the app's tertiary line under the list, which opens the
        # explainer (a link to it; the script also opens the element).
        cautious_line = ""
        if city["entryClass"] == "C":
            sep = "‹" if arabic_script else "›"
            cautious_line = f'\n      <a class="cautious-line" href="#about">{esc(words["whoseTitle"])} {sep}</a>'
        return f'''<section class="today" aria-label="{attr(t["today"])}">
      <div class="today-head">
        <div class="ring-box">{ring(0)}</div>
        <div class="ring-text"><span class="ring-label" data-tt="label">{esc(page["today"]["weekday"])}</span><span class="ring-count" data-tt="count">{esc(day["day"])}</span><span class="ring-at" data-tt="at">{esc(month_title)}</span></div>
      </div>
      <ol class="tl">{"".join(items)}</ol>
      <p class="polar" data-tt="polar"{"" if facts["polar"] else " hidden"}>{esc(words["polarLine"])}</p>{cautious_line}
      <div class="today-foot">{MIHRAB_LIT}<span class="foot-text">{lead(t["card_foot"])}</span><a class="pill quiet small" href="#app">{esc(t["cta_button"])}</a></div>
      <p class="tt-stale" hidden>{esc(t["stale"])} <a href="#app">{esc(t["cta_button"])}</a></p>
    </section>'''

    def qibla_line(self, city: dict, lang: str, values: dict) -> str:
        """The dial and one line: the bearing and the distance, or in Makkah itself, where a bearing
        and "0 km to Makkah" mean nothing, that the Kaaba is there."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        mark = line_sep(lang, page["digits"])
        if at_kaaba(city):
            return f'<p class="qibla-line"><span><b>{esc(page["qibla"])}</b>{mark}{esc(t["qibla_here"])}</span></p>'
        return (f'<p class="qibla-line">{dial(city["qibla"]["bearing"])}<span><b>{esc(page["qibla"])} {fill(t["qibla_bearing"], **values)}</b>'
                f'{mark}{fill(t["qibla_distance"], **values)}</span></p>')

    def whence(self, city: dict, lang: str, today: int) -> str:
        """"Where these times come from" (spec §3.3, R97): a folded explainer whose summary — the
        authority line and the stamp's proof sentence — is always visible. Open, a checked place
        shows the three steps of the app's About screen with the proof tiles and the minute
        ruler; a cautious place its members, how they are combined (the Fajr ruler and which
        timetable decides each time today) and its two proof tiles (ruling R105); both end with
        the link to the checks page."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        words = page["strings"]
        rtl = cfg["dir"] == "rtl"
        comma = list_comma(lang)
        cautious = city["entryClass"] == "C"
        authority = page["method"]
        sep = "‹" if rtl else "›"
        checks_link = f'<a class="more" href="../{CHECKS_PAGE_SLUG}/">{esc(t["how_checks_link"])} {sep}</a>'
        line = self.source_line(city, lang)
        if cautious:
            steps = self.cautious_steps(city, lang, today, checks_link)
        else:
            ruler_words = {
                "percent": t["ruler_percent"], "alt": plain(t["ruler_alt"], authority=authority),
                "none": t["ruler_none"], "before": t["ruler_before"], "same": t["ruler_same"],
                "one": t["ruler_one"], "two": t["ruler_two"], "three": t["ruler_three"],
                "minute": plain(t["ruler_minute"], authority=authority),
            }
            tiles = (f'<div class="tiles">'
                     f'<div class="tile"><b>{esc(words["statDaysValue"])}</b><span>{esc(words["statDays"])}</span></div>'
                     f'<div class="tile zero"><b>{digits(0, page["digits"])}</b><span>{esc(words["statNever"])}</span></div>'
                     f'<div class="tile"><b>{esc(words["statMinutes"])}</b><span>{esc(words["statAtMost"])}</span></div></div>')
            ruler = (f'<figure class="ruler"><figcaption>{fill(t["ruler_caption"], authority=authority, fajr=page["prayers"][FAJR])}</figcaption>'
                     f'{ruler_svg(city["proof"]["fajrShares"], rtl, ruler_words, page["digits"])}</figure>')
            steps = [
                f'<li><h2>{esc(words["whoPublishes"])}</h2><p>{esc(words["whoPublishesBody"])} {esc(words["notAffiliated"])}</p></li>',
                f'<li><h2>{esc(words["howReproduces"])}</h2><p>{esc(t["no_copy"])}</p><p>{esc(words["methodIntro"])}</p></li>',
                f'<li><h2>{esc(words["howChecked"])}</h2><p>{self.replays(city, lang)}</p>{tiles}{ruler}{checks_link}</li>',
            ]
        return f'''<details class="whence" id="about">
    <summary>
      <span class="whence-line">{line}</span>
      <span class="whence-proof">{esc(words["checkedThrough"])}</span>
      <span class="whence-label">{esc(t["whence"])} {CHEVRON}</span>
    </summary>
    <div class="whence-body"><ol class="steps">{"".join(steps)}</ol></div>
  </details>'''

    def replays(self, city: dict, lang: str) -> str:
        """What the checked days were replayed against: the authority's published timetable, or,
        where the tables were read from a republisher, that copy of it by name (finding F26)."""
        t = self.langs[lang]["timetable"]
        authority = city["pages"][lang]["method"]
        republisher = city.get("republisher")
        if republisher:
            return fill(t["replays_copy"], authority=authority, republisher=republisher)
        # Some of the place's tables a republisher's copy, the rest the authority's own (ruling R276).
        if city.get("partlyRepublisher"):
            return fill(t["replays_part"], authority=authority, republisher=city["partlyRepublisher"])
        return fill(t["replays"], authority=authority)

    def source_line(self, city: dict, lang: str) -> str:
        """Whose times these are (spec §3.3): the authority line of the explainer's summary, which
        the foot of a printed month and a Ramadan page repeat — the timetable, how Taqwa uses it, and
        that Taqwa is not affiliated with it (with any of them, for a cautious place)."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        words = page["strings"]
        mark = line_sep(lang, page["digits"])
        if city["entryClass"] == "C":
            comma = list_comma(lang)
            return (f'<b>{esc(words["whoseTitle"])}</b>{mark}{esc(comma.join(page["members"]))}{esc(comma)}{esc(t["combined"])}'
                    f'{mark}{esc(t["not_affiliated_any"])}')
        return f'<b>{esc(words["whoseTitle"])}</b>{mark}{esc(self.reproduced(city, lang))}{mark}{esc(words["notAffiliated"])}'

    def reproduced(self, city: dict, lang: str) -> str:
        """How Taqwa has the timetable: rebuilt and checked, and against whose copy where it was not the authority's own."""
        t = self.langs[lang]["timetable"]
        republisher = city.get("republisher")
        partly = city.get("partlyRepublisher")
        key = "reproduced_copy" if republisher else "reproduced_part" if partly else "reproduced"
        return plain(t[key], republisher=republisher or partly or "")

    def print_foot(self, city: dict, lang: str) -> str:
        """The foot of every printed sheet, hidden on screen: the Taqwa mark and name, the page's
        address (where next month's times appear once they are checked), and whose times these
        are, so a sheet pinned up in a mosque still says where it came from. The print stylesheet
        fixes it to the bottom of each sheet."""
        cfg = self.langs[lang]
        address = f"taqwa.world/{cfg['prefix']}{SECTION}{city['slug']}/"
        return (f'<div class="print-foot"><p class="pf-brand">{PRINT_MARK}<b>{esc(cfg["brand"])}</b>'
                f'<span class="pf-url"><bdi dir="ltr">{esc(address)}</bdi></span></p>'
                f'<p class="pf-line">{self.source_line(city, lang)}</p></div>')

    def cautious_steps(self, city: dict, lang: str, today: int, checks_link: str) -> list:
        """A cautious place's three steps (spec §3.3): the members the app names, with the most
        followed tagged; how Taqwa combines them — the far-north guard's sentence on a day it set a
        member's later Maghrib aside (ruling R155, as the app's About says it), the Fajr ruler (the
        built day's sentence; the script draws it for the reader's today), which timetable decides
        each time today, when to stop eating, and Match my mosque; and the proof — the two tiles of
        ruling R105 — with the link to the checks page."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        words = page["strings"]
        rtl = cfg["dir"] == "rtl"
        sep = "‹" if rtl else "›"
        names = page["members"]
        facts = city["days"][today]
        day = page["days"][today]
        most_followed = f' <span class="tag">{esc(t["most_followed"])}</span>'
        members = "".join(f'<li><b>{esc(name)}</b>{most_followed if k == 0 else ""}</li>' for k, name in enumerate(names))
        rows = []
        for p, prayer in enumerate(page["prayers"]):
            on = deciders(facts, p)
            chips = "".join(
                f'<b class="chip on">{esc(name)}</b>' if k in on else f'<span class="chip">{esc(name)} {esc(day["members"][k][p])}</span>'
                for k, name in enumerate(names)
            )
            rows.append(f'<li data-p="{p}"><span class="pn">{esc(prayer)}</span><span class="shown">{esc(day["times"][p])}</span>'
                        f'<span class="who">{chips}</span></li>')
        ruler = (f'<figure class="ruler fajr"><figcaption>{fill(t["fajr_ruler_caption"], fajr=page["prayers"][FAJR])}</figcaption>'
                 f'<p class="ruler-text">{self.fajr_ruler_text(city, lang, today)}</p></figure>')
        tiles = (f'<div class="tiles two">'
                 f'<div class="tile"><b>{esc(words["statDaysValue"])}</b><span>{esc(words["statDays"])}</span></div>'
                 f'<div class="tile zero"><b>{digits(0, page["digits"])}</b><span>{esc(words["statNeverAny"])}</span></div></div>')
        return [
            f'<li><h2>{esc(words["whoPublishes"])}</h2><p>{esc(words["cautiousBody"])}</p><p class="members-intro">{esc(t["members_intro"])}</p>'
            f'<ul class="members">{members}</ul><p>{esc(t["not_affiliated_any"])}</p></li>',
            f'<li><h2>{esc(t["combine_heading"])}</h2><p>{esc(t["combine_body"])}</p>'
            f'<p class="guard" data-tt="guard"{"" if facts["guard"] else " hidden"}>{esc(words["maghribGuard"])}</p>{ruler}'
            f'<h3>{esc(words["whichDecides"])}</h3><ul class="decides">{"".join(rows)}</ul>'
            f'<p class="legend"><i class="swatch" aria-hidden="true"></i>{esc(t["decides_legend"])}</p>'
            f'<p class="stop" data-tt="stop">{fill(words["stopEating"], time=day["endOfEating"])}</p>'
            f'<p class="match">{esc(t["match_prompt"])}</p><a class="more" href="#app">{esc(words["matchMosque"])} {sep}</a></li>',
            f'<li><h2>{esc(words["howChecked"])}</h2><p>{esc(t["replays_cautious"])}</p>{tiles}{checks_link}</li>',
        ]

    def fajr_ruler_text(self, city: dict, lang: str, i: int) -> str:
        """The Fajr ruler as a sentence for day `i` (spec §3.3.1, the no-script form): when to
        stop eating, when each timetable begins Fajr — those sharing a minute named together, the
        earliest first — and the Fajr shown, once all have begun it. The script builds the same
        sentence for the reader's today as the drawn ruler's description."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        facts = city["days"][i]
        day = page["days"][i]
        names = page["members"]
        fajr = page["prayers"][FAJR]
        comma = list_comma(lang)
        groups = {}
        for k, member in enumerate(facts["members"]):
            groups.setdefault(member[FAJR], []).append(k)
        parts = []
        for n, epoch in enumerate(sorted(groups)):
            ks = groups[epoch]
            parts.append(plain(t["begins_first" if n == 0 else "begins_at"], names=comma.join(names[k] for k in ks),
                               fajr=fajr, time=day["members"][ks[0]][FAJR]))
        mark = line_sep(lang, city["pages"][lang]["digits"])
        return separated(fill(t["fajr_ruler_text"], eat=day["endOfEating"], list=mark.join(parts), fajr=fajr,
                              shown=day["times"][FAJR]), mark)

    def app_section(self, city: dict, lang: str, values: dict, title: str = "app_title", body: str = "app_body") -> str:
        """The app, once (spec §3.5, R98): the pitch, four checked points, the stores block the home
        hero uses — the official badges once a store is live, the coming-soon line until then —
        and the platforms line. A waiting city's page has its own `title` and `body`: the app's speak of
        the times above them."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        # A cautious page's first two points are the app's Timetable screen's: follow one of the
        # timetables here alone, and see where they differ (spec §3.5).
        keys = ("app_point_match", "app_point_differ") if city["entryClass"] == "C" else ("app_point_adhan", "app_point_widgets")
        points = "".join(f'<li>{CHECK}<span>{lead(t[key])}</span></li>' for key in keys + ("app_point_qibla", "app_point_free"))
        return f'''<section class="app" id="app" aria-labelledby="app-h">
      <div class="icon-tile">{MIHRAB_LIT}</div>
      <h2 id="app-h">{esc(t[title])}</h2>
      <p>{fill(t[body], **values)}</p>
      <ul class="points">{points}</ul>
      {store_block(cfg, lang, beta_anchor=False, channel=campaigns.CITY)}
      <p class="platforms">{esc(t["app_platforms"])}</p>
    </section>'''

    def months_section(self, city: dict, lang: str, today: int) -> str:
        """The months (spec §3.4): the detailed-view switch, then each month the page shows — this
        month, and the next where every day of it is checked (ruling R116) — with its table, its
        print button and its notes, then the engine line. The switch and the print buttons are
        the script's and stay hidden without it; the view itself is one class, `dv`, on <main>,
        which shows the second lines the tables already carry. Nothing is stored."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        months = []
        first = 0
        for m, facts in enumerate(city["months"]):
            months.append(self.month_section(city, lang, m, first, facts["days"], today))
            first += facts["days"]
        switch = (f'<div class="dv-switch" hidden><div class="dv-text"><b id="dv-label">{esc(t["detailed_title"])}</b>'
                  f'<span id="dv-desc">{esc(t["detailed_body"])}</span></div>'
                  f'<button type="button" class="dv-toggle" role="switch" aria-checked="false" aria-labelledby="dv-label" '
                  f'aria-describedby="dv-desc"><span class="track"><span class="knob"></span></span></button></div>')
        engine = fill(t["note_engine"], jumuah=page["jumuah"], date=page["today"]["date"])
        return f'''<section class="months">
    {switch}{"".join(months)}
    <p class="note note-engine">{engine}</p>
  </section>'''

    def month_section(self, city: dict, lang: str, m: int, first: int, count: int, today: int) -> str:
        """One month as C's table: a row per day with the six times, each time cell carrying,
        for the detailed view, the end of eating under Fajr, the other school's Asr under Asr,
        and a mark after a time set by rule. Past days are folded by the script; Friday's Dhuhr
        wears the Jumuʿah pill; today's row is lit for the day the page was built."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        month = page["months"][m]
        facts = city["months"][m]
        anchor = f'm-{facts["year"]}-{facts["month"]:02d}'
        values = self.sentence_values(city, lang)
        # The detailed view's words sit in the heads ("Fajr / eat by", "Asr / Standard", as C's
        # phone table has them), so the cells' second lines are bare times and the seven columns
        # still fit a 390 px phone; print puts the word back beside the time from data-w.
        sub = {FAJR: esc(t["eat_by"]), ASR: esc(page["otherSchool"])}
        heads = [f'<th scope="col" class="d">{esc(t["date"])}</th>', f'<th scope="col" class="h">{esc(t["hijri"])}</th>']
        for p, name in enumerate(page["prayers"]):
            word = f'<small class="dv">{sub[p]}</small>' if p in sub else ""
            heads.append(f'<th scope="col">{esc(name)}{word}</th>')
        rule = esc(page["strings"]["setByRule"])
        rows = []
        any_ramadan = False
        for i in range(first, first + count):
            facts_d = city["days"][i]
            day = page["days"][i]
            classes = []
            if i < today:
                classes.append("past")
            if i == today:
                classes.append("is-today")
            if facts_d["friday"]:
                classes.append("fri")
            any_ramadan = any_ramadan or facts_d["ramadanIsha"]
            cells = [f'<th scope="row" class="d"><b>{esc(day["day"])}</b> <span>{esc(day["weekday"])}</span></th>',
                     f'<td class="h">{esc(day["hijri"])}</td>']
            for p, time in enumerate(day["times"]):
                jumuah = p == DHUHR and facts_d["friday"]
                parts = [f'<span class="v">{esc(time)}</span>']
                if jumuah:
                    parts.append(f'<span class="tag">{esc(page["jumuah"])}</span>')
                if p == FAJR:
                    parts.append(f'<small class="dv" data-w="{attr(t["eat_by"])}">{esc(day["endOfEating"])}</small>')
                elif p == ASR:
                    parts.append(f'<small class="dv" data-w="{attr(page["otherSchool"])}">{esc(day["asrOther"])}</small>')
                if p in facts_d["setByRule"]:
                    parts.append(f'<span class="tag dv">{rule}</span>')
                # No whitespace between the parts: a hidden line would still leave its space.
                cells.append(f'<td class="{"t jm" if jumuah else "t"}">{"".join(parts)}</td>')
            cls = f' class="{" ".join(classes)}"' if classes else ""
            current = ' aria-current="date"' if i == today else ""
            rows.append(f'<tr data-i="{i}"{cls}{current}>{"".join(cells)}</tr>')

        notes = []
        for change in page["clockChanges"]:
            if first <= change["index"] < first + count:
                notes.append(f'<p class="note">{fill(t["clock_change"], date=change["date"], offset=change["offset"])}</p>')
        # The legend of the detailed view, under each table; the "none is set by rule" sentence
        # once, under the first, since it speaks for every month shown: "this month or next", or
        # "this month" where the page shows this month alone (ruling R116).
        detailed = fill(t["note_detailed"], **values, school=page["otherSchool"])
        if m == 0 and not any(d["setByRule"] for d in city["days"]):
            detailed += " " + fill(t["note_no_rule" if len(city["months"]) > 1 else "note_no_rule_month"])
        notes.append(f'<p class="note dv">{detailed}</p>')
        if any_ramadan:
            notes.append(f'<p class="note">{fill(t["ramadan_isha"], **values)}</p>')
        print_button = (f'<button type="button" class="pill quiet small print" data-month="{anchor}" hidden>'
                        f'{PRINTER} {esc(t["print_month"])}</button>')
        caption = fill(t["h1"], **values) + line_sep(lang, page["digits"]) + esc(month["title"])
        return f'''
  <section class="month" id="{anchor}" aria-labelledby="{anchor}-h">
    <div class="month-head"><div><h2 id="{anchor}-h">{esc(heading(month["title"]))}</h2><p>{esc(month["hijri"])}</p></div>{print_button}</div>
    <div class="tt-wrap"><table class="tt" data-month="{m}">
      <caption class="sr">{caption}</caption>
      <thead><tr>{"".join(heads)}</tr></thead>
      <tbody>{"".join(rows)}</tbody>
    </table></div>
    {"".join(notes)}
  </section>'''

    def after(self, city: dict, lang: str, values: dict, nearby: bool = True) -> str:
        """The links under a city page: the country's other cities with times, those near it across a border (not on a
        waiting city's page: another country's times are not its own), the index and the checks page, and support."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        same = [c for c in self.cities_in(lang) if c["country"] == city["country"] and c["slug"] != city["slug"]]
        near = sorted(
            (c for c in self.cities_in(lang) if c["country"] != city["country"]),
            key=lambda c: km_between(city, c),
        )
        near = [c for c in near if km_between(city, c) <= NEARBY_KM][:MAX_NEARBY]

        def chips(cities):
            return "".join(f'<a href="../{c["slug"]}/">{esc(c["pages"][lang]["city"])}</a>' for c in cities)

        groups = []
        if same:
            groups.append(f'<div><h2>{fill(t["other_cities"], **values)}</h2><div class="chips">{chips(same[:MAX_SAME_COUNTRY])}</div></div>')
        if near and nearby:
            groups.append(f'<div><h2>{elide(lang, fill(t["nearby"], **values))}</h2><div class="chips">{chips(near)}</div></div>')
        groups.append(f'<div><h2>{esc(t["more_times"])}</h2><div class="chips"><a class="all" href="../">{esc(t["all_cities"])}</a>'
                      f'<a href="../{CHECKS_PAGE_SLUG}/">{esc(t["checks_nav"])}</a></div></div>')
        groups.append(f'<div><h2>{esc(t["questions"])}</h2><div class="chips"><a href="{{support}}">{esc(cfg["nav_support"])}</a>'
                      f'<a href="mailto:{SUPPORT_EMAIL}">{SUPPORT_EMAIL}</a></div></div>')
        return f'''<section class="after">{"".join(groups)}</section>'''

    def live_data(self, city: dict, lang: str, today: int) -> str:
        """What assets/timetable.js needs and cannot read from the markup: the zone, the instants,
        and the day's long forms for when the reader's day is not the one the page was built on."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        words = page["strings"]
        cautious = city["entryClass"] == "C"
        days = []
        for facts, day in zip(city["days"], page["days"]):
            # t: the six clocks; o: the other school's Asr; x: the end of eating; e: the six
            # epochs; s: sunset's epoch (Asr is over at sunset); r: the prayers set by rule;
            # p: a polar day (the Today card's line).
            days.append({"d": facts["date"], "e": facts["epochs"], "s": facts["sunset"], "f": 1 if facts["friday"] else 0,
                         "r": facts["setByRule"], "p": 1 if facts["polar"] else 0,
                         "full": day["full"], "hijri": day["hijriLong"], "t": day["times"],
                         "o": day["asrOther"], "x": day["endOfEating"]})
            if cautious:
                # m: each member's seven clocks; me: the same as epochs; xe: the end of eating's
                # epoch (the Fajr ruler's start); ms: each member's Maghrib from the sun (sun_gives);
                # g: the far-north guard set a member's later Maghrib aside (ruling R155); ss: the real
                # sun sets at the place that day, which of the app's two guard sentences is said (its own
                # key: "s" stays the sunset's epoch, which ends Asr).
                days[-1].update({"m": day["members"], "me": facts["members"], "xe": facts["endOfEating"],
                                 "ms": facts["maghribBySun"], "g": 1 if facts["guard"] else 0,
                                 "ss": 1 if facts["sunSets"] else 0})
        last = page["days"][-1]
        data = {
            "tz": city["timeZone"],
            # The countdown's digits, which are the page's except where the app falls back to
            # Western ones for the ring (Egyptian and Saudi Arabic, Bengali: CountdownDigits).
            "digits": page["countdownDigits"],
            "rtl": cfg["dir"] == "rtl",
            "next": page["nextIn"],
            "today": today,
            # The days of the first month: the fold reaches no further (every day, where the page
            # shows this month alone).
            "first": city["months"][0]["days"],
            # The calendar leaf of the page's last day (weekday, day, month), which the card shows
            # on that day's last evening instead of a countdown to a prayer the page does not
            # carry (tomorrow's Fajr is on no day it holds).
            "end": {"w": last["weekdayLong"], "n": last["day"], "m": heading(page["months"][-1]["title"])},
            # The fold row's words; its accessible name is "Earlier this month, 1–27" with the
            # language's list comma (a cautious page's lists of members use the same comma).
            "earlier": t["earlier"],
            "comma": list_comma(lang),
            # The mark between a line's parts (line_sep), for the lines the script rewrites.
            "sep": line_sep(lang, page["digits"]),
            "days": days,
        }
        if cautious:
            # The cautious explainer's words for the reader's today: the members' names (mn), the
            # far-north guard's sentence for the built day (guardText) and its templates for
            # another guard day, where the sun sets (guardT) and where it does not (guardNoSunT),
            # the stop-eating line, and the Fajr ruler's words.
            data.update({
                "mn": page["members"],
                "guardT": words["maghribGuardTemplate"],
                "guardNoSunT": words["maghribNoSunsetTemplate"],
                "guardText": words["maghribGuard"],
                "stop": words["stopEating"],
                "ruler": {
                    "fajr": page["prayers"][FAJR], "stop": t["fajr_ruler_stop"], "notAll": t["fajr_ruler_not_all"],
                    "shown": plain(t["fajr_ruler_shown"], fajr=page["prayers"][FAJR]), "text": t["fajr_ruler_text"],
                    "beginsFirst": t["begins_first"], "beginsAt": t["begins_at"],
                },
            })
        return json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")

    # ---------------------------------------------------------------- the Ramadan page (spec §13)

    def ramadan_dir(self, lang: str, slug: str) -> str:
        return self.city_dir(lang, slug) + RAMADAN

    def sheet_css(self) -> str:
        """The picked sheet's numbers and colours as custom properties, from the document, which has them from the app's
        CrescentSheet: assets/ramadan.css names them and holds none of its own (ramadan_css)."""
        if not self.sheet:
            return ""

        def rule(selector: str, values: dict) -> str:
            return selector + " { " + " ".join(f"--{k}: {v:g};" if isinstance(v, (int, float)) else f"--{k}: {v};" for k, v in values.items()) + " }\n"
        colours = {f"{name}-colour": value for name, value in self.sheet["colours"].items()}
        return rule(":root", {**self.sheet["numbers"], **colours}) + "".join(
            rule(f":root:lang({lang})", dict(zip(("title-line", "place-line", "range-line"), lines)))
            for lang, lines in self.sheet["lines"].items())

    def ramadan_css(self) -> str:
        """assets/ramadan.css as it is served: the sheet's numbers, then the file."""
        with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets", "ramadan.css"), encoding="utf-8") as f:
            return self.sheet_css() + f.read()

    def build_ramadan(self, template: str, write_page) -> None:
        version = hashlib.sha256(self.ramadan_css().encode()).hexdigest()[:10]  # as build.asset_versions does for the others
        for city, make in [(c, self.ramadan_body) for c in self.ramadan] + [(c, self.after_ramadan_body) for c in self.after_ramadan]:
            twins = {lang: self.ramadan_dir(lang, city["slug"]) for lang in city["languages"]}
            # The one day a Ramadan page is known to have changed: a note renumbered it (the sitemap's date, spec §13.7).
            noted = (city.get("announced") or {}).get("noted")
            for lang in city["languages"]:
                write_page(self.langs, lang, template, out_dir=twins[lang], meta=self.ramadan_meta(city, lang),
                           body=make(city, lang), twins=twins,
                           picker={other: twins.get(other, self.hub_dir(other)) for other in self.langs}, current="prayer_times",
                           head=f'  <link rel="stylesheet" href="{{root}}assets/ramadan.css?v={version}">\n' + self.ramadan_trail(city, lang),
                           lastmod=noted)
                self.page_count += 1

    def ramadan_meta(self, city: dict, lang: str) -> dict:
        """The page's title in the words people search with, the common era's year among them, and a description with the
        Hijri one, the days, what the page has and whose times they are. A page that has no times yet promises none."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        mark = line_sep(lang, page["digits"])
        if "days" not in city:
            title = self.ramadan_name(page) + mark + page["city"]
            country = "" if page["country"] == page["city"] else list_comma(lang) + page["country"]
            return {"title": title + mark + cfg["brand"], "og_title": title,
                    "description": f'{title}{country}{full_stop(lang)} {t["ramadan_waiting"]}'}
        title = plain(t["ramadan_title"], city=page["city"], gregorian=self.gregorian(city, page["digits"]))
        sentence = t["ramadan_description_imsak" if city["printedImsak"] else "ramadan_description"]
        description = plain(named_once(sentence, page["city"], page["country"]), year=page["year"], city=page["city"], country=page["country"],
                            range=page["range"])
        how = t["combined"] if city["entryClass"] == "C" else self.reproduced(city, lang)
        return {"title": title + mark + cfg["brand"], "og_title": title, "card": f"ramadan-{lang}",
                "description": f'{description} {page["strings"]["whoseTitle"]}{list_comma(lang)}{how}'}

    @staticmethod
    def gregorian(city: dict, digit_set: str) -> str:
        """The common era's year of a city's month, or both where the month runs into the next."""
        years = dict.fromkeys(int(city["days"][i]["date"][:4]) for i in (0, -1))
        return "–".join(digits(year, digit_set) for year in years)

    def ramadan_link(self, city: dict, lang: str) -> str:
        """The way from a city's page, or from the page of one that waits for its own month, to its Ramadan page, while
        that has its days: from RAMADAN_LINK_DAYS before the first of them to the thirtieth. The line looks like the
        index's (index-checks) and has a class of its own, which the print styles hide: paper cannot follow it."""
        if not self.links_to_ramadan(city["slug"]):
            return ""
        cfg = self.langs[lang]
        sep = "‹" if cfg["dir"] == "rtl" else "›"
        words = fill(cfg["timetable"]["ramadan_link"], year=self.ramadan_by_slug[city["slug"]]["pages"][lang]["year"])
        return f'\n      <p class="index-checks city-ramadan"><a href="{RAMADAN}">{words} {sep}</a></p>'

    def links_to_ramadan(self, slug: str) -> bool:
        city = self.ramadan_by_slug.get(slug)
        if city is None:
            return False
        gone = (datetime.date.fromisoformat(city["today"]) - datetime.date.fromisoformat(city["first"])).days
        return -RAMADAN_LINK_DAYS <= gone < RAMADAN_DAYS

    # ---------------------------------------------------------------- the list of the Ramadan pages (spec §13.7)

    def hub_dir(self, lang: str) -> str:
        return self.langs[lang]["prefix"] + RAMADAN

    def has_hub(self) -> bool:
        """Once a Ramadan page has stood the list stands for good, as the pages do."""
        return bool(self.ramadan or self.after_ramadan)

    def hub_year(self, lang: str) -> str:
        """The Hijri year the list is about, in the language's digits."""
        return digits(self.list_year, self.langs[lang]["timetable"]["digits"])

    def hub_title(self, lang: str, digit_set: str = "") -> str:
        """The list's name, on its own page in the language's digits and on a city's in that page's `digit_set`."""
        t = self.langs[lang]["timetable"]
        return plain(t["ramadan_hub_h1"], year=digits(self.list_year, digit_set or t["digits"]))

    def hub_lede(self, lang: str) -> str:
        """What the list has, or, while no city's next Ramadan is checked, that its times come once it is."""
        t = self.langs[lang]["timetable"]
        if not self.listed:
            return t["ramadan_waiting"]
        return plain(t["ramadan_hub_lede"], count=digits(len(self.listed), t["digits"]), year=self.hub_year(lang))

    def hub_line(self, lang: str) -> str:
        """The index's one line to the list, while a page on it has its days."""
        if not self.listed:
            return ""
        return f"\n  {self.list_line(lang, '../' + RAMADAN)}"

    def list_line(self, lang: str, there: str) -> str:
        cfg = self.langs[lang]
        t = cfg["timetable"]
        sep = "‹" if cfg["dir"] == "rtl" else "›"
        return (f'<p class="index-checks">{fill(t["ramadan_index_line"], count=digits(len(self.listed), t["digits"]))} '
                f'<a href="{there}">{fill(t["ramadan_link"], year=self.hub_year(lang))} {sep}</a></p>')

    def home_leads_to_ramadan(self) -> bool:
        """Whether the home pages have their line to the list: while a city's own page has its link (links_to_ramadan)."""
        return bool(self.cities) and any(self.links_to_ramadan(slug) for slug in self.ramadan_by_slug)

    def build_hub(self, lang: str, template: str, write_page) -> None:
        cfg = self.langs[lang]
        t = cfg["timetable"]
        twins = {other: self.hub_dir(other) for other in self.langs}
        title = plain(t["ramadan_hub_title"], gregorian=self.gregorian(self.listed[0], t["digits"])) if self.listed else self.hub_title(lang)
        meta = {"title": title + line_sep(lang, t["digits"]) + cfg["brand"], "og_title": title, "description": self.hub_lede(lang)}
        if self.listed:
            meta["card"] = f"ramadan-hub-{lang}"
        head = self.trail([(t["nav"], "https://taqwa.world/" + self.index_dir(lang)), (t["ramadan_name"], None)])
        write_page(self.langs, lang, template, out_dir=twins[lang], meta=meta, body=self.hub_body(lang), twins=twins, picker=twins,
                   current="prayer_times", head=head)
        self.page_count += 1

    def hub_body(self, lang: str) -> str:
        """The Ramadan pages as the index lists the cities: by region and country in this language, then the English
        pages of the cities with none in it, and last the cities whose thirty days are still to come, each leading to
        what it has: its Ramadan page, which says so, or its own page. A city whose month of this year is over is in neither."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        sep = "‹" if cfg["dir"] == "rtl" else "›"
        here = self.hub_dir(lang)
        cities = f"../{SECTION}"
        listed = {c["slug"] for c in self.listed}
        every = [c for c in self.cities + self.waiting if c["slug"] not in self.done]
        shown = [c for c in every if c["slug"] in listed]
        rest = [c for c in every if c["slug"] not in listed]
        between = {c["slug"] for c in self.after_ramadan}
        regions = self.region_sections([c for c in shown if lang in c["pages"]], lang, lambda slug: f"{cities}{slug}/{RAMADAN}")
        others = [c for c in shown if lang not in c["pages"]]
        if others:
            lists = self.country_lists(others, lang, lambda c: self.english_link(c, lang, here, keys=True, under=RAMADAN), OTHERS_PREFIX)
            regions += self.last_section(OTHERS_ID, t["index_others"], t["index_others_note"], lists)
        if rest:
            def link(c: dict) -> str:
                return self.last_link(c, lang, cities, here, RAMADAN if c["slug"] in between else "")
            regions += self.last_section(WAITING_ID, t["ramadan_hub_waiting"], t["ramadan_hub_waiting_note"] if shown else "",
                                         self.country_lists(rest, lang, link, WAITING_PREFIX))
        search = f"\n  {self.search_box(lang)}" if shown else ""
        script = '<script src="{root}assets/timetable.js?v={script_version}" defer></script>\n' if shown else ""
        return f'''<main class="wrap index">
  <nav class="crumbs" aria-label="{attr(t["crumbs"])}"><a href="{cities}">{esc(t["nav"])}</a><span aria-hidden="true">{sep}</span><span aria-current="page">{esc(t["ramadan_name"])}</span></nav>
  <h1>{esc(self.hub_title(lang))}</h1>
  <p class="lede">{esc(self.hub_lede(lang))}</p>
  <p class="index-checks"><a href="{cities}{CHECKS_PAGE_SLUG}/">{esc(t["checks_nav"])} {sep}</a></p>{search}
  {regions}
  <p class="no-match" hidden>{esc(t["no_match"])}</p>
</main>
{script}'''

    @staticmethod
    def trail(items: list) -> str:
        """The trail a page shows, as (name, address) pairs, for search engines."""
        data = {"@context": "https://schema.org", "@type": "BreadcrumbList", "itemListElement": [
            {"@type": "ListItem", "position": n, "name": name, **({"item": item} if item else {})} for n, (name, item) in enumerate(items, 1)]}
        text = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
        return f'  <script type="application/ld+json">{text}</script>\n'

    @staticmethod
    def ramadan_name(page: dict) -> str:
        """The month and its Hijri year, "Ramadan 1448"."""
        return f'{page["ramadan"]} {page["year"]}'

    def ramadan_heads(self, city: dict, lang: str) -> list:
        """The sheet's nine heads, the eighth a pair: Maghrib and, under it, iftar. The third is the word for the printed
        imsak where every day of the month has one, else the plain phrase; never both words on one page."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        names = page["prayers"]
        stop = t["ramadan_imsak" if city["printedImsak"] else "ramadan_suhoor_ends"]
        return [page["ramadan"], t["ramadan_date"], stop, names[FAJR], names[SUNRISE], names[DHUHR], names[ASR],
                (names[MAGHRIB], t["ramadan_iftar"]), names[ISHA]]

    def ramadan_trail(self, city: dict, lang: str) -> str:
        """The trail the page shows, for search engines."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        index = "https://taqwa.world/" + self.index_dir(lang)
        return self.trail([(t["nav"], index), (page["city"], index + city["slug"] + "/"), (page["ramadan"], None)])

    def ramadan_head(self, city: dict, lang: str, under: str) -> str:
        """The trail, the month over the city over [under], and the crescent of thirty: decoration, in the document's paths
        and the stylesheet's colours, and never mirrored (ramadan.css moves it to the iftar column's side)."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        n = self.sheet["numbers"]
        left, top, right, foot = (n.get("moon-" + side, 0) for side in ("left", "top", "right", "foot"))
        moon = (f'<svg class="rm-moon" viewBox="{left:g} {top:g} {right - left:g} {foot - top:g}" aria-hidden="true" focusable="false">'
                f'<path class="rm-body" d="{self.sheet["moon"]}"/><path class="rm-thirty" d="{self.sheet["thirty"]}"/></svg>')
        sep = "‹" if cfg["dir"] == "rtl" else "›"
        # The mark between the two lines of the heading is read and copied, and not drawn: the city stands under the month.
        return f'''<div class="rm-head">
    <nav class="crumbs" aria-label="{attr(t["crumbs"])}"><a href="../../">{esc(t["nav"])}</a><span aria-hidden="true">{sep}</span><a href="../">{esc(page["city"])}</a><span aria-hidden="true">{sep}</span><span aria-current="page">{esc(page["ramadan"])}</span></nav>
    <div class="rm-title">
      <h1><span>{esc(self.ramadan_name(page))}</span><i>{line_sep(lang, page["digits"])}</i><span>{esc(page["city"])}</span></h1>
      {under}
      {moon}
    </div>
  '''

    def ramadan_first(self, city: dict, lang: str) -> str:
        """The first day (spec §13.3): expected, until it comes; then the day this page counts from; or what the country's
        note says. And, always, that another first day moves the numbers alone."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        if city["announced"]:
            line = fill(t["ramadan_announced"], country=page["country"], date=page["firstDay"], noted=page["noted"])
        else:
            line = fill(t["ramadan_expected" if city["today"] < city["first"] else "ramadan_counted"], date=page["firstDay"])
        return line + " " + esc(t["ramadan_shift"])

    def ramadan_body(self, city: dict, lang: str) -> str:
        """The thirty days twice, in the sheet's order: the nine columns, which are also what prints, and for a phone a line
        a day with the end of suhoor and iftar, each named for a screen reader, which hears the heads once and far above, the
        five other times behind one tap. The stylesheet shows one of the two.
        All of it stands without script, for the day the page was built; the script moves it to the reader's."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        heads = self.ramadan_heads(city, lang)
        maghrib, iftar = heads[7]
        pair = f'{esc(maghrib)}<span class="iftar">{esc(iftar)}</span>'
        dates = [d["date"] for d in city["days"]]
        today = dates.index(city["today"]) if city["today"] in dates else None
        gone = today or 0
        tens = self.sheet["tens"]
        rows, cards = [], []
        any_rule = False
        for i, (facts, day) in enumerate(zip(city["days"], page["days"])):
            def clock(text: str, *prayers) -> str:
                return esc(text) + ("†" if set(prayers) & set(facts["setByRule"]) else "")
            any_rule = any_rule or bool(facts["setByRule"])
            # The end of eating is worked out from Fajr, so a rule that set Fajr set it too; a printed imsak stands on its own.
            stop = clock(day[facts["stop"]], *([FAJR] if facts["stop"] == "endOfEating" else []))
            fajr, sunrise, dhuhr, asr, sunset, isha = (clock(time, p) for p, time in enumerate(day["times"]))
            classes = [name for name, on in (
                ("past", i < gone), ("is-today", i == today), ("fri", facts["friday"]), ("last", i == 29),
                ("ten", i + 1 in tens), ("before-ten", i + 2 in tens)) if on]
            current = ' aria-current="date"' if i == today else ""
            date = esc(day["short"]) + ("*" if i == 29 else "")
            cls = f' class="{" ".join(classes)}"' if classes else ""
            rows.append(f'<tr data-d="{facts["date"]}"{cls}{current}><th scope="row" class="n">{esc(day["n"])}</th><td class="d">{date}</td>'
                        f'<td class="t s">{stop}</td><td class="t">{fajr}</td><td class="t">{sunrise}</td><td class="t">{dhuhr}</td>'
                        f'<td class="t">{asr}</td><td class="t s">{sunset}</td><td class="t">{isha}</td></tr>')
            others = "".join(f"<div><dt>{esc(heads[k])}</dt><dd>{time}</dd></div>"
                             for k, time in ((3, fajr), (4, sunrise), (5, dhuhr), (6, asr), (8, isha)))
            cards.append(f'<details data-d="{facts["date"]}" class="{" ".join(["rm-day", *classes])}"{current}{" open" if i == today else ""}>'
                         f'<summary class="rm-line"><span class="rm-when"><b>{esc(day["n"])}</b><span>{date}</span><em>{esc(t["today"])}</em></span>'
                         f'<span class="sr">{esc(heads[2])}</span><span class="rm-big">{stop}</span>'
                         f'<span class="sr">{esc(iftar)}</span><span class="rm-big">{sunset}</span>{CHEVRON}</summary>'
                         f'<dl class="rm-more">{others}</dl></details>')
        one = page["days"][0]["n"]
        folded = gone >= FOLD_FROM
        label = plain(t["ramadan_fold"], first=one, last=page["days"][gone - 1]["n"] if folded else one)
        fold = f'<summary class="rm-fold"><span>{esc(label)}</span><b aria-hidden="true">+</b></summary>'
        hidden = "" if folded else " hidden"
        head = "".join(f'<th scope="col"{cls}>{text}</th>' for cls, text in (
            ("", esc(heads[0])), (' class="d"', esc(heads[1])), (' class="s"', esc(heads[2])), ("", esc(heads[3])), ("", esc(heads[4])),
            ("", esc(heads[5])), ("", esc(heads[6])), (' class="s"', pair), ("", esc(heads[8]))))
        caption = esc(self.ramadan_name(page) + line_sep(lang, page["digits"]) + page["city"])
        thirtieth = fill(t["ramadan_thirtieth"], day=f'{page["days"][29]["n"]} {page["ramadan"]}')
        source = f"<p>{self.source_line(city, lang)}{self.ramadan_asr(city, lang)}</p>"
        rule = f'<p>† {esc(page["strings"]["setByRule"])}</p>' if any_rule else ""
        first = self.ramadan_first(city, lang)
        button = f'<button type="button" class="pill quiet small print" hidden>{PRINTER} {esc(t["print_month"])}</button>'
        head_of_page = self.ramadan_head(city, lang, f'<p class="city-meta">{esc(page["range"])}</p>')
        return f'''<main class="wrap city ramadan" data-tz="{attr(city["timeZone"])}" data-fold="{attr(plain(t["ramadan_fold"], first=one, last="#"))}">
  {head_of_page}  {button}
  </div>
  <div class="tt-wrap"><table class="tt"><caption class="sr">{caption}</caption><thead><tr>{head}</tr></thead><tbody><tr class="fold"{hidden}><td colspan="9"><details>{fold}</details></td></tr>{"".join(rows)}</tbody></table></div>
  <div class="rm-list"><div class="rm-heads"><span>{esc(heads[0])}</span><span>{esc(heads[2])}</span><span>{pair}</span><span></span></div><details class="fold"{hidden}>{fold}</details>{"".join(cards)}</div>
  <div class="rm-foot">{source}{rule}<p class="rm-first">{first}</p><p>{thirtieth}</p></div>
  <div class="app-row">
    {self.app_section(city, lang, {"city": page["city"]}, title="cta_button", body="ramadan_app" if self.app_shows_ramadan(city) else "waiting_app_body")}
    {self.ramadan_after(city, lang)}
  </div>
  {self.ramadan_sheet_foot(city, lang, source, rule, thirtieth + " " + first)}
</main>
<script src="{{root}}assets/timetable.js?v={{script_version}}" defer></script>
'''

    def app_shows_ramadan(self, city: dict) -> bool:
        """Whether the app shows the city's month when the page is built: it has it, and the time is between two Maghribs, of the day on
        which it opens the month and of the later Eid day, the day after the thirtieth, at whose end it closes it. The first day's own, so
        many days earlier, and the thirtieth's, a day later, are near enough: the app has the month some hours before the one and after
        the other."""
        opens = city["days"][0]["epochs"][MAGHRIB] - RAMADAN_APP_OPENS * 86400
        closes = city["days"][-1]["epochs"][MAGHRIB] + 86400
        return self.app_has_ramadan and opens <= self.written < closes

    def ramadan_asr(self, city: dict, lang: str) -> str:
        """The school of the Asr shown, at the end of the source line, where the engine does not know which one the place follows, as the
        app's sheet has it: London's own table prints both schools' Asr, the page has the later one, and its sheet is passed on."""
        page = city["pages"][lang]
        if not page["asrSchool"]:
            return ""
        return line_sep(lang, page["digits"]) + fill(self.langs[lang]["timetable"]["ramadan_asr_school"], school=page["asrSchool"])

    def ramadan_sheet_foot(self, city: dict, lang: str, source: str, rule: str, note: str) -> str:
        """The printed sheet's foot, hidden on screen: the Ramadan mark, the name and the page's address, whose times these
        are, the thirtieth and the first day, and when the sheet was made, since paper keeps what it was given: a time corrected
        since is on the site, and in the app once that has all of the sheet's times. In its far corner the code that leads a phone
        to its store, a link for whoever has the sheet on the phone itself; drawing, address and measures are the app's own
        (GetTaqwaCode)."""
        cfg = self.langs[lang]
        page = city["pages"][lang]
        n = self.sheet["numbers"]
        space = n.get("mark-space", 0)
        mark = (f'<svg class="rm-mark" viewBox="0 0 {space:g} {space:g}" fill="none" aria-hidden="true" focusable="false">'
                f'<path d="{self.sheet["markArch"]}" stroke="currentColor" stroke-width="{n.get("mark-stroke", 0):g}" stroke-linecap="round" stroke-linejoin="round"/>'
                f'<path class="rm-thirty" d="{self.sheet["markCrescent"]}"/></svg>')
        address = f"taqwa.world/{self.ramadan_dir(lang, city['slug'])}"
        made = fill(cfg["timetable"]["ramadan_made_on" if self.app_has_ramadan else "ramadan_made_on_site"], date=page["today"])
        side = f'{n.get("code-modules", 0):g}'
        get = (f'<a class="rm-get" href="{attr(self.sheet["getAddress"])}"><svg class="rm-code" viewBox="0 0 {side} {side}" fill="currentColor" aria-hidden="true" focusable="false">'
               f'<path d="{self.sheet["getCode"]}"/></svg><b>{esc(cfg["timetable"]["ramadan_get"])}</b></a>')
        return (f'<div class="rm-sheet-foot"><div class="rm-said"><p class="rm-brand">{mark}<b>{esc(cfg["brand"])}</b> <bdi dir="ltr">{esc(address)}</bdi></p>'
                f'{source}{rule}<p>{note}</p><p class="rm-made">{made}</p></div>{get}</div>')

    def ramadan_after(self, city: dict, lang: str) -> str:
        """The links under the page: the city's own page, the other cities' Ramadan pages, the index and the checks page, and support."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        page = city["pages"][lang]
        return (f'<section class="after"><div><h2>{esc(t["more_times"])}</h2><div class="chips">'
                f'<a href="../">{fill(t["h1"], city=page["city"])}</a><a href="../../../{RAMADAN}">{esc(self.hub_title(lang, page["digits"]))}</a>'
                f'<a class="all" href="../../">{esc(t["all_cities"])}</a>'
                f'<a href="../../{CHECKS_PAGE_SLUG}/">{esc(t["checks_nav"])}</a></div></div>'
                f'<div><h2>{esc(t["questions"])}</h2><div class="chips"><a href="{{support}}">{esc(cfg["nav_support"])}</a>'
                f'<a href="mailto:{SUPPORT_EMAIL}">{SUPPORT_EMAIL}</a></div></div></section>')

    def after_ramadan_body(self, city: dict, lang: str) -> str:
        """The page between two Ramadans (spec §13.4), in the waiting city's card (ruling R341): no times for the next one
        yet, when they come, and the city's page for today's. It holds no time, no table and no script."""
        t = self.langs[lang]["timetable"]
        page = city["pages"][lang]
        return f'''<main class="wrap city ramadan">
  {self.ramadan_head(city, lang, "")}</div>
  <section class="waiting" aria-labelledby="waiting-h">
    <h2 id="waiting-h">{fill(t["waiting_heading"], month=self.ramadan_name(page))}</h2>
    <p>{esc(t["ramadan_waiting"])}</p>
    <p class="rm-way"><a class="pill small" href="../">{fill(t["h1"], city=page["city"])}</a></p>
  </section>
  <div class="app-row">
    {self.app_section(city, lang, {"city": page["city"]}, title="cta_button", body="waiting_app_body")}
    {self.ramadan_after(city, lang)}
  </div>
</main>
'''

    # ---------------------------------------------------------------- the checks page

    def checks_body(self, lang: str) -> str:
        """Spec §5: the one rule, the four kinds of times the app labels, the gate's totals and the surveys' (read from the document,
        which the generator computed from the stamps and the gate files — never typed), the
        proven rule in plain words with the table of the published timetables, and where to
        read the proof. Figures in the page's digits, ungrouped, as the app writes them (R107)."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        proof = self.doc["proof"]
        ds = t["digits"]

        def n(value) -> str:
            return digits(int(value), ds)

        heads = "".join(f'<th scope="col">{esc(t[key])}</th>' for key in (
            "checks_head_timetable", "checks_head_kind", "checks_head_days", "checks_head_places", "checks_head_through", "checks_head_at_most"))

        def places(entry: str) -> str:
            """The cities with a page on this timetable, each linked to its page in this language
            or, where it has none, to its English page, named as the index's other cities are (a
            cautious entry's name is the same "Cautious times" everywhere, so its cities are what
            tells the rows apart)."""
            links = []
            for city in self.cities:
                if city["method"] != entry:
                    continue
                if lang in city["pages"]:
                    links.append(f'<a href="../{city["slug"]}/">{esc(city["pages"][lang]["city"])}</a>')
                else:
                    links.append(self.english_link(city, lang, self.checks_dir(lang)))
            return list_comma(lang).join(links)

        rows = []
        for row in sorted(proof["published"], key=lambda r: (r["class"] == "C", fold(r["names"][lang]))):
            kind = t["checks_kind_cautious"] if row["class"] == "C" else t["checks_kind_checked"]
            at_most = fill(t["checks_minutes"], n=n(row["atMost"])) if row["atMost"] is not None else "—"
            # "Reproduced and checked" against whose copy, where the tables were a republisher's.
            if row.get("republisher"):
                kind = f'{esc(kind)}<small>{fill(t["checks_copy_note"], republisher=row["republisher"])}</small>'
            elif row.get("partlyRepublisher"):
                kind = f'{esc(kind)}<small>{fill(t["checks_part_note"], republisher=row["partlyRepublisher"])}</small>'
            else:
                kind = esc(kind)
            rows.append(f'<tr><th scope="row">{esc(row["names"][lang])}<small>{places(row["entry"])}</small></th><td>{kind}</td>'
                        f'<td>{n(row["placeDays"])}</td><td>{n(row["places"])}</td><td>{esc(row["throughText"][lang])}</td><td>{at_most}</td></tr>')
        # The four kinds of times, in the app's own words (the label the Prayer screen sets into the
        # prayer list's edge, or none), so the site never names them differently from the screen.
        kinds = "".join(
            f'<tr><th scope="row">{esc(label)}</th><td>{esc(t["checks_kinds_" + key + "_body"])}'
            f'<small>{fill(t["checks_kinds_example"], places=t["checks_kinds_" + key + "_ex"])}</small></td></tr>'
            for key, label in (
                ("none", t["checks_kinds_none"]),
                ("cautious", t["checks_kind_cautious"]),
                ("published", t["checks_kinds_published"]),
                ("calculated", t["checks_kinds_calculated"]),
            )
        )
        gate = fill(t["checks_gate_body"], tables=n(proof["tables"]), days=n(proof["placeDays"]), entries=n(proof["entries"]),
                    early=n(proof["earlyStarts"]), late=n(proof["lateEnds"]))
        # The gate's tables that are a republisher's copy of an authority's, said beside the count they are part of.
        for copied in proof.get("republished", []):
            gate += " " + fill(t["checks_gate_copy"], authority=copied["names"][lang], republisher=copied["republisher"])
        # And those only some of whose tables are (ruling R276).
        for copied in proof.get("partlyRepublished", []):
            gate += " " + fill(t["checks_gate_part"], authority=copied["names"][lang], republisher=copied["republisher"])
        # The rule's one exception, said only while a city stands on it (ruling R341).
        waiting = f'\n  <p>{esc(t["checks_waiting_body"])}</p>' if self.waiting else ""
        return f'''<main class="wrap prose checks">
  <h1>{esc(t["checks_h1"])}</h1>
  <p class="meta">{esc(t["checks_lede"])}</p>
  <h2>{esc(t["checks_rule_h"])}</h2>
  <p>{esc(t["checks_rule_body"])}</p>
  <h2>{esc(t["checks_kinds_h"])}</h2>
  <p>{esc(t["checks_kinds_body"])}</p>
  <div class="tt-wrap"><table class="checks-table kinds-table">
    <thead><tr><th scope="col">{esc(t["checks_kinds_head_shown"])}</th><th scope="col">{esc(t["checks_kinds_head_means"])}</th></tr></thead>
    <tbody>{kinds}</tbody>
  </table></div>
  <p>{esc(t["checks_kinds_move"])}</p>
  <h2>{esc(t["checks_gate_h"])}</h2>
  <p>{gate} {esc(t["checks_gate_excused"])}</p>
  <h2>{esc(t["checks_survey_h"])}</h2>
  <p>{fill(t["checks_survey_body"], calendars=n(proof["surveyCalendars"]))}</p>
  <h2>{esc(t["checks_pages_h"])}</h2>
  <p>{esc(t["checks_pages_body"])}</p>
  <div class="tt-wrap"><table class="checks-table">
    <thead><tr>{heads}</tr></thead>
    <tbody>{"".join(rows)}</tbody>
  </table></div>{waiting}
  <h2>{esc(t["checks_source_h"])}</h2>
  <p>{esc(t["checks_source_body"])}</p>
  <ul>
    <li><a href="{STAMPS_URL}">{esc(t["checks_source_stamps"])}</a></li>
    <li><a href="{DESIGN_URL}">{esc(t["checks_source_design"])}</a></li>
  </ul>
</main>
'''

    # ---------------------------------------------------------------- the index and the home section

    def index_body(self, lang: str) -> str:
        """The index (spec §6): the cities with a page in this language by region and country, then every other
        published city, linked to its English page (others_section): since the owner's decision of 25 November 2026
        every index reaches every city, so the lede counts them all."""
        cfg = self.langs[lang]
        t = cfg["timetable"]
        count = digits(len(self.cities), t["digits"])
        regions = self.region_sections(self.cities_in(lang), lang, lambda slug: f"{slug}/")
        sep = "‹" if cfg["dir"] == "rtl" else "›"
        return f'''<main class="wrap index">
  <h1>{esc(t["index_h1"])}</h1>
  <p class="lede">{fill(t["index_lede"], count=count)}</p>
  <p class="index-checks">{esc(t["checks_index_line"])} <a href="{CHECKS_PAGE_SLUG}/">{esc(t["checks_nav"])} {sep}</a></p>{self.hub_line(lang)}
  {self.search_box(lang)}
  {regions}{self.others_section(lang)}{self.waiting_section(lang)}
  <p class="no-match" hidden>{esc(t["no_match"])}</p>
</main>
<script src="{{root}}assets/timetable.js?v={{script_version}}" defer></script>
'''

    def others_section(self, lang: str) -> str:
        """"Other cities, in English": after the regions, every published city with no page in this language, by
        country in the order the regions list countries (as the English index, which has them all), each linked to
        its English page by its name here where the generator has one. It carries the regions' classes, so the
        search filters it with them; its countries' ids carry their own prefix (OTHERS_PREFIX), the regions' being
        the bare codes the city pages' breadcrumbs link to. Nothing where every city has a page in this language,
        as on the English index."""
        others = self.cities_without(lang)
        if not others:
            return ""
        t = self.langs[lang]["timetable"]
        lists = self.country_lists(others, lang, lambda c: self.english_link(c, lang, self.index_dir(lang), keys=True), OTHERS_PREFIX)
        return self.last_section(OTHERS_ID, t["index_others"], t["index_others_note"], lists)

    def search_box(self, lang: str) -> str:
        """The box that filters the cities as the reader types; the page script shows it (timetable.js, indexFilter)."""
        words = attr(self.langs[lang]["timetable"]["search"])
        return (f'<label class="search" hidden>{SEARCH}<input id="city-filter" type="search" placeholder="{words}" aria-label="{words}" '
                'autocomplete="off" spellcheck="false"></label>')

    def region_sections(self, cities: list, lang: str, to) -> str:
        """The cities with a page in `lang` by region and country, each linked to where `to` leads from its slug."""
        t = self.langs[lang]["timetable"]

        def link(c: dict) -> str:
            return f'<a href="{to(c["slug"])}" data-k="{attr(self.keys(c, lang))}">{esc(c["pages"][lang]["city"])}</a>'
        sections = []
        for region in self.doc["regions"]:
            here = [c for c in cities if c["region"] == region]
            if here:
                sections.append(f'<section class="region" id="r-{region}"><h2 class="label">{esc(t["regions"][region])}</h2>'
                                f'<div class="countries">{self.country_lists(here, lang, link)}</div></section>')
        return "".join(sections)

    def country_lists(self, cities: list, lang: str, link, prefix: str = "") -> str:
        """`cities` by country, in the order the regions list countries in the document, each as `link` writes it. The
        countries' ids are their codes after `prefix`."""
        place = {code: n for n, code in enumerate(dict.fromkeys(c["country"] for c in self.cities + self.waiting))}
        lists = []
        for region in self.doc["regions"]:
            for code in sorted({c["country"] for c in cities if c["region"] == region}, key=place.get):
                here = [c for c in cities if c["region"] == region and c["country"] == code]
                links = "".join(f"<li>{link(c)}</li>" for c in here)
                lists.append(f'<div class="country" id="{prefix}{code.lower()}"><h3>{esc(self.country_in(here[0], lang))}</h3>'
                             f'<ul class="cities">{links}</ul></div>')
        return "".join(lists)

    @staticmethod
    def last_section(id_: str, title: str, note: str, lists: str) -> str:
        """A quieter section after the regions. It carries their classes, so the search filters it with them."""
        said = f'<p class="others-note">{esc(note)}</p>' if note else ""
        return (f'\n  <section class="region others" id="{id_}"><h2 class="label">{esc(title)}</h2>'
                f'{said}<div class="countries">{lists}</div></section>')

    def waiting_section(self, lang: str) -> str:
        """The index's last section: the cities whose pages show no times this month (ruling R341), apart from those
        that do and in no count. By country in the regions' order, each linked to its page in this language or, marked
        as English, to its English one; it carries the regions' classes, so the search filters it with them."""
        if not self.waiting:
            return ""
        t = self.langs[lang]["timetable"]
        lists = self.country_lists(self.waiting, lang, lambda c: self.last_link(c, lang, "", self.index_dir(lang)), WAITING_PREFIX)
        return self.last_section(WAITING_ID, t["waiting_index"], t["waiting_index_note"], lists)

    def last_link(self, city: dict, lang: str, to: str, from_dir: str, under: str = "") -> str:
        """A city of the last section, linked to its page in `lang` (or the one `under` it), `to` being the way to the cities'
        pages, or, marked as English, to its English one."""
        if lang in city["pages"]:
            return f'<a href="{to}{city["slug"]}/{under}" data-k="{attr(self.keys(city, lang))}">{esc(city["pages"][lang]["city"])}</a>'
        return self.english_link(city, lang, from_dir, keys=True, under=under) + ' <bdi lang="en">(English)</bdi>'

    def keys(self, city: dict, lang: str) -> str:
        """Every name the index filter should find a city by: in this language and in English,
        with its country, and the words of its address. A city with no page in this language is
        found by its labels' names here (its English name standing in for one it lacks)."""
        english = city["pages"]["en"]
        words = [self.name_in(city, lang)[0], english["city"], self.country_in(city, lang), english["country"],
                 city["slug"].replace("-", " ")]
        return " ".join(dict.fromkeys(fold(w) for w in words))

    def home_section(self, lang: str) -> str:
        if not self.cities:
            return ""
        t = self.langs[lang]["timetable"]
        featured = [c for c in self.cities_in(lang) if lang in c["featured"]]
        count = digits(len(self.cities), t["digits"])  # the index it leads to reaches every city
        chips = "".join(f'<a href="{{prayer_times}}{c["slug"]}/">{esc(c["pages"][lang]["city"])}</a>' for c in featured)
        ramadan = f"\n        {self.list_line(lang, RAMADAN)}" if self.home_leads_to_ramadan() else ""
        return f'''<section class="section" id="prayer-times">
    <div class="wrap cities-strip">
      <div>
        <p class="label">{esc(t["nav"])}</p>
        <h2>{esc(t["home_title"])}</h2>
        <p class="lede">{fill(t["home_lede"], count=count)}</p>{ramadan}
      </div>
      <div class="chips big">{chips}<a class="all" href="{{prayer_times}}">{esc(t["all_cities"])}</a></div>
    </div>
  </section>
  '''


def check_page(rel_path: str, doc: str, data: Timetables) -> list:
    """What --check asks of a prayer-time page beyond links and markup: a city page has exactly
    the months the document gives it — this month alone or this month and next (ruling R116) —
    each with a row for every day of that month, six times in each with the two detail lines of
    the detailed view, the view's switch, a print button per month, the live data the script
    needs for those days and no others, its folded explainer with the link to the checks page,
    its app section and, on a cautious page, the decides table; an index lists every published
    city, by its page in the index's language or, in the section of the other cities, by its
    English page, and links to the checks page; the checks page prints the document's totals and
    a row per published timetable."""
    problems = []
    parts = rel_path.split("/")
    if SECTION.rstrip("/") not in parts and parts[-2:-1] == [RAMADAN.rstrip("/")]:
        return check_hub(rel_path, doc, parts[0] if len(parts) == 3 else "en", data)
    if SECTION.rstrip("/") not in parts:
        # The home page's strip is of cities with times: never one that waits (ruling R341).
        problems = [f"timetable: {rel_path} links {slug}, whose page shows no times this month"
                    for slug in data.waiting_by_slug if f'{SECTION}{slug}/"' in doc]
        home = parts == ["index.html"] or parts[1:] == ["index.html"] and parts[0] in data.langs
        if home and doc.count(f'<a href="{RAMADAN}">') != (1 if data.home_leads_to_ramadan() else 0):
            problems.append(f"ramadan: {rel_path} does not have its one line to the Ramadan pages, or has it out of season")
        return problems
    at = parts.index(SECTION.rstrip("/"))
    lang = parts[0] if at == 1 else "en"
    rest = parts[at + 1:]
    if rest == ["index.html"]:
        # Every index reaches every city (the owner's decision of 25 November 2026): the section of the
        # others holds exactly those with no page in its language, and is there only when one has none.
        found = re.search(rf'<section class="region others" id="{OTHERS_ID}">(.*?)</section>', doc, re.S)
        others = found.group(1) if found else ""
        waits = re.search(rf'<section class="region others" id="{WAITING_ID}">(.*?)</section>', doc, re.S)
        waiting = waits.group(1) if waits else ""
        # What is left is the regions: a city listed in either section must not pass for one listed there.
        own = doc
        for part in (found, waits):
            own = own.replace(part.group(0), "") if part else own
        for city in data.cities:
            english = f'href="{data.english_page(data.index_dir(lang), city["slug"])}" hreflang="en"'
            if lang in city["pages"]:
                if f'href="{city["slug"]}/"' not in own:
                    problems.append(f"timetable index: {rel_path} does not list {city['slug']}")
                if english in others:
                    problems.append(f"timetable index: {rel_path} lists {city['slug']} among the other cities, though it has a {lang} page")
            elif english not in others:
                problems.append(f"timetable index: {rel_path} does not list {city['slug']} among the other cities, by its English page")
            if f'{city["slug"]}/"' in waiting:
                problems.append(f"timetable index: {rel_path} lists {city['slug']} among the cities without times, though its page shows them")
        for city in data.waiting:
            there = (f'href="{city["slug"]}/"' if lang in city["pages"]
                     else f'href="{data.english_page(data.index_dir(lang), city["slug"])}" hreflang="en"')
            if there not in waiting:
                problems.append(f"timetable index: {rel_path} does not list {city['slug']} among the cities without times")
            if f'{city["slug"]}/"' in own + others:
                problems.append(f"timetable index: {rel_path} lists {city['slug']} among the cities with times, though it waits for its check")
        if waits and not data.waiting:
            problems.append(f"timetable index: {rel_path} has a section of cities without times, though no city waits")
        if found and not data.cities_without(lang):
            problems.append(f"timetable index: {rel_path} has a section of other cities, though every city has a {lang} page")
        if f'href="{CHECKS_PAGE_SLUG}/"' not in doc:
            problems.append(f"timetable index: {rel_path} does not link to the checks page")
        if doc.count(f'href="../{RAMADAN}"') != (1 if data.ramadan else 0):
            problems.append(f"timetable index: {rel_path} does not have its one line to the Ramadan pages, or has it with none to show")
        return problems
    slug = rest[0]
    if slug == CHECKS_PAGE_SLUG:
        proof = data.doc["proof"]
        ds = data.langs[lang]["timetable"]["digits"]
        for key in ("tables", "placeDays", "entries", "surveyCalendars"):
            if digits(proof[key], ds) not in doc:
                problems.append(f"checks page: {rel_path} does not print the {key} total ({proof[key]})")
        # The timetables' own table, not the four kinds of times above it.
        rows = doc.split('class="checks-table">', 1)[-1].count('<tr><th scope="row">')
        if rows != len(proof["published"]):
            problems.append(f"checks page: {rel_path} lists {rows} timetables, not {len(proof['published'])}")
        return problems
    if rest[1:2] == [RAMADAN.rstrip("/")]:
        return check_ramadan_page(rel_path, doc, slug, lang, data)
    if doc.count(f'<a href="{RAMADAN}">') != (1 if data.links_to_ramadan(slug) else 0):
        problems.append(f"timetable: {rel_path} does not have its one link to the city's Ramadan page, or has it with none to show")
    if slug in data.waiting_by_slug:
        return problems + check_waiting_page(rel_path, doc, data.waiting_by_slug[slug], lang)
    city = data.by_slug.get(slug)
    if city is None:
        return [f"timetable: {rel_path} is not a city in the document"]
    if f'href="../{CHECKS_PAGE_SLUG}/"' not in doc:
        problems.append(f"timetable: {rel_path} does not link to the checks page")
    if city["entryClass"] == "C" and (doc.count('<ul class="decides">') != 1 or doc.count('class="cautious-line"') != 1):
        problems.append(f"timetable: {rel_path} is a cautious page without its decides table or its cautious line")
    months = city["months"]
    if not 1 <= len(months) <= 2:
        problems.append(f"timetable: {rel_path} is given {len(months)} months; a page shows this month, or this month and next")
    tables = re.findall(r'<table class="tt" data-month="(\d)">(.*?)</table>', doc, re.S)
    if len(tables) != len(months):
        problems.append(f"timetable: {rel_path} has {len(tables)} month tables, not {len(months)}")
    anchors = re.findall(r'<section class="month" id="(m-\d{4}-\d{2})"', doc)
    wanted = [f'm-{facts["year"]}-{facts["month"]:02d}' for facts in months]
    if anchors != wanted:
        problems.append(f"timetable: {rel_path} shows the months {anchors}, not {wanted}")
    for (m, table), facts in zip(tables, months):
        rows = re.findall(r"<tr data-i=\"\d+\"[^>]*>(.*?)</tr>", table, re.S)
        if len(rows) != facts["days"]:
            problems.append(f"timetable: {rel_path} month {m} has {len(rows)} rows for {facts['days']} days")
        for row in rows:
            if len(re.findall(r'<td class="t[ "]', row)) != 6:
                problems.append(f"timetable: {rel_path} month {m} has a row without six times")
                break
            if row.count('<small class="dv" data-w="') != 2:
                problems.append(f"timetable: {rel_path} month {m} has a row without its two detail lines")
                break
    if doc.count('class="dv-switch"') != 1:
        problems.append(f"timetable: {rel_path} has no detailed-view switch")
    if len(re.findall(r'<button type="button" class="[^"]*\bprint\b[^"]*" data-month="m-\d{4}-\d{2}"', doc)) != len(tables):
        problems.append(f"timetable: {rel_path} does not have a print button per month")
    match = re.search(r'<script type="application/json" id="tt-data">(.*?)</script>', doc, re.S)
    if not match:
        problems.append(f"timetable: {rel_path} has no live data")
    else:
        live = json.loads(match.group(1))
        dates = [d["date"] for d in city["days"]]
        if [d["d"] for d in live["days"]] != dates or len(dates) != sum(m["days"] for m in months):
            problems.append(f"timetable: {rel_path} live data covers {len(live['days'])} days, not the {len(dates)} shown")
        if months and live.get("first") != months[0]["days"]:
            problems.append(f"timetable: {rel_path} live data folds {live.get('first')} days, not the first month's {months[0]['days']}")
        if not live.get("end") or not all(live["end"].get(k) for k in ("w", "n", "m")):
            problems.append(f"timetable: {rel_path} live data has no calendar leaf for its last evening")
    for piece, name in (('<details class="whence"', "explainer"), ('<section class="app"', "app section")):
        if doc.count(piece) != 1:
            problems.append(f"timetable: {rel_path} has {doc.count(piece)} {name}s, not 1")
    return problems


def check_waiting_page(rel_path: str, doc: str, city: dict, lang: str) -> list:
    """What --check asks of the page of a city waiting for its month's check (ruling R341): the card, the app section
    and the link to the checks page, its timetable or every one of its timetables by name, the last day checked where
    the document has one; and no time, table, ring, button or script of a page with times."""
    problems = []
    page = city["pages"][lang]
    for piece, name in (('<section class="waiting"', "waiting card"), ('<section class="app"', "app section")):
        if doc.count(piece) != 1:
            problems.append(f"timetable: {rel_path} has {doc.count(piece)} {name}s, not 1")
    if f'href="../{CHECKS_PAGE_SLUG}/"' not in doc:
        problems.append(f"timetable: {rel_path} does not link to the checks page")
    for words in [*(page["members"] or [page["method"]]), page["month"], page["through"]]:
        if words and esc(words) not in doc:
            problems.append(f"timetable: {rel_path} waits for its check and does not say {words}")
    for piece in ('id="tt-data"', "timetable.js", "<table", 'class="ring', "data-tt=", "<button"):
        if piece in doc:
            problems.append(f"timetable: {rel_path} waits for its check and has {piece}")
    # Read as text, in any script's digits: a clock in the markup is a prayer time nobody checked.
    main = re.sub(r"<[^>]*>", " ", doc[doc.find("<main"):doc.rfind("</main>")])
    if re.search(r"\d{1,2}:\d{2}", main):
        problems.append(f"timetable: {rel_path} waits for its check and shows a time")
    return problems


def check_hub(rel_path: str, doc: str, lang: str, data: Timetables) -> list:
    """What --check asks of a language's list of the Ramadan pages (spec §13.7): every city of the document once, by the page
    it has: its thirty days in this language or in English, or, in the last section, what it has until they come. A city
    whose month of the list's year is over is not on it."""
    problems = []
    last = re.search(rf'<section class="region others" id="{WAITING_ID}">(.*?)</section>', doc, re.S)
    last = last.group(1) if last else ""
    first = doc.replace(last, "") if last else doc
    listed = {c["slug"] for c in data.listed}
    between = {c["slug"] for c in data.after_ramadan}
    for city in data.cities + data.waiting:
        slug = city["slug"]
        if slug in data.done:
            if f"/{slug}/" in doc:
                problems.append(f"ramadan: {rel_path} lists {slug}, whose month of that year is over")
            continue
        shown = slug in listed
        under = RAMADAN if shown or slug in between else ""
        there = (f'href="../{SECTION}{slug}/{under}"' if lang in city["pages"]
                 else f'href="{data.english_page(data.hub_dir(lang), slug, under)}" hreflang="en"')
        if (first if shown else last).count(there) != 1 or doc.count(f"/{slug}/") != 1:
            problems.append(f"ramadan: {rel_path} does not list {slug} once, where it belongs")
    if f'href="../{SECTION}{CHECKS_PAGE_SLUG}/"' not in doc or f'href="../{SECTION}"' not in doc:
        problems.append(f"ramadan: {rel_path} does not link to the index and the checks page")
    return problems


def check_ramadan_page(rel_path: str, doc: str, slug: str, lang: str, data: Timetables) -> list:
    """What --check asks of a city's Ramadan page (spec §13): thirty rows and thirty of the phone's lines with the
    document's own dates and clocks in the sheet's order, the school of Asr where the document names one, one line on the
    first day, the way to the city's page and to the checks page, the app card and the sheet's foot with its code; between
    two Ramadans, that it shows no time and leads to the city."""
    problems = []
    if any(f'href="{there}"' not in doc for there in ("../", f"../../{CHECKS_PAGE_SLUG}/", f"../../../{RAMADAN}")):
        problems.append(f"ramadan: {rel_path} does not link to the city's page, the checks page and the other cities' Ramadan pages")
    apps = doc.count('<section class="app"')
    if apps != 1:
        problems.append(f"ramadan: {rel_path} has {apps} app sections, not 1")
    main = doc[doc.find("<main"):doc.rfind("</main>")]
    if any(c["slug"] == slug and lang in c["pages"] for c in data.after_ramadan):
        if re.search(r"\d{1,2}:\d{2}", re.sub(r"<[^>]*>", " ", main)):
            problems.append(f"ramadan: {rel_path} waits for the next Ramadan and shows a time")
        return problems
    city = next((c for c in data.ramadan if c["slug"] == slug and lang in c["pages"]), None)
    if city is None:
        return problems + [f"ramadan: {rel_path} is not a Ramadan page in the document"]
    expected = []
    for facts, day in zip(city["days"], city["pages"][lang]["days"]):
        times = day["times"]
        expected.append((facts["date"], [day[facts["stop"]], *times[:MAGHRIB], times[MAGHRIB], times[ISHA]]))
    rows = [(date, [re.sub(r"<[^>]*>|†", "", cell) for cell in re.findall(r'<td class="t[^>]*>(.*?)</td>', row)])
            for date, row in re.findall(r'<tr data-d="([^"]*)"[^>]*>(.*?)</tr>', main, re.S)]
    cards = []
    for date, card in re.findall(r'<details data-d="([^"]*)"[^>]*>(.*?)</details>', main, re.S):
        stop, sunset = re.findall(r'<span class="rm-big">([^<†]*)', card)
        others = re.findall(r"<dd>([^<†]*)", card)
        cards.append((date, [stop, *others[:4], sunset, *others[4:]]))
    if rows != expected or len(rows) != 30:
        problems.append(f"ramadan: {rel_path} does not have the document's thirty days in its table")
    if cards != expected:
        problems.append(f"ramadan: {rel_path} does not have the document's thirty days in its phone list")
    school = data.ramadan_asr(city, lang)
    if school and main.count(school + "</p>") != 2:
        problems.append(f"ramadan: {rel_path} does not name the school of its Asr on the page and on the sheet")
    for piece, name in (('<p class="rm-first"', "line on the first day"), ('<div class="rm-sheet-foot"', "sheet foot"), ('<svg class="rm-moon"', "crescent"),
                        (f'<a class="rm-get" href="{attr(data.sheet["getAddress"])}"><svg class="rm-code"', "code that leads to the stores")):
        if doc.count(piece) != 1:
            problems.append(f"ramadan: {rel_path} has {doc.count(piece)} {name}s, not 1")
    return problems
