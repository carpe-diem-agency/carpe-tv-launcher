# Carpe TV releases

This public source uses Android application ID `agency.carpediem.tv`. It is a
separate app from the personal development build, which uses
`agency.carpediem.tv.publicpreview` when built with `-PisolatedPreview`.
Each package keeps its own settings. The Java namespace is
`agency.carpediem.tv.prototype`.

## Build

Use JDK 17, Android SDK Platform 34 and Build Tools 36.0.0. Pull requests run
the repository checks, Android lint and debug/release builds. An unsigned
release APK is for inspection only; Android cannot install it.

```sh
./gradlew --no-daemon assembleDebug assembleRelease lintDebug
python3 scripts/check_repository.py
python3 scripts/check_release_apk.py app/build/outputs/apk/release/app-release-unsigned.apk
python3 scripts/make_update_manifest.py app/build/outputs/apk/release/app-release-unsigned.apk \
  --expected-application-id agency.carpediem.tv \
  --apk-url https://github.com/carpe-diem-agency/carpe-tv-launcher/releases/download/TEST/carpe-tv.apk \
  --output /tmp/carpe-update-check.json
```

The last command is a local metadata check, not a publish step. It reads the
actual APK package, version and minimum Android version using the installed
Android SDK Build Tools, and fails if the package is not the public app ID.
The Release workflow applies the same check to the signed APK.
The repository check also keeps the bilingual install-page download links,
release workflow asset name, checksum/metadata attachments, and in-app GitHub
feed in sync. On 2026-11-11, the manifest generator read the locally signed
0.2.7 candidate and its application ID, version, byte count, and SHA-256
matched the APK. This is a local release-contract check, not a live download
or a GitHub Actions draft-release test.

Release builds now contain the public GitHub `releases/latest` API endpoint as
their update feed. Debug builds have no feed unless `-PupdateFeedUrl=...` is
provided for a controlled test. A draft or prerelease is not returned by
`releases/latest`; automatic checks begin working only after a stable release
is published in the public repository. The installer still requires Android's
confirmation and the one-time "install unknown apps" permission for Carpe TV.

## Signing and draft release

Create and back up a dedicated release key outside Git. Losing the key prevents
updates with the same application ID. Set these GitHub Actions environment
secrets in the `release` environment: `RELEASE_KEYSTORE_BASE64`,
`RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`.
Set the repository Actions variable `RELEASE_CERT_SHA256` to the public
signing-certificate fingerprint from the backed-up key. Both the draft-release
and install-page workflows verify the signed APK against this fingerprint.
You can inspect the digest locally with `keytool -list -v -keystore release.jks`
and copy the `SHA256` fingerprint without its colons. Keep the keystore and
passwords outside Git and back them up separately.

A local dedicated-key candidate was created on 2026-11-11 and used to sign an
on-device test APK. Its second copy is on the same disk, so it is **not yet a
release-ready backup**. The owner must arrange an independent encrypted backup
and retain its recovery information before this key becomes the production
identity. The candidate certificate fingerprint and APK test evidence are in
[the device test record](RELEASE_APK_DEVICE_TEST.md). No key material belongs
in commits, issue comments, release assets or screenshots. The revised signed
candidate installed through TV Bro without the Play Protect block; its exact
hash and remaining Home test are in [the installation test](PLAY_PROTECT_TEST.md).
Earlier signed candidates containing the Accessibility Home bridge are obsolete.

Before adding GitHub release secrets, the owner should copy the keystore and
its passwords to storage independent of the development Mac, protect them from
other people, and perform a **restore check**: copy the backup to a temporary
location, read its signing-certificate SHA-256 with `keytool -list -v`, and
compare it with the fingerprint in the linked device test record. Delete the
temporary restored copy afterward. Keep the backup location and recovery
method in a private record, not this repository. A second folder on the same
Mac is not an independent backup. Until this check succeeds, keep the release workflow in
draft preparation and do not publish a stable APK.

The manual Release workflow rebuilds SPAKE2 from the distributed source
archive, packages that AAR, then runs lint on both release variants and checks
their native libraries, signatures and artwork. Before creating the **draft**
pre-release, it verifies both APKs, the SPAKE2 source bundle, SHA256SUMS and
update.json.

- `carpe-tv.apk` uses `agency.carpediem.tv` and the existing public update feed.
- `carpe-tv-home.apk` uses `agency.carpediem.tv.home` and the same release
  certificate. Install and update it manually via Wi-Fi ADB. It has the opt-in
  Xiaomi Home service. `update.json` continues to refer to the regular APK.
- The owner's earlier local `.playhome` installation has its own package and
  signing certificate. It can coexist with both release APKs.

Reviewers should check the resulting APK on real Android TV
devices and approve publication only after the [publication checklist](PUBLICATION.md)
is complete. Its tag must exactly equal `v` plus the APK's `versionName`.
The draft workflow checks that any existing remote tag resolves to the same
commit as the build, including annotated tags. Check that the tag still points
to that commit when reviewing the draft for publication. A public repository,
stable release and update feed are separate manual decisions.

The [modified-library rebuild guide](RELINKING.md) documents how a recipient
can substitute the bundled LGPL library; it does not replace the pending
distribution review.

For the first public candidate, use the **same production key** for the draft
and later updates. Test the downloaded draft APK as a fresh install without
ADB: open it through a TV browser, grant the source app's install permission,
complete first run, launch another app and use Back to return. Choosing the
system Home app, verifying the physical Home button and restoring the stock
launcher belong to the separate P0 test and require owner approval before starting.
Separately test a phone-to-TV file transfer on a
device without a browser. Record the exact receiving app and prompts. Do not
mark the one-APK install path verified from an ADB install alone. The optional
Shizuku setup is a separate test and is not part of the basic install path.

## Offline rehearsal from an archive

Use the archived unsigned APK, source ZIP and their checksum files with
`tools/rehearse_archive_signing.py`. Supply the trusted source ZIP SHA-256
from an independent record. The tool checks it before running any scripts
from the archive.

```sh
python3 tools/rehearse_archive_signing.py /path/to/candidate \
  --source-sha256 TRUSTED_SOURCE_ZIP_SHA256 \
  --sdk /path/to/android-sdk --java-home /path/to/jdk-17
```

The rehearsal restores a disposable key from a temporary copy, signs the
archived APK, and uses that archive's own scripts to assemble and validate
the local release assets. It also verifies that a different valid certificate
fails the original pin. Results describe the rehearsal. Production key
recovery, device installation and publication remain separate steps.

## Install page for the public release

The Pages job ends with a read-only HTTP smoke test. It checks the install page,
public media and a published file under `.well-known/`. It fails if private
paths or source maps return anything other than HTTP 403 or 404, or if a
blocked response contains source or configuration markers. The script logs
status and failure types without logging response bodies.

Run it manually with `python3 scripts/qa/check-production-security.py`.
For a known independent origin, add `--origin-ip ADDRESS` to repeat the same
checks with TLS and the original hostname preserved. Set the optional
repository variable `PAGES_ORIGIN_IP` to use that address in CI.
GitHub Pages currently provides the public host for this site. No separate
origin address is configured.

The scheduled run checks the live site daily after the workflow reaches
the default branch. If the Pages environment permits only `main`, dispatch
the workflow from `main` after publishing the stable release. A tag-triggered
run cannot deploy through a branch-only rule. Keep that rule in place.

`docs/index.html` is a Ukrainian/English install page designed for a TV remote
and a phone. It includes search/social metadata, two reviewed preview screens
and a short real transition recording. The final release-media review remains
open; see [screenshots](screenshots/README.md). The published download button,
release-file links and structured download metadata all use the exact release
tag verified during the Pages build. The page uses a separate, generated
background image. The app's alpine wallpaper remains a distinct asset.
The local page has been checked at TV and phone viewport sizes, including
keyboard focus and both languages; its download link cannot work until a
**stable** release with exactly that asset name is public.

The public `.github/workflows/pages.yml` deploys only the page, its preview
media, `robots.txt` and `sitemap.xml`. Pages is enabled from GitHub Actions at
`https://carpe-diem-agency.github.io/carpe-tv-launcher/`. Until a stable APK
exists, it publishes a source preview without a download action. A stable
release containing `carpe-tv.apk`, `SHA256SUMS`, `update.json` and the SPAKE2
source archive changes the page to installation mode only after Pages downloads
them and checks file hashes, the APK signature, and the update metadata
against the APK's embedded application ID, version, and minimum Android SDK.
The Xiaomi download appears only when the release also includes a verified
`carpe-tv-home.apk` with the same version and signer. Both APKs must have
debugging disabled. The release workflow separately
checks the certificate fingerprint against the repository Actions variable.
The displayed version and download URL stay aligned if GitHub later assigns
`latest` to a different tag.
Later source pushes repeat the same gate against the latest stable release.
Do not select branch `/docs` publishing
in parallel. The live APK download, Android installer, phone transfer, both
languages and rollback link still need final release testing. If the release
asset name changes, update the page, workflow check and instructions together.

After a public release, `python3 scripts/release_downloads.py` reports GitHub's
download count for the `carpe-tv.apk` asset. It does not identify devices or
users, and repeat downloads count again; it is not an installation count. No
launcher telemetry is needed for this report.

For each update, increase versionCode and keep the same application ID and
signing key. Do not use the debug key for a public release.
