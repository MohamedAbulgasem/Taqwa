#!/usr/bin/env python3
"""Builds taqwa.world into _site/.

Ten languages from one set of templates. Each language is a directory under site/pages/<lang>/
holding a meta.json (titles, labels, direction, the policy file it uses) and the page bodies
(home.html, support.html); the privacy page is rendered from the Markdown policy at the
repository root (PRIVACY.md, PRIVACY.<lang>.md — the same text the app's About link and GitHub
show). Every page is wrapped in site/templates/base.html with that language's header and footer,
English lives at the root and every other language under /<lang>/, and every page links to its
twin in every other language through the language picker and the hreflang alternates.

The prayer-time pages (a page per city and language, an index per language, and a section at
the bottom of every home page) are rendered by site/timetables.py from the document
tools/timetables writes with the app's own prayer-time engine; see that module.

Where the app can be had lives in site/stores.json, read by site/stores.py: a store is live once
its address is set, and then its official badge replaces the "coming" line in every home page's
hero and in the city pages' app places, and — for the App Store — Safari's Smart App Banner
appears on every page. Going live is that one edit and a push.

It also writes sitemap.xml (every page with its language alternates), robots.txt, and the
404.html GitHub Pages serves for any address it has nothing for; each language's home page
carries JSON-LD for the app, and every page a share card from site/assets/og/ (drawn by
tools/site-og.py). The download links under /get/ (one per channel in site/campaigns.json, see
site/campaigns.py) are pages of their own, in English, kept out of the sitemap and the search
indexes.

Manrope, the app's typeface, is served from taqwa.world itself: the build copies the app's own
font files (FONTS) and their licence into assets/fonts/, beside the site's own Bold, and --check
fails on any page that loads anything from another host.

    ./gradlew -p tools/timetables generate   # writes _data/timetables.json (JDK 21)
    python3 site/build.py                    # writes _site/ next to the repo root
    python3 site/build.py --check            # builds, then fails on dangling links, missing
                                             # assets, broken structured data, a sitemap that
                                             # disagrees, a timetable page that is incomplete,
                                             # or a page its Content-Security-Policy would break

Needs the `markdown` package (pip install markdown); the Pages workflow installs it.
"""
import base64
import functools
import hashlib
import html
import json
import os
import posixpath
import re
import shutil
import sys
import unicodedata
import xml.etree.ElementTree as ET

import markdown

import campaigns
import timetables
from stores import CAMPAIGNS, GOOGLE_PLAY_BADGES, STORES, block as store_block, app_banner

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SITE = os.path.join(ROOT, "site")
OUT = os.path.join(ROOT, "_site")
ORIGIN = "https://taqwa.world"

SKIP = {"build.py", "timetables.py", "test_timetables.py", "stores.py", "cities.tsv", "stores.json", "campaigns.py",
        "campaigns.json", "test_campaigns.py", "test_csp.py", "test_build.py", "templates", "pages", "README.md", "__pycache__"}

# The order the picker lists them in: English first, then the app's own order (UiLanguage.kt).
LANGUAGE_ORDER = ["en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi"]

# Output directory per page, relative to the language root ("" is the language's home).
PAGE_DIRS = {"home": "", "support": "support/", "privacy": "privacy/"}

# Every page written, as (directory, {language: twin directory}, x-default directory): the
# sitemap is written from this, so it can only list pages that exist, with the alternates the
# pages themselves carry.
SITEMAP = []

# Whether any city has a prayer-time page. While none does (site/cities.tsv holds every row), the
# section is not built at all: no index, no header or footer link, no home-page strip.
PRAYER_TIMES_LIVE = True

# The hero's stores block (site/stores.py) and the privacy section's Exodus row go where the home
# page's markup marks them.
STORES_MARKER = "<!-- stores -->"
EXODUS_MARKER = "<!-- exodus -->"

# A home page's link to the "How Taqwa checks" page (the credits row). That page is built only while
# a city has a page (timetables.Timetables.build), so with every city held the link keeps its words
# and loses its address rather than point at nothing.
CHECKS_LINK = re.compile(r'<a href="\{prayer_times\}' + re.escape(timetables.CHECKS_PAGE_SLUG) + r'/">(.*?)</a>')


def exodus_row(cfg: dict) -> str:
    """The privacy section's pointer to Exodus Privacy's independent report, once there is one."""
    words = cfg["stores"]
    link = f'<a href="{STORES["exodus"]}">{html.escape(words["exodus_link"], quote=False)}</a>'
    return (f'<div class="row"><b>{html.escape(words["exodus_title"], quote=False)}</b>'
            f'<span>{html.escape(words["exodus_body"], quote=False).replace("{link}", link)}</span></div>')


def load_languages() -> dict:
    langs = {}
    for lang in LANGUAGE_ORDER:
        path = os.path.join(SITE, "pages", lang, "meta.json")
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as f:
            cfg = json.load(f)
        cfg["prefix"] = "" if lang == "en" else f"{lang}/"
        langs[lang] = cfg
    return langs


# Manrope, from the app's own resources rather than a copy beside the site's, with the OFL licence
# the app ships with them (docs/licences), which travels with the files. The site's four weights
# are the four it loaded from Google Fonts before it served its own (400, 600, 700 and 800), so
# the pages look as they did: Regular, SemiBold and ExtraBold are the app's files, and Bold, which
# the app does not bundle, is the site's own copy in site/assets/fonts/ (copied with the rest of
# the site), taken from the same Google Fonts release (Version 4.504). The app's Light is not
# served: the site never had it, and its few 300 rules have always drawn in Regular.
FONT_DIR = os.path.join(ROOT, "shared", "src", "commonMain", "composeResources", "font")
FONTS = ("Manrope-Regular.ttf", "Manrope-SemiBold.ttf", "Manrope-ExtraBold.ttf")
FONT_LICENCE = os.path.join(ROOT, "docs", "licences", "OFL-1.1-Manrope.txt")


def copy_static() -> None:
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    os.makedirs(OUT)
    for name in os.listdir(SITE):
        if name in SKIP or name.startswith("."):
            continue
        src = os.path.join(SITE, name)
        dst = os.path.join(OUT, name)
        if os.path.isdir(src):
            shutil.copytree(src, dst, ignore=shutil.ignore_patterns("__pycache__", ".*"))
        else:
            shutil.copy2(src, dst)
    fonts = os.path.join(OUT, "assets", "fonts")
    os.makedirs(fonts, exist_ok=True)  # site/assets/fonts/ (Bold) was copied in above
    for path in [os.path.join(FONT_DIR, name) for name in FONTS] + [FONT_LICENCE]:
        shutil.copy2(path, fonts)


def render_markdown(path: str) -> str:
    """A policy file as prose: the H1 is the page title, the italic line the meta line."""
    with open(path, encoding="utf-8") as f:
        text = f.read()
    title_match = re.match(r"# (.+)\n", text)
    title = title_match.group(1).strip() if title_match else ""
    text = text[title_match.end():] if title_match else text
    meta = ""
    meta_match = re.match(r"\s*_(.+?)_\s*\n", text)
    if meta_match:
        meta = meta_match.group(1).strip()
        text = text[meta_match.end():]
    body = markdown.markdown(text, extensions=["smarty"])
    # Bare domains and addresses in the policy become links; the file stays plain text for GitHub.
    # A GitHub address ends on a letter, digit, slash, hash, equals sign, hyphen or underscore, and
    # a mail address on a letter, digit or underscore: the full stop, comma or question mark that
    # ends the sentence stays outside the link.
    body = re.sub(
        r"(?<![\w/@\"'])((?:github\.com|docs\.github\.com)/(?:[\w./#?=-]*[\w/#=-]))",
        lambda m: f'<a href="https://{m.group(1)}">{m.group(1)}</a>',
        body,
    )
    body = re.sub(
        r"(?<![\w/\"'])([\w.+-]+@[\w-]+\.[\w.]*\w)",
        lambda m: f'<a href="mailto:{m.group(1)}">{m.group(1)}</a>',
        body,
    )
    page = f"<h1>{html.escape(title)}</h1>\n"
    if meta:
        page += f'<p class="meta">{html.escape(meta)}</p>\n'
    return f'<main class="wrap prose">\n{page}{body}\n</main>\n'


def punctuated_links(doc: str) -> list:
    """The external addresses in a page that end in a full stop, comma, semicolon or colon: the
    mark that closed a sentence was taken into the link, and it opens another address."""
    return [ref for ref in re.findall(r'href="((?:https?://|mailto:)[^"]*)"', doc) if ref[-1] in ".,;:"]


EMAIL_LINK = re.compile(r'<a href="mailto:[^"]*"[^>]*>[^<]*</a>')
EMAIL_OFF, EMAIL_ON = "<!--email_off-->", "<!--/email_off-->"


def shield_emails(doc: str) -> str:
    """Wrap every mailto link in Cloudflare's opt-out comments. The domain's DNS sits on
    Cloudflare, and any request that reaches its proxy edge gets "Email Address Obfuscation"
    applied: the address is swapped for "[email protected]" plus a script that undoes it, and a
    reader whose script never ran sees the placeholder. The comments tell the edge to leave the
    address alone, so the page reads the same whichever way it arrives."""
    return EMAIL_LINK.sub(lambda m: f"{EMAIL_OFF}{m.group(0)}{EMAIL_ON}", doc)


def unshielded_emails(doc: str) -> list:
    """Addresses that would still be obfuscated: any that sit outside an email_off block."""
    outside = re.sub(re.escape(EMAIL_OFF) + r".*?" + re.escape(EMAIL_ON), "", doc, flags=re.S)
    return re.findall(r"[\w.+-]+@[\w-]+\.[\w.]+", outside)


def page_body(langs: dict, lang: str, page: str) -> str:
    if page == "privacy":
        return render_markdown(os.path.join(ROOT, langs[lang]["policy_file"]))
    with open(os.path.join(SITE, "pages", lang, f"{page}.html"), encoding="utf-8") as f:
        return f.read()


# What the structured data says about the app. It is the same on every language's home page
# apart from the description and the screenshot. No rating is claimed: Google shows stars only
# from real reviews, and an invented one is a manual-penalty offence.
APP = {
    "operatingSystem": "Android 8.0 or later, iOS 16 or later",
    "applicationCategory": "LifestyleApplication",
    "offers": {"@type": "Offer", "price": "0", "priceCurrency": "USD"},
    "isAccessibleForFree": True,
    "license": "https://www.gnu.org/licenses/gpl-3.0.html",
    "image": f"{ORIGIN}/assets/icon-512.png",
    "author": {"@type": "Person", "name": "Mohamed Abulgasem", "url": "https://mohamedabulgasem.github.io/"},
    "sameAs": ["https://github.com/MohamedAbulgasem/Taqwa"],
}


def json_ld(data: dict) -> str:
    text = json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    text = text.replace("</", "<\\/")  # a literal "</" would close the script element early
    return f'  <script type="application/ld+json">{text}</script>\n'


def structured_data(langs: dict, lang: str, page: str, raw_body: str) -> str:
    """JSON-LD for a language's home page: the app, and on the root page the site as well, so a
    search result can name the site "Taqwa" and tell it apart from the other apps of that name."""
    if page != "home":
        return ""
    cfg = langs[lang]
    app = {
        "@type": "MobileApplication",
        "@id": f"{ORIGIN}/#app",
        "name": "Taqwa",
        "description": cfg["pages"]["home"]["description"],
        "url": f"{ORIGIN}/{cfg['prefix']}",
        "inLanguage": list(langs),
        **APP,
    }
    if cfg["brand"] != "Taqwa":
        app["alternateName"] = cfg["brand"]
    # Each store the app is live in (site/stores.json): where to get it, and the same app's listing.
    live = [address for address in (STORES["app_store"], STORES["google_play"]) if address]
    if live:
        app["downloadUrl"] = live if len(live) > 1 else live[0]
        app["sameAs"] = APP["sameAs"] + live
    shot = re.search(r'<section class="wrap hero">.*?<img src="\{root\}(assets/img/[\w.-]+)"', raw_body, re.S)
    if shot:
        app["screenshot"] = f"{ORIGIN}/{shot.group(1)}"
    graph = [app]
    if lang == "en":
        graph.insert(0, {
            "@type": "WebSite",
            "@id": f"{ORIGIN}/#website",
            "name": "Taqwa",
            "alternateName": ["taqwa.world", "Taqwa app"],
            "url": f"{ORIGIN}/",
            "inLanguage": list(langs),
        })
    return json_ld({"@context": "https://schema.org", "@graph": graph})


def labels(cfg: dict) -> dict:
    """The header and footer words of one language."""
    words = {key: cfg[key] for key in ("brand_label", "nav_label", "footer_label", "nav_privacy",
                                        "nav_support", "languages_label", "copyright")}
    words["nav_prayer_times"] = cfg["timetable"]["nav"]
    return words


def render(template: str, values: dict) -> str:
    """Fills the template. The body goes in last, so nothing inside it is read as a placeholder."""
    values = {**values, **prayer_times_links(values)}
    out = template
    for key, value in values.items():
        if key != "body":
            out = out.replace("{" + key + "}", value)
    return shield_emails(out.replace("{body}", values["body"]))


def script_hash(script: str) -> str:
    """The CSP source of one inline script: sha256 of the exact text between its tags."""
    return "sha256-" + base64.b64encode(hashlib.sha256(script.encode("utf-8")).digest()).decode()


def csp(inline_script_hash: str = "") -> str:
    """The Content-Security-Policy every page carries as a meta tag (GitHub Pages sends no headers).
    Nothing loads from another host; scripts are the site's own file, plus, on a /get/ page, its one
    inline script by hash. Style attributes are inline on the home pages, so style-src allows them;
    no script may be inline, and none may be evaluated. frame-ancestors, report-uri and sandbox are
    ignored in a meta tag, so none is written: clickjacking protection needs a response header."""
    scripts = "'self'" + (f" '{inline_script_hash}'" if inline_script_hash else "")
    return (f"default-src 'none'; script-src {scripts}; style-src 'self' 'unsafe-inline'; img-src 'self'; "
            "font-src 'self'; base-uri 'none'; form-action 'none'; object-src 'none'; upgrade-insecure-requests")


def check_csp(doc: str) -> list:
    """What --check asks of one page's policy and of the page: one policy tag straight after the
    charset; no script source that lets a script in from outside, or evaluate text; no inline script
    but the data blocks and, on a /get/ page, one whose hash its own policy names; no event-handler
    attribute or javascript: address, which the policy blocks; and, by house rule, no style element
    (styles live in style.css, so that 'unsafe-inline' can be dropped from style-src one day)."""
    found = []
    policies = re.findall(r'<meta http-equiv="Content-Security-Policy" content="([^"]*)">', doc)
    if len(policies) != 1:
        found.append(f"csp: {len(policies)} policy tags, not one")
    elif not re.search(r'<meta charset="utf-8">\s*<meta http-equiv="Content-Security-Policy"', doc):
        found.append("csp: the policy tag does not follow the charset")
    allowed = {}
    for policy in policies[:1]:
        allowed = {d.split()[0]: d.split()[1:] for d in (part.strip() for part in policy.split(";")) if d}
        for source in allowed.get("script-src", []):
            if source in ("'unsafe-inline'", "'unsafe-eval'", "*", "https:", "http:", "data:", "blob:"):
                found.append(f"csp: script-src allows {source}")
    for attrs, text in re.findall(r"<script\b([^>]*)>(.*?)</script>", doc, re.S | re.I):
        if (re.search(r"(?:^|\s)src\s*=", attrs, re.I)
                or re.search(r"(?:^|\s)type\s*=\s*[\"']?application/(?:ld\+)?json\b", attrs, re.I)):
            continue
        if f"'{script_hash(text)}'" not in allowed.get("script-src", []):
            found.append("csp: an inline script the policy does not name by hash")
    if re.search(r"<[a-zA-Z][^>]*\son[a-z]+\s*=", doc, re.I):
        found.append("csp: an inline event handler")
    if re.search(r"<style\b", doc, re.I):
        found.append("csp: a style element")
    if re.search(r"(?:href|src|action)\s*=\s*[\"']?\s*javascript:", doc, re.I):
        found.append("csp: a javascript: address")
    return found


def prayer_times_links(values: dict) -> dict:
    """The header and footer links to the prayer-time pages, or nothing while no city is live."""
    if not PRAYER_TIMES_LIVE:
        return {"prayer_times_nav": "", "prayer_times_footer": ""}
    href, name = values["prayer_times"], values["nav_prayer_times"]
    return {
        "prayer_times_nav": f'<a href="{href}"{values["prayer_times_current"]}>{name}</a>\n    ',
        "prayer_times_footer": f'<a href="{href}">{name}</a>\n    ',
    }


def rel(from_dir: str, to_dir: str) -> str:
    """A link from the page in site directory `from_dir` to the one in `to_dir` ("" is the root)."""
    path = posixpath.relpath(to_dir.rstrip("/") or ".", from_dir.rstrip("/") or ".")
    return "./" if path == "." else path + "/"


@functools.lru_cache(maxsize=None)
def asset_versions() -> dict:
    """A fingerprint of the stylesheet and the page script, put in the query string of every URL
    that loads them. GitHub Pages lets browsers keep a file ten minutes, and without it a reader
    who opened the site just before a deploy got the new pages with the old stylesheet: every
    new component unstyled. A changed file now has a new address, so no page can meet an old copy."""
    def fingerprint(name: str) -> str:
        with open(os.path.join(SITE, "assets", name), "rb") as f:
            return hashlib.sha256(f.read()).hexdigest()[:10]
    return {"style_version": fingerprint("style.css"), "script_version": fingerprint("timetable.js")}


def page_links(cfg: dict, out_dir: str) -> dict:
    """The links every page carries, relative to it: the site root for assets, and this
    language's home, privacy, support and prayer-times pages."""
    prefix = cfg["prefix"]
    return {
        "root": "../" * out_dir.count("/"),
        "home": rel(out_dir, prefix),
        "privacy": rel(out_dir, prefix + "privacy/"),
        "support": rel(out_dir, prefix + "support/"),
        "prayer_times": rel(out_dir, prefix + timetables.SECTION),
    }


def picker_name(cfg: dict) -> str:
    """A language's name in the language row: its full own name, and where CLDR gives a shorter own
    name (Bahasa Indonesia and Bahasa Melayu are Indonesia and Melayu there) that one too, which a phone
    shows in its place (style.css)."""
    if "endonym_short" not in cfg:
        return cfg["endonym"]
    return f'<span class="long">{cfg["endonym"]}</span><span class="short">{cfg["endonym_short"]}</span>'


def write_page(langs: dict, lang: str, template: str, *, out_dir: str, meta: dict, body: str,
               twins: dict, picker: dict, current: str = "", head: str = "") -> None:
    """One page of the site. `twins` maps each language that has this page to its directory
    (the hreflang alternates and the sitemap entry); `picker` maps every language to where its
    name in the language row leads: the twin where there is one, else that language's nearest
    page. `current` names the header link to mark ("privacy", "support", "prayer_times")."""
    cfg = langs[lang]
    links = page_links(cfg, out_dir)
    entries = []
    for other, other_cfg in langs.items():
        if other == lang:
            entries.append(f'<span aria-current="true" lang="{other}">{picker_name(other_cfg)}</span>')
        else:
            entries.append(f'<a href="{rel(out_dir, picker[other])}" lang="{other}" hreflang="{other}">{picker_name(other_cfg)}</a>')
    x_default = twins.get("en", out_dir)
    alternates = "\n".join(
        f'  <link rel="alternate" hreflang="{other}" href="{ORIGIN}/{twins[other]}">' for other in langs if other in twins
    ) + f'\n  <link rel="alternate" hreflang="x-default" href="{ORIGIN}/{x_default}">'
    canonical = f"{ORIGIN}/{out_dir}"
    for key, value in {**links, **asset_versions()}.items():
        body = body.replace("{" + key + "}", value)
    values = {
        "lang": lang,
        "dir": cfg["dir"],
        "title": html.escape(meta["title"], quote=False),
        "og_title": html.escape(meta["og_title"]),
        "description": html.escape(meta["description"]),
        "og_locale": cfg["og_locale"],
        "og_image": f"{ORIGIN}/assets/og/{lang}.jpg",
        "canonical": canonical,
        "link_tags": f'  <link rel="canonical" href="{canonical}">\n{alternates}',
        "app_banner": app_banner(),
        "csp": csp(),
        "robots": "",
        "structured_data": head,
        "language_links": "\n    ".join(entries),
        "privacy_current": ' aria-current="page"' if current == "privacy" else "",
        "support_current": ' aria-current="page"' if current == "support" else "",
        "prayer_times_current": ' aria-current="page"' if current == "prayer_times" else "",
        **labels(cfg),
        **links,
        **asset_versions(),
        "body": body,
    }
    target = os.path.join(OUT, out_dir)
    os.makedirs(target, exist_ok=True)
    with open(os.path.join(target, "index.html"), "w", encoding="utf-8") as f:
        f.write(render(template, values))
    SITEMAP.append((out_dir, twins, x_default))


def build_page(langs: dict, lang: str, page: str, template: str, data: timetables.Timetables) -> None:
    cfg = langs[lang]
    twins = {other: langs[other]["prefix"] + PAGE_DIRS[page] for other in langs}
    raw_body = page_body(langs, lang, page)
    body = raw_body
    if page == "home":
        body = body.replace(timetables.HOME_MARKER, data.home_section(lang))
        body = body.replace(STORES_MARKER, store_block(cfg, lang, beta_anchor='id="beta"' in body, channel=campaigns.HOME))
        row = exodus_row(cfg) if STORES["exodus"] else ""
        body = re.sub(r"\n[ \t]*" + re.escape(EXODUS_MARKER), lambda m: ("\n        " + row) if row else "", body)
        if not data.cities:
            body = CHECKS_LINK.sub(r"\1", body)
    write_page(
        langs, lang, template,
        out_dir=twins[lang], meta=cfg["pages"][page], body=body, twins=twins, picker=twins,
        current=page if page in ("privacy", "support") else "",
        head=structured_data(langs, lang, page, raw_body),
    )


NOT_FOUND = """<main class="wrap prose">
  <h1>Page not found</h1>
  <p class="meta">There is no page at this address on taqwa.world.</p>
  <p>The link may be mistyped, or the page may have moved. The <a href="/">home page</a> has everything, and the list above has it in every language.</p>
</main>
"""


def build_404(langs: dict, template: str) -> None:
    """GitHub Pages answers every address it has nothing for with /404.html, at any depth, so
    every link here is absolute from the site root. It asks not to be indexed."""
    cfg = langs["en"]
    picker = [f'<a href="/{c["prefix"]}" lang="{lang}" hreflang="{lang}">{picker_name(c)}</a>' for lang, c in langs.items()]
    values = {
        "lang": "en",
        "dir": "ltr",
        "title": "Page not found · Taqwa",
        "og_title": "Taqwa",
        "description": "There is no page at this address on taqwa.world.",
        "og_locale": cfg["og_locale"],
        "og_image": f"{ORIGIN}/assets/og/en.jpg",
        "canonical": f"{ORIGIN}/",
        "link_tags": "",
        "app_banner": app_banner(),
        "csp": csp(),
        "robots": '  <meta name="robots" content="noindex">\n',
        "structured_data": "",
        "language_links": "\n    ".join(picker),
        "privacy_current": "",
        "support_current": "",
        "prayer_times_current": "",
        **labels(cfg),
        **asset_versions(),
        "root": "/",
        "home": "/",
        "privacy": "/privacy/",
        "support": "/support/",
        "prayer_times": f"/{timetables.SECTION}",
        "body": NOT_FOUND,
    }
    with open(os.path.join(OUT, "404.html"), "w", encoding="utf-8") as f:
        f.write(render(template, values))


GET_DIR = "get/"
GET_BODY = """<main class="wrap get">
  <div class="icon-tile" aria-hidden="true">{mark}</div>
  <h1>Taqwa</h1>
  <p class="lede">Prayer times, Qibla and the Quran. <span>Free forever, with no ads and no account.</span></p>
  {stores}
  <a class="more" href="{home}">More on taqwa.world</a>
</main>"""


def get_dir(channel) -> str:
    """Where a channel's download link lives: /get/<channel>/, and /get/ itself for no channel."""
    return GET_DIR + (f"{channel}/" if channel else "")


def build_get_pages(langs: dict) -> None:
    """taqwa.world/get/ and one page per channel in site/campaigns.json (site/campaigns.py): the
    address on a poster, in a post or in a bio. A phone goes straight on to its store with the
    channel's tags (the page's one script, in the head, before anything is drawn); a computer, or
    a phone whose store the app is not in, sees the app's name, one line, the stores block in
    English (the same badges as everywhere else, tagged for this channel) and the way home. The
    badges are plain markup, so with script off a phone gets them too and a tap still reaches the
    store with the tags.

    Each page is small: its head, that script and the badges, on the site's own stylesheet; no
    header, footer or language row, no analytics, no cookie, nothing stored. It asks not to be indexed and stays out
    of the sitemap and the hreflang sets: it is a way in, not a page to find. Its share card is the
    home page's, so a link pasted into a chat previews as Taqwa."""
    cfg = langs["en"]
    home = cfg["pages"]["home"]
    with open(os.path.join(SITE, "templates", "get.html"), encoding="utf-8") as f:
        template = f.read()
    for channel in (None, *CAMPAIGNS):
        out_dir = get_dir(channel)
        links = page_links(cfg, out_dir)
        redirect = campaigns.redirect_script(campaigns.links(STORES, CAMPAIGNS, channel))
        values = {
            "title": "Get Taqwa",
            "description": html.escape(home["description"]),
            "og_title": html.escape(home["og_title"]),
            "url": f"{ORIGIN}/{out_dir}",
            "og_image": f"{ORIGIN}/assets/og/en.jpg",
            "app_banner": app_banner(),
            "redirect": redirect,
            # The text between the tags in get.html: a newline, the script, a newline and two spaces.
            "csp": csp(script_hash("\n" + redirect + "\n  ")),
            **asset_versions(),
            "root": links["root"],
            "body": GET_BODY.replace("{mark}", timetables.MIHRAB_LIT).replace("{home}", links["home"])
                            .replace("{stores}", store_block(cfg, "en", beta_anchor=False, channel=channel))
                            .replace("{root}", links["root"]),
        }
        page = template
        for key, value in values.items():
            page = page.replace("{" + key + "}", value)
        os.makedirs(os.path.join(OUT, out_dir), exist_ok=True)
        with open(os.path.join(OUT, out_dir, "index.html"), "w", encoding="utf-8") as f:
            f.write(page)


def check_get_pages() -> list:
    """What --check asks of the download links: a page for /get/ and for every channel, each
    asking not to be indexed, in no hreflang set and not in the sitemap, and sending each kind of
    phone, and the badges, to exactly that channel's store links."""
    found = []
    with open(os.path.join(OUT, "sitemap.xml"), encoding="utf-8") as f:
        sitemap = f.read()
    for channel in (None, *CAMPAIGNS):
        out_dir = get_dir(channel)
        path = os.path.join(OUT, out_dir, "index.html")
        if not os.path.exists(path):
            found.append(f"get: no page for {out_dir}")
            continue
        with open(path, encoding="utf-8") as f:
            doc = f.read()
        if '<meta name="robots" content="noindex">' not in doc:
            found.append(f"get: {out_dir} is not marked noindex")
        if "hreflang" in doc or f"{ORIGIN}/{out_dir}<" in sitemap:
            found.append(f"get: {out_dir} is in an hreflang set or the sitemap")
        to = campaigns.links(STORES, CAMPAIGNS, channel)
        if campaigns.redirect_script(to) not in doc:
            found.append(f"get: {out_dir} does not send phones to {channel or 'the bare'} store links")
        badges = [html.unescape(href) for href in re.findall(r'<a class="badge" href="([^"]*)"', doc)]
        wanted = [to[store] for store in ("google_play", "app_store") if to[store]]
        if badges != wanted:
            found.append(f"get: {out_dir} badges lead to {badges}, not {wanted}")
    return found


def write_sitemap() -> None:
    """Every page written, each listing its twins in the other languages: the same alternates the
    pages carry in their heads. No lastmod: Google only trusts one that is exact, and the build
    has no honest date to give."""
    lines = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">',
    ]
    for out_dir, twins, x_default in SITEMAP:
        lines.append("  <url>")
        lines.append(f"    <loc>{ORIGIN}/{out_dir}</loc>")
        for other in LANGUAGE_ORDER:
            if other in twins:
                lines.append(f'    <xhtml:link rel="alternate" hreflang="{other}" href="{ORIGIN}/{twins[other]}"/>')
        lines.append(f'    <xhtml:link rel="alternate" hreflang="x-default" href="{ORIGIN}/{x_default}"/>')
        lines.append("  </url>")
    lines.append("</urlset>")
    with open(os.path.join(OUT, "sitemap.xml"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def write_robots() -> None:
    with open(os.path.join(OUT, "robots.txt"), encoding="utf-8", mode="w") as f:
        f.write(f"User-agent: *\nAllow: /\n\nSitemap: {ORIGIN}/sitemap.xml\n")


# The link relations that make a browser fetch or connect to their address as the page loads; a
# canonical or alternate link only names one.
LOADING_RELS = {"stylesheet", "preconnect", "dns-prefetch", "preload", "modulepreload", "prefetch", "icon",
                "apple-touch-icon", "manifest"}


def third_party_loads(doc: str) -> list:
    """Every address on another host that a page (or a stylesheet, `doc` being its text) makes
    the browser load: a stylesheet, script, image, font or frame, or a connection opened ahead.
    The site promises no tracking, and anything fetched from elsewhere tells that host who read
    which page; links a reader follows are theirs to choose and are not counted."""
    found = []
    for tag in re.findall(r"<(?:link|script|img|source|iframe|video|audio|embed|object)\b[^>]*>", doc):
        rel = re.search(r'\brel="([^"]*)"', tag)
        if tag.startswith("<link") and not (rel and set(rel.group(1).split()) & LOADING_RELS):
            continue
        for value in re.findall(r'\b(?:href|src|srcset|data)="([^"]*)"', tag):
            found += [ref for ref in (c.strip().split(" ")[0] for c in value.split(",")) if ref]
    found += re.findall(r"url\(\s*[\"']?([^\"')\s]+)", doc)
    found += re.findall(r"@import\s+[\"']([^\"']+)", doc)
    return [ref for ref in found if re.match(r"(https?:)?//", ref) and not ref.startswith(ORIGIN + "/")]


def check_site(data: timetables.Timetables) -> int:
    """Fails the build on: a relative or root-relative href/src that points at nothing, a
    template placeholder left in a page, an address Cloudflare would rewrite, an image of this
    site named by absolute address that does not exist, structured data that is not valid JSON,
    a sitemap that disagrees with the pages built, an hreflang alternate the other page does not
    return, a timetable page that is not whole (see timetables.check_page), a download link
    under /get/ that is missing, indexable or tagged for another channel (check_get_pages), and a
    page or the stylesheet loading anything from another host or a font that is not there; then the
    watch card, section and answer in every language, a compass answer that does not name the Qibla
    screen's compass line in the app's words (check_compass_answer), a Malay page naming the Quran's
    transliteration (check_malay_words), a language of the app without the home and privacy
    pages its About links open (check_app_languages), a language whose pages lack Google Play's
    badge in its own words (check_store_badges), and a language row that does not name every
    language in its own name, with its short name beside it where it has one (check_language_rows);
    and a page whose Content-Security-Policy is missing, doubled, loosened for scripts or not covering
    its inline script, or that holds an event handler, style element or javascript: address (check_csp),
    and an external address that ends in a full stop, comma, semicolon or colon (punctuated_links)."""
    problems = 0

    def problem(message: str) -> None:
        nonlocal problems
        print(message, file=sys.stderr)
        problems += 1

    pages = []
    alternates = {}
    texts = {}

    # Every language says every sentence of the timetable pages itself: a key missing from one
    # language would otherwise surface as a KeyError on the first city page that needs it, or as
    # English on a page that is not.
    english = data.langs["en"]["timetable"]
    for language, cfg in data.langs.items():
        keys, regions = set(cfg["timetable"]), set(cfg["timetable"].get("regions", {}))
        if keys != set(english) or regions != set(english["regions"]):
            problem(f"meta: {language} timetable keys differ from English: "
                    f"missing {sorted((set(english) - keys) | (set(english['regions']) - regions))}, "
                    f"extra {sorted((keys - set(english)) | (regions - set(english['regions'])))}")
    for city in data.cities:
        if city["slug"] == timetables.CHECKS_PAGE_SLUG:
            problem(f"cities: the slug {timetables.CHECKS_PAGE_SLUG} is reserved for the checks page")

    def text_of(path: str) -> str:
        if path not in texts:
            with open(path, encoding="utf-8") as f:
                texts[path] = f.read()
        return texts[path]

    for dirpath, _, files in os.walk(OUT):
        for name in files:
            if not name.endswith(".html"):
                continue
            path = os.path.join(dirpath, name)
            rel_path = os.path.relpath(path, OUT)
            with open(path, encoding="utf-8") as f:
                doc = f.read()
            # A page that asks not to be indexed (the download links under /get/) has no place in
            # the sitemap; check_get_pages holds it to that.
            listed = name == "index.html" and '<meta name="robots" content="noindex">' not in doc
            if listed:
                pages.append(rel_path)
            # The live data the page script reads carries sentence templates with their
            # placeholders on purpose (a cautious page's stop-eating line and Fajr ruler for the
            # reader's today); everywhere else a placeholder is a sentence left unfilled.
            markup = re.sub(r'<script type="application/json"[^>]*>.*?</script>', "", doc, flags=re.S)
            for leftover in re.findall(r"\{[a-z_]+\}", markup):
                problem(f"placeholder: {rel_path} -> {leftover}")
            # A link to nowhere: the disabled store buttons were this, a tap that did nothing.
            for _ in re.findall(r'href="#"', doc):
                problem(f"dead link: {rel_path} -> #")
            # Safari's banner belongs on every page once the App Store has the app, and on none before.
            if ('name="apple-itunes-app"' in doc) != bool(STORES["app_store"]):
                problem(f"app banner: {rel_path} {'has' if 'apple-itunes-app' in doc else 'lacks'} "
                        f"it while the App Store is {'live' if STORES['app_store'] else 'not live'}")
            for address in unshielded_emails(doc):
                problem(f"unshielded email: {rel_path} -> {address}")
            for address in punctuated_links(doc):
                problem(f"link ends in punctuation: {rel_path} -> {address}")
            for message in check_csp(doc):
                problem(f"{message} ({rel_path})")
            for ref in third_party_loads(doc):
                problem(f"third party: {rel_path} loads {ref}")
            for kind, ref in re.findall(r'(href|src|srcset)="([^"]*)"', doc):
                if not ref or re.match(r"^(https?:|mailto:|data:)", ref):
                    continue
                address, _, anchor = ref.partition("#")
                address = address.partition("?")[0]  # a fingerprint in the query names no other file
                target = path
                if address:
                    base = OUT if address.startswith("/") else dirpath
                    target = os.path.normpath(os.path.join(base, address.lstrip("/")))
                    if os.path.isdir(target):
                        target = os.path.join(target, "index.html")
                    if not os.path.exists(target):
                        problem(f"dangling: {rel_path} -> {ref}")
                        continue
                if kind == "href" and anchor and target.endswith(".html"):
                    if f'id="{anchor}"' not in (doc if target == path else text_of(target)):
                        problem(f"no such anchor: {rel_path} -> {ref}")
            for ref in re.findall(re.escape(ORIGIN) + r'/(assets/[^"\s<]+)', doc):
                if not os.path.exists(os.path.join(OUT, ref)):
                    problem(f"missing asset: {rel_path} -> {ref}")
            for block in re.findall(r'<script type="application/(?:ld\+)?json"[^>]*>(.*?)</script>', doc, re.S):
                try:
                    json.loads(block)
                except ValueError as error:
                    problem(f"structured data: {rel_path} -> {error}")
            if listed:
                here = f"{ORIGIN}/{os.path.dirname(rel_path)}/".replace(f"{ORIGIN}//", f"{ORIGIN}/")
                alternates[here] = dict(re.findall(r'<link rel="alternate" hreflang="([\w-]+)" href="([^"]+)">', doc))
                for message in timetables.check_page(rel_path, doc, data):
                    problem(message)

    for here, links in alternates.items():
        for language, there in links.items():
            if language == "x-default":
                continue
            if there not in alternates:
                problem(f"hreflang: {here} -> {there} does not exist")
            elif here not in alternates[there].values():
                problem(f"hreflang: {there} does not link back to {here}")

    ns = {"s": "http://www.sitemaps.org/schemas/sitemap/0.9"}
    locs = [loc.text for loc in ET.parse(os.path.join(OUT, "sitemap.xml")).getroot().findall("s:url/s:loc", ns)]
    for loc in locs:
        if not os.path.exists(os.path.join(OUT, loc[len(ORIGIN) + 1:], "index.html")):
            problem(f"sitemap: no page for {loc}")
    if len(locs) != len(pages) or len(set(locs)) != len(locs):
        problem(f"sitemap: {len(locs)} addresses ({len(set(locs))} distinct) for {len(pages)} pages")
    # The stylesheet's own references (the fonts) are files of the site, and nothing from elsewhere.
    with open(os.path.join(OUT, "assets", "style.css"), encoding="utf-8") as f:
        css = f.read()
    for ref in third_party_loads(css):
        problem(f"third party: assets/style.css loads {ref}")
    for ref in re.findall(r"url\(\s*[\"']?([^\"')\s]+)", css):
        if not re.match(r"(https?:|data:|#)", ref) and not os.path.exists(os.path.join(OUT, "assets", ref.partition("?")[0])):
            problem(f"dangling: assets/style.css -> {ref}")
    with open(os.path.join(OUT, "robots.txt"), encoding="utf-8") as f:
        if f"Sitemap: {ORIGIN}/sitemap.xml" not in f.read():
            problem("robots.txt: no Sitemap line")
    with open(os.path.join(OUT, "404.html"), encoding="utf-8") as f:
        if 'content="noindex"' not in f.read():
            problem("404.html: not marked noindex")
    for message in check_get_pages():
        problem(message)
    for message in check_watch_answer():
        problem(message)
    for message in check_compass_answer():
        problem(message)
    for message in check_smart_stack():
        problem(message)
    for message in check_watch_section():
        problem(message)
    for message in check_face_names():
        problem(message)
    for message in check_chosen_words():
        problem(message)
    for message in check_malay_words():
        problem(message)
    for message in check_app_languages():
        problem(message)
    for message in check_store_badges(data.langs):
        problem(message)
    for message in check_language_rows(data.langs):
        problem(message)
    return problems


# The support page's watch answer (#watch) names the watch's own buttons and lines as the watch
# shows them, in the watch app's own resources: "Add the Taqwa face" (face_add) and "Open Taqwa on
# your phone" (open_taqwa_on_phone). Plan 5 Task 11's native review found four languages quoting a
# face label the watch does not show. Arabic was reported here until Mohamed's reading (M8), and
# since he answered on 6 November 2026 (point A2: the answer quotes the button word for word,
# «أضِف واجهة تقوى») no language waits.
WATCH_ANSWER_LABELS = ("face_add", "open_taqwa_on_phone")
WATCH_ANSWER_AT_M8 = set()


# The home page's watch card names Apple's Smart Stack as Apple's own Apple Watch User Guide does
# in that language (support.apple.com, guide/watch/apdecf142fb9, read on 6 November 2026): French
# "défilement intelligent", Turkish "Akıllı Gruplama", and the English name in Indonesian, whose
# guide keeps it, and in Urdu and Bengali, whose guides are in English. Plan 5 Task 11's review
# round 1 found three translator's names Apple does not use. Apple's Arabic is "الحزمة المكدسة
# الذكية", which the card takes since Mohamed's reading (M8 point A6, 6 November 2026), so no
# language waits. tools/store-listing-check.py holds the same names for the App Store's own text.
# Malay and Hindi take Apple's own guides' names (ms-my and hi-in, read on 4 December 2026): "Tindanan
# Pintar" and "स्मार्ट स्टैक". Apple has no Persian guide, so Persian keeps the English name, as Urdu
# and Bengali do.
SMART_STACK = {"en": "Smart Stack", "ar": "الحزمة المكدسة الذكية", "fr": "défilement intelligent",
               "tr": "Akıllı Gruplama", "id": "Smart Stack", "ur": "Smart Stack", "bn": "Smart Stack",
               "fa": "Smart Stack", "ms": "Tindanan Pintar", "hi": "स्मार्ट स्टैक"}
SMART_STACK_AT_M8 = set()

# The words Mohamed chose for a language at M8 (6 November 2026), on the home page's watch card and
# in the support page's watch answer: each pair is a word that goes and the one he chose. Arabic
# says إضافات for complications (point A3), never مضاعفات. tools/store-listing-check.py holds the
# same words in the store copy and the release notes.
CHOSEN_WORDS = {"ar": [("مضاعف", "إضافات")]}

# The Malaysia rule (route B, the three-languages design of 3 December 2026): the app offers no Latin
# transliteration of the Quran under the Malay interface or in Malaysia, and no Malay page offers it
# or names it, in either word Malaysians use for Quran text in Latin letters. The du'a lines and the
# dhikr labels in Latin letters stay, so "Latin" itself is not refused; \brumi\b lets "rumit"
# (complicated) through. tools/store-listing-check.py refuses the same words in the Malay store text.
MALAY_REFUSED = re.compile(r"translit|\brumi\b", re.I)

# The app's About screen opens the site and the policy in the interface's language, and its Share
# line carries the site's address in it (AboutLinks.website and privacyPolicy: taqwa.world/<code>/
# and its privacy/ page, English at the root), so every language the app speaks needs both here.
UI_LANGUAGE = os.path.join(ROOT, "widgetcore", "src", "commonMain", "kotlin", "world", "taqwa", "app", "i18n",
                           "UiLanguage.kt")


def check_malay_words() -> list:
    """No built Malay page (home, support, privacy and the prayer-time pages) says transliterasi or rumi."""
    problems = []
    for dirpath, _, files in os.walk(os.path.join(OUT, "ms")):
        for name in sorted(files):
            if not name.endswith(".html"):
                continue
            path = os.path.join(dirpath, name)
            with open(path, encoding="utf-8") as f:
                for found in MALAY_REFUSED.finditer(f.read()):
                    problems.append(f"{os.path.relpath(path, OUT)}: says '{found.group(0)}' (the Malaysia rule: "
                                    "no Malay page offers the Quran in Latin letters)")
    return problems


def app_languages() -> list:
    """The codes of the app's interface languages (UiLanguage's entries), in its order."""
    with open(UI_LANGUAGE, encoding="utf-8") as f:
        return re.findall(r'^\s*[A-Z]+\("([a-z]{2,3})"', f.read(), re.M)


def check_app_languages() -> list:
    """Each language the app speaks has its home page and its privacy page, where the app's About links
    and its Share line lead."""
    codes = app_languages()
    if not codes:
        return [f"app languages: none read from {os.path.relpath(UI_LANGUAGE, ROOT)}"]
    problems = []
    for code in codes:
        prefix = "" if code == "en" else f"{code}/"
        for page in ("", "privacy/"):
            if not os.path.exists(os.path.join(OUT, prefix + page, "index.html")):
                problems.append(f"app languages: the app's About links open taqwa.world/{prefix}{page}, "
                                "which the site does not build")
    return problems


def check_store_badges(langs: dict) -> list:
    """While Google Play has the app, each language's home page shows Google's own badge in that
    language (site/stores.py, GOOGLE_PLAY_BADGES), not the English one a language without its file
    falls back to."""
    if not STORES["google_play"]:
        return []
    problems = []
    for lang, cfg in langs.items():
        badge = f"assets/badges/google-play-{lang}.png"
        if lang not in GOOGLE_PLAY_BADGES or not os.path.exists(os.path.join(SITE, badge)):
            problems.append(f"store badges: {lang} has no Google Play badge of its own ({badge})")
            continue
        with open(os.path.join(OUT, cfg["prefix"], "index.html"), encoding="utf-8") as f:
            if badge not in f.read():
                problems.append(f"store badges: {cfg['prefix']}index.html does not show {badge}")
    return problems


def check_language_rows(langs: dict) -> list:
    """Every page's language row (the 404 page's too) names each language once, in its own name: the
    full one alone, or, for a language with a shorter own name (`endonym_short`, which a phone shows,
    style.css), the full one and the short one side by side. A short name is one of the full name's
    words, so the two never say different things."""
    problems = []
    for lang, cfg in langs.items():
        short = cfg.get("endonym_short")
        if short is not None and (short == cfg["endonym"] or short not in cfg["endonym"].split()):
            problems.append(f"language row: {lang}'s short name {short!r} is not one of the words of {cfg['endonym']!r}")
    for dirpath, _, files in os.walk(OUT):
        for name in files:
            if not name.endswith(".html"):
                continue
            path = os.path.join(dirpath, name)
            with open(path, encoding="utf-8") as f:
                doc = f.read()
            row = re.search(r'<nav class="wrap langs"[^>]*>(.*?)</nav>', doc, re.S)
            if not row:
                if 'class="wrap langs"' in doc:
                    problems.append(f"language row: {os.path.relpath(path, OUT)} has a row this check cannot read")
                continue
            names = re.findall(r'<(?:a|span)\b[^>]*\blang="([\w-]+)"[^>]*>(.*?)</(?:a|span)>(?=\s*(?:<a\b|<span\b[^>]*\blang=|$))',
                               row.group(1).strip(), re.S)
            if [code for code, _ in names] != list(langs):
                problems.append(f"language row: {os.path.relpath(path, OUT)} names {[code for code, _ in names]}, "
                                f"not {list(langs)}")
                continue
            for code, shown in names:
                cfg = langs[code]
                expected = (f'<span class="long">{cfg["endonym"]}</span><span class="short">{cfg["endonym_short"]}</span>'
                            if "endonym_short" in cfg else cfg["endonym"])
                if shown != expected:
                    problems.append(f"language row: {os.path.relpath(path, OUT)} names {code} as {shown!r}, not {expected!r}")
    return problems


def plain_spaces(text: str) -> str:
    """text with its no-break spaces as plain ones. The home page's watch card and section join a
    product's name with U+00A0 (Apple Watch, Smart Stack) so that it never breaks across a line, and
    the checks find it by its plain spelling."""
    return text.replace(chr(0x00A0), " ")


def folded(text: str, lang: str) -> str:
    """text in one case and with plain spaces for comparing, as lang writes its capitals: Turkish
    capitals dotless ı as I and dotted i as İ, which casefold alone reads as i and i with a combining
    dot."""
    if lang == "tr":
        text = text.replace("I", "ı").replace("İ", "i")
    return plain_spaces(text).casefold()


def watch_card(page: str):
    """The home page's watch card: the first <article> that names Apple Watch."""
    return next((c for c in re.findall(r"<article\b.*?</article>", page, re.S) if "Apple Watch" in plain_spaces(c)), None)


def check_smart_stack() -> list:
    """Each language's watch card on its home page (the card that names Apple Watch) names the
    Smart Stack as Apple's own guide in that language does, in any case: Apple's own headings
    capitalise it ("Défilement intelligent"), and its prose does not."""
    problems = []
    for lang in LANGUAGE_ORDER:
        path = os.path.join(SITE, "pages", lang, "home.html")
        if not os.path.exists(path):
            problems.append(f"{lang}/home.html: no home page")
            continue
        with open(path, encoding="utf-8") as f:
            page = f.read()
        card = watch_card(page)
        if card is None:
            problems.append(f"{lang}/home.html: no watch card (an article that names Apple Watch)")
            continue
        if folded(SMART_STACK[lang], lang) not in folded(card, lang):
            message = f"{lang}/home.html: the watch card does not name the Smart Stack as Apple does, '{SMART_STACK[lang]}'"
            if lang in SMART_STACK_AT_M8:
                print(f"note (M8): {message}", file=sys.stderr)
            else:
                problems.append(message)
    return problems


def watch_section(page: str):
    """The home page's On the watch section (#watch), from its <section> tag to its </section>, found by
    its id whatever order the tag's attributes are in, and never by an attribute whose name only ends
    in id, such as data-id; None if the page has none."""
    found = re.search(r'<section\b[^>]*\sid="watch"[^>]*>', page)
    if found is None:
        return None
    end = page.find("</section>", found.start())
    return page[found.start():end if end > 0 else len(page)]


def check_watch_section() -> list:
    """Each language's home page holds the On the watch section (#watch), whose words
    check_chosen_words reads. A missing home page is check_smart_stack's to report."""
    problems = []
    for lang in LANGUAGE_ORDER:
        path = os.path.join(SITE, "pages", lang, "home.html")
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as f:
            if watch_section(f.read()) is None:
                problems.append(f"{lang}/home.html: no On the watch section (#watch)")
    return problems


def watch_texts(lang: str) -> list:
    """(where, text) of lang's watch card and On the watch section (#watch) on its home page, and of
    its support page's watch answer."""
    texts = []
    path = os.path.join(SITE, "pages", lang, "home.html")
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            page = f.read()
        card = watch_card(page)
        if card is not None:
            texts.append((f"{lang}/home.html: the watch card", card))
        section = watch_section(page)
        if section is not None:
            texts.append((f"{lang}/home.html: the watch section", section))
    path = os.path.join(SITE, "pages", lang, "support.html")
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            page = f.read()
        start = page.find('<h2 id="watch">')
        if start >= 0:
            end = page.find("<h2", start + 1)
            texts.append((f"{lang}/support.html: the watch answer", page[start:end if end > 0 else len(page)]))
    return texts


def check_chosen_words() -> list:
    """No word Mohamed's choice at M8 replaced is left on a language's watch card, watch section or
    watch answer. A missing page, card, section or answer is check_smart_stack's,
    check_watch_section's and check_watch_answer's to report."""
    problems = []
    for lang, words in CHOSEN_WORDS.items():
        for where, text in watch_texts(lang):
            for wrong, chosen in words:
                if folded(wrong, lang) in folded(text, lang):
                    problems.append(f"{where} says '{wrong}', where Mohamed chose '{chosen}' (M8)")
    return problems


def wear_string(lang: str, key: str) -> str:
    folder = "values" if lang == "en" else "values-" + ("in" if lang == "id" else lang)
    path = os.path.join(ROOT, "wearApp", "src", "main", "res", folder, "strings.xml")
    with open(path, encoding="utf-8") as f:
        found = re.search(r'<string name="%s">(.*?)</string>' % key, f.read())
    return found.group(1) if found else ""


# The face's four styles and four colours, as its own resources name them (watchface/src/main/res).
FACE_STYLES = ("style_arch", "style_ring", "style_sun", "style_moon")
FACE_NAMES = FACE_STYLES + ("accent_amber", "accent_pearl", "accent_sage", "accent_night")
# The On the watch section's styles: the heading, the paragraph that names the styles and colours, and
# the list of the four styles, each picture's caption led by its style's name in <b>.
STYLES_BLOCK = re.compile(r'<h3\b[^>]*>(?:(?!</h3>).)*</h3>\s*<p\b[^>]*>((?:(?!</p>).)*)</p>\s*'
                          r'<ul class="watch-list styles">((?:(?!</ul>).)*)</ul>', re.S)


def face_string(lang: str, key: str) -> str:
    folder = "values" if lang == "en" else "values-" + ("in" if lang == "id" else lang)
    path = os.path.join(ROOT, "watchface", "src", "main", "res", folder, "strings.xml")
    if not os.path.exists(path):
        return ""
    with open(path, encoding="utf-8") as f:
        found = re.search(r'<string name="%s">(.*?)</string>' % key, f.read())
    return found.group(1) if found else ""


def check_face_names() -> list:
    """Each language's On the watch section (#watch) names the face's styles and colours as the face's
    own resources do, the names its face editor shows on a watch in that language: each language's
    own words, Persian's, Malay's and Hindi's too (1.9.0; Malay's and Hindi's were in Latin, as
    English's, until Mohamed's call of 8 December 2026). The paragraph before the styles' list
    names all eight, and the four styles' captions are the four names in order: the styles' names
    recur in the captions and alt texts, so a section-wide search would miss a renamed one. A name is
    found in the paragraph as a part of a word too, since Arabic writes «والحلقة». A missing home page
    or section is check_smart_stack's and check_watch_section's to report."""
    problems = []
    for lang in LANGUAGE_ORDER:
        path = os.path.join(SITE, "pages", lang, "home.html")
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as f:
            section = watch_section(f.read())
        if section is None:
            continue
        names = {key: face_string(lang, key) for key in FACE_NAMES}
        for key, name in names.items():
            if not name:
                problems.append(f"{lang}: the face's resources have no {key} for the watch section to name")
        block = STYLES_BLOCK.search(section)
        if block is None:
            problems.append(f"{lang}/home.html: the watch section has no heading, paragraph and list of the face's styles")
            continue
        paragraph, styles = block.groups()
        for key, name in names.items():
            if name and folded(name, lang) not in folded(paragraph, lang):
                problems.append(f"{lang}/home.html: the watch section's styles paragraph does not name the face's {key} as its editor does, '{name}'")
        captions = re.findall(r'<p class="cap"><b>(.*?)</b>', styles)
        wanted = [names[key] for key in FACE_STYLES]
        if all(wanted) and captions != wanted:
            problems.append(f"{lang}/home.html: the styles' captions name {captions}, where the face's editor names {wanted}")
    return problems


def check_watch_answer() -> list:
    """Each language's support answer #watch holds the watch's own face_add and open lines, and a
    language whose face picker shows the face's name in its own letters (the face's watch_face_name:
    Arabic's, Urdu's, Bengali's, Persian's and Hindi's) never tells the reader to choose it as the
    Latin Taqwa."""
    problems = []
    for lang in LANGUAGE_ORDER:
        path = os.path.join(SITE, "pages", lang, "support.html")
        if not os.path.exists(path):
            problems.append(f"{lang}/support.html: no support page")
            continue
        with open(path, encoding="utf-8") as f:
            page = f.read()
        start = page.find('<h2 id="watch">')
        if start < 0:
            problems.append(f"{lang}/support.html: no watch answer (h2 id=watch)")
            continue
        end = page.find("<h2", start + 1)
        answer = page[start:end if end > 0 else len(page)]
        for key in WATCH_ANSWER_LABELS:
            label = wear_string(lang, key)
            if not label:
                problems.append(f"{lang}: the watch app's resources have no {key} for the watch answer to name")
            elif label not in answer:
                message = f"{lang}/support.html: the watch answer does not name the watch's {key}, '{label}'"
                if lang in WATCH_ANSWER_AT_M8:
                    print(f"note (M8): {message}", file=sys.stderr)
                else:
                    problems.append(message)
        name = face_string(lang, "watch_face_name")
        if name and name != "Taqwa" and "Taqwa" in re.sub(r"<[^>]*>", " ", answer):
            problems.append(f"{lang}/support.html: the watch answer writes Taqwa in Latin letters, where the face "
                            f"picker on a watch in this language shows '{name}' (watch_face_name)")
    return problems


def compass_line(lang: str) -> str:
    """The words of the Qibla screen's compass line in lang, as the app's own strings have them,
    without the figure: "On a compass" for "On a compass: %1$s°". Empty if the app has no such line."""
    folder = "values" if lang == "en" else "values-" + lang
    path = os.path.join(ROOT, "shared", "src", "commonMain", "composeResources", folder, "strings.xml")
    if not os.path.exists(path):
        return ""
    with open(path, encoding="utf-8") as f:
        found = re.search(r'<string name="qibla_compass_bearing">(.*?)</string>', f.read())
    if not found:
        return ""
    return found.group(1).replace("%1$s°", "").replace("%1$s", "").strip().rstrip(":").strip()


def names_whole(words: str, text: str) -> bool:
    """Whether text holds words whole, not as part of a longer word. A letter, a mark, a digit or a
    zero-width joiner or non-joiner beside them carries the word on: Bengali «কম্পাসের» ("of a
    compass") begins with «কম্পাসে» ("on a compass"), and Hindi «पर्याप्त» ("enough") with «पर» ("on")
    and a virama, which is a mark, so not a word character to Python's re."""
    def carries(ch: str) -> bool:
        return unicodedata.category(ch)[0] in "LMN" or ch in (chr(0x200C), chr(0x200D))

    at = text.find(words)
    while at >= 0:
        end = at + len(words)
        if (at == 0 or not carries(text[at - 1])) and (end == len(text) or not carries(text[end])):
            return True
        at = text.find(words, at + 1)
    return False


def compass_answer_problems(lang: str, page: str) -> list:
    """What check_compass_answer finds wrong with page, lang's support page as HTML."""
    start = page.find('<h2 id="compass">')
    if start < 0:
        return [f"{lang}/support.html: no compass answer (h2 id=compass)"]
    end = page.find("<h2", start + 1)
    answer = re.sub(r"<[^>]*>", " ", page[start:end if end > 0 else len(page)])
    line = compass_line(lang)
    if not line:
        return [f"{lang}: the app's strings have no qibla_compass_bearing for the compass answer to name"]
    if not names_whole(line, answer):
        return [f"{lang}/support.html: the compass answer does not name the Qibla screen's compass line, '{line}'"]
    return []


def check_compass_answer() -> list:
    """Each language's support answer #compass names the Qibla screen's compass line, whole, in the
    app's own words for it: where the phone has no compass, or gave up on its own, the bearing shown is
    from true north, and a separate, magnetic compass should be set by that line instead. A missing
    support page is check_watch_answer's to report."""
    problems = []
    for lang in LANGUAGE_ORDER:
        path = os.path.join(SITE, "pages", lang, "support.html")
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as f:
            problems += compass_answer_problems(lang, f.read())
    return problems


if __name__ == "__main__":
    langs = load_languages()
    data = timetables.Timetables(langs, timetables.load(os.path.join(ROOT, "_data", "timetables.json")))
    PRAYER_TIMES_LIVE = bool(data.cities)
    copy_static()
    with open(os.path.join(SITE, "templates", "base.html"), encoding="utf-8") as f:
        template = f.read()
    for lang in langs:
        for page in PAGE_DIRS:
            build_page(langs, lang, page, template, data)
    data.build(template, write_page)
    build_404(langs, template)
    build_get_pages(langs)
    write_sitemap()
    write_robots()
    pages = len(SITEMAP)
    print(f"built _site: {pages} pages in {len(langs)} languages ({', '.join(langs)}), "
          f"{data.page_count} of them prayer-time pages for {len(data.cities)} cities, "
          f"plus {len(CAMPAIGNS) + 1} download links under /{GET_DIR}, 404.html, sitemap.xml and robots.txt")
    if "--check" in sys.argv:
        broken = check_site(data)
        print("check: links, assets, structured data, sitemap and timetables all good" if not broken else f"check: {broken} problems")
        sys.exit(1 if broken else 0)
