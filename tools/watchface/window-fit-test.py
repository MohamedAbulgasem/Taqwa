"""window-fit.py's reading of the Moon's date window (tools/face-moon.py), tested on the face as
committed:

    python3 -I tools/watchface/window-fit-test.py

- the face's own scale expressions, read from watchface.xml as the runtime reads them (read(), a
  reader of the part of WFF's expression language they use), give every weekday the phone writes,
  beside every day of the month in each of its digit sets, the scale window-fit.py works out
  (scale_of()), so the gate's measure is the face's; and so do a few weekdays no table names
  (UNNAMED), so the face's fallbacks, the length rule and the Latin rule past a Latin weekday's
  three letters, are held to it too;
- the weekdays the watch draws in its own fonts (Bengali's and Hindi's) and Persian's are estimated
  by name, at their tables' em, and Bengali's figures at their own advance, so no vowel sign, virama
  or nukta is a letter of its own and no Persian weekday falls to the length rule; a text in those
  scripts that no table names keeps the Latin rule, wider than any of the fourteen;
- every Hindi weekday keeps its full size beside every day;
- and, where the pinned fonts are in the cache, the tables are what the fonts say (window-fit.py
  check_estimates()), and each Bengali, Hindi and Persian weekday is drawn as large as the room its
  day leaves it allows, within 3 percent, and never larger.

The estimate before 1.9.0 (Bengali's signs at their width only in a weekday's first five characters,
every Devanagari character at the rest, no Persian name, Bengali's figures at the rest) fails the
last four. No font is needed but for the last two cases (TAQWA_SYSTEM_FONTS, by default
~/.cache/taqwa-watchface-tools/fonts, which tools/watchface/get-system-fonts.sh fills), which are
skipped without it.
"""
import importlib.util
import json
import os
import re
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("window_fit", os.path.join(HERE, "window-fit.py"))
WF = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(WF)
M, H = WF.M, WF.H
CACHE = os.environ.get("TAQWA_SYSTEM_FONTS", os.path.expanduser("~/.cache/taqwa-watchface-tools/fonts"))
FONTS = all(os.path.exists(os.path.join(CACHE, name)) for _, _, name in H.SYSTEM_SCRIPTS.values())

with open(WF.FORMS, encoding="utf-8") as _fh:
    LOCALES = json.load(_fh)["locales"]
WINDOWS = WF.phones(WF.FORMS)[0]
TITLE, TEXT = "[COMPLICATION.3.TITLE]", "[COMPLICATION.3.TEXT]"
# Weekdays no table names, as another phone's calendar might write them, by direction (right to left):
# the face sizes them by its fallbacks, which the phones' own weekdays, every one named or a Latin
# three letters, no longer reach in full. Right to left, the length rule: Persian's Tuesday with a
# plain space for its non-joiner, and its Sunday with Arabic's kaf for the keheh. Left to right, the
# Latin rule past its third letter and its five: Hindi's Wednesday in full (six characters) and
# Bengali's Sunday with a danda.
UNNAMED = {
    True: [LOCALES["fa-IR"]["weekdays"][2].replace(chr(0x200C), " "),
           LOCALES["fa-IR"]["weekdays"][0].replace(chr(0x06A9), chr(0x0643))],
    False: [LOCALES["hi-IN"]["weekdays"][3] + "वार", LOCALES["bn-BD"]["weekdays"][0] + chr(0x0964)],
}


# ---- A reader of the face's expressions

_TOKEN = re.compile(r'\s*(?:(\d+(?:\.\d+)?)|"([^"]*)"|(\[[A-Z0-9_.]+\])|([A-Za-z]\w*)|(<=|>=|==|!=|&&|\|\||[-+*/<>!?:(),]))')


def _tokens(expression):
    out, i = [], 0
    while expression[i:].strip():
        m = _TOKEN.match(expression, i)
        if not m:
            raise ValueError("cannot read %r at %r" % (expression[:60], expression[i:i + 40]))
        number, string, source, name, op = m.groups()
        out.append(("num", float(number)) if number is not None else ("str", string) if string is not None else
                   ("src", source) if source else ("name", name) if name else ("op", op))
        i = m.end()
    return out + [("end", None)]


def read(expression, sources):
    """expression's value with sources ({"[COMPLICATION.3.TITLE]": text, ...}) for its data, for the
    part of WFF's expression language the date window uses: numbers, "strings", the sources given,
    textLength(), subText(text, start, end) in UTF-16 units, clamp(), unary ! and -, * /, + -,
    < <= > >=, == !=, && || and ?: with C's precedence, the last three short-circuit as the face's
    guards (textLength(t) > 4 ? subText(t, 4, 5) : 0) need. Anything else raises ValueError, and so
    does a subText() outside its text or a text compared with a number."""
    toks = _tokens(expression)
    pos = [0]

    def peek():
        return toks[pos[0]]

    def take(kind=None, value=None):
        tok = toks[pos[0]]
        if (kind and tok[0] != kind) or (value is not None and tok[1] != value):
            raise ValueError("wanted %s, found %r" % (value or kind, tok[1]))
        pos[0] += 1
        return tok

    def num(v):
        if isinstance(v, bool):
            return 1.0 if v else 0.0
        if not isinstance(v, float):
            raise ValueError("%r is not a number" % (v,))
        return v

    def text_of(v):
        if not isinstance(v, str):
            raise ValueError("%r is not a text" % (v,))
        return v

    def units(s):
        return len(s.encode("utf-16-le")) // 2

    def sub_text(s, start, end):
        s, start, end = text_of(s), int(num(start)), int(num(end))
        if units(s) != len(s):
            raise ValueError("%r leaves the Basic Multilingual Plane" % s)
        if not 0 <= start <= end <= len(s):
            raise ValueError("subText(%r, %d, %d) is outside its text" % (s, start, end))
        return s[start:end]

    funcs = {"textLength": (1, lambda s: float(units(text_of(s)))), "subText": (3, sub_text),
             "clamp": (3, lambda v, lo, hi: min(max(num(v), num(lo)), num(hi)))}

    # Each level returns a thunk, so that ?:, && and || evaluate only the side they take.
    def primary():
        kind, value = take()
        if kind in ("num", "str"):
            return lambda: value
        if kind == "src":
            if value not in sources:
                raise ValueError("reads %s, which it is not given" % value)
            return lambda: sources[value]
        if kind == "name":
            if value not in funcs:
                raise ValueError("calls %s, which this reader does not know" % value)
            arity, fn = funcs[value]
            take("op", "(")
            args = [ternary()]
            while peek() == ("op", ","):
                take()
                args.append(ternary())
            take("op", ")")
            if len(args) != arity:
                raise ValueError("%s takes %d arguments" % (value, arity))
            return lambda: fn(*(a() for a in args))
        if (kind, value) == ("op", "("):
            inner = ternary()
            take("op", ")")
            return inner
        raise ValueError("unexpected %r" % (value,))

    def unary():
        if peek() == ("op", "!"):
            take()
            a = unary()
            return lambda: not num(a())
        if peek() == ("op", "-"):
            take()
            a = unary()
            return lambda: -num(a())
        return primary()

    def binary(next_level, ops):
        def level():
            left = next_level()
            while peek()[0] == "op" and peek()[1] in ops:
                fn = ops[take()[1]]
                right = next_level()
                left = (lambda f, a, b: lambda: f(a, b))(fn, left, right)
            return left
        return level

    def same(a, b):
        x, y = a(), b()
        if isinstance(x, str) != isinstance(y, str):
            raise ValueError("compares %r with %r" % (x, y))
        return x, y

    multiplicative = binary(unary, {"*": lambda a, b: num(a()) * num(b()), "/": lambda a, b: num(a()) / num(b())})
    additive = binary(multiplicative, {"+": lambda a, b: num(a()) + num(b()), "-": lambda a, b: num(a()) - num(b())})
    relational = binary(additive, {"<": lambda a, b: num(a()) < num(b()), "<=": lambda a, b: num(a()) <= num(b()),
                                   ">": lambda a, b: num(a()) > num(b()), ">=": lambda a, b: num(a()) >= num(b())})
    equality = binary(relational, {"==": lambda a, b: (lambda x, y: x == y)(*same(a, b)),
                                   "!=": lambda a, b: (lambda x, y: x != y)(*same(a, b))})
    conjunction = binary(equality, {"&&": lambda a, b: bool(num(a())) and bool(num(b()))})
    disjunction = binary(conjunction, {"||": lambda a, b: bool(num(a())) or bool(num(b()))})

    def ternary():
        cond = disjunction()
        if peek() != ("op", "?"):
            return cond
        take()
        yes = ternary()
        take("op", ":")
        no = ternary()
        return lambda: yes() if num(cond()) else no()

    out = ternary()
    take("end")
    return out()


def window_scales(path=None):
    """{group: (scaleX, scaleY)} of the date window's weekday in each of its three Groups in
    watchface.xml (moon_date_ltr, moon_date_rtl, moon_date_rtl_arab), as the face writes them."""
    root = ET.parse(path or M.FACE_XML).getroot()
    out = {}
    for group in root.iter("Group"):
        name = group.get("name")
        if name in ("moon_date_ltr", "moon_date_rtl", "moon_date_rtl_arab"):
            scaled = [part for part in group.iter("PartText") if part.find("Transform[@target='scaleX']") is not None]
            if len(scaled) != 1:
                raise ValueError("%s holds %d scaled texts, not the weekday alone" % (name, len(scaled)))
            out[name] = tuple(scaled[0].find("Transform[@target='%s']" % t).get("value") for t in ("scaleX", "scaleY"))
    return out


def group_of(rtl, arab):
    return "moon_date_rtl_arab" if arab else "moon_date_rtl" if rtl else "moon_date_ltr"


def weekdays(tag):
    return LOCALES[tag]["weekdays"]


class TheReader(unittest.TestCase):
    """read(): the face's expression language, as the runtime reads it."""

    def test_numbers_precedence_and_the_sources(self):
        self.assertEqual(read("1 + 2 * 3 - 4 / 2", {}), 5.0)
        self.assertEqual(read("clamp((73 - 25.875 * 1.228) / (20.25 * 2 + 0.01), 0.5, 1)", {}), 1.0)
        self.assertEqual(read('(%s == "MON") ? 2.552 : 0' % TITLE, {TITLE: "MON"}), 2.552)
        self.assertEqual(read("textLength(%s) * 0.66 + !(1 == 2)" % TITLE, {TITLE: "جمعه"}), 4 * 0.66 + 1)

    def test_the_guards_keep_a_subtext_inside_its_text(self):
        guard = 'textLength(%s) > 4 ? (subText(%s, 4, 5) == "X" ? 1 : 2) : 3' % (TEXT, TEXT)
        self.assertEqual(read(guard, {TEXT: "18"}), 3.0)
        self.assertEqual(read(guard, {TEXT: "ABCDX"}), 1.0)
        self.assertEqual(read('1 == 1 || subText(%s, 9, 10) == "X"' % TEXT, {TEXT: ""}), True)

    def test_what_it_cannot_read_fails(self):
        for expression in ('subText(%s, 3, 4) == "X"' % TEXT, "icuText(\"EEE\")", "[COMPLICATION.TITLE]",
                           '%s == 5' % TEXT, "textLength(%s" % TEXT, "1 % 2"):
            with self.subTest(expression=expression):
                with self.assertRaises(ValueError):
                    read(expression, {TEXT: "18"})


class TheFacesWindow(unittest.TestCase):
    """The scale the face as committed gives each weekday and day, against window-fit.py's."""

    def test_the_face_writes_one_expression_for_both_axes_of_each_window(self):
        scales = window_scales()
        self.assertEqual(sorted(scales), ["moon_date_ltr", "moon_date_rtl", "moon_date_rtl_arab"])
        for group, (x, y) in scales.items():
            with self.subTest(group=group):
                self.assertEqual(x, y)

    def test_the_face_scales_every_weekday_beside_every_day_as_window_fit_works_it_out(self):
        for rtl, names in UNNAMED.items():
            for name in names:
                self.assertNotIn(name, dict(M.WD_ARABIC if rtl else M.WD_SYSTEM), "a weekday no table names")
        latin = "".join(members for members, _ in M.WD_LATIN)
        self.assertTrue(any(len(name) > M.WD_LATIN_CHARS and any(c not in latin for c in name)
                            for name in UNNAMED[False]), "an unnamed weekday reaches the Latin rule's tail")
        scales = window_scales()
        worst = 0.0
        for tags, rtl, names, zero_set, arab in WINDOWS:
            expression = scales[group_of(rtl, arab)][0]
            for name in names + UNNAMED[rtl]:
                for n in range(1, 32):
                    day = WF.digits(n, zero_set)
                    face = read(expression, {TITLE: name, TEXT: day})
                    model = WF.scale_of(name, day, rtl, arab)
                    worst = max(worst, abs(face - model))
                    if abs(face - model) > 0.001:
                        self.fail("%s %s (%s): the face scales it %.4f, window-fit.py %.4f" % (name, day, tags[0], face, model))
        # the face writes its figures to four decimals, so the two part by less than a thousandth
        self.assertLess(worst, 0.001)


class TheEstimates(unittest.TestCase):
    """face-moon.py's tables, as window-fit.py reads them: no font is drawn."""

    def test_bengali_and_hindi_weekdays_are_estimated_by_name(self):
        table = dict(M.WD_SYSTEM)
        for tag in ("bn-BD", "bn-IN", "hi-IN"):
            for name in weekdays(tag):
                with self.subTest(tag=tag, name=name):
                    self.assertIn(name, table)
                    self.assertEqual(WF.weekday_em(name, False), table[name])
        self.assertEqual(len(table), 14)

    def test_persian_weekdays_are_estimated_by_name(self):
        table = dict(M.WD_ARABIC)
        for tag in ("fa-IR", "fa-AF"):
            for name in weekdays(tag):
                with self.subTest(tag=tag, name=name):
                    self.assertIn(name, table)
                    self.assertEqual(WF.weekday_em(name, True), table[name])
        self.assertIn("سه" + chr(0x200C) + "شنبه", table, "Tuesday with the zero-width non-joiner the phone writes")

    def test_bengali_figures_are_estimated_at_their_own_advance(self):
        for c in WF.BENGALI:
            with self.subTest(figure=c):
                self.assertEqual(WF.classes_em(c, M.DAY_FIGURES, M.DAY_MANROPE_REST, 2), M.DAY_BENGALI)
                self.assertTrue(any(c in members for members, _ in M.DAY_LEAD))
        self.assertLess(M.DAY_BENGALI, M.DAY_MANROPE_REST)

    def test_another_text_in_these_scripts_keeps_the_latin_rule_wider_than_any_named_one(self):
        # a weekday no table names, as another phone's calendar might write one, is never too narrow
        for name, em in M.WD_SYSTEM:
            with self.subTest(name=name):
                latin = WF.classes_em(name, M.WD_LATIN, M.WD_LATIN_REST, M.WD_LATIN_CHARS) + len(name) * M.WD_TRACK
                self.assertGreater(latin, em)
                self.assertAlmostEqual(WF.weekday_em(name + chr(0x0964), False), latin + M.WD_LATIN_REST + M.WD_TRACK)

    def test_every_hindi_weekday_keeps_its_full_size_beside_every_day(self):
        for name in weekdays("hi-IN"):
            for n in range(1, 32):
                with self.subTest(name=name, day=n):
                    self.assertEqual(WF.scale_of(name, str(n), False, False), 1.0)


@unittest.skipUnless(FONTS, "needs the pinned fonts (tools/watchface/get-system-fonts.sh)")
class TheFonts(unittest.TestCase):
    """The tables against the fonts the face draws with, and the room each weekday is given."""

    def test_the_tables_are_the_fonts(self):
        self.assertEqual(WF.check_estimates(CACHE), [])

    def test_bengali_hindi_and_persian_weekdays_take_the_room_their_day_leaves(self):
        start = {rtl: M.window_edges(rtl)[0] for rtl in (False, True)}
        day_end = {rtl: M.window_edges(rtl)[1] for rtl in (False, True)}
        for tag in ("bn-BD", "hi-IN", "fa-IR"):
            loc = LOCALES[tag]
            rtl = loc["rtl"]
            for zero_set in loc["digitSets"]:
                arab = zero_set[0] in WF.NOTO_ZEROS
                for name in loc["weekdays"]:
                    wpath, wweight = WF.weekday_font(name, rtl, CACHE)
                    reach = WF.ink(name, wpath, M.WD_SIZE[rtl], rtl=rtl, weight=wweight)[1]
                    for n in range(1, 32):
                        day = WF.digits(n, zero_set)
                        dpath, dweight = WF.day_font(day, arab, CACHE)
                        dl, dr, dadv = WF.ink(day, dpath, M.DAY_SIZE, weight=dweight)
                        best = min(1.0, (day_end[rtl] - dadv + dl - M.WD_GAP - start[rtl]) / reach)
                        scale = WF.scale_of(name, day, rtl, arab)
                        with self.subTest(tag=tag, name=name, day=day):
                            self.assertLessEqual(scale, best + 0.0005, "nearer its day than WD_GAP")
                            self.assertGreaterEqual(scale, 0.97 * best, "smaller than its room needs")


if __name__ == "__main__":
    unittest.main()
