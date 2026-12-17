# TV News & Weather Screensaver

A lightweight screensaver for **Android TV and Google TV**. When the TV sits idle it shows:

- **Left half:** about 40 top India and world headlines, each with a 2-line summary, scrolling slowly (The Hindu, BBC News, Indian Express, Al Jazeera, NDTV, Times of India).
- **Right half:** the time and date, current weather, the next 18 hours and the next 5 days (from [Open-Meteo](https://open-meteo.com), no API key needed).

News refreshes every 30 minutes and weather every 15. With no internet it keeps showing the last update. The app is about 25 KB, uses no libraries, and runs fine on low-memory TVs (tested on a 1.5 GB RAM Google TV).

## Install

1. Download `TV-News-Screensaver.apk` from the [latest release](../../releases/latest).
2. Install it on the TV with adb (TV and computer on the same Wi-Fi, with Developer options and network debugging turned on), then make it the screensaver:

```
adb connect <your-TV-IP>:5555
adb install -r TV-News-Screensaver.apk
adb shell settings put secure screensaver_components com.nishant.newsweather/.NewsWeatherDream
adb shell settings put secure screensaver_enabled 1
```

Run each line on its own. Many Google TVs hide third-party screensavers from the Settings menu, so the third line is how you pick it.

To see it straight away: `adb shell am start -n com.android.systemui/.Somnambulator`

## Set your weather city

The weather shows New Delhi until you pick a city. Either:

- open **News & Weather Screensaver** from the TV's apps, press **OK** on the remote and type the city, or
- from the computer: `adb shell am start -n com.nishant.newsweather/.PreviewActivity --es city "Mumbai"`

## Show a short note (optional)

Another app on your network, or a computer, can put a short note on the screen, for example a morning summary sent when you wake up. It shows at the bottom for 4 hours, then disappears:

```
adb shell am start -n com.nishant.newsweather/.PreviewActivity --es note "Good morning!"
```

For text with quotes or new lines, send it URL-safe Base64 encoded as `note_b64` instead. The note is kept only on the TV.

## Build it yourself

Every push to `main` builds the APK with GitHub Actions and attaches it to the `latest` release. To build locally: `./gradlew assembleRelease` (JDK 17 and the Android SDK needed).

The keystore in `app/` is a shared convenience key so that new builds install over old ones. It is not a secret; sign with your own key if you publish the app.

## How it works

- `NewsWeatherDream` is an Android `DreamService`, the system's screensaver hook.
- `DashboardView` draws the screen in code (no XML layouts) and scrolls the news with `Choreographer` for smooth motion on weak hardware.
- `DataRepo` fetches the RSS feeds and the forecast on a background thread, mixes the feeds so India and world stories alternate, removes duplicates and keeps the last copy on disk for offline use.
