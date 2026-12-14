# Releasing Midnight Positions on Google Play

## Already done in the app
- Targets Android 16 (API 36). 64-bit native libraries are 16 KB page-aligned; CI checks this on every build.
- Separate **play** build: no self-updater, no `REQUEST_INSTALL_PACKAGES`, AdMob banner on the home screen.
- Exact alarms use `SCHEDULE_EXACT_ALARM`, which the user allows in Settings. The restricted `USE_EXACT_ALARM` is not used.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` removed; the app opens the battery settings list instead.
- In-app prominent disclosure, shown right before the location and "Allow all the time" requests.
- First-run Terms and disclaimer acceptance. Terms, Privacy policy and Open-source licences under Settings → About & legal.
- Google UMP consent form for ads (UK/EEA/CH), with "Ad privacy choices" in Settings when required.
- OpenStreetMap credit on every map, and a User-Agent that identifies the app.
- "Delete all my data" in Settings.

CI uploads three files to each GitHub release:
- `MidnightPositions-play.aab`: upload this to Play Console.
- `MidnightPositions-play-test.apk`: the Play build with test ads, for trying on a phone.
- `MidnightPositions.apk`: the GitHub build (no ads, in-app updater).

## Before the first upload
1. **gradle.properties**: set `developerName`, `contactEmail`, and your real `admobAppId` and `admobBannerId`. Keep Google's test ids until the closed test is finished, so your own phone never clicks live ads.
2. **PRIVACY.md / TERMS.md**: replace the bracketed name and email. Use the PRIVACY.md link as the privacy policy URL in Play Console:
   https://github.com/chipsandmayo/MidnightPositions/blob/main/PRIVACY.md
3. **Play Console account**: pay the one-off $25 fee and complete identity verification. Personal accounts created after 13 Nov 2023 must run a **closed test with at least 12 testers, opted in for 14 days in a row**, before production.
4. **App signing**: let Google manage the app signing key (Play App Signing). Your `midnight-release.jks` becomes the *upload key*.
5. **AdMob**: create the app in AdMob and link it to the Play listing. Publish an `app-ads.txt` file on your developer website, which AdMob asks for.

## Play Console forms (App content)
- **Privacy policy**: the URL above.
- **Ads**: Yes, the app contains ads.
- **App access**: all features available without login.
- **Target audience**: 18 and over. Not designed for children.
- **Content rating**: complete the questionnaire (utility app, no user-generated content shared, no gambling).
- **Financial features**: none. The app doesn't provide financial services; the tax-days feature is a record-keeping aid.
- **Sensitive permissions → Location**: background location declaration. Feature: "Records the vessel's position at ship's midnight every day while the app is closed, for the user's own position log and UK 12 nm / tax-days records." Attach a short video (see below).
- **Foreground service permissions**: type *location*. Use: "Keeps the phone awake for up to 3 minutes at the daily capture time to get a GPS fix. A notification is shown." Video as below.

### Video for the location and foreground service declarations
Record a short phone screen video showing:
1. Home → the set-up card → **Allow** next to Location → the disclosure dialog → Continue → the permission prompt.
2. **Location "Allow all the time"** → the disclosure → Settings → "Allow all the time".
3. Settings → change the capture time to 2 minutes from now → lock the phone → the "Taking midnight position…" notification, then the confirm notification.

Upload it to YouTube (unlisted) or Google Drive and paste the link.

### Data safety form (draft: check against Google's own guidance for the AdMob SDK)
| Data type | Collected? | Shared? | Notes |
|---|---|---|---|
| Precise location | Yes | No | Sent to the phone's geocoder (Google) to look up the nearest town. Processed ephemerally, for app functionality. Positions themselves stay on the device. |
| Approximate location | Yes | Yes | By the AdMob SDK, from IP address. Advertising, analytics, fraud prevention. |
| Device or other IDs | Yes | Yes | Advertising ID, by AdMob. Advertising, analytics, fraud prevention. |
| App interactions / diagnostics | Yes | Yes | By AdMob (and limited ML Kit diagnostics). Analytics, fraud prevention. |
| Personal info (name, rank, vessel) | No | No | Typed by the user and stored only on the device. |
| Photos / files | No | No | Scanned on the device and not uploaded. |

- Data encrypted in transit: Yes (HTTPS).
- Users can request deletion: data is on the device, so "Delete all my data" in Settings, or uninstall.

Google's guidance for the AdMob SDK: https://developers.google.com/admob/android/privacy/play-data-disclosure

## Still worth doing
- Check the name "Midnight Positions" isn't already in use on Google Play or as a UK trademark.
- For many users, move the map to a tile provider (set `mapTileUrl` and `mapTileAttribution` in gradle.properties), because OpenStreetMap's free server may block heavy or commercial use.
- Phones that installed the GitHub APK must uninstall it once before installing from Play, because Play signs with its own key.
