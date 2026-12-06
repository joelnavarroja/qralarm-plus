# Despertar (QRAlarm Plus)

Personal, unofficial fork of [QRAlarm](https://github.com/sweakpl/qralarm-android) by
[sweakpl](https://github.com/sweakpl), licensed under GPL-3.0 like the original. Not affiliated
with the original author. If you just want a great QR alarm, use the official app and support its
developer by buying QRAlarm PRO.

## Install

1. On the phone, open [the latest release](../../releases/latest) and download `despertar-plus.apk`.
2. Open it and allow installing from the browser. If Play Protect warns, choose "Install anyway".
3. Open **Despertar · Ajustes** and follow "Configuración inicial". If the accessibility switch is
   greyed out: Settings → Apps → Despertar → ⋮ → "Allow restricted settings".

The app checks this repository once a day and installs new releases by itself. The first update after installing
by hand may ask for confirmation once; after that updates install silently, never near alarm time.

## What it adds

All additions live in `app/src/release/` and `ci/`; no upstream file is edited, so new upstream
versions merge without conflicts.

| Module (`app/src/release/java/com/sweak/qralarm/plus/`) | What it does |
| --- | --- |
| `guard/` | Accessibility service. While the alarm rings: keeps the alarm screen in front, closes the power menu and quick settings, blocks lowering the volume (emergency calls stay allowed). Around alarm time and during app-blocking hours: stops force-stop, uninstall, clearing storage, switching the guard off, changing the clock and opening developer options; warns if the guard is switched off anyway. A trusted clock ignores time set by hand. Rings again after a reboot. |
| `wake/` | Wake-up check: N minutes after dismissing, "still awake?"; no tap in 90 s → the alarm rings again. |
| `routine/` | Morning routine (starts on dismissal) and night routine (fixed time or with the bedtime reminder). Steps: timer, "done" button, or scan a code. In the morning, a code not scanned in time makes the alarm ring again (QR chain: bathroom → kitchen → …). Steps can open a Spotify link that plays and pauses by itself. |
| `focus/` | App blocking during set hours (chosen apps or the whole phone except essentials). Also blocks their Lite/modded versions, their websites in browsers, and split screen / picture-in-picture. Scanning the unlock code opens them for a few minutes, after a wait and up to N times a night. |
| `sleep/` | Bedtime reminder counted back from the next alarm (hours of sleep + 15 min). |
| `stats/` | Mornings log: minutes to get up, snoozes, routine done, streak, and why a morning went wrong. |
| `scan/` | Own QR/bar code scanner (CameraX + ZXing). |
| `update/` | Daily self-update from this repository's releases. |
| `ui/` | Home screen (next alarm, mornings, modules) and one screen per module. `UpstreamUi.kt` is the only UI file that uses upstream code (theme, alarms screen). |
| `Upstream.kt` | The only file that uses upstream classes. |

## How it is built

- `.github/workflows/plus.yml` runs every day: merges upstream `master`, builds the release APK
  with `--init-script ci/plus.init.gradle`, signs it and publishes a release `plus-<versionCode>`.
  If nothing changed it does nothing; if the build breaks it opens an issue and installed apps
  keep the previous version.
- `ci/plus.init.gradle` sets the package id (`com.sweak.qralarm.plus`) and a growing version code
  (`upstreamVersionCode * 10000 + run number`) without touching `build.gradle.kts`.
- Secrets: `KEYSTORE_B64` (base64 of the signing keystore) and `KEYSTORE_PASSWORD`.

### Build it yourself

Requirements: JDK 21 and the Android SDK (Android Studio installs both).

```bash
git clone https://github.com/joelnavarroja/qralarm-plus.git
cd qralarm-plus
# keystore.properties: storeFile=<path to .jks>, storePassword, keyAlias, keyPassword
./gradlew :app:assembleRelease --init-script ci/plus.init.gradle
# → app/build/outputs/apk/release/app-release.apk
```

An APK signed with a different key cannot update one installed from the releases: uninstall first.

### When upstream breaks the build

Fix `Upstream.kt` (the only place that touches upstream code) and push to `main`; the workflow
builds and publishes on every push.
