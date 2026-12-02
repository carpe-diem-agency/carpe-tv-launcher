# Stock Home control

Carpe TV shows the stock Google TV package in **Settings → Apps & background**.
Selecting its row now explains the current package state, offers Android's app
details, and provides the existing enable-only recovery action when the package
is disabled. It never disables Google TV from this screen.

## Why the disable switch is absent on the tested Stick

On Xiaomi `MiTV-AFMU1` / Android TV 14, a controlled attempt to disable
`com.google.android.apps.tv.launcherx` opened the OEM
`com.google.android.tungsten.setupwraith/.RecoveryActivity`. Choosing Carpe TV
for Home again did not prevent that route. The package was re-enabled. A
warning dialog alone would not make the operation safe or reversible for a
person without ADB access.

## Confirmed on MiTV-AFMU1 · 2026-12-01

On Android TV 14 build `UKG3.250826.001.V816.0.7.0.UZFAATK`, a read-only
check found Carpe TV `publicpreview` holding the Home role and Google TV
resolving `MAIN` / `HOME` at priority 2. Android reported no enabled or bound
accessibility service. The owner opened YouTube and pressed the physical
house button once. Google TV opened. A follow-up read showed Google TV's
`launcherx/.home.HomeActivity` as Android's top resumed activity. Video playback
was not reported. This fails the required direct return to Carpe TV on this firmware.

The connected Xiaomi remote profile `2717:32b9` uses
`/vendor/usr/keylayout/Vendor_2717_Product_32b9.kl`. It maps scan codes 102
and 172 to `HOME` and 216 to `ALL_APPS`. The physical press was confirmed
by its visible outcome. Its raw event was not captured.

| Route tried | Result |
| --- | --- |
| Android Home role | Carpe TV holds the role. The physical button from YouTube opens Google TV. |
| Disable the Google TV Home component only | Historical check. Android refused the component change. |
| Disable the entire Google TV package | Historical check. The OEM recovery activity opened. The package was restored. |
| Opt-in accessibility key filter | Historical experiment `757adfb`. Android Settings showed the service and reverted its switch to off. A diagnostic run with the service bound also did not intercept injected `ALL_APPS`. |
| Accessibility bridge in an APK | The old public candidate and a separate helper were blocked during ordinary TV Bro installation. [Play Protect test](PLAY_PROTECT_TEST.md). |

## Physical key filter · 2026-12-01

After the owner approved reversible device settings for P0, a disposable
key-only Accessibility probe bound on this same Xiaomi. The owner pressed the
physical house button from YouTube. The probe received HOME down/up with scan
code 172 and opened the installed Carpe TV preview. Android's activity log
shows a direct transition from YouTube to Carpe TV, with no intervening Google
TV activity resume in that press. The probe had no window access.

The script removed the probe and restored Accessibility to its prior off
state. The Android role still belongs to Carpe TV publicpreview. The system
HOME resolver still selects Google TV. This result proves physical-key
filtering on the tested unit. The system HOME route is independent.

The separate `homeKeyPreview` build is available with
`-PphysicalHomePreview :app:assembleHomeKeyPreview`. It advertises an opt-in
key filter only in that build type. When this variant holds the Home role,
the filter consumes the matched HOME down/up pair on MiTV-AFMU1 and passes
other keys through. Ordinary debug and release APKs exclude the service.
Disable the service to restore normal button behavior.

The integrated preview built with zero lint errors. On the Xiaomi, YouTube
opened from Carpe TV's favorite. The owner confirmed that physical Home after
playback returned directly to the YouTube tile. Activity timestamps independently
showed the direct return. A later UI hierarchy showed focus on Settings and
could not independently corroborate the tile focus at the moment of return.
The owner reported that waking the stick automatically showed Android TV.
After opening Carpe TV and then YouTube, the physical Home button opened Carpe
TV directly again. After reconnecting ADB, the activity log confirmed both the
stock screen on wake and the direct YouTube → Carpe TV transition at 01:29:52.
The key filter was still bound after wake. After an Android reboot the service
bound again and physical Home opened Carpe TV directly from YouTube and Shizuku.
Android reported focus on the YouTube tile after the Shizuku return.
The test package was then removed. Readback confirmed the prior Home role,
no enabled Accessibility service, and the unchanged Google TV resolver.

The owner found that the first key filter also consumed a Home hold. After
removing it, physical Home hold opened Google TV's Dashboard with Wi-Fi.
Android's notification-panel action opened the same Dashboard handler.
The updated preview maps a hold to that system action and a short press to
Carpe TV. If Android does not expose the panel action, both gestures retain
their normal system behavior.

The hold-aware build passed assembly and lint with zero errors. With the
preview active, the owner verified Home hold → Wi-Fi panel, Back → YouTube,
short Home → Carpe TV. Android logged the same sequence at 01:48:36–01:48:42.

### Combined candidate after sleep and reboot

The `93421f4` preview (0.2.74, version code 81) added the update shortcut and
the optional Shizuku startup setting to the hold-aware Home implementation.
The installed APK matched SHA-256
`c403d87dbbe3d4117e24b0c492bde8d85fbf51d6766c61ef6e73eb421ce8756d`.

- **Sleep and wake.** The owner confirmed the Wi-Fi panel, Back to YouTube,
  and short Home to the YouTube tile after using the physical power button.
  Android logged Dashboard → YouTube → Carpe TV at 02:09:01–02:09:06.
- **Android reboot.** The boot ID changed and the service bound again.
  Google TV was the first screen. The owner confirmed short Home opened
  Carpe TV, then confirmed both gestures and the YouTube tile after opening
  YouTube. Android recorded a direct YouTube → Carpe TV resume and an
  independent Dashboard resume. Focus after this reboot was owner-observed.
- **Rollback.** Removed the isolated package and its service. The previous
  role, empty enabled-service list, Google TV resolver, and running Shizuku
  server were verified. Google TV and the OEM recovery package stayed enabled.

The verified APK is on the SSD at
`/Volumes/CarpeTVEmulator/artifacts/p0-home-93421f4/carpe-tv-xiaomi-home-preview.apk`.
Its test signing certificate SHA-256 is
`9ab767edf593f55b77fb6665d489cab28a1d57b2428baccbc5c665eb07bef166`.
Use an authorized ADB session and confirm the isolated package
`agency.carpediem.tv.validation.homekeypreview` before installation. Its Home
role and its own key-filter service both need to be enabled. Capture the old
role and enabled services first. On rollback, disable just the preview
service, restore the previous role, remove the preview package and verify
stock Home. No stock or recovery package needs to be changed.

The ordinary release manifest excludes the service. This test used package-
specific Accessibility approval via ADB.

### Standard installation result

TV Bro downloaded the exact `93421f4` test-signed APK. The download SHA-256
matched the previously verified file. File Manager + opened it in Google
Package Installer with its existing installer permission. When Install was
selected, Play Protect blocked the package and displayed a warning about
access to sensitive data. The package was absent afterward. The download
and local forwarding were removed, and the previous Home role and
Accessibility state were read back.

Google documents this warning for browser and file-manager installs of apps
declaring sensitive capabilities, including Accessibility. The private
preview remains suitable for authorized developer testing. Ordinary
installation of this APK is blocked on the tested device. A normal release
needs a verified distribution channel, such as a Google Play review with
the Accessibility declaration and opt-in disclosure, or resolution of the
Play Protect classification through Google's developer process.
[Play Protect guidance](https://developers.google.com/android/play-protect/warning-dev-guidance)
· [Accessibility declaration](https://support.google.com/googleplay/android-developer/answer/10964491).

The Home preview adds an in-app disclosure under **Settings → Device → Home
screen → Home button on Xiaomi**. The user can agree and continue to Android
Accessibility settings. The service requires both the in-app consent and
the Android Home role before routing any Home press. **Stop handling Home**
revokes the in-app consent. The disclosure does not resolve the observed
installer block by itself.

If Google Play is selected as the distribution channel, the existing target
API 34 satisfies the current Android TV minimum. The store build would need
an Android App Bundle and Play-managed updates, since the current launcher
uses the restricted `REQUEST_INSTALL_PACKAGES` permission for its own updater.
Android TV and Accessibility reviews are still required.
[Android TV requirements](https://developer.android.com/training/tv/publishing/distribute)
· [Target API requirements](https://support.google.com/googleplay/android-developer/answer/11926878)
· [Play permission policy](https://support.google.com/googleplay/android-developer/answer/18265346).

### Local Play Home bundle

Build the separate Android TV package `agency.carpediem.tv.playhome` with
`./gradlew -PplayHome :app:bundlePlayHome :app:lintPlayHome`. It includes the
opt-in Home service and uses Google Play for app updates. The packaged
manifest removes the APK installer permission and updater entry points.
This package can coexist with the GitHub app and has its own settings.

The local unsigned bundle passed Bundletool validation, Android Lint and
the 16 KiB check for both 64-bit ABIs. The packaged Home service requires
Android's Accessibility binding permission and the Home alias remains
disabled until selected. Its artifact is
`/Volumes/CarpeTVEmulator/artifacts/p0-play-home/carpe-tv-play-home-unsigned.aab`.
SHA-256 `fd34aeb97113b9c2eba34c3cd8b8285e0f3c2e3efaa72d45975958653de16be3`.
Signing, submission and installation through Google Play remain open.

On the Xiaomi, the separate ADB-installed preview successfully opened the
OEM Accessibility screen after in-app consent. Android listed the service
under Services, and the system confirmation bound it without an ADB app-op
override. The same switch disabled it. The preview was removed and the
previous role and Accessibility state were verified. This verifies activation
after a developer install. Google Play installation remains untested.

In a separate run of the same consent-enabled APK (0.2.74, version code 81),
the owner enabled the service in Android settings. With the temporary preview
assigned the HOME role through ADB, a short press on the physical remote
returned directly from YouTube to Carpe TV. The activity log confirmed the
transition and the UI hierarchy confirmed focus on the YouTube tile. After
the test, the preview was removed and the previous role and Accessibility
settings were restored. The system HOME resolver still points to Google TV.

The current Play candidate also offers **Home button on Xiaomi** on the
welcome screen of the supported stick. This opens the same separate disclosure
with Cancel initially focused. Android Accessibility settings open only after
the user agrees. The action stays available under **Device → Home screen**.
The updated unsigned AAB is
`/Volumes/CarpeTVEmulator/artifacts/p0-play-home/carpe-tv-play-home-onboarding-unsigned.aab`.
SHA-256 `6aab089c1e8e142d7db79f6a5ed29bfd4dabae4a0453cb16b2fe028f35a8167d`.
Build, Lint (0 errors, 76 warnings) and Bundletool validation passed. The
packaged manifests, bundle configuration and native libraries match the
previous validated bundle.

On Xiaomi MiTV-AFMU1, a universal APK generated from this exact AAB with a
disposable local signing key was installed over ADB. A fresh launch showed
the new welcome action with **Explore first** focused. Opening the disclosure
focused **Cancel**. Cancelling brought back the welcome screen and left Android
Accessibility off. The Android chooser assigned the Play Home role when
**Set as Home app** was selected and confirmed. Google TV still resolved the
system HOME intent. The chooser listed two entries named Carpe TV because
both builds were present and marked the previous one as the current default.
The test package was removed and the prior Home role, Google TV resolver and
Accessibility state were verified. This run establishes the fresh welcome
flow and role selection through the UI after ADB installation.

After confirming the role, the Xiaomi firmware immediately brought Google TV
to the foreground. The welcome screen now orders setup accordingly: enable
the Home service, return to Carpe TV, select it as Home, then press Home on
the remote. The updated AAB is
`/Volumes/CarpeTVEmulator/artifacts/p0-play-home/carpe-tv-play-home-setup-order-unsigned.aab`.
SHA-256 `e626585efd382dc6d5aac1bf6311d68fe81a7ac844ef92867c5447d5ccda8a75`.
Lint (0 errors, 76 warnings) and Bundletool validation passed. On Xiaomi,
the APK generated from this AAB displayed the steps in the intended order,
opened Android Accessibility settings after consent and returned to the
welcome screen on Back. Cancelling the Home chooser kept the existing role.
Confirming assigned the test package the role and foregrounded Google TV.
The test left Android Accessibility off, removed the APK and verified the
restored Home role and resolver.

The latest Play build is labelled **Carpe TV Home** in Android. The Xiaomi
welcome instructions use that same label. On the physical stick, the native
chooser showed **Carpe TV Home** for the Play package and **Carpe TV** for
the existing package. Selecting **Carpe TV Home** gave the role to the
Play package. The test APK was removed and the previous role, Google TV
resolver and Accessibility settings were verified. The current unsigned
AAB is `/Volumes/CarpeTVEmulator/artifacts/p0-play-home/carpe-tv-home-unsigned.aab`.
SHA-256 `2ebf4794813478405f161b6510af5de30d87a4572305c71b2ea435079d6441ec`.
Bundletool and Lint passed (0 Lint errors, 76 warnings). The packaged
manifest changed only the application label.

Local signing of a copy of this exact AAB passed strict JAR verification
with a disposable RSA key and trust store. All 100 original file entries
matched byte for byte and the archived unsigned AAB kept its SHA-256.
The signed copy and temporary key were removed. The owner authorized
internal testing. Play Console access and the app's registered upload-key
status must be established before signing the upload.

For the Play Console Accessibility declaration, the applicable purpose is
app functionality. The service receives key events, acts only on the tested
Xiaomi remote's Home key and processes it on-device. It does not collect or
share key data or read the screen. The review video should show a fresh launch,
the disclosure and consent, enabling the service in Android settings, selecting
Carpe TV as Home, returning from an app with a short Home press, opening the Android panel with a long
press and disabling the feature. An internal Play test can verify store
installation on Xiaomi and both gestures after setup entirely through the UI.
The internal track alone does not establish approval for public distribution.
[Accessibility declaration](https://support.google.com/googleplay/android-developer/answer/10964491) ·
[Internal testing](https://support.google.com/googleplay/android-developer/answer/9845334).

## Owner's retained Xiaomi installation

The owner requested a durable local installation through ADB. A 0.2.74
(81) universal APK for `agency.carpediem.tv.playhome` was generated from the
verified AAB and signed with a durable local key for this installation.
APK SHA-256 `04cc31fae5741278b0c81ea8f996921d32fe3e6587a29269b0fa5b7bce49a43d`.
Signing certificate SHA-256
`732bf59e482a834bfafde909ef1710d3bb4d001839f388acfdd4f5433f5fde8c`.
Updates over ADB need that certificate. A future Play-delivered package
using a different app-signing certificate cannot replace this copy in place.

On the owner's MiTV-AFMU1, the native Accessibility switch enabled and bound
only the Carpe TV Home service. The Android Home chooser assigned the role to
**Carpe TV Home**. Both pre-existing Carpe TV packages remained installed.
An independent ADB readback matched the installed APK to the SHA-256 above,
confirmed the service was bound, and resolved the system HOME intent to
Google TV. PowerManager logged sleep at 22:08:47 on December 1 and wake by
the physical power button at 10:46:55 on December 2 (device time). Afterwards
the installed APK launched YouTube from its tile. At 10:50:16 Android
recorded a direct YouTube → Carpe TV Home transition initiated by the
installed package's UID with the Home service's explicit launch flags.
UI readback showed focus on the YouTube tile.

The owner confirmed both physical gestures after reboot on December 2.
Readback showed 113 seconds of uptime, completed Android boot, the same
APK SHA-256, the retained Home role and a bound Carpe TV Home service.
The activity log recorded Google TV first, YouTube, then Dashboard at
11:21:11, Back to YouTube at 11:21:16, and Carpe TV Home at 11:21:20
(device time). The installed package's UID initiated the final launch.
UI readback confirmed focus on the YouTube tile. The system HOME resolver
still pointed to Google TV. This verifies physical button routing after
reboot on the ADB-installed build.

The deployment was left active as requested. To return to the previous setup,
disable **Кнопка Home для Carpe TV** in Android Accessibility and select the
previous launcher in Android's Home settings. Google TV stayed installed.

## Recovery that works today

If Google TV is still enabled, choose it in Android's Home selection from
**Settings → Device → Choose another launcher**. If the package is disabled,
Carpe TV's **Enable Google TV and choose Home** action uses authorized Shizuku
access to enable only the verified Google TV package, checks the resulting
state, and opens the Android Home chooser. It does not delete app data.

If Carpe TV cannot open, the previously configured ADB recovery is documented
in [INSTALL.md](INSTALL.md) and [INSTALL.uk.md](INSTALL.uk.md).
Keep the stock package installed and its data intact.

## Requirements before adding disable support for another model

1. Identify the exact stock Home package and firmware, and verify another Home
   app remains selected and reachable using the physical remote.
2. Record the stock package's per-user enabled state and retain a recovery path
   that works even if Carpe TV fails to start. A reinstallable APK alone is not
   sufficient.
3. Implement a device-specific, allowlisted Shizuku transaction: disable only
   the identified stock Home package, immediately verify the resulting Home
   route, and restore the original package state on failure or timeout.
4. Show the exact package, effect, recovery steps, and an explicit confirmation
   before the mutation. Do not make it automatic on installation or startup.
5. Test Home, cold launch and rollback on that model before exposing the switch
   to its users. Xiaomi `MiTV-AFMU1` remains excluded unless new firmware
   evidence overturns the recovery-screen result.
