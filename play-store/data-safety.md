# Play Console — Data safety answers

These answers match the current 9.0.3 app (no Health Connect integration yet).

## Overview

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No** |
| Is all of the user data collected by your app encrypted in transit? | Not applicable (no data is transmitted) |
| Do you provide a way for users to request that their data is deleted? | Yes — delete workouts in the app, clear app storage, or uninstall |
| Do you have a privacy policy? | Yes — `docs/privacy.html` |

## Data types

The app reads and stores fitness data **on the device only**:

- Distance, duration, strokes, stroke rate, pace, power, energy, resistance level
- Heart rate (from the rower, a Bluetooth/ANT+ chest strap, or the phone sensor)
- Workout history

This data is **not transmitted off the device by the app**. It is not collected or
shared for Data safety purposes. It leaves the app only when the user explicitly
chooses an export/share action (TCX, calendar, share sheet, or a future Health Connect
integration).

## Third parties

- No ads.
- No analytics.
- No crash reporting.
- No accounts.
- No social features.
- The app does not use Google Play Services for tracking.
- User-initiated exports go to the app/service the user selects; that service's own
  privacy policy applies.

## Permissions to explain in App content → Permissions

- Bluetooth / Nearby devices — connect to the rowing machine and heart-rate sensor.
- Location (Android 11 and below only) — required by Android for Bluetooth scanning on
  older versions. The app does not track location.
- Notifications — ongoing foreground-service notification while connected/rowing.
- Body sensors — optional phone heart-rate sensor.
- Calendar — optional workout export.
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
