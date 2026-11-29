# Play Console — Data safety answers

These answers match the current 9.2.0 app with optional Health Connect,
Intervals.icu and Concept2 Logbook sync.

## Overview

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **Yes — only when the user connects a sync service or exports a workout** |
| Is all of the user data collected by your app encrypted in transit? | **Yes — Health Connect is on-device; Intervals.icu and Concept2 use HTTPS** |
| Do you provide a way for users to request that their data is deleted? | Yes — disconnect a service in Settings → Sync, delete workouts in the app, clear app storage, or delete data in the connected service |
| Do you have a privacy policy? | Yes — `docs/privacy.html` |

## Data types

The app reads and stores fitness data on the device:

- Distance, duration, strokes, stroke rate, pace, power, energy, resistance level
- Heart rate (from the rower, a Bluetooth/ANT+ chest strap, or the phone sensor)
- Workout history

The app does not send this data to the developer. It leaves the app only when the user
chooses an export/share action or connects a sync service.

Optional sync targets:

- **Health Connect** — on-device Android health store. If the user also connects the
  Google Health app, Google Health may copy the data to the user's Google account.
- **Intervals.icu** — receives workout data (TCX) when the user connects a personal API key.
- **Concept2 Logbook** — receives a workout result when the user connects a personal token.

API keys and tokens are stored in the app's private storage and are not sent to the
developer.

## Third parties

- No ads.
- No analytics.
- No crash reporting.
- No developer-operated server or Coxswain account.
- Optional user-connected services (Health Connect/Google Health, Intervals.icu,
  Concept2 Logbook) receive data only after the user connects them.
- User-initiated exports go to the app/service the user selects; that service's own
  privacy policy applies.

## Permissions to explain in App content → Permissions

- Bluetooth / Nearby devices — connect to the rowing machine and heart-rate sensor.
- Location (Android 11 and below only) — required by Android for Bluetooth scanning on
  older versions. The app does not track location.
- Notifications — ongoing foreground-service notification while connected/rowing, plus
  optional sync failure notifications.
- Body sensors — optional phone heart-rate sensor.
- Calendar — optional workout export.
- Health Connect — optional write-only access to Exercise, Distance, Total calories
  burned, Heart rate, Speed and Power.
- Internet — only used for optional uploads to Intervals.icu and Concept2 Logbook.
- Foreground service (connected device/data sync) — keeps the Bluetooth connection and
  workout running while the screen is off or another app is open.

## Health apps declaration

- Category: **Fitness / Health & Fitness**
- Is this a medical device? **No**
- Does it diagnose, treat, cure or prevent disease? **No**
- Include the medical disclaimer from the privacy policy in the listing.

## Ads

- Contains ads: **No**

## Content rating

Complete the questionnaire. Expected result: Everyone / PEGI 3, no user-generated
content, no violence, no gambling, no sexual content, no drugs.

## Target audience

- 13+ (not directed at children)
- The app is a fitness tool; it is not designed for children.

## News / COVID / government / financial

- Not a news app.
- Not a government app.
- No financial features.
