#!/usr/bin/env python3
"""Check the Carpe TV install site with unauthenticated HTTP GET requests."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from ipaddress import ip_address
import re
import subprocess
from urllib.parse import urlsplit
from uuid import uuid4

SITE = 'https://carpe-diem-agency.github.io/carpe-tv-launcher/'
PUBLIC = {
    '': b'Carpe TV',
    'robots.txt': b'Sitemap:',
    'sitemap.xml': b'<urlset',
    'assets/manrope.ttf': b'\x00\x01\x00\x00',
    'assets/site-ambient.webp': b'WEBP',
    'assets/brand-icon.png': b'\x89PNG',
    'assets/google-tv-home-test-stick.png': b'\x89PNG',
    'assets/home-preview.jpg': b'\xff\xd8\xff',
    'assets/settings-preview.jpg': b'\xff\xd8\xff',
    'assets/interface-preview.mp4': b'ftyp',
    'assets/faq-install.jpg': b'\xff\xd8\xff',
    'assets/faq-install-uk.jpg': b'\xff\xd8\xff',
    'assets/faq-home.jpg': b'\xff\xd8\xff',
    'assets/faq-update.jpg': b'\xff\xd8\xff',
    'assets/faq-device.jpg': b'\xff\xd8\xff',
    '.well-known/carpe-tv-pages.txt': b'Carpe TV install page',
}
BLOCKED = (
    '.htaccess', '.env', '.env.local', '.git/HEAD', '.git/config', '.git/index',
    '.github/workflows/pages.yml', 'backup.zip', 'backups/', 'dump.sql',
    'db.sql.gz', 'error.log', 'logs/', 'index.html.bak', 'index.html.old',
    '.index.html.swp', 'index.html~', '.vscode/settings.json', '.DS_Store',
    'config.json', 'config.yml', 'local.properties', 'gradle.properties',
    'package.json', 'package-lock.json', 'pnpm-lock.yaml', 'yarn.lock',
    'node_modules/', 'src/', 'src/index.js', 'docs/index.html', 'app/build.gradle',
    'settings.php', 'scripts/qa/check-production-security.py',
    'compliance/source/SHA256SUMS', 'assets/app.js', 'assets/app.js.map',
    'assets/index.js.map', 'assets/style.css.map', 'assets/style.scss',
)
MAY_EXIST = ('.well-known/security.txt', '.well-known/acme-challenge/')
SOURCE = re.compile(
    rb'<\?php\b|\bRewriteEngine\s+(On|Off)\b|\$databases\b|'
    rb'(?m:^\s*(parameters|DB_PASSWORD|DATABASE_URL)\s*[:=])|'
    rb'"require"\s*:|ref: refs/heads/|\[core\]\s*\n|'
    rb'-----BEGIN [A-Z ]*PRIVATE KEY-----|\bCREATE TABLE\b',
    re.IGNORECASE,
)


def probe(base, resolve, nonce, path, allowed, expected_body=b''):
    command = [
        'curl', '--disable', '--silent', '--connect-timeout', '5', '--max-time', '15',
        '--max-filesize', '4194304', '--proto', '=https,http',
        '--header', 'Cache-Control: no-cache', '--header', 'Pragma: no-cache',
        '--write-out', '\n%{http_code}',
    ]
    if resolve:
        command.extend(['--noproxy', '*', '--resolve', resolve])
    result = subprocess.run(command + [f'{base}{path}?security-smoke={nonce}'],
                            capture_output=True, check=False)
    if result.returncode:
        return f'curl failed ({result.returncode})'
    body, _, status = result.stdout.rpartition(b'\n')
    if status not in allowed:
        return f'HTTP {status.decode("ascii", errors="replace")}'
    if expected_body and expected_body not in body:
        return 'unexpected public content'
    if not expected_body and SOURCE.search(body):
        return 'source/configuration marker in response'
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--site', default=SITE, help='Base URL for the deployed install page')
    parser.add_argument('--origin-ip', type=ip_address, help='Known origin IP for a second check without the CDN')
    args = parser.parse_args()
    target = urlsplit(args.site)
    if (target.scheme not in ('http', 'https') or not target.hostname
            or target.username or target.query or target.fragment):
        parser.error('--site must be an HTTP(S) URL without credentials, query or fragment')
    base = args.site.rstrip('/') + '/'
    nonce = uuid4().hex
    checks = [(path, (b'200',), marker) for path, marker in PUBLIC.items()]
    checks.extend((path, (b'403', b'404'), b'') for path in BLOCKED)
    checks.extend((path, (b'200', b'404'), b'') for path in MAY_EXIST)
    checks.extend((path, (b'404',), b'') for path in (
        'missing-' + nonce, '.well-known/acme-challenge/missing-' + nonce,
    ))

    endpoints = [('public', None)]
    if args.origin_ip:
        port = target.port or (443 if target.scheme == 'https' else 80)
        ip = f'[{args.origin_ip}]' if args.origin_ip.version == 6 else args.origin_ip
        endpoints.append(('origin', f'{target.hostname}:{port}:{ip}'))

    failed = False
    with ThreadPoolExecutor(max_workers=6) as pool:
        for label, resolve in endpoints:
            results = pool.map(lambda check: probe(base, resolve, nonce, *check), checks)
            for (path, allowed, _), error in zip(checks, results):
                if error:
                    failed = True
                    expected = '/'.join(code.decode() for code in allowed)
                    print(f'FAIL {label} /{path} (expected HTTP {expected}): {error}')
    if not failed:
        print(f'Production security checks passed ({len(checks)} paths per endpoint).')
    return 1 if failed else 0


if __name__ == '__main__':
    raise SystemExit(main())
