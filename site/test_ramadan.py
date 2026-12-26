"""Tests of a city's Ramadan page (site/timetables.py, assets/ramadan.css, assets/timetable.js; spec §13) that need no
generated document: the page of a made-up city in ten languages, in ordinary numerals and out of them, with every day's
cells in the sheet's order; the words of the end of suhoor; the first day's line; the thirtieth's; the days gone; the
page between two Ramadans; --check's own look at both; and the page script, run with a fixed clock in headless Chrome
where there is one. Standard library only; the Pages workflow runs them before the build, and so can anyone:

    python3 site/test_ramadan.py

On a Mac alone, where scripts/test.sh runs the whole file, the printed sheet's layout is measured (PrintedSheetTest) and the site
is held to the app's own words and version (beside_the_app): neither a point measured in a Chrome that GitHub updates nor a
sentence the app has changed may hold back a build that carries corrected prayer times.

Every clock here is made up (ruling R69).
"""
import base64
import copy
import datetime
import functools
import hashlib
import importlib.util
import itertools
import json
import os
import re
import sys
import tempfile
import unittest
import unittest.mock
import xml.etree.ElementTree as ET

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import timetables  # noqa: E402
from test_timetables import (ARABIC_INDIC, CHROME, FIXED_CLOCK, SITE, SITE_LANGS, SLUG, UTC, WAITING_SLUG, WESTERN, clock, dump_dom,  # noqa: E402
                             index_document, language, made_up_document, made_up_waiting)

FIRST = datetime.date(2027, 2, 8)
RTL = ("ar", "ur", "fa")
SHEET = {
    "moon": "M0 1C2 3 4 5 6 7Z", "thirty": "M8 9C1 2 3 4 5 6Z", "markArch": "M1 2L3 4", "markCrescent": "M5 6C7 8 9 1 2 3Z",
    "colours": {"moon": "#ABCDEF", "thirty": "#FEDCBA"}, "tens": [11, 21],
    "lines": {lang: [-13.0, 28.0, 19.5] for lang in SITE_LANGS}, "numbers": {"moon-radius": 58.0, "body-size": 11.0, "code-modules": 3},
    "getCode": "M0 0L3 0 3 3 0 3ZM1 1L1 2 2 2 2 1Z", "getAddress": "https://taqwa.world/get/made-up/",
}


RESOURCES = os.path.join(SITE, "..", "shared", "src", "commonMain", "composeResources")


# For a test that compares the site with the app's own files, which are edited for the app's sake.
beside_the_app = unittest.skipUnless(sys.platform == "darwin", "the site is held to the app's words on a Mac, by scripts/test.sh")


@functools.cache
def app_strings(lang: str) -> dict:
    """The app's own strings in a language, by their name."""
    path = os.path.join(RESOURCES, "values" + ("" if lang == "en" else "-" + lang), "strings.xml")
    return {s.get("name"): "".join(s.itertext()) for s in ET.parse(path).getroot().iter("string")}


@functools.cache
def ramadan_names() -> dict:
    """The month's name in every language, as the app's Hijri date has it."""
    path = os.path.join(SITE, "..", "shared", "src", "commonMain", "kotlin", "world", "taqwa", "app", "hijri", "HijriMonthNames.kt")
    with open(path, encoding="utf-8") as f:
        names = [re.findall(r'"([^"]*)"', block)[8] for block in re.findall(r"UiLanguage\.\w+ to listOf\((.*?)\n    \)", f.read(), re.S)]
    return dict(zip(("en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi"), names, strict=True))


def month(today: str = "2027-02-01", digits: str = WESTERN, printed: bool = False, announced: dict = None, languages=SITE_LANGS,
          **changes) -> dict:
    """A made-up city's Ramadan as the generator writes it: every day has the same instants in UTC but for its minute,
    which is the day's own number, so that no two rows read alike."""
    first = datetime.date.fromisoformat(announced["first"]) if announced else FIRST
    facts, days = [], []
    for i in range(30):
        date = first + datetime.timedelta(days=i)

        def utc(hour: int) -> int:
            return int(datetime.datetime(date.year, date.month, date.day, hour, i + 1, tzinfo=UTC).timestamp())
        epochs = [utc(h) for h in (5, 7, 12, 15, 17, 18)]
        f = {"date": date.isoformat(), "friday": date.weekday() == 4, "offset": 0, "epochs": epochs, "asrOther": utc(16),
             "endOfEating": utc(4), "imsak": utc(3) if printed else None, "stop": "imsak" if printed else "endOfEating", "setByRule": []}
        facts.append(f)
        days.append({"n": timetables.digits(i + 1, digits), "short": f"day {date.isoformat()}", "date": date.isoformat(),
                     "times": [clock(e, digits) for e in epochs], "asrOther": clock(f["asrOther"], digits),
                     "endOfEating": clock(f["endOfEating"], digits), "imsak": clock(f["imsak"], digits) if printed else None})
    page = {
        "locale": "en-GB", "digits": digits, "city": "Made-up City", "country": "United Kingdom", "ramadan": "Ramadan",
        "year": timetables.digits(1448, digits), "range": "the range", "firstDay": f"long {first.isoformat()}",
        "noted": f"long {announced['noted']}" if announced else None, "today": f"long {today}", "method": "Made-up Authority",
        "asrSchool": None, "members": [], "prayers": ["Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"],
        "strings": {"whoseTitle": "Made-up Authority timetable", "notAffiliated": "Taqwa is not affiliated with Made-up Authority.",
                    "setByRule": "Set by rule"},
        "days": days,
    }
    out = {"slug": SLUG, "country": "GB", "timeZone": "Europe/London", "languages": list(languages), "method": "made.up", "entryClass": "B",
           "republisher": None, "partlyRepublisher": None, "year": 1448, "first": first.isoformat(), "announced": announced,
           "today": today, "printedImsak": printed, "days": facts, "pages": {lang: copy.deepcopy(page) for lang in languages}}
    out.update(changes)
    return out


def between(languages=SITE_LANGS) -> dict:
    """The made-up city's address between two Ramadans."""
    heading = {k: v for k, v in month()["pages"]["en"].items() if k in ("locale", "digits", "city", "country", "ramadan")}
    return {"slug": SLUG, "country": "GB", "languages": list(languages), "year": 1449, "over": False, "entryClass": "B",
            "pages": {lang: dict(heading, year="1449") for lang in languages}}


# The app's version from which it has what a Ramadan page says of it, and the one before.
RAMADAN_APP, OLDER_APP = (1, 10, 0), (1, 9, 0)


def site(shown: dict = None, after: dict = None, app: tuple = RAMADAN_APP, now: str = None) -> timetables.Timetables:
    """The Timetables of the made-up city with a page of its own in every language of its Ramadan page, beside the app at `app`,
    of a document written at `now`, on the first of February where none is given."""
    document = made_up_document([(2027, 2)], "2027-02-01")
    document["generated"] = now or document["generated"]
    city = document["cities"][0]
    city["languages"] = list((shown or after)["languages"])
    city["pages"] = {lang: city["pages"]["en"] for lang in city["languages"]}
    document["proof"] = index_document()["proof"]  # for the checks page, which test_timetables.py tests
    document["ramadan"] = {"sheet": SHEET, "cities": [shown] if shown else [], "after": [after] if after else [], "without": []}
    return timetables.Timetables({lang: language(lang) for lang in SITE_LANGS}, document, app=app)


def pages(data: timetables.Timetables) -> dict:
    """Every Ramadan page the site writes for the made-up city, as write_page takes it, by its language."""
    written = {}

    def write_page(langs, lang, template, out_dir, **page):
        if out_dir.endswith("/ramadan/"):
            written[lang] = dict(page, out_dir=out_dir)
    data.build_ramadan("", write_page)
    return written


def body(lang: str = "en", **changes) -> str:
    return pages(site(month(**changes)))[lang]["body"]


def text(markup: str) -> str:
    """The words of a piece of markup, its no-break spaces kept."""
    return re.sub(r"[ \n]+", " ", re.sub(r"<[^>]*>", "", markup)).strip()


def table(html: str) -> tuple:
    """The wide table's heads, and its thirty rows as (attributes, cells)."""
    t = re.search(r'<table class="tt">(.*?)</table>', html, re.S).group(1)
    heads = [text(h) for h in re.findall(r"<th scope=\"col\"[^>]*>(.*?)</th>", t, re.S)]
    rows = [(attrs, [text(c) for c in re.findall(r"<t[hd][^>]*>(.*?)</t[hd]>", row, re.S)])
            for attrs, row in re.findall(r'<tr data-d="([^>]*)>(.*?)</tr>', t, re.S)]
    return heads, rows


def cards(html: str) -> list:
    """The phone's thirty days, as (attributes, day number, end of suhoor, iftar, the five others)."""
    out = []
    for attrs, inner in re.findall(r'<details data-d="([^>]*)>(.*?)</details>', html, re.S):
        big = [text(b) for b in re.findall(r'<span class="rm-big">(.*?)</span>', inner)]
        out.append((attrs, text(re.search(r"<b>(.*?)</b>", inner).group(1)), *big, re.findall(r"<dd>(.*?)</dd>", inner)))
    return out


def quiet_line(html: str) -> str:
    return text(re.search(r'<p class="rm-first">(.*?)</p>', html, re.S).group(1))


class RamadanPageTest(unittest.TestCase):
    def test_a_page_stands_under_the_citys_in_the_same_languages(self):
        written = pages(site(month(languages=("en", "ar", "fr"))))
        self.assertEqual({"en", "ar", "fr"}, set(written))
        self.assertEqual(f"ar/prayer-times/{SLUG}/ramadan/", written["ar"]["out_dir"])
        twins = {"en": f"prayer-times/{SLUG}/ramadan/", "ar": f"ar/prayer-times/{SLUG}/ramadan/", "fr": f"fr/prayer-times/{SLUG}/ramadan/"}
        self.assertEqual(twins, written["fr"]["twins"])
        # A language the city has no page in leads to that language's list of the Ramadan pages.
        self.assertEqual("tr/ramadan/", written["en"]["picker"]["tr"])
        self.assertEqual("ramadan", written["en"]["out_dir"].strip("/").rpartition("/")[2])
        self.assertRegex(written["en"]["head"], r'href="\{root\}assets/ramadan\.css\?v=[0-9a-f]{10}"')

    def test_the_table_is_the_sheets_nine_columns_in_its_order(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            heads, rows = table(body(lang))
            self.assertEqual(["Ramadan", t["ramadan_date"], t["ramadan_suhoor_ends"], "Fajr", "Sunrise", "Dhuhr", "Asr",
                              "Maghrib" + t["ramadan_iftar"], "Isha"], heads, lang)
            self.assertEqual(30, len(rows))
            for i, (_, cells) in enumerate(rows):
                m = f"{i + 1:02d}"
                date = (FIRST + datetime.timedelta(days=i)).isoformat()
                self.assertEqual([str(i + 1), f"day {date}" + ("*" if i == 29 else ""), f"4:{m}", f"5:{m}", f"7:{m}", f"12:{m}", f"15:{m}",
                                  f"17:{m}", f"18:{m}"], cells)

    def test_the_phones_list_has_the_tables_cells(self):
        for digits in (WESTERN, ARABIC_INDIC):
            html = body("ar", digits=digits)
            _, rows = table(html)
            for (_, cells), (_, n, stop, iftar, others) in zip(rows, cards(html), strict=True):
                self.assertEqual(cells, [n, cells[1], stop, *others[:4], iftar, others[4]])

    def test_a_screen_reader_hears_the_name_of_each_of_a_days_two_times_before_it(self):
        """The heads over the phone's list are read once, far above the day; the words stand in no eye's way (class sr)."""
        for printed in (False, True):
            for lang, page in pages(site(month(printed=printed))).items():
                t = language(lang)["timetable"]
                stop, iftar = t["ramadan_imsak" if printed else "ramadan_suhoor_ends"], t["ramadan_iftar"]
                lines = re.findall(r'<summary class="rm-line">(.*?)</summary>', page["body"], re.S)
                self.assertEqual(30, len(lines))
                for i, line in enumerate(lines):
                    named = re.findall(r'<span class="sr">([^<]*)</span><span class="rm-big">([^<]*)</span>', line)
                    self.assertEqual([(stop, f"{3 if printed else 4}:{i + 1:02d}"), (iftar, f"17:{i + 1:02d}")], named, lang)

    def test_the_column_is_called_imsak_only_where_every_day_has_a_printed_one(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertEqual(t["ramadan_imsak"], table(body(lang, printed=True))[0][2])
            self.assertIn(f'<span>{t["ramadan_imsak"]}</span>', body(lang, printed=True))
            self.assertEqual("3:01", table(body(lang, printed=True))[1][0][1][2])
            # The word itself in the five languages the app says it in, and the plain phrase in the others.
            self.assertEqual(lang in ("en", "ar", "fr", "id", "ms"), t["ramadan_imsak"] != t["ramadan_suhoor_ends"], lang)

    def test_nothing_says_at_maghrib_for_the_end_of_suhoor(self):
        for lang in SITE_LANGS:
            self.assertNotIn("Maghrib", language(lang)["timetable"]["ramadan_suhoor_ends"])

    @beside_the_app
    def test_the_shared_words_are_the_apps(self):
        """Where this tree's app has the words of its Ramadan sheet, the site says the same ones."""
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            app = app_strings(lang)
            for ours, theirs in (("ramadan_imsak",) * 2, ("ramadan_suhoor_ends",) * 2, ("ramadan_iftar",) * 2,
                                 ("ramadan_date", "pdf_head_date"), ("ramadan_fold", "month_fold"), ("ramadan_thirtieth", "pdf_row30_line"),
                                 ("ramadan_get", "pdf_get_taqwa"), ("ramadan_asr_school", "pdf_asr_school")):
                if theirs in app:
                    first = {"ramadan_fold": "{first}", "ramadan_asr_school": "{school}"}.get(ours, "{day}")
                    filled = app[theirs].replace("%1$s", first).replace("%2$s", "{last}")
                    self.assertEqual(filled, t[ours], f"{lang} {ours}")
            if "pdf_made_on" in app:
                # The app's sheet says its version too, in the sentence before; what paper does not do is said in the same words.
                after = [re.split("[.۔।] ", said, maxsplit=1)[1] for said in (app["pdf_made_on"], t["ramadan_made_on"])]
                self.assertEqual(*after, lang)
                # Where the app names itself after the date, the words before the date stand alone and are the same too.
                if app["pdf_made_on"].index("%1$s") < app["pdf_made_on"].index("%2$s"):
                    self.assertEqual(app["pdf_made_on"].split("%1$s")[0], t["ramadan_made_on"].split("{date}")[0], lang)

    # ── The first day ──

    def test_one_quiet_line_says_the_first_day_is_expected(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertEqual(t["ramadan_expected"].replace("{date}", "long 2027-02-08") + " " + t["ramadan_shift"], quiet_line(body(lang)))

    def test_from_the_first_day_on_nothing_is_expected_any_more(self):
        t = language("en")["timetable"]
        for today in ("2027-02-08", "2027-02-20", "2027-03-11"):
            self.assertEqual(t["ramadan_counted"].replace("{date}", "long 2027-02-08") + " " + t["ramadan_shift"], quiet_line(body(today=today)))

    def test_an_announced_day_is_said_with_its_country_and_the_date_of_the_note(self):
        note = {"first": "2027-02-09", "noted": "2027-02-08"}
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            line = (t["ramadan_announced"].replace("{country}", "United Kingdom").replace("{date}", "long 2027-02-09")
                    .replace("{noted}", "long 2027-02-08"))
            self.assertEqual(line + " " + t["ramadan_shift"], quiet_line(body(lang, announced=note)))

    def test_the_thirtieth_is_quiet_and_says_that_it_may_not_come(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            html = body(lang)
            self.assertIn(timetables.fill(t["ramadan_thirtieth"], day="30 Ramadan"), html)
            marked = [i + 1 for i, (attrs, _) in enumerate(table(html)[1]) if re.search(r"\blast\b", attrs)]
            self.assertEqual([30], marked)
            self.assertEqual([30], [i + 1 for i, card in enumerate(cards(html)) if re.search(r"\blast\b", card[0])])

    # ── The day the page was built ──

    def test_before_the_month_no_day_is_marked_and_nothing_is_folded(self):
        html = body(today="2027-02-07")
        self.assertNotIn("is-today", html)
        self.assertNotIn('class="past', html)
        self.assertNotIn(" open", html)
        self.assertEqual(2, len(re.findall(r'class="fold"[^>]* hidden', html)))

    def test_the_built_day_is_marked_and_the_days_gone_have_one_control(self):
        html = body(today="2027-02-15")
        rows = table(html)[1]
        self.assertEqual([8], [i + 1 for i, (attrs, _) in enumerate(rows) if "is-today" in attrs and 'aria-current="date"' in attrs])
        self.assertEqual(list(range(1, 8)), [i + 1 for i, (attrs, _) in enumerate(rows) if re.search(r"\bpast\b", attrs)])
        day = cards(html)
        self.assertEqual([8], [i + 1 for i, card in enumerate(day) if card[0].endswith(" open")])
        self.assertEqual(list(range(1, 8)), [i + 1 for i, card in enumerate(day) if re.search(r"\bpast\b", card[0])])
        self.assertEqual(["1–7 Ramadan"] * 2, [text(s) for s in re.findall(r'<summary class="rm-fold">.*?<span>(.*?)</span>', html, re.S)])
        self.assertNotIn(" hidden>", re.search(r'<tr class="fold".*?</tr>', html, re.S).group(0))

    def test_fewer_than_three_days_gone_stay_in_place(self):
        self.assertEqual(2, len(re.findall(r'class="fold"[^>]* hidden', body(today="2027-02-10"))))
        self.assertEqual(0, len(re.findall(r'class="fold"[^>]* hidden', body(today="2027-02-11"))))

    def test_after_the_month_every_day_reads_as_it_did_before_it(self):
        html = body(today="2027-03-11")
        for mark in ("is-today", 'class="past', " open"):
            self.assertNotIn(mark, html)

    # ── The frame and the drawing ──

    def test_the_drawing_is_the_documents_hidden_from_a_screen_reader_and_never_mirrored(self):
        for lang in ("en", "ar"):
            html = body(lang)
            svg = re.search(r'<svg class="rm-moon".*?</svg>', html, re.S).group(0)
            self.assertIn('aria-hidden="true"', svg)
            self.assertEqual([SHEET["moon"], SHEET["thirty"]], re.findall(r' d="([^"]*)"', svg))
            self.assertNotIn("transform", svg)
            self.assertNotIn("#", svg)

    def test_no_path_of_the_drawing_has_a_second_home(self):
        for name in ("timetables.py", "assets/ramadan.css", "build.py"):
            with open(os.path.join(SITE, name), encoding="utf-8") as f:
                source = f.read()
            for piece in ("28.7 34.94", "22.18 40.12", "429.1 399.2", "85.03", "65.49", "45.67", "142.07", "M13 0L16 0", "get/ramadan"):
                self.assertNotIn(piece, source, name)

    def test_the_stylesheets_numbers_come_from_the_document(self):
        css = site(month()).sheet_css()
        for line in ("--moon-radius: 58", "--body-size: 11", "--moon-colour: #ABCDEF", "--thirty-colour: #FEDCBA"):
            self.assertIn(line + ";", css)
        self.assertIn(":root:lang(ur) { --title-line: -13; --place-line: 28; --range-line: 19.5; }", css)

    def test_the_stylesheets_address_changes_with_the_drawings_numbers(self):
        def address(sheet: dict) -> str:
            data = site(month())
            data.sheet = sheet
            return re.search(r"ramadan\.css\?v=\w+", pages(data)["en"]["head"]).group(0)
        self.assertEqual(address(SHEET), address(copy.deepcopy(SHEET)))
        self.assertNotEqual(address(SHEET), address(dict(SHEET, numbers=dict(SHEET["numbers"], **{"body-size": 12.0}))))

    @unittest.skipIf(importlib.util.find_spec("markdown") is None, "site/build.py needs the markdown package")
    def test_a_page_without_the_ramadan_stylesheet_is_written_into_an_empty_folder(self):
        """The 404 and the download links ask nothing of the stylesheet the Ramadan pages alone load: test_csp.py writes them so."""
        import build
        langs = build.load_languages()
        build.asset_versions.cache_clear()
        self.addCleanup(build.asset_versions.cache_clear)
        with tempfile.TemporaryDirectory() as out, unittest.mock.patch.object(build, "OUT", out):
            with open(os.path.join(SITE, "templates", "base.html"), encoding="utf-8") as f:
                build.build_404(langs, f.read())
            build.build_get_pages(langs)
            self.assertTrue(os.path.isfile(os.path.join(out, "404.html")))
            self.assertGreater(len(os.listdir(os.path.join(out, "get"))), 1)

    @unittest.skipIf(importlib.util.find_spec("markdown") is None, "site/build.py needs the markdown package")
    def test_the_stylesheet_served_is_the_one_its_address_names(self):
        import build
        data = site(month())
        with tempfile.TemporaryDirectory() as out, unittest.mock.patch.object(build, "OUT", out):
            os.mkdir(os.path.join(out, "assets"))
            build.write_ramadan_css(data)
            with open(os.path.join(out, "assets", "ramadan.css"), "rb") as f:
                served = f.read()
        self.assertTrue(served.startswith(data.sheet_css().encode()))
        self.assertIn(f"ramadan.css?v={hashlib.sha256(served).hexdigest()[:10]}", pages(data)["en"]["head"])

    def test_the_tens_carry_their_marks_in_both_lists(self):
        html = body()
        for rows in ([attrs for attrs, _ in table(html)[1]], [card[0] for card in cards(html)]):
            self.assertEqual([11, 21], [i + 1 for i, attrs in enumerate(rows) if re.search(r"(?<!-)\bten\b", attrs)])
            self.assertEqual([10, 20], [i + 1 for i, attrs in enumerate(rows) if re.search(r"\bbefore-ten\b", attrs)])

    def test_the_trail_leads_to_the_city_and_the_index(self):
        for lang in SITE_LANGS:
            written = pages(site(month()))[lang]
            crumbs = re.search(r'<nav class="crumbs".*?</nav>', written["body"], re.S).group(0)
            self.assertEqual(["../../", "../"], re.findall(r'href="([^"]*)"', crumbs))
            self.assertIn('<span aria-current="page">Ramadan</span>', crumbs)
            data = json.loads(re.search(r'<script type="application/ld\+json">(.*?)</script>', written["head"], re.S).group(1))
            root = "https://taqwa.world/" + ("" if lang == "en" else lang + "/") + "prayer-times/"
            self.assertEqual([root, root + SLUG + "/"], [item["item"] for item in data["itemListElement"][:2]])

    def app_card(self, lang: str, **with_) -> str:
        """What the app's card of the made-up city's page says: the same times are in the app ("same"), or what the app has all year ("app")."""
        t = language(lang)["timetable"]
        html = pages(site(**with_))[lang]["body"]
        card = re.search(r'<section class="app".*?</section>', html, re.S).group(0)
        self.assertIn(t["cta_button"], card)
        said = [name for name, words in (("same", t["ramadan_app"]), ("app", timetables.fill(t["waiting_app_body"], city="Made-up City"))) if words in html]
        self.assertEqual(1, len(said), f"{lang} {said}")
        return said[0]

    def test_the_app_card_says_the_same_times_are_in_the_app_once_they_are(self):
        """Version 1.9.0 has no end of suhoor: until the tree has 1.10.0 the card says what the app does have, in the waiting pages' words."""
        for app in (OLDER_APP, (1, 9, 12), RAMADAN_APP, (2, 0, 0)):
            for lang in SITE_LANGS:
                self.assertEqual("same" if app >= RAMADAN_APP else "app", self.app_card(lang, shown=month(), app=app, now="2027-02-08T12:07:00Z"), f"{lang} {app}")

    def test_the_card_waits_for_the_day_on_which_the_app_opens_the_month(self):
        """The app opens the month at the start of the day fifteen days before the first, 24 January for 8 February, so that it can be printed
        in time (its spec 01, 1.3). The page says so from that day's Maghrib, at 17:01 in the made-up city: never before the app."""
        self.assertEqual(15, timetables.RAMADAN_APP_OPENS)
        for now, says in (("2026-12-26T00:07:00Z", "app"), ("2027-01-24T17:00:59Z", "app"), ("2027-01-24T17:01:00.123456789Z", "same"),
                          ("2027-02-08T00:07:00Z", "same"), ("2027-03-10T06:07:00Z", "same")):
            self.assertEqual(says, self.app_card("en", shown=month(), now=now), now)

    def test_the_card_goes_by_the_first_day_noted_for_the_country(self):
        later = month(announced={"first": "2027-02-09", "noted": "2027-01-20"})
        for now, says in (("2027-01-24T18:07:00Z", "app"), ("2027-01-25T18:07:00Z", "same")):
            self.assertEqual(says, self.app_card("en", shown=later, now=now), now)

    def test_the_card_ends_with_the_apps_month(self):
        """The app closes the month at the end of the later Eid day, the day after the thirtieth: 10 March for a first day of 8 February. The page
        still stands for some days, and from that day's Maghrib, at 17:30 in the made-up city, it says again what the app has all year."""
        later = month(announced={"first": "2027-02-09", "noted": "2027-02-07"})
        for shown, now, says in ((month(), "2027-03-09T18:07:00Z", "same"), (month(), "2027-03-10T17:29:59Z", "same"), (month(), "2027-03-10T17:30:00Z", "app"),
                                 (month(), "2027-03-11T00:07:00Z", "app"), (month(), "2027-03-13T00:07:00Z", "app"),
                                 (later, "2027-03-11T12:07:00Z", "same"), (later, "2027-03-12T00:07:00Z", "app")):
            self.assertEqual(says, self.app_card("en", shown=shown, now=now), f"{shown['first']} {now}")

    def test_the_sheet_goes_on_naming_the_app_after_its_month(self):
        """Its last line is about corrected times, which the app has all year."""
        html = pages(site(month(), now="2027-03-13T00:07:00Z"))["en"]["body"]
        self.assertIn(timetables.fill(language("en")["timetable"]["ramadan_made_on"], date="long 2027-02-01"), html)

    def test_one_number_moves_the_day_on_the_page(self):
        with unittest.mock.patch.object(timetables, "RAMADAN_APP_OPENS", 1):
            for now, says in (("2027-02-07T12:07:00Z", "app"), ("2027-02-07T18:07:00Z", "same")):
                self.assertEqual(says, self.app_card("en", shown=month(), now=now), now)

    def test_the_sheet_sends_nobody_to_an_app_that_lacks_its_times(self):
        for app, key, other in ((OLDER_APP, "ramadan_made_on_site", "ramadan_made_on"), (RAMADAN_APP, "ramadan_made_on", "ramadan_made_on_site")):
            for lang, page in pages(site(month(), app=app)).items():
                t = language(lang)["timetable"]
                self.assertIn(timetables.fill(t[key], date="long 2027-02-01"), page["body"], lang)
                self.assertNotIn(timetables.fill(t[other], date="long 2027-02-01"), page["body"], lang)
                self.assertIn("taqwa.world", t["ramadan_made_on_site"])

    @beside_the_app
    def test_the_apps_version_is_the_trees_own(self):
        """Nobody switches the sentences by hand: they follow the version the release cut writes (scripts/version-files.sh)."""
        self.assertEqual(app_strings("en")["settings_version_value"], ".".join(str(n) for n in timetables.app_version()))
        document = made_up_document([(2027, 2)], "2027-02-01")
        self.assertEqual(timetables.app_version() >= RAMADAN_APP, timetables.Timetables({"en": language("en")}, document).app_has_ramadan)

    def test_a_version_that_cannot_be_read_stops_the_build(self):
        with tempfile.TemporaryDirectory() as folder:
            for name, text_of in (("none", "android { }"), ("two", 'versionName = "1.9.0"\nversionName = "1.10.0"\n'), ("name", 'versionName = "ten"\n')):
                path = os.path.join(folder, name)
                with open(path, "w", encoding="utf-8") as f:
                    f.write(text_of)
                with self.assertRaises(timetables.DataError):
                    timetables.app_version(path)

    def test_the_foot_says_whose_times_these_are_and_the_sheet_when_it_was_made(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            html = body(lang)
            self.assertEqual(2, html.count("<b>Made-up Authority timetable</b>"))
            sheet = html[html.index('<div class="rm-sheet-foot"'):]
            self.assertIn(timetables.fill(t["ramadan_made_on"], date="long 2027-02-01"), sheet)
            prefix = "" if lang == "en" else lang + "/"
            self.assertIn(f"taqwa.world/{prefix}prayer-times/{SLUG}/ramadan/", sheet)
            self.assertIn(SHEET["markArch"], sheet)

    def test_the_source_line_ends_with_the_school_of_asr_where_the_document_names_one(self):
        """London's timetable prints both schools' Asr and the page has the later: on the page and on the sheet that is passed on, it says so."""
        for lang in SITE_LANGS:
            shown = month()
            shown["pages"][lang]["asrSchool"] = "Made-up School"
            html = pages(site(shown))[lang]["body"]
            said = language(lang)["timetable"]["ramadan_asr_school"].replace("{school}", "Made-up School")
            self.assertEqual(2, len(re.findall(r"<p><b>Made-up Authority timetable</b>[^<]*" + re.escape(said) + "</p>", html)), lang)
            self.assertNotIn(language(lang)["timetable"]["ramadan_asr_school"].split("{school}")[0], body(lang).split('<div class="rm-foot">')[1], lang)

    def test_the_sheets_foot_has_one_code_that_can_be_tapped_and_the_words_that_name_the_app(self):
        """Drawn in one path, so that no seam shows between two of its squares; the words are the link's name, and the drawing has none."""
        for lang in SITE_LANGS:
            html = body(lang)
            link = re.search(r'<a class="rm-get" href="([^"]*)"><svg class="rm-code" viewBox="0 0 3 3"([^>]*)>(.*?)</svg><b>([^<]*)</b></a>', html)
            self.assertIsNotNone(link, lang)
            address, attributes, drawing, words = link.groups()
            self.assertEqual(SHEET["getAddress"], address)
            self.assertIn('aria-hidden="true"', attributes)
            self.assertEqual(f'<path d="{SHEET["getCode"]}"/>', drawing)
            self.assertEqual(language(lang)["timetable"]["ramadan_get"], words)
            self.assertEqual(1, html.count(SHEET["getAddress"]))
            self.assertGreater(html.index(link.group(0)), html.index('<div class="rm-sheet-foot"'), lang)

    def test_a_time_set_by_rule_carries_the_mark_and_the_foot_says_what_it_is(self):
        self.assertNotIn("†", body())
        changed = month()
        changed["days"][3]["setByRule"] = [0, 5]
        html = pages(site(changed))["en"]["body"]
        cells = table(html)[1][3][1]
        self.assertEqual(["4:04†", "5:04†", "18:04†"], [cells[2], cells[3], cells[8]])
        _, _, stop, iftar, others = cards(html)[3]
        self.assertEqual(["4:04†", "17:04", "5:04†", "18:04†"], [stop, iftar, others[0], others[4]])
        self.assertEqual(2, html.count("† Set by rule"))  # under the page's table and in the sheet's foot
        self.assertEqual(8, html.count("†"))

    def test_the_end_of_suhoor_carries_the_mark_only_where_it_follows_a_fajr_set_by_rule(self):
        """The end of eating is worked out from Fajr; an imsak its authority prints stands on its own, and so does a day whose Isha alone is set."""
        for printed, by_rule in ((True, [0]), (False, [5]), (False, [4])):
            changed = month(printed=printed)
            changed["days"][3]["setByRule"] = by_rule
            html = pages(site(changed))["en"]["body"]
            self.assertNotIn("†", table(html)[1][3][1][2] + cards(html)[3][2], (printed, by_rule))
        changed = month()
        changed["days"][3]["setByRule"] = [0]
        self.assertEqual([], timetables.check_page(CheckTest.REL, pages(site(changed))["en"]["body"], site(changed)))

    def test_the_heading_is_the_month_the_city_and_the_range(self):
        written = pages(site(month()))["en"]
        self.assertEqual("Ramadan 1448 · Made-up City", text(re.search(r"<h1>.*?</h1>", written["body"], re.S).group(0)))
        self.assertIn('<p class="city-meta">the range</p>', written["body"])
        self.assertIn("the range", written["meta"]["description"])

    def test_no_style_and_no_script_stands_in_the_page_itself(self):
        html = body()
        self.assertNotIn("style=", html)
        self.assertNotIn("<style", html)
        self.assertEqual(['<script src="{root}assets/timetable.js?v={script_version}" defer>'], re.findall(r"<script[^>]*>", html))

    def test_clocks_an_hour_off_are_corrected_here_too(self):
        c = month(languages=("en",))
        for day, facts in zip(c["pages"]["en"]["days"], c["days"]):
            day["times"] = [clock(e, WESTERN, 1) for e in facts["epochs"]]
        data = site(c)
        self.assertEqual("17:01", data.ramadan[0]["pages"]["en"]["days"][0]["times"][4])


class BetweenRamadansTest(unittest.TestCase):
    def test_it_says_there_are_no_times_yet_and_leads_to_the_citys_page(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            written = pages(site(after=between()))[lang]
            html = written["body"]
            self.assertIn(timetables.fill(t["waiting_heading"], month="Ramadan 1449"), html)
            self.assertIn(t["ramadan_waiting"], html)
            self.assertIn(f'<a class="pill small" href="../">{timetables.fill(t["h1"], city="Made-up City")}</a>', html)
            self.assertIn("1449", written["meta"]["title"])

    def test_it_has_no_time_no_table_and_no_script(self):
        html = pages(site(after=between()))["en"]["body"]
        self.assertIsNone(re.search(r"\d{1,2}:\d{2}", text(html)))
        for piece in ("<table", "<details", "<script", "<button"):
            self.assertNotIn(piece, html)


class CheckTest(unittest.TestCase):
    REL = f"prayer-times/{SLUG}/ramadan/index.html"

    def test_check_page_holds_the_page_to_its_document(self):
        data = site(month())
        html = pages(data)["en"]["body"]
        self.assertEqual([], timetables.check_page(self.REL, html, data))
        broken = {
            "a day gone": html.replace(re.search(r'<tr data-d="2027-02-09".*?</tr>', html, re.S).group(0), ""),
            "a clock changed": html.replace(">17:05<", ">17:06<", 1),
            "no way to the city's page": html.replace('href="../"', 'href="../../"'),
            "no app card": html.replace('<section class="app"', '<section class="ap"'),
            "no first day": html.replace('class="rm-first"', 'class="rm-last"'),
            "no code on the sheet": html.replace('class="rm-get"', 'class="rm-got"'),
            "a code that leads elsewhere": html.replace(SHEET["getAddress"], "https://taqwa.world/get/"),
        }
        for name, text_of in broken.items():
            self.assertNotEqual([], timetables.check_page(self.REL, text_of, data), name)

    def test_check_page_asks_for_the_school_of_asr_where_the_document_names_one(self):
        shown = month()
        shown["pages"]["en"]["asrSchool"] = "Made-up School"
        data = site(shown)
        html = pages(data)["en"]["body"]
        self.assertEqual([], timetables.check_page(self.REL, html, data))
        self.assertNotEqual([], timetables.check_page(self.REL, html.replace("Made-up School", "", 1), data))

    def test_a_document_that_does_not_say_whether_the_school_is_known_is_refused(self):
        shown = month()
        del shown["pages"]["en"]["asrSchool"]
        with self.assertRaises(timetables.DataError):
            site(shown)

    def test_check_page_holds_the_page_between_two_ramadans_to_having_no_time(self):
        data = site(after=between())
        html = pages(data)["en"]["body"]
        self.assertEqual([], timetables.check_page(self.REL, html, data))
        self.assertNotEqual([], timetables.check_page(self.REL, html.replace("</main>", "<p>17:05</p></main>"), data))

    def test_a_ramadan_page_the_document_does_not_have_is_a_problem(self):
        data = site(month())
        self.assertNotEqual([], timetables.check_page("prayer-times/elsewhere/ramadan/index.html", "", data))

    def test_a_document_from_before_this_key_is_refused(self):
        document = made_up_document([(2027, 2)], "2027-02-01")
        del document["ramadan"]
        with self.assertRaises(timetables.DataError):
            timetables.Timetables({"en": language("en")}, document)


@unittest.skipUnless(CHROME, "no Chrome to run the page script in")
class RamadanScriptTest(unittest.TestCase):
    """The page script on the reader's day, on a page built on the 2nd of the month."""

    def run_at(self, instant: str, lang: str = "en", **changes) -> str:
        with open(os.path.join(SITE, "assets", "timetable.js"), encoding="utf-8") as f:
            script = f.read()
        html = body(lang, today="2027-02-09", **changes)
        html = re.sub(r"<script src=.*?</script>", lambda _: f"<script>{script}</script>", html)
        ms = int(datetime.datetime.fromisoformat(instant.replace("Z", "+00:00")).timestamp() * 1000)
        dom = dump_dom(f'<!doctype html><html lang="{lang}"><head><meta charset="utf-8">{FIXED_CLOCK % ms}</head><body>{html}</body></html>')
        self.assertIn("</main>", dom)
        return dom[:dom.index("</main>")]

    @staticmethod
    def marked(rows: list, mark: str) -> list:
        return [i + 1 for i, attrs in enumerate(rows) if re.search(rf"(?<![-\w]){mark}(?![-\w])", attrs)]

    def test_the_readers_day_is_marked_and_opened_and_the_days_gone_fold(self):
        dom = self.run_at("2027-02-15T12:00:00Z")
        for rows in ([a for a, _ in table(dom)[1]], [c[0] for c in cards(dom)]):
            self.assertEqual([8], self.marked(rows, "is-today"))
            self.assertEqual([8], self.marked(rows, "aria-current"))
            self.assertEqual(list(range(1, 8)), self.marked(rows, "past"))
        self.assertEqual([8], self.marked([c[0] for c in cards(dom)], "open"))
        self.assertEqual(["1–7 Ramadan"] * 2, [text(s) for s in re.findall(r'<summary class="rm-fold">.*?<span>(.*?)</span>', dom, re.S)])
        self.assertEqual(0, len(re.findall(r'class="fold"[^>]* hidden', dom)))
        self.assertNotRegex(dom, r'<button[^>]* hidden')

    def test_the_day_is_the_citys_own(self):
        dom = self.run_at("2027-02-15T23:30:00Z", timeZone="Asia/Jakarta")
        self.assertEqual([9], self.marked([a for a, _ in table(dom)[1]], "is-today"))

    def test_the_fold_is_written_in_the_pages_digits(self):
        dom = self.run_at("2027-02-15T12:00:00Z", "ar", digits=ARABIC_INDIC)
        self.assertIn("من ١ إلى ٧ رمضان", dom)

    def test_outside_the_month_no_day_is_marked(self):
        for instant in ("2027-02-07T12:00:00Z", "2027-03-10T12:00:00Z"):
            dom = self.run_at(instant)
            for rows in ([a for a, _ in table(dom)[1]], [c[0] for c in cards(dom)]):
                self.assertEqual([], self.marked(rows, "is-today") + self.marked(rows, "past") + self.marked(rows, "open"))
            self.assertEqual(2, len(re.findall(r'class="fold"[^>]* hidden', dom)))


def sheet_numbers() -> dict:
    """The sheet's own measures, read out of the app's CrescentSheet.kt and GetTaqwaCode.kt: the made-up SHEET above has no drawing
    to print."""
    numbers = {}
    for name, prefix in (("CrescentSheet.kt", ""), ("GetTaqwaCode.kt", "code-")):
        path = os.path.join(SITE, "..", "shared", "src", "commonMain", "kotlin", "world", "taqwa", "app", "ramadan", "sheet", name)
        with open(path, encoding="utf-8") as f:
            found = re.findall(r"const val (\w+): (?:Float|Int) = (-?[\d.]+)f?", f.read())
        numbers.update({prefix + name.lower().replace("_", "-"): float(value) for name, value in found})
    return numbers


def short_dates(lang: str) -> list:
    """The thirty dates from FIRST as the document writes them on the page: how far a date stands above and below its line
    is its own letters' doing, and differs from day to day."""
    pattern, february, march, days = {
        "en": ("{w} {d} {m}", "Feb", "Mar", "Mon Tue Wed Thu Fri Sat Sun"),
        "ar": ("{w}، {d} {m}", "فبراير", "مارس", "الاثنين الثلاثاء الأربعاء الخميس الجمعة السبت الأحد"),
        "fr": ("{w} {d} {m}", "févr.", "mars", "lun. mar. mer. jeu. ven. sam. dim."),
        "tr": ("{d} {m} {w}", "Şub", "Mar", "Pzt Sal Çar Per Cum Cmt Paz"),
        "id": ("{w}, {d} {m}", "Feb", "Mar", "Sen Sel Rab Kam Jum Sab Min"),
        "ur": ("{w}، {d} {m}", "فروری", "مارچ", "پیر منگل بدھ جمعرات جمعہ ہفتہ اتوار"),
        "bn": ("{w}, {d} {m}", "ফেব", "মার্চ", "সোম মঙ্গল বুধ বৃহস্পতি শুক্র শনি রবি"),
        "fa": ("{w} {d} {m}", "فوریه", "مارس", "دوشنبه سه\u200cشنبه چهارشنبه پنجشنبه جمعه شنبه یکشنبه"),
        "ms": ("{w}, {d} {m}", "Feb", "Mac", "Isn Sel Rab Kha Jum Sab Ahd"),
        "hi": ("{w}, {d} {m}", "फ़र॰", "मार्च", "सोम मंगल बुध गुरु शुक्र शनि रवि"),
    }[lang]
    numerals = {"ar": ARABIC_INDIC, "fa": "۰۱۲۳۴۵۶۷۸۹", "bn": "০১২৩৪৫৬৭৮৯"}.get(lang, WESTERN)
    dates = [FIRST + datetime.timedelta(days=i) for i in range(30)]
    return [pattern.format(w=days.split()[d.weekday()], d=timetables.digits(d.day, numerals), m=february if d.month == 2 else march)
            for d in dates]


# What the sheet looks like laid out: every row's height and its narrowest gap, the foot, the moon against the iftar column.
# `inside` is painted ink, not a line's box, which says nothing of a letter's height: each cell's text is drawn on a canvas in the
# cell's own font, and its topmost and lowest dots are held against the rules above and below the cell's own baseline.
MEASURE = """<script>addEventListener('load',()=>{const f=document.querySelector('iframe'),d=f.contentDocument,q=s=>d.querySelector(s),
box=e=>e.getBoundingClientRect(),ink=e=>{const r=d.createRange();r.selectNodeContents(e);return r.getBoundingClientRect()};
d.fonts.ready.then(()=>{const main=box(q('main')),foot=q('.rm-sheet-foot'),moon=box(q('.rm-moon')),view=q('.rm-moon').viewBox.baseVal;
const rows=[...d.querySelectorAll('.tt tr:not(.fold)')];let gap=1e9;
const gaps=r=>{const c=[...r.children].map(ink).sort((a,b)=>a.left-b.left);return c.slice(1).map((b,i)=>b.left-c[i].right)};
for(const r of rows)gap=Math.min(gap,...gaps(r));const apart=Math.min(...gaps(rows[0]));
const K=d.createElement('canvas'),x=K.getContext('2d',{willReadFrequently:true}),z=8;K.width=1040;K.height=320;x.lang=d.documentElement.lang;
const line=e=>{const b=d.createElement('b');b.style.cssText='display:inline-block;width:1px;height:0';e.append(b);const y=box(b).bottom;b.remove();return y};
const painted=e=>{const c=getComputedStyle(e);x.setTransform(z,0,0,z,0,0);x.clearRect(0,0,130,40);x.direction=c.direction;x.textRendering='geometricPrecision';x.textAlign='center';
x.font=c.fontWeight+' '+c.fontSize+' '+c.fontFamily;x.fillText(e.textContent.trim(),65,26);const p=x.getImageData(0,0,1040,320).data;let t=-1,l=-1;
for(let i=3;i<p.length;i+=4)if(p[i]>127){const y=i/4160|0;if(t<0)t=y;l=y+1}return[t/z-26,l/z-26]};
let inside=[1e9,''];for(const r of rows.slice(1)){const b=box(r),c=getComputedStyle(r),top=b.top+parseFloat(c.borderTopWidth),low=b.bottom-parseFloat(c.borderBottomWidth);
for(const e of r.children){const y=line(e),[u,v]=painted(e),free=Math.min(y+u-top,low-y-v);if(free<inside[0])inside=[free,e.textContent.trim()]}}
const days=rows.slice(1).map(box),iftar=ink(rows[1].children[7]);
const base=e=>{const b=d.createElement('b');b.style.cssText='display:inline-block;width:1px;height:0';e.append(b);const y=box(b).bottom-main.top;b.remove();return y*.75};
// The code in the foot: its side, how far its outer edge is from the table's, and its top from the foot's rule; the words' box and
// their painted ink under it; and the nearest that a line of the foot's texts comes, from the side, to the wider of the two.
const get=()=>{const c=box(q('.rm-code')),b=q('.rm-get b'),w=ink(b),t=box(rows[1]),rtl=d.documentElement.dir==='rtl',y=line(b),[u,v]=painted(b),
out=r=>rtl?r.left-t.left:t.right-r.right,far=r=>rtl?r.right:-r.left,lines=[...foot.querySelectorAll('p')].flatMap(p=>{const r=d.createRange();r.selectNodeContents(p);return[...r.getClientRects()]});
return{side:[c.width,c.height],ink:getComputedStyle(q('.rm-code path')).fill,edge:out(c),top:c.top-box(foot).top-parseFloat(getComputedStyle(foot).borderTopWidth),words:[w.width,out(w),(w.left+w.right-c.left-c.right)/2,b.getBoundingClientRect().top-c.bottom,y+u-c.bottom,main.bottom-y-v],
size:parseFloat(getComputedStyle(b).fontSize),clear:Math.min(...lines.map(r=>rtl?r.left-Math.max(far(c),far(w)):-r.right-Math.max(far(c),far(w)))),
text:Math.min(...[...foot.querySelectorAll('p')].map(p=>parseFloat(getComputedStyle(p).fontSize)))}};
const out={lines:[...d.querySelectorAll('h1 span, .city-meta')].map(base),days:days.length,inside,shortest:Math.min(...days.map(b=>b.height)),overlap:Math.max(...days.slice(1).map((b,i)=>days[i].bottom-b.top)),gap,apart,
body:parseFloat(getComputedStyle(rows[1].children[3]).fontSize),strong:parseFloat(getComputedStyle(rows[1].children[2]).fontSize),
under:box(foot).top-days[days.length-1].bottom,spare:main.bottom-Math.max(...[...foot.querySelectorAll('*')].map(e=>box(e).bottom)),get:get(),page:f.clientHeight-main.bottom,
moon:moon.left-view.x*moon.width/view.width-(iftar.left+iftar.right)/2,heads:Math.min(...[...rows[0].children].map(c=>ink(c).top))-moon.bottom};
const p=document.createElement('p');p.id='measured';p.textContent=JSON.stringify(out);document.body.append(p)})})</script>"""


@unittest.skipUnless(CHROME and sys.platform == "darwin", "the sheet's layout is measured on a Mac with Chrome")
class PrintedSheetTest(unittest.TestCase):
    """The printed sheet as Chrome lays it out: the page under its print styles in a window of the paper's size, 96 px to
    the inch. (A print's own page count, and WebKit's, are measured by hand: spec §13.6.) An iPhone's is the same page with
    WebKit's and the iPhone's own rules let in, in a window of its sheet's size on US Letter."""
    PAPERS = {"A4": (794, 1123), "Letter": (816, 1056)}
    IPHONE = (662, 803)

    @staticmethod
    def with_fonts(css: str) -> str:
        """The site's own Manrope let into a page that has no folder beside it: a head's width is its face's."""
        def data(found: re.Match) -> str:
            path = next(p for p in (os.path.join(folder, found.group(1)) for folder in (os.path.join(SITE, "assets", "fonts"), os.path.join(RESOURCES, "font")))
                        if os.path.isfile(p))
            with open(path, "rb") as f:
                return f"url(data:font/ttf;base64,{base64.b64encode(f.read()).decode()})"
        return re.sub(r'url\("fonts/([\w-]+\.ttf)"\)', data, css)

    @classmethod
    @functools.cache
    def measured(cls, lang: str, paper: str, today: str = "2027-02-01", app: tuple = None) -> dict:
        """The sheet as this tree prints it, or as it is beside another version of the app, which words its last line."""
        sheet = dict(SHEET, numbers=sheet_numbers())
        shown = month(today=today)
        words = app_strings(lang)
        shown["pages"][lang].update(ramadan=ramadan_names()[lang],
                                    prayers=[words["prayer_" + p] for p in ("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")])
        for day, short in zip(shown["pages"][lang]["days"], short_dates(lang), strict=True):
            day["short"] = short
        shown["pages"][lang]["asrSchool"] = words["madhab_hanafi"]  # the foot's longest source line: one that names the school of Asr
        data = site(shown, app=app)
        data.sheet = sheet
        html = re.sub(r"<script src=.*?</script>", "", pages(data)[lang]["body"])
        css = ""
        for name in ("style.css", "ramadan.css"):
            with open(os.path.join(SITE, "assets", name), encoding="utf-8") as f:
                css += (data.sheet_css() if name == "ramadan.css" else "") + f.read()
        css = cls.with_fonts(css).replace("@media print", "@media all").replace("@media screen", "@media (max-width: 0px)")
        if paper == "iPhone":
            for theirs in ("(font: -apple-system-body)", "(-webkit-touch-callout: none)"):
                if "@supports " + theirs not in css:
                    raise AssertionError(f"ramadan.css has no rules for {theirs}")
                css = css.replace("@supports not " + theirs, "@supports (display: none-such)")
                css = css.replace("@supports " + theirs, "@supports (display: grid)")
        rtl = ' dir="rtl"' if lang in RTL else ' dir="ltr"'
        inner = f'<!doctype html><html lang="{lang}"{rtl}><head><meta charset="utf-8"><style>{css}</style></head><body>{html}</body></html>'
        width, height = cls.PAPERS.get(paper, cls.IPHONE)
        frame = inner.replace("&", "&amp;").replace('"', "&quot;")
        dom = dump_dom(f'<!doctype html><meta charset="utf-8"><iframe width="{width}" height="{height}" style="border:0" srcdoc="{frame}"></iframe>{MEASURE}')
        return json.loads(re.search(r'<p id="measured">(.*?)</p>', dom).group(1))

    def test_the_thirty_days_and_the_foot_stand_on_one_page_with_nothing_over_anything(self):
        for lang, paper, app in itertools.product(("en", "ar", "ur", "bn"), self.PAPERS, (OLDER_APP, RAMADAN_APP)):
            with self.subTest(lang=lang, paper=paper, app=app):
                m = self.measured(lang, paper, app=app)
                self.assertEqual(30, m["days"])
                self.assertGreaterEqual(m["page"], 0)
                self.assertGreaterEqual(m["spare"], 0)
                self.assertGreater(m["under"], 0)
                self.assertLessEqual(m["overlap"], 0.1)
                self.assertGreater(m["gap"], 2)
                self.assertGreater(m["heads"], 0)
                self.assertGreater(m["shortest"], 1.1 * m["strong"])

    def test_no_ink_of_a_day_reaches_the_rules_around_it_in_any_language(self):
        for lang in SITE_LANGS:  # a Mac has the iPhone's own faces
            for paper in (*self.PAPERS, "iPhone"):
                with self.subTest(lang=lang, paper=paper):
                    free, cell = self.measured(lang, paper)["inside"]
                    self.assertGreaterEqual(free, 0, cell)

    def test_no_two_heads_read_as_one_phrase(self):
        """The least air between two heads, in points: the picked sheet has about 15 between the month's name and the date's
        head, and a space in their 9 pt type is a little over 2."""
        for lang in SITE_LANGS:
            for paper in (*self.PAPERS, "iPhone"):
                with self.subTest(lang=lang, paper=paper):
                    self.assertGreaterEqual(self.measured(lang, paper)["apart"] / (1.25 if paper == "iPhone" else 96 / 72), 10)

    def test_the_type_is_the_sheets_own(self):
        numbers = sheet_numbers()
        m = self.measured("en", "Letter")
        self.assertAlmostEqual(numbers["body-size"] * 96 / 72, m["body"], 1)
        self.assertAlmostEqual(numbers["strong-size"] * 96 / 72, m["strong"], 1)

    def test_the_three_lines_stand_on_the_drawings_baselines_in_every_script(self):
        title, place, dates = SHEET["lines"]["en"]
        first = sheet_numbers()["moon-middle"] + title
        for lang in SITE_LANGS:
            with self.subTest(lang=lang):
                for want, got in zip((first, first + place, first + place + dates), self.measured(lang, "A4")["lines"], strict=True):
                    self.assertAlmostEqual(want, got, delta=0.5)

    def test_the_moons_middle_stands_over_the_iftar_column_in_both_directions(self):
        for lang in ("en", "ar"):
            with self.subTest(lang=lang):
                self.assertAlmostEqual(0, self.measured(lang, "A4")["moon"], delta=1)

    def test_the_code_stands_in_the_foots_far_corner_and_touches_nothing(self):
        """In every language on both papers and an iPhone's sheet: its size, its outer edge on the table's, its place under the foot's
        rule, the words under it, and the foot's texts clear of both and as large as they were."""
        n = sheet_numbers()
        for lang, paper in itertools.product(SITE_LANGS, (*self.PAPERS, "iPhone")):
            with self.subTest(lang=lang, paper=paper):
                m, pt = self.measured(lang, paper), 1.25 if paper == "iPhone" else 96 / 72
                get = m["get"]
                # Where a tall script's days have no air to give, the code gives way before any text does, but never under 42 pt.
                size = {("bn", "Letter"): 50, ("ur", "iPhone"): 42, ("bn", "iPhone"): 42, ("hi", "iPhone"): 46}.get((lang, paper), n["code-size"])
                for side in get["side"]:
                    self.assertAlmostEqual(size * pt, side, delta=0.1)
                self.assertEqual("rgb(22, 22, 15)", get["ink"])  # The sheet's own black: a pale code is one no phone reads from paper.
                self.assertAlmostEqual(0, get["edge"], delta=0.1)
                self.assertAlmostEqual(n["code-under-rule"] * pt, get["top"], delta=0.1)
                width, edge, off_the_middle, under, ink_under, ink_over = get["words"]
                if width > size * pt:
                    self.assertAlmostEqual(0, edge, delta=0.5)
                else:
                    self.assertAlmostEqual(0, off_the_middle, delta=0.5)
                self.assertAlmostEqual(n["code-words-under"] * pt, under, delta=0.1)
                self.assertGreaterEqual(ink_under, 2 * pt)
                self.assertGreaterEqual(ink_over, 0)
                self.assertAlmostEqual(n["code-words-size"] * pt, get["size"], 1)
                self.assertGreaterEqual(get["clear"], n["code-clear"] * pt - 0.1)
                self.assertAlmostEqual(7 * pt, get["text"], 1)
                self.assertGreaterEqual(m["page"], 0)
                self.assertGreaterEqual(m["spare"], 0)
                self.assertLessEqual(m["overlap"], 0.1)

    def test_during_the_month_the_sheet_still_has_every_day(self):
        self.assertEqual(self.measured("en", "A4")["shortest"], self.measured("en", "A4", today="2027-02-20")["shortest"])


class WhatTheSitesBuildLeavesOutTest(unittest.TestCase):
    def test_no_machine_but_a_mac_measures_the_layout_or_holds_the_words_to_the_apps(self):
        """GitHub's runner builds the site every six hours, corrected prayer times among it, in a Chrome that changes under it and
        beside an app whose strings are edited for the app's sake: neither a measured point nor a word the two say differently
        may stop that. All the rest, the page's data, its own words, states and script, is tested there as here."""
        spec = importlib.util.spec_from_file_location("test_ramadan_on_the_runner", os.path.abspath(__file__))
        left_out = {}
        for platform, skipped in (("linux", True), ("darwin", not CHROME)):
            module = importlib.util.module_from_spec(spec)
            with unittest.mock.patch.object(sys, "platform", platform):
                spec.loader.exec_module(module)
            left_out[platform] = set()
            for name, case in vars(module).items():
                if isinstance(case, type) and issubclass(case, unittest.TestCase):
                    expected = skipped if name == "PrintedSheetTest" else name == "RamadanScriptTest" and not CHROME
                    self.assertEqual(expected, getattr(case, "__unittest_skip__", False), f"{platform}: {name}")
                    left_out[platform] |= {test for test, code in vars(case).items() if getattr(code, "__unittest_skip__", False)}
        # Without the markdown package a few more are skipped, on either.
        self.assertEqual({"test_the_shared_words_are_the_apps", "test_the_apps_version_is_the_trees_own",
                          "test_every_new_sentence_says_ramadan_as_the_app_does"}, left_out["linux"] - left_out["darwin"])


# ── The way there (spec §13.7) ──

HUB_LANGS = ("en", "ar", "fr", "bn", "fa")


def next_year(shown: dict) -> dict:
    """A made-up city's Ramadan a Hijri year on, its days 354 days later."""
    for facts in shown["days"]:
        facts["date"] = (datetime.date.fromisoformat(facts["date"]) + datetime.timedelta(days=354)).isoformat()
    for page in shown["pages"].values():
        page["year"] = "1449"
    return dict(shown, year=1449, first="2028-01-28")


def many(shown=("made-up-city", "made-up-oasis", "made-up-town"), after=(), today: str = "2027-02-01", langs=HUB_LANGS, waiting: bool = True,
         later=(), without: dict = None, over=(), **changes) -> timetables.Timetables:
    """index_document()'s four cities, one city that waits for its month, and the Ramadan pages of those in `shown` and
    `after`: the City's in English and French, the Oasis's in English and Arabic, the Town's in English alone. The pages of
    those in `later` are already next year's; `without` has the year each of its cities has no page for. The thirtieth day of
    that year's month, or of the one a city of `after` waits for, is past at the cities in `over`."""
    document = index_document()
    document["waiting"] = [made_up_waiting(languages=("en", "ar"))] if waiting else []
    by_slug = {c["slug"]: c for c in document["cities"] + document["waiting"]}

    def named(slug: str, made: dict) -> dict:
        city = by_slug[slug]
        made.update(slug=slug, country=city["country"], languages=city["languages"])
        for lang, page in made["pages"].items():
            page.update(city=city["pages"][lang]["city"], country=city["pages"][lang]["country"])
        return made
    document["ramadan"] = {
        "sheet": SHEET, "without": [{"slug": slug, "year": year, "over": slug in over, "reason": "made up"} for slug, year in (without or {}).items()],
        "cities": [named(slug, next_year(month(today=today, languages=by_slug[slug]["languages"]))) for slug in later]
        + [named(slug, month(today=today, languages=by_slug[slug]["languages"], **changes)) for slug in shown],
        "after": [named(slug, dict(between(languages=by_slug[slug]["languages"]), over=slug in over)) for slug in after]}
    return timetables.Timetables({lang: language(lang) for lang in langs}, document)


def built(data: timetables.Timetables) -> dict:
    """Every page the site writes for the prayer times, as write_page takes it, by its directory."""
    written = {}

    def write_page(langs, lang, template, out_dir, **page):
        written[out_dir] = dict(page, lang=lang)
    data.build("", write_page)
    return written


def ways(html: str) -> list:
    """The links of a city's page to its Ramadan page, as their words."""
    return re.findall(r'<a href="ramadan/">([^<]*)</a>', html)


class WayFromTheCityTest(unittest.TestCase):
    def city_page(self, today: str, lang: str = "en", **changes) -> str:
        return built(site(month(today=today, **changes)))[("" if lang == "en" else lang + "/") + f"prayer-times/{SLUG}/"]["body"]

    def test_every_languages_page_leads_to_its_own_ramadan_page(self):
        for lang in SITE_LANGS:
            sep = "‹" if lang in RTL else "›"
            words = language(lang)["timetable"]["ramadan_link"].replace("{year}", "1448")
            html = self.city_page("2026-12-26", lang)
            self.assertEqual([f"{words} {sep}"], ways(html), lang)
            self.assertLess(html.index('<p class="city-meta">'), html.index('href="ramadan/"'))
            self.assertLess(html.index('href="ramadan/"'), html.index('<section class="today"'))

    def test_the_year_is_in_the_citys_own_digits(self):
        self.assertIn("١٤٤٨", ways(self.city_page("2026-12-26", "ar", digits=ARABIC_INDIC))[0])

    def test_it_stands_from_two_months_before_to_the_thirtieth_day(self):
        for today, there in (("2026-12-09", 0), ("2026-12-10", 1), ("2027-02-08", 1), ("2027-03-09", 1), ("2027-03-10", 0), ("2027-03-13", 0)):
            self.assertEqual(there, len(ways(self.city_page(today))), today)

    def test_an_announced_first_day_moves_both_ends_with_it(self):
        note = {"first": "2027-02-09", "noted": "2027-02-07"}
        self.assertEqual(1, len(ways(self.city_page("2027-03-10", announced=note))))
        self.assertEqual(0, len(ways(self.city_page("2027-03-11", announced=note))))

    def test_a_city_without_the_thirty_days_has_no_link(self):
        self.assertEqual([], ways(built(site(after=between()))[f"prayer-times/{SLUG}/"]["body"]))
        self.assertEqual([], ways(built(many())["prayer-times/made-up-port/"]["body"]))

    def test_a_city_that_waits_for_its_own_month_leads_to_ramadans(self):
        """Egypt's cities in March 2027: no page for the month, and all thirty days of Ramadan."""
        page = built(many(shown=("made-up-city", WAITING_SLUG), today="2027-03-02"))[f"prayer-times/{WAITING_SLUG}/"]
        self.assertEqual(["Ramadan 1448 timetable ›"], ways(page["body"]))

    def test_paper_does_not_carry_the_link(self):
        """The printed month stays as it was: the line has a class that the print styles hide."""
        line = re.search(r'<p class="([^"]*)"><a href="ramadan/">', self.city_page("2026-12-26")).group(1).split()
        with open(os.path.join(SITE, "assets", "style.css"), encoding="utf-8") as f:
            hidden = re.search(r"\n  (\.top, [^{]*)\{ display: none !important; }", f.read()).group(1)
        self.assertTrue(set(line) & {c.strip().lstrip(".") for c in hidden.split(",")})

    def test_the_line_has_a_class_of_its_own_and_no_style_in_the_page(self):
        for html in (self.city_page("2026-12-26"),
                     built(many(shown=("made-up-city", WAITING_SLUG), today="2027-03-02"))[f"prayer-times/{WAITING_SLUG}/"]["body"]):
            self.assertIn('<p class="index-checks city-ramadan"><a href="ramadan/">', html)
            self.assertNotIn(" style=", html)

    def test_check_page_holds_a_citys_page_to_its_link(self):
        for data, slug in ((many(), "made-up-city"), (many(shown=(WAITING_SLUG,)), WAITING_SLUG)):
            rel, html = f"prayer-times/{slug}/index.html", built(data)[f"prayer-times/{slug}/"]["body"]
            self.assertEqual([], timetables.check_page(rel, html, data))
            self.assertNotEqual([], timetables.check_page(rel, html.replace('href="ramadan/"', 'href="#app"'), data))
        data = many()
        rel, html = "prayer-times/made-up-port/index.html", built(data)["prayer-times/made-up-port/"]["body"]
        self.assertEqual([], timetables.check_page(rel, html, data))
        self.assertNotEqual([], timetables.check_page(rel, html.replace("</h1>", '</h1><a href="ramadan/">x</a>'), data))


class HubTest(unittest.TestCase):
    """One page a language, at /<lang>/ramadan/, with the Ramadan pages by country as the index has the cities."""

    @staticmethod
    def section(html: str, name: str) -> dict:
        found = re.search(rf'<section class="region others" id="{name}">(.*?)</section>', html, re.S)
        return {re.search(r"prayer-times/([^/]*)/", href).group(1): (href, attrs, name) for href, attrs, name in
                re.findall(r'<a href="([^"]*)"([^>]*)>([^<]*)</a>', found.group(1))} if found else None

    @staticmethod
    def regions(html: str) -> dict:
        return {slug: href for part in re.findall(r'<section class="region" id="r-[^"]*">(.*?)</section>', html, re.S)
                for href, slug in re.findall(r'<a href="([^"]*?/prayer-times/([^/]*)/[^"]*)"', part)}

    def test_one_hub_a_language_with_twins_in_every_other(self):
        pages_ = built(many())
        twins = {lang: ("" if lang == "en" else lang + "/") + "ramadan/" for lang in HUB_LANGS}
        for lang, out_dir in twins.items():
            self.assertEqual(twins, pages_[out_dir]["twins"])
            self.assertEqual(twins, pages_[out_dir]["picker"])

    def test_the_cities_with_a_page_in_the_language_stand_by_region_and_country(self):
        pages_ = built(many())
        self.assertEqual({"made-up-oasis": "../prayer-times/made-up-oasis/ramadan/", "made-up-city": "../prayer-times/made-up-city/ramadan/",
                          "made-up-town": "../prayer-times/made-up-town/ramadan/"}, self.regions(pages_["ramadan/"]["body"]))
        self.assertEqual({"made-up-city": "../prayer-times/made-up-city/ramadan/"}, self.regions(pages_["fr/ramadan/"]["body"]))
        self.assertIn('id="r-middle-east"><h2 class="label">Middle East</h2>', pages_["ramadan/"]["body"])

    def test_a_city_with_no_page_in_the_language_leads_to_the_english_one_and_says_so(self):
        """No stand-in page is built: the index's rule for the city pages (spec §6)."""
        pages_ = built(many())
        others = self.section(pages_["fr/ramadan/"]["body"], "others")
        self.assertEqual({"made-up-oasis", "made-up-town"}, set(others))
        href, attrs, name = others["made-up-town"]
        self.assertEqual(("../../prayer-times/made-up-town/ramadan/", "Bourg inventé"), (href, name))
        self.assertIn('hreflang="en"', attrs)
        self.assertIsNone(self.section(pages_["ramadan/"]["body"], "others"))
        self.assertNotIn("fr/prayer-times/made-up-town/ramadan/", pages_)
        self.assertEqual({"made-up-city", "made-up-oasis", "made-up-town"}, set(self.section(pages_["bn/ramadan/"]["body"], "others")))

    def test_the_cities_not_checked_for_the_month_stand_last_and_lead_to_what_they_have(self):
        html = built(many())["ramadan/"]["body"]
        rest = self.section(html, "waiting")
        self.assertEqual({"made-up-port": "../prayer-times/made-up-port/", WAITING_SLUG: f"../prayer-times/{WAITING_SLUG}/"},
                         {slug: href for slug, (href, _, _) in rest.items()})
        t = language("en")["timetable"]
        self.assertIn(t["ramadan_hub_waiting"], html)
        self.assertIn(t["ramadan_hub_waiting_note"], html)
        self.assertGreater(html.index('id="waiting"'), html.index('id="r-europe"'))
        full = many(shown=("made-up-city", "made-up-oasis", "made-up-town", "made-up-port"), waiting=False)
        self.assertIsNone(self.section(built(full)["ramadan/"]["body"], "waiting"))

    def test_the_list_has_the_way_to_the_checks_and_not_the_indexs_sentence_on_them(self):
        """"Every city here has a timetable Taqwa has rebuilt and checked": not the last section's."""
        for lang in HUB_LANGS:
            t, prefix = language(lang)["timetable"], "" if lang == "en" else lang + "/"
            sep = "‹" if lang in RTL else "›"
            pages_ = built(many())
            self.assertIn(timetables.esc(t["checks_index_line"]), pages_[prefix + "prayer-times/"]["body"])
            html = pages_[prefix + "ramadan/"]["body"]
            self.assertNotIn(timetables.esc(t["checks_index_line"]), html)
            self.assertIn(f'<p class="index-checks"><a href="../prayer-times/{timetables.CHECKS_PAGE_SLUG}/">{t["checks_nav"]} {sep}</a></p>', html)

    def test_the_last_section_is_true_of_a_city_that_waits_for_the_engine_alone(self):
        """Egypt's ten: every day of theirs is checked, so nothing there may say that it is not, or that it waits to be compared
        with a published timetable (spec §13.1)."""
        t = language("en")["timetable"]
        self.assertEqual("Ramadan timetables still to come", t["ramadan_hub_waiting"])
        self.assertEqual("Each is added here when every day of the month is ready and checked.", t["ramadan_hub_waiting_note"])
        published = {"en": "published", "ar": "المنشورة", "fr": "publiés", "tr": "yayımlanan", "id": "diterbitkan", "ur": "شائع", "bn": "প্রকাশিত",
                     "fa": "منتشرشده", "ms": "diterbitkan", "hi": "प्रकाशित"}
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertIn(published[lang], t["ramadan_waiting"], lang)
            self.assertNotIn(published[lang], t["ramadan_hub_waiting"] + t["ramadan_hub_waiting_note"], lang)
            self.assertNotIn("{year}", t["ramadan_hub_waiting"], lang)

    def test_the_words_count_the_cities_shown_and_name_the_year(self):
        for lang in HUB_LANGS:
            t = language(lang)["timetable"]
            page = built(many())[("" if lang == "en" else lang + "/") + "ramadan/"]
            count, year, gregorian = (timetables.digits(n, t["digits"]) for n in (3, 1448, 2027))
            self.assertIn("<h1>" + t["ramadan_hub_h1"].replace("{year}", year) + "</h1>", page["body"])
            lede = t["ramadan_hub_lede"].replace("{count}", count).replace("{year}", year)
            self.assertIn(timetables.esc(lede), page["body"])
            self.assertEqual(lede, page["meta"]["description"])
            self.assertTrue(page["meta"]["title"].startswith(t["ramadan_hub_title"].replace("{gregorian}", gregorian)))
            self.assertEqual("prayer_times", page["current"])

    def test_the_trail_leads_to_the_index_on_the_page_and_in_the_data(self):
        for lang in HUB_LANGS:
            t = language(lang)["timetable"]
            prefix = "" if lang == "en" else lang + "/"
            page = built(many())[prefix + "ramadan/"]
            crumbs = re.search(r'<nav class="crumbs".*?</nav>', page["body"], re.S).group(0)
            self.assertIn(f'<a href="../prayer-times/">{t["nav"]}</a>', crumbs)
            self.assertIn(f'<span aria-current="page">{t["ramadan_name"]}</span>', crumbs)
            items = json.loads(re.search(r'<script type="application/ld\+json">(.*?)</script>', page["head"]).group(1))["itemListElement"]
            self.assertEqual([(t["nav"], f"https://taqwa.world/{prefix}prayer-times/"), (t["ramadan_name"], None)],
                             [(i["name"], i.get("item")) for i in items])

    def test_between_two_ramadans_it_stands_and_promises_no_times(self):
        data = many(shown=(), after=("made-up-city", "made-up-oasis"))
        for lang in HUB_LANGS:
            t = language(lang)["timetable"]
            page = built(data)[("" if lang == "en" else lang + "/") + "ramadan/"]
            year = timetables.digits(1449, t["digits"])
            self.assertEqual({}, self.regions(page["body"]))
            self.assertIn(t["ramadan_waiting"], page["body"])
            self.assertEqual(t["ramadan_waiting"], page["meta"]["description"])
            self.assertTrue(page["meta"]["title"].startswith(t["ramadan_hub_h1"].replace("{year}", year)))
            self.assertNotIn('class="search"', page["body"])
        rest = self.section(built(data)["ramadan/"]["body"], "waiting")
        self.assertEqual("../prayer-times/made-up-city/ramadan/", rest["made-up-city"][0])

    def test_while_the_worlds_pages_turn_the_list_is_of_the_year_it_names(self):
        """13 and 14 March 2027: a page turns to 1449 four days after Eid at its own city, and the list says 1448 to the last of them."""
        data = many(shown=("made-up-city",), later=("made-up-oasis",), after=("made-up-town",), today="2027-03-13",
                    without={"made-up-port": 1449, WAITING_SLUG: 1448}, over=(WAITING_SLUG,))
        for lang in HUB_LANGS:
            t = language(lang)["timetable"]
            prefix = "" if lang == "en" else lang + "/"
            year, gregorian, one = (timetables.digits(n, t["digits"]) for n in (1448, 2027, 1))
            page = built(data)[prefix + "ramadan/"]
            self.assertTrue(page["meta"]["title"].startswith(t["ramadan_hub_title"].replace("{gregorian}", gregorian)), page["meta"]["title"])
            self.assertIn("<h1>" + t["ramadan_hub_h1"].replace("{year}", year) + "</h1>", page["body"])
            self.assertEqual(t["ramadan_hub_lede"].replace("{count}", one).replace("{year}", year), page["meta"]["description"])
            self.assertEqual(["made-up-city"],
                             re.findall(r"prayer-times/(made-up-[^/]*)/", re.sub(r"<nav.*?</nav>", "", page["body"], flags=re.S)))
            # A month that is over is not still to come, whether the city's page has turned, it waits for the next, or it never had one.
            self.assertIsNone(self.section(page["body"], "waiting"))
            index = built(data)[prefix + "prayer-times/"]["body"]
            self.assertIn(timetables.esc(t["ramadan_index_line"].replace("{count}", one)), index)
            self.assertIn(t["ramadan_link"].replace("{year}", year), index)
            for name in ("ramadan/", "prayer-times/"):
                self.assertEqual([], timetables.check_page(f"{prefix}{name}index.html", built(data)[prefix + name]["body"], data))
        html = built(data)["ramadan/"]["body"]
        for slug in ("made-up-oasis", "made-up-town", "made-up-port", WAITING_SLUG):
            broken = html.replace("</main>", f'<a href="../prayer-times/{slug}/ramadan/">x</a></main>')
            self.assertNotEqual([], timetables.check_page("ramadan/index.html", broken, data), slug)

    def test_a_city_whose_month_ended_without_its_days_is_no_longer_still_to_come(self):
        """10 to 13 March 2027, before any page turns: the thirtieth day is past, and nothing of 1448 comes after it."""
        def on(today: str, over=()) -> timetables.Timetables:
            return many(shown=("made-up-city", "made-up-oasis"), after=(), today=today, over=over,
                        without={"made-up-town": 1448, "made-up-port": 1448, WAITING_SLUG: 1448})
        still = {"made-up-town", "made-up-port", WAITING_SLUG}
        for lang in HUB_LANGS:
            name = ("" if lang == "en" else lang + "/") + "ramadan/"
            # The thirtieth day itself: all three stand. Then it is past at one city, in the east, and at last at every one.
            for data, waiting in ((on("2027-03-09"), still), (on("2027-03-10", (WAITING_SLUG,)), still - {WAITING_SLUG}), (on("2027-03-11", still), None)):
                html = built(data)[name]["body"]
                rest = self.section(html, "waiting")
                self.assertEqual(waiting, rest and set(rest), lang)
                self.assertEqual({"made-up-city", "made-up-oasis"} | (waiting or set()),
                                 set(re.findall(r"prayer-times/(made-up-[^/]*)/", re.sub(r"<nav.*?</nav>", "", html, flags=re.S))), lang)
                self.assertEqual([], timetables.check_page(name + "index.html", html, data))
        before, after = on("2027-03-09"), on("2027-03-11", still)
        self.assertNotEqual([], timetables.check_page("ramadan/index.html", built(before)["ramadan/"]["body"], after))
        self.assertNotEqual([], timetables.check_page("ramadan/index.html", built(after)["ramadan/"]["body"], before))

    def test_a_city_that_waited_for_a_month_in_vain_is_not_still_to_come_either(self):
        """March 2028: a city that had 1448's page and never got 1449's days keeps its address, and leaves 1449's list."""
        data = many(shown=(), later=("made-up-oasis",), after=("made-up-city", "made-up-town"), over=("made-up-city",), today="2028-02-28")
        html = built(data)["ramadan/"]["body"]
        self.assertIn("<h1>Ramadan 1449 timetables by city</h1>", html)
        self.assertNotIn("/made-up-city/", html)
        self.assertIn("made-up-town", self.section(html, "waiting"))
        self.assertEqual([], timetables.check_page("ramadan/index.html", html, data))

    def test_a_document_that_does_not_say_whether_a_month_is_over_is_refused(self):
        doc = many(without={"made-up-port": 1448}).doc
        del doc["ramadan"]["without"][0]["over"]
        with self.assertRaisesRegex(timetables.DataError, "older than the site"):
            timetables.Timetables({lang: language(lang) for lang in HUB_LANGS}, doc)

    def test_once_every_page_has_turned_the_list_is_the_next_years(self):
        data = many(shown=(), later=("made-up-oasis",), after=("made-up-city", "made-up-town"), today="2027-03-15",
                    without={"made-up-port": 1449, WAITING_SLUG: 1448}, over=(WAITING_SLUG,))
        page = built(data)["ramadan/"]  # the Harbour's 1448 is over and the list is 1449's, which is still to come for it
        self.assertTrue(page["meta"]["title"].startswith("Ramadan timetable 2028 by city"))
        self.assertIn("<h1>Ramadan 1449 timetables by city</h1>", page["body"])
        self.assertEqual({"made-up-oasis"}, set(self.regions(page["body"])))
        self.assertEqual({"made-up-city", "made-up-town", "made-up-port", WAITING_SLUG}, set(self.section(page["body"], "waiting")))
        self.assertEqual([], timetables.check_page("ramadan/index.html", page["body"], data))

    def test_a_city_that_waits_a_year_behind_does_not_name_the_lists(self):
        """Some hours of a later turn: the first city has 1449's thirty days, and one whose 1448 is the last it had has not turned."""
        data = many(shown=(), later=("made-up-oasis",), after=("made-up-city",))
        data.after_ramadan[0]["year"] = 1448
        page = built(data)["ramadan/"]["body"]
        self.assertIn("<h1>Ramadan 1449 timetables by city</h1>", page)
        self.assertIn("made-up-city", self.section(page, "waiting"))

    def test_with_no_ramadan_page_there_is_no_hub_and_no_way_to_one(self):
        data = many(shown=())
        pages_ = built(data)
        self.assertEqual([], [d for d in pages_ if "ramadan" in d])
        self.assertNotIn("ramadan/", pages_["prayer-times/"]["body"])

    def test_the_index_has_one_line_that_leads_to_it(self):
        for lang in HUB_LANGS:
            t = language(lang)["timetable"]
            html = built(many())[("" if lang == "en" else lang + "/") + "prayer-times/"]["body"]
            count, year = (timetables.digits(n, t["digits"]) for n in (3, 1448))
            sep = "‹" if lang in RTL else "›"
            # Its link does not break, so it wears the city pages' short words: the list's name is wider than a small phone.
            self.assertEqual([t["ramadan_link"].replace("{year}", year) + " " + sep], re.findall(r'<a href="\.\./ramadan/">([^<]*)</a>', html))
            self.assertIn(timetables.esc(t["ramadan_index_line"].replace("{count}", count)), html)
        self.assertNotIn("../ramadan/", built(many(shown=(), after=("made-up-city",)))["prayer-times/"]["body"])

    def test_the_ramadan_pages_lead_back_to_it(self):
        for data in (many(), many(shown=(), after=("made-up-city",))):
            html = built(data)["fr/prayer-times/made-up-city/ramadan/"]["body"]
            self.assertEqual(1, len(re.findall(r'<a href="\.\./\.\./\.\./ramadan/">', html)))

    def test_a_city_page_names_the_list_in_its_own_digits(self):
        """An Arabic page in the Emirates, Tunisia or Algeria has Latin digits, though the list itself has the language's."""
        for lang in SITE_LANGS:
            own = language(lang)["timetable"]["digits"]
            for digits in (WESTERN, ARABIC_INDIC):
                html = body(lang, digits=digits, languages=(lang,))
                if digits == WESTERN != own:  # the other way round the made-up words themselves have Latin digits
                    self.assertIsNone(re.search(f"[{own}]", text(html)), lang)
                self.assertIn(timetables.digits(1448, digits), re.search(r'<a href="\.\./\.\./\.\./ramadan/">([^<]*)</a>', html).group(1), lang)
        for digits in (WESTERN, ARABIC_INDIC):
            waiting = between()
            waiting["pages"]["ar"].update(digits=digits, year=timetables.digits(1449, digits))
            html = pages(site(after=waiting))["ar"]["body"]
            self.assertIn(timetables.digits(1449, digits), re.search(r'<a href="\.\./\.\./\.\./ramadan/">([^<]*)</a>', html).group(1))

    @staticmethod
    def home_lines(html: str) -> list:
        """The lines of a home page that lead to its language's list."""
        return re.findall(r'<p class="index-checks">([^<]*)<a href="ramadan/">([^<]*)</a></p>', html)

    def test_the_home_page_has_one_quiet_line_to_the_list_from_sixty_days_before_to_the_thirtieth_day(self):
        """The same days as a city's page has its own link; after them it is gone by itself."""
        for today, times in (("2026-12-09", 0), ("2026-12-10", 1), ("2027-02-08", 1), ("2027-03-09", 1), ("2027-03-10", 0)):
            data = many(today=today)
            for lang in HUB_LANGS:
                html = data.home_section(lang)
                self.assertEqual(times, html.count("ramadan"), f"{today} {lang}")
                self.assertEqual(times, len(self.home_lines(html)), f"{today} {lang}")

    def test_the_home_line_stands_under_the_prayer_times_in_the_words_of_the_index(self):
        data = many()
        for lang in HUB_LANGS:
            t = language(lang)["timetable"]
            html = data.home_section(lang)
            (says, leads), = self.home_lines(html)
            self.assertEqual(timetables.fill(t["ramadan_index_line"], count=timetables.digits(3, t["digits"])), says.strip())
            self.assertEqual(timetables.plain(t["ramadan_link"], year=timetables.digits(1448, t["digits"])), leads.rstrip(" ›‹"))
            self.assertLess(html.index('<p class="lede">'), html.index('<p class="index-checks">'))
            self.assertLess(html.index('<p class="index-checks">'), html.index('<div class="chips big">'))

    def test_without_the_line_the_home_page_is_what_it_was(self):
        """Between two Ramadans, and where no city has its days: nothing of it is left, not even an empty line."""
        ordinary = timetables.Timetables({lang: language(lang) for lang in HUB_LANGS}, index_document())
        for data in (many(shown=()), many(shown=(), after=("made-up-city",)), many(today="2027-03-10")):
            for lang in HUB_LANGS:
                self.assertEqual(ordinary.home_section(lang), data.home_section(lang), lang)

    def test_check_page_asks_the_home_pages_for_their_line(self):
        on, off = many(), many(today="2027-03-10")
        for rel, lang in (("index.html", "en"), ("ar/index.html", "ar"), ("fr/index.html", "fr")):
            self.assertEqual([], timetables.check_page(rel, on.home_section(lang), on), rel)
            self.assertEqual([], timetables.check_page(rel, off.home_section(lang), off), rel)
            self.assertNotEqual([], timetables.check_page(rel, off.home_section(lang), on), rel)
            self.assertNotEqual([], timetables.check_page(rel, on.home_section(lang), off), rel)
        self.assertEqual([], timetables.check_page("support/index.html", "", on))
        self.assertEqual([], timetables.check_page("fr/privacy/index.html", "", on))

    def test_check_page_holds_the_hub_and_the_index_to_the_document(self):
        for data in (many(), many(shown=("made-up-city",), after=("made-up-oasis",)), many(shown=(), after=("made-up-city",))):
            for prefix in ("", "fr/", "bn/"):
                rel, html = prefix + "ramadan/index.html", built(data)[prefix + "ramadan/"]["body"]
                self.assertEqual([], timetables.check_page(rel, html, data), rel)
        data = many()
        html = built(data)["fr/ramadan/"]["body"]
        for name, broken in {
            "its own city gone": html.replace('href="../prayer-times/made-up-city/ramadan/"', 'href="../prayer-times/made-up-city/"'),
            "another city gone": html.replace("made-up-town/ramadan/", "made-up-town/"),
            "a city promised that has none": html.replace("made-up-port/", "made-up-port/ramadan/"),
            "a city not named": re.sub(r"<li>[^/]*/[^/]*/[^/]*/made-up-port.*?</li>", "", html),
            "no way to the checks": html.replace(timetables.CHECKS_PAGE_SLUG, "x"),
        }.items():
            self.assertNotEqual(html, broken, name)
            self.assertNotEqual([], timetables.check_page("fr/ramadan/index.html", broken, data), name)
        index = built(data)["prayer-times/"]["body"]
        self.assertEqual([], timetables.check_page("prayer-times/index.html", index, data))
        self.assertNotEqual([], timetables.check_page("prayer-times/index.html", index.replace('href="../ramadan/"', 'href="../"'), data))


class SearchEngineTest(unittest.TestCase):
    """Titles and descriptions in the words people look for, and nothing that is not on the page."""

    def meta(self, lang: str, **changes) -> dict:
        return pages(site(month(**changes)))[lang]["meta"]

    def test_the_english_title_says_what_people_type(self):
        meta = self.meta("en")
        self.assertEqual("Ramadan timetable 2027 Made-up City: suhoor and iftar times · Taqwa", meta["title"])
        self.assertEqual("Ramadan timetable 2027 Made-up City: suhoor and iftar times", meta["og_title"])

    def test_every_languages_title_has_the_month_the_common_year_and_the_city(self):
        titles = set()
        for lang in SITE_LANGS:
            cfg = language(lang)
            title = self.meta(lang)["title"]
            self.assertIn("2027", title)
            self.assertIn("Made-up City", title)
            self.assertIn(cfg["brand"], title)
            titles.add(title)
        self.assertEqual(len(SITE_LANGS), len(titles))
        self.assertIn("٢٠٢٧", self.meta("ar", digits=ARABIC_INDIC)["title"])

    def test_a_month_over_the_turn_of_the_year_names_both(self):
        shown = month()
        for i, day in enumerate(shown["days"]):
            day["date"] = (datetime.date(2030, 12, 26) + datetime.timedelta(days=i)).isoformat()
        self.assertIn(" 2030–2031 ", pages(site(shown))["en"]["meta"]["title"])

    def test_the_description_says_the_year_the_place_the_days_and_whose_times(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            text_ = self.meta(lang)["description"]
            for piece in ("1448", "Made-up City", "United Kingdom", "the range", "Made-up Authority timetable", t["reproduced"]):
                self.assertIn(piece, text_, lang)

    def test_the_description_has_the_pages_one_word_for_the_end_of_suhoor(self):
        for lang in ("en", "ar", "fr", "id", "ms"):
            t = language(lang)["timetable"]
            self.assertIn(t["ramadan_imsak"].lower(), self.meta(lang, printed=True)["description"].lower())
            self.assertNotIn(t["ramadan_imsak"].lower(), self.meta(lang)["description"].lower())
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            self.assertEqual(t["ramadan_imsak"] == t["ramadan_suhoor_ends"], t["ramadan_description"] == t["ramadan_description_imsak"], lang)

    def test_a_copys_republisher_is_named(self):
        text_ = self.meta("en", republisher="Made-up Mirror")["description"]
        self.assertIn(language("en")["timetable"]["reproduced_copy"].replace("{republisher}", "Made-up Mirror"), text_)

    def test_a_cautious_citys_times_are_said_to_be_combined(self):
        t = language("en")["timetable"]
        text_ = self.meta("en", entryClass="C")["description"]
        self.assertIn(t["combined"], text_)
        self.assertNotIn(t["reproduced"], text_)

    def test_a_page_with_no_times_promises_none(self):
        for lang in SITE_LANGS:
            meta = pages(site(after=between()))[lang]["meta"]
            title = language(lang)["timetable"]["ramadan_title"].replace("{city}", "Made-up City")
            self.assertNotIn(title.partition("{gregorian}")[2], meta["title"])
            self.assertNotIn("card", meta)

    def test_the_waiting_pages_description_ends_its_sentences_as_the_language_does(self):
        """The full stop between the country and the sentence is the code's own: a danda in Bengali and Hindi, Urdu's own mark."""
        stops = {"ur": "۔", "bn": "।", "hi": "।"}
        for lang in SITE_LANGS:
            waiting = language(lang)["timetable"]["ramadan_waiting"]
            said = pages(site(after=between()))[lang]["meta"]["description"]
            self.assertTrue(said.endswith(f"United Kingdom{stops.get(lang, '.')} {waiting}"), f"{lang}: {said}")
            self.assertEqual(stops.get(lang, "."), waiting[-1], lang)

    def test_a_city_with_its_countrys_name_is_named_once(self):
        """Singapore, in the languages in which the two are one word."""
        for lang in SITE_LANGS:
            for data in (site(month()), site(month(printed=True)), site(after=between())):
                written = {}
                for name in ("Singapore", "United Kingdom"):
                    for city in data.ramadan + data.after_ramadan:
                        for page in city["pages"].values():
                            page.update(city="Singapore", country=name)
                    written[name] = pages(data)[lang]
                meta = written["Singapore"]["meta"]
                self.assertEqual([1, 1], [meta[k].count("Singapore") for k in ("title", "description")], f"{lang}: {meta['description']}")
                # What is left out is the country and the comma before it, and nothing where the two have different names.
                self.assertEqual(re.sub("[,،] United Kingdom", "", written["United Kingdom"]["meta"]["description"]), meta["description"], lang)

    def test_the_share_cards_stand_ready_for_every_language(self):
        hub = built(many())
        for lang in SITE_LANGS:
            self.assertEqual(f"ramadan-{lang}", self.meta(lang)["card"])
            for card in (f"ramadan-{lang}", f"ramadan-hub-{lang}"):
                with open(os.path.join(SITE, "assets", "og", card + ".jpg"), "rb") as f:
                    self.assertEqual(b"\xff\xd8", f.read(2), card)
        for lang in HUB_LANGS:
            self.assertEqual(f"ramadan-hub-{lang}", hub[("" if lang == "en" else lang + "/") + "ramadan/"]["meta"]["card"])

    def test_a_note_on_the_first_day_dates_the_page_and_nothing_else_does(self):
        self.assertIsNone(pages(site(month()))["en"].get("lastmod"))
        self.assertEqual("2027-02-08", pages(site(month(announced={"first": "2027-02-09", "noted": "2027-02-08"})))["en"]["lastmod"])

    @unittest.skipIf(importlib.util.find_spec("markdown") is None, "site/build.py needs the markdown package")
    def test_the_sitemap_gives_a_page_the_date_it_brings_and_the_others_none(self):
        import build
        with tempfile.TemporaryDirectory() as out, unittest.mock.patch.multiple(
                build, OUT=out, SITEMAP=[("a/", {"en": "a/"}, "a/", "2027-02-08"), ("b/", {"en": "b/"}, "b/", None)]):
            build.write_sitemap()
            with open(os.path.join(out, "sitemap.xml"), encoding="utf-8") as f:
                urls = re.findall(r"<url>.*?</url>", f.read(), re.S)
        self.assertEqual([["2027-02-08"], []], [re.findall(r"</loc>\n    <lastmod>([^<]*)</lastmod>", url) for url in urls])


class WordsTest(unittest.TestCase):
    @beside_the_app
    def test_every_new_sentence_says_ramadan_as_the_app_does(self):
        by_lang = ramadan_names()
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            for key in ("ramadan_name", "ramadan_link", "ramadan_title", "ramadan_description", "ramadan_description_imsak", "ramadan_hub_title",
                        "ramadan_hub_h1", "ramadan_hub_name", "ramadan_hub_lede", "ramadan_hub_waiting", "ramadan_fold", "ramadan_expected",
                        "ramadan_announced", "ramadan_waiting"):
                self.assertIn(by_lang[lang], t[key], f"{lang} {key}")

    def test_no_sentence_is_left_in_english_and_every_one_keeps_its_places(self):
        english = language("en")["timetable"]
        for lang in SITE_LANGS[1:]:
            t = language(lang)["timetable"]
            for key in (k for k in english if k.startswith("ramadan_") and len(english[k]) > 25):
                self.assertNotEqual(english[key], t[key], f"{lang} {key}")
                self.assertEqual(set(re.findall(r"\{\w+\}", english[key])), set(re.findall(r"\{\w+\}", t[key])), f"{lang} {key}")

    # What the native readers read as something else, by language: "always" for "every time", "more and more each day" for "day by
    # day", "once the month is over" for "if it has thirty days", "in Ramadan" for "Ramadan's times", "the number of days" for the day's.
    # And a French "made on" that agrees with a sheet named only at the sentence's end.
    MISREAD = {
        "en": ("every time still", "month completes", "once every day"), "ar": ("السحور والإفطار ومواقيت الصلاة كلها، يومًا", "وقتٌ عرض", "وإن بدأ حيث"),
        "fr": ("S’il commence", "une page par ville, à", "Créée le"), "tr": ("her vakit", "her günü yayımlanan", "her şehre bir sayfa, tek", "not tarihi"),
        "id": ("kota yang dicetak", "menampilkan waktu Ramadan"), "ur": ("ہر وقت", "روز بہ روز"),
        "bn": ("দিনের সংখ্যা", "মাস পূর্ণ", "শুরু হতে পারে", "রমজানের সময় দেখায়"), "fa": ("هر وقت ", "وقتی", "روز به روز"),
        "ms": ("yang sama ada", "waktu tetap", "bandar yang dicetak"), "hi": ("हर समय", "दिन-ब-दिन", "महीना पूरा", "रमज़ान के समय"),
    }

    def test_no_sentence_has_the_words_a_native_reader_took_for_something_else(self):
        for lang in SITE_LANGS:
            t = language(lang)["timetable"]
            for key in (k for k in t if k.startswith("ramadan_")):
                for words in self.MISREAD[lang]:
                    self.assertNotIn(words, t[key], f"{lang} {key}")

    def test_the_time_ends_once_for_suhoor_and_begins_for_iftar_in_the_arabic_description(self):
        """"The end of suhoor and of iftar" is what one reads where nothing parts the two."""
        self.assertIn("نهاية السحور ووقت الإفطار", language("ar")["timetable"]["ramadan_description"])

    def test_french_holds_its_colon_and_semicolon_to_the_word_before(self):
        """As the home and the support page and the app: no line begins with the mark."""
        t = language("fr")["timetable"]
        marked = {k: v for k, v in t.items() if k.startswith("ramadan_") and re.search("[:;]", v)}
        self.assertGreater(len(marked), 6)
        for key, sentence in marked.items():
            self.assertEqual([], re.findall("[^\u202f][:;]", sentence), key)

    @unittest.skipIf(importlib.util.find_spec("markdown") is None, "site/build.py needs the markdown package")
    def test_every_language_has_every_sentence_and_only_the_source_line_of_these_pages_may_be_one_languages_own(self):
        import build
        langs = {lang: copy.deepcopy(language(lang)) for lang in SITE_LANGS}
        self.assertEqual([], build.check_timetable_keys(langs))
        langs["ur"]["timetable"]["ramadan_notes"] = "x"
        del langs["ur"]["timetable"]["ramadan_app"]
        problems = build.check_timetable_keys(langs)
        self.assertEqual(1, len(problems))
        self.assertIn("missing ['ramadan_app'], extra ['ramadan_notes']", problems[0])

    def test_the_arabic_source_line_speaks_of_the_timetable(self):
        """It stands after «جدول …», which is masculine."""
        t = language("ar")["timetable"]
        for key in ("reproduced", "reproduced_copy", "reproduced_part"):
            self.assertTrue(t[key].startswith("أعاد تقوى حسابه وتحقّق منه"), key)

    def test_the_urdu_source_line_speaks_of_one_timetable(self):
        """The verb is in the singular after «نقشۂ اوقات», as on the app's sheet: on a Ramadan page and on the city's own."""
        t = language("ur")["timetable"]
        for key in ("reproduced", "reproduced_copy", "reproduced_part"):
            self.assertTrue(t[key].startswith("تقویٰ نے دوبارہ نکالا اور"), key)
        for changes in ({}, {"republisher": "Made-up Mirror"}, {"partlyRepublisher": "Made-up Mirror"}):
            data = site(month(**changes))
            data.cities[0].update(changes)
            page = pages(data)["ur"]
            for said in (page["body"], page["meta"]["description"], data.source_line(data.cities[0], "ur")):
                self.assertIn("تقویٰ نے دوبارہ نکالا اور", said)
                self.assertNotIn("نکالے", said)
                self.assertEqual(bool(changes), "Made-up Mirror" in said)

    def test_urdu_speaks_of_taqwa_as_a_he_beside_the_apps_buttons_too(self):
        """As everywhere else on the site and in the app: "calls", "works" and "shows" are in the masculine."""
        t = language("ur")["timetable"]
        for key in ("app_body", "waiting_app_body"):
            for verb in ("بلاتا ہے", "چلتا ہے", "دکھاتا"):
                self.assertIn(verb, t[key], key)
            self.assertNotRegex(t[key], "بلاتی|چلتی|دکھاتی", key)

    def test_where_mosques_differ_the_app_waits_for_the_latest_time_and_not_for_the_newest_timetable(self):
        """"Jadwal yang paling akhir" is the newest timetable, "jadual yang paling lewat" one that is late to arrive."""
        for lang, time, timetable in (("id", "menunggu waktu yang paling akhir", "jadwal yang paling akhir"),
                                      ("ms", "menunggu waktu yang paling lewat", "jadual yang paling lewat")):
            said = language(lang)["timetable"]["waiting_app_cautious"]
            self.assertIn(time, said, lang)
            self.assertNotIn(timetable, said, lang)

    def test_the_malay_label_that_stands_by_default_has_no_word_for_neglect_beside_the_prayer(self):
        """"Lalai" is software's word for a default, and beside "solat" the one for neglecting the prayer."""
        said = language("ms")["timetable"]["waiting_app"]
        self.assertNotIn("lalai", said)
        self.assertIn("biasanya", said)

    def test_the_persian_sheet_names_the_app_by_the_word_beside_the_code(self):
        """«برنامه» on a sheet of times can be the timetable itself; the app's own sheet says «اپلیکیشن» too."""
        said = language("fa")["timetable"]["ramadan_made_on"]
        self.assertIn("اپلیکیشن وقت تازه را نشان می‌دهد", said)
        self.assertNotIn("برنامه", said)

    def test_bengali_has_one_spelling_for_the_end_of_suhoor(self):
        """সেহরি, as the app writes it."""
        words = json.dumps(language("bn"), ensure_ascii=False)
        self.assertIn("সেহরি", words)
        self.assertNotIn("সাহরি", words)


if __name__ == "__main__":
    unittest.main()
