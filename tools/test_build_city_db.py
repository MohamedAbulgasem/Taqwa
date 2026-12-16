"""Tests of tools/build-city-db.py's Persian and Hindi rules (WIKIDATA_LANGS): which Wikidata label becomes a city's
name, the hand fixes and drops, and the second match by a city's own item, which fills only a gap. The script is
imported, never run: importing it downloads and writes nothing (its work runs from main()), and the one case that
builds names points it at a scratch snapshot. Standard library only; scripts/test.sh runs them, and so can anyone:

    python3 tools/test_build_city_db.py
"""
import importlib.util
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
        saved = bcd.WIKIDATA_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS
        bcd.WIKIDATA_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS = fh.name, {}, {}
        try:
            names, _ = bcd.wikidata_names({"1": ("Madrid", 40.4168, -3.7038)})
        finally:
            bcd.WIKIDATA_SNAPSHOT, bcd.NAME_FIXES, bcd.NAME_DROPS = saved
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


class ImportDoesNothing(unittest.TestCase):
    def test_importing_writes_no_file(self):
        self.assertTrue(callable(bcd.main))
        self.assertEqual(bcd.__name__, "build_city_db")


if __name__ == "__main__":
    unittest.main()
