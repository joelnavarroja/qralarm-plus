# Despertar (QRAlarm Plus)

Personal, unofficial fork of [QRAlarm](https://github.com/sweakpl/qralarm-android) by
[sweakpl](https://github.com/sweakpl), licensed under GPL-3.0 like the original. Not affiliated
with the original author. If you just want a great QR alarm, use the official app and support its
developer by buying QRAlarm PRO.

## What it adds

All additions live in `app/src/release/` and `ci/`; no upstream file is edited, so new upstream
versions merge without conflicts.

- **Guard while the alarm rings** (accessibility service): keeps the alarm screen in front, closes
  the power menu and quick settings, blocks lowering the volume. Emergency calls stay allowed. The
  guards release themselves after a configurable time (30/60/90 min).
- **App protection around alarm time**: from N hours before the alarm until it is dismissed, the
  app's info page (force stop, uninstall), the uninstall dialog and the guard's accessibility page
  are closed.
- **Rings again after a reboot**: if the phone is switched off while the alarm rings, it rings again
  when it starts.
- **Morning routine**: starts when the alarm is dismissed. Configurable steps (timer or "Done"
  button), each optionally opening a Spotify (or any) link that plays and pauses by itself.
- **Self-updating**: a GitHub Action merges upstream every day, builds, signs and publishes a
  release; the app checks once a day and installs it.

## How it is built

- `ci/plus.init.gradle` sets the package id (`com.sweak.qralarm.plus`) and a growing version code
  (`upstreamVersionCode * 10000 + run number`) without touching `build.gradle.kts`.
- `app/src/release/java/com/sweak/qralarm/plus/Upstream.kt` is the only file that uses upstream
  classes. If an upstream change breaks the build, the workflow opens an issue and the installed
  app keeps working.
- Secrets: `KEYSTORE_B64` (base64 of the signing keystore) and `KEYSTORE_PASSWORD`.
