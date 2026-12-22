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
  not;
- from a prayer's adhan to its iqama, for a phone whose Iqama reminder is on, the face shows the
  window (docs/superpowers/specs/2026-12-22-iqama-countdown-design.md): drawn() reads watchface.xml
  as the runtime does at a moment (moment(), the mock day's), in every style, direction and digit
  set, awake and always-on, with the wearer's slots empty and filled, and the tests hold what shows;
- every run whose letters are spaced apart stands in a clear glow, which keeps the runtime from
  cutting into them (face-centre.py clip_room()), and no glow of the face shows anything;
- date-fit.py and moon-fit.py find that window's lines to fit in the phone's words for English and
  Arabic, and fail on words made wrong on purpose: a phrase too long for its box, for the rings or
  for the Moon's date window, a letter the face lacks, minutes too long to be drawn a size up; and
  on a language with no words for it.

The window's words are drawn in the face's own fonts, so no fonts= is needed, but hb-shape is; the
glyph counts of the watch's own fonts read the pinned cache (TAQWA_SYSTEM_FONTS,
tools/watchface/get-system-fonts.sh), and are skipped without it.
"""
import collections
import contextlib
import importlib.util
import itertools
import json
import math
import os
import re
import shutil
import tempfile
import unittest
import unittest.mock
import xml.etree.ElementTree as ET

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


# ---- The face at a moment, as the runtime draws it

_FACE_TOKEN = re.compile(r'\s*("[^"]*"|\[[A-Za-z0-9_.]+\]|\d+(?:\.\d+)?|[A-Za-z]+|<=|>=|==|!=|&&|\|\||[-+*/%<>!?:(),])')
_FACE_LEVELS = (("||",), ("&&",), ("==", "!="), ("<", "<=", ">", ">="), ("+", "-"), ("*", "/", "%"))


def _same_kind(a, b):
    if isinstance(a, str) != isinstance(b, str):
        raise ValueError("compares %r with %r" % (a, b))
    return a == b


_FACE_OPS = {"||": lambda a, b: bool(a() or b()), "&&": lambda a, b: bool(a() and b()),
             "==": lambda a, b: _same_kind(a(), b()), "!=": lambda a, b: not _same_kind(a(), b()),
             "<": lambda a, b: a() < b(), "<=": lambda a, b: a() <= b(), ">": lambda a, b: a() > b(), ">=": lambda a, b: a() >= b(),
             "+": lambda a, b: a() + b(), "-": lambda a, b: a() - b(), "*": lambda a, b: a() * b(), "/": lambda a, b: a() / b(),
             "%": lambda a, b: math.fmod(a(), b())}
_FACE_CALLS = {"textLength": lambda s: float(len(s)), "subText": lambda s, a, b: s[int(a):int(b)], "floor": lambda n: float(math.floor(n)),
               "abs": abs, "clamp": lambda v, low, high: min(max(v, low), high)}


def value(expression, sources):
    """What one of the face's expressions gives with sources for its data ({"[MINUTE]": 13.0, ...}): a
    number, a truth or a text. The whole of the language the face uses; a source it is not given, and
    a text compared with a number, raise."""
    toks, i = [], 0
    while expression[i:].strip():
        m = _FACE_TOKEN.match(expression, i)
        if not m:
            raise ValueError("cannot read %r" % expression[i:i + 40])
        toks.append(m.group(1))
        i = m.end()
    toks.append(None)
    at = [0]

    def take(want=None):
        tok = toks[at[0]]
        if want is not None and tok != want:
            raise ValueError("%r: wanted %s, found %s" % (expression, want, tok))
        at[0] += 1
        return tok

    def primary():
        tok = take()
        if tok in ("-", "!"):
            inner = primary()
            return (lambda: -inner()) if tok == "-" else (lambda: not inner())
        if tok == "(":
            inner = ternary()
            take(")")
            return inner
        if tok in _FACE_CALLS:
            take("(")
            args = [ternary()]
            while toks[at[0]] == ",":
                take()
                args.append(ternary())
            take(")")
            return lambda: _FACE_CALLS[tok](*(a() for a in args))
        if tok[0] == '"':
            return lambda: tok[1:-1]
        if tok[0] == "[":
            return lambda: sources[tok]
        return lambda n=float(tok): n

    def level(n=0):
        if n == len(_FACE_LEVELS):
            return primary()
        left = level(n + 1)
        while toks[at[0]] in _FACE_LEVELS[n]:
            left = (lambda op, a, b: lambda: _FACE_OPS[op](a, b))(take(), left, level(n + 1))
        return left

    def ternary():
        test = level()
        if toks[at[0]] != "?":
            return test
        take()
        yes = ternary()
        take(":")
        no = ternary()
        return lambda: yes() if test() else no()

    out = ternary()
    if toks[at[0]] is not None:
        raise ValueError("%r goes on after %s" % (expression, toks[at[0]]))
    return out()


class Drawn(collections.namedtuple("Drawn", "part alpha angle groups sources ambient")):
    """One part of the face that shows at a moment: its element, how lit it is (its alpha times its
    Groups', 0 to 1), how far its Groups turn it together and which they are, each by its name with
    its own turn (degrees), what its expressions read, and whether the watch is always-on."""

    def get(self, target, element=None):
        """target of the part (or of an element inside it) at this moment: its Transform's value where it has one."""
        element = self.part if element is None else element
        moved = [t for t in element.findall("Transform") if t.get("target") == target]
        return float(value(moved[0].get("value"), self.sources)) if moved else float(element.get(target))

    def reads(self):
        """The data the part's words are."""
        return [p.get("expression") for p in self.part.iter("Parameter")]

    def words(self):
        return [value(p, self.sources) for p in self.reads()]

    def scale(self):
        """How much larger or smaller the part is drawn than it is written, the same both ways: as its
        Transforms say, or always-on its AMBIENT Variants."""
        def way(target):
            moved, aod = ([e.get("value") for e in self.part.findall(tag) if e.get("target") == target] for tag in ("Transform", "Variant"))
            if moved and aod:
                raise ValueError("a Transform and a Variant both set %s" % target)
            return float(aod[0]) if self.ambient and aod else self.get(target) if moved else 1.0

        across, down = way("scaleX"), way("scaleY")
        if across != down:
            raise ValueError("a part scaled %g across and %g down" % (across, down))
        return across

    def font(self):
        """The part's one Font (family, size as drawn, colour, letterSpacing), for a part of one voice."""
        (font,) = self.part.iter("Font")
        return font.get("family"), round(float(font.get("size")) * self.scale(), 2), font.get("color"), font.get("letterSpacing")

    def written(self):
        """Where the metrics put the baseline of a straight PartText of one Font, px down its box."""
        (font,) = self.part.iter("Font")
        below, _ = D.FC.baseline_below_middle([(font.get("family"), float(font.get("size")))])
        return float(self.part.get("height")) / 2 + below

    def baseline(self):
        """Where the runtime draws it, px down the face: on the nearest whole px of the box, scaled about
        the part's pivot."""
        pivot = float(self.part.get("height")) * float(self.part.get("pivotY", 0.5))
        return self.get("y") + pivot + self.scale() * (math.floor(self.written() + 0.5) - pivot)


def drawn(sources, ambient=False, path=D.FC.FACE_XML):
    """Every part the face at path shows with sources, awake or always-on, in the order it draws them: a
    Condition takes its first Compare that holds or its Default, a slot its data's Complication, a
    Group's and a part's alpha its Transform's value, or always-on its AMBIENT Variant's (never both
    on one element: Ruling 25)."""
    out = []

    def alpha_of(el, names):
        moved = [t.get("value") for t in el.findall("Transform") if t.get("target") == "alpha"]
        aod = [v.get("value") for v in el.findall("Variant") if v.get("target") == "alpha"]
        if moved and aod:
            raise ValueError("%s: a Transform and a Variant both set the alpha of one element" % (el.get("name") or el.tag))
        if ambient and aod:
            return float(aod[0]) / 255
        return float(value(moved[0], names)) / 255 if moved else float(el.get("alpha", 255)) / 255

    def walk(el, alpha, angle, groups, names):
        for child in el:
            if child.tag == "Condition":
                said = {e.get("name"): e.text for e in child.find("Expressions")}
                taken = [c for c in child.findall("Compare") if value(said[c.get("expression")], names)] or child.findall("Default")
                if taken:
                    walk(taken[0], alpha, angle, groups, names)
            elif child.tag == "ComplicationSlot":
                slot = "[COMPLICATION.%s." % child.get("slotId")
                own = dict(names, **{k.replace(slot, "[COMPLICATION."): v for k, v in names.items() if k.startswith(slot)})
                for body in child.findall("Complication"):
                    if body.get("type") == own["[COMPLICATION.TYPE]"]:
                        walk(body, alpha, angle, groups, own)
            elif child.tag == "Group" or child.tag.startswith("Part"):
                lit = alpha * alpha_of(child, names)
                if lit <= 0:
                    continue
                if child.tag == "Group":
                    turns = [float(value(t.get("value"), names)) for t in child.findall("Transform") if t.get("target") == "angle"]
                    walk(child, lit, angle + sum(turns), dict(groups, **{child.get("name"): sum(turns)}), names)
                else:
                    out.append(Drawn(child, lit, angle, groups, names, ambient))

    walk(ET.parse(path).getroot().find("Scene"), 1.0, 0.0, {}, sources)
    return out


# The mock day, minutes from its Dhuhr (12:33), and the iqama ten minutes after Asr's adhan.
FAJR, SUNRISE, ASR, MAGHRIB, ISHA, MIDNIGHT = -480, -392, 217, 391, 471, -753
WESTERN, ARABIC_INDIC = "0123456789", "٠١٢٣٤٥٦٧٨٩"
STYLES = ("arch", "ring", "sun", "moon")
CENTRE = ("arch", "ring", "sun")
# (right to left, the phone's digits)
WRITING = ((False, WESTERN), (True, WESTERN), (True, ARABIC_INDIC))


def moment(style="ring", rtl=False, digits=WESTERN, slots=False, at=16 * 3600 + 13 * 60 + 30, start=ASR, end=MAGHRIB, iqama=None,
           count=None, late=0.0, **more):
    """What the face reads at the second at of the mock day, in the period from start to end (minutes from
    Dhuhr); with iqama, the minutes from the adhan to its iqama, inside its window, as :wearApp's
    next-prayer source sends it: slot 0's three numbers WINDOW_MARK up, its value running back from the
    iqama to the adhan, titled IQAMA, and the phrase over the minutes in slot 6. late: how many
    minutes behind the ranged value is, as always-on it is one."""
    now = at / 60.0 - (12 * 60 + 33)
    said = {"title": "MAGHRIB", "text": "19:04", "label": "MAGHRIB", "count": "in 2 h 50 min"}
    low, high, here = start, end, now - late
    if iqama is not None:
        low, high = start + D.FC.WINDOW_MARK, start + iqama + D.FC.WINDOW_MARK
        here = low + high - (now - late + D.FC.WINDOW_MARK)
        said = {"title": "IQAMA", "text": "6 min", "label": "ASR IQAMA", "count": "in 6 min"}
    if count is not None:
        said["count"] = count
    pack = lambda a, b, step: float((a + 1440 + step) * 4096 + b + 1440)
    out = {
        "[CONFIGURATION.style]": style, "[SECONDS_IN_DAY]": float(at), "[MINUTE]": float(at // 60 % 60),
        "[HOUR_0_23]": float(at // 3600), "[HOUR_0_11]": float(at // 3600 % 12), "[HOUR_1_12]": float((at // 3600 + 11) % 12 + 1),
        "[IS_24_HOUR_MODE]": 1.0, "[AMPM_STATE]": float(at >= 43200), "[AMPM_STRING]": "PM",
        "[COMPLICATION.0.TYPE]": "RANGED_VALUE", "[COMPLICATION.0.TITLE]": said["title"], "[COMPLICATION.0.TEXT]": said["text"],
        "[COMPLICATION.0.RANGED_VALUE_MIN]": float(low), "[COMPLICATION.0.RANGED_VALUE_MAX]": float(high),
        "[COMPLICATION.0.RANGED_VALUE_VALUE]": float(min(max(here, low), high)),
        "[COMPLICATION.1.TYPE]": "WEIGHTED_ELEMENTS",
        "[COMPLICATION.2.TYPE]": "LONG_TEXT", "[COMPLICATION.2.TITLE]": "6 Jumada al-Ula", "[COMPLICATION.2.TEXT]": "SUN 18 OCT",
        "[COMPLICATION.3.TYPE]": "SHORT_TEXT", "[COMPLICATION.3.TITLE]": "SUN", "[COMPLICATION.3.TEXT]": "18",
        "[COMPLICATION.4.TYPE]": "SHORT_TEXT" if slots else "EMPTY", "[COMPLICATION.4.TEXT]": "72%",
        "[COMPLICATION.5.TYPE]": "SHORT_TEXT" if slots else "EMPTY", "[COMPLICATION.5.TEXT]": "4,210",
        "[COMPLICATION.6.TYPE]": "LONG_TEXT", "[COMPLICATION.6.TITLE]": said["label"], "[COMPLICATION.6.TEXT]": said["count"],
        "[COMPLICATION.7.TYPE]": "RANGED_VALUE",
        "[COMPLICATION.7.TITLE]": ("R" if rtl else "L") + "2" + ("A" if digits == ARABIC_INDIC else "L") + "AM", "[COMPLICATION.7.TEXT]": digits + "PM",
        "[COMPLICATION.7.RANGED_VALUE_MIN]": pack(MIDNIGHT, FAJR, 0), "[COMPLICATION.7.RANGED_VALUE_VALUE]": pack(SUNRISE, MAGHRIB, 1),
        "[COMPLICATION.7.RANGED_VALUE_MAX]": pack(ASR, ISHA, 2),
    }
    out.update(more)
    return out


ACCENT, INK, MIST = "[CONFIGURATION.accent.0]", "#FF" + D.FC.INK, "#FF" + D.FC.MIST
# What the face's lines read: the everyday prayer line slot 0's title and text, inside slot 0, and the
# window's phrase slot 6's title; the countdown slot 6's text in both.
LABEL, TIME = "[COMPLICATION.TITLE]", "[COMPLICATION.TEXT]"
PHRASE, COUNT = "[COMPLICATION.6.TITLE]", "[COMPLICATION.6.TEXT]"
SOON = "in under a minute"


def reading(parts, source, slot=None):
    """The texts among parts whose words read source (inside slot, for a source read without its number)."""
    return [p for p in parts if source in p.reads()
            and (slot is None or p.sources.get("[COMPLICATION.TYPE]") == p.sources["[COMPLICATION.%d.TYPE]" % slot]
                 and p.sources.get("[COMPLICATION.TITLE]") == p.sources["[COMPLICATION.%d.TITLE]" % slot])]


def everywhere(styles=STYLES):
    for style, (rtl, digits), slots, ambient in itertools.product(styles, WRITING, (False, True), (False, True)):
        yield dict(style=style, rtl=rtl, digits=digits, slots=slots), ambient


class TheReaderOfTheFace(unittest.TestCase):
    """value() and drawn(): the face's expressions and its tree, as the runtime reads them."""

    def test_the_language_the_face_uses(self):
        names = {"[MINUTE]": 13.0, "[CONFIGURATION.style]": "ring", TEXT: "in 6 min"}
        self.assertEqual(value("(([MINUTE] * 60 + 30) % 3600) / 10", names), 81.0)
        self.assertEqual(value('[CONFIGURATION.style] == "ring" ? 1 + 2 * 3 : 0', names), 7.0)
        self.assertEqual(value("(textLength(%s) < 14 && !([MINUTE] >= 14)) ? 255 : 0" % TEXT, names), 255.0)
        self.assertEqual(value("clamp(floor(9000 / 4096) - 5, 0, 9) + abs(0 - 2)", names), 2.0)

    def test_what_it_cannot_read_fails(self):
        for expression in ("[HOUR]", "%s == 5" % TEXT, "1 +", "clamp(1, 2", "1 2"):
            with self.subTest(expression=expression):
                with self.assertRaises((ValueError, KeyError, TypeError)):
                    value(expression, {TEXT: "18"})

    def test_a_condition_of_the_face_never_reads_data(self):
        for said in ET.parse(D.FC.FACE_XML).getroot().iter("Expression"):
            self.assertNotIn("COMPLICATION", said.text)

    def test_a_transform_and_a_variant_never_set_one_alpha(self):
        for el in ET.parse(D.FC.FACE_XML).getroot().iter():
            set_by = [tag for tag in ("Transform", "Variant") if any(e.get("target") == "alpha" for e in el.findall(tag))]
            self.assertLess(len(set_by), 2, el.get("name") or el.tag)


class TheWindowsMark(unittest.TestCase):
    """What a window's numbers are raised by is the watch app's own (ComplicationFields.WINDOW_MARK), and
    the face reads it from there, so that a change to it is a face out of date and not a face that
    puts the Sun somewhere else."""

    def mark(self, kotlin):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "ComplicationFields.kt")
            with open(path, "w", encoding="utf-8") as fh:
                fh.write(kotlin)
            return D.FC.window_mark(path)

    def test_it_is_the_number_the_watch_app_declares(self):
        self.assertEqual(self.mark("object ComplicationFields {\n    const val WINDOW_MARK: Int = 20_480\n"), 20480)
        self.assertEqual(D.FC.WINDOW_MARK, D.FC.window_mark())

    def test_a_source_that_declares_none_stops_the_generator(self):
        with self.assertRaises(SystemExit) as stopped:
            self.mark("    const val DIAL_BASE: Int = 4096\n")
        self.assertIn("WINDOW_MARK", str(stopped.exception))

    def test_a_window_is_known_half_way_up_to_it(self):
        self.assertEqual(D.FC.WINDOW_FROM * 2, D.FC.WINDOW_MARK)


class TheWindowsLines(unittest.TestCase):
    """From the adhan to the iqama the prayer line is one phrase in the accent, and the countdown goes
    from mist to ink, awake one size up while it has fewer than 14 characters; and in every other minute
    the face is what it was."""

    def test_outside_a_window_the_prayer_and_its_time_show_once_over_the_countdown_in_mist(self):
        for case, ambient in everywhere():
            with self.subTest(ambient=ambient, **case):
                parts = drawn(moment(**case), ambient)
                line = reading(parts, LABEL, 0)
                self.assertEqual([p.words() for p in line], [["19:04", "MAGHRIB"] if case["rtl"] else ["MAGHRIB", "19:04"]] * 2)
                self.assertEqual(len({tuple(p.groups) for p in line}), 1, "the two copies of one line")
                self.assertEqual(reading(parts, PHRASE), [])
                (count,) = reading(parts, COUNT)
                self.assertEqual(count.font()[2], MIST)

    def test_in_a_window_the_phrase_shows_once_in_the_accent_and_the_everyday_line_not_at_all(self):
        for case, ambient in everywhere():
            with self.subTest(ambient=ambient, **case):
                parts = drawn(moment(iqama=10, **case), ambient)
                self.assertEqual(reading(parts, LABEL, 0) + reading(parts, TIME, 0), [])
                (phrase,) = reading(parts, PHRASE)
                self.assertEqual(phrase.words(), ["ASR IQAMA"])
                self.assertEqual(phrase.font()[2], ACCENT)
                self.assertAlmostEqual(phrase.alpha, 179 / 255 if ambient else 1)

    def test_in_a_window_the_countdown_shows_once_in_ink_always_on_at_mists_level(self):
        for case, ambient in everywhere():
            for words in ("in 6 min", SOON):
                with self.subTest(ambient=ambient, words=words, **case):
                    (count,) = reading(drawn(moment(iqama=10, count=words, **case), ambient), COUNT)
                    self.assertEqual(count.words(), [words])
                    self.assertEqual(count.font()[2], INK)
                    self.assertAlmostEqual(count.alpha, 151 / 255 if ambient else 1)

    def test_awake_the_countdown_is_one_size_up_under_fourteen_characters_and_at_todays_size_from_there(self):
        for case, ambient in everywhere():
            if ambient:
                continue
            today = reading(drawn(moment(**case)), COUNT)[0].font()
            self.assertEqual(today[1], round(((11, 12) if case["style"] == "moon" else (12, 12.5))[case["rtl"]] * K, 2))
            larger = round(((12.5, 13.5) if case["style"] == "moon" else (13.5, 14))[case["rtl"]] * K, 2)
            for words, size in (("in 30 min", larger), ("x" * 13, larger), ("x" * 14, today[1]), (SOON, today[1])):
                with self.subTest(words=words, **case):
                    (count,) = reading(drawn(moment(iqama=10, count=words, **case)), COUNT)
                    self.assertEqual((count.font()[0], count.font()[1]), (today[0], size))

    def test_always_on_the_countdown_keeps_todays_size_so_that_a_window_lights_no_more(self):
        # A size up, a window's brightest minutes could light more of a wrist-down watch (on Arch 10
        # minutes after the adhan, on Ring and Sun with a longer gap) than the day's brightest everyday
        # ones (tools/watchface/README.md has the measures).
        for case, ambient in everywhere():
            if not ambient:
                continue
            today = reading(drawn(moment(**case), ambient), COUNT)[0].font()
            for words in ("in 6 min", "in 30 min", SOON):
                with self.subTest(words=words, **case):
                    (count,) = reading(drawn(moment(iqama=10, count=words, **case), ambient), COUNT)
                    self.assertEqual(count.font()[0], today[0])
                    self.assertAlmostEqual(count.font()[1], today[1], delta=0.02)

    def test_the_countdown_is_the_same_one_text_awake_and_always_on(self):
        # The runtime takes most parts from one mode's level to the other's over half a second. Two texts,
        # a size for each mode, lay over each other for that long at every drop and raise of the wrist
        # (seen on the Moon, emulator-5558). One text that is drawn smaller always-on cannot.
        for case, ambient in everywhere():
            if ambient:
                continue
            for words in ("in 6 min", SOON):
                with self.subTest(words=words, **case):
                    awake, always_on = ([ET.tostring(p.part) for p in reading(drawn(moment(iqama=10, count=words, **case), mode), COUNT)]
                                        for mode in (False, True))
                    self.assertEqual(awake, always_on)

    def test_on_the_centre_the_phrase_is_the_labels_font_on_the_prayer_lines_own_baseline(self):
        for case, ambient in everywhere(CENTRE):
            with self.subTest(ambient=ambient, **case):
                (phrase,) = reading(drawn(moment(iqama=10, **case), ambient), PHRASE)
                label = next(f for f in reading(drawn(moment(**case), ambient), LABEL, 0)[0].part.iter("Font") if f.get("color") == ACCENT)
                self.assertEqual(phrase.font(), (label.get("family"), round(float(label.get("size")), 2), ACCENT, label.get("letterSpacing")))
                everyday = reading(drawn(moment(**case), ambient), LABEL, 0)[0]
                below = D.FC.baseline_below_middle([(label.get("family"), float(label.get("size")))])[0]
                line = everyday.get("y") + math.floor(float(everyday.part.get("height")) / 2 + below + 0.5)
                self.assertAlmostEqual(phrase.baseline(), line, 2)

    def test_a_phrase_of_sixteen_characters_is_three_quarters_of_a_unit_smaller_on_the_same_line(self):
        for case, ambient in everywhere(CENTRE):
            for words, size in (("IQAMA DE L’ISHA", 11.5), ("IQAMA DU MAGHRIB", 10.75)):
                with self.subTest(ambient=ambient, words=words, **case):
                    (phrase,) = reading(drawn(moment(iqama=10, **dict(case, **{PHRASE: words})), ambient), PHRASE)
                    self.assertEqual(phrase.font()[1], round((13 if case["rtl"] else size) * K, 2))
                    (usual,) = reading(drawn(moment(iqama=10, **case), ambient), PHRASE)
                    self.assertAlmostEqual(phrase.baseline(), usual.baseline(), 2)

    def test_on_the_centre_the_countdown_keeps_its_baseline_in_a_box_as_tall_as_its_letters(self):
        for case, ambient in everywhere(CENTRE):
            today = reading(drawn(moment(**case), ambient), COUNT)[0]
            for words in ("in 6 min", SOON):
                with self.subTest(ambient=ambient, words=words, **case):
                    (count,) = reading(drawn(moment(iqama=10, count=words, **case), ambient), COUNT)
                    self.assertAlmostEqual(count.baseline(), today.baseline(), delta=0.1)
                    family, size, _, _ = count.font()
                    self.assertGreaterEqual(float(count.part.get("height")), D.FC.baseline_below_middle([(family, size)])[1])
                    self.assertEqual((count.part.get("x"), count.part.get("width")), (today.part.get("x"), today.part.get("width")))

    def test_the_runtime_leaves_the_larger_countdown_the_tops_of_its_letters(self):
        # It draws a baseline on the nearest whole px of the box, but makes room above it from where the
        # metrics have it. Where that moves the line up, the letters' top row can be missing: the 6 of
        # "بعد 6 د" lost it in boxes of 64, 66 ... 86 px, and in none of 65, 67 ... 87 (seen on
        # emulator-5558).
        for case, ambient in everywhere(CENTRE):
            if ambient:   # the same text, drawn smaller
                continue
            with self.subTest(**case):
                (count,) = reading(drawn(moment(iqama=10, count="in 6 min", **case)), COUNT)
                self.assertGreaterEqual(count.written() % 1, 0.5)

    def test_a_slot_with_no_data_or_a_step_behind_shows_no_window(self):
        for style in STYLES:
            with self.subTest(style=style, slot="0 is empty"):
                parts = drawn(moment(style, iqama=10, **{"[COMPLICATION.0.TYPE]": "EMPTY"}))
                self.assertEqual(reading(parts, PHRASE) + reading(parts, LABEL, 0), [])
                self.assertEqual(reading(parts, COUNT)[0].font()[2], MIST)
            with self.subTest(style=style, slot="6 is empty"):
                parts = drawn(moment(style, iqama=10, **{"[COMPLICATION.6.TYPE]": "EMPTY"}))
                self.assertEqual(reading(parts, PHRASE) + reading(parts, COUNT) + reading(parts, LABEL, 0), [])
            with self.subTest(style=style, slot="0 is still the prayer's"):
                parts = drawn(moment(style, **{PHRASE: "ASR IQAMA", COUNT: "in 6 min"}))
                self.assertEqual(reading(parts, PHRASE), [])
                self.assertEqual(reading(parts, LABEL, 0)[0].words(), ["MAGHRIB", "19:04"])
                self.assertEqual(reading(parts, COUNT)[0].font()[2], MIST)

    def test_no_period_of_the_day_reads_as_a_window(self):
        for start, end in ((-2880, -1500), (ISHA - 1440, FAJR), (FAJR, SUNRISE), (ISHA, FAJR + 1440), (1500, 2880), (4999, 5009)):
            with self.subTest(start=start):
                self.assertEqual(reading(drawn(moment(start=start, end=end)), PHRASE), [])


class TheSpacedLetters(unittest.TestCase):
    """The runtime cuts into a run whose letters are spaced apart. It leaves half of the letterSpacing out
    before the first letter and clips the run as if it had not, on whole px, so the letter loses up to the
    whole px in that half: the I of ISHA 1 of its stem's 3.8. And it makes the room for the letters' tops
    from where the metrics have the baseline, but draws that on the nearest whole px, so where that is up
    the tops lose part of a px: the dots of Turkish's ÖÖ. A glow moves the clip out by its radius, and a
    clear one draws nothing, on a black ground or a light one. (Measured on emulator-5572's frames, with
    its screen at 408, 438, 454 and 480 px, 22 December 2026.) So such a run stands in a clear glow."""
    WIDEST = 480   # px, of the watches' screens: a run's spacing grows with them

    def spaced(self):
        """Every run of the face whose letters are spaced apart: (its PartText, its Font, the spacing in px at 450)."""
        for part in ET.parse(D.FC.FACE_XML).getroot().iter("PartText"):
            for font in part.iter("Font"):
                spacing = float(font.get("size")) * float(font.get("letterSpacing", 0))
                if spacing > 0:
                    yield part, font, spacing

    def room(self, font):
        """How far out the run's glow moves the clip, px."""
        return sum(math.ceil(float(glow.get("radius"))) for glow in font.findall("OutGlow"))

    def test_no_run_loses_the_edge_of_its_first_letter(self):
        for part, font, spacing in self.spaced():
            words = [p.get("expression")[:40] for p in font.iter("Parameter")]
            with self.subTest(size=font.get("size"), spacing=font.get("letterSpacing"), words=words):
                self.assertGreaterEqual(self.room(font), math.floor(spacing * self.WIDEST / 450 / 2))

    def test_no_line_loses_the_tops_of_its_letters(self):
        for part, font, _ in self.spaced():
            if part.find("Text") is None:   # a curve, whose letters stand out from a circle
                continue
            below, _ = D.FC.baseline_below_middle([(font.get("family"), float(font.get("size")))])
            written = float(part.get("height")) / 2 + below
            with self.subTest(size=font.get("size"), height=part.get("height"), written=round(written, 3)):
                self.assertGreaterEqual(self.room(font), written - math.floor(written + 0.5))

    def glows_of(self, font):
        """The run's glows, each held to be clear, the Font's only child, and round all of its words: one
        Template, or the word itself where the run's word is fixed (run(literal=...))."""
        glows = [child for child in font if child.tag != "Template"]
        for glow in glows:
            self.assertEqual((glow.tag, glow.get("color")), ("OutGlow", D.FC.CLEAR))
            self.assertEqual([c.tag for c in font], ["OutGlow"])
            self.assertEqual([c.tag for c in glow], [] if (glow.text or "").strip() else ["Template"])
            self.assertEqual((font.text or "").strip() + (glow.tail or "").strip(), "")
        return len(glows)

    def test_a_glow_is_clear_and_holds_its_runs_words(self):
        self.assertGreater(sum(self.glows_of(f) for f in ET.parse(D.FC.FACE_XML).getroot().iter("Font")), 0)

    def test_a_fixed_words_glow_holds_the_word(self):
        """The face spaces no fixed word today; one written with run() has its glow all the same."""
        _, _, font = D.FC.run("manrope_semibold", 20, D.FC.ACCENT, literal="IFTAR", spacing=0.12)
        self.assertEqual(self.glows_of(ET.fromstring(font)), 1)


class TheMoonsBezel(unittest.TestCase):
    """In a window the Moon's chapter arc counts on the minute hand's scale, 6 degrees a minute, from the
    minute hand to the iqama's minute, where its pointer sits: so the hand walks into the pointer. The
    faint arc behind the hour hand, which belongs to the hour's scale, rests."""
    IQAMA = 120.0   # 16:20, at the 20th minute

    def arcs(self, sources, ambient=False):
        """The chapter ring's arcs that show, as (from, to, thickness in units, alpha), degrees from twelve."""
        out = []
        for part in drawn(sources, ambient):
            for arc in part.part.iter("Arc"):
                if float(arc.get("width")) == 2 * 96.6 * K:
                    out.append((part.get("startAngle", arc), part.get("endAngle", arc),
                                round(float(arc.find("Stroke").get("thickness")) / K, 2), round(part.alpha, 2)))
        return out

    def pointer(self, sources, ambient=False):
        (part,) = [p for p in drawn(sources, ambient) if any(i.get("resource") == "moon_pointer" for i in p.part.iter("Image"))]
        return part.angle

    def test_outside_a_window_the_arc_runs_from_the_hour_hand_to_the_prayer_and_the_faint_one_behind_it(self):
        now = moment("moon", at=14 * 3600 + 58 * 60, start=0, end=ASR)   # Dhuhr 12:33 to Asr 16:10
        self.assertEqual(self.arcs(now), [(16.5, 89.0, 1.4, 0.3), (89.0, 125.0, 2.8, 1.0)])
        self.assertEqual(self.arcs(now, ambient=True), [(16.5, 89.0, 1.0, 0.22), (89.0, 125.0, 1.6, 0.6)])
        self.assertEqual(self.pointer(now), 125.0)

    def test_in_a_window_the_arc_runs_from_the_minute_hand_to_the_iqamas_minute(self):
        for at, hand in ((16 * 3600 + 600, 60.0), (16 * 3600 + 13 * 60 + 30, 81.0), (16 * 3600 + 19 * 60 + 59, 119.9)):
            for ambient, (thick, alpha) in ((False, (2.8, 1.0)), (True, (1.6, 0.6))):
                with self.subTest(at=at, ambient=ambient):
                    now = moment("moon", at=at, iqama=10)
                    ((start, end, thickness, lit),) = self.arcs(now, ambient)   # and no faint arc
                    self.assertAlmostEqual(start, hand)
                    self.assertAlmostEqual(end, self.IQAMA)
                    self.assertEqual((thickness, lit), (thick, alpha))
                    self.assertAlmostEqual(self.pointer(now, ambient), self.IQAMA)

    def test_at_the_iqama_the_arc_is_gone_and_not_a_full_ring(self):
        # a clockwise arc whose end is a hair behind its start is drawn as a turn: the two are one number
        for at in (16 * 3600 + 20 * 60, 16 * 3600 + 20 * 60 + 2):   # and for a switch two seconds late
            ((start, end, _, _),) = self.arcs(moment("moon", at=at, iqama=10))
            self.assertEqual(start, end)

    def test_it_is_never_more_than_a_turn(self):
        ((start, end, _, _),) = self.arcs(moment("moon", at=16 * 3600 + 600, iqama=90))
        self.assertAlmostEqual(end - start, 359)

    def test_always_on_a_minute_behind_it_points_past_the_iqama_and_never_before_it(self):
        now = moment("moon", at=16 * 3600 + 14 * 60, iqama=10, late=1.0)
        self.assertAlmostEqual(self.pointer(now, ambient=True), self.IQAMA + 6)

    def test_it_leaves_the_watchs_own_minute_hand_wherever_its_zone_puts_it(self):
        now = moment("moon", at=16 * 3600 + 13 * 60 + 30, iqama=10)
        now["[SECONDS_IN_DAY]"] += 5400 + 3600 * 2   # a watch three hours and a half ahead
        ((start, end, _, _),) = self.arcs(now)
        self.assertAlmostEqual(start, (81.0 + 180) % 360)
        self.assertAlmostEqual(end - start, 39.0)

    def test_the_phrase_is_curved_in_the_names_font_on_its_baseline_centred_on_twelve_with_its_joiners(self):
        for rtl, digits in WRITING:
            with self.subTest(rtl=rtl, digits=digits):
                (phrase,) = reading(drawn(moment("moon", rtl, digits, iqama=10)), PHRASE)
                label = next(f for f in reading(drawn(moment("moon", rtl, digits)), LABEL, 0)[0].part.iter("Font") if f.get("color") == ACCENT)
                self.assertEqual(phrase.font(), (label.get("family"), round(float(label.get("size")), 2), ACCENT, label.get("letterSpacing")))
                (curve,) = phrase.part.iter("TextCircular")
                self.assertAlmostEqual(float(curve.get("width")) / 2,
                                       MF.M.R_PRAYER + MF.M.RUN_LIFT[(rtl, "phrase")] * float(label.get("size")), 3)
                self.assertEqual((curve.get("startAngle"), curve.get("endAngle"), curve.get("align")), ("-90", "90", "CENTER"))
                (template,) = curve.iter("Template")
                self.assertEqual(template.text, MF.M.PAD + "%s" if rtl else "%s" + MF.M.PAD)

    def test_the_windows_countdown_is_further_in_than_the_everyday_one_on_one_baseline_at_both_sizes(self):
        def baseline(rtl, digits, ambient, **more):
            (count,) = reading(drawn(moment("moon", rtl, digits, **more), ambient), COUNT)
            (curve,), (font,) = count.part.iter("TextCircular"), count.part.iter("Font")
            written = float(curve.get("width")) / 2 - MF.M.LIFT * float(font.get("size"))   # px out, at twelve
            pivot = 225 - 450 * float(count.part.get("pivotY", 0.5))
            return round(pivot + count.scale() * (written - pivot), 1)

        for (rtl, digits), ambient in itertools.product(WRITING, (False, True)):
            with self.subTest(rtl=rtl, digits=digits, ambient=ambient):
                window = {baseline(rtl, digits, ambient, iqama=10, count=words) for words in ("in 6 min", SOON)}
                self.assertEqual(window, {round((46.5 if rtl else 50) * K, 1)})
                self.assertEqual(baseline(rtl, digits, ambient), round(52.5 * K, 1))


class TheSunsRing(unittest.TestCase):
    """The Sun's dial is a day, too long for minutes: in a window the marker of now, the lit stretch and
    the marks of the day stay where the clock is, no mark is lit, and a thin ring round the sun, or
    round the crescent by night, drains to twelve."""
    MARKS = {"mark_fajr": FAJR, "mark_dhuhr": 0, "mark_asr": ASR, "mark_maghrib": MAGHRIB, "mark_isha": ISHA}

    def dial(self, at, rtl=False, ambient=False, **more):
        return [p for p in drawn(moment("sun", rtl, at=at, **more), ambient) if "dial" in p.groups]

    def ring(self, parts):
        """The arc about the marker that shows: (how far it is turned, from, to, its middle, its radius, thickness,
        colour, cap, how lit it is), or None."""
        found = []
        for part in parts:
            for arc in part.part.iter("Arc"):
                if "now" in part.groups:
                    stroke = arc.find("Stroke")
                    found.append((part.angle, part.get("startAngle", arc), part.get("endAngle", arc),
                                  (float(arc.get("centerX")), float(arc.get("centerY"))), float(arc.get("width")) / 2 / K,
                                  float(stroke.get("thickness")) / K, stroke.get("color"), stroke.get("cap"), part.alpha,
                                  arc.get("direction"), arc.get("width") == arc.get("height")))
        self.assertLess(len(found), 2)
        return found[0] if found else None

    def marker(self, parts):
        """What marks now, and how far round the dial it is: the sky's glow, and the sun or the crescent."""
        return {(what, round(p.groups["now" if what != "sky" else "sky"], 6)) for p in parts
                for what in ("sky", "sun", "crescent") if what in p.groups}

    def lit(self, parts):
        """The stretch lit in the accent on the ring of the day, (from, to)."""
        ((start, end),) = {(p.get("startAngle", a), p.get("endAngle", a)) for p in parts if "now" not in p.groups
                           for a in p.part.iter("Arc") if any(x.get("color") == ACCENT for x in a.iter("Stroke"))}
        return start, end

    def marks(self, parts):
        """Each mark's colour."""
        return {g: p.part.find("Line/Stroke").get("color") for p in parts for g in p.groups if g in self.MARKS}

    def test_the_marker_the_glow_and_the_lit_stretch_do_not_move_in_a_window(self):
        for at, start, end in ((16 * 3600 + 810, ASR, MAGHRIB), (19 * 3600 + 540, MAGHRIB, ISHA), (20 * 3600 + 1740, ISHA, FAJR + 1440)):
            for ambient in (False, True):
                with self.subTest(at=at, ambient=ambient):
                    everyday = self.dial(at, start=start, end=end, ambient=ambient)
                    window = self.dial(at, start=start, end=end, iqama=10, ambient=ambient)
                    self.assertEqual(self.marker(window), self.marker(everyday))
                    self.assertAlmostEqual(self.lit(window)[0], self.lit(everyday)[0])
                    self.assertAlmostEqual(self.lit(window)[1], self.lit(everyday)[1])

    def test_by_day_it_is_the_sun_and_from_maghrib_the_crescent(self):
        names = lambda parts: {g for p in parts for g in p.groups} & {"sun", "crescent"}
        self.assertEqual(names(self.dial(16 * 3600 + 810, iqama=10)), {"sun"})
        self.assertEqual(names(self.dial(19 * 3600 + 540, start=MAGHRIB, end=ISHA, iqama=10)), {"crescent"})

    def test_in_a_window_no_mark_is_lit_and_the_rest_say_what_has_gone(self):
        slate, mist = "#FF" + "5A625D", MIST
        everyday = self.marks(self.dial(16 * 3600 + 810))
        self.assertEqual(everyday, {"mark_fajr": slate, "mark_dhuhr": slate, "mark_asr": ACCENT, "mark_maghrib": ACCENT, "mark_isha": mist})
        window = self.marks(self.dial(16 * 3600 + 810, iqama=10))
        self.assertEqual(window, {"mark_fajr": slate, "mark_dhuhr": slate, "mark_asr": slate, "mark_maghrib": mist, "mark_isha": mist})

    def test_the_ring_drains_to_twelve_clockwise_in_every_language_upright_about_the_marker(self):
        for start, end in ((ASR, MAGHRIB), (ISHA, FAJR + 1440)):   # about the sun, and about the crescent
            adhan = (12 * 60 + 33 + start) * 60
            for seconds, share in ((0, 1.0), (210, 0.65), (599, 1 / 600), (600, 0.0)):
                for rtl, ambient in itertools.product((False, True), repeat=2):
                    with self.subTest(start=start, seconds=seconds, rtl=rtl, ambient=ambient):
                        found = self.ring(self.dial(adhan + seconds, rtl, ambient, start=start, end=end, iqama=10))
                        self.assertIsNotNone(found)
                        turned, from_, to, middle, radius, thick, colour, cap, alpha, way, round_ = found
                        self.assertAlmostEqual(turned % 360 % 360, 0, 6)
                        self.assertEqual(from_, 0)
                        self.assertAlmostEqual(to, 360 * share)
                        self.assertEqual((way, round_, colour), ("CLOCKWISE", True, ACCENT))
                        self.assertAlmostEqual(alpha, 0.6 if ambient else 1.0, 2)
                        self.assertAlmostEqual(thick, 1.1)
                        self.assertAlmostEqual(radius - thick / 2, 4.6 + 1.5, 3)   # clear of the sun's disc by 1.5 units

    def test_there_is_no_ring_outside_a_window_and_none_without_the_dials_data(self):
        for at, start, end in ((16 * 3600 + 810, ASR, MAGHRIB), (20 * 3600 + 1740, ISHA, FAJR + 1440)):
            for ambient in (False, True):
                self.assertIsNone(self.ring(self.dial(at, start=start, end=end, ambient=ambient)))
        gone = moment("sun", iqama=10, **{"[COMPLICATION.1.TYPE]": "EMPTY"})
        self.assertEqual([p for p in drawn(gone) if "dial" in p.groups], [])

    def test_always_on_a_minute_behind_the_ring_shows_a_minute_more_and_never_less(self):
        found = self.ring(self.dial(16 * 3600 + 14 * 60, ambient=True, iqama=10, late=1.0))
        self.assertAlmostEqual(found[2], 360 * 0.7)


class TheWindowsFit(unittest.TestCase):
    """date-fit.py and moon-fit.py on the iqama's window, in the phone's own words for English and Arabic,
    which the face's own fonts draw, and in words made wrong on purpose."""

    def forms(self, tag, iqama=(), countdown=()):
        """phone-forms.json's tag with some of its iqama's words, or of its countdown's, changed."""
        loc = LOCALES[tag]
        return dict(loc, iqama=dict(loc["iqama"], **dict(iqama)), countdown=dict(loc["countdown"], **dict(countdown)))

    def without(self, tag):
        """phone-forms.json's tag as a phone that knows no window writes it."""
        return {k: v for k, v in LOCALES[tag].items() if k != "iqama"}

    def centre(self, **locales):
        return D.iqama_check({tag.replace("_", "-"): loc for tag, loc in locales.items()}, HERE, 7)[0]

    def moon(self, **locales):
        return MF.iqama_check({tag.replace("_", "-"): loc for tag, loc in locales.items()}, MF.font_files(HERE), 3)[0]

    def fails(self, failures, *words):
        self.assertTrue(any(all(w in f for w in words) for f in failures), (words, failures))

    def test_the_phones_words_fit_every_style_awake_to_the_last_minute(self):
        both = dict(en=self.forms("en"), ar_LY=self.forms("ar-LY"))
        self.assertEqual(self.centre(**both), [])
        self.assertEqual(self.moon(**both), [])

    def test_date_fit_run_fails_on_a_phrase_made_too_long_and_passes_without_it(self):
        for iqama, code in (((), 0), (dict(maghrib="Maghrib iqama reminder"), 1)):
            loc = self.forms("en", iqama)
            loc = dict(loc, weekdays=loc["weekdays"][:1], months=loc["months"][:1])
            with self.subTest(iqama=iqama), tempfile.TemporaryDirectory() as folder, open(os.devnull, "w") as quiet:
                path = os.path.join(folder, "forms.json")
                with open(path, "w", encoding="utf-8") as fh:
                    json.dump({"locales": {"en": loc}}, fh)
                with contextlib.redirect_stdout(quiet):
                    self.assertEqual(D.run({"forms": path}, HERE, 7), code)

    def test_a_phrase_that_comes_nearer_the_rings_than_the_everyday_countdown_fails(self):
        self.fails(self.centre(en=self.forms("en", dict(maghrib="Maghrib iqama call"))), "MAGHRIB IQAMA CALL", "farther")

    def test_a_phrase_the_box_would_cut_fails(self):
        self.fails(self.centre(en=self.forms("en", dict(isha="Isha iqama at the mosque of the city"))),
                   "ISHA IQAMA AT THE MOSQUE OF THE CITY", "ellipsis")

    def test_a_letter_the_faces_font_lacks_fails(self):
        # the face's subset holds the whole Arabic block (subset-noto.py RANGES), and this beh is of a later one
        self.fails(self.centre(ar_LY=self.forms("ar-LY", dict(asr="إقامة العصر" + chr(0x8A0)))), chr(0x8A0), "no glyph")

    def test_a_phrase_too_long_for_the_moon_fails(self):
        self.fails(self.moon(en=self.forms("en", dict(maghrib="Maghrib iqama reminder"))), "MAGHRIB IQAMA REMINDER", "date window")

    def test_minutes_the_face_would_not_draw_a_size_up_fail(self):
        long = self.forms("en", countdown=dict(minutes="in about %1$s min"))
        for failures in (self.centre(en=long), self.moon(en=long)):
            self.fails(failures, "in about 10 min", "15 characters")

    def test_a_last_minute_the_face_would_draw_a_size_up_fails(self):
        short = self.forms("en", countdown=dict(underAMinute="in < 1 min"))
        for failures in (self.centre(en=short), self.moon(en=short)):
            self.fails(failures, "in < 1 min", "10 characters")

    def test_a_last_minute_past_the_end_of_the_moons_path_fails(self):
        self.fails(self.moon(en=self.forms("en", countdown=dict(underAMinute="in a little less than a minute"))),
                   "in a little less than a minute", "path")

    def test_the_moons_two_lines_would_run_into_each_other_on_todays_circle(self):
        with unittest.mock.patch.dict(MF.M.R_COUNT_IQAMA, {True: MF.M.R_COUNT}):
            self.fails(self.moon(ar_LY=self.forms("ar-LY")), "إقامة", "بعد", "apart")

    def test_the_moons_phrase_is_counted_with_the_runs_its_joiners_are_for(self):
        runs = MF.curved_runs(MF.font_files(HERE), [], {"en": self.forms("en"), "ar-LY": self.forms("ar-LY")})
        self.assertIn(H.capitals(LOCALES["en"]["iqama"]["maghrib"]), runs[("label", False, "manrope_extrabold")])
        self.assertIn(LOCALES["ar-LY"]["iqama"]["maghrib"], runs[("label", True, "noto_bold")])

    def test_a_language_without_the_words_of_a_window_fails(self):
        for check in (self.centre, self.moon):
            self.fails(check(en=self.forms("en"), ar_LY=self.without("ar-LY")), "ar-LY", "no iqama words")
            self.fails(check(en=self.without("en"), ar_LY=self.without("ar-LY")), "en", "ar-LY", "no iqama words")


if __name__ == "__main__":
    unittest.main()
