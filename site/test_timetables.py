"""Tests of site/timetables.py and assets/timetable.js that need no generated document: the clock
correction (review I4), the minute ruler (review I1, M1, M9), French's "d’" before a vowel, and a
made-up city's page shown with one month or two (ruling R116) — its markup, check_page, and the
page script on the page's last evening, run with a fixed clock in headless Chrome where there is
one (skipped where there is not). Standard library only; the Pages workflow runs them before the
build, and so can anyone:

    python3 site/test_timetables.py

The instants here are made up (whole minutes on arbitrary days), never a published table's
(ruling R69): the expectations are read from the zone database, as the page's are.
"""
import copy
import datetime
import html
import importlib.util
import json
import os
import posixpath
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
import unittest.mock
import urllib.parse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import timetables  # noqa: E402

UTC = datetime.timezone.utc
WESTERN = "0123456789"
ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"
ZONE = "Europe/London"  # UTC+1 until 25 October 2026, then UTC+0
SITE = os.path.dirname(os.path.abspath(__file__))


def at(month: int, day: int, hour: int, minute: int) -> int:
    """An instant in 2026, given in UTC."""
    return int(datetime.datetime(2026, month, day, hour, minute, tzinfo=UTC).timestamp())


def clock(epoch: int, ds: str, shift_hours: int = 0) -> str:
    """The clock the page should show for an instant in ZONE, or, with a shift, the clock a JDK
    with older zone data would have written (the instant read an hour off)."""
    moment = datetime.datetime.fromtimestamp(epoch, tz=UTC).astimezone(timetables._zone(ZONE))
    moment += datetime.timedelta(hours=shift_hours)
    return timetables.clock_text(moment.hour, moment.minute, ds)


def city(cautious: bool, shift_hours: int) -> dict:
    """Two days of a made-up city in ZONE whose page clocks were written `shift_hours` off: an
    English page in Western digits and an Arabic one in Arabic-Indic digits."""
    facts = []
    for n, day in enumerate((5, 6)):
        epochs = [at(10, day, 4, 7 + n), at(10, day, 5, 51), at(10, day, 11, 52), at(10, day, 14, 38),
                  at(10, day, 17, 19), at(10, day, 18, 44)]
        members = ([epochs + [at(10, day, 3, 57)], [e + 120 for e in epochs] + [at(10, day, 3, 59)]]
                   if cautious else [])
        facts.append({
            "date": f"2026-10-0{day}", "epochs": epochs, "asrOther": at(10, day, 15, 21),
            "endOfEating": at(10, day, 3, 57), "imsak": None if cautious else at(10, day, 3, 47),
            "members": members, "offset": shift_hours * 3600 + 3600,
        })
    pages = {}
    for lang, ds in (("en", WESTERN), ("ar", ARABIC_INDIC)):
        days = []
        for f in facts:
            days.append({
                "date": f["date"], "times": [clock(e, ds, shift_hours) for e in f["epochs"]],
                "asrOther": clock(f["asrOther"], ds, shift_hours), "endOfEating": clock(f["endOfEating"], ds, shift_hours),
                "imsak": None if f["imsak"] is None else clock(f["imsak"], ds, shift_hours),
                "members": [[clock(e, ds, shift_hours) for e in member] for member in f["members"]],
            })
        pages[lang] = {"digits": ds, "days": days, "offset": "", "clockChanges": []}
    return {"slug": "made-up-city", "timeZone": ZONE, "today": "2026-10-05", "days": facts, "pages": pages}


# A document whose cities have no Ramadan page: test_ramadan.py has the pages.
NO_RAMADAN = {"sheet": None, "cities": [], "after": [], "without": []}


class CorrectClocksTest(unittest.TestCase):
    def assert_every_clock_right(self, c: dict) -> None:
        for lang, page in c["pages"].items():
            ds = page["digits"]
            for f, day in zip(c["days"], page["days"]):
                self.assertEqual([clock(e, ds) for e in f["epochs"]], day["times"], lang)
                self.assertEqual(clock(f["asrOther"], ds), day["asrOther"], lang)
                self.assertEqual(clock(f["endOfEating"], ds), day["endOfEating"], lang)
                if f["imsak"] is None:
                    self.assertIsNone(day["imsak"], lang)
                else:
                    self.assertEqual(clock(f["imsak"], ds), day["imsak"], lang)
                self.assertEqual([[clock(e, ds) for e in m] for m in f["members"]], day["members"], lang)

    def test_every_clock_of_a_day_is_corrected_not_the_six_alone(self):
        c = city(cautious=False, shift_hours=-1)
        self.assertTrue(timetables.correct_clocks(c))
        self.assert_every_clock_right(c)
        self.assertEqual(3600, c["days"][0]["offset"])
        self.assertEqual("UTC+1", c["pages"]["en"]["offset"])
        self.assertEqual("UTC+" + ARABIC_INDIC[1], c["pages"]["ar"]["offset"])

    def test_a_cautious_places_members_are_corrected_too(self):
        c = city(cautious=True, shift_hours=-1)
        self.assertTrue(timetables.correct_clocks(c))
        self.assert_every_clock_right(c)

    def test_a_detail_clock_alone_an_hour_off_is_found(self):
        c = city(cautious=True, shift_hours=0)
        f = c["days"][1]
        c["pages"]["en"]["days"][1]["members"][1][6] = clock(f["members"][1][6], WESTERN, -1)
        self.assertTrue(timetables.correct_clocks(c))
        self.assert_every_clock_right(c)

    def test_nothing_changes_where_the_generator_agrees(self):
        for cautious in (False, True):
            c = city(cautious=cautious, shift_hours=0)
            before = copy.deepcopy(c)
            self.assertFalse(timetables.correct_clocks(c))
            self.assertEqual(before, c)

    def test_the_same_minute_written_otherwise_in_a_detail_line_stops_the_build(self):
        c = city(cautious=False, shift_hours=0)
        day = c["pages"]["en"]["days"][0]
        day["endOfEating"] = "0" + day["endOfEating"]  # the hour padded: the same minute, another format
        with self.assertRaises(timetables.DataError):
            timetables.correct_clocks(c)


WORDS = {
    "percent": "{n}%", "alt": "No day before {authority}; {p0} same, {p1} one, {p2} two, {p3} more.",
    "none": "{n} days", "before": "before", "same": "same minute", "one": "{n} min", "two": "{n} min",
    "three": "{n} or more", "minute": "the \"minute\"",
}
SHARES = {"0": 0.4, "1": 0.3, "2": 0.2, "3+": 0.1}  # made up


class RulerTest(unittest.TestCase):
    def test_every_numeral_is_in_the_pages_digits(self):
        svg = timetables.ruler_svg(SHARES, True, WORDS, WESTERN)
        self.assertIsNone(re.search("[٠-٩]", svg))
        svg = timetables.ruler_svg(SHARES, True, WORDS, ARABIC_INDIC)
        text = "".join(re.findall(r">([^<]+)</text>", svg))
        self.assertIsNone(re.search("[0-9]", text))
        self.assertIn(ARABIC_INDIC[0] + " days", text)
        self.assertIn(ARABIC_INDIC[3] + " or more", text)

    def test_the_label_is_an_escaped_attribute(self):
        words = dict(WORDS, alt='A "quoted" {authority} & more; {p0} {p1} {p2} {p3}')
        svg = timetables.ruler_svg(SHARES, False, words, WESTERN)
        label = re.search(r'aria-label="([^"]*)"', svg).group(1)
        self.assertIn("&quot;quoted&quot;", label)
        self.assertIn("&amp;", label)

    def test_the_tallest_bars_figure_clears_the_authoritys_label(self):
        svg = timetables.ruler_svg({"0": 1.0}, False, WORDS, WESTERN)
        label_y = float(re.search(r'<text x="71" y="([\d.]+)"', svg).group(1))
        tallest = min(float(y) for y in re.findall(r'<rect x="[\d.]+" y="([\d.]+)" width="40"', svg))
        # The figure stands 4.5 above its bar and is 10.5 tall: its top must stay under the label's
        # line and the label's descenders (about a third of its size) with room to spare.
        self.assertGreaterEqual((tallest - 4.5 - 10.5) - (label_y + 10.5 / 3), 4)


# ---------------------------------------------------------------- a made-up page, one month or two

PRAYERS = ["Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"]
OCTOBER, NOVEMBER = (2026, 10), (2026, 11)
SLUG = "made-up-city"
SITE_LANGS = ("en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi")


def language(lang: str) -> dict:
    """A language's meta.json as build.py loads it."""
    with open(os.path.join(SITE, "pages", lang, "meta.json"), encoding="utf-8") as f:
        cfg = json.load(f)
    cfg["prefix"] = "" if lang == "en" else f"{lang}/"
    return cfg


def long_date(date: datetime.date) -> str:
    return f"{date.day} {date.strftime('%B %Y')}"


def made_up_document(months: list, today: str) -> dict:
    """The document of one made-up city in ZONE whose page shows `months`, (year, month) pairs —
    this month alone, or this month and next — built on `today`, in English. Every day has the
    same made-up instants in UTC (Fajr 4:07, Isha 18:44), and every clock is read from them on
    ZONE's clock, as the generator writes them."""
    zone = timetables._zone(ZONE)
    facts, days, month_facts, month_texts = [], [], [], []
    for year, month in months:
        first = datetime.date(year, month, 1)
        dates = [first + datetime.timedelta(days=n) for n in range(31) if (first + datetime.timedelta(days=n)).month == month]
        month_facts.append({"year": year, "month": month, "days": len(dates)})
        month_texts.append({"title": first.strftime("%B %Y"), "hijri": "Rabiʼ al-Thani – Jumada al-Ula 1448"})
        for date in dates:
            def utc(hour: int, minute: int) -> int:
                return int(datetime.datetime(date.year, date.month, date.day, hour, minute, tzinfo=UTC).timestamp())
            epochs = [utc(4, 7), utc(5, 51), utc(11, 52), utc(14, 38), utc(17, 19), utc(18, 44)]
            offset = int(datetime.datetime.fromtimestamp(epochs[2], tz=UTC).astimezone(zone).utcoffset().total_seconds())
            facts.append({"date": date.isoformat(), "friday": date.weekday() == 4, "offset": offset, "highLatitude": False,
                          "ramadanIsha": False, "epochs": epochs, "asrOther": utc(15, 21), "endOfEating": utc(3, 57),
                          "sunset": utc(17, 16), "imsak": None, "setByRule": [], "polar": False})
            days.append({"day": str(date.day), "weekday": date.strftime("%a"), "weekdayLong": date.strftime("%A"),
                         "date": long_date(date), "full": f"{date.strftime('%A')}, {long_date(date)}",
                         "hijri": f"{date.day} Jumada", "hijriLong": f"{date.day} Jumada al-Ula 1448",
                         "times": [clock(e, WESTERN) for e in epochs], "asrOther": clock(utc(15, 21), WESTERN),
                         "endOfEating": clock(utc(3, 57), WESTERN), "imsak": None, "setByRule": []})
    first_day = datetime.date(*months[0], 1)
    before = [int(datetime.datetime(first_day.year, first_day.month, 1, tzinfo=zone).utcoffset().total_seconds())]
    before += [f["offset"] for f in facts[:-1]]
    changes = [{"index": i, "date": days[i]["date"], "offset": timetables.offset_text(f["offset"], WESTERN)}
               for i, f in enumerate(facts) if f["offset"] != before[i]]
    i = [f["date"] for f in facts].index(today)
    built = datetime.date.fromisoformat(today)
    page = {
        "locale": "en-GB", "digits": WESTERN, "countdownDigits": WESTERN, "city": "Made-up City", "country": "United Kingdom",
        "method": "Made-up Authority", "madhab": "Standard", "otherSchool": "Hanafi", "members": [], "prayers": PRAYERS,
        "nextIn": [f"{p} in" for p in PRAYERS], "jumuah": "Jumuʿah", "qibla": "Qibla", "qiblaDetail": "119° · 4,000 km to Makkah",
        "bearing": "119°", "distance": "4,000", "offset": timetables.offset_text(facts[i]["offset"], WESTERN),
        "today": {"weekday": built.strftime("%A"), "full": days[i]["full"], "date": long_date(built), "hijri": days[i]["hijriLong"]},
        "highLatitude": [], "clockChanges": changes,
        "strings": {
            "whoseTitle": "Made-up Authority timetable", "notAffiliated": "Taqwa is not affiliated with Made-up Authority.",
            "checkedThrough": "Checked against Made-up Authority’s published timetable through 31 December 2026.",
            "whoPublishes": "Who publishes them", "whoPublishesBody": "Made-up Authority publishes the prayer times used in Made-up City.",
            "howReproduces": "How Taqwa reproduces them", "methodIntro": "The way Made-up Authority calculates.",
            "howChecked": "How it was checked", "statDaysValue": "365", "statDays": "days at one place",
            "statNever": "starts before Made-up Authority’s", "statNeverAny": "", "statMinutes": "2 min", "statAtMost": "at most after",
            "cautiousBody": "", "maghribGuard": "", "maghribGuardTemplate": "", "maghribNoSunsetTemplate": "", "whichDecides": "Which timetable decides each time today",
            "matchMosque": "Match my mosque", "setByRule": "Set by rule", "polarLine": "The sun does not rise or set here today.",
            "stopEating": "Stop eating by {time} today.",
        },
        "months": month_texts, "days": days,
    }
    city = {
        "slug": SLUG, "id": 1, "country": "GB", "region": "europe", "timeZone": ZONE, "latitude": 51.5, "longitude": -0.12,
        "languages": ["en"], "featured": [], "method": "made.up", "madhab": "STANDARD", "entryClass": "B", "measured": True,
        "unitId": None, "unitName": None,
        "proof": {"placeDays": 365, "places": 1, "ramadanDays": 30, "first": "2026-01-01", "through": "2026-12-31", "atMost": 2,
                  "fajrShares": {"0": 0.4, "1": 0.3, "2": 0.2, "3+": 0.1}, "cautious": False},
        "qibla": {"bearing": 119.2, "km": 4000.0}, "today": today, "months": month_facts,
        "nextUnchecked": None if len(months) > 1 else {"timetable": "made.up", "day": "2026-11-01"},
        "days": facts, "pages": {"en": page},
        # The generator names every city in all ten languages, page languages or not (made up: the same everywhere).
        "labels": {lang: {"city": "Made-up City", "country": "United Kingdom"} for lang in SITE_LANGS},
    }
    return {"generated": f"{today}T06:07:00Z", "prayersArabic": ["الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"],
            "regions": ["europe"], "cities": [city], "waiting": [], "held": [], "proof": {"published": []}, "ramadan": NO_RAMADAN}


def rendered(months: list, today: str) -> tuple:
    """The made-up city's English page body, and the Timetables it was rendered with."""
    data = timetables.Timetables({"en": language("en")}, made_up_document(months, today))
    return data.city_body(data.cities[0], "en"), data


def live(body: str) -> dict:
    return json.loads(re.search(r'<script type="application/json" id="tt-data">(.*?)</script>', body, re.S).group(1))


REL = f"prayer-times/{SLUG}/index.html"


class RepublishedCopyTest(unittest.TestCase):
    """A timetable whose tables were read from a republisher's copy says whose copy wherever the
    page says it was checked (finding F26 of the audit of 12 Nov 2026); one read at its source
    never names a copy."""

    LANGS = ("en", "ar", "bn", "fr", "id", "tr", "ur", "fa", "ms", "hi")
    COPY = "Made-up Mirror"

    def document(self, republisher) -> dict:
        document = made_up_document([NOVEMBER], "2026-11-13")
        city = document["cities"][0]
        city["republisher"] = republisher
        city["languages"] = list(self.LANGS)
        city["pages"] = {lang: city["pages"]["en"] for lang in self.LANGS}
        names = {lang: "Made-up Authority" for lang in self.LANGS}
        document["proof"] = {
            "entries": 1, "placeDays": 365, "heldOutDays": 0, "ramadanDays": 30, "earlyStarts": 0, "lateEnds": 0,
            "brokenStamps": 0, "tables": 12, "surveyCalendars": 0,
            "published": [{"entry": "made.up", "class": "B", "republisher": republisher, "placeDays": 365, "places": 1,
                           "first": "2026-01-01", "through": "2026-12-31", "atMost": 2, "names": names,
                           "throughText": {lang: "31 December 2026" for lang in self.LANGS}}],
            "republished": [{"entry": "made.up", "republisher": republisher, "names": names}] if republisher else [],
        }
        return document

    def pages(self, republisher) -> dict:
        """Per language: the city's body, its description as the page's head carries it, and the checks page."""
        langs = {lang: language(lang) for lang in self.LANGS}
        data = timetables.Timetables(langs, self.document(republisher))
        out = {}
        for lang in self.LANGS:
            written = {}
            data.build_city(data.cities[0], lang, "", lambda *a, **k: written.update(k), {l: "" for l in self.LANGS})
            out[lang] = (data.city_body(data.cities[0], lang), written["meta"]["description"], data.checks_body(lang))
        return out

    @staticmethod
    def between(lang, text):
        """[text] between two of the separators the made-up city's page in [lang] draws (Western digits)."""
        mark = timetables.line_sep(lang, WESTERN)
        return mark.strip(" ") + " " + text + mark.rstrip(" ")

    def test_every_language_names_the_copy_wherever_it_says_checked(self):
        for lang, (body, description, checks) in self.pages(self.COPY).items():
            t = language(lang)["timetable"]
            self.assertIn(self.COPY, description, lang)
            self.assertIn(timetables.fill(t["replays_copy"], authority="Made-up Authority", republisher=self.COPY), body, lang)
            self.assertIn(timetables.fill(t["reproduced_copy"], republisher=self.COPY), body, lang)
            self.assertNotIn(timetables.fill(t["replays"], authority="Made-up Authority"), body, lang)
            self.assertNotIn(self.between(lang, timetables.esc(t["reproduced"])), body, lang)
            self.assertIn(timetables.fill(t["checks_copy_note"], republisher=self.COPY), checks, lang)
            self.assertIn(timetables.fill(t["checks_gate_copy"], authority="Made-up Authority", republisher=self.COPY), checks, lang)

    def test_a_timetable_read_at_its_source_names_no_copy(self):
        for lang, (body, description, checks) in self.pages(None).items():
            t = language(lang)["timetable"]
            for text in (body, description, checks):
                self.assertNotIn(self.COPY, text, lang)
            self.assertIn(timetables.fill(t["replays"], authority="Made-up Authority"), body, lang)
            self.assertIn(self.between(lang, timetables.esc(t["reproduced"])), body, lang)

    def test_every_copy_sentence_names_the_republisher_in_every_language(self):
        for lang in self.LANGS:
            t = language(lang)["timetable"]
            for key in ("replays_copy", "description_checked_copy", "reproduced_copy", "checks_copy_note", "checks_gate_copy"):
                self.assertIn("{republisher}", t[key], f"{lang} {key}")


class PartlyRepublishedCopyTest(RepublishedCopyTest):
    """Ruling R276 (the second audit's G7): where only some of a place's tables were a republisher's copy, the rest the
    authority's own (JAKIM's mirrored years), every sentence that says it was checked says "partly" and names whose."""

    def document(self, partly) -> dict:
        document = super().document(None)
        document["cities"][0]["partlyRepublisher"] = partly
        document["proof"]["published"][0]["partlyRepublisher"] = partly
        document["proof"]["partlyRepublished"] = [{"entry": "made.up", "republisher": partly,
                                                   "names": document["proof"]["published"][0]["names"]}] if partly else []
        return document

    def test_every_language_names_the_copy_wherever_it_says_checked(self):
        for lang, (body, description, checks) in self.pages(self.COPY).items():
            t = language(lang)["timetable"]
            self.assertIn(self.COPY, description, lang)
            self.assertIn(timetables.fill(t["replays_part"], authority="Made-up Authority", republisher=self.COPY), body, lang)
            self.assertIn(timetables.fill(t["reproduced_part"], republisher=self.COPY), body, lang)
            self.assertNotIn(timetables.fill(t["replays"], authority="Made-up Authority"), body, lang)
            self.assertIn(timetables.fill(t["checks_part_note"], republisher=self.COPY), checks, lang)
            self.assertIn(timetables.fill(t["checks_gate_part"], authority="Made-up Authority", republisher=self.COPY), checks, lang)

    def test_every_copy_sentence_names_the_republisher_in_every_language(self):
        for lang in self.LANGS:
            t = language(lang)["timetable"]
            for key in ("replays_part", "description_checked_part", "reproduced_part", "checks_part_note", "checks_gate_part"):
                self.assertIn("{republisher}", t[key], f"{lang} {key}")


class PrintJobNameTest(unittest.TestCase):
    """A page's name in a print queue is its title. Android's own print service sends the first 64 bytes of it and does not
    ask where a letter ends; a letter cut in two is no text any more, and a printer refuses the whole job (seen on 26 December
    2026: an HP Smart Tank printed no Arabic and no Urdu Ramadan page)."""

    NBSP = chr(0xA0)

    def sent(self, title: str) -> str:
        """The name as Android sends it; an error where a letter is cut."""
        return title.encode()[:64].decode()

    def is_the_same_to_read(self, title: str) -> None:
        self.assertEqual(title, timetables.print_title(title).replace(self.NBSP, " "))

    def test_no_letter_is_cut_in_two(self):
        for title in ("إمساكية رمضان ٢٠٢٧ في مكة المكرمة: مواقيت السحور والإفطار | تقوى",
                      "رمضان کیلنڈر 2027، مکہ مکرمہ: سحری اور افطار کے اوقات · تقویٰ",
                      "জাকার্তা রমজানের সময়সূচি ২০২৭: সেহরি ও ইফতারের সময় · তাকওয়া",
                      "मदीना रमज़ान 2027 की समय-सारणी: सहरी और इफ़्तार का समय · तक़वा"):
            with self.assertRaises(UnicodeDecodeError, msg="an example that is cut whole proves nothing: " + title):
                self.sent(title)
            self.sent(timetables.print_title(title))
            self.is_the_same_to_read(title)

    def test_wherever_the_cut_falls(self):
        for letter in ("م", "ক", "’"):
            for before in range(40):
                title = "a " * 3 + "b" * before + " " + letter * 60
                self.sent(timetables.print_title(title))
                self.is_the_same_to_read(title)

    def test_a_title_that_is_sent_whole_stays_as_it_is(self):
        for title in ("Ramadan timetable 2027 Makkah: suhoor and iftar times · Taqwa", "تقوى", "",
                      "جدول اوقات رمضان ۲۰۲۷ در مکه: وقت سحری و افطار | تقوا"):
            self.assertEqual(title, timetables.print_title(title))

    def test_a_title_without_a_space_stays_as_it_is(self):
        self.assertEqual("a" + "م" * 60, timetables.print_title("a" + "م" * 60))

    @unittest.skipIf(importlib.util.find_spec("markdown") is None, "site/build.py needs the markdown package")
    def test_a_page_is_written_with_a_title_that_can_be_sent(self):
        import build
        langs = build.load_languages()
        title = "إمساكية رمضان ٢٠٢٧ في مكة المكرمة: مواقيت السحور والإفطار | تقوى"
        where = {lang: langs[lang]["prefix"] + "made-up/" for lang in langs}
        build.asset_versions.cache_clear()
        self.addCleanup(build.asset_versions.cache_clear)
        with tempfile.TemporaryDirectory() as out, unittest.mock.patch.object(build, "OUT", out), unittest.mock.patch.object(build, "SITEMAP", []):
            with open(os.path.join(SITE, "templates", "base.html"), encoding="utf-8") as f:
                build.write_page(langs, "ar", f.read(), out_dir=where["ar"], body="", twins=where, picker=where,
                                 meta={"title": title, "og_title": title, "description": title})
            with open(os.path.join(out, where["ar"], "index.html"), encoding="utf-8") as f:
                written = html.unescape(re.search(r"<title>(.*?)</title>", f.read()).group(1))
        self.sent(written)
        self.assertEqual(title, written.replace(self.NBSP, " "))


class LineSeparatorTest(unittest.TestCase):
    """The site's copy of the app's LineSeparator (line_sep): the same table as the app's own test
    (widgetcore LineSeparatorTest), and a city page that puts it where the app does, on the Qibla
    line and in the data the page script rewrites its lines with, by its digits: Arabic in
    Arabic-Indic digits takes the bar, Arabic in Western digits (a Moroccan page) the dot."""

    EXTENDED = "".join(chr(0x6F0 + n) for n in range(10))
    BENGALI = "".join(chr(0x9E6 + n) for n in range(10))

    def test_the_table_is_the_apps(self):
        bar, dot = timetables.BAR, timetables.DOT
        self.assertEqual(" " + chr(0xB7) + " ", dot)
        self.assertEqual(chr(0xA0) + "| ", bar)
        cases = [
            ("fa", self.EXTENDED, bar), ("fa", WESTERN, bar),
            ("ar", WESTERN, dot), ("ar", ARABIC_INDIC, bar),
            ("ur", WESTERN, dot), ("ur", self.EXTENDED, bar), ("ur", ARABIC_INDIC, bar),
            ("en", WESTERN, dot), ("en", ARABIC_INDIC, dot), ("bn", self.BENGALI, dot),
            ("ms", WESTERN, dot), ("hi", WESTERN, dot), ("fr", WESTERN, dot), ("tr", WESTERN, dot), ("id", WESTERN, dot),
        ]
        for lang, digit_set, want in cases:
            self.assertEqual(want, timetables.line_sep(lang, digit_set), (lang, digit_set[:1]))

    def arabic_page(self, digit_set: str) -> tuple:
        """The made-up city's Arabic body and live data, its page drawn in [digit_set]."""
        document = made_up_document([NOVEMBER], "2026-11-13")
        city = document["cities"][0]
        city["languages"] = ["en", "ar"]
        page = copy.deepcopy(city["pages"]["en"])
        page["digits"] = digit_set
        page["countdownDigits"] = digit_set
        # The clocks in the page's digits, as the generator writes them.
        to_digits = str.maketrans(WESTERN, digit_set)
        for day in page["days"]:
            day["times"] = [t.translate(to_digits) for t in day["times"]]
            day["asrOther"] = day["asrOther"].translate(to_digits)
            day["endOfEating"] = day["endOfEating"].translate(to_digits)
        city["pages"]["ar"] = page
        data = timetables.Timetables({"en": language("en"), "ar": language("ar")}, document)
        body = data.city_body(data.cities[0], "ar")
        return body, live(body)

    def marks(self, body: str, mark: str):
        """The city line, the Qibla line and the source line each hold [mark] between their parts."""
        self.assertIn('</span>' + mark + '<span data-tt="full">', body)
        self.assertRegex(body, "<b>Qibla [^<]*</b>" + re.escape(mark))
        self.assertIn("<b>Made-up Authority timetable</b>" + mark, body)

    def test_an_arabic_page_in_arabic_indic_digits_takes_the_bar(self):
        body, data = self.arabic_page(ARABIC_INDIC)
        self.assertEqual(timetables.BAR, data["sep"])
        self.marks(body, timetables.BAR)

    def test_an_arabic_page_in_western_digits_keeps_the_dot(self):
        body, data = self.arabic_page(WESTERN)
        self.assertEqual(timetables.DOT, data["sep"])
        self.marks(body, timetables.DOT)
        self.assertNotIn(timetables.BAR, body)


class OneMonthPageTest(unittest.TestCase):
    """Ruling R116: a page shows this month alone until every day of the next is checked."""

    def test_a_one_month_page_has_one_month_and_nothing_of_a_second(self):
        body, data = rendered([OCTOBER], "2026-10-29")
        t = data.langs["en"]["timetable"]
        self.assertEqual(1, body.count('<table class="tt"'))
        self.assertEqual(1, body.count('<section class="month"'))
        self.assertEqual(['m-2026-10'], re.findall(r'<button type="button" class="[^"]*\bprint\b[^"]*" data-month="(m-[\d-]+)"', body))
        self.assertNotIn("m-2026-11", body)
        self.assertNotIn("November", body)
        self.assertEqual(31, len(re.findall(r'<tr data-i="\d+"', body)))
        # The clock change of 25 October is on a day shown: its note stands under the one month.
        self.assertEqual(1, body.count(timetables.fill(t["clock_change"], date="25 October 2026", offset="UTC")))
        # The "none set by rule" sentence speaks for this month alone, not "this month or next".
        self.assertIn(timetables.fill(t["note_no_rule_month"]), body)
        self.assertNotIn(timetables.fill(t["note_no_rule"]), body)

    def test_a_two_month_page_keeps_both_months_and_its_sentence(self):
        body, data = rendered([OCTOBER, NOVEMBER], "2026-10-29")
        t = data.langs["en"]["timetable"]
        self.assertEqual(2, body.count('<table class="tt"'))
        self.assertEqual(61, len(re.findall(r'<tr data-i="\d+"', body)))
        self.assertIn(timetables.fill(t["note_no_rule"]), body)
        self.assertNotIn(timetables.fill(t["note_no_rule_month"]), body)

    def test_every_language_says_the_one_month_sentence(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertTrue(t["note_no_rule_month"], lang)
            self.assertNotEqual(t["note_no_rule"], t["note_no_rule_month"], lang)

    def test_the_live_data_is_the_days_shown_with_the_last_days_leaf(self):
        body, _ = rendered([OCTOBER], "2026-10-29")
        data = live(body)
        self.assertEqual([f"2026-10-{d:02d}" for d in range(1, 32)], [d["d"] for d in data["days"]])
        self.assertEqual(31, data["first"])  # the fold reaches the whole month
        self.assertEqual({"w": "Saturday", "n": "31", "m": "October 2026"}, data["end"])
        two = live(rendered([OCTOBER, NOVEMBER], "2026-10-29")[0])
        self.assertEqual(31, two["first"])
        self.assertEqual({"w": "Monday", "n": "30", "m": "November 2026"}, two["end"])

    def test_every_hijri_date_is_the_documents_word_for_word(self):
        # A country's first day of Ramadan noted by hand moves them in the document (spec §13.3): the page's head, its table, which
        # is what it prints, and the dates its script shows on a later day must all move with it, so none is worked out here.
        document = made_up_document([(2026, 10), (2026, 11)], "2026-10-05")
        page = document["cities"][0]["pages"]["en"]
        for i, day in enumerate(page["days"]):
            day["hijri"], day["hijriLong"] = f"label {i}", f"long label {i}"
        page["months"][0]["hijri"], page["months"][1]["hijri"], page["today"]["hijri"] = "first head", "second head", "long label 4"
        tables = timetables.Timetables({"en": language("en")}, document)
        body = tables.city_body(document["cities"][0], "en")
        self.assertIn('<span data-tt="hijri">long label 4</span>', body)
        self.assertEqual(re.findall(r'<td class="h">([^<]*)</td>', body), [f"label {i}" for i in range(61)])
        self.assertEqual([d["hijri"] for d in live(body)["days"]], [f"long label {i}" for i in range(61)])
        self.assertEqual(re.findall(r'<div class="month-head"><div><h2[^>]*>[^<]*</h2><p>([^<]*)</p>', body), ["first head", "second head"])
        with open(os.path.join(SITE, "assets", "timetable.js"), encoding="utf-8") as f:
            self.assertNotIn("islamic", f.read())  # Intl's Hijri calendars

    def test_check_page_accepts_one_month_or_two_as_the_document_gives(self):
        for months in ([OCTOBER], [OCTOBER, NOVEMBER]):
            body, data = rendered(months, "2026-10-29")
            self.assertEqual([], timetables.check_page(REL, body, data), months)

    def test_check_page_refuses_a_page_whose_months_are_not_the_documents(self):
        one, one_data = rendered([OCTOBER], "2026-10-29")
        two, two_data = rendered([OCTOBER, NOVEMBER], "2026-10-29")
        problems = timetables.check_page(REL, two, one_data)  # a second table the document does not give
        self.assertTrue(any("2 month tables, not 1" in p for p in problems), problems)
        problems = timetables.check_page(REL, one, two_data)  # a month missing
        self.assertTrue(any("1 month tables, not 2" in p for p in problems), problems)
        emptied = re.sub(r'(<table class="tt" data-month="0">.*?<tbody>).*?(</tbody>)', r"\1\2", one, flags=re.S)
        problems = timetables.check_page(REL, emptied, one_data)  # an empty table
        self.assertTrue(any("0 rows for 31 days" in p for p in problems), problems)


# ---------------------------------------------------------------- a made-up cautious page: the far-north guard

COUNCIL, DIRECTORATE, MISSION = "Made-up Council", "Made-up Directorate", "Made-up Mission"
# The app's guard sentence (ruling R155) as the generator hands it over, unfilled: %1$s the member
# followed, %2$s the members whose own Maghrib, set by a far-north rule, is later. Made up here; the
# page takes whatever the app's strings say.
GUARD_T = ("Maghrib is the exception today: it follows %1$s rather than the later Maghrib of %2$s, "
           "set by a far-north rule instead of the sun.")
# The guard days of the made-up October: each held member's (Maghrib from the sun, own Maghrib its
# far-north rule holds), in UTC (London is on UTC from the 25th). On the 29th the Mission's held
# Maghrib is the latest member's own, so a page that fell back to the latest own Maghrib would
# name the Mission, not the Directorate whose Maghrib from the sun is the one shown.
GUARD_DAYS = {29: {1: ((17, 21), (17, 40)), 2: ((17, 15), (17, 50))}, 31: {1: ((17, 17), (17, 40))}}
# The app's second guard sentence, for a day the real sun does not set at the place: no member's
# Maghrib counts as from the sun, and only the most-followed member's own stands. Made up here too.
NO_SUN_T = "Maghrib is the exception today, as there is no sunset here: it follows %1$s rather than the later Maghrib of %2$s."
# The made-up October's day without a sunset: the Directorate's own Maghrib, set by its polar rule.
NO_SUNSET_DAYS = {27: {1: (17, 40)}}


def guard_sentence(followed: str, later: str, template: str = GUARD_T) -> str:
    return template.replace("%1$s", followed).replace("%2$s", later)


def made_up_cautious_document(today: str) -> dict:
    """The made-up city's October as a cautious place, built on `today`: the most-followed Made-up
    Council, whose own times are the ones shown, the Made-up Directorate two minutes before it at
    every start (after it at sunrise) and the Made-up Mission one minute before it, each with its
    own Maghrib from the sun — except on GUARD_DAYS, where a far-north rule holds a member's own
    Maghrib later and the guard sets that aside (ruling R155): on the 29th the Directorate's
    Maghrib from the sun, 17:21, is the latest and is shown, while its own is 17:40 and the
    Mission's 17:50; on the 31st the Directorate's from the sun is 17:17 and the Council's own
    17:19 stands. On NO_SUNSET_DAYS (the 27th) the real sun does not set: no member's Maghrib
    counts from the sun, the Council's own stands and the Directorate's polar 17:40 is later."""
    doc = made_up_document([OCTOBER], today)
    city = doc["cities"][0]
    city["entryClass"] = "C"
    city["proof"]["cautious"] = True
    page = city["pages"]["en"]
    page["members"] = [COUNCIL, DIRECTORATE, MISSION]
    built = int(today[-2:])
    for facts, day in zip(city["days"], page["days"]):
        date = datetime.date.fromisoformat(facts["date"])
        epochs = facts["epochs"]
        council = epochs + [facts["endOfEating"]]
        members = [council] + [[e + (step if p == timetables.SUNRISE else -step) for p, e in enumerate(epochs)]
                               + [facts["endOfEating"]] for step in (120, 60)]
        by_sun = [member[timetables.MAGHRIB] for member in members]
        guard = date.day in GUARD_DAYS or date.day in NO_SUNSET_DAYS
        sun_sets = date.day not in NO_SUNSET_DAYS
        if date.day in GUARD_DAYS:
            for k, ((sun_h, sun_m), (own_h, own_m)) in GUARD_DAYS[date.day].items():
                by_sun[k] = at(10, date.day, sun_h, sun_m)
                members[k][timetables.MAGHRIB] = at(10, date.day, own_h, own_m)
            epochs[timetables.MAGHRIB] = max(by_sun)
            day["times"][timetables.MAGHRIB] = clock(epochs[timetables.MAGHRIB], WESTERN)
        if not sun_sets:
            by_sun = [None for _ in members]
            for k, (own_h, own_m) in NO_SUNSET_DAYS[date.day].items():
                members[k][timetables.MAGHRIB] = at(10, date.day, own_h, own_m)
        facts.update(members=members, maghribBySun=by_sun, guard=guard, sunSets=sun_sets)
        day["members"] = [[clock(e, WESTERN) for e in member] for member in facts["members"]]
    followed, later = (DIRECTORATE, f"{DIRECTORATE}, {MISSION}") if built == 29 else (COUNCIL, DIRECTORATE)
    sentence = ""
    if built in GUARD_DAYS:
        sentence = guard_sentence(followed, later)
    elif built in NO_SUNSET_DAYS:
        sentence = guard_sentence(COUNCIL, DIRECTORATE, NO_SUN_T)
    page["strings"].update(
        cautiousBody="Mosques in Made-up City follow different timetables in good faith, and none is followed by most.",
        statNeverAny="starts before the timetable that decides it", maghribGuardTemplate=GUARD_T,
        maghribNoSunsetTemplate=NO_SUN_T, maghribGuard=sentence,
    )
    return doc


def rendered_cautious(today: str) -> tuple:
    data = timetables.Timetables({"en": language("en")}, made_up_cautious_document(today))
    return data.city_body(data.cities[0], "en"), data


def guard_paragraph(html: str) -> tuple:
    """The guard's paragraph: whether it is shown, and its words."""
    found = re.search(r'<p class="guard" data-tt="guard"( hidden(?:="[^"]*")?)?>([^<]*)</p>', html)
    return found.group(1) is None, found.group(2)


def maghrib_row(html: str) -> tuple:
    """Which timetable decides Maghrib: the time shown, the deciding chips, the others' chips."""
    row = re.search(r'<li data-p="4"><span class="pn">.*?</li>', html, re.S).group(0)
    return (re.search(r'<span class="shown">([^<]*)<', row).group(1), re.findall(r'<b class="chip on">([^<]*)</b>', row),
            re.findall(r'<span class="chip">([^<]*)</span>', row))


class CautiousGuardTest(unittest.TestCase):
    """Ruling R155 on a cautious page, as the app's About shows it: Maghrib is the latest any
    timetable gives from the sun, so a member whose far-north rule holds its own Maghrib later
    can decide it by its Maghrib from the sun, and on such a day the guard's sentence says that a
    later Maghrib was set aside. There is no cap any more."""

    def test_on_a_guard_day_the_sentence_stands_and_the_sun_time_decides(self):
        body, data = rendered_cautious("2026-10-29")
        self.assertEqual((True, guard_sentence(DIRECTORATE, f"{DIRECTORATE}, {MISSION}")), guard_paragraph(body))
        # 17:21 is the Directorate's Maghrib from the sun, not its own (17:40): it decides all the
        # same, and the Mission, whose own is the latest, does not.
        self.assertEqual(("17:21", [DIRECTORATE], [f"{COUNCIL} 17:19", f"{MISSION} 17:50"]), maghrib_row(body))
        self.assertEqual([], timetables.check_page(REL, body, data))

    def test_where_the_most_followeds_own_maghrib_is_shown_it_decides(self):
        body, _ = rendered_cautious("2026-10-31")
        self.assertEqual((True, guard_sentence(COUNCIL, DIRECTORATE)), guard_paragraph(body))
        self.assertEqual(("17:19", [COUNCIL], [f"{DIRECTORATE} 17:40", f"{MISSION} 17:18"]), maghrib_row(body))

    def test_on_a_day_without_a_sunset_the_second_sentence_stands_and_the_most_followed_decides(self):
        body, data = rendered_cautious("2026-10-27")
        self.assertEqual((True, guard_sentence(COUNCIL, DIRECTORATE, NO_SUN_T)), guard_paragraph(body))
        shown, deciding, others = maghrib_row(body)
        self.assertEqual(([COUNCIL], f"{DIRECTORATE} 17:40"), (deciding, others[0]))
        self.assertEqual([], timetables.check_page(REL, body, data))

    def test_on_any_other_day_nothing_is_said_and_the_latest_decides(self):
        body, data = rendered_cautious("2026-10-28")
        self.assertEqual((False, ""), guard_paragraph(body))
        self.assertEqual(("17:19", [COUNCIL], [f"{DIRECTORATE} 17:17", f"{MISSION} 17:18"]), maghrib_row(body))
        self.assertNotIn("cap", re.findall(r'data-tt="(\w+)"', body))
        self.assertEqual([], timetables.check_page(REL, body, data))

    def test_deciders_match_a_members_maghrib_from_the_sun_and_nothing_else(self):
        doc = made_up_cautious_document("2026-10-28")
        days = doc["cities"][0]["days"]
        self.assertEqual([1], timetables.deciders(days[28], timetables.MAGHRIB))  # the 29th
        self.assertEqual([0], timetables.deciders(days[30], timetables.MAGHRIB))  # the 31st
        # A sun time equal to another prayer's shown instant decides nothing but Maghrib.
        day = copy.deepcopy(days[27])
        day["maghribBySun"] = [None, day["epochs"][timetables.ISHA], None]
        self.assertEqual([0], timetables.deciders(day, timetables.ISHA))
        self.assertEqual([0], timetables.deciders(day, timetables.MAGHRIB))

    def test_the_live_data_carries_the_guard_and_each_members_maghrib_from_the_sun(self):
        body, _ = rendered_cautious("2026-10-28")
        data = live(body)
        guard_days = set(GUARD_DAYS) | set(NO_SUNSET_DAYS)
        self.assertEqual([1 if d in guard_days else 0 for d in range(1, 32)], [day["g"] for day in data["days"]])
        self.assertEqual([0 if d in NO_SUNSET_DAYS else 1 for d in range(1, 32)], [day["ss"] for day in data["days"]])
        # "s" stays the day's sunset epoch on a cautious page, as on every page: the page script ends Asr at it.
        doc = made_up_cautious_document("2026-10-28")
        self.assertEqual([facts["sunset"] for facts in doc["cities"][0]["days"]], [day["s"] for day in data["days"]])
        self.assertEqual([at(10, 29, 17, 19), at(10, 29, 17, 21), at(10, 29, 17, 15)], data["days"][28]["ms"])
        self.assertEqual([None, None, None], data["days"][26]["ms"])
        self.assertEqual(GUARD_T, data["guardT"])
        self.assertEqual(NO_SUN_T, data["guardNoSunT"])
        self.assertEqual("", data["guardText"])
        self.assertFalse({"cap", "capT", "capText"} & (set(data) | set(data["days"][0])))


class FrenchElisionTest(unittest.TestCase):
    """French writes "de" as "d’" before a vowel: "chaque jour d’octobre", "Près d’Anvers"."""

    FRENCH_MONTHS = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre",
                     "novembre", "décembre"]

    def page(self, city: str, month: str) -> dict:
        """The made-up city's French page, named `city`, showing `month`, beside a neighbour across
        a border (so "Près de …" has cities to list): its meta and body as write_page gets them."""
        doc = made_up_document([OCTOBER], "2026-10-29")
        here = doc["cities"][0]
        page = here["pages"].pop("en")
        here["pages"] = {"fr": dict(page, city=city, months=[dict(m, title=month) for m in page["months"]])}
        here["languages"] = ["fr"]
        neighbour = copy.deepcopy(here)
        neighbour.update(slug="made-up-town", country="NL")
        neighbour["pages"]["fr"]["city"] = "Utrecht"
        doc["cities"].append(neighbour)
        data = timetables.Timetables({"fr": language("fr")}, doc)
        written = {}
        data.build_city(data.cities[0], "fr", "", lambda *_, **page: written.update(page), {"fr": "fr/prayer-times/x/"})
        return written

    def test_de_is_elided_before_a_vowel_and_nowhere_else(self):
        for written, said in (("chaque jour de octobre 2026", "chaque jour d’octobre 2026"),
                              ("chaque jour de août", "chaque jour d’août"), ("De avril", "D’avril"),
                              ("Près de Anvers", "Près d’Anvers"), ("Près de Île-de-France", "Près d’Île-de-France"),
                              ("chaque jour de novembre", "chaque jour de novembre"), ("Près de Hambourg", "Près de Hambourg"),
                              ("Près de Yaoundé", "Près de Yaoundé"), ("Les horaires de 41 villes", "Les horaires de 41 villes"),
                              ("le monde entier", "le monde entier"), ("Près de Le Caire", "Près du Caire"), ("De Les Lilas", "Des Lilas"), ("Moscou de Octobre", "Moscou d’Octobre")):
            self.assertEqual(said, timetables.elide("fr", written))
        self.assertEqual("de octobre", timetables.elide("en", "de octobre"))  # French alone

    def test_a_city_whose_name_begins_with_an_article_takes_it_after_a_and_de(self):
        """The app's own rule (French.kt) for "à", and the same one for "de": "au Caire", "près du Caire"."""
        for city, at, near in (("Le Caire", "au Caire", "du Caire"), ("Le Cap", "au Cap", "du Cap"), ("Les Lilas", "aux Lilas", "des Lilas"),
                               ("La Mecque", "à La Mecque", "de La Mecque"), ("Leeds", "à Leeds", "de Leeds"), ("Lens", "à Lens", "de Lens")):
            page = self.page(city, "octobre 2026")
            for said in (page["meta"]["title"], page["meta"]["og_title"], page["meta"]["description"], page["body"]):
                self.assertIn(f"{at}", said, city)
                self.assertNotRegex(said, r"\b([àÀ]|[dD]e) Les? ")
            self.assertIn(f"<h2>Près {near}</h2>", page["body"])
            self.assertEqual(f"{at[0].upper()}{at[1:]}, les", timetables.plain("À {city}, les", city=city))
        self.assertEqual("Taqwa calcule pour Le Caire", timetables.fill("Taqwa calcule pour {city}", city="Le Caire"))
        for lang in set(SITE_LANGS) - {"fr"}:  # no other language has the word before a name, so none can be touched
            self.assertNotRegex(json.dumps(language(lang), ensure_ascii=False), r"[àÀ] \{")

    def test_every_month_after_de_in_the_description(self):
        for month in self.FRENCH_MONTHS:
            description = self.page("Paris", f"{month} 2026")["meta"]["description"]
            elided = month[0] in "aeiouéèêâ"
            self.assertIn(f"chaque jour {'d’' if elided else 'de '}{month} 2026", description)
        self.assertEqual(["avril", "août", "octobre"], [m for m in self.FRENCH_MONTHS if m[0] in "aeiouéèêâ"])

    def test_near_a_city_whose_name_begins_with_a_vowel(self):
        self.assertIn("<h2>Près d’Anvers</h2>", self.page("Anvers", "octobre 2026")["body"])
        self.assertIn("<h2>Près de Bruxelles</h2>", self.page("Bruxelles", "octobre 2026")["body"])

    def test_every_french_sentence_with_a_word_after_de_is_one_the_pages_elide(self):
        numbers = {"count", "calendars"}  # "de 41 villes": a number never elides

        def sentences(node, key=""):
            if isinstance(node, dict):
                for k, v in node.items():
                    yield from sentences(v, k)
            elif isinstance(node, str):
                yield key, node

        words = {key for key, text in sentences(language("fr"))
                 if set(re.findall(r"\b[Dd]e \{(\w+)\}", text)) - numbers}
        # A new one: put it through timetables.elide where it is filled, and add it to ELIDED.
        self.assertEqual(set(timetables.ELIDED), words)


# ---------------------------------------------------------------- every index reaches every city

COUNTRIES = {"SA": {"en": "Saudi Arabia", "ar": "السعودية", "fr": "Arabie saoudite"},
             "GB": {"en": "United Kingdom", "ar": "المملكة المتحدة", "fr": "Royaume-Uni"},
             "NL": {"en": "Netherlands", "ar": "هولندا", "fr": "Pays-Bas"}}


def index_document() -> dict:
    """Four made-up cities on the made-up city's days, for the indexes and the checks page (the owner's decision of
    25 November 2026: every index lists every city, those with no page in its language under "Other cities, in
    English", linked to their English pages). In the document's order: Made-up City and Made-up Town in the United
    Kingdom, in English and French, and in English alone; Made-up Port in the Netherlands, in English alone; and last
    Made-up Oasis in Saudi Arabia, with pages in English and Arabic, though its region comes first, so an index is
    seen to take the regions' order and not the document's. The generator's labels name each in some languages
    besides its pages' and in none of the others, where its English name stands in; no city has a Bengali page."""
    doc = made_up_document([NOVEMBER], "2026-11-13")
    doc["regions"] = ["middle-east", "europe"]
    base = doc["cities"][0]

    def city(slug: str, code: str, region: str, names: dict, pages: list) -> dict:
        made = copy.deepcopy(base)
        made.update(slug=slug, country=code, region=region, languages=pages, featured=pages)
        made["labels"] = {lang: {"city": names.get(lang), "country": COUNTRIES[code].get(lang, COUNTRIES[code]["en"])}
                          for lang in SITE_LANGS}
        made["pages"] = {lang: dict(copy.deepcopy(base["pages"]["en"]), city=names[lang], country=COUNTRIES[code][lang])
                         for lang in pages}
        return made

    doc["cities"] = [
        city("made-up-city", "GB", "europe", {"en": "Made-up City", "ar": "المدينة المخترعة", "fr": "Ville inventée"}, ["en", "fr"]),
        city("made-up-town", "GB", "europe", {"en": "Made-up Town", "fr": "Bourg inventé"}, ["en"]),
        city("made-up-port", "NL", "europe", {"en": "Made-up Port", "ar": "الميناء المخترع"}, ["en"]),
        city("made-up-oasis", "SA", "middle-east", {"en": "Made-up Oasis", "ar": "الواحة المخترعة", "fr": "Oasis inventée"}, ["en", "ar"]),
    ]
    doc["proof"] = {
        "entries": 1, "placeDays": 365, "heldOutDays": 0, "ramadanDays": 30, "earlyStarts": 0, "lateEnds": 0, "brokenStamps": 0,
        "tables": 12, "surveyCalendars": 0, "republished": [], "partlyRepublished": [],
        "published": [{"entry": "made.up", "class": "B", "placeDays": 365, "places": 4, "first": "2026-01-01", "through": "2026-12-31",
                       "atMost": 2, "names": {lang: "Made-up Authority" for lang in SITE_LANGS},
                       "throughText": {lang: "31 December 2026" for lang in SITE_LANGS}}],
    }
    return doc


def index_data() -> timetables.Timetables:
    return timetables.Timetables({lang: language(lang) for lang in ("en", "ar", "fr", "bn", "fa")}, index_document())


def others_of(body: str):
    """The index's section of the other cities, or None."""
    found = re.search(r'<section class="region others" id="others">(.*?)</section>', body, re.S)
    return found.group(1) if found else None


def links_in(markup: str) -> dict:
    """Each link's city, as (address, attributes, words), by the slug its address ends in."""
    return {href.rstrip("/").rsplit("/", 1)[-1]: (href, attrs, text)
            for href, attrs, text in re.findall(r'<a href="([^"]*)"([^>]*)>([^<]*)</a>', markup)}


class EveryCityIndexTest(unittest.TestCase):
    """Every language's index lists every published city: its own pages by region and country, then "Other cities,
    in English", each city with no page in that language by country, linked to its English page; the checks page
    links such a city the same way, and the index's and the home section's counts are every city's."""

    def setUp(self):
        self.data = index_data()

    def test_the_section_lists_exactly_the_cities_without_a_page_in_the_language(self):
        for lang, own, others in (("fr", ["made-up-city"], ["made-up-oasis", "made-up-town", "made-up-port"]),
                                  ("ar", ["made-up-oasis"], ["made-up-city", "made-up-town", "made-up-port"]),
                                  ("bn", [], ["made-up-oasis", "made-up-city", "made-up-town", "made-up-port"])):
            body = self.data.index_body(lang)
            section = others_of(body)
            self.assertIsNotNone(section, lang)
            self.assertEqual(others, list(links_in(section)), lang)
            self.assertEqual(own, re.findall(r'<a href="([\w-]+)/" data-k=', body.replace(section, "")), lang)

    def test_it_follows_the_regions_with_its_heading_and_note_and_their_classes(self):
        body = self.data.index_body("fr")
        t = self.data.langs["fr"]["timetable"]
        head = re.search(r'<section class="region others" id="others"><h2 class="label">([^<]*)</h2>'
                         r'<p class="others-note">([^<]*)</p><div class="countries">', body)
        self.assertEqual((t["index_others"], t["index_others_note"]), head.groups())
        self.assertLess(body.rindex('<section class="region" id="r-'), body.index('class="region others"'))
        self.assertLess(body.index('class="region others"'), body.index('class="no-match"'))
        # The filter's classes: countries in .country, cities in ul.cities, each link with its keys.
        section = others_of(body)
        self.assertEqual(3, len(re.findall(r'<div class="country" id="o-[a-z]+"><h3>[^<]+</h3><ul class="cities"><li><a ', section)))
        self.assertTrue(all('data-k="' in attrs for _, attrs, _ in links_in(section).values()))

    def test_its_countries_take_the_regions_order_not_the_documents(self):
        # The document lists Made-up Oasis last, yet the Middle East is the first region: the section follows the
        # regions, and inside a region the order its countries first appear in, as the regions above it do.
        self.assertEqual(["made-up-city", "made-up-town", "made-up-port", "made-up-oasis"], [c["slug"] for c in self.data.cities])
        self.assertEqual(["middle-east", "europe"], self.data.doc["regions"])
        bn = others_of(self.data.index_body("bn"))
        self.assertEqual(["o-sa", "o-gb", "o-nl"], re.findall(r'<div class="country" id="([^"]+)">', bn))
        self.assertEqual(["made-up-oasis", "made-up-city", "made-up-town", "made-up-port"], list(links_in(bn)))
        self.assertEqual(["Arabie saoudite", "Royaume-Uni", "Pays-Bas"], re.findall(r"<h3>([^<]*)</h3>", others_of(self.data.index_body("fr"))))
        self.assertEqual(["sa", "gb", "nl"], re.findall(r'<div class="country" id="([a-z]+)">', self.data.index_body("en")))

    def test_its_links_go_to_the_english_pages_from_the_index(self):
        for lang in ("fr", "ar", "bn"):
            index = self.data.index_dir(lang)
            for slug, (href, attrs, _) in links_in(others_of(self.data.index_body(lang))).items():
                self.assertIn(' hreflang="en"', attrs, (lang, slug))
                self.assertEqual(f"{timetables.SECTION}{slug}", posixpath.normpath(posixpath.join(index, href)), (lang, href))
        self.assertEqual("../../prayer-times/made-up-town/", links_in(others_of(self.data.index_body("fr")))["made-up-town"][0])

    def test_a_city_is_named_by_its_label_else_by_its_english_name_marked_english(self):
        fr = others_of(self.data.index_body("fr"))
        links = links_in(fr)
        self.assertEqual(["Oasis inventée", "Bourg inventé", "Made-up Port"], [text for _, _, text in links.values()])
        self.assertNotIn(" lang=", links["made-up-oasis"][1] + links["made-up-town"][1])
        self.assertIn(' lang="en"', links["made-up-port"][1])
        self.assertNotIn("dir=", links["made-up-port"][1])  # a left-to-right page needs no direction for it
        ar = others_of(self.data.index_body("ar"))
        links = links_in(ar)
        self.assertEqual(["المدينة المخترعة", "Made-up Town", "الميناء المخترع"], [text for _, _, text in links.values()])
        # On a right-to-left page the English name is laid out left to right as well, so it never reorders.
        self.assertIn(' lang="en" dir="ltr"', links["made-up-town"][1])
        self.assertNotIn(" lang=", links["made-up-city"][1] + links["made-up-port"][1])
        # The countries' headings are the labels' names in the page's language.
        self.assertEqual(["Arabie saoudite", "Royaume-Uni", "Pays-Bas"], re.findall(r"<h3>([^<]*)</h3>", fr))
        self.assertEqual(["المملكة المتحدة", "هولندا"], re.findall(r"<h3>([^<]*)</h3>", ar))

    def test_every_id_on_an_index_is_unique(self):
        for lang in ("en", "fr", "ar", "bn"):
            ids = re.findall(r'\bid="([^"]+)"', self.data.index_body(lang))
            self.assertEqual(len(ids), len(set(ids)), (lang, ids))
        # The United Kingdom is in both parts of the French index: the regions' country keeps its code (the city
        # pages' breadcrumbs link to it), the other cities' takes the prefix.
        fr = self.data.index_body("fr")
        self.assertIn('<div class="country" id="gb">', fr)
        self.assertIn('<div class="country" id="o-gb">', fr)

    def test_the_english_index_has_no_section_of_other_cities(self):
        body = self.data.index_body("en")
        self.assertIsNone(others_of(body))
        self.assertNotIn(self.data.langs["en"]["timetable"]["index_others"], body)
        self.assertEqual(["made-up-oasis", "made-up-city", "made-up-town", "made-up-port"], re.findall(r'<a href="([\w-]+)/" data-k=', body))

    def test_the_filter_finds_another_city_by_its_name_and_its_country_in_both_languages(self):
        keys = self.data.keys(self.data.by_slug["made-up-town"], "fr")
        for words in ("Bourg inventé", "Made-up Town", "Royaume-Uni", "United Kingdom"):
            self.assertIn(timetables.fold(words), keys)
        # One the labels do not name in French is found by its English name, and by its country in both.
        keys = self.data.keys(self.data.by_slug["made-up-port"], "fr")
        for words in ("Made-up Port", "Pays-Bas", "Netherlands"):
            self.assertIn(timetables.fold(words), keys)
        self.assertIn(f'data-k="{timetables.attr(keys)}"', others_of(self.data.index_body("fr")))

    def test_check_page_holds_every_index_to_every_city(self):
        for lang in ("en", "fr", "ar", "bn"):
            rel = f"{self.data.index_dir(lang)}index.html"
            self.assertEqual([], timetables.check_page(rel, self.data.index_body(lang), self.data), lang)
        rel = "fr/prayer-times/index.html"
        fr = self.data.index_body("fr")
        dropped = re.sub(r'<li><a href="\.\./\.\./prayer-times/made-up-port/".*?</li>', "", fr)
        self.assertEqual([f"timetable index: {rel} does not list made-up-port among the other cities, by its English page"],
                         timetables.check_page(rel, dropped, self.data))
        # A city with a French page belongs in the regions, not among the others.
        mislaid = fr.replace('<li><a href="../../prayer-times/made-up-town/"',
                             '<li><a href="../../prayer-times/made-up-city/" hreflang="en">Ville inventée</a></li>'
                             '<li><a href="../../prayer-times/made-up-town/"')
        self.assertEqual([f"timetable index: {rel} lists made-up-city among the other cities, though it has a fr page"],
                         timetables.check_page(rel, mislaid, self.data))
        # And an index whose every city has a page in its language has no such section.
        en = self.data.index_body("en").replace('<p class="no-match"', '<section class="region others" id="others"></section><p class="no-match"')
        self.assertEqual(["timetable index: prayer-times/index.html has a section of other cities, though every city has a en page"],
                         timetables.check_page("prayer-times/index.html", en, self.data))

    def test_the_checks_page_links_a_city_with_no_page_in_the_language_to_its_english_page(self):
        def places(lang: str) -> str:
            return re.search(r'<tr><th scope="row">Made-up Authority<small>(.*?)</small></th>', self.data.checks_body(lang)).group(1)

        # In the document's order, as the page lists a timetable's places.
        self.assertEqual(", ".join([
            '<a href="../made-up-city/">Ville inventée</a>',
            '<a href="../../../prayer-times/made-up-town/" hreflang="en">Bourg inventé</a>',
            '<a href="../../../prayer-times/made-up-port/" hreflang="en" lang="en">Made-up Port</a>',
            '<a href="../../../prayer-times/made-up-oasis/" hreflang="en">Oasis inventée</a>',
        ]), places("fr"))
        self.assertEqual("، ".join([
            '<a href="../../../prayer-times/made-up-city/" hreflang="en">المدينة المخترعة</a>',
            '<a href="../../../prayer-times/made-up-town/" hreflang="en" lang="en" dir="ltr">Made-up Town</a>',
            '<a href="../../../prayer-times/made-up-port/" hreflang="en">الميناء المخترع</a>',
            '<a href="../made-up-oasis/">الواحة المخترعة</a>',
        ]), places("ar"))
        self.assertEqual(", ".join(f'<a href="../{slug}/">{name}</a>' for slug, name in (
            ("made-up-city", "Made-up City"), ("made-up-town", "Made-up Town"), ("made-up-port", "Made-up Port"),
            ("made-up-oasis", "Made-up Oasis"))), places("en"))
        checks = self.data.checks_dir("fr")
        for slug, (href, _, _) in links_in(places("fr")).items():
            self.assertEqual(f"{self.data.index_dir('fr' if slug == 'made-up-city' else 'en')}{slug}",
                             posixpath.normpath(posixpath.join(checks, href)), slug)

    def test_the_counts_are_every_published_city(self):
        for lang in ("en", "fr", "ar", "bn"):
            t = self.data.langs[lang]["timetable"]
            four = timetables.digits(4, t["digits"])
            self.assertIn(f'<p class="lede">{timetables.fill(t["index_lede"], count=four)}</p>', self.data.index_body(lang), lang)
            self.assertIn(timetables.fill(t["home_lede"], count=four), self.data.home_section(lang), lang)
            written = {}
            self.data.build_index(lang, "", lambda *_, **page: written.update(page))
            self.assertEqual(timetables.plain(t["index_description"], count=four), written["meta"]["description"], lang)

    def test_every_language_says_the_sections_heading_and_note(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertTrue(t["index_others"] and t["index_others_note"], lang)
            self.assertIsNone(re.search(r"\{\w+\}", t["index_others"] + t["index_others_note"]), lang)

    def test_a_document_without_labels_is_refused(self):
        doc = index_document()
        del doc["cities"][2]["labels"]["fr"]
        with self.assertRaises(timetables.DataError):
            timetables.Timetables({"en": language("en"), "fr": language("fr")}, doc)


# ---------------------------------------------------------------- a city waiting for its month's check (ruling R341)

WAITING_SLUG = "made-up-harbour"
NOT_OUT = [{"authority": "Made-up Council (Harbour)", "period": "2027", "looked": "25 December 2026"}]


def made_up_waiting(cautious: bool = False, languages: tuple = SITE_LANGS, **changes) -> dict:
    """One made-up city as the document lists it under "waiting": a city that has had its page and whose current month
    is not wholly checked. Its pages say its name, its timetable and the last day checked, and carry no time."""
    page = {
        "locale": "en-GB", "digits": WESTERN, "city": "Made-up Harbour", "country": "United Kingdom",
        "method": "Cautious times" if cautious else "Made-up Authority",
        "members": ["Made-up Council", "Made-up Mission"] if cautious else [],
        "qibla": "Qibla", "qiblaDetail": "119° · 4,000 km to Makkah", "bearing": "119°", "distance": "4,000",
        "month": "January 2027", "through": "31 December 2026", "partly": False,
        "strings": {"appSays": "" if cautious else "Taqwa calculates the times by the Made-up Authority method.",
                    "notAffiliated": "" if cautious else "Taqwa is not affiliated with Made-up Authority."},
        "notOut": [],
    }
    page.update(changes)
    return {
        "slug": WAITING_SLUG, "id": 9, "country": "GB", "region": "europe", "latitude": 51.4, "longitude": -0.2,
        "languages": list(languages), "method": "made.up", "entryClass": "C" if cautious else "B", "republisher": None,
        "partlyRepublisher": None, "qibla": {"bearing": 119.2, "km": 4000.0},
        "gap": {"timetables": ["made.up"], "last": "2026-12-31", "first": "2027-01-01"},
        "labels": {lang: {"city": "Made-up Harbour", "country": "United Kingdom"} for lang in SITE_LANGS},
        "pages": {lang: copy.deepcopy(page) for lang in languages},
    }


def waiting_data(city: dict, published: bool = True, langs: tuple = SITE_LANGS) -> timetables.Timetables:
    """The site with `city` waiting, beside index_document()'s four cities (one of them in the United Kingdom with a
    page in English and French) or, without `published`, beside those of them in other countries alone."""
    doc = index_document()
    if not published:
        doc["cities"] = [c for c in doc["cities"] if c["country"] != "GB"]
    doc["waiting"] = [city]
    return timetables.Timetables({lang: language(lang) for lang in langs}, doc)


def waiting_page(lang: str = "en", published: bool = True, city: dict = None, **changes) -> dict:
    """What write_page is given for the waiting city's page in `lang`: its meta, body, twins, picker and head."""
    data = waiting_data(city or made_up_waiting(**changes), published)
    written = {}

    def write_page(langs, page_lang, template, out_dir, **page):
        written[out_dir] = page
    data.build("", write_page)
    return written[data.city_dir(lang, WAITING_SLUG)]


def card_of(body: str) -> str:
    return re.search(r'<section class="waiting".*?</section>', body, re.S).group(0)


class WaitingPageTest(unittest.TestCase):
    """A city that has had its page keeps its address when its current month is not wholly checked (ruling R341): the
    page says so, says what to do and names its timetables, and carries no time, no table and no script."""

    WAITING_KEYS = ("waiting_heading", "waiting_body", "waiting_until", "waiting_app", "waiting_app_cautious", "waiting_partly", "waiting_not_out",
                    "waiting_source", "waiting_app_body", "waiting_description", "waiting_index", "waiting_index_note",
                    "checks_waiting_body")

    def test_its_parts_stand_in_the_order_a_reader_needs_them(self):
        page = waiting_page(notOut=NOT_OUT)
        t = language("en")["timetable"]
        body = page["body"]
        parts = ["<h1>Prayer times in Made-up Harbour</h1>", '<p class="city-meta"><span>United Kingdom</span></p>',
                 "No times on this page for January 2027", timetables.esc(t["waiting_body"]), timetables.esc(t["waiting_until"]),
                 'class="today-foot"', "Taqwa calculates the times by the Made-up Authority method.", 'href="#app"',
                 "On 25 December 2026, Made-up Council (Harbour)’s timetable for 2027", timetables.esc(t["waiting_source"]),
                 "<dt>" + t["checks_head_through"] + "</dt><dd>31 December 2026</dd>", 'class="qibla-line"', 'id="app"', 'class="after"']
        at_ = [body.find(part) for part in parts]
        self.assertNotIn(-1, at_, [part for part, i in zip(parts, at_) if i < 0])
        self.assertEqual(sorted(at_), at_)

    def test_it_has_no_time_no_table_no_ring_and_no_script(self):
        for cautious in (False, True):
            body = waiting_page(cautious=cautious)["body"]
            for piece in ("<table", 'class="ring', "data-tt=", "<button", "tt-data", "timetable.js", "print-foot", 'class="pitch"', "<details"):
                self.assertNotIn(piece, body)
            self.assertIsNone(re.search(r"\d{1,2}:\d{2}", body))

    def test_its_qibla_line_is_the_one_a_page_with_times_has(self):
        body = waiting_page()["body"]
        page, _ = rendered([OCTOBER], "2026-10-29")
        line = re.compile(r'<p class="qibla-line">.*?</p>', re.S)
        self.assertEqual(line.search(page).group(0), line.search(body).group(0))

    def test_the_app_sentence_carries_the_apps_label_linked_to_what_it_means(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            for cautious, label in ((False, "checks_kinds_published"), (True, "checks_kind_cautious")):
                body = card_of(waiting_page(lang, cautious=cautious)["body"])
                self.assertIn(f'<a href="../how-taqwa-checks/">{timetables.esc(t[label])}</a>', body, lang)

    def test_a_cautious_city_names_every_timetable(self):
        body = card_of(waiting_page(cautious=True)["body"])
        t = language("en")["timetable"]
        self.assertIn(timetables.esc(t["members_intro"]) + " <b>Made-up Council, Made-up Mission</b> · " + timetables.esc(t["not_affiliated_any"]), body)
        self.assertNotIn(timetables.esc(t["waiting_source"]), body)
        checked = card_of(waiting_page()["body"])
        self.assertIn(timetables.esc(t["waiting_source"]) + " <b>Made-up Authority</b> · Taqwa is not affiliated with Made-up Authority.", checked)

    def test_a_republished_timetable_names_the_copy(self):
        for key, words in (("republisher", "reproduced_copy"), ("partlyRepublisher", "reproduced_part")):
            city = made_up_waiting()
            city[key] = "Made-up Mirror"
            for lang in SITE_LANGS:
                body = card_of(waiting_page(lang, city=copy.deepcopy(city))["body"])
                self.assertIn(timetables.fill(language(lang)["timetable"][words], republisher="Made-up Mirror"), body, lang)

    def test_a_line_kept_by_hand_stands_only_where_the_document_gives_one(self):
        self.assertNotIn("was not yet on its website", waiting_page()["body"])
        self.assertIn("was not yet on its website", waiting_page(notOut=NOT_OUT)["body"])

    def test_with_no_day_checked_before_there_is_no_row(self):
        self.assertNotIn("<dl", waiting_page(through=None)["body"])

    def test_a_month_checked_in_part_says_a_sentence_and_no_row(self):
        body = waiting_page(through="10 March 2027", month="March 2027", partly=True)["body"]
        self.assertIn(timetables.fill(language("en")["timetable"]["waiting_partly"], date="10 March 2027"), body)
        self.assertNotIn("<dl", body)

    def test_its_title_names_no_month_and_its_description_says_there_are_no_times(self):
        for lang in SITE_LANGS:
            meta = waiting_page(lang)["meta"]
            cfg = language(lang)
            self.assertNotIn("January 2027", meta["title"] + meta["og_title"] + meta["description"], lang)
            self.assertEqual(f"{meta['og_title']} · {cfg['brand']}", meta["title"].replace(timetables.BAR, " · "), lang)
            self.assertTrue(meta["description"].startswith("Made-up Harbour" + timetables.list_comma(lang) + "United Kingdom"), lang)
            self.assertIn("119°", meta["description"], lang)

    def test_the_country_link_reaches_an_anchor_that_is_there(self):
        for published, anchor in ((True, "gb"), (False, "w-gb")):
            page = waiting_page(published=published)
            self.assertIn(f'<a href="../#{anchor}">United Kingdom</a>', page["body"])
            crumbs = json.loads(re.search(r">(\{.*\})<", page["head"]).group(1))["itemListElement"]
            self.assertEqual(f"https://taqwa.world/prayer-times/#{anchor}", crumbs[1]["item"])
            index = waiting_data(made_up_waiting(), published).index_body("en")
            self.assertEqual(1, index.count(f'id="{anchor}"'))

    def test_a_published_citys_page_is_the_same_while_another_waits(self):
        data = waiting_data(made_up_waiting())
        alone = timetables.Timetables(data.langs, index_document())
        for lang in ("en", "fr"):
            self.assertEqual(alone.city_body(alone.cities[0], lang), data.city_body(data.cities[0], lang), lang)
        self.assertEqual(alone.home_section("en"), data.home_section("en"))

    def test_its_languages_twins_and_picker_are_its_own(self):
        city = made_up_waiting(languages=("en", "fr"))
        page = waiting_page("fr", city=city)
        self.assertEqual({"en": f"prayer-times/{WAITING_SLUG}/", "fr": f"fr/prayer-times/{WAITING_SLUG}/"}, page["twins"])
        self.assertEqual("ar/prayer-times/", page["picker"]["ar"])

    def test_other_cities_are_linked_and_none_across_a_border(self):
        body = waiting_page()["body"]
        self.assertIn('<a href="../made-up-city/">', body)
        self.assertNotIn("made-up-port", body)
        self.assertNotIn(timetables.fill(language("en")["timetable"]["nearby"], city="Made-up Harbour"), body)

    def test_every_language_says_every_sentence_whole(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            for key in self.WAITING_KEYS:
                self.assertTrue(t.get(key), f"{lang} {key}")
                self.assertNotIn("!", t[key], f"{lang} {key}")
            for cautious in (False, True):
                page = waiting_page(lang, cautious=cautious, notOut=NOT_OUT)
                for text in (page["body"].replace("{root}", "").replace("{support}", ""), *page["meta"].values()):
                    self.assertEqual([], re.findall(r"\{[a-z_]+\}", text), lang)

    def test_the_apps_paragraph_is_the_first_sentence_of_the_one_on_a_page_with_times(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertTrue(t["app_body"].startswith(t["waiting_app_body"] + " "), lang)

    # How each language says that the check is not finished, and that this page (not the app) shows checked months alone.
    UNFINISHED = {"en": "has not finished checking", "ar": "لم يكتمل", "fr": "n’a pas terminé la vérification", "tr": "henüz tamamlamadı",
                  "id": "belum selesai", "ur": "ابھی مکمل نہیں کیا", "bn": "এখনো শেষ করেনি", "fa": "به پایان نرسانده است", "ms": "belum selesai",
                  "hi": "अभी पूरा नहीं किया है"}
    THIS_PAGE_SHOWS = {"en": "This page shows a month only", "ar": "ولا تعرض هذه الصفحة شهرًا إلا", "fr": "Cette page n’affiche un mois qu’une fois",
                       "tr": "Bu sayfa bir ayı ancak", "id": "Halaman ini menampilkan suatu bulan hanya", "ur": "یہ صفحہ کوئی مہینہ تب ہی دکھاتا ہے",
                       "bn": "কেবল এই পাতা সেই মাস দেখায়", "fa": "این صفحه هر ماه را فقط وقتی نشان می‌دهد",
                       "ms": "Halaman ini memaparkan sesuatu bulan hanya", "hi": "यह पेज कोई महीना तभी दिखाता है"}

    def test_the_check_is_unfinished_not_unmade(self):
        # Morocco's December was out and was compared, and put back: "has not checked" would be untrue of it.
        for lang in SITE_LANGS:
            self.assertIn(self.UNFINISHED[lang], language(lang)["timetable"]["waiting_body"], lang)

    def test_the_description_speaks_of_the_page_and_never_of_the_app(self):
        # The app does show days not checked, under their label; a search result carries this sentence alone.
        for lang in SITE_LANGS:
            cfg = language(lang)
            text = cfg["timetable"]["waiting_description"]
            self.assertIn(self.THIS_PAGE_SHOWS[lang], text, lang)
            self.assertNotIn(cfg["brand"], text, lang)

    def test_a_cautious_city_is_told_the_method_and_no_result(self):
        # "Shows each prayer once they have all begun it" is proven of checked days alone, and these are not.
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            said = timetables.esc(t["waiting_app_cautious"])
            self.assertIn(said + "</span>", card_of(waiting_page(lang, cautious=True)["body"]), lang)
            self.assertNotIn(said, waiting_page(lang)["body"], lang)
        # A place held to two countries' timetables has the app's own sentence of it: its mosques need not differ.
        border = waiting_page(cautious=True, strings={"appSays": "This place may be on either side of a border.", "notAffiliated": ""})["body"]
        self.assertIn("This place may be on either side of a border.</span>", border)
        self.assertNotIn(timetables.esc(language("en")["timetable"]["waiting_app_cautious"]), border)

    def test_no_sentence_puts_an_authoritys_own_brackets_inside_brackets(self):
        # "EMB (Belgique)" is the app's French name for it.
        for lang in SITE_LANGS:
            text = language(lang)["timetable"]["waiting_not_out"]
            self.assertIsNone(re.search(r"[(（][^)]*\{authority\}[^)]*\)", text), lang)

    def test_the_lines_of_a_right_to_left_page_take_their_comma_and_bar(self):
        for lang in ("ar", "ur", "fa"):
            ds = ARABIC_INDIC
            body = card_of(waiting_page(lang, cautious=True, digits=ds)["body"])
            self.assertIn("<b>Made-up Council، Made-up Mission</b>" + timetables.BAR, body, lang)

    def test_check_page_holds_the_page_to_all_of_this(self):
        rel = f"prayer-times/{WAITING_SLUG}/index.html"
        for cautious in (False, True):
            city = made_up_waiting(cautious=cautious)
            data = waiting_data(city)
            body = waiting_page(city=city)["body"]
            self.assertEqual([], timetables.check_page(rel, body, data))
            end = "</main>"
            for wrong, said in ((body.replace(end, "<p>5:07</p>" + end), "a time"), (body.replace(end, "<p>٥:٠٧</p>" + end), "a time"),
                                (body.replace(end, "<table></table>" + end), "<table"),
                                (body + '<script src="../../assets/timetable.js"></script>', "timetable.js"),
                                (body.replace('<section class="waiting"', '<section class="other"'), "waiting card"),
                                (body.replace("../how-taqwa-checks/", "../"), "checks page"),
                                (body.replace("31 December 2026", "soon"), "31 December 2026")):
                problems = timetables.check_page(rel, wrong, data)
                self.assertTrue(any(said in p for p in problems), (said, problems))
        dropped = waiting_page(cautious=True)["body"].replace("Made-up Mission", "")
        self.assertTrue(any("Made-up Mission" in p for p in timetables.check_page(rel, dropped, waiting_data(made_up_waiting(cautious=True)))))

    def test_a_document_from_before_this_key_is_refused(self):
        doc = index_document()
        del doc["waiting"]
        with self.assertRaisesRegex(timetables.DataError, "older than the site"):
            timetables.Timetables({lang: language(lang) for lang in SITE_LANGS}, doc)

    def test_a_waiting_city_without_labels_is_refused(self):
        city = made_up_waiting()
        del city["labels"]["fr"]
        with self.assertRaises(timetables.DataError):
            waiting_data(city)


class WaitingIndexTest(unittest.TestCase):
    """The index lists the waiting cities apart, after every city with times, and says why; nothing else does."""

    SECTION = re.compile(r'<section class="region others" id="waiting">(.*?)</section>', re.S)

    def test_the_section_is_last_and_lists_the_waiting_cities_alone(self):
        data = waiting_data(made_up_waiting(languages=("en", "ar")))
        for lang in SITE_LANGS:
            body = data.index_body(lang)
            t = language(lang)["timetable"]
            section = self.SECTION.search(body).group(1)
            self.assertIn(f'<h2 class="label">{timetables.esc(t["waiting_index"])}</h2><p class="others-note">{timetables.esc(t["waiting_index_note"])}</p>', section)
            self.assertEqual([WAITING_SLUG], list(links_in(section)), lang)
            self.assertEqual(body.count(WAITING_SLUG + "/"), section.count(WAITING_SLUG + "/"), lang)
            self.assertEqual(1, section.count(WAITING_SLUG + "/"), lang)
            self.assertGreater(body.index('id="waiting"'), body.rindex('<section class="region" id="r-') if lang in ("en", "ar", "fr") else 0)
            if others_of(body) is not None:
                self.assertGreater(body.index('id="waiting"'), body.index('id="others"'), lang)
            self.assertLess(body.index('id="waiting"'), body.index('class="no-match"'), lang)
            ids = re.findall(r' id="([^"]+)"', body)
            self.assertEqual(len(set(ids)), len(ids), lang)

    def test_a_city_with_no_page_in_the_language_is_marked_english(self):
        data = waiting_data(made_up_waiting(languages=("en", "ar")))
        english = ' <bdi lang="en">(English)</bdi></li>'
        self.assertIn(english, self.SECTION.search(data.index_body("fr")).group(1))
        self.assertIn(f'href="../../prayer-times/{WAITING_SLUG}/" hreflang="en"', self.SECTION.search(data.index_body("fr")).group(1))
        for lang in ("en", "ar"):
            self.assertNotIn("(English)", self.SECTION.search(data.index_body(lang)).group(1))

    def test_no_section_and_no_paragraph_when_none_waits(self):
        data = index_data()
        for lang in data.langs:
            self.assertNotIn('id="waiting"', data.index_body(lang))
            self.assertNotIn(timetables.esc(data.langs[lang]["timetable"]["checks_waiting_body"]), data.checks_body(lang), lang)

    def test_the_checks_page_says_the_exception_while_a_city_waits(self):
        data = waiting_data(made_up_waiting())
        for lang in SITE_LANGS:
            body = data.checks_body(lang)
            self.assertEqual(1, body.count(f'<p>{timetables.esc(language(lang)["timetable"]["checks_waiting_body"])}</p>'), lang)
            self.assertNotIn(WAITING_SLUG, body, lang)

    def test_the_counts_do_not_move(self):
        data, alone = waiting_data(made_up_waiting()), index_data()
        lede = re.compile(r'<p class="lede">.*?</p>')
        self.assertEqual(lede.search(alone.index_body("en")).group(0), lede.search(data.index_body("en")).group(0))
        self.assertNotIn(WAITING_SLUG, data.home_section("en"))

    def test_check_page_holds_the_index_and_the_home_page_to_it(self):
        data = waiting_data(made_up_waiting(languages=("en", "ar")))
        rel = "prayer-times/index.html"
        body = data.index_body("en")
        for lang in ("en", "ar", "fr"):
            self.assertEqual([], timetables.check_page(f"{data.index_dir(lang)}index.html", data.index_body(lang), data), lang)
        section = self.SECTION.search(body)
        cases = [
            (body.replace(section.group(0), ""), f"does not list {WAITING_SLUG} among the cities without times"),
            # The one that stands in for a published city hides that the regions have lost it.
            (body.replace('<a href="made-up-city/"', '<a href="made-up-gone/"').replace(section.group(1), section.group(1) + '<a href="made-up-city/">x</a>'),
             "does not list made-up-city"),
            (body.replace(section.group(1), section.group(1) + '<a href="made-up-city/">x</a>'), "lists made-up-city among the cities without times"),
            (body.replace('id="r-europe">', f'id="r-europe"><a href="{WAITING_SLUG}/">x</a>'), f"lists {WAITING_SLUG} among the cities with times"),
        ]
        for wrong, said in cases:
            problems = timetables.check_page(rel, wrong, data)
            self.assertTrue(any(said in p for p in problems), (said, problems))
        none = index_data()
        extra = none.index_body("en").replace('<p class="no-match"', '<section class="region others" id="waiting"></section><p class="no-match"')
        self.assertTrue(any("no city waits" in p for p in timetables.check_page(rel, extra, none)))
        for home in ("index.html", "fr/index.html"):
            self.assertEqual([], timetables.check_page(home, '<a href="prayer-times/made-up-city/">x</a>', data))
            self.assertTrue(any(WAITING_SLUG in p for p in timetables.check_page(home, f'<a href="prayer-times/{WAITING_SLUG}/">x</a>', data)))


# ---------------------------------------------------------------- the index search's fold

# The letters a Persian, an Urdu and an Arabic keyboard write differently, the joiner and the marks nobody types, and
# Devanagari's nukta, named because each pair looks alike on the page.
ARABIC_YEH, ALEF_MAKSURA, FARSI_YEH = "\u064a", "\u0649", "\u06cc"
ARABIC_KAF, KEHEH = "\u0643", "\u06a9"
ZWNJ, TATWEEL = "\u200c", "\u0640"
NUKTA, QA, KHHA = "\u093c", "\u0958", "\u0959"  # the sign, and the precomposed qa and khha (U+0958, U+0959)
# The letters the fold reads as a heh: ة, Persian's ۀ, and ە, the letter NFKD writes ۀ as, with the hamza above;
# a fatha, for a haraka on one; and the Quran's small marks it leaves out, the two ranges whole (U+0610 to U+061A
# and U+06D6 to U+06ED).
TEH_MARBUTA, HEH, HEH_YEH_ABOVE, AE = "\u0629", "\u0647", "\u06c0", "\u06d5"
HAMZA_ABOVE, FATHA = "\u0654", "\u064e"
QURANIC_MARKS = [chr(code) for code in (*range(0x0610, 0x061B), *range(0x06D6, 0x06EE))]


def codes(text: str) -> str:
    """The code points of `text`, for a failure about letters that look alike or marks that show nothing."""
    return " ".join(f"U+{ord(c):04X}" for c in text)


def keyboard_index_data() -> timetables.Timetables:
    """index_document()'s cities with Persian and Hindi names in their labels, which the Persian and Hindi indexes list
    them by among the other cities: in Persian with its own ی and ک (Made-up Town is شهرک ساختگی), Made-up Oasis
    with an ezafe written as the zero-width non-joiner and ی; in Hindi with the nukta as NFC writes it, the letter
    and the sign (Made-up Town is काल्पनिक क़स्बा)."""
    doc = index_document()
    names = {"made-up-city": {"fa": f"شهر ساختگ{FARSI_YEH}"},
             "made-up-town": {"fa": f"شهر{KEHEH} ساختگ{FARSI_YEH}", "hi": f"काल्पनिक क{NUKTA}स्बा"},
             "made-up-port": {"fa": f"بندر ساختگ{FARSI_YEH}"},
             "made-up-oasis": {"fa": f"واحه{ZWNJ}{FARSI_YEH} ساختگ{FARSI_YEH}", "hi": f"काल्पनिक नख{NUKTA}लिस्तान"}}
    for made in doc["cities"]:
        for lang, name in names[made["slug"]].items():
            made["labels"][lang]["city"] = name
    return timetables.Timetables({lang: language(lang) for lang in ("en", "ar", "fr", "fa", "hi")}, doc)


class SearchFoldTest(unittest.TestCase):
    """The index search folds as the app's searches do, the same on both sides (timetables.fold for the keys, the page
    script's fold for what is typed): Persian's ی and ک and an Arabic keyboard's ي, ى and ك are one letter each,
    ة and Persian's ۀ are ه, the harakat, the tatweel, the Quran's small marks and the zero-width non-joiner are
    left out, and a Devanagari nukta letter is its bare letter however it is typed. Every other language folds as it
    did, Arabic but for its ة."""

    def test_a_persian_and_an_arabic_keyboards_yeh_and_kaf_fold_alike(self):
        for typed in (ARABIC_YEH, ALEF_MAKSURA):
            self.assertEqual(timetables.fold(f"عربستان سعود{FARSI_YEH}"), timetables.fold(f"عربستان سعود{typed}"), typed)
        self.assertEqual(timetables.fold(f"م{KEHEH}ه"), timetables.fold(f"م{ARABIC_KAF}ه"))
        # Urdu writes the same yeh and keheh, which an Arabic keyboard types its own way too.
        self.assertEqual(timetables.fold(f"م{KEHEH}ہ م{KEHEH}رمہ"), timetables.fold(f"م{ARABIC_KAF}ہ م{ARABIC_KAF}رمہ"))

    def test_the_joiner_the_tatweel_and_the_harakat_are_left_out(self):
        self.assertEqual(timetables.fold(f"واحه{FARSI_YEH}"), timetables.fold(f"واحه{ZWNJ}{FARSI_YEH}"))
        self.assertEqual(timetables.fold(f"م{KEHEH}ه"), timetables.fold(f"م{TATWEEL}{KEHEH}ه"))
        self.assertEqual(timetables.fold("محمد"), timetables.fold("مُحَمَّد"))

    def test_teh_marbuta_and_heh_with_yeh_above_are_read_as_heh(self):
        # A closing taa marbuta as a heh, as a Persian keyboard writes it and many an Arabic writer does:
        # مكة, مكه and a Persian keyboard's مکه are one name, and so are the two spellings of المملكة المتحدة.
        for typed in (f"م{ARABIC_KAF}{TEH_MARBUTA}", f"م{ARABIC_KAF}{HEH}", f"م{KEHEH}{HEH}"):
            self.assertEqual(f"م{ARABIC_KAF}{HEH}", timetables.fold(typed), codes(typed))
        self.assertEqual(timetables.fold(f"الممل{ARABIC_KAF}{HEH} المتحد{HEH}"),
                         timetables.fold(f"الممل{ARABIC_KAF}{TEH_MARBUTA} المتحد{TEH_MARBUTA}"))
        # Persian writes the ezafe after a silent heh as ۀ, as ه with the hamza above, or not at all: one word. NFKD
        # writes ۀ, and its two presentation forms, as ە and the hamza above, and puts a haraka on it between the two.
        for typed in (HEH_YEH_ABOVE, f"{HEH}{HAMZA_ABOVE}", f"{AE}{HAMZA_ABOVE}", "\ufba4", "\ufba5",
                      f"{HEH_YEH_ABOVE}{FATHA}", HEH):
            self.assertEqual(f"جامع{HEH}", timetables.fold(f"جامع{typed}"), codes(typed))

    def test_every_quranic_mark_of_both_ranges_is_left_out(self):
        # One mark at a time, before a letter and at the end of the word: taking either range out of the fold, or any
        # mark of it, fails here, and the page script's fold is held to this one (IndexFilterScriptTest).
        for mark in QURANIC_MARKS:
            self.assertEqual(f"م{ARABIC_KAF}{HEH}", timetables.fold(f"م{mark}{ARABIC_KAF}{HEH}{mark}"), codes(mark))

    def test_a_devanagari_nukta_letter_folds_to_its_bare_letter_however_it_is_typed(self):
        for typed in ("कस्बा", f"क{NUKTA}स्बा", f"{QA}स्बा"):
            self.assertEqual("कस्बा", timetables.fold(typed), typed)
        self.assertEqual("नखलिस्तान", timetables.fold(f"न{KHHA}लिस्तान"))

    def test_every_other_language_folds_as_it_did(self):
        for name, folded in (("Zürich", "zurich"), ("İstanbul", "istanbul"), ("Xi’an", "xi'an"), ("Thāne", "thane"),
                             ("Ville inventée", "ville inventee"), ("عُمان", "عمان"), ("أبوظبي", "ابوظبي")):
            self.assertEqual(folded, timetables.fold(name), name)
        # Bengali's nukta letters still match whether typed precomposed or as the letter and the nukta.
        self.assertEqual(timetables.fold("\u09df\u09be"), timetables.fold("\u09af\u09bc\u09be"))


class ButtonWordsTest(unittest.TestCase):
    """The button that leads to the app: in the Today card, over the badges and in the line of a page that is behind."""
    WORDS = {
        "en": "Get Taqwa", "ar": "حمّل تطبيق تقوى", "fr": "Télécharger Taqwa", "tr": "Taqwa’yı indirin", "id": "Unduh aplikasi Taqwa",
        "ms": "Dapatkan aplikasi Taqwa", "ur": "تقویٰ ایپ ڈاؤن لوڈ کریں", "bn": "তাকওয়া অ্যাপ নিন", "fa": "دریافت اپلیکیشن تقوا",
        "hi": "तक़वा ऐप डाउनलोड करें",
    }

    def test_the_button_offers_the_app_and_not_piety(self):
        """In most of these languages taqwa is the word for piety: "get" it alone read as "attain piety". Two native readers' words, to the letter."""
        self.assertEqual(self.WORDS, {lang: language(lang)["timetable"]["cta_button"] for lang in SITE_LANGS})


def find_chrome():
    """Chrome, to run the page script in: $CHROME, the Mac's, or one on the PATH."""
    for candidate in (os.environ.get("CHROME"), "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
                      shutil.which("google-chrome"), shutil.which("google-chrome-stable"), shutil.which("chromium"),
                      shutil.which("chromium-browser")):
        if candidate and os.path.exists(candidate):
            return candidate
    return None


CHROME = find_chrome()

# Date, pinned: Date.now() and new Date() read one instant however long the page runs.
FIXED_CLOCK = ('<script>(function(){var R=Date,T=%d;function F(){if(arguments.length){'
               'return new (Function.prototype.bind.apply(R,[null].concat([].slice.call(arguments))))();}'
               'return new R(T);}F.now=function(){return T;};F.parse=R.parse;F.UTC=R.UTC;F.prototype=R.prototype;'
               'window.Date=F;})();</script>')


def dump_dom(page: str) -> str:
    """The DOM headless Chrome holds after running `page` (a whole document) for a moment."""
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "page.html")
        with open(path, "w", encoding="utf-8") as f:
            f.write(page)
        # Headless Chrome keeps a throwaway profile of its own; a --user-data-dir of ours made it
        # hang on the Mac.
        args = [CHROME, "--headless=new", "--disable-gpu", "--no-first-run", "--virtual-time-budget=1500",
                "--dump-dom", "file://" + path]
        if sys.platform.startswith("linux"):
            args.insert(1, "--no-sandbox")  # a CI runner's user namespace may refuse Chrome's sandbox
        return subprocess.run(args, capture_output=True, text=True, timeout=60).stdout


def run_page(body: str, instant: str) -> dict:
    """The page script run over `body` in headless Chrome with the clock pinned at `instant`, and
    what the page then shows: the ring's three lines and its arc, each prayer row's classes, the
    stale line, today's table row, the fold row."""
    with open(os.path.join(SITE, "assets", "timetable.js"), encoding="utf-8") as f:
        script = f.read()
    body = re.sub(r'<script src="\{root\}assets/timetable\.js\?v=\{script_version\}" defer></script>',
                  lambda _: "<script>" + script + "</script>", body)
    ms = int(datetime.datetime.fromisoformat(instant.replace("Z", "+00:00")).timestamp() * 1000)
    dom = dump_dom(f'<!doctype html><html lang="en" dir="ltr"><head><meta charset="utf-8">{FIXED_CLOCK % ms}</head>'
                   f'<body>{body}</body></html>')
    if 'data-tt="count"' not in dom:
        raise AssertionError(f"Chrome returned no page: {dom[:200]!r}")

    def text(tt: str) -> str:
        return re.search(rf'data-tt="{tt}">([^<]*)<', dom).group(1)

    today = re.search(r'<tr data-i="(\d+)" class="[^"]*\bis-today\b', dom)
    # The Today card's rows come first; a cautious page's "which timetable decides" list repeats data-p below them.
    rows = {}
    for p, cls in re.findall(r'<li data-p="(\d)"(?: class="([^"]*)")?>', dom):
        rows.setdefault(int(p), (cls or "").split())
    return {
        "label": text("label"), "count": text("count"), "at": text("at"),
        "arc": re.search(r'class="ring-arc"[^>]*stroke-dasharray="([^"]*)"', dom).group(1),
        "rows": rows,
        "stale": "hidden" not in re.search(r'<p class="tt-stale"[^>]*>', dom).group(0),
        "today": int(today.group(1)) if today else None,
        "fold": re.search(r'<tr class="fold">.*?</tr>', dom, re.S),
        "dom": dom,
    }


def styled(lang: str, markup: str, wanted: str, printed: bool = False) -> list:
    """What Chrome makes of `markup` in a page of `lang` under style.css, on a screen or on paper: the value of the JavaScript
    expression `wanted` for every element of class "it"; `s` is the element's computed style."""
    with open(os.path.join(SITE, "assets", "style.css"), encoding="utf-8") as f:
        css = f.read()
    if printed:  # as test_ramadan.py lays out its sheet
        css = css.replace("@media print", "@media all").replace("@media screen", "@media (max-width: 0px)")
    way = "rtl" if lang in ("ar", "ur", "fa") else "ltr"
    dom = dump_dom(f'<!doctype html><html lang="{lang}" dir="{way}"><head><meta charset="utf-8"><style>{css}</style></head><body>{markup}<script>'
                   "const p=document.createElement('p');p.id='styled';p.textContent=JSON.stringify([...document.querySelectorAll('.it')]"
                   f".map(e=>{{const s=getComputedStyle(e);return {wanted}}}));document.body.append(p)</script></body></html>")
    return json.loads(re.search(r'<p id="styled">(.*?)</p>', dom).group(1))


@unittest.skipUnless(CHROME and sys.platform == "darwin", "a button's width is measured on a Mac, which has a phone's faces")
class ButtonFitTest(unittest.TestCase):
    def test_the_button_stands_whole_on_one_line_in_the_card_of_the_narrowest_phone(self):
        """The card's foot is 230 px wide on a phone of 320."""
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            foot = (f'<div style="width:230px"><div class="today"><div class="today-foot">{timetables.MIHRAB_LIT}<span class="foot-text">{timetables.lead(t["card_foot"])}</span>'
                    f'<a class="pill quiet small it" href="#app">{t["cta_button"]}</a></div></div></div>')
            (width, height, lines), = styled(lang, foot, "(r=>[r.width,r.height,(g=>(g.selectNodeContents(e),new Set([...g.getClientRects()].map(b=>Math.round(b.top/6))).size))"
                                                         "(document.createRange())])(e.getBoundingClientRect())")
            self.assertLessEqual(width, 230, lang)
            self.assertEqual((40, 1), (height, lines), lang)


@unittest.skipUnless(CHROME, "no Chrome to run the page script in")
class LastEveningTest(unittest.TestCase):
    """The page script never shows a time the page does not carry (ruling R116): on the last
    evening of a page that shows October alone, tomorrow's Fajr is on no day it holds. Built on
    29 October; London's clock is on GMT from the 25th, so the made-up Isha is 18:44."""

    @classmethod
    def setUpClass(cls):
        # A Chrome that cannot run even a bare page here (a runner that refuses it) is a missing
        # tool, not a broken page: skip. Once it can, anything the page script does wrong fails.
        try:
            ran = 'id="ok"' in dump_dom('<!doctype html><p id="ok">ok</p>')
        except (OSError, subprocess.SubprocessError):
            ran = False
        if not ran:
            raise unittest.SkipTest(f"{CHROME} runs no page here")
        cls.one = rendered([OCTOBER], "2026-10-29")[0]
        cls.two = rendered([OCTOBER, NOVEMBER], "2026-10-29")[0]

    def test_before_isha_on_the_last_day_it_counts_down_to_isha(self):
        shown = run_page(self.one, "2026-10-31T18:00:00Z")
        self.assertEqual(("Isha in", "0:44:00", "18:44"), (shown["label"], shown["count"], shown["at"]))
        self.assertIn("now", shown["rows"][4])  # Maghrib current
        self.assertEqual(30, shown["today"])
        self.assertFalse(shown["stale"])

    def test_after_isha_on_the_last_day_the_card_is_the_days_leaf_with_no_countdown(self):
        shown = run_page(self.one, "2026-10-31T20:00:00Z")
        # The calendar leaf of the 31st (not of the 29th, the day the page was built), no clock,
        # an empty ring, and nothing that says the page is out of date: today's times are right.
        self.assertEqual(("Saturday", "31", "October 2026"), (shown["label"], shown["count"], shown["at"]))
        self.assertNotRegex(shown["label"] + shown["count"] + shown["at"], r"\d:\d\d")
        self.assertTrue(shown["arc"].startswith("0 "), shown["arc"])
        self.assertFalse(shown["stale"])
        self.assertEqual(30, shown["today"])
        # Isha has begun and stays current, as in the app; every other prayer has passed.
        self.assertIn("now", shown["rows"][5])
        for p in range(5):
            self.assertIn("past", shown["rows"][p], p)
        # The days gone are folded behind one row, the 31st alone below it.
        self.assertIsNotNone(shown["fold"])
        self.assertIn("1–30", shown["fold"].group(0))

    def test_once_the_last_day_is_over_the_page_says_it_is_out_of_date(self):
        shown = run_page(self.one, "2026-11-01T00:30:00Z")
        self.assertEqual(("", "–", ""), (shown["label"], shown["count"], shown["at"]))
        self.assertTrue(shown["stale"])
        self.assertIsNone(shown["today"])
        self.assertFalse(any("now" in classes for classes in shown["rows"].values()))

    def test_a_two_month_page_counts_down_into_its_next_month(self):
        # The same evening on a page that carries November: tomorrow's Fajr is on it.
        shown = run_page(self.two, "2026-10-31T20:00:00Z")
        self.assertEqual(("Fajr in", "8:07:00", "4:07"), (shown["label"], shown["count"], shown["at"]))
        self.assertFalse(shown["stale"])


@unittest.skipUnless(CHROME and sys.platform == "darwin", "a layout is measured on a Mac: none holds back the site's build")
class UrduHeadingsTest(unittest.TestCase):
    """The headings of all the site's pages, under the one style.css."""
    HEADINGS = ('<h1 class="it">x</h1><h2 class="it">x</h2><div class="card"><h3 class="it">x</h3></div>'
                '<section class="watch"><div class="watch-top"><h2 class="it">x</h2></div><div class="watch-block"><h3 class="it">x</h3></div></section>'
                '<ol class="steps"><li><h2 class="it">x</h2></li></ol>')
    LEADING = "+(parseFloat(s.lineHeight)/parseFloat(s.fontSize)).toFixed(2)"

    def test_urdus_headings_have_room_for_nastaliqs_height_on_a_screen(self):
        """At 1.15 to 1.35, the other scripts', the first line of a heading of two ran into the second on a phone."""
        self.assertEqual([1.8] * 6, styled("ur", self.HEADINGS, self.LEADING))

    def test_on_paper_and_in_every_other_language_the_headings_stand_as_they_did(self):
        self.assertEqual([1.35, 1.15, 1.33, 1.35, 1.2, 1.3], styled("ur", self.HEADINGS, self.LEADING, printed=True))
        for lang, first, on_the_watch in (("en", 1.15, 1.08), ("ar", 1.3, 1.3), ("fa", 1.35, 1.35), ("bn", 1.35, 1.35), ("hi", 1.35, 1.35)):
            self.assertEqual([first, 1.15, 1.33, on_the_watch, 1.2, 1.3], styled(lang, self.HEADINGS, self.LEADING), lang)


@unittest.skipUnless(CHROME, "no Chrome to run the page script in")
class CautiousGuardScriptTest(unittest.TestCase):
    """The page script redraws the cautious explainer for the reader's today (ruling R155): the
    guard's sentence, filled as the generator fills it for the built day, on the reader's guard
    day and nowhere else, and the Maghrib decided by a member's Maghrib from the sun."""

    @classmethod
    def setUpClass(cls):
        try:
            ran = 'id="ok"' in dump_dom('<!doctype html><p id="ok">ok</p>')
        except (OSError, subprocess.SubprocessError):
            ran = False
        if not ran:
            raise unittest.SkipTest(f"{CHROME} runs no page here")
        cls.plain = rendered_cautious("2026-10-28")[0]
        cls.guarded = rendered_cautious("2026-10-29")[0]

    def test_the_readers_guard_day_says_the_sentence_and_its_sun_time_decides(self):
        dom = run_page(self.plain, "2026-10-29T12:00:00Z")["dom"]
        self.assertEqual((True, guard_sentence(DIRECTORATE, f"{DIRECTORATE}, {MISSION}")), guard_paragraph(dom))
        self.assertEqual(("17:21", [DIRECTORATE], [f"{COUNCIL} 17:19", f"{MISSION} 17:50"]), maghrib_row(dom))

    def test_where_the_most_followeds_own_maghrib_is_shown_it_is_the_one_followed(self):
        dom = run_page(self.plain, "2026-10-31T12:00:00Z")["dom"]
        self.assertEqual((True, guard_sentence(COUNCIL, DIRECTORATE)), guard_paragraph(dom))
        self.assertEqual(("17:19", [COUNCIL], [f"{DIRECTORATE} 17:40", f"{MISSION} 17:18"]), maghrib_row(dom))

    def test_the_readers_day_without_a_sunset_says_the_second_sentence(self):
        dom = run_page(self.plain, "2026-10-27T12:00:00Z")["dom"]
        self.assertEqual((True, guard_sentence(COUNCIL, DIRECTORATE, NO_SUN_T)), guard_paragraph(dom))
        self.assertEqual([COUNCIL], maghrib_row(dom)[1])

    def test_a_day_without_the_guard_hides_the_built_days_sentence(self):
        dom = run_page(self.guarded, "2026-10-30T12:00:00Z")["dom"]
        self.assertFalse(guard_paragraph(dom)[0])
        self.assertEqual(("17:19", [COUNCIL], [f"{DIRECTORATE} 17:17", f"{MISSION} 17:18"]), maghrib_row(dom))

    def test_asr_stays_current_until_sunset_on_a_cautious_page_as_in_the_app(self):
        # Between Asr and sunset Asr is the current prayer (the app's TimelineBuilder); the page
        # script ends it at the day's sunset epoch, which the sun-sets flag must not overwrite.
        facts = made_up_cautious_document("2026-10-28")["cities"][0]["days"][27]
        middle = (facts["epochs"][timetables.ASR] + facts["sunset"]) // 2
        instant = datetime.datetime.fromtimestamp(middle, datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        shown = run_page(self.plain, instant)
        self.assertIn("now", shown["rows"][timetables.ASR])
        self.assertEqual("Maghrib in", shown["label"])


@unittest.skipUnless(CHROME and sys.platform == "darwin", "a layout is measured on a Mac: none holds back the site's build")
class RowLinksTest(unittest.TestCase):
    def test_a_link_inside_a_rows_sentence_stays_in_its_line_on_a_right_to_left_page(self):
        """The credits' link to how Taqwa checks its times: as a block of its own it broke out of the sentence, before and after."""
        row = ('<div style="width:300px"><div class="row"><b><a class="it" href="#">x</a></b><span>'
               + "ب " * 30 + f'<a class="it" href="#">{"ب " * 40}</a>، ' + "ب " * 30 + "</span></div></div>")
        for lang in ("ar", "ur", "fa"):
            title, sentence = styled(lang, row, "[s.display,s.direction,e.getClientRects().length>1]")
            self.assertEqual(["inline", "rtl", True], sentence, lang)
            self.assertEqual(["inline-block", "rtl", False], title, lang)


@unittest.skipUnless(CHROME, "no Chrome to run the page script in")
class IndexFilterScriptTest(unittest.TestCase):
    """The index's search filters the other cities with the regions: the page script reads the same classes, and
    finds a city by its name and its country in the page's language and in English."""

    @classmethod
    def setUpClass(cls):
        try:
            ran = 'id="ok"' in dump_dom('<!doctype html><p id="ok">ok</p>')
        except (OSError, subprocess.SubprocessError):
            ran = False
        if not ran:
            raise unittest.SkipTest(f"{CHROME} runs no page here")
        cls.data = index_data()

    def filtered(self, lang: str, query: str, data: timetables.Timetables = None) -> tuple:
        """The index of index_data(), or of `data`, with `query` in its search box when the page script runs (it
        filters a box that is not empty at once): the cities shown, the parts shown (a region's id, or the other
        cities'), and whether the no-match line is."""
        data = data or self.data
        with open(os.path.join(SITE, "assets", "timetable.js"), encoding="utf-8") as f:
            script = f.read()
        body = data.index_body(lang).replace('<input id="city-filter"', f'<input id="city-filter" value="{timetables.attr(query)}"')
        body = re.sub(r'<script src="\{root\}assets/timetable\.js\?v=\{script_version\}" defer></script>',
                      lambda _: "<script>" + script + "</script>", body)
        dir_ = data.langs[lang]["dir"]
        dom = dump_dom(f'<!doctype html><html lang="{lang}" dir="{dir_}"><head><meta charset="utf-8"></head><body>{body}</body></html>')
        if 'id="city-filter"' not in dom:
            raise AssertionError(f"Chrome returned no page: {dom[:200]!r}")
        cities = [href.rstrip("/").rsplit("/", 1)[-1] for hidden, href in re.findall(r'<li( data-hidden="")?><a href="([^"]*)"', dom) if not hidden]
        parts = [part for part, hidden in re.findall(r'<section class="region[^"]*" id="([^"]+)"( data-hidden="")?>', dom) if not hidden]
        no_match = re.search(r'<p class="no-match"( hidden="")?>', dom).group(1) is None
        return cities, parts, no_match

    def test_a_query_only_another_city_matches_shows_the_other_cities_alone(self):
        self.assertEqual((["made-up-town"], ["others"], False), self.filtered("fr", "bourg"))
        # By its country in the page's language, and by its English name where the labels have no French one.
        self.assertEqual((["made-up-port"], ["others"], False), self.filtered("fr", "pays-bas"))
        self.assertEqual((["made-up-port"], ["others"], False), self.filtered("fr", "made-up port"))

    def test_a_query_both_parts_match_shows_both(self):
        self.assertEqual((["made-up-city", "made-up-town"], ["r-europe", "others"], False), self.filtered("fr", "united kingdom"))

    def test_a_query_only_the_languages_own_city_matches_hides_the_other_cities(self):
        self.assertEqual((["made-up-city"], ["r-europe"], False), self.filtered("fr", "ville"))
        self.assertEqual(([], [], True), self.filtered("fr", "nowhere"))

    def test_a_waiting_citys_name_shows_its_section_alone(self):
        data = waiting_data(made_up_waiting(languages=("en", "ar")))
        for lang in ("en", "fr"):
            self.assertEqual(([WAITING_SLUG], ["waiting"], False), self.filtered(lang, "harbour", data), lang)

    def test_on_a_right_to_left_index_an_english_named_city_is_found_by_either_name(self):
        self.assertEqual((["made-up-town"], ["others"], False), self.filtered("ar", "made-up town"))
        self.assertEqual((["made-up-port"], ["others"], False), self.filtered("ar", "الميناء"))

    def test_a_name_typed_without_its_space_or_with_one_it_lacks_still_finds_the_city(self):
        # As "georgetown" finds George Town on the Indonesian index: the keys and the query are also compared with
        # every space left out, in either script.
        self.assertEqual((["made-up-town"], ["others"], False), self.filtered("fr", "bourginvente"))
        self.assertEqual((["made-up-port"], ["others"], False), self.filtered("ar", "الميناءالمخترع"))
        self.assertEqual((["made-up-port"], ["others"], False), self.filtered("fr", "nether lands"))

    def test_a_persian_name_is_found_as_an_arabic_keyboard_types_it_or_without_its_joiner(self):
        data = keyboard_index_data()
        for typed in (f"شهر ساختگ{ARABIC_YEH}", f"شهر ساختگ{ALEF_MAKSURA}"):
            self.assertEqual((["made-up-city"], ["others"], False), self.filtered("fa", typed, data), typed)
        self.assertEqual((["made-up-town"], ["others"], False), self.filtered("fa", f"شهر{ARABIC_KAF}", data))
        # A written ezafe found as typed with the joiner, without it, and with a space in its place.
        for typed in (f"واحه{ZWNJ}{FARSI_YEH}", f"واحه{FARSI_YEH}", f"واحه {FARSI_YEH}"):
            self.assertEqual((["made-up-oasis"], ["others"], False), self.filtered("fa", typed, data), typed)

    def test_an_arabic_name_is_found_as_a_persian_keyboard_types_it(self):
        self.assertEqual((["made-up-port"], ["others"], False), self.filtered("ar", f"الم{FARSI_YEH}ناء"))
        self.assertEqual((["made-up-city", "made-up-town"], ["others"], False), self.filtered("ar", f"الممل{KEHEH}ة"))

    def test_a_hindi_name_is_found_without_its_nukta_or_with_its_letter_precomposed(self):
        data = keyboard_index_data()
        for typed in (f"क{NUKTA}स्बा", "कस्बा", f"{QA}स्बा"):
            self.assertEqual((["made-up-town"], ["others"], False), self.filtered("hi", typed, data), typed)
        self.assertEqual((["made-up-oasis"], ["others"], False), self.filtered("hi", "नखलिस्तान", data))

    def test_a_closing_taa_marbuta_or_a_persian_ezafe_is_found_typed_with_a_heh(self):
        # An Arabic name's closing taa marbuta typed as a heh, as a Persian keyboard writes it.
        self.assertEqual((["made-up-oasis"], ["r-middle-east"], False), self.filtered("ar", f"الواح{HEH}"))
        self.assertEqual((["made-up-city"], ["others"], False), self.filtered("ar", f"المد{FARSI_YEH}ن{HEH}"))
        # The ezafe after a silent heh typed as ۀ, or as ه with the hamza above, finds a name that writes ه and the
        # joiner.
        data = keyboard_index_data()
        for typed in (f"واح{HEH_YEH_ABOVE}", f"واح{HEH}{HAMZA_ABOVE}"):
            self.assertEqual((["made-up-oasis"], ["others"], False), self.filtered("fa", typed, data), codes(typed))

    def test_the_page_script_folds_what_is_typed_as_the_keys_are_folded(self):
        # The page script's fold, run in Chrome over a name in each of the index's scripts, the letters each keyboard
        # writes its own way, the marks nobody types, Arabic's presentation forms, which NFKD writes as letters, ة and ۀ
        # in each form the fold meets them in, and every Quranic mark of the two ranges it leaves out.
        cases = ["Zürich", "İSTANBUL", "Xi’an", "Thāne", "Straße", "ΟΔΟΣ", "Ｔｏｋｙｏ", "New  York", "Saint-Denis",
                 "مكة المكرمة", "عُمان", "عمّان", "أبوظبي", "إسطنبول", "آمل", f"ال{TATWEEL}مدينة",
                 f"عربستان سعود{FARSI_YEH}", f"عربستان سعود{ALEF_MAKSURA}", f"شهر{KEHEH}", "امارات متحدهٔ عربی",
                 f"واحه{ZWNJ}{FARSI_YEH} ساختگ{FARSI_YEH}", "\ufbfc\ufb8f\ufef0\ufedb", "\u0610\u06d6\u06ed",
                 f"م{KEHEH}ہ م{KEHEH}رمہ", "ٹورانٹو", "\u09df\u09be", "\u09af\u09bc\u09be",
                 f"काल्पनिक क{NUKTA}स्बा", f"{QA}स्बा", f"न{KHHA}लिस्तान", "\u095b\u093f\u0932\u093e", "\u0929",
                 f"م{ARABIC_KAF}{TEH_MARBUTA}", f"م{KEHEH}{HEH}", f"جامع{HEH_YEH_ABOVE}", f"جامع{AE}{HAMZA_ABOVE}",
                 "\ufba5", f"جامع{HEH_YEH_ABOVE}{FATHA}", f"م{''.join(QURANIC_MARKS)}{ARABIC_KAF}{HEH}"]
        with open(os.path.join(SITE, "assets", "timetable.js"), encoding="utf-8") as f:
            fold = re.search(r"^  function fold\(text\) \{$.*?^  \}$", f.read(), re.S | re.M)
        self.assertIsNotNone(fold, "timetable.js has no fold(text) of its own")
        dom = dump_dom(f'<!doctype html><html><head><meta charset="utf-8"></head><body><p id="out"></p><script>{fold.group(0)}\n'
                       f'document.getElementById("out").textContent = encodeURIComponent(JSON.stringify({json.dumps(cases)}.map(fold)));'
                       '</script></body></html>')
        out = re.search(r'<p id="out">([^<]+)</p>', dom)
        self.assertIsNotNone(out, f"Chrome returned no folds: {dom[:200]!r}")
        self.assertEqual([timetables.fold(case) for case in cases], json.loads(urllib.parse.unquote(out.group(1))))


if __name__ == "__main__":
    unittest.main()
