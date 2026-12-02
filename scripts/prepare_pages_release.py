#!/usr/bin/env python3
"""Enable the Pages download UI only after release assets are verified."""
import json
import pathlib
import re
import sys

if len(sys.argv) not in (3, 4):
    raise SystemExit('usage: prepare_pages_release.py PAGE VERIFIED_UPDATE_JSON [VERIFIED_HOME_APK]')
page = pathlib.Path(sys.argv[1])
home = pathlib.Path(sys.argv[3]) if len(sys.argv) == 4 else None
if home is not None and (home.name != 'carpe-tv-home.apk' or not home.is_file() or home.stat().st_size == 0):
    raise SystemExit('expected a verified carpe-tv-home.apk file')
manifest = json.loads(pathlib.Path(sys.argv[2]).read_text())
version = manifest.get('versionName')
if not isinstance(version, str) or not re.fullmatch(r'[0-9]+(?:\.[0-9]+){2}', version):
    raise SystemExit('invalid release versionName')
releases = 'https://github.com/carpe-diem-agency/carpe-tv-launcher/releases'
release_url = f'{releases}/tag/v{version}'
apk_url = f'{releases}/download/v{version}/carpe-tv.apk'
if manifest.get('apkUrl') != apk_url:
    raise SystemExit('update.json APK URL does not match the release version')
html = page.read_text()
old = '<html lang="uk" data-release-ready="false" data-home-ready="false">'
if html.count(old) != 1:
    raise SystemExit('missing preview page marker')
home_ready = 'true' if home is not None else 'false'
html = html.replace(old, f'<html lang="uk" data-release-ready="true" data-home-ready="{home_ready}">')
metadata_end = ',"url":"https://carpe-diem-agency.github.io/carpe-tv-launcher/"}'
download = ',"downloadUrl":' + json.dumps(apk_url)
if html.count(metadata_end) != 1 or '"downloadUrl"' in html:
    raise SystemExit('unexpected structured download metadata')
html = html.replace(metadata_end, download + metadata_end)
latest_apk = f'href="{releases}/latest/download/carpe-tv.apk"'
latest_release = f'href="{releases}/latest"'
if html.count(latest_apk) != 2 or html.count(latest_release) != 4:
    raise SystemExit('unexpected preview release links')
html = html.replace(latest_apk, f'href="{apk_url}"')
html = html.replace(latest_release, f'href="{release_url}"')
old_description = 'Ознайомся з проєктом і підготовкою релізу.'
if html.count(old_description) != 1:
    raise SystemExit('unexpected preview description')
html = html.replace(old_description, 'Завантаж APK та встанови за три кроки.')
release_version = re.compile(r'(<span class="download-version" data-release-version>)v[^<]+(</span>)')
html, count = release_version.subn(lambda match: match.group(1) + 'v' + version + match.group(2), html)
if count != 2:
    raise SystemExit('expected Ukrainian and English release version labels')
latest_home = f'href="{releases}/latest/download/carpe-tv-home.apk"'
if html.count(latest_home) != 2:
    raise SystemExit('expected Ukrainian and English Home download links')
home_link = f'href="{releases}/download/v{version}/carpe-tv-home.apk"' if home is not None else ''
html = html.replace(latest_home, home_link)
page.write_text(html)
