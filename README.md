# BodyTempGauge

Android app for the **Xiaomi Miaomiaoce MMC-T201-2** (and MMC-T201-1) wearable body
thermometer. It listens to the thermometer's Bluetooth LE advertisements — no pairing or
connection needed — and shows:

- **Gauge (skin sensor) temperature**, **body temperature**, or **both** — switchable on the main screen
- **Battery level** of the gauge
- **Background monitoring** with a configurable **fever alert** notification
- UI in **English** and **Russian**, °C or °F

## How it works

The thermometer continuously broadcasts Xiaomi **MiBeacon** service data (UUID `0xFE95`).
Each frame carries object `0x2000` with two raw thermistor readings (skin side and
environment side) plus a battery byte. Body temperature is not transmitted by the device;
it is estimated from both sensors (dual heat flux) with the empirical formula derived by
the community in [ble_monitor issue #264](https://github.com/custom-components/ble_monitor/issues/264) —
the same formula Home Assistant's ble_monitor uses:

```
body = 3.71934e-11 * exp(0.69314 * temp1) - 1.02801e-8 * exp(0.53871 * temp2) + 36.413
```

The gauge never transmits a computed body temperature: the official app calculates it
on the phone from this same sensor pair. Both apps read the gauge purely from its BLE
advertisements — no pairing or GATT connection is required.

The parsers and decoders live in the pure-Kotlin `:core` module and are covered by unit
tests with real captures (advertisement from issue #264).

## Project structure

| Module            | Contents |
|-------------------|----------|
| `:core`           | Pure JVM Kotlin: MiBeacon parser, T201 decoder, threshold state machine, settings-sync snapshot/merge policy, models. No Android dependencies. |
| `:common-android` | Shared Android library used by both apps: BLE scan (`BleEngine`), in-memory reading hub, DataStore settings, and phone↔watch settings sync over the Wearable Data Layer. |
| `:app`            | Phone app: Jetpack Compose UI, BLE scanning, foreground monitoring service, fever alerts. |
| `:wear`           | **Wear OS companion**: Compose-for-Wear UI, its own BLE advertisement scan and monitoring service, local alerts, and settings sync with the phone. |

### Wear OS companion

The watch app reads the thermometer **directly** over BLE advertisements (it does not proxy
through the phone), shows the same temperatures, and raises the same fever / low-temperature
alerts. Alarm thresholds, the selected gauge, display mode, °F and alerts-on/off are **synced
both ways** with the phone over the Wearable Data Layer — change them on either device and the
other follows (last-write-wins). To spare the watch battery, background monitoring
**auto-disables** after a configurable number of minutes with no reading from the gauge
(default 5 minutes, or *Off* to never auto-disable) — set it in the watch's Settings. The Wear app installs and runs standalone (declared
`com.google.android.wearable.standalone`); it shares the phone's `applicationId`
(`com.bodytempgauge`) and signing key, which the Data Layer requires for pairing. Build it with
`./gradlew :wear:assembleDebug` (APK at `wear/build/outputs/apk/debug/`).

It also provides a **"Temperature" tile** (long-press the watch face → add tile) showing the
current body temperature — coloured by the warning/alert bands — with the gauge temperature and
battery below, and a **"Body temperature" watch-face complication** that can be assigned to any
short- or long-text slot on the clock screen (long-press the watch face → customize →
complications). Tapping either opens the app.

## Building

Requirements: JDK 17+, Android SDK (compileSdk 35). Open in Android Studio, or:

```
./gradlew :app:assembleDebug     # APK at app/build/outputs/apk/debug/
./gradlew :core:test             # protocol unit tests, no Android SDK needed
```

In environments without the Android SDK / access to `dl.google.com`, set `SKIP_ANDROID=1`
to work with `:core` alone (`SKIP_ANDROID=1 ./gradlew :core:test`).

### Release / Play Store builds

```
scripts/build-release.sh          # release APKs (adb-installable)
scripts/build-release.sh bundle   # .aab bundles for Play Console upload
```

Release builds are minified (R8). With a `keystore.properties` in the repo root (copy
`keystore.properties.example` and point it at your upload keystore) they are signed with
the real upload key; without it they fall back to the debug key, which is fine for
sideloading but not for Play. Both apps must share one key — the Wearable Data Layer
only pairs identically-signed packages. The wear module uses version codes 100000+ so
both bundles can live in one Play listing.

### GitHub Releases (CI)

Pushing a version tag builds both release APKs with GitHub Actions
([`.github/workflows/release.yml`](.github/workflows/release.yml)) and publishes them,
with `SHA256SUMS`, as a GitHub Release:

```
git tag v1.2.3 && git push origin v1.2.3
```

The `:core` tests run first; a failure stops the release. The tag sets the version:
`vX.Y.Z` (X ≤ 9, Y and Z ≤ 99) gives versionName `X.Y.Z` and versionCode
`X*10000 + Y*100 + Z` (watch: `100000 +` that); a suffix such as `v1.3.0-beta1` makes a
pre-release with the same versionCode. Locally the same is
`-PappVersionName=1.2.3 -PappVersionCode=10203`; without them builds are `1.0` / 1.

To sign releases with the upload key, add these repository secrets
(*Settings → Secrets and variables → Actions*):

| Secret              | Value                                              |
|---------------------|----------------------------------------------------|
| `KEYSTORE_BASE64`   | the keystore file, `base64 -w0 upload-keystore.jks` |
| `KEYSTORE_PASSWORD` | `storePassword`                                    |
| `KEY_ALIAS`         | `keyAlias`                                         |
| `KEY_PASSWORD`      | `keyPassword`                                      |

Without them the workflow still publishes, but signed with a debug key generated on the
runner: such a release cannot be installed over a previous one (or over a build signed
with any other key) without uninstalling first.

The privacy policy served to users lives in [`docs/privacy-policy.md`](docs/privacy-policy.md)
([русская версия](docs/privacy-policy.ru.md)) — publish `docs/` with GitHub Pages so the
in-app link and the Play listing can point at it.

## Usage

1. Grant the Bluetooth permission on first launch.
2. Pick your thermometer from the list (it must be broadcasting — insert the battery).
3. Main screen: switch between *Gauge / Body / Both*, watch battery and signal.
4. Toggle *Background monitoring* to keep measuring with the app closed; configure the
   fever alert threshold in Settings.

## Disclaimer

This is not a medical device application. The body temperature estimate comes from a
community-derived formula and may differ from the official app. Do not use it for
medical decisions.
