"""Tests of tools/build-city-db.py's Persian, Hindi and Malay rules (WIKIDATA_LANGS): which Wikidata label becomes a city's
name, the hand fixes and drops, and the second match by a city's own item, which fills only a gap; of its Urdu letters;
and of the other names a city is found by (OTHER_NAMES). The script is imported: importing it downloads and writes nothing
(its work runs from main()), and the cases that build names point it at a scratch snapshot, or at a scratch GeoNames of a
few cities (UrduRebuild), never at the network or the bundle. Standard library only; scripts/test.sh runs them, and so can
anyone:

    python3 tools/test_build_city_db.py
"""
import ast
import collections
import contextlib
import csv
import importlib.util
import io
import math
import os
import pathlib
import sys
import tempfile
import unicodedata
import unittest
import zipfile

TOOLS = os.path.dirname(os.path.abspath(__file__))
_argv = sys.argv
sys.argv = ["import"]
_spec = importlib.util.spec_from_file_location("build_city_db", os.path.join(TOOLS, "build-city-db.py"))
bcd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(bcd)
sys.argv = _argv


# About 60 % of the 964 names the Malay file holds (WP6: 18 December 2026), so that a failed fetch cannot ship an empty file.
MALAY_FLOOR = 600


def name(lang, label, english):
    """The name [label] gives a city called [english], or None, as wikidata_names takes it."""
    taken, _ = bcd.wikidata_label(lang, label, english)
    if taken is not None and bcd.adds_place_word(lang, taken, english):
        return None
    return taken


class PlaceWords(unittest.TestCase):
    def test_a_word_for_city_the_name_does_not_have_is_not_taken(self):
        self.assertIsNone(name("hi", "मैड्रिड शहर", "Madrid"))
        self.assertIsNone(name("fa", "شهر دبی", "Dubai"))
        self.assertIsNone(name("fa", "بندر بوشهر", "Bushehr"))
        self.assertIsNone(name("fa", "شهر نمونه", "Nemune"))

    def test_a_word_the_english_name_holds_too_is_kept(self):
        self.assertEqual(name("fa", "بندر انزلی", "Bandar-e Anzali"), "بندر انزلی")
        self.assertEqual(name("fa", "کانزاس سیتی", "Kansas City"), "کانزاس سیتی")
        self.assertEqual(name("hi", "गांधी नगर", "Gandhinagar"), "गांधी नगर")
        self.assertEqual(name("hi", "न्यूयॉर्क नगर", "New York City"), "न्यूयॉर्क नगर")

    def test_a_word_inside_one_written_word_is_not_a_place_word(self):
        self.assertEqual(name("fa", "شهرکرد", "Shahr-e Kord"), "شهرکرد")
        self.assertEqual(name("fa", "شهرکرد", "Shahrekord"), "شهرکرد")
        self.assertEqual(name("hi", "बुलंदशहर", "Bulandshahr"), "बुलंदशहर")


class Qualifiers(unittest.TestCase):
    def test_two_forms_with_a_slash_or_a_spaced_hyphen_are_not_a_name(self):
        self.assertIsNone(name("fa", "بمبئی/مومبای", "Mumbai"))
        self.assertIsNone(name("hi", "तेस्फ़ा - कफ़्र शोक्र", "Kafr Shukr"))

    def test_a_unit_word_is_not_a_name(self):
        self.assertIsNone(name("fa", "شهرستان چیتاگونگ", "Chattogram"))

    def test_a_plain_name_is_taken(self):
        self.assertEqual(name("fa", "تهران", "Tehran"), "تهران")
        self.assertEqual(name("hi", "लखनऊ", "Lucknow"), "लखनऊ")


class HandFixesAndDrops(unittest.TestCase):
    def test_the_tables_are_well_formed(self):
        bcd.check_name_fixes()  # exits on a bad fix, or an id both fixed and dropped

    def test_no_id_is_both_fixed_and_dropped(self):
        for lang in bcd.WIKIDATA_LANGS:
            self.assertFalse(set(bcd.NAME_DROPS[lang]) & set(bcd.NAME_FIXES[lang]), lang)

    def test_the_named_cases(self):
        fa, hi = bcd.NAME_FIXES["fa"], bcd.NAME_FIXES["hi"]
        self.assertEqual(fa["1271987"], "اتاوه")  # Etawah, not Ottawa's name
        self.assertEqual(fa["1271308"], "غازی‌آباد")  # Ghaziabad with ghayn and its non-joiner
        self.assertEqual(fa["1275339"], fa["1275339"].split("/")[0])  # Mumbai: one form
        self.assertEqual(fa["292223"], "شهر دبی".split(" ")[1])  # Dubai: the bare name
        self.assertIn("128747", bcd.NAME_DROPS["hi"])  # Karaj: the Hindi label misreads it


class SecondMatch(unittest.TestCase):
    """A row with a ninth cell, match, speaks only for a language the GeoNames id's items left without a name."""

    def build(self, rows):
        header = "geonameId\tqid\tfa\thi\ten\tlat\tlon\tfetched\tmatch\n"
        with tempfile.NamedTemporaryFile("w", suffix=".tsv", delete=False, encoding="utf-8") as fh:
            fh.write("# scratch\n" + header + "\n".join("\t".join(r) for r in rows) + "\n")
        saved = bcd.WIKIDATA_SNAPSHOT, bcd.WIKIDATA_MS_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS
        bcd.WIKIDATA_SNAPSHOT, bcd.WIKIDATA_MS_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS = fh.name, "/nonexistent.tsv", {}, {}
        try:
            names, _ = bcd.wikidata_names({"1": ("Madrid", 40.4168, -3.7038)})
        finally:
            bcd.WIKIDATA_SNAPSHOT, bcd.WIKIDATA_MS_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS = saved
            os.unlink(fh.name)
        return names

    def test_it_fills_a_gap(self):
        names = self.build([
            ["1", "Q116170766", "", "मैड्रिड शहर", "Madrid city", "40.4084", "-3.6876", "2026-12-05"],
            ["1", "Q2807", "مادرید", "मद्रिद", "Madrid", "40.4168", "-3.7038", "2026-12-05", "enwiki title 0.1 km"],
        ])
        self.assertEqual(names["hi"].get("1"), "मद्रिद")
        self.assertEqual(names["fa"].get("1"), "مادرید")

    def test_it_never_changes_a_name_the_id_gives(self):
        names = self.build([
            ["1", "Q1", "تهران", "", "Madrid", "40.4168", "-3.7038", "2026-12-05"],
            ["1", "Q2807", "مادرید", "मद्रिद", "Madrid", "40.4168", "-3.7038", "2026-12-05", "search 0.1 km"],
        ])
        self.assertEqual(names["fa"].get("1"), "تهران")
        self.assertEqual(names["hi"].get("1"), "मद्रिद")

    def test_it_is_not_taken_beyond_its_distance(self):
        names = self.build([
            ["1", "Q2807", "مادرید", "", "Madrid", "40.8", "-3.7038", "2026-12-05", "search 42.7 km"],
        ])
        self.assertNotIn("1", names["fa"])


# --- Malay (WP6): Wikidata's Malay labels, in Latin letters, from their own snapshot ---
class MalayLabels(unittest.TestCase):
    def test_a_difference_in_marks_only_is_not_a_name_here(self):
        # Characterisation: green on 43a6b1f1 too; the shared qualifier, english and script checks already gave ms
        # labels these reasons.
        # The conservative rule, as fa and hi use: the site's four marks-only names are NAME_FIXES' instead.
        self.assertEqual(bcd.wikidata_label("ms", "Salalah", "\u015e\u0101l\u0101lah"), (None, "english"))
        self.assertEqual(bcd.wikidata_label("ms", "Cairo", "Cairo"), (None, "english"))
        self.assertEqual(bcd.wikidata_label("ms", "Xi'an", "Xi\u2019an"), (None, "english"))

    def test_a_different_name_is_a_name(self):
        self.assertEqual(bcd.wikidata_label("ms", "Kaherah", "Cairo"), ("Kaherah", "name"))
        self.assertEqual(bcd.wikidata_label("ms", "Kota Kinabalu", "Kota Kinabalu"), (None, "english"))

    def test_a_malay_qualifier_is_not_a_name(self):
        # Characterisation: green on 43a6b1f1 too; the shared qualifier, english and script checks already gave ms
        # labels these reasons.
        self.assertEqual(bcd.wikidata_label("ms", "Kuala Lumpur (bandar)", "Kuala Lumpur"), (None, "qualifier"))
        self.assertEqual(bcd.wikidata_label("ms", "Bandar, Johor", "Johor Bahru"), (None, "qualifier"))
        self.assertEqual(bcd.wikidata_label("ms", "Pulau Pinang - George Town", "George Town"), (None, "qualifier"))

    def test_a_letter_that_is_not_latin_is_not_a_name(self):
        # Characterisation: green on 43a6b1f1 too; the shared qualifier, english and script checks already gave ms
        # labels these reasons.
        self.assertEqual(bcd.wikidata_label("ms", "\u0637\u0631\u0627\u0628\u0644\u0633", "Tripoli"), (None, "script"))
        self.assertEqual(bcd.wikidata_label("ms", "Villaz\u00f3n", "Tupiza"), (None, "script"))

    def test_a_unit_word_is_not_a_name_in_any_case(self):
        self.assertEqual(bcd.wikidata_label("ms", "Daerah Hulu Langat", "Hulu Langat"), (None, "unit"))
        self.assertEqual(bcd.wikidata_label("ms", "Jajahan Kinta", "Ipoh"), (None, "unit"))

    def test_a_unit_or_a_temple_or_a_base_is_not_a_town(self):
        # Review 0, finding 1b and 1c: Brunei's mukim, Indonesia's distrik, Korea's kaunti, a temple (kuil), a base.
        for label, english in [("Distrik Martapura", "Martapura"), ("Mukim Mentiri", "Mentiri"),
                               ("Kaunti Sonbong", "Sonbong"), ("Kuil Murudeshwara", "Murudeshwara"),
                               ("Pangkalan Shahjahanpur", "Shahjahanpur")]:
            self.assertEqual(bcd.wikidata_label("ms", label, english), (None, "unit"), label)

    def test_a_place_word_the_english_name_lacks_is_not_taken(self):
        self.assertTrue(bcd.adds_place_word("ms", "Bandaraya Ipoh", "Ipoh"))
        self.assertTrue(bcd.adds_place_word("ms", "Pekan Klang", "Klang"))
        self.assertFalse(bcd.adds_place_word("ms", "Bandar Seri Begawan", "Bandar Seri Begawan"))
        self.assertFalse(bcd.adds_place_word("ms", "Kota Kinabalu", "Kota Kinabalu"))
        self.assertFalse(bcd.adds_place_word("ms", "Kaherah", "Cairo"))

    def test_an_english_label_that_adds_city_town_or_district_is_not_taken(self):
        # Wikidata's Malay label is often the English one with a word added: "Zanzibar City", "Wakiso Town".
        self.assertTrue(bcd.adds_place_word("ms", "Zanzibar City", "Zanzibar"))
        self.assertTrue(bcd.adds_place_word("ms", "City of Kisumu", "Kisumu"))
        self.assertTrue(bcd.adds_place_word("ms", "Mizda District", "Mizdah"))
        self.assertTrue(bcd.adds_place_word("ms", "Herning Munisipaliti", "Herning"))
        self.assertFalse(bcd.adds_place_word("ms", "Bandar Kuwait", "Kuwait City"))

    def test_an_airport_is_not_a_city(self):
        self.assertEqual(bcd.wikidata_label("ms", "Muret Lapangan Terbang L'Herm", "Muret"), (None, "unit"))

    def test_ms_is_a_wikidata_language_and_its_tables_are_well_formed(self):
        self.assertIn("ms", bcd.WIKIDATA_LANGS)
        self.assertIn("ms", bcd.NAME_FIXES)
        self.assertIn("ms", bcd.NAME_DROPS)
        bcd.check_name_fixes()
        self.assertFalse(set(bcd.NAME_DROPS["ms"]) & set(bcd.NAME_FIXES["ms"]))

    def test_the_names_that_review_0_found_wrong_are_dropped_and_not_in_the_file(self):
        # Each id's Wikidata label is another place's name, a misspelling, a census code or a part of the city.
        wrong = {"1263522", "1562548", "3437954", "6822147", "1265859", "1261470", "1255654", "2112309", "7626291",
                 "3583334", "1268338", "1268339", "1253559", "1264989", "1639500", "1777077", "1771304", "1783557",
                 "1783956", "1806651", "1184845", "1715348", "1275582"}
        for i in wrong:
            self.assertIn(i, bcd.NAME_DROPS["ms"], i)
            self.assertNotIn(i, MalayFileAgreesWithTheSite.file_names(), i)

    def test_the_names_that_review_1_found_wrong_are_dropped_and_not_in_the_file(self):
        # Each id's Wikidata label is another town's name, or a misspelling of the city's own name.
        wrong = {"1269406", "1257093", "1854022", "3985604", "1271883", "2483968", "1261531", "1276416", "1272375",
                 "294098", "3868626"}
        for i in wrong:
            self.assertIn(i, bcd.NAME_DROPS["ms"], i)
            self.assertNotIn(i, MalayFileAgreesWithTheSite.file_names(), i)

    def test_every_hand_drop_of_ms_does_something(self):
        # A drop is for a label the rules would take; a label the unit or place-word rules already reject needs none.
        names = MalayFileAgreesWithTheSite.file_names()
        self.assertNotIn("2991153", bcd.NAME_DROPS["ms"])  # Muret: "Lapangan" (airport) is a unit word
        self.assertNotIn("2991153", names)
        # Former names stay as Malay exonyms (Bangalore, Gulbarga, Port Elizabeth): one rule, no drop for them.
        for i in ("1261012", "1269939", "1275701", "1270752", "1273626", "964420", "616062"):
            self.assertNotIn(i, bcd.NAME_DROPS["ms"], i)

    def test_the_named_cases(self):
        ms = bcd.NAME_FIXES["ms"]
        self.assertEqual(ms["360630"], "Kaherah")
        self.assertEqual(ms["361058"], "Iskandariah")
        self.assertEqual(ms["1880252"], "Singapura")
        self.assertEqual(len(ms), 13)  # the website's eleven checked names that differ from the English ones, and two misspelt

    def test_a_snapshot_row_without_an_ms_cell_still_reads(self):
        with tempfile.NamedTemporaryFile("w", suffix=".tsv", delete=False, encoding="utf-8") as fh:
            fh.write("# scratch\ngeonameId\tqid\tfa\thi\ten\tlat\tlon\tfetched\n"
                     "1\tQ2807\t\t\tMadrid\t40.4\t-3.7\t2026-12-05\n")
        saved = bcd.WIKIDATA_MS_SNAPSHOT
        bcd.WIKIDATA_MS_SNAPSHOT = "/nonexistent.tsv"
        try:
            row = bcd.read_wikidata_snapshot(fh.name)["1"][0]
        finally:
            bcd.WIKIDATA_MS_SNAPSHOT = saved
            os.unlink(fh.name)
        self.assertEqual(row["ms"], "")

    def test_the_malay_label_of_an_item_reaches_its_city(self):
        with tempfile.NamedTemporaryFile("w", suffix=".tsv", delete=False, encoding="utf-8") as a:
            a.write("# scratch\ngeonameId\tqid\tfa\thi\ten\tlat\tlon\tfetched\n"
                    "1\tQ1\t\t\tCairo\t30.06\t31.25\t2026-12-05\n"
                    "1\tQ2\t\t\tCairo Governorate\t30.06\t31.25\t2026-12-05\n")
        with tempfile.NamedTemporaryFile("w", suffix=".tsv", delete=False, encoding="utf-8") as b:
            b.write("# scratch\nqid\tms\tfetched\nQ1\tKaherah\t2026-12-18\n")
        saved = bcd.WIKIDATA_SNAPSHOT, bcd.WIKIDATA_MS_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS
        bcd.WIKIDATA_SNAPSHOT, bcd.WIKIDATA_MS_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS = a.name, b.name, {}, {}
        try:
            names, _ = bcd.wikidata_names({"1": ("Cairo", 30.06, 31.25)})
        finally:
            bcd.WIKIDATA_SNAPSHOT, bcd.WIKIDATA_MS_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS = saved
            os.unlink(a.name)
            os.unlink(b.name)
        self.assertEqual(names["ms"].get("1"), "Kaherah")


class MalayFileAgreesWithTheSite(unittest.TestCase):
    """site/cities.tsv's ms= names were checked by hand on 4 December 2026 and win on the site's pages. The file the app
    bundles must never say otherwise: for each of those cities it has no row, or the site's name. This only reads
    site/cities.tsv, and the file the build wrote."""

    ROOT = os.path.dirname(TOOLS)
    FILES = os.path.join(ROOT, "shared", "src", "commonMain", "composeResources", "files")

    @classmethod
    def file_names(cls):
        return dict(cls.rows_of(os.path.join(cls.FILES, "city-names-ms.csv")))

    @staticmethod
    def rows_of(path):
        with open(path, encoding="utf-8") as fh:
            return [line.rstrip("\n").split(",", 1) for line in fh.readlines()[1:] if line.strip()]

    def rows(self, path):
        with open(path, encoding="utf-8") as fh:
            return [line.rstrip("\n").split(",", 1) for line in fh.readlines()[1:] if line.strip()]

    def test_the_file_never_disagrees_with_the_sites_names(self):
        file = dict(self.rows(os.path.join(self.FILES, "city-names-ms.csv")))
        disagree = []
        with open(os.path.join(self.ROOT, "site", "cities.tsv"), encoding="utf-8") as fh:
            for line in fh:
                cells = line.rstrip("\n").split("\t")
                if line.startswith("#") or len(cells) < 5:
                    continue
                site = dict(pair.split("=", 1) for pair in cells[4].split(";") if "=" in pair).get("ms")
                if site is not None and cells[1] in file and file[cells[1]] != site:
                    disagree.append((cells[1], site, file[cells[1]]))
        self.assertEqual(disagree, [])

    def test_no_malay_name_is_another_towns_english_name(self):
        # Two rows that read alike beside each other cannot be told apart in the search. A name that is another bundled
        # city's English name, in the same region and country and more than 15 km away, is that city's name.
        # (Closer ones are a GeoNames duplicate or the municipality around the town.)
        cities = {r[0]: r for r in csv.reader(open(os.path.join(self.FILES, "cities.csv"), encoding="utf-8"))
                  if r[0] != "id"}
        by_key = {}
        for r in cities.values():
            by_key.setdefault((bcd.latin_key(r[1]), r[2], r[3]), []).append(r)
        p = math.pi / 180
        clashes = []
        for gid, ms in self.file_names().items():
            mine = cities[gid]
            for other in by_key.get((bcd.latin_key(ms), mine[2], mine[3]), []):
                if other[0] == gid:
                    continue
                a, b, c, d = float(mine[5]), float(mine[6]), float(other[5]), float(other[6])
                h = math.sin((c - a) * p / 2) ** 2 + math.cos(a * p) * math.cos(c * p) * math.sin((d - b) * p / 2) ** 2
                if 12742 * math.asin(min(1.0, math.sqrt(h))) > 15:
                    clashes.append((gid, ms, other[0]))
        self.assertEqual(clashes, [])

    def test_no_malay_name_is_another_items_label(self):
        # A name that Wikidata also gives, in Malay, to an item that is not the city's own is the label of that other
        # place, unless that item's English label is the name itself or one of the city's own items' English labels.
        snapshot = bcd.read_wikidata_snapshot(bcd.WIKIDATA_SNAPSHOT)
        by_label = {}
        for items in snapshot.values():
            for item in items:
                if item["ms"]:
                    by_label.setdefault(bcd.latin_key(item["ms"]), []).append(item)
        stolen = []
        for gid, ms in self.file_names().items():
            key = bcd.latin_key(ms)
            own = {i["qid"] for i in snapshot.get(gid, [])}
            own_en = {bcd.latin_key(i["en"]) for i in snapshot.get(gid, [])}
            for item in by_label.get(key, []):
                if item["qid"] in own:
                    continue
                if bcd.latin_key(item["en"]) == key or bcd.latin_key(item["en"]) in own_en:
                    continue
                stolen.append((gid, ms, item["qid"], item["en"]))
        self.assertEqual(stolen, [])

    def test_the_file_is_not_a_failed_fetch(self):
        ids = {r[0] for r in self.rows(os.path.join(self.FILES, "cities.csv"))}
        names = self.rows(os.path.join(self.FILES, "city-names-ms.csv"))
        self.assertGreater(len(names), MALAY_FLOOR)
        self.assertTrue(all(r[0] in ids for r in names))
        self.assertTrue(all("," not in r[1] and r[1] == r[1].strip() for r in names))


# --- Urdu (WP70): GeoNames' names in Urdu's letters, and the hand-checked names over them ---

# What GeoNames gave for each name the letter rule alone (urdu_name) puts right. A name that needed a decision is in
# NAME_FIXES["ur"], whose comments say what GeoNames had for it. Six of these, right in their letters, were still not the
# city's usual name, and have it there since, over the rule: Vanadzor, Zwolle, Baihar, Johor Bahru, Yatsushiro, Yurihonjo.
GEONAMES_HAD = {
    # An Arabic keyboard's kaf, yeh, alef maksura and heh.
    "52078": "زيلع",  # Saylac
    "89055": "البيضاء",  # Al Bayda
    "172408": "السويداء",  # As-Suwayda
    "237379": "انديلے",  # Ndele
    "350203": "رشيد",  # Rosetta
    "616530": "وناديزور",  # Vanadzor
    "627907": "گوميل",  # Homyel'
    "1168226": "پتوكى",  # Pattoki
    "1172682": "كندياں",  # Kundian
    "1183614": "كريم آباد",  # Karimabad
    "1262097": "نكودر",  # Nakodar
    "1605215": "اتراديت",  # Uttaradit
    "2475744": "تيزي وزو",  # Tizi Ouzou
    "2475860": "تسمسيلت",  # Tissemsilt
    "2476403": "تيميمون",  # Timimoun
    "2476897": "تيارت",  # Tiaret
    "2481007": "سيدي بلعباس",  # Sidi Bel Abbes
    "2481700": "سطيف",  # Setif
    "2483668": "غليزان",  # Relizane
    "2484620": "أم البواقي",  # Oum el Bouaghi
    "2485926": "وهران",  # Oran
    "2492913": "جيجل",  # Jijel
    "2521420": "بطليوس",  # Badajoz
    "2743477": "زووله",  # Zwolle
    "3464975": "كوريتيبا",  # Curitiba
    "3671519": "پويرٹو کیرینو",  # Puerto Carreno
    "3992619": "پیئدراس نیگراس، كواہويلا",  # Piedras Negras
    "4044012": "هاگاتنا",  # Hagatna
    "5258296": "كاوكاونا، وسکونسن",  # Kaukauna
    "5381002": "پيراڈائز، کیلیفورنیا",  # Paradise, California
    "5509952": "پيراڈائز، نیواڈا",  # Paradise, Nevada
    # A do-chashmi he with no consonant before it to breathe on.
    "121110": "پیرانشھر",  # Piranshahr
    "127319": "خرمشھر",  # Khorramshahr
    "1172451": "لاھور",  # Lahore
    "1277776": "بیھڑ",  # Baihar
    "1732752": "جوھر بھرو",  # Johor Bahru
    "1848445": "یتسھیرو، کمموٹو",  # Yatsushiro
    "2378736": "کیھیدی",  # Kaedi
    "2611396": "تورشھاون",  # Torshavn
    "6822202": "یوریھونجو، اکتا",  # Yurihonjo
    # An alef with a hamza at a word's start.
    "2484933": "أولاد جلال",  # Ouled Djellal
    "2491191": "الأغواط",  # Laghouat
    "3836846": "سان نکولس ڈے لوس أروئیوس",  # San Nicolas de los Arroyos
}


class UrduLetters(unittest.TestCase):
    def test_an_arabic_keyboards_letters_become_urdus(self):
        self.assertEqual(bcd.urdu_name("پتوكى"), "پتوکی")
        self.assertEqual(bcd.urdu_name("كريم آباد"), "کریم آباد")
        self.assertEqual(bcd.urdu_name("وهران"), "وہران")

    def test_a_do_chashmi_he_stands_only_after_a_consonant_it_breathes_on(self):
        self.assertEqual(bcd.urdu_name("لاھور"), "لاہور")
        self.assertEqual(bcd.urdu_name("خرمشھر"), "خرمشہر")
        self.assertEqual(bcd.urdu_name("ھالا"), "ہالا")
        self.assertEqual(bcd.urdu_name("بھوپال ھالا"), "بھوپال ہالا")  # a space is not a consonant
        for right in ("بھوپال", "پھوکیت", "تھانے", "میرٹھ", "جھنگ", "چھترپور", "سندھ", "ڈھاکہ", "مظفر گڑھ", "کھلنا",
                      "شنگھائی", "نھا ٹرانگ"):
            self.assertEqual(bcd.urdu_name(right), right)
        # A haraka may stand between the two.
        self.assertEqual(bcd.urdu_name("ب" + chr(0x064F) + "ھج"), "ب" + chr(0x064F) + "ھج")

    def test_an_alef_with_a_hamza_loses_it_at_a_words_start_and_keeps_it_inside_one(self):
        self.assertEqual(bcd.urdu_name("أم البواقي"), "ام البواقی")
        self.assertEqual(bcd.urdu_name("الأغواط"), "الاغواط")
        self.assertEqual(bcd.urdu_name("جرأت"), "جرأت")

    def test_the_spaces_are_plain_and_single(self):
        self.assertEqual(bcd.urdu_name("سوائی" + chr(0x00A0) + "مادھوپور "), "سوائی مادھوپور")

    def test_the_rule_done_twice_is_the_rule_done_once(self):
        for had in GEONAMES_HAD.values():
            once = bcd.urdu_name(had)
            self.assertNotEqual(once, had)
            self.assertEqual(bcd.urdu_name(once), once)

    def test_a_letter_the_rule_does_not_settle_stops_the_build(self):
        # A taa marbuta is a he at the end of حماہ and a round taa in حومۃ السوق: a person decides, in NAME_FIXES.
        for foreign in ("حماة", "امرڪوٽ", "Bun" + chr(0x012B), "جونیا" + chr(0x200C) + "ؤ"):
            with self.assertRaises(SystemExit) as stop:
                bcd.finished_names("ur", {"1": foreign, "2": "کراچی"}, {"1", "2"})
            self.assertIn("1 (", str(stop.exception))
            self.assertNotIn("2 (", str(stop.exception))
        self.assertEqual(bcd.finished_names("ur", {"2": "کراچی"}, {"2"}), {"2": "کراچی"})

    def test_a_hand_fix_must_be_in_urdus_letters_too(self):
        saved = bcd.NAME_FIXES
        try:
            for wrong in ("لاھور", "كراچی", "حماة"):
                bcd.NAME_FIXES = {"ur": {"1": wrong}}
                with self.assertRaises(SystemExit, msg=wrong):
                    bcd.check_name_fixes()
        finally:
            bcd.NAME_FIXES = saved

    def test_the_other_languages_keep_their_letters(self):
        self.assertEqual(bcd.finished_names("ar", {"1": "وهران", "2": "حماة"}, {"1", "2"}), {"1": "وهران", "2": "حماة"})


class UrduFileIsWhatTheToolWrites(unittest.TestCase):
    """GeoNames' files are not in the repository, so a change to the rule or to NAME_FIXES["ur"] reaches the bundled file
    by --urdu-only, which writes it again from itself. Held together here: a hand edit of the file that the tool would
    not write, or a rule or a fix the file does not have yet, fails."""

    FILES = os.path.join(os.path.dirname(TOOLS), "shared", "src", "commonMain", "composeResources", "files")

    def setUp(self):
        with open(os.path.join(self.FILES, "city-names-ur.csv"), encoding="utf-8", newline="") as fh:
            self.text = fh.read()
        self.names = dict(line.split(",", 1) for line in self.text.split("\n")[1:] if line)
        with open(os.path.join(self.FILES, "cities.csv"), encoding="utf-8") as fh:
            self.cities = {r["id"]: r["name"] for r in csv.DictReader(fh)}

    def test_geonames_own_spellings_come_out_of_the_tool_as_the_file(self):
        self.assertEqual([i for i, had in GEONAMES_HAD.items() if self.names[i] == had], [])
        self.assertEqual(bcd.finished_names("ur", {**self.names, **GEONAMES_HAD}, set(self.cities)), self.names)

    def test_the_urdu_only_run_writes_the_file_byte_for_byte(self):
        with tempfile.TemporaryDirectory() as scratch:
            for name in ("cities.csv", "city-names-ur.csv"):
                with open(os.path.join(self.FILES, name), "rb") as src, open(os.path.join(scratch, name), "wb") as dst:
                    dst.write(src.read())
            run(scratch, "--urdu-only")
            with open(os.path.join(scratch, "city-names-ur.csv"), encoding="utf-8", newline="") as fh:
                self.assertEqual(fh.read(), self.text)
            self.assertEqual(sorted(os.listdir(scratch)), ["cities.csv", "city-names-ur.csv"])

    def test_every_hand_fix_is_for_a_city_the_app_lists(self):
        self.assertEqual([i for i in bcd.NAME_FIXES["ur"] if i not in self.cities], [])

    def test_the_named_cases(self):
        for gid, name in {"1172451": "لاہور", "127319": "خرمشہر", "617638": "اورہی", "170017": "حماہ", "110690": "ابہا",
                          "1572151": "نھا ٹرانگ", "1183880": "بہاولپور", "1183883": "بہاولنگر", "1169027": "میرپور",
                          "1275812": "بھج", "1259110": "قادیان", "1173491": "کوہاٹ", "1170425": "میانوالی", "1184249": "اٹک",
                          "616530": "وانادزور", "1732752": "جوہر بہرو", "292932": "عجمان", "285629": "حولی", "72968": "مأرب",
                          "1215957": "ترمذ", "1270022": "حصار", "163345": "طرطوس", "2065594": "ماؤنٹ اسا",
                          "10524295": "رانی گنج", "1258470": "رانی گنج", "1736376": "کوتا بھارو",
                          "3075921": "ہاویروف"}.items():
            self.assertEqual(self.names[gid], name, self.cities[gid])


def run(out_dir, *args):
    """main() on [args], writing into [out_dir], with what it prints kept off the test's output."""
    saved = bcd.OUT_DIR, bcd.OUT, sys.argv
    bcd.OUT_DIR, bcd.OUT, sys.argv = str(out_dir), os.path.join(out_dir, "cities.csv"), ["build-city-db.py", *args]
    try:
        with contextlib.redirect_stderr(io.StringIO()):
            bcd.main()
    except SystemExit as stop:
        if stop.code not in (None, 0):
            raise
    finally:
        bcd.OUT_DIR, bcd.OUT, sys.argv = saved


class UrduRebuild(unittest.TestCase):
    """The whole build on a scratch GeoNames of a few cities: what a rebuild from new GeoNames files would write."""

    def build(self, urdu, file="city-names-ur.csv"):
        """[urdu], geonameId -> (the city's name, GeoNames' Urdu names for it), built: the Urdu names written, or the lines
        of another [file], header and all."""
        with tempfile.TemporaryDirectory() as scratch:
            scratch = pathlib.Path(scratch)
            rows = []
            for n, (gid, (english, _)) in enumerate(urdu.items()):
                f = [""] * 19
                f[0], f[1], f[4], f[5], f[8], f[10], f[14], f[17] = gid, english, "31.5", "74.3", "PK", "04", str(900 - n), "Asia/Karachi"
                rows.append("\t".join(f))
            with zipfile.ZipFile(scratch / "cities15000.zip", "w") as zf:
                zf.writestr("cities15000.txt", "\n".join(rows) + "\n")
            (scratch / "admin1.txt").write_text("PK.04\tPunjab\tPunjab\t1167710\n", encoding="utf-8")
            (scratch / "country.txt").write_text("# scratch\nPK\tPAK\t586\tPK\tPakistan\n", encoding="utf-8")
            alternate = [(gid, name) for gid, (_, names) in urdu.items() for name in names]
            (scratch / "alternate.txt").write_text(
                "".join(f"{n}\t{gid}\tur\t{name}\t\t\t\t\n" for n, (gid, name) in enumerate(alternate)), encoding="utf-8")
            (scratch / "wikidata.tsv").write_text("geonameId\tqid\tfa\thi\ten\tlat\tlon\tfetched\n", encoding="utf-8")
            (scratch / "out").mkdir()
            fields = ("CITIES_URL", "ADMIN1_URL", "COUNTRY_URL", "ALTNAMES_URL", "WIKIDATA_SNAPSHOT", "WIKIDATA_MS_SNAPSHOT")
            saved = [getattr(bcd, f) for f in fields]
            here = [(scratch / f).as_uri() for f in ("cities15000.zip", "admin1.txt", "country.txt")]
            for field, value in zip(fields, here + ["never:opened", str(scratch / "wikidata.tsv"), str(scratch / "none.tsv")]):
                setattr(bcd, field, value)
            try:
                run(scratch / "out", str(scratch / "alternate.txt"))
            finally:
                for field, value in zip(fields, saved):
                    setattr(bcd, field, value)
            lines = (scratch / "out" / file).read_text(encoding="utf-8").split("\n")
        if file != "city-names-ur.csv":
            return lines
        return dict(line.split(",", 1) for line in lines[1:] if line)

    def test_a_rebuild_from_geonames_keeps_every_kind_of_name(self):
        self.assertEqual(
            self.build({
                "1172451": ("Lahore", ["لاھور"]),  # the rule
                "1168226": ("Pattoki", ["پتوكى"]),  # the rule
                "170017": ("Hama", ["حماة"]),  # a hand fix over GeoNames' name
                "1880252": ("Singapore", []),  # a hand fix where GeoNames has none
                "1174872": ("Karachi", ["کراچی"]),  # neither
            }),
            {"170017": "حماہ", "1168226": "پتوکی", "1172451": "لاہور", "1174872": "کراچی", "1880252": "سنگاپور"},
        )

    def test_a_rebuild_puts_a_town_in_the_place_of_the_village_geonames_has_its_people_at(self):
        lahore, karachi = ("Lahore", ["لاہور"]), ("Karachi", ["کراچی"])
        village, town = ("Kot Ghulam Muhammad", []), ("Kot Ghulam Muhammad", ["کوٹ غلام محمد"])
        own = "11775180,Kot Ghulam Muhammad,Sindh,Pakistan,PK,25.28694,69.24586,Asia/Karachi"
        rows = self.build({"1172451": lahore, "1173272": village, "1332083": ("Bahawalnagar", []), "1174872": karachi}, "cities.csv")
        self.assertEqual([r.split(",")[0] for r in rows[1:] if r], ["1172451", "11775180", "1174872"])
        self.assertEqual(rows[2], own)
        # Once GeoNames lists the town itself, the town stands in its own row, once, and the village still goes.
        rows = self.build({"1172451": lahore, "1173272": village, "1174872": karachi, "11775180": town}, "cities.csv")
        self.assertEqual([r.split(",")[0] for r in rows[1:] if r], ["1172451", "1174872", "11775180"])

    def test_a_rebuild_with_a_name_nobody_decided_stops_and_names_it(self):
        with self.assertRaises(SystemExit) as stop:
            self.build({"1": ("Somewhere", ["القاهرة"]), "2": ("Karachi", ["کراچی"])})
        self.assertIn("1 (", str(stop.exception))


# --- The other names a city is found by (WP74) ---
class OtherNames(unittest.TestCase):
    """OTHER_NAMES, kept by hand, and city-other-names.csv, the one file written from it: the file is what the tool writes, and
    a name the file or the search could not hold stops the build. What the names do in the search, and the rules that need
    the search's own folding, are CityOtherNamesBundleTest's (shared/src/androidHostTest)."""

    FILES = os.path.join(os.path.dirname(TOOLS), "shared", "src", "commonMain", "composeResources", "files")

    def setUp(self):
        with open(os.path.join(self.FILES, "cities.csv"), encoding="utf-8") as fh:
            self.cities = {r["id"]: r["name"] for r in csv.DictReader(fh)}

    def check(self, table):
        """What check_other_names says of [table]; None when it takes it."""
        saved = bcd.OTHER_NAMES
        try:
            bcd.OTHER_NAMES = table
            bcd.check_other_names()
        except SystemExit as stop:
            return str(stop.code)
        finally:
            bcd.OTHER_NAMES = saved

    def test_the_table_is_well_formed(self):
        self.assertIsNone(self.check(bcd.OTHER_NAMES))
        self.assertGreater(sum(map(len, bcd.OTHER_NAMES["en"].values())), 1_000)

    def test_a_name_the_file_or_the_search_could_not_hold_stops_the_build(self):
        self.assertIsNone(self.check({"en": {"104515": ["Mecca", "Mekkah"]}, "tr": {"104515": ["Mekke-i"]}}))
        munich = unicodedata.normalize("NFD", "M" + chr(0xFC) + "nchen")
        for wrong, said in [
            ({"en": {"104515": ["Mecca, the city"]}}, "comma"),  # the app would read the name to its line's end, the csv quoted
            ({"en": {"104515": ["Mecca "]}}, "space"),
            ({"en": {"2867714": [munich]}}, "NFC"),
            ({"en": {"5368361": ["LA"]}}, "three letters"),
            ({"fa": {"2946447": ["\u0628\u0646"]}}, "three letters"),
            ({"en": {"104515": ["Mecca"], "1": ["MECCA"]}}, "104515"),  # one name, two cities: neither can be meant
            ({"en": {"104515": ["Mecca", "Mecca"]}}, "104515"),
            ({"en": {"104515": ["Mecca"]}, "fr": {"104515": ["mecca"]}}, "English"),  # there in every language already
            ({"en": {"104515": []}}, "no name"),
            ({"en": {"Makkah": ["Mecca"]}}, "geonameId"),
            ({"de": {"2867714": ["Muenchen"]}}, "language"),  # the app is not in German: these stand under en
            ({"ur": {"1172451": ["\u0644\u0627\u06be\u0648\u0631"]}}, "Urdu"),
        ]:
            self.assertIn(said, self.check(wrong) or "", wrong)

    def test_no_city_has_two_lines_in_a_language(self):
        # Two lines with one id are one key of the table: Python keeps the second and says nothing of the first.
        with open(os.path.join(TOOLS, "build-city-db.py"), encoding="utf-8") as fh:
            tables = [n.value for n in ast.parse(fh.read()).body if isinstance(n, ast.Assign) and n.targets[0].id == "OTHER_NAMES"]
        self.assertEqual(len(tables), 1)
        for lang, cities in zip(tables[0].keys, tables[0].values):
            twice = [i for i, n in collections.Counter(k.value for k in cities.keys).items() if n > 1]
            self.assertEqual(twice, [], lang.value)

    def test_every_other_name_is_a_name_of_a_city_the_app_lists(self):
        for lang, cities in bcd.OTHER_NAMES.items():
            self.assertEqual([i for i in cities if i not in self.cities], [], lang)

    def test_the_other_only_run_writes_the_file_byte_for_byte(self):
        with open(os.path.join(self.FILES, "city-other-names.csv"), encoding="utf-8", newline="") as fh:
            text = fh.read()
        with tempfile.TemporaryDirectory() as scratch:
            with open(os.path.join(self.FILES, "cities.csv"), "rb") as src, open(os.path.join(scratch, "cities.csv"), "wb") as dst:
                dst.write(src.read())
            run(scratch, "--other-only")
            with open(os.path.join(scratch, "city-other-names.csv"), encoding="utf-8", newline="") as fh:
                self.assertEqual(fh.read(), text)
            self.assertEqual(sorted(os.listdir(scratch)), ["cities.csv", "city-other-names.csv"])

    def test_a_rebuild_writes_the_other_names_of_the_cities_it_lists_and_of_no_other(self):
        lines = UrduRebuild().build(
            {"1": ("Somewhere", ["کراچی"]), "1166993": ("Rawalpindi", []), "1179400": ("Faisalabad", [])},
            file="city-other-names.csv",
        )
        self.assertEqual(lines[0], "language,id,name")
        self.assertEqual({line.split(",")[1] for line in lines[1:] if line}, {"1166993", "1179400"})
        self.assertIn("en,1179400,Lyallpur", lines)
        self.assertIn("ur,1166993,پنڈی", lines)

    def test_the_named_cases(self):
        for lang, gid, name in [
            ("en", "104515", "Mecca"), ("en", "109223", "Medina"), ("en", "1275339", "Bombay"), ("en", "2867714", "M\u00fcnchen"),
            ("en", "703448", "Kiev"), ("en", "2747373", "Den Haag"), ("en", "2761369", "Wien"),
            ("ur", "1273294", "\u062f\u0644\u06cc"),
        ]:
            self.assertIn(name, bcd.OTHER_NAMES[lang].get(gid, []), self.cities[gid])


# --- The other languages (WP73): the hand-checked names over GeoNames' and Wikidata's, and the files written again ---

FILES = os.path.join(os.path.dirname(TOOLS), "shared", "src", "commonMain", "composeResources", "files")

# The Arabic names the letter rule alone (arabic_name) puts right, as GeoNames had them: first those typed with a Persian
# keyboard's yeh and kaf, then those with a hidden left-to-right mark behind them (two of them with two).
ARABIC_HAD = {
    "92511": "قلعة سکر",  # Qal'at Sukkar
    "121110": "بیرانشهر",  # Piranshahr
    "293962": "أور یهودا",  # Or Yehuda
    "1129516": "قرقین",  # Qarqin
    "1142170": "فیض آباد",  # Fayzabad
    "1147066": "برکی برک",  # Baraki Barak
    "1147242": "بامیان",  # Bamyan
    "1148658": "اندخوی",  # Andkhoy
    "1185116": "نترکونا",  # Netrakona
    "1269843": "حیدر آباد",  # Hyderabad
    "1514588": "أندیجان",  # Andijon
    "1853992": "أونومیتشي",  # Onomichi
    "1856698": "میوشي",  # Miyoshi
    "1857334": "میهارا",  # Mihara
    "1863018": "هاتسوکایجي",  # Hatsukaichi
    "1863917": "فوکویاما",  # Fukuyama
    "2804922": "تسایتز",  # Zeitz
    "2997577": "لوریان",  # Lorient
}
ARABIC_HAD_A_MARK = """54225 58933 64021 89087 101312 106297 108918 282993 293254 293655 293896 294373 294387 294604 295130
    295571 295655 355174 2229798 2473247 2490098 2497060 2508228 7280528 8374209 8374220 8542188""".split()
LRM = chr(0x200E)


def file_text(lang):
    with open(os.path.join(FILES, f"city-names-{lang}.csv"), encoding="utf-8", newline="") as fh:
        return fh.read()


def file_names(lang):
    return dict(line.split(",", 1) for line in file_text(lang).split("\n")[1:] if line)


def city_ids():
    with open(os.path.join(FILES, "cities.csv"), encoding="utf-8") as fh:
        return {r["id"] for r in csv.DictReader(fh)}


class ArabicLetters(unittest.TestCase):
    def test_a_persian_keyboards_yeh_and_kaf_become_arabics(self):
        self.assertEqual(bcd.arabic_name("فوکویاما"), "فوكوياما")
        self.assertEqual(bcd.arabic_name("اندخوی"), "اندخوي")

    def test_a_hidden_direction_mark_is_left_out(self):
        self.assertEqual(bcd.arabic_name("معسكر" + LRM), "معسكر")
        self.assertEqual(bcd.arabic_name("طريف" + LRM + LRM), "طريف")
        self.assertEqual(bcd.arabic_name("كفر" + LRM + " " + LRM + "قاسم"), "كفر قاسم")

    def test_what_arabic_writes_stays(self):
        # A taa marbuta, an alef maksura, each hamza, and the vowel marks, which tell عمّان (Amman) from عمان (Oman).
        for right in ("حماة", "وهران", "مرسى مطروح", "أم البواقي", "إربد", "آسفي", "عمّان", "ناصر (بوش)", "رَأْس ٱلْخَيْمَة"):
            self.assertEqual(bcd.arabic_name(right), right)

    def test_geonames_own_spellings_come_out_of_the_tool_as_the_file(self):
        names = file_names("ar")
        had = {**ARABIC_HAD, **{gid: names[gid] + LRM for gid in ARABIC_HAD_A_MARK}}
        self.assertEqual([gid for gid, name in had.items() if names[gid] == name], [])
        out = bcd.finished_names("ar", {**names, **had}, city_ids())
        self.assertEqual({gid: name for gid, name in out.items() if names.get(gid) != name}, {})
        self.assertEqual(len(out), len(names))

    def test_a_hand_fix_must_be_in_arabics_letters_too(self):
        saved = bcd.NAME_FIXES
        try:
            for wrong in ("فوکویاما", "طريف" + LRM):
                bcd.NAME_FIXES = {"ar": {"1": wrong}}
                with self.assertRaises(SystemExit, msg=wrong):
                    bcd.check_name_fixes()
        finally:
            bcd.NAME_FIXES = saved


class HandFixesOfEveryLanguage(unittest.TestCase):
    """The tables and the files beside them, in the eight languages that are not Urdu (UrduFileIsWhatTheToolWrites)."""

    LANGS = ["ar", "bn", "fa", "fr", "hi", "id", "ms", "tr"]

    def test_no_id_stands_twice_in_a_table(self):
        # Python keeps the later of two entries for one id and says nothing.
        import ast
        with open(os.path.join(TOOLS, "build-city-db.py"), encoding="utf-8") as fh:
            tree = ast.parse(fh.read())
        for node in tree.body:
            if isinstance(node, ast.Assign) and node.targets[0].id in ("NAME_FIXES", "NAME_DROPS"):
                for lang, table in zip(node.value.keys, node.value.values):
                    ids = [k.value for k in table.keys]
                    self.assertEqual(sorted(i for i in set(ids) if ids.count(i) > 1), [], (node.targets[0].id, lang.value))

    def test_every_fix_and_drop_is_for_a_city_the_app_lists(self):
        ids = city_ids()
        for table in (bcd.NAME_FIXES, bcd.NAME_DROPS):
            for lang in self.LANGS:
                self.assertEqual([i for i in table.get(lang, {}) if i not in ids], [], lang)

    def test_the_file_holds_every_fix_and_no_drop(self):
        for lang in self.LANGS:
            names = file_names(lang)
            self.assertEqual({i: names.get(i) for i, n in bcd.NAME_FIXES.get(lang, {}).items() if names.get(i) != n}, {}, lang)
            self.assertEqual([i for i in bcd.NAME_DROPS.get(lang, {}) if i in names], [], lang)

    def test_a_fix_never_repeats_the_english_name_where_the_file_leaves_it_out(self):
        # A Persian, Hindi or Malay name that is the English one is no name: the city has no row and shows its English one.
        with open(os.path.join(FILES, "cities.csv"), encoding="utf-8") as fh:
            english = {r["id"]: r["name"] for r in csv.DictReader(fh)}
        for lang in ("fa", "hi"):
            same = [i for i, n in bcd.NAME_FIXES[lang].items() if bcd.wikidata_label(lang, n, english[i])[0] is None]
            self.assertEqual(same, [], lang)
        self.assertEqual([i for i, n in bcd.NAME_FIXES["ms"].items() if n == english[i]], [])

    def test_a_dropped_name_does_not_come_back_from_geonames(self):
        out, saved = io.StringIO(), (bcd.NAME_DROPS, bcd.NAME_FIXES)
        bcd.NAME_DROPS, bcd.NAME_FIXES = {"bn": {"2": "Shibganj: in Latin letters", "9": "Nowhere: gone"}}, {}
        try:
            with contextlib.redirect_stderr(out):
                names = bcd.finished_names("bn", {"1": "ঢাকা", "2": "Shibganj"}, {"1", "2"})
        finally:
            bcd.NAME_DROPS, bcd.NAME_FIXES = saved
        self.assertEqual(names, {"1": "ঢাকা"})
        self.assertEqual(out.getvalue(), "name drop bn 9 not applied: the city is not in the bundle\n")


class FilesAreWhatTheToolWrites(unittest.TestCase):
    """GeoNames' files are not in the repository, so a change to NAME_FIXES, NAME_DROPS or a letter rule reaches the files of
    its languages by --geonames-only, which writes them again from themselves, and Persian's, Hindi's and Malay's by
    --wikidata-only. Each writes what the repository holds, byte for byte: a hand edit of a file, or a fix no file has
    yet, fails here."""

    def rewritten(self, *args, changed=None):
        """What the run on [args] leaves in a scratch copy of the files, by name; [changed] is put into the copy first."""
        with tempfile.TemporaryDirectory() as scratch:
            for name in ["cities.csv"] + [f"city-names-{lang}.csv" for lang in bcd.LANGS + bcd.WIKIDATA_LANGS]:
                with open(os.path.join(FILES, name), "rb") as src, open(os.path.join(scratch, name), "wb") as dst:
                    dst.write(src.read())
            for name, text in (changed or {}).items():
                with open(os.path.join(scratch, name), "w", encoding="utf-8", newline="") as fh:
                    fh.write(text)
            stopped = None
            try:
                run(scratch, *args)
            except SystemExit as stop:
                stopped = stop
            left = {}
            for name in sorted(os.listdir(scratch)):
                with open(os.path.join(scratch, name), encoding="utf-8", newline="") as fh:
                    left[name] = fh.read()
            return left, stopped

    def bundled(self):
        left = {}
        for name in sorted(["cities.csv"] + [f"city-names-{lang}.csv" for lang in bcd.LANGS + bcd.WIKIDATA_LANGS]):
            with open(os.path.join(FILES, name), encoding="utf-8", newline="") as fh:
                left[name] = fh.read()
        return left

    def assert_same(self, left, right):
        self.assertEqual(sorted(left), sorted(right))
        self.assertEqual([name for name in left if left[name] != right[name]], [])

    def test_the_geonames_only_run_writes_the_files_byte_for_byte(self):
        left, stopped = self.rewritten("--geonames-only")
        self.assertIsNone(stopped)
        self.assert_same(left, self.bundled())

    def test_the_cities_only_run_writes_the_files_byte_for_byte(self):
        left, stopped = self.rewritten("--cities-only")
        self.assertIsNone(stopped)
        self.assert_same(left, self.bundled())

    def test_a_towns_own_row_stands_for_a_dropped_one_and_is_in_the_list_once(self):
        ids = [line.split(",")[0] for line in self.bundled()["cities.csv"].split("\n")[1:] if line]
        # Ituzaingó of Corrientes is a town too, and stays beside the one of Buenos Aires that has its people.
        self.assertEqual(set(bcd.OWN_ROWS) - set(bcd.DROPPED), {"3433360"})
        self.assertIn("3433360", ids)
        self.assertEqual([ids.count(own[0]) for own in bcd.OWN_ROWS.values()], [1] * len(bcd.OWN_ROWS))

    def test_the_cities_only_run_leaves_a_dropped_row_out_and_puts_a_town_in_its_villages_place(self):
        text = self.bundled()["cities.csv"]
        town = "\n11775180,Kot Ghulam Muhammad,Sindh,Pakistan,PK,25.28694,69.24586,Asia/Karachi\n"
        self.assertIn(town, text)
        had = text.replace(town, "\n1173272,Kot Ghulam Muhammad,Punjab,Pakistan,PK,32.33311,74.54694,Asia/Karachi"
                                 "\n1332083,Bahawalnagar,Punjab,Pakistan,PK,30.55083,73.39083,Asia/Karachi\n")
        left, stopped = self.rewritten("--cities-only", changed={"cities.csv": had})
        self.assertIsNone(stopped)
        self.assert_same(left, self.bundled())

    def test_a_moved_row_keeps_its_id_and_name_and_stands_at_its_town(self):
        rows = {line.split(",")[0]: line.split(",") for line in self.bundled()["cities.csv"].split("\n")[1:] if line}
        self.assertEqual({i: tuple(rows[i][5:7]) for i in bcd.MOVED_ROWS}, bcd.MOVED_ROWS)
        self.assertEqual(set(bcd.MOVED_ROWS) & (set(bcd.DROPPED) | set(bcd.OWN_ROWS)), set())
        was = ("353219", "6th of October City", "Giza", "Egypt", "EG", "29.81667", "31.05", "Africa/Cairo")
        self.assertEqual(bcd.listed_rows([was]), [(*was[:5], "29.94644", "30.91687", "Africa/Cairo")])
        self.assertEqual(bcd.listed_rows(bcd.listed_rows([was])), bcd.listed_rows([was]))

    def test_a_town_in_another_time_zone_than_the_dropped_row_has_its_own(self):
        was = ("2315961", "Dungu", "Kwango", "Democratic Republic of the Congo", "CD", "-7.00000", "17.00000", "Africa/Kinshasa")
        self.assertEqual([row[-1] for row in bcd.listed_rows([was])], ["Africa/Lubumbashi"])

    def test_the_wikidata_only_run_writes_the_files_byte_for_byte(self):
        cwd = os.getcwd()
        os.chdir(os.path.dirname(TOOLS))  # the snapshots' paths are from the repository's root
        try:
            left, stopped = self.rewritten("--wikidata-only")
        finally:
            os.chdir(cwd)
        self.assertIsNone(stopped)
        self.assert_same(left, self.bundled())

    def test_the_geonames_only_run_puts_a_wrong_name_right_and_touches_no_other(self):
        text = file_text("ar")
        wrong = text.replace("\n6167865,تورنتو\n", "\n6167865,تورونتو\n")  # Toronto, as GeoNames has it
        self.assertNotEqual(wrong, text)
        left, stopped = self.rewritten("--geonames-only", changed={"city-names-ar.csv": wrong})
        self.assertIsNone(stopped)
        self.assert_same(left, self.bundled())

    def test_an_urdu_name_nobody_decided_stops_the_run_before_any_file_is_written(self):
        had = {"city-names-ur.csv": "id,name\n1174872,القاهرة\n", "city-names-ar.csv": "id,name\n6167865,تورونتو\n"}
        left, stopped = self.rewritten("--geonames-only", changed=had)
        self.assertIn("1174872 (", str(stopped))
        self.assert_same(left, {**self.bundled(), **had})

    def test_an_option_the_tool_does_not_know_writes_nothing(self):
        for args in (["--geonames"], ["--geonames-only", "ar"], ["--geonames-only", "--urdu-only"], ["--cities-only", "x"]):
            left, stopped = self.rewritten(*args)
            self.assertIn("--geonames-only", str(stopped), args)
            self.assert_same(left, self.bundled())


class ImportDoesNothing(unittest.TestCase):
    def test_importing_writes_no_file(self):
        self.assertTrue(callable(bcd.main))
        self.assertEqual(bcd.__name__, "build_city_db")


if __name__ == "__main__":
    unittest.main()
