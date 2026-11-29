# Google Play publishing checklist for coxswain-ng

Everything that can be prepared from the code side is ready:

- Release AAB: `app/build/outputs/bundle/release/app-release.aab` (Play Console only)
- Signed APK for direct install: `coxswain-ng-9.2.0.apk`
- Privacy policy page: `docs/privacy.html`
- Store listing text: `play-store/listing.md`
- Data safety answers: `play-store/data-safety.md`
- Permission declarations: `play-store/permissions.md`

> **GitHub releases:** attach only the signed APK
> (`coxswain-ng-<version>.apk`). Do not attach the AAB. The AAB is only for
> uploading to the Google Play Console.

## What only you can do

Google requires the account owner to complete these steps. I cannot create the
developer account or accept the legal agreements for you.

1. **Create a Google Play Developer account** at
   https://play.google.com/console (one-time fee, identity verification).
2. **Decide account type**:
   - **Personal** accounts created after 13 Nov 2023 must run a **closed test with at
     least 12 testers for 14 days** before applying for production access.
   - **Organisation** accounts need a D-U-N-S number but do not have that 12-tester
     requirement.
3. **Upload the AAB** to the Play Console.
4. **Complete app content declarations** (privacy policy, ads, content rating, target
   audience, data safety, health apps, permissions).
5. **Upload store listing assets** (icon, feature graphic, screenshots).
6. **Run the required test track**, then apply for production.

## Play Console steps

### 1. Create the app

- App name: `coxswain-ng`
- Default language: English (United States)
- App or game: App
- Free or paid: Free
- Declarations: accept the developer program policies and US export laws.

### 2. Upload the AAB

- Release → Testing → **Internal testing** (or Closed testing for the 12-tester
  requirement).
- Create a new release.
- Upload `app-release.aab`.
- Release notes: see `changelog`.
- Play App Signing: let Google manage the app signing key. Keep the local upload
  keystore (`keystore/coxswain-ng.jks` + `keystore.properties`) safe; you need it for
  future uploads.

### 3. Store listing

Use `play-store/listing.md` for:

- App name
- Short description (80 characters max)
- Full description (4000 characters max)
- Category: Health & Fitness
- Contact email
- Privacy policy URL

Assets already prepared in this folder:

- `app-icon-512.png` — 512 × 512 app icon
- `feature-graphic.png` — 1024 × 500 feature graphic
- `screenshots/01-main.png` — main program list
- `screenshots/02-workout.png` — fullscreen workout
- `screenshots/03-settings.png` — settings / hardware

You can replace the icon and screenshots with your own branding later.

### 4. App content

- **Privacy policy**: host `docs/privacy.html` (GitHub Pages) and paste the URL.
- **Ads**: No.
- **App access**: no login is required. The app works without an account; a compatible
  rower is needed for live data.
- **Content rating**: complete the questionnaire. This is a fitness app; no violence,
  gambling, sexual content, or user-generated content.
- **Target audience**: 13+ (or 18+ if you prefer; the app is not directed at children).
- **Data safety**: use `play-store/data-safety.md`.
- **Health apps**: declare Health & Fitness, not a medical device. Include the medical
  disclaimer from the privacy policy.
- **Health Connect**: declare the write-only data types Exercise, Distance, Total
  calories burned, Heart rate, Speed and Power. Use `play-store/permissions.md` for
  the declaration text. The in-app rationale screen is
  `HealthConnectRationaleActivity`, and the privacy policy URL must match
  `docs/privacy.html`.
- **Government apps**: No.
- **Financial features**: No.
- **Permissions**: use `play-store/permissions.md` for the declaration text.

### 5. Testing and production

- Internal testing: up to 100 testers, fast.
- Closed testing: required for new personal accounts; 12 testers for 14 continuous days.
- Production: apply after the test requirement is met.

## Privacy policy hosting

The policy is in `docs/privacy.html`. The intended URL is:

```
https://shahram7.github.io/coxswain-ng/privacy.html
```

To enable it:

1. GitHub repo → Settings → Pages.
2. Source: **Deploy from a branch**.
3. Branch: `master`, folder: `/docs`.
4. Save.

If you prefer, any public HTTPS URL with the same content is acceptable.

## Versioning

Every Play upload needs a higher `versionCode`. It is currently `912`
(`versionName 9.2.0`) in `gradle.properties`. Bump both before each upload:

```properties
coxswain-versionCode=913
coxswain-versionName=9.2.1
```

## Build the AAB yourself

The AAB is only for the Play Console. Do not attach it to a GitHub release.

```bash
./gradlew bundleRelease
```

Output:

```text
app/build/outputs/bundle/release/app-release.aab
```

## Important notes

- Do not upload the old `svenmeier.coxswain` package. This is a new app with
  `com.shahram7.coxswain`.
- Keep the upload keystore and `keystore.properties` backed up. Losing them means you
  must request an upload-key reset from Google.
- The app is Apache 2.0; keep the `COPYING` file and attribution.
- If you add Health Connect later, update the Data safety form and the privacy policy.
