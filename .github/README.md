<div align="center">

# Despertar — the QR alarm clock that makes you *get up* and *stay up*

**Open-source Android alarm clock for heavy sleepers: scan a QR code to stop it, prove you're still awake, run your morning routine, and earn the rewards you promised yourself.**

[![Latest release](https://img.shields.io/github/v/release/joelnavarroja/qralarm-plus?label=download&color=orange)](../../releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](#compatibility)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](#how-it-is-built)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](../LICENSE.md)
[![No ads · no tracking](https://img.shields.io/badge/ads%20%26%20trackers-none-success)](#privacy)
[![GitHub stars](https://img.shields.io/github/stars/joelnavarroja/qralarm-plus?style=social)](../../stargazers)

<img src="screenshots/good-morning.jpg" width="200" alt="Good morning screen: up in 52 seconds, +100 points and new record"/>
<img src="screenshots/rewards.jpg" width="200" alt="Rewards: a photo of your prize revealed day by day, piggy bank and progress"/>
<img src="screenshots/progress.jpg" width="200" alt="Progress charts: this week vs last week, time to get up, days won"/>
<img src="screenshots/app-blocker.jpg" width="200" alt="App blocker with schedules and a QR unlock code"/>

**[⬇ Download the APK](../../releases/latest)** · [Features](#features) · [Compatibility](#compatibility) · [FAQ](#faq) · [Español](#en-español)

</div>

---

## Why Despertar is different

Most alarm apps stop at *waking you up*. You dismiss the alarm, lie down "for one minute" and wake up an hour later. Despertar is built around what actually happens after the alarm:

1. **You can't turn it off from bed.** Stop it only by scanning a QR or barcode you placed far away (bathroom, kitchen…).
2. **It checks you didn't go back to sleep.** Minutes later it asks *"still awake?"* — no answer, and the alarm rings again.
3. **It walks you through your morning.** A step-by-step routine (squats counted by the accelerometer, timers, a cold-water step, scanning a code in the kitchen) starts the moment you get up.
4. **It makes it hard to cheat.** While the alarm rings, an accessibility guard keeps the alarm screen in front and blocks the power menu, volume-down, force-stop, uninstall and clock changes.
5. **It turns mornings into a game you want to win.** Points, 30 levels, 20 medals, streaks, charts of how much faster you get up — and **real rewards** you set yourself.
6. **Never miss twice.** One bad day is fine; two in a row is how habits die. The app tracks your *key day*, warns you in the evening and celebrates when you rescue it.

It is a personal, unofficial fork of [QRAlarm](https://github.com/sweakpl/qralarm-android) (GPL-3.0) that grew into a full **wake-up, morning-routine and focus system**.

## Features

### ⏰ Wake up for real
- **QR / barcode alarm** — dismiss only by scanning your code. Built-in CameraX + ZXing scanner.
- **"Still awake?" check** — re-rings if you don't confirm a few minutes after dismissing.
- **Alarm guard** — keeps the alarm on top, blocks power menu, quick settings and volume-down (emergency calls always allowed). Rings again after a reboot.
- **Silence while scanning** — the alarm goes quiet for a few seconds while you aim the camera, with vibration so you don't lose it.
- **Honest stats** — "up in X min" counts until you *really* got up, even if the alarm rang again.

### ☀️ Morning & night routines
- Steps with **timer**, **"done" button**, **scan a code** (QR chain: bathroom → kitchen → …), or **movement**: 1–60 squats or 10–500 steps counted by the phone's sensors.
- The alarm sound keeps playing **until it detects you moving**, then goes silent.
- Music per step (local songs or a Spotify link that plays and pauses by itself), pause/resume, night routine at a fixed time or before bed.
- **Wake-up tips** with one-tap "add to my routine" (natural light, cold water, squats, QR away from bed…).

### 🏆 Progress, rewards & motivation
- **Points, 30 levels and 20 medals** (bronze → gold) for speed, consistency, no snoozing, perfect weeks, rescued key days…
- **"Your improvement" charts** — this week vs last week, this month vs last month, now vs your first mornings, last 21 mornings and days won per week.
- **Rewards you configure** — *"1 week: breakfast out", "1 month: €30", "6 months: that jacket"*. Count days won, fast mornings or routines done.
  - Add a **photo** of the prize: it starts blurred and grey and **comes into colour as you get closer**.
  - Write **why you want it**; the app shows it back to you when it matters.
  - **Redeem** it with a celebration screen, keep a **piggy bank** of money earned and a **wall of achievements**.
  - Estimated date at your current pace, evening reminders when you're one day away.
- **Never miss twice** — streaks that forgive one miss but not two, key-day alerts and the *Phoenix* medal for comebacks.

### 🎯 Focus during the day
- **App blocker** with schedules, also blocking Lite/modded versions, their websites and split screen. Unlock with your QR code after a wait, a few times per block.
- Time limits per app, app-usage overview, **Pomodoro** timer.
- Daily plan ("3 things that would make today worth it"), daily and **weekly commitments** you tick off, mind training and a personal code.

### 🌙 Sleep
- Bedtime reminder counted back from your next alarm, night colours, night routine.

### 🔧 The app itself
- Self-updates daily from this repository's releases (never close to alarm time).
- Full backup & restore (alarms, settings, photos) to a single file.

## Compatibility

| | |
| --- | --- |
| **Android version** | Android 8.0 Oreo (API 26) up to Android 17 (API 37) |
| **Devices** | Android phones (designed for the phone you carry around in the morning) |
| **Google Play Services** | Not required — works on de-Googled ROMs (LineageOS, GrapheneOS, /e/OS…) |
| **Camera** | Required for QR/barcode scanning |
| **Accelerometer / step counter** | Optional — used to count squats and steps |
| **Accessibility service** | Optional but recommended — powers the alarm guard and the app blocker |
| **Languages** | App UI in Spanish 🇪🇸 (this README in English and Spanish) |

**Battery-saving tips:** on Xiaomi/MIUI/HyperOS, Samsung One UI, Huawei, Oppo/ColorOS and OnePlus, allow *autostart* and set battery usage to *unrestricted* for Despertar so alarms are never delayed. See [dontkillmyapp.com](https://dontkillmyapp.com).

## Install

1. On your phone, open [the latest release](../../releases/latest) and download `despertar-plus.apk`.
2. Open it and allow installing from the browser. If Play Protect warns, choose **Install anyway**.
3. Open **Despertar · Ajustes** and follow *Configuración inicial*. If the accessibility switch is greyed out: Settings → Apps → Despertar → ⋮ → *Allow restricted settings*.

The app checks this repository once a day and installs new releases by itself.

## Privacy

No ads, no analytics, no account, no cloud. Everything (mornings, rewards, photos) stays on your phone. The only network request is the daily check for a new release on GitHub.

## FAQ

**What's the best alarm clock for heavy sleepers who snooze?**
One you can't dismiss from bed. Despertar requires scanning a QR code placed in another room, then checks you're still awake and starts your routine.

**Can I stop the alarm without the QR code?**
Not easily — that's the point. Emergency calls always work.

**How is it different from QRAlarm?**
QRAlarm is a great, focused QR alarm (use the official one and support its developer!). Despertar adds the wake-up check, alarm guard, routines, rewards, progress, app blocker and focus tools on top, without modifying any upstream file.

**Does it work offline?**
Yes, completely. Internet is only used for updates.

**Is it free?**
Yes, free and open source under GPL-3.0.

## How it is built

Kotlin + Jetpack Compose. All additions live in `app/src/release/` and `ci/`; **no upstream file is edited**, so new QRAlarm versions merge without conflicts.

| Package (`app/src/release/java/com/sweak/qralarm/plus/`) | What it does |
| --- | --- |
| `guard/` | Accessibility guard around alarm time and blocking hours; trusted clock; re-ring after reboot. |
| `wake/` | "Still awake?" check and the Good-morning screen. |
| `routine/` | Morning/night routines, movement counter, per-step music. |
| `stats/` | Mornings log, points, levels, medals, rewards and "never miss twice" ledger. |
| `focus/` | App blocker, limits, usage, Pomodoro. |
| `mind/`, `plan/` | Daily plan, commitments, practice, celebrations. |
| `sleep/`, `night/` | Bedtime reminder and night mode. |
| `scan/` | QR/barcode scanner (CameraX + ZXing). |
| `update/`, `backup/` | Self-update from releases; backup/restore. |
| `ui/` | Home screen and module screens. |
| `Upstream.kt` | The only file that touches upstream classes. |

`.github/workflows/plus.yml` runs daily: merges upstream `master`, builds with `--init-script ci/plus.init.gradle`, signs and publishes a `plus-<versionCode>` release.

### Build it yourself

Requirements: JDK 21 and the Android SDK.

```bash
git clone https://github.com/joelnavarroja/qralarm-plus.git
cd qralarm-plus
# keystore.properties: storeFile=<path to .jks>, storePassword, keyAlias, keyPassword
./gradlew :app:assembleRelease --init-script ci/plus.init.gradle
# → app/build/outputs/apk/release/app-release.apk
```

An APK signed with a different key can't update one installed from the releases: uninstall first.

## En español

**Despertar** es un despertador para Android, libre y sin anuncios, para quienes se duermen o aplazan la alarma: solo se apaga **escaneando un código QR**, comprueba que **sigues despierto**, te guía con tu **rutina de mañana** (sentadillas contadas por el móvil, luz, agua fría…), bloquea apps que te distraen y convierte cada mañana en un juego con **puntos, niveles, medallas y premios reales** que tú eliges: con foto que se va revelando, hucha y muro de logros. Su regla de oro: **nunca falles dos días seguidos**.

Compatible con Android 8.0 o superior, sin Google Play Services. [Descarga el APK](../../releases/latest).

## Credits & license

Based on [QRAlarm](https://github.com/sweakpl/qralarm-android) by [sweakpl](https://github.com/sweakpl). Unofficial and not affiliated with the original author. Licensed under [GPL-3.0](../LICENSE.md).

⭐ **If Despertar helps you get up, star the repo** — it helps other heavy sleepers find it.

<sub>Keywords: QR code alarm clock · barcode alarm · alarm for heavy sleepers · anti-snooze alarm · wake up challenge · morning routine app · habit tracker · gamified habits · reward yourself · never miss twice · app blocker · digital wellbeing · Pomodoro · open source Android alarm · despertador QR · despertador para dormilones · rutina de mañana.</sub>
