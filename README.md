# TV News & Weather Screensaver

A small Android TV / Google TV screensaver: top India and world news on the left (about 40 stories, scrolling slowly), and the time plus Indira Nagar, Lucknow weather on the right. News refreshes every 30 minutes, weather every 15; with no internet it keeps showing the last copy.

Every push to `main` builds `TV-News-Screensaver.apk` and puts it on the **latest** release.

## Install (laptop with adb, TV on the same Wi-Fi)

```
adb connect <TV-IP>:5555
adb install -r TV-News-Screensaver.apk
adb shell settings put secure screensaver_components com.nishant.newsweather/.NewsWeatherDream
adb shell settings put secure screensaver_enabled 1
```

Try it now: `adb shell am start -n com.android.systemui/.Somnambulator`

Sources: The Hindu, BBC News, Indian Express, Al Jazeera, NDTV, Times of India (RSS); weather from Open-Meteo.
