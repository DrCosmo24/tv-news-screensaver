package com.nishant.newsweather;

import android.service.dreams.DreamService;

/** The screensaver Google TV starts when the TV sits idle. */
public class NewsWeatherDream extends DreamService {
    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false); // any remote press wakes the TV, as with other screensavers
        setFullscreen(true);
        setScreenBright(true);
        setContentView(new DashboardView(this));
    }
}
