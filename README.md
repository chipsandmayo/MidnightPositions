# Midnight Positions

Android app (Kotlin, Jetpack Compose) that records your vessel's position at ship's midnight from the phone's GPS. It asks you to confirm each one and exports signed-off PDFs for the Master.

## Google Play

The **play** build (app bundle in each release) has a small AdMob banner and updates through Play. See [PLAY_RELEASE.md](PLAY_RELEASE.md) for the release checklist. [Privacy policy](PRIVACY.md) · [Terms of use](TERMS.md)

## Download

**[MidnightPositions.apk (latest)](https://github.com/chipsandmayo/MidnightPositions/releases/latest/download/MidnightPositions.apk)**

Open the link on your phone and install it. If asked, allow installs from your browser. All builds are on the [Releases page](https://github.com/chipsandmayo/MidnightPositions/releases).

## Features

- **Automatic midnight fix**: at 00:00 ship's time (you can change the time) the app wakes up and takes a GPS fix. It saves the fix as *awaiting confirmation*.
- **Notification**: shows the position, with **Confirm**, **Check map** and **Edit** buttons.
- **Check before committing**: the position opens on a map (OpenStreetMap), or in your maps app for offline maps.
- **Manual entry**: if the fix is wrong or missing, enter the position as decimal degrees (54.49724°N), degrees and decimal minutes (54°29.834'N) or degrees, minutes and seconds (54°29'50.08"N). You can also paste a position in any format, including survey-log styles such as `54;29;50.07626N, 4;27;13.43024W`. Settings → Position format chooses how positions are displayed.
- **Pick on the map**: add or correct a position by dragging the map (or tapping a spot) to put a crosshair on it. It's in the add/edit dialog (**Pick on map**), on a day's map (**Move position on map**) and on the all-positions map (**Add a position on the map**). **My GPS** jumps to where you are now.
- **UK 12 nm zone**: every position is coloured **red** if it's inside the UK's 12 nm territorial sea (or on UK land) and **green** if it's outside. You see this on cards, the calendar dots, map markers, the notification and the PDF. Months and the PDF count midnights outside and inside. Positions within about 1.5 nm of the line are flagged "close to the limit, check". This is approximate: it's measured from a 1:50m coastline, not the official UK baselines.
- **Seafarers' tax days (SED)**: start tracking from any date. Each day counts as abroad or UK by its midnight position (outside or inside the UK 12 nm limit). A 00:00 fix decides the day that just ended. The tracker follows HMRC's HS205 working sheet: trips join while no UK visit exceeds 183 days and UK days never exceed half of all days, with a restart after a failed test. It shows the current period (x of 365 days), the half-day balance, the 183-day countdown while home, the minimum length of your next trip, eligible periods, tax-year totals and the A–H working sheet, which can be exported as a PDF. Trips from before the app was installed can be added by hand, or imported from a filled-in HS205 working sheet (photo, PDF or CSV).
- **Organised by month**: the home screen lists months ("November 2026 – 18 of 30 days recorded", with a days-by-location summary). Opening a month shows a calendar. Confirmed days, days to confirm and missing days each have their own colour, and a dot marks days at sea. Tap a day to see, edit, delete or map its position, or to enter one for a missed day. Each month has its own map and a one-tap PDF of that month.
- **Import by scanning**: take a photo of a logbook page or pick an image or PDF. Text recognition runs on the phone and works offline. The app finds each row's date and position (12°34.5'N, 12 34.5 N, N 12°34.5', 12°34'20"N, 12.576°N, NMEA 1234.5N, or decimal pairs). You review the rows: fix dates, correct a position on the map, untick rows. Then Import.
- **At sea / country**: every position is labelled *At sea*, *<Country> territorial waters (x nm off)* or *<Country> – <town>*. This works offline using bundled Natural Earth borders. Town names are added when the phone is online.
- **PDF export**: pick a period on a calendar. The PDF lists every day in the period, flags missing or unconfirmed days, and summarises days by location. It ends with a box for the Master's name, signature, date and ship's stamp.
- **Settings**: light, dark or system theme. Capture time. Seafarer, rank, vessel and IMO details for the PDF. **Check for updates / update** button and the download link.

Ship's time follows the phone clock. When you change time zone the next capture moves with it.

## First run

Allow **Notifications**, **Location → "Allow all the time"** and **Alarms & reminders**. Turning battery optimisation off for the app is also recommended. The home screen shows what is still missing.

## Build

GitHub Actions builds `app-release.apk` on every push to `main` and publishes it as release `v1.0.<run>`. The in-app updater compares that number with the installed version.

Release signing: add one repository secret, `KEYSTORE_BASE64` (the base64 text of the release .jks), under Settings → Secrets and variables → Actions. Every build is then signed with the same key, so in-app updates install over the previous version. `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` are optional overrides. Keep a backup of the .jks: if it's lost, the app has to be uninstalled once more.
