# Midnight Positions

Android app (Kotlin, Jetpack Compose) that records your vessel's position at ship's midnight from the phone's GPS. It asks you to confirm each one and exports signed-off PDFs for the Master.

## Download

**[MidnightPositions.apk (latest)](https://github.com/chipsandmayo/MidnightPositions/releases/latest/download/MidnightPositions.apk)**

Open the link on your phone and install it. If asked, allow installs from your browser. All builds are on the [Releases page](https://github.com/chipsandmayo/MidnightPositions/releases).

## Features

- **Automatic midnight fix**: at 00:00 ship's time (you can change the time) the app wakes up and takes a GPS fix. It saves the fix as *awaiting confirmation*.
- **Notification**: shows the position, with **Confirm**, **Check map** and **Edit** buttons.
- **Check before committing**: the position opens on a map (OpenStreetMap), or in your maps app for offline maps.
- **Manual entry**: if the fix is wrong or missing, enter latitude and longitude in degrees and decimal minutes with N/S/E/W.
- **Pick on the map**: add or correct a position by dragging the map (or tapping a spot) to put a crosshair on it. It's in the add/edit dialog (**Pick on map**), on a day's map (**Move position on map**) and on the all-positions map (**Add a position on the map**). **My GPS** jumps to where you are now.
- **Records list**: edit or delete any entry, add days you missed, view any day on the map, or show the whole track.
- **At sea / country**: every position is labelled *At sea*, *<Country> territorial waters (x nm off)* or *<Country> – <town>*. This works offline using bundled Natural Earth borders. Town names are added when the phone is online.
- **PDF export**: pick a period on a calendar. The PDF lists every day in the period, flags missing or unconfirmed days, and summarises days by location. It ends with a box for the Master's name, signature, date and ship's stamp.
- **Settings**: light, dark or system theme. Capture time. Seafarer, rank, vessel and IMO details for the PDF. **Check for updates / update** button and the download link.

Ship's time follows the phone clock. When you change time zone the next capture moves with it.

## First run

Allow **Notifications**, **Location → "Allow all the time"** and **Alarms & reminders**. Turning battery optimisation off for the app is also recommended. The home screen shows what is still missing.

## Build

GitHub Actions builds `app-release.apk` on every push to `main` and publishes it as release `v1.0.<run>`. The in-app updater compares that number with the installed version.

To sign every release with the same key, which in-app updates need, add these repository secrets: `KEYSTORE_BASE64` (base64 of a .jks), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`. Without them the APK is debug-signed.
