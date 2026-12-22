"""Checks that the Arch style's Hijri line fits the arch's crown for every date the phone can send:
each day (1 to 30) of each month in each language whose own months the face is sent, in each digit
set the phone draws, as day and month (Ruling 24's form). A language whose face words the phone
writes in English (shared FaceScript.IN_ENGLISH, empty today) sends English's months, which are
measured as English's; a language in HijriMonthNames.kt that is neither drawn here nor in that list
fails the run, so no language is passed over unsaid. It takes the line's steps from tools/face-centre.py,
which writes them into the face (ARCH_HIJRI_STEPS: the size by the text's length, each step's box),
draws each date as the face would, in the step its length picks, at each of the line's places (its
own, and the one LAYOUT_COMPS gives it when the wearer's slots are filled, if that is another), and
measures it against
the lit stroke's inner edge (faces.js ARCH2 at x 2.25, the lit stroke 3.8 units wide, through
tools/face-arch.py):

    python3 -I tools/watchface/hijri-fit.py                  # every form; fails if one does not fit
    python3 -I tools/watchface/hijri-fit.py min=7 year=1448  # another margin; the forms with a year
    python3 -I tools/watchface/hijri-fit.py fonts=<dir>      # the watch's Bengali and Devanagari fonts from <dir>

A form fits when it is drawn whole in its box (its width under the box's, so the box's ellipsis,
a guard, never cuts it) and its ink keeps min= px (7 by default) from the lit stroke, which lies
over the outline where it is lit. Latin (Malay's too) is drawn in the face's Manrope SemiBold.
Arabic, Urdu and Persian are the right-to-left line, in the face's Noto Sans Arabic at 12.5/12 of
the size (faces.js's Arabic Hijri size). Bengali is drawn in the watch's Noto Sans Bengali UI at weight 600 (the device
draws it lighter, so narrower), and Hindi in its Noto Sans Devanagari UI at 600 the same way (the
watch's fonts.xml gives the two scripts the same fallback chain, the UI font a Manrope run falls
back to); both come from fonts= (the pinned cache, tools/watchface/get-system-fonts.sh), or from
emulator-5558's /system/fonts when no fonts= is given (its Bengali file is the one the Bengali
measures were calibrated on; its Devanagari file is the pinned one, but no Hindi form was calibrated
on it: tools/watchface/get-system-fonts.sh); without them the run fails, because Bengali's are the
binding forms.

The baseline of each step's box is the Manrope rule from the face's header: the box's centre plus
0.38 of the size. Widths come from Pillow with Raqm (HarfBuzz), as Android shapes them; the
emulator agrees to about a pixel (tools/watchface/hijri.sh shows any one form on it).
"""
import collections
import importlib.util
import math
import os
import re
import subprocess
import sys
import tempfile

import numpy as np
from PIL import Image, ImageDraw, ImageFont, features

REPO = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
FONT_DIR = os.path.join(REPO, "watchface", "src", "main", "res", "font")
MONTHS_KT = os.path.join(REPO, "shared", "src", "commonMain", "kotlin", "world", "taqwa", "app", "hijri", "HijriMonthNames.kt")
FACE_SCRIPT_KT = os.path.join(REPO, "shared", "src", "commonMain", "kotlin", "world", "taqwa", "app", "watchfeed", "FaceScript.kt")
WATCH_WORDS_KT = os.path.join(REPO, "shared", "src", "commonMain", "kotlin", "world", "taqwa", "app", "watchfeed", "WatchWords.kt")
SERIAL = "emulator-5558"

K = 2.25
LIT_HALF = 3.8 * K / 2      # the awake lit stroke's half width, face px
SS = 4                      # supersampling of each drawn date

spec = importlib.util.spec_from_file_location("face_arch", os.path.join(REPO, "tools", "face-arch.py"))
face_arch = importlib.util.module_from_spec(spec)
spec.loader.exec_module(face_arch)

# The arch's centre line in face px, both sides: the crown, then the foot down to the screen's edge.
_right = [face_arch.bez(i / 4000) for i in range(4001)] + [(180, 118 + 42 * i / 400) for i in range(401)]
_r = np.array([(x * K, y * K) for x, y in _right])
_l = _r.copy()
_l[:, 0] = 450 - _l[:, 0]
CURVE = np.vstack([_r, _l])


def clearance(xs, ys):
    """The least distance from the points to the lit stroke's edge, face px (negative: on it)."""
    d = np.sqrt((CURVE[None, :, 0] - xs[:, None]) ** 2 + (CURVE[None, :, 1] - ys[:, None]) ** 2)
    return d.min() - LIT_HALF


_spec = importlib.util.spec_from_file_location("face_centre", os.path.join(REPO, "tools", "face-centre.py"))
face_centre = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(face_centre)


def steps():
    """Arch's Hijri steps as face-centre.py writes them, in order: (most characters or None, size,
    box, [baselines]), the box as (x, y, width, height) in face px and a baseline for each of the
    line's places, its own and the one LAYOUT_COMPS lifts it to."""
    lift = (face_centre.LAYOUT_COMPS["arch"]["h"] - face_centre.LAYOUT["arch"]["h"]) * K
    x, width = face_centre.ARCH_HIJRI_BOX
    out = []
    for most, size in face_centre.ARCH_HIJRI_STEPS:
        top, height = face_centre.ARCH_HIJRI_TOPS[size]
        base = top + height / 2 + 0.38 * size
        out.append((most, size, (x, top, width, height), [base, base + lift] if lift else [base]))
    return out


def months():
    """Each language's Hijri months as the face is sent them: the phone's own (HijriMonthNames.kt),
    with the conjuncts of shared's WatchWords.FACE_HALF_FORMS in their half form, as
    WatchWords.faceHijri writes the feed's hijriDayMonth."""
    src = open(MONTHS_KT, encoding="utf-8").read()
    halves = face_half_forms()
    out = {}
    for lang, body in re.findall(r"UiLanguage\.(\w+) to listOf\((.*?)\)", src, re.S):
        names = re.findall(r'"([^"]+)"', body)
        for conjunct in halves.get(lang, []):
            names = [n.replace(conjunct, conjunct[:2] + chr(0x200D) + conjunct[2:]) for n in names]
        out[lang] = names
    return out


def face_half_forms():
    """The conjuncts shared's WatchWords.FACE_HALF_FORMS sends the face in their half form, by
    language: each a consonant, the virama and a consonant, from its code points."""
    with open(WATCH_WORDS_KT, encoding="utf-8") as fh:
        src = fh.read()
    m = re.search(r"val FACE_HALF_FORMS: Map<UiLanguage, List<String>> = mapOf\((.*?)\n    \)", src, re.S)
    if not m:
        raise SystemExit("cannot read WatchWords.FACE_HALF_FORMS in " + os.path.relpath(WATCH_WORDS_KT, REPO))
    out = {}
    for lang, body in re.findall(r"UiLanguage\.(\w+) to listOf\((.*)\),", m.group(1)):
        out[lang] = ["".join(chr(int(cp, 16)) for cp in re.findall(r"0x([0-9A-Fa-f]+)", points))
                     for points in re.findall(r"codePoints\(([^)]*)\)", body)]
    return out


def face_english():
    """The interface languages whose face words the phone writes in English, as shared's
    FaceScript.IN_ENGLISH lists them (none today): their Hijri months reach the face as
    English's."""
    src = open(FACE_SCRIPT_KT, encoding="utf-8").read()
    m = re.search(r"val IN_ENGLISH: Set<UiLanguage> = (?:setOf\(([^)]*)\)|emptySet\(\))", src)
    if not m:
        raise SystemExit("cannot read FaceScript.IN_ENGLISH in " + os.path.relpath(FACE_SCRIPT_KT, REPO))
    return re.findall(r"UiLanguage\.(\w+)", m.group(1) or "")


DIGITS = {"latn": "0123456789", "arab": "٠١٢٣٤٥٦٧٨٩", "arabext": "۰۱۲۳۴۵۶۷۸۹", "beng": "০১২৩৪৫৬৭৮৯"}
# The digit sets each language's phone may draw on the watch (the app follows the region's CLDR
# digits; the feed writes Persian, Malay and Hindi in Western digits alone, WatchDigits.FACE_PAIRS).
LANG_DIGITS = {"ENGLISH": ["latn"], "FRENCH": ["latn"], "TURKISH": ["latn"], "INDONESIAN": ["latn"],
               "ARABIC": ["latn", "arab"], "URDU": ["latn", "arabext"], "BENGALI": ["beng", "latn"],
               "PERSIAN": ["latn"], "MALAY": ["latn"], "HINDI": ["latn"]}

# The scripts the watch draws in its own fonts, which the face does not bundle: a run of one, which
# Manrope lacks, falls back to the watch's UI font for it (Wear OS 6's fonts.xml lists both scripts'
# "compact" UI families the same way). Each is (first code point, last, its file in fonts=), and the
# fit tools measure such a run in that file at the weight of the run it falls back from, unspaced:
# Minikin spaces the letters of neither script, as it spaces no script whose letters join.
SYSTEM_SCRIPTS = {
    "beng": (0x0980, 0x09FF, "NotoSansBengaliUI-VF.ttf"),
    "deva": (0x0900, 0x097F, "NotoSansDevanagariUI-VF.ttf"),
}


def system_script(text):
    """The key in SYSTEM_SCRIPTS of the script text is drawn in by the watch's own font, or None."""
    return next((key for key, (lo, hi, _) in SYSTEM_SCRIPTS.items() if any(lo <= ord(ch) <= hi for ch in text)), None)


def system_font(sysdir, script):
    """The path in sysdir of the watch's own font for a SYSTEM_SCRIPTS key."""
    return os.path.join(sysdir, SYSTEM_SCRIPTS[script][2])


def missing_system_fonts(sysdir):
    """The files of SYSTEM_SCRIPTS that sysdir lacks."""
    return [name for _, _, name in SYSTEM_SCRIPTS.values() if not os.path.exists(os.path.join(sysdir, name))]


def system_fonts(arg, out):
    """The directory holding the watch's own fonts (SYSTEM_SCRIPTS): fonts=, or copies from the
    emulator into out."""
    names = tuple(name for _, _, name in SYSTEM_SCRIPTS.values())
    if arg:
        return arg
    for name in names:
        try:
            subprocess.run(["adb", "-s", SERIAL, "pull", "/system/fonts/" + name, out],
                           check=True, capture_output=True, timeout=30)
        except (OSError, subprocess.SubprocessError):
            pass
    return out


# ---- The iqama's window, for date-fit.py and moon-fit.py

# From a prayer's adhan to its iqama the face draws slot 6's title and text, one phrase and the time
# left (docs/superpowers/specs/2026-12-22-iqama-countdown-design.md): what the phones of tags, one
# language in one set of digits, send there. phrases: the five in capitals, "ASR IQAMA"; minutes: the
# countdown at 1 to 59 minutes, though no window is longer than half an hour; soon: under a minute;
# countdown: the language's four patterns, which the everyday countdown is written by too.
Window = collections.namedtuple("Window", "tags rtl digits phrases minutes soon countdown")
IQAMAS = ("fajr", "dhuhr", "asr", "maghrib", "isha")


def capitals(name, turkish=False):
    """A label as the watch writes it: the name in capitals with its language's own rules
    (ComplicationFields)."""
    if turkish:
        name = name.replace("i", "\u0130").replace("\u0131", "I")
    return name.upper()


def iqama_windows(locales):
    """([Window], [the tags without words for it]) of a phone-forms.json's locales, each language's
    window once for each set of digits its phones use."""
    found, without = {}, []
    for tag, loc in locales.items():
        words = loc.get("iqama")
        if not words:
            without.append(tag)
            continue
        phrases = tuple(capitals(words[p], loc["language"] == "tr") for p in IQAMAS)
        for digits in loc["digitSets"]:
            found.setdefault((loc["rtl"], digits, phrases, tuple(sorted(loc["countdown"].items()))), []).append(tag)
    windows = []
    for (rtl, digits, phrases, countdown), tags in found.items():
        countdown = dict(countdown)
        minutes = [countdown["minutes"].replace("%1$s", "".join(digits[int(c)] for c in str(m))) for m in range(1, 60)]
        windows.append(Window(tags, rtl, digits, phrases, minutes, countdown["underAMinute"], countdown))
    return windows, without


def missing_iqama_words(without):
    """What is wrong with forms that lack the window's words for the tags of without: every phone has them
    (shared's FaceFormsTest), and what is not measured might not fit."""
    return ["%s: no iqama words, so an iqama's window is not measured" % ", ".join(without)] if without else []


def window_lengths(window, long):
    """What is wrong with a Window's lengths: under long characters the face draws its countdown a size
    up (face-centre.py WINDOW_COUNTS), which is for every minutes form and no under-a-minute form."""
    who = ", ".join(window.tags)
    return (["%s (%s): %d characters, so the face would not draw it a size up, as it draws the minutes" % (text, who, len(text))
             for text in window.minutes if len(text) >= long]
            + (["%s (%s): %d characters, so the face would draw it a size up, as it draws the minutes alone" % (
                window.soon, who, len(window.soon))] if len(window.soon) < long else []))


def apart(above, below, pitch, reach=12):
    """The least distance, px, between the ink of two lines one over the other. above and below give, for
    each column (pitch px wide, on one grid), how low the upper line's ink comes and how high the
    lower one's does, px down the face, nan where it has none. Each line is taken as solid beyond
    that, so the distance is never more than the ink's own, and 0 where the two meet. Columns more
    than reach px from each other are not compared (inf when none is nearer)."""
    best, far = math.inf, min(int(reach / pitch), len(above) - 1)
    for shift in range(-far, far + 1):
        a = above[max(shift, 0):len(above) + min(shift, 0)]
        b = below[max(-shift, 0):len(below) - max(shift, 0)]
        gaps = (b - a)[~np.isnan(b - a)]
        if len(gaps):
            best = min(best, math.hypot(shift * pitch, max(gaps.min(), 0)))
    return best


_fonts = {}


def font(path, size, weight=None):
    key = (path, size, weight)
    if key not in _fonts:
        f = ImageFont.truetype(path, round(size * SS), layout_engine=ImageFont.Layout.RAQM)
        if weight:
            f.set_variation_by_axes([weight])
        _fonts[key] = f
    return _fonts[key]


def measure(text, path, size, baseline, rtl, weight=None):
    """(advance width, least clearance to the lit stroke) of text centred on the face's axis."""
    f = font(path, size, weight)
    top = 40
    img = Image.new("L", (450 * SS, 200 * SS), 0)
    d = ImageDraw.Draw(img)
    kw = {"direction": "rtl"} if rtl else {}
    w = d.textlength(text, font=f, **kw)
    d.text((225 * SS - w / 2, (baseline - top) * SS), text, font=f, fill=255, anchor="ls", **kw)
    ink = np.asarray(img) > 96
    xs, ys = [], []
    for r in np.nonzero(ink.any(axis=1))[0]:
        c = np.nonzero(ink[r])[0]
        xs += [c[0] / SS, (c[-1] + 1) / SS]
        ys += [r / SS + top] * 2
    return w / SS, clearance(np.array(xs), np.array(ys))


def main(argv):
    opts = dict(a.split("=", 1) for a in argv if "=" in a)
    least = float(opts.get("min", 7))
    year = int(opts["year"]) if "year" in opts else None
    if not features.check("raqm"):
        sys.exit("Pillow has no Raqm here, so Arabic and Bengali cannot be shaped")
    with tempfile.TemporaryDirectory(prefix="taqwa-hijri-fit.") as scratch:
        return run(opts, least, year, system_fonts(opts.get("fonts"), scratch))


def run(opts, least, year, sysdir):
    manrope = os.path.join(FONT_DIR, "manrope_semibold.ttf")
    noto_ar = os.path.join(FONT_DIR, "noto_sans_arabic_subset_v2_semibold.ttf")
    missing = missing_system_fonts(sysdir)
    if missing:
        print("no %s (fonts=<dir> holding the watch's own fonts, tools/watchface/get-system-fonts.sh, or start"
              " emulator-5558): Bengali's are the binding forms, so the run cannot pass without them" % ", ".join(missing))
        return 1
    # per language: [(font, size factor, rtl, weight)]
    drawn = {lang: [(manrope, 1.0, False, None)] for lang in ("ENGLISH", "FRENCH", "TURKISH", "INDONESIAN", "MALAY")}
    for lang in ("ARABIC", "URDU", "PERSIAN"):
        drawn[lang] = [(noto_ar, face_centre.ARABIC_HIJRI, True, None)]
    drawn["BENGALI"] = [(system_font(sysdir, "beng"), 1.0, False, 600)]
    drawn["HINDI"] = [(system_font(sysdir, "deva"), 1.0, False, 600)]
    english = face_english()
    unknown = [lang for lang in months() if lang not in drawn and lang not in english]
    if unknown:
        print("no rule for %s: say how the face draws its months (drawn, LANG_DIGITS), or list it in"
              " shared's FaceScript.IN_ENGLISH" % ", ".join(unknown))
        return 1
    for lang in english:
        print("%s: the phone writes its face words in English (FaceScript.IN_ENGLISH), so its months are"
              " ENGLISH's, measured as those" % lang)

    table = steps()
    print("Arch's Hijri steps (tools/face-centre.py ARCH_HIJRI_STEPS):")
    for most, size, box, bases in table:
        print("  %-15s %5.2f px  box x %d..%d, y %d..%d  baselines %s" % (
            "up to %d chars" % most if most else "longer", size, box[0], box[0] + box[2], box[1], box[1] + box[3],
            " and ".join("%.2f" % b for b in bases)))

    def step_for(n):
        return next(s for s in table if s[0] is None or n <= s[0])

    worst = {}
    failures = []
    count = 0
    for lang, names in months().items():
        if lang in english:
            continue
        for ds in LANG_DIGITS[lang]:
            dg = lambda v: "".join(DIGITS[ds][int(c)] for c in str(v))
            for name in names:
                for day in range(1, 31):
                    text = dg(day) + " " + name + (" " + dg(year) if year else "")
                    most, size, box, bases = step_for(len(text))
                    for (path, factor, rtl, weight), base in ((d, b) for d in drawn[lang] for b in bases):
                        w, c = measure(text, path, size * factor, base, rtl, weight)
                        count += 1
                        key = (most, size)
                        if key not in worst or c < worst[key][0]:
                            worst[key] = (c, text, os.path.basename(path), w, box[2])
                        if c < least or w > box[2] - 2:
                            failures.append("%s (%s, %d chars, %.1f px): %.1f px wide in a %d px box, %.1f px from the lit stroke" % (
                                text, os.path.basename(path), len(text), size * factor, w, box[2], c))
    print("%d dates drawn; the least room to the lit stroke in each step:" % count)
    for (most, size), (c, text, path, w, bw) in sorted(worst.items(), key=lambda kv: -kv[0][1]):
        print("  %5.2f px: %.1f px, %s (%s, %.1f px wide of %d)" % (size, c, text, path, w, bw))
    if failures:
        print("%d do not fit (min=%g px):" % (len(failures), least))
        for f in failures[:40]:
            print("  " + f)
        return 1
    print("every date fits: drawn whole, and %g px or more from the lit stroke" % least)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
