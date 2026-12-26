#!/usr/bin/env python3
"""Renders the website's share cards: one 1200 x 630 image per language, shown when a page of
taqwa.world is shared in WhatsApp, Telegram, X, Facebook or iMessage.

    python3 tools/site-og.py            # writes site/assets/og/<lang>.jpg for every language
    python3 tools/site-og.py ar ur      # only these
    python3 tools/site-og.py --ramadan  # the Ramadan pages' two, ramadan-<lang>.jpg and ramadan-hub-<lang>.jpg

Each card is that language's own hero, read from site/pages/<lang>/home.html, so a card never
says something the page does not: the headline, the lede and the light Prayer screenshot, laid
out right to left for Arabic, Urdu and Persian. Re-run it whenever a hero changes. The screenshot
is always the one the page's hero names, so a language whose page shows another language's
screenshot gets that one on its card too.

The Ramadan pages have two of their own: one for every city's page and one for the list of them. Their
words are the pages' own names (site/pages/<lang>/meta.json: ramadan_name, ramadan_hub_name and
ramadan_card_line), with no year in them, so the cards stand from one Ramadan to the next; the drawing is
the pages' crescent of thirty, in the app's paths and colours (CrescentSheet) as the generated document has
them, so _data/timetables.json must be there (./gradlew -p tools/timetables generate).

Needs Google Chrome (headless) and macOS's sips for the JPEG step. Manrope comes from the app's own
font files, inlined into the card, so it runs offline.
"""
import base64
import html
import json
import os
import re
import subprocess
import sys
import tempfile
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SITE = os.path.join(ROOT, "site")
OUT = os.path.join(SITE, "assets", "og")
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
FONTS = os.path.join(ROOT, "shared", "src", "commonMain", "composeResources", "font")
# The card's three Manrope weights, the app's own files.
MANROPE = {600: "Manrope-SemiBold.ttf", 700: "Manrope-Bold.ttf", 800: "Manrope-ExtraBold.ttf"}
LANGUAGES = ["en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi"]
WIDTH, HEIGHT = 1200, 630

# The app's mihrab mark, as on the site's hero tile.
MARK = (
    '<svg viewBox="0 0 1024 1024" fill="none"><g transform="translate(512 512) scale(0.78) '
    'translate(-512 -512)"><path d="M292 780V520c0-148 88-252 220-304 132 52 220 156 220 304v260" '
    'stroke="#16160F" stroke-width="88" stroke-linecap="round" stroke-linejoin="round"/>'
    '<circle cx="512" cy="392" r="46" fill="#E3A21C"/></g></svg>'
)

CARD = """<!doctype html>
<html lang="{lang}" dir="{dir}">
<head>
<meta charset="utf-8">
<style>
  {fonts}
  html, body {{ margin: 0; width: {w}px; height: {h}px; overflow: hidden; background: #FBFAF7; }}
  .card {{
    box-sizing: border-box; width: {w}px; height: {h}px; padding: 0 76px;
    display: flex; align-items: center; gap: 64px; color: #16160F;
    font-family: "Manrope", system-ui, -apple-system, sans-serif;
  }}
  .copy {{ flex: 1; display: flex; flex-direction: column; gap: 22px; }}
  .brand {{ display: flex; align-items: center; gap: 18px; }}
  .tile {{
    width: 84px; height: 84px; border-radius: 22px; background: #FFFFFF;
    border: 2px solid #E7E5DD; display: grid; place-items: center;
  }}
  .tile svg {{ width: 66px; height: 66px; }}
  .name {{ font-family: "Manrope", sans-serif; font-size: 44px; font-weight: 800; letter-spacing: -0.02em; }}
  h1 {{ margin: 0; font-size: 58px; line-height: 1.1; font-weight: 800; letter-spacing: -0.025em; text-wrap: balance; }}
  .lede {{ margin: 0; font-size: 27px; line-height: 1.42; color: #6F6E62; max-width: 30ch; }}
  .lede strong {{ color: #16160F; font-weight: 700; }}
  /* Shrunk to its own width and placed at the start of the column, so in Arabic and Urdu it
     lines up with the text on the right even though the address itself runs left to right. */
  .url {{ align-self: flex-start; font-family: "Manrope", sans-serif; font-size: 25px; font-weight: 700; color: #B5820B; margin-top: 6px; }}
  .phone {{ flex: none; width: 292px; height: {h}px; position: relative; }}
  .phone img {{
    position: absolute; top: 62px; inset-inline-start: 0; width: 292px;
    border-radius: 34px; border: 2px solid #E7E5DD; box-shadow: 0 26px 60px rgba(22, 22, 15, 0.12);
  }}
  /* Arabic, Urdu, Persian, Bengali and Hindi take the site's own face for those scripts, without
     Latin tracking. */
  html[lang="ar"] .copy, html[lang="ur"] .copy, html[lang="fa"] .copy, html[lang="bn"] .copy, html[lang="hi"] .copy {{
    font-family: system-ui, -apple-system, "Segoe UI", "Noto Naskh Arabic", sans-serif;
  }}
  html[lang="ar"] h1, html[lang="ur"] h1, html[lang="fa"] h1, html[lang="bn"] h1, html[lang="hi"] h1 {{ letter-spacing: 0; line-height: 1.3; }}
  html[lang="ur"] h1 {{ font-size: 54px; line-height: 1.5; }}
  html[lang="ur"] .lede {{ line-height: 1.8; }}
</style>
</head>
<body>
  <div class="card">
    <div class="copy">
      <div class="brand"><div class="tile">{mark}</div><span class="name" lang="en" dir="ltr">Taqwa</span></div>
      <h1>{h1}</h1>
      <p class="lede">{lede}</p>
      <div class="url" lang="en" dir="ltr">taqwa.world</div>
    </div>
    {picture}
  </div>
</body>
</html>
"""

PHONE = '<div class="phone"><img src="{shot}" alt=""></div>'
# The crescent of thirty, in the document's paths and colours, never mirrored.
CRESCENT = (
    '<svg style="flex: none; height: 470px" viewBox="{left:g} {top:g} {width:g} {height:g}">'
    '<path d="{moon}" fill="{moon_colour}"/><path d="{thirty}" fill="{thirty_colour}"/></svg>'
)
# The Ramadan cards by file name: the key of the headline.
RAMADAN = {"ramadan": "ramadan_name", "ramadan-hub": "ramadan_hub_name"}


def font_faces() -> str:
    """Manrope's three weights as @font-face rules, each file inlined, so the card needs no network."""
    rules = []
    for weight, name in MANROPE.items():
        with open(os.path.join(FONTS, name), "rb") as f:
            data = base64.b64encode(f.read()).decode("ascii")
        rules.append(f'@font-face {{ font-family: "Manrope"; font-weight: {weight}; font-display: block; '
                     f'src: url(data:font/ttf;base64,{data}) format("truetype"); }}')
    return "\n  ".join(rules)


def hero(lang: str) -> dict:
    """The headline, the lede (keeping only its <strong>) and the light hero screenshot."""
    with open(os.path.join(SITE, "pages", lang, "home.html"), encoding="utf-8") as f:
        page = f.read()
    section = re.search(r'<section class="wrap hero">(.*?)</section>', page, re.S).group(1)
    h1 = html.unescape(re.sub(r"<[^>]+>", "", re.search(r"<h1[^>]*>(.*?)</h1>", section, re.S).group(1))).strip()
    lede = re.search(r'<p class="lede">(.*?)</p>', section, re.S).group(1)
    lede = re.sub(r"<(?!/?strong>)[^>]+>", "", lede).strip()
    shot = re.search(r'<img src="\{root\}(assets/img/[\w.-]+)"', section).group(1)
    return {"h1": html.escape(h1), "lede": lede, "shot": os.path.join(SITE, shot)}


def crescent() -> str:
    """The Ramadan pages' drawing, from the document the site is built from."""
    with open(os.path.join(ROOT, "_data", "timetables.json"), encoding="utf-8") as f:
        sheet = json.load(f)["ramadan"]["sheet"]
    n = sheet["numbers"]
    return CRESCENT.format(
        left=n["moon-left"], top=n["moon-top"], width=n["moon-right"] - n["moon-left"], height=n["moon-foot"] - n["moon-top"],
        moon=sheet["moon"], thirty=sheet["thirty"], moon_colour=sheet["colours"]["moon"], thirty_colour=sheet["colours"]["thirty"],
    )


def render(lang: str, kind: str = "") -> str:
    """The language's card, or its Ramadan card of the `kind` RAMADAN names."""
    with open(os.path.join(SITE, "pages", lang, "meta.json"), encoding="utf-8") as f:
        meta = json.load(f)
    if kind:
        words = meta["timetable"]
        h1, lede = html.escape(words[RAMADAN[kind]]), html.escape(words["ramadan_card_line"])
        picture = crescent()
    else:
        parts = hero(lang)
        h1, lede, picture = parts["h1"], parts["lede"], PHONE.format(shot="file://" + parts["shot"])
    card = CARD.format(lang=lang, dir=meta["dir"], w=WIDTH, h=HEIGHT, mark=MARK, fonts=font_faces(), h1=h1, lede=lede, picture=picture)
    work = tempfile.mkdtemp(prefix=f"og-{lang}-")
    page = os.path.join(work, "card.html")
    png = os.path.join(work, "card.png")
    with open(page, "w", encoding="utf-8") as f:
        f.write(card)
    # Headless Chrome writes the screenshot and then, on macOS, often fails to exit: wait for the
    # file, give it a moment to finish writing, then stop it.
    chrome = subprocess.Popen(
        [CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1",
         "--allow-file-access-from-files", "--virtual-time-budget=6000",
         f"--window-size={WIDTH},{HEIGHT}", f"--screenshot={png}", "file://" + page],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )
    for _ in range(120):
        if os.path.exists(png) and os.path.getsize(png) > 0:
            time.sleep(1)
            break
        time.sleep(0.25)
    chrome.kill()
    if not os.path.exists(png):
        sys.exit(f"{lang}: Chrome wrote no screenshot")
    os.makedirs(OUT, exist_ok=True)
    jpg = os.path.join(OUT, f"{kind}-{lang}.jpg" if kind else f"{lang}.jpg")
    subprocess.run(["sips", "-s", "format", "jpeg", "-s", "formatOptions", "86", png, "--out", jpg],
                   check=True, stdout=subprocess.DEVNULL)
    return jpg


if __name__ == "__main__":
    wanted = [arg for arg in sys.argv[1:] if arg != "--ramadan"] or LANGUAGES
    for lang in wanted:
        for kind in RAMADAN if "--ramadan" in sys.argv else ("",):
            path = render(lang, kind)
            print(f"{lang}: {os.path.relpath(path, ROOT)} ({os.path.getsize(path) // 1024} KB)")
