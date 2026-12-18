"""Tests of the Content-Security-Policy every page of taqwa.world carries in a meta tag, and of the
checks that keep the site inside it. GitHub Pages cannot send headers, so the policy is a tag; a
tag cannot carry frame-ancestors, report-uri or sandbox, so none is written. Standard library
only (build.py itself imports markdown, which the Pages workflow installs); the workflow runs it
before the build, and so can anyone:

    python3 site/test_csp.py
"""
import os
import re
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build  # noqa: E402

HEAD = '<!doctype html>\n<html lang="en">\n<head>\n  <meta charset="utf-8">\n'


def page(*, csp=None, head_extra="", body="<main>hello</main>") -> str:
    tag = f'  <meta http-equiv="Content-Security-Policy" content="{csp or build.csp()}">\n'
    return f"{HEAD}{tag}{head_extra}</head>\n<body>\n{body}\n</body>\n</html>\n"


def directives(policy: str) -> dict:
    return {d.split()[0]: d.split()[1:] for d in (part.strip() for part in policy.split(";")) if d}


class PolicyTest(unittest.TestCase):
    def test_policy_has_no_unsafe_inline_for_scripts(self):
        for policy in (build.csp(), build.csp("sha256-AAAA")):
            scripts = directives(policy)["script-src"]
            for bad in ("'unsafe-inline'", "'unsafe-eval'", "*", "https:", "http:", "data:", "blob:"):
                self.assertNotIn(bad, scripts)

    def test_policy_allows_every_asset_kind_used(self):
        found = directives(build.csp())
        self.assertEqual(["'none'"], found["default-src"])
        self.assertEqual(["'self'"], found["script-src"])
        self.assertEqual(["'self'", "'unsafe-inline'"], found["style-src"])  # the inline style attributes
        self.assertEqual(["'self'"], found["img-src"])
        self.assertEqual(["'self'"], found["font-src"])
        for locked in ("base-uri", "form-action", "object-src"):
            self.assertEqual(["'none'"], found[locked])
        self.assertIn("upgrade-insecure-requests", found)
        self.assertNotIn("connect-src", found)  # the page script makes no request, so default-src 'none' stands

    def test_a_meta_tag_never_names_directives_it_ignores(self):
        for ignored in ("frame-ancestors", "report-uri", "report-to", "sandbox"):
            self.assertNotIn(ignored, build.csp())

    def test_the_hash_goes_into_script_src_only(self):
        found = directives(build.csp("sha256-AAAA"))
        self.assertEqual(["'self'", "'sha256-AAAA'"], found["script-src"])
        self.assertNotIn("sha256", " ".join(found["style-src"]))


class CheckerTest(unittest.TestCase):
    def test_a_clean_page_passes(self):
        self.assertEqual([], build.check_csp(page()))

    def test_every_page_has_one_csp_meta(self):
        self.assertTrue(build.check_csp(f"{HEAD}</head><body></body></html>"))
        doc = page()
        tag = re.search(r"  <meta http-equiv=[^\n]*\n", doc).group(0)
        self.assertTrue(build.check_csp(doc.replace(tag, tag * 2)))

    def test_the_csp_meta_comes_straight_after_the_charset(self):
        doc = page(head_extra='  <meta name="viewport" content="width=device-width">\n')
        tag = re.search(r"  <meta http-equiv=[^\n]*\n", doc).group(0)
        late = doc.replace(tag, "").replace("</head>", tag + "</head>")
        self.assertNotEqual(doc, late)
        self.assertTrue(build.check_csp(late))

    def test_no_inline_script_without_hash(self):
        planted = build.check_csp(page(body="<script>alert(1)</script>"))
        self.assertTrue(any("inline script" in p for p in planted), planted)

    def test_spellings_in_other_case_are_caught_too(self):
        for body in ("<SCRIPT>alert(1)</SCRIPT>", "<Script>alert(1)</Script>",
                     '<button onClick="go()">x</button>', '<button ONCLICK="go()">x</button>',
                     "<STYLE>p{}</STYLE>", '<script data-src="x">alert(1)</script>',
                     '<script data-type="application/json">alert(1)</script>'):
            self.assertTrue(build.check_csp(page(body=body)), body)

    def test_an_inline_script_passes_only_with_its_own_hash(self):
        script = "\nlocation.replace('/')\n"
        policy = build.csp(build.script_hash(script))
        self.assertEqual([], build.check_csp(page(csp=policy, body=f"<script>{script}</script>")))
        other = build.csp(build.script_hash("\nsomething else\n"))
        self.assertTrue(build.check_csp(page(csp=other, body=f"<script>{script}</script>")))

    def test_data_blocks_and_external_scripts_are_fine(self):
        body = ('<script type="application/json" id="tt-data">{"a": 1}</script>'
                '<script type="application/ld+json">{}</script><script src="/assets/timetable.js" defer></script>')
        self.assertEqual([], build.check_csp(page(body=body)))

    def test_no_inline_event_handler(self):
        self.assertTrue(build.check_csp(page(body='<button onclick="go()">x</button>')))
        self.assertTrue(build.check_csp(page(body="<a href='/' onmouseover='x()'>x</a>")))
        self.assertEqual([], build.check_csp(page(body='<p style="color: red">once upon a time</p>')))

    def test_no_style_element_and_no_javascript_url(self):
        self.assertTrue(build.check_csp(page(head_extra="<style>p {}</style>")))
        self.assertTrue(build.check_csp(page(body='<a href="javascript:void(0)">x</a>')))

    def test_a_loosened_policy_is_reported(self):
        for loose in ("script-src 'self' 'unsafe-inline'", "script-src 'self' https:", "script-src *"):
            policy = build.csp().replace("script-src 'self'", loose)
            self.assertTrue(build.check_csp(page(csp=policy)), loose)


class NothingExtraIsPublishedTest(unittest.TestCase):
    def test_no_test_file_is_copied_into_the_site(self):
        tests = {name for name in os.listdir(build.SITE) if name.startswith("test_")}
        self.assertTrue(tests)
        self.assertEqual(set(), tests - build.SKIP)


class BuiltPagesTest(unittest.TestCase):
    """The pages build.py writes without the timetables: the 404 and the download links."""

    @classmethod
    def setUpClass(cls):
        cls.real_out, cls.out = build.OUT, tempfile.mkdtemp()
        build.OUT = cls.out
        langs = build.load_languages()
        with open(os.path.join(build.SITE, "templates", "base.html"), encoding="utf-8") as f:
            build.build_404(langs, f.read())
        build.build_get_pages(langs)

    @classmethod
    def tearDownClass(cls):
        build.OUT = cls.real_out
        shutil.rmtree(cls.out, ignore_errors=True)

    def test_every_built_page_satisfies_the_checker(self):
        built = []
        for dirpath, _, files in os.walk(self.out):
            for name in files:
                if name.endswith(".html"):
                    path = os.path.join(dirpath, name)
                    with open(path, encoding="utf-8") as f:
                        built.append((path, build.check_csp(f.read())))
        self.assertGreater(len(built), 2)
        self.assertEqual([], [(p, found) for p, found in built if found])

    def test_the_404_carries_the_plain_policy(self):
        with open(os.path.join(self.out, "404.html"), encoding="utf-8") as f:
            self.assertIn(f'content="{build.csp()}"', f.read())


if __name__ == "__main__":
    unittest.main()
