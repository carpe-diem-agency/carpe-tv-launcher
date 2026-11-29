# Rebuilding Carpe TV with a modified SPAKE2 library

Carpe TV includes `spake2-android` 2.2.1 through the optional local system
setup feature. The library is LGPL-3.0. This page describes the tested
**technical** path from modified library source to an installable APK. It is
not a conclusion that every distribution requirement has been met; the
[release checklist](PUBLICATION.md) keeps that review open.

## Materials

- The source for the **same Carpe TV release tag** as the APK. A GitHub release
  must also contain `spake2-java-2.2.1-with-submodule.tar.gz` and `SHA256SUMS`.
  Verify the archive against the checksum before editing it. The staged archive
  in this repository contains the exact upstream tag and its native submodule.
- JDK 17, Android SDK Platforms 34 and 35, Android Build Tools 35.0.0 and
  36.0.0, NDK 27.2.12479018, and CMake 3.22.1. The exact tool installation
  and build commands are in
  [the source-build workflow](../.github/workflows/spake2-source-check.yml).
- A signing key of your own for installing the modified APK. Never use the
  Carpe TV production key or distribute a private key with source.

## Build and inspect

Download `carpe-tv.apk`, `SHA256SUMS` and the SPAKE2 source archive from the
same release. In that download directory, check the files and extract the library:

```sh
sha256sum -c SHA256SUMS
tar -xzf spake2-java-2.2.1-with-submodule.tar.gz
```

On macOS, use `shasum -a 256 -c SHA256SUMS`. Use a clean checkout of the
same Carpe TV tag for the application. Edit the extracted library source.
For a native change, use the files under `android/src/main/cpp/spake2-c/`.
Then build the library's AAR:

```sh
cd /path/to/spake2-java-2.2.1
./gradlew --no-daemon :android:assembleRelease
```

Build Carpe TV with the replacement AAR. The `spake2Aar` property excludes
the published transitive library and inserts this one:

```sh
cd /path/to/carpe-tv-launcher
./gradlew --no-daemon :app:assembleRelease \
  -Pspake2Aar=/path/to/spake2-java-2.2.1/android/build/outputs/aar/android-release.aar
```

The resulting `app/build/outputs/apk/release/app-release-unsigned.apk` is
**not installable** until signed. Verify the packaged libraries and assets:

```sh
python3 scripts/verify_spake2_relink.py \
  /path/to/spake2-java-2.2.1/android/build/outputs/aar/android-release.aar \
  app/build/outputs/apk/release/app-release-unsigned.apk
python3 scripts/check_release_apk.py app/build/outputs/apk/release/app-release-unsigned.apk
```

The verifier compares the native binaries for all four ABIs byte for byte.
The signed-release workflow uses the same verifier after signing. The
source-build workflow can also check a test-only marker from modified source.

## Sign and install the modified build

On a test device with an unused application ID, build the APK, then sign it
with your own key. The following commands use the Android SDK Build Tools
and prompt for passwords locally. Skip key generation if you already have a
test signing key.

```sh
keytool -genkeypair -keystore relink-test.jks -alias relink-test -keyalg RSA -keysize 3072 -validity 3650
build_tools="$ANDROID_HOME/build-tools/36.0.0"
"$build_tools/apksigner" sign --ks relink-test.jks --ks-key-alias relink-test \
  --out modified-carpe-tv.apk app/build/outputs/apk/release/app-release-unsigned.apk
"$build_tools/apksigner" verify --verbose modified-carpe-tv.apk
"$build_tools/aapt" dump badging modified-carpe-tv.apk | head -n 1
```

Check the application ID printed by the last command against the installed
apps on the test device. An APK with your key cannot update an app signed
with the Carpe TV production key. For a side-by-side test, choose an unused
application ID in your local copy of `app/build.gradle` and rebuild, sign and
check the APK again. `-PisolatedPreview` selects the fixed suffix
`.publicpreview`, which can already be in use.

Install the signed APK on the test device with the Android package
installer, or with the SDK's `adb install modified-carpe-tv.apk` on a device
you have authorized for debugging. Launch Carpe TV from the Apps list.
This test requires no change to the Android Home role.

The bundled [LGPL-3.0](../app/src/main/assets/licenses/SPAKE2-LGPL-3.0.txt)
covers the SPAKE2 library, including modification and reverse engineering
to debug those modifications under the license's terms.

The [source record](SPAKE2_SOURCE.md) documents successful clean-runner builds,
all four library matches, and an isolated signed device test using a modified
native marker. The public release checklist records the current status of the distribution review.
