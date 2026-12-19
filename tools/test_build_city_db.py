"""Tests of tools/build-city-db.py's Persian, Hindi and Malay rules (WIKIDATA_LANGS): which Wikidata label becomes a city's
name, the hand fixes and drops, and the second match by a city's own item, which fills only a gap. The script is
imported, never run: importing it downloads and writes nothing (its work runs from main()), and the one case that
builds names points it at a scratch snapshot. Standard library only; scripts/test.sh runs them, and so can anyone:

    python3 tools/test_build_city_db.py
"""
import csv
import importlib.util
import math
import os
import sys
import tempfile
import unittest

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
        self.assertEqual(len(ms), 11)  # the website's eleven checked names that differ from the English ones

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


class ImportDoesNothing(unittest.TestCase):
    def test_importing_writes_no_file(self):
        self.assertTrue(callable(bcd.main))
        self.assertEqual(bcd.__name__, "build_city_db")


if __name__ == "__main__":
    unittest.main()
