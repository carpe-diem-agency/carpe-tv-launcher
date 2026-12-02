#!/usr/bin/env python3
"""Local-only rendering contract after the separate signed-asset gate."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).with_name('prepare_pages_release.py')
SOURCE = SCRIPT.parent.parent / 'docs/index.html'
BASE = 'https://github.com/carpe-diem-agency/carpe-tv-launcher/releases'


class HomeDownloadRenderingTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.page = self.root / 'index.html'
        self.source = SOURCE.read_text()
        self.page.write_text(self.source)
        self.manifest = self.root / 'update.json'
        self.manifest.write_text(json.dumps({'versionName': '1.0.0', 'apkUrl': BASE + '/download/v1.0.0/carpe-tv.apk'}))
        self.home = self.root / 'carpe-tv-home.apk'
        self.home.write_bytes(b'previously verified artifact')

    def prepare(self, home=None):
        arguments = [sys.executable, str(SCRIPT), str(self.page), str(self.manifest)]
        if home is not None:
            arguments.append(str(home))
        return subprocess.run(arguments, text=True, capture_output=True)

    def test_base_html_has_two_disabled_home_placeholders(self):
        self.assertIn('data-home-ready="false"', self.source)
        self.assertEqual(self.source.count('href="' + BASE + '/latest/download/carpe-tv-home.apk"'), 2)

    def test_standard_only_never_enables_home(self):
        outcome = self.prepare()
        self.assertEqual(outcome.returncode, 0, outcome.stderr)
        rendered = self.page.read_text()
        self.assertIn('data-release-ready="true"', rendered)
        self.assertIn('data-home-ready="false"', rendered)
        self.assertNotIn(BASE + '/download/v1.0.0/carpe-tv-home.apk', rendered)

    def test_home_is_enabled_and_pinned_only_with_supplied_artifact(self):
        outcome = self.prepare(self.home)
        self.assertEqual(outcome.returncode, 0, outcome.stderr)
        rendered = self.page.read_text()
        self.assertIn('data-release-ready="true"', rendered)
        self.assertIn('data-home-ready="true"', rendered)
        self.assertEqual(rendered.count('href="' + BASE + '/download/v1.0.0/carpe-tv-home.apk"'), 2)
        self.assertNotIn('/latest/download/carpe-tv-home.apk', rendered)
        self.assertEqual(rendered.count('href="' + BASE + '/download/v1.0.0/carpe-tv.apk"'), 2)
        self.assertNotEqual(self.prepare(self.home).returncode, 0)

    def test_missing_or_empty_home_does_not_mutate_page(self):
        for path in (self.root / 'missing.apk', self.root / 'empty.apk'):
            path.touch() if path.name == 'empty.apk' else None
            self.page.write_text(self.source)
            with self.subTest(path=path.name):
                self.assertNotEqual(self.prepare(path).returncode, 0)
                self.assertEqual(self.page.read_text(), self.source)

    def test_malformed_home_link_count_fails_without_mutation(self):
        placeholder = 'href="' + BASE + '/latest/download/carpe-tv-home.apk"'
        for count in (1, 3):
            altered = self.source.replace(placeholder, '', 1) if count == 1 else self.source + placeholder
            self.page.write_text(altered)
            with self.subTest(count=count):
                self.assertNotEqual(self.prepare(self.home).returncode, 0)
                self.assertEqual(self.page.read_text(), altered)


if __name__ == '__main__':
    unittest.main()
