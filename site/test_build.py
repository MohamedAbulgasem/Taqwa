"""Tests of the policy pages' auto-links (a full stop that ends a sentence is not part of the
address), of the check that fails an address ending in punctuation, of the stylesheet's Increase
contrast block, of the print rules that give the text pages their margins, and of the support
page's compass answer, which names the Qibla screen's compass line in the app's own words.
Standard library only (build.py itself imports markdown, which the Pages workflow installs); the
workflow can run it before the build, and so can anyone:

    python3 site/test_build.py
"""
import os
import re
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build  # noqa: E402

CSS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets", "style.css")


def render(markdown_text: str) -> str:
    with tempfile.TemporaryDirectory() as folder:
        path = os.path.join(folder, "POLICY.md")
        with open(path, "w", encoding="utf-8") as f:
            f.write(markdown_text)
        return build.render_markdown(path)


class AutoLinks(unittest.TestCase):
    def test_a_full_stop_after_a_github_address_stays_outside_the_link(self):
        html = render("# T\n\nRead docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement.\n")
        self.assertIn('<a href="https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement">'
                      'docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement</a>.', html)

    def test_a_comma_after_an_issues_address_stays_outside_the_link(self):
        # Characterisation: green on f6492b97 too (the old pattern never took a comma).
        html = render("# T\n\nOpen github.com/MohamedAbulgasem/Taqwa/issues, or write.\n")
        self.assertIn('<a href="https://github.com/MohamedAbulgasem/Taqwa/issues">'
                      'github.com/MohamedAbulgasem/Taqwa/issues</a>, or write.', html)

    def test_each_closing_mark_stays_outside_the_link(self):
        for mark in ".,;:?":
            html = render(f"# T\n\nSee github.com/x/y{mark} Then.\n")
            self.assertIn(f'<a href="https://github.com/x/y">github.com/x/y</a>{mark} Then.', html, mark)

    def test_an_address_with_a_path_dot_or_query_keeps_them(self):
        html = render("# T\n\nSee github.com/a/b.c/d?x=1#top.\n")
        self.assertIn('<a href="https://github.com/a/b.c/d?x=1#top">github.com/a/b.c/d?x=1#top</a>.', html)

    def test_a_dotless_host_and_a_bare_domain_are_not_linked_with_their_full_stop(self):
        html = render("# T\n\nWrite to name@host. Then see github.com/ for more.\n")
        self.assertEqual([], build.punctuated_links(html))
        self.assertNotIn("<a href=\"https://github.com/\"", html)

    def test_a_full_stop_after_a_mail_address_stays_outside_the_link(self):
        html = render("# T\n\nWrite to support@taqwa.world.\n")
        self.assertIn('<a href="mailto:support@taqwa.world">support@taqwa.world</a>.', html)


class LinkCheck(unittest.TestCase):
    def test_an_address_ending_in_a_full_stop_fails(self):
        problems = build.punctuated_links('<a href="https://github.com/x.">x</a>')
        self.assertEqual(["https://github.com/x."], problems)

    def test_each_closing_mark_fails(self):
        for mark in ".,;:":
            self.assertTrue(build.punctuated_links(f'<a href="https://github.com/x{mark}">x</a>'), mark)

    def test_a_mail_address_ending_in_a_full_stop_fails(self):
        self.assertEqual(["mailto:a@b.c."], build.punctuated_links('<a href="mailto:a@b.c.">x</a>'))

    def test_clean_addresses_pass(self):
        doc = ('<a href="https://github.com/x/issues">a</a><a href="https://example.com/a.b">b</a>'
               '<a href="mailto:support@taqwa.world">c</a><a href="/privacy/">d</a>')
        self.assertEqual([], build.punctuated_links(doc))


def channel(value: str) -> tuple:
    value = value.lstrip("#")
    return int(value[0:2], 16), int(value[2:4], 16), int(value[4:6], 16)


def luminance(value: str) -> float:
    def lin(c):
        c /= 255
        return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4
    r, g, b = (lin(c) for c in channel(value))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a: str, b: str) -> float:
    hi, lo = sorted((luminance(a), luminance(b)), reverse=True)
    return (hi + 0.05) / (lo + 0.05)


def block(css: str, header: str) -> str:
    """The text inside the first rule that opens with header, by brace matching."""
    start = css.find(header)
    if start < 0:
        return ""
    depth, i = 0, css.index("{", start)
    begin = i + 1
    while True:
        depth += css[i] == "{"
        depth -= css[i] == "}"
        if depth == 0:
            return css[begin:i]
        i += 1


class IncreaseContrast(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with open(CSS, encoding="utf-8") as f:
            cls.css = f.read()
        root = block(cls.css, ":root")
        cls.light = dict(re.findall(r"--([\w-]+):\s*(#[0-9A-Fa-f]{6})", root))
        dark = block(block(cls.css, "@media (prefers-color-scheme: dark)"), ":root")
        cls.dark = {**cls.light, **dict(re.findall(r"--([\w-]+):\s*(#[0-9A-Fa-f]{6})", dark))}
        cls.more = block(cls.css, "@media (prefers-contrast: more)")

    def test_the_block_exists_before_the_print_section(self):
        self.assertTrue(self.more, "no @media (prefers-contrast: more) block")
        self.assertLess(self.css.index("prefers-contrast: more"), self.css.index("@media print"))

    def rule(self, selector: str) -> str:
        match = re.search(re.escape(selector) + r"[^{]*\{([^}]*)\}", self.more)
        self.assertTrue(match, f"no rule for {selector}")
        return match.group(1)

    def resolve(self, palette: dict, declaration: str) -> str:
        name = re.search(r"var\(--([\w-]+)\)", declaration).group(1)
        return palette[name]

    def test_the_faint_text_reaches_4_5_to_1_in_light_and_dark(self):
        for selector in (".row span", ".prose .meta", ".foot"):
            colour = re.search(r"(?<![\w-])color:\s*([^;]+)", self.rule(selector)).group(1)
            for palette in (self.light, self.dark):
                for ground in ("bg", "surface"):
                    self.assertGreaterEqual(contrast(self.resolve(palette, colour), palette[ground]), 4.5,
                                            f"{selector} on {ground}")

    def test_the_focus_ring_reaches_3_to_1_in_light_and_dark(self):
        ring = self.rule("a:focus-visible")
        colour = re.search(r"outline-color:\s*([^;]+)", ring).group(1)
        for palette in (self.light, self.dark):
            for ground in ("bg", "surface"):
                self.assertGreaterEqual(contrast(self.resolve(palette, colour), palette[ground]), 3.0, ground)

    def test_the_default_tokens_are_unchanged(self):
        # Characterisation: green on f6492b97 too; it holds the default --t3 and ring, so the
        # block cannot leak into the default look.
        self.assertEqual("#A5A498", self.light["t3"])
        self.assertEqual("#E3A21C", self.light["ring"])
        self.assertEqual("#5A625D", self.dark["t3"])


class PrintMargins(unittest.TestCase):
    """The measurement of the printed sheets is in the work package's report (print-measure.py);
    this holds the rules that make it pass, so a later edit of the stylesheet cannot drop them."""

    @classmethod
    def setUpClass(cls):
        with open(CSS, encoding="utf-8") as f:
            css = f.read()
        printed = block(css, "@media print")
        cls.supported = block(printed, "@supports (box-decoration-break: clone)")

    def rules(self, selector: str) -> str:
        match = re.search(re.escape(selector) + r"\s*\{([^}]*)\}", self.supported)
        self.assertTrue(match, f"no rule for {selector} inside the @supports block")
        return match.group(1)

    def test_the_text_pages_keep_a_cloned_bottom_margin(self):
        rule = self.rules("main.prose:not(.checks), main.get")
        self.assertIn("padding-bottom: 12mm", rule)
        self.assertIn("box-decoration-break: clone", rule)

    def test_home_gets_the_sheet_margins(self):
        rule = self.rules("body > main:not([class])")
        self.assertIn("padding: 12mm 14mm", rule)
        self.assertIn("box-decoration-break: clone", rule)

    def test_the_city_rule_is_unchanged(self):
        # Characterisation: green on f6492b97 too. It pins the timetable lane's rule; update it
        # if that rule changes on purpose.
        self.assertIn("main.city { padding-bottom: 26mm; box-decoration-break: clone; }", self.supported)

    def test_no_page_margin_is_set_on_paper(self):
        # Characterisation: green on f6492b97 too; the margins come from padding, not @page.
        self.assertIn("@page { margin: 0; }", self.css_print())

    def css_print(self) -> str:
        with open(CSS, encoding="utf-8") as f:
            return block(f.read(), "@media print")


class CompassAnswer(unittest.TestCase):
    """The support page's compass answer sends a reader with a separate compass to the Qibla screen's
    compass line, naming it in each language's own words, read from the app's strings."""

    def test_the_line_is_read_without_its_figure(self):
        self.assertEqual("On a compass", build.compass_line("en"))
        self.assertEqual("Sur une boussole", build.compass_line("fr"))

    def test_every_language_names_the_compass_line(self):
        self.assertEqual([], build.check_compass_answer())

    def test_a_longer_word_that_begins_with_the_line_does_not_name_it(self):
        # Bengali's answer before the line (141a208b) says «অন্য যেকোনো কম্পাসের সঙ্গে», "with any other
        # compass": «কম্পাসের» ("of a compass") begins with the line's «কম্পাসে» ("on a compass").
        before = '<h2 id="compass">…</h2>\n  <p>দেখানো দিক ও দূরত্ব তবুও সঠিক, এবং অন্য যেকোনো কম্পাসের সঙ্গে ব্যবহার করা যায়।</p>\n'
        self.assertEqual(["bn/support.html: the compass answer does not name the Qibla screen's compass line, 'কম্পাসে'"],
                         build.compass_answer_problems("bn", before))
        after = '<h2 id="compass">…</h2>\n  <p>দিকের নিচে দেখানো সংখ্যাটি, “কম্পাসে”, কাজে লাগান।</p>\n'
        self.assertEqual([], build.compass_answer_problems("bn", after))

    def test_a_mark_after_the_line_carries_the_word_on(self):
        # Hindi «कोई भी कंपास पर्याप्त है», "any compass will do": «पर्याप्त» ("enough") begins with the line's
        # «पर» ("on"), carried on by a virama. A virama is a mark, not a letter, so Python's \w, and a
        # word boundary made of it, would take this for the line.
        page = '<h2 id="compass">…</h2>\n  <p>फिर भी दिखाई गई दिशा और दूरी बिलकुल सही हैं, और कोई भी कंपास पर्याप्त है।</p>\n'
        self.assertEqual(["hi/support.html: the compass answer does not name the Qibla screen's compass line, 'कंपास पर'"],
                         build.compass_answer_problems("hi", page))


if __name__ == "__main__":
    unittest.main()
