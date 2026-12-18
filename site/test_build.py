"""Tests of the policy pages' auto-links (a full stop that ends a sentence is not part of the
address) and of the check that fails an address ending in punctuation. Standard library only (build.py itself imports markdown, which the
Pages workflow installs); the workflow can run it before the build, and so can anyone:

    python3 site/test_build.py
"""
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build  # noqa: E402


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


if __name__ == "__main__":
    unittest.main()
