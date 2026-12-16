"""date-fit.py's reading of Arch's right-to-left Gregorian line (Ruling 51a's month rule A), tested on
the face as committed and on faces made wrong on purpose:

    python3 -I tools/watchface/date-fit-test.py

- step_for() gives each of the phone's forms the size face-centre.py's ARCH_GREGORIAN_STEPS gives it:
  19 characters or more, 11.25 units; else August as the phone writes it (أغسطس), 13; else 14;
- shows() reads a face expression as the runtime does, and refuses what it cannot read;
- written_steps() and expected_steps() read the face's Groups and the table, and face_steps_check()
  holds them to each other, form by form: a face that drops the month's test, spells August
  otherwise or draws a step at another size fails;
- the fit tools draw a Bengali or Devanagari run in the watch's own font for it (hijri-fit.py
  SYSTEM_SCRIPTS), at the weight of the run it falls back from and unspaced, and a language whose
  face words go in English (FaceScript.IN_ENGLISH) is measured as English's; and, where the pinned
  fonts are in the cache, Devanagari's prayer names and months shape into as many glyphs as their
  characters or fewer, as Ruling 37 asks of a run on the Moon's curves, where Bengali's o-kar does
  not.

No font is drawn here, so no fonts= is needed; the glyph counts read the pinned cache
(TAQWA_SYSTEM_FONTS, tools/watchface/get-system-fonts.sh) and hb-shape, and are skipped without them.
"""
import importlib.util
import json
import os
import shutil
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("date_fit", os.path.join(HERE, "date-fit.py"))
D = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(D)
H = D.H
_spec = importlib.util.spec_from_file_location("moon_fit", os.path.join(HERE, "moon-fit.py"))
MF = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(MF)
_spec = importlib.util.spec_from_file_location("window_fit", os.path.join(HERE, "window-fit.py"))
WF = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(WF)
CACHE = os.environ.get("TAQWA_SYSTEM_FONTS", os.path.expanduser("~/.cache/taqwa-watchface-tools/fonts"))
K = D.K
AUGUST = "أغسطس"
TEXT = "[COMPLICATION.TEXT]"
N = "textLength(%s)" % TEXT
LAST5 = "subText(%s, clamp(%s - 5, 0, 99), %s)" % (TEXT, N, N)

with open(D.FORMS, encoding="utf-8") as _fh:
    LOCALES = json.load(_fh)["locales"]
RTL_DATES = sorted({t for loc in LOCALES.values() if loc["rtl"] for ds in loc["digitSets"] for t in D.gregorian_lines(loc, ds)})


def steps():
    return D.arch_steps(HERE)   # the Bengali font's folder is never read: no form is drawn


def units(text):
    return D.step_for(steps(), text).line.size / K


class TheRule(unittest.TestCase):
    """Month rule A, as step_for() reads it from face-centre.py."""

    def test_the_sample_keeps_the_base_faces_14_units(self):
        self.assertEqual(units("الأحد ١٨ أكتوبر"), 14)
        self.assertEqual(units("الأحد 18 أكتوبر"), 14)

    def test_august_as_the_phone_writes_it_is_13_units_at_every_length(self):
        for text in ("السبت ١ أغسطس", "الخميس ١٠ أغسطس", "الخميس 10 أغسطس", "الثلاثاء ٣١ أغسطس"):
            with self.subTest(text=text):
                self.assertEqual(units(text), 13)

    def test_nineteen_characters_or_more_are_11_25_units(self):
        for text in ("الأحد ١ كانون الأول", "الخميس 10 تشرين الأول", "الثلاثاء ١٠ تشرين الأول"):
            with self.subTest(text=text, length=len(text)):
                self.assertGreaterEqual(len(text), 19)
                self.assertEqual(units(text), 11.25)

    def test_eighteen_characters_not_in_august_are_14_units(self):
        text = "الأربعاء ٣٠ ديسمبر"
        self.assertEqual(len(text), 18)
        self.assertEqual(units(text), 14)

    def test_every_other_august_the_phones_write_is_14_units(self):
        # ar-MA's غشت, ar-TN and ar-DZ's أوت, the Levantine آب, Urdu's اگست: the rule is the one spelling
        others = {loc["months"][7] for loc in LOCALES.values() if loc["rtl"]} - {AUGUST}
        self.assertTrue(others)
        for month in sorted(others):
            with self.subTest(month=month):
                self.assertEqual(units("الخميس ١٠ " + month), 14)

    def test_the_phones_that_write_august_so_are_the_four(self):
        writers = sorted(tag for tag, loc in LOCALES.items() if loc["months"][7] == AUGUST)
        self.assertEqual(writers, ["ar-AE", "ar-EG", "ar-LY", "ar-SA"])

    def test_the_last_step_takes_every_form(self):
        last = steps()[-1]
        self.assertIsNone(last.least)
        self.assertIsNone(last.month)


class FaceExpressions(unittest.TestCase):
    """shows(): the face's expressions for slot 2's text, read as the runtime reads them."""

    def test_the_length_and_the_last_five_characters(self):
        august = "(%s <= 18 && %s == \"%s\") ? 255 : 0" % (N, LAST5, AUGUST)
        self.assertEqual(D.shows(august, "الخميس ١٠ أغسطس"), 255)
        self.assertEqual(D.shows(august, "الأحد ١٨ أكتوبر"), 0)
        self.assertEqual(D.shows(august, "أغسطس"), 255)
        self.assertEqual(D.shows("(%s != \"%s\") ? 255 : 0" % (LAST5, AUGUST), "الأحد ١٨ أكتوبر"), 255)

    def test_an_empty_text_is_read(self):
        self.assertEqual(D.shows("(%s <= 18 && %s != \"%s\") ? 255 : 0" % (N, LAST5, AUGUST), ""), 255)

    def test_numbers_and_logic(self):
        self.assertEqual(D.shows("(%s > 18) ? 255 : 0" % N, "x" * 19), 255)
        self.assertEqual(D.shows("(%s > 18) ? 255 : 0" % N, "x" * 18), 0)
        self.assertEqual(D.shows("!(1 == 2) && (3 - 1 >= 2 || 0 < -1) ? 7 : 8", ""), 7)
        self.assertEqual(D.shows("clamp(%s - 5, 0, 99)" % N, "abc"), 0)

    def test_a_function_or_source_it_does_not_know_fails(self):
        for expression in ("icuText(\"EEE\")", "[COMPLICATION.TITLE]", "%s * 2" % N, "subText(%s, 0" % TEXT):
            with self.subTest(expression=expression):
                with self.assertRaises(ValueError):
                    D.shows(expression, "الخميس")

    def test_a_subtext_outside_the_text_fails(self):
        with self.assertRaises(ValueError):
            D.shows("subText(%s, %s - 5, %s)" % (TEXT, N, N), "abc")

    def test_a_string_is_never_compared_with_a_number(self):
        with self.assertRaises(ValueError):
            D.shows("%s == 5" % LAST5, "الخميس ١٠ أغسطس")


class TheFace(unittest.TestCase):
    """written_steps(), expected_steps() and face_steps_check() on the committed face and on faces
    made wrong on purpose."""
    CASES = ["الأحد ١٨ أكتوبر", "السبت ١ أغسطس", "الخميس ١٠ أغسطس", "الثلاثاء ١٠ تشرين الأول", ""]

    def check(self, xml, texts=CASES):
        with tempfile.NamedTemporaryFile("w", encoding="utf-8", suffix=".xml", delete=False) as fh:
            fh.write(xml)
        try:
            return D.face_steps_check(D.written_steps(fh.name), steps(), texts)
        finally:
            os.unlink(fh.name)

    def face(self):
        with open(D.FC.FACE_XML, encoding="utf-8") as fh:
            return fh.read()

    def in_group(self, xml, text, old, new):
        """xml with old made new once inside the Group that draws text's step."""
        i = xml.index('<Group name="greg_arch_rtl_%s"' % D.step_for(steps(), text).name)
        j = xml.index("</Group>", i)
        self.assertEqual(xml[i:j].count(old), 1, old)
        return xml[:i] + xml[i:j].replace(old, new) + xml[j:]

    def test_the_face_draws_the_tables_groups(self):
        self.assertEqual([row[:4] for row in D.written_steps()], D.expected_steps(steps()))

    def test_every_form_shows_the_one_group_its_step_names(self):
        self.assertEqual(D.face_steps_check(D.written_steps(), steps(), RTL_DATES + [""]), [])

    def test_the_sample_is_drawn_in_the_base_faces_own_box(self):
        rest = next(row for row in D.written_steps() if row[0] == D.step_for(steps(), "الأحد ١٨ أكتوبر").name)
        self.assertEqual(rest[1:4], (31.5, 118, 72))

    def test_a_face_without_the_months_test_fails(self):
        xml = self.in_group(self.face(), "الخميس ١٠ أغسطس", ' &amp;&amp; %s == "%s"' % (LAST5, AUGUST), "")
        failures = self.check(xml)
        self.assertTrue(any("الأحد ١٨ أكتوبر" in f for f in failures), failures)

    def test_a_face_that_spells_august_otherwise_fails(self):
        xml = self.face()
        self.assertEqual(xml.count('"%s"' % AUGUST), 2)
        failures = self.check(xml.replace('"%s"' % AUGUST, '"اغسطس"'))
        self.assertTrue(any("الخميس ١٠ أغسطس" in f for f in failures), failures)

    def test_a_face_drawing_a_step_at_another_size_fails(self):
        xml = self.in_group(self.face(), "الخميس ١٠ أغسطس", 'size="%g"' % (13 * K), 'size="%g"' % (14 * K))
        failures = self.check(xml)
        self.assertTrue(any("ARCH_GREGORIAN_STEPS" in f for f in failures), failures)

    def test_a_form_outside_the_basic_multilingual_plane_fails(self):
        # the face's textLength() and subText() may count it as two, and len() as one
        failures = D.face_steps_check(D.written_steps(), steps(), ["الخميس \U0001D7D9 أغسطس"])
        self.assertTrue(any("Basic Multilingual Plane" in f for f in failures), failures)


class TheWatchsOwnFonts(unittest.TestCase):
    """How the fit tools draw a run Manrope lacks: in the watch's Noto Sans Bengali UI or Noto Sans
    Devanagari UI, at its run's weight, unspaced. The words are the phone's own (HijriMonthNames.kt
    and the prayer strings), read as the tools read them."""

    HINDI_DATE = "6 " + H.months()["HINDI"][4]
    BENGALI_DATE = "6 " + H.months()["BENGALI"][4]

    def test_each_script_is_known_by_its_letters_and_a_western_day_beside_them_changes_nothing(self):
        self.assertEqual(H.system_script(self.HINDI_DATE), "deva")
        self.assertEqual(H.system_script(self.BENGALI_DATE), "beng")
        for text in ("6 Jumada al-Ula", "12:59", H.months()["ARABIC"][4], H.months()["PERSIAN"][4]):
            with self.subTest(text=text):
                self.assertIsNone(H.system_script(text))
        self.assertEqual(os.path.basename(H.system_font("/fonts", "deva")), "NotoSansDevanagariUI-VF.ttf")

    def test_the_centres_lines_draw_hindi_in_the_devanagari_font_at_their_runs_weight_unspaced(self):
        date, count = D.Line("greg", False, "/fonts"), D.Line("count", False, "/fonts")
        self.assertEqual(date.face(self.HINDI_DATE), ("/fonts/NotoSansDevanagariUI-VF.ttf", 800, 0.0))
        self.assertEqual(count.face(self.HINDI_DATE), ("/fonts/NotoSansDevanagariUI-VF.ttf", 600, 0.0))
        self.assertEqual(date.face(self.BENGALI_DATE), ("/fonts/NotoSansBengaliUI-VF.ttf", 800, 0.0))
        self.assertEqual(date.face("SUN 18 OCT")[2], 1.3 / 13)

    def test_the_moons_curves_and_window_draw_hindi_as_they_draw_bengali(self):
        fonts = MF.font_files("/fonts")
        self.assertEqual(MF.hijri_face(self.HINDI_DATE, False, fonts)[0], ("/fonts/NotoSansDevanagariUI-VF.ttf", 600))
        self.assertEqual(MF.count_face(self.HINDI_DATE, False, fonts)[0], ("/fonts/NotoSansDevanagariUI-VF.ttf", 600))
        self.assertEqual(MF.system_face(MF.names("HINDI")[0], "extrabold"), "devanagari_extrabold")
        self.assertEqual(WF.weekday_font(self.HINDI_DATE, False, "/fonts"), ("/fonts/NotoSansDevanagariUI-VF.ttf", 800))
        self.assertEqual(WF.weekday_font(self.BENGALI_DATE, False, "/fonts"), ("/fonts/NotoSansBengaliUI-VF.ttf", 800))

    def test_with_no_form_drawn_on_the_emulator_hindi_takes_each_curves_widest_reading(self):
        self.assertEqual(MF.script(self.HINDI_DATE, False), "deva")
        for curve in ("hijri", "hijri_d", "count", "prayer"):
            with self.subTest(curve=curve):
                self.assertEqual(MF.radius(curve, "deva"), min(r for (c, _), r in MF.R_LAYOUT.items() if c == curve))

    def test_the_months_are_measured_as_the_face_is_sent_them_hindis_ja_ja_in_its_half_form(self):
        # shared's WatchWords.faceHijri: a zero-width joiner after the virama of ja-virama-ja
        ja, virama, zwj = chr(0x091C), chr(0x094D), chr(0x200D)
        self.assertEqual(H.face_half_forms(), {"HINDI": [ja + virama + ja]})
        months = H.months()
        self.assertIn(ja + virama + zwj + ja, months["HINDI"][11])
        self.assertNotIn(ja + virama + ja, months["HINDI"][11])
        for lang, names in months.items():
            for i, name in enumerate(names):
                if (lang, i) != ("HINDI", 11):
                    with self.subTest(lang=lang, month=i + 1):
                        self.assertNotIn(zwj, name)

    def test_a_language_whose_face_words_go_in_english_is_not_measured_in_its_own(self):
        english = H.face_english()
        self.assertEqual(sorted(set(MF.LANGS) - set(MF.sent_langs())), sorted(english))
        for lang in MF.LANGS:
            with self.subTest(lang=lang):
                self.assertIn(lang, H.LANG_DIGITS)

    @unittest.skipUnless(shutil.which("hb-shape") and os.path.exists(os.path.join(CACHE, "NotoSansDevanagariUI-VF.ttf"))
                         and os.path.exists(os.path.join(CACHE, "NotoSansBengaliUI-VF.ttf")),
                         "needs hb-shape and the pinned fonts (tools/watchface/get-system-fonts.sh)")
    def test_devanagari_runs_hold_no_glyph_past_their_characters_where_bengalis_o_kar_does(self):
        fonts = MF.font_files(CACHE)
        words = MF.names("HINDI") + H.months()["HINDI"] + [self.HINDI_DATE]
        for weight in ("semibold", "extrabold"):
            counts = MF.shaped_glyphs(fonts["devanagari_" + weight], words)
            for word, n in zip(words, counts):
                with self.subTest(word=word, weight=weight):
                    self.assertLessEqual(n, len(word))
        fajr = MF.names("HINDI")[0]   # a nukta letter and a conjunct: five characters, two glyphs
        self.assertEqual(MF.shaped_glyphs(fonts["devanagari_extrabold"], [fajr]), [2])
        dhuhr = MF.names("BENGALI")[1]
        self.assertGreater(MF.shaped_glyphs(fonts["bengali_extrabold"], [dhuhr])[0], len(dhuhr))


if __name__ == "__main__":
    unittest.main()
