# coxswain-ng

`coxswain-ng` is a modernized fork of [Coxswain](https://github.com/svenmeier/coxswain) by Sven Meier.
It is designed for Android 13 and later and for FTMS rowers that do not support the FTMS control point,
such as the **Kettler AquaRower 700** (the same FluidRower-family FTMS console).

- App name: **coxswain-ng**
- Application ID: **com.shahram7.coxswain**
- Version: **9.3.3** (`versionCode 916`)
- Minimum Android: **8.0** (API 26)
- Target Android: **16** (API 36)

The fork uses a unique content-provider authority (`com.shahram7.coxswain.gym`), so it can be installed
alongside the original `svenmeier.coxswain` app without uninstalling it.

## What is different from Coxswain 8.8

- Signed release APK (v2 signature) that installs on Android 13/14/15/16.
- Android 12+ BLE permissions (`BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT`), no location requirement for scanning.
- Modern foreground service type handling for Android 14+.
- App-specific storage, no `WRITE_EXTERNAL_STORAGE` requirement for traces/exports.
- **FTMS baseline**: rowers without a control point no longer need a physical reset. The app records the
  console's current distance/time/strokes/energy at program start and subtracts it, so a 500 m program
  starts at 0 and ends at 500 m.
- A console reset or counter wrap no longer discards the workout.
- Finish & save / Discard actions.
- Resistance level display, plus average power/stroke rate/pace parsing.
- "Share trace" action for sending a rower trace.
- Optional sync: Health Connect, Intervals.icu and Concept2 Logbook. Completed workouts can be written automatically after each workout, or uploaded manually.
- Self-contained build: the `propoid` library is bundled in `propoid/`.

## Building

Requirements:

- Android Studio with JDK 21 (the bundled JBR is fine)
- Android SDK 36 and build-tools 36
- A `local.properties` file pointing to the SDK
- A `keystore.properties` file and a keystore for release signing

Example `local.properties`:

```properties
sdk.dir=C:/Users/your-name/AppData/Local/Android/Sdk
```

Example `keystore.properties`:

```properties
storeFile=keystore/coxswain-ng.jks
storePassword=...
keyAlias=coxswain-ng
keyPassword=...
```

Build:

```bash
./gradlew assembleRelease
```

The signed APK is written to:

```text
app/build/outputs/apk/release/app-release.apk
```

> GitHub releases: attach only the signed APK. Do not attach the AAB — it is
> only for uploading to the Google Play Console.

Install it with:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

> The keystore and `keystore.properties` are intentionally ignored by Git. Back them up:
> Android will not install an update signed with a different key.

## Sync

Sync is optional and off by default. Open **Settings → Sync** to connect a service:

- **Health Connect** — write-only access to exercise sessions, distance, calories,
  heart rate, speed and power.
- **Intervals.icu** — paste your personal API key from
  https://intervals.icu/settings (Developer Settings).
- **Concept2 Logbook** — paste your personal token from
  https://log.concept2.com/profile → Edit Profile → Applications → Concept2 Logbook API
  integration.

API keys and tokens are stored in the app's private storage and can be removed with
**Disconnect**. Workouts are uploaded only to the services you enable.

> Concept2 requires applications that write results to use their development server and
> get approval before using the live API. The personal-token path is intended for
> personal use; if Concept2 rejects a write, contact ranking@concept2.com.

## Rower compatibility

The Kettler AquaRower 700 uses the same FTMS BLE module family as the FluidRower consoles.
The app reads the standard FTMS `Rower Data` characteristic (`0x2AD1`) and works without the
optional FTMS control point.

If a rower exposes a control point, the app still uses it best-effort. If it does not, the
baseline logic is used automatically.

The firmware file `Aomei00_dfu_202302232302.zip` is a Nordic nRF52 Secure DFU package for the
BLE module, not the Android app. Flashing it is optional and should only be done with the exact
module/board revision. The app-side compatibility does not require a firmware update.

## Migrating from the original Coxswain

The original app stores its database in public storage as `/sdcard/coxswain/gym`.
The recommended migration keeps workouts, graphs, programs and segments intact:

1. Open **Settings → Data → Import old Coxswain database**.
2. Select the file named `gym` from `/sdcard/coxswain/`.
3. Confirm. The app replaces its database with the old one and reloads.

For automated/scripted migrations, the app also imports a file placed at
`Android/data/com.shahram7.coxswain/files/coxswain/import-old-gym` on startup.

The old app and its database remain untouched. The previous coxswain-ng database
is kept as `gym.pre-import` next to the live database.

## Trace / diagnostics

Enable **Settings → Hardware → Trace**, row for a minute, then use **Settings → Hardware → Share trace**
to send the `waterrower.trace` file. The trace contains raw FTMS packets and decoded values.

## License

Coxswain is licensed under the Apache License 2.0; see `COPYING`. This fork keeps the original
copyright notices and adds its own changes under the same license.
