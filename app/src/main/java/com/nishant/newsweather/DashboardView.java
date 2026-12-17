package com.nishant.newsweather;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The whole screen: scrolling news on the left, clock and local weather on the right. */
public final class DashboardView extends FrameLayout {

    private static final long NEWS_EVERY = 30 * 60_000L;
    private static final long WEATHER_EVERY = 15 * 60_000L;
    private static final long RETRY = 3 * 60_000L;
    /** News scroll speed, in dp per second. */
    private static final float SPEED_DP = 18f;

    private static final int BG = Color.rgb(11, 16, 32);
    private static final int PANEL = Color.rgb(21, 28, 46);
    private static final int LINE = Color.rgb(38, 48, 73);
    private static final int TEXT = Color.rgb(232, 236, 244);
    private static final int MUTED = Color.rgb(160, 172, 194);
    private static final int INDIA = Color.rgb(255, 184, 107);
    private static final int WORLD = Color.rgb(124, 196, 255);
    private static final int RAIN = Color.rgb(124, 196, 255);
    private static final int SUN = Color.rgb(255, 200, 87);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final DataRepo repo;
    private final float density;

    private ExecutorService io;
    private boolean running;

    private ScrollView newsScroll;
    private LinearLayout reel;
    private TextView newsStatus, wxStatus, wxIcon, wxTemp, wxCond, wxMeta;
    private LinearLayout hoursRow, daysRow;
    private LinearLayout noteCard;
    private TextView noteText;

    private int loopHeight;
    private float pos;
    private long lastFrame;

    private long newsTime, weatherTime;
    private boolean newsOffline, weatherOffline;

    private final Runnable newsJob = this::refreshNews;
    private final Runnable weatherJob = this::refreshWeather;
    private final Runnable statusJob = this::updateStatusLoop;

    public DashboardView(Context context) {
        super(context);
        repo = new DataRepo(context);
        density = getResources().getDisplayMetrics().density;
        build();
        buildNote();
    }

    // ---------------------------------------------------------------- layout

    private void build() {
        Context c = getContext();
        setBackgroundColor(BG);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(px(20), px(18), px(20), px(18));
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Left half: news
        LinearLayout news = panel();
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lpL.rightMargin = px(10);
        root.addView(news, lpL);

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(17, TEXT, true);
        title.setText("Top news · India & World");
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        newsStatus = text(12, MUTED, false);
        head.addView(newsStatus);
        news.addView(head);

        View rule = new View(c);
        rule.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lpRule = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1)));
        lpRule.topMargin = px(8);
        news.addView(rule, lpRule);

        newsScroll = new ScrollView(c);
        newsScroll.setVerticalScrollBarEnabled(false);
        newsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        newsScroll.setFocusable(false);
        newsScroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        newsScroll.setVerticalFadingEdgeEnabled(true);
        newsScroll.setFadingEdgeLength(px(36));
        reel = new LinearLayout(c);
        reel.setOrientation(LinearLayout.VERTICAL);
        newsScroll.addView(reel, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        news.addView(newsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Right half: clock on top, weather below
        LinearLayout right = new LinearLayout(c);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lpR.leftMargin = px(10);
        root.addView(right, lpR);

        LinearLayout clock = panel();
        LinearLayout timeRow = new LinearLayout(c);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextClock time = new TextClock(c);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        styleText(time, 58, TEXT, false);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setIncludeFontPadding(false);
        timeRow.addView(time);
        TextClock ampm = new TextClock(c);
        ampm.setFormat12Hour(" a");
        ampm.setFormat24Hour("");
        styleText(ampm, 22, MUTED, false);
        timeRow.addView(ampm);
        clock.addView(timeRow);
        TextClock date = new TextClock(c);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        styleText(date, 17, MUTED, false);
        clock.addView(date);
        LinearLayout.LayoutParams lpClock = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpClock.bottomMargin = px(12);
        right.addView(clock, lpClock);

        LinearLayout wx = panel();
        right.addView(wx, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout wxHead = new LinearLayout(c);
        wxHead.setOrientation(LinearLayout.HORIZONTAL);
        wxHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView place = text(15, TEXT, true);
        place.setText(repo.placeName());
        place.setSingleLine(true);
        place.setEllipsize(TextUtils.TruncateAt.END);
        wxHead.addView(place, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        wxStatus = text(12, MUTED, false);
        wxHead.addView(wxStatus);
        wx.addView(wxHead);

        LinearLayout now = new LinearLayout(c);
        now.setOrientation(LinearLayout.HORIZONTAL);
        now.setGravity(Gravity.CENTER_VERTICAL);
        now.setPadding(0, px(6), 0, px(2));
        wxIcon = text(40, TEXT, false);
        now.addView(wxIcon);
        LinearLayout nowText = new LinearLayout(c);
        nowText.setOrientation(LinearLayout.VERTICAL);
        nowText.setPadding(px(14), 0, 0, 0);
        wxTemp = text(34, TEXT, false);
        wxTemp.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        wxTemp.setIncludeFontPadding(false);
        nowText.addView(wxTemp);
        wxCond = text(15, TEXT, false);
        nowText.addView(wxCond);
        now.addView(nowText);
        wx.addView(now);

        wxMeta = text(13, MUTED, false);
        wx.addView(wxMeta);

        wx.addView(sectionLabel("Next hours"));
        hoursRow = new LinearLayout(c);
        hoursRow.setOrientation(LinearLayout.HORIZONTAL);
        wx.addView(hoursRow);

        wx.addView(sectionLabel("Next days"));
        daysRow = new LinearLayout(c);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        wx.addView(daysRow);

        wxTemp.setText("--°");
        wxCond.setText("Loading weather…");
        newsStatus.setText("Loading…");
    }

    /** A card at the bottom centre for a short note (for example a morning summary). Hidden when there is none. */
    private void buildNote() {
        Context c = getContext();
        noteCard = new LinearLayout(c);
        noteCard.setOrientation(LinearLayout.VERTICAL);
        noteCard.setTag("morningNote");
        noteCard.setPadding(px(22), px(16), px(22), px(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(240, 14, 20, 38));
        bg.setCornerRadius(px(18));
        bg.setStroke(Math.max(1, px(2)), SUN);
        noteCard.setBackground(bg);
        noteCard.setElevation(px(8));
        TextView title = text(19, SUN, true);
        title.setText("Good morning");
        noteCard.addView(title);
        noteText = text(16, TEXT, false);
        noteText.setLineSpacing(0, 1.15f);
        noteText.setTag("morningNoteText");
        LinearLayout.LayoutParams lpText = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpText.topMargin = px(6);
        noteCard.addView(noteText, lpText);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = px(36);
        addView(noteCard, lp);
        noteCard.setVisibility(GONE);
    }

    private void refreshNote() {
        String note = MorningNote.current(getContext());
        if (note == null) {
            noteCard.setVisibility(GONE);
        } else {
            noteText.setText(note);
            noteCard.setVisibility(VISIBLE);
        }
    }

    private LinearLayout panel() {
        LinearLayout p = new LinearLayout(getContext());
        p.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(px(14));
        p.setBackground(bg);
        p.setPadding(px(16), px(14), px(16), px(14));
        return p;
    }

    private TextView sectionLabel(String s) {
        TextView t = text(12, MUTED, true);
        t.setText(s.toUpperCase(Locale.ROOT));
        t.setLetterSpacing(0.08f);
        t.setPadding(0, px(12), 0, px(4));
        return t;
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        styleText(t, sp, color, bold);
        return t;
    }

    private static void styleText(TextView t, float sp, int color, boolean bold) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }

    // ------------------------------------------------------------- lifecycle

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        io = Executors.newSingleThreadExecutor();

        DataRepo.Cached<List<DataRepo.NewsItem>> n = repo.loadNews();
        if (n != null) {
            newsTime = n.time;
            setNews(n.data);
        }
        DataRepo.Cached<JSONObject> w = repo.loadWeather();
        if (w != null) {
            weatherTime = w.time;
            showWeather(w.data);
        }
        updateStatus();
        refreshNote();

        long age = System.currentTimeMillis() - newsTime;
        ui.postDelayed(newsJob, age > NEWS_EVERY ? 0 : NEWS_EVERY - age);
        long wAge = System.currentTimeMillis() - weatherTime;
        ui.postDelayed(weatherJob, wAge > WEATHER_EVERY ? 0 : WEATHER_EVERY - wAge);
        ui.postDelayed(statusJob, 60_000L);

        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(tick);
        ui.removeCallbacksAndMessages(null);
        if (io != null) io.shutdownNow();
        super.onDetachedFromWindow();
    }

    private void runInBackground(Runnable r) {
        try {
            if (io != null && !io.isShutdown()) io.execute(r);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ news

    private void refreshNews() {
        runInBackground(() -> {
            List<DataRepo.NewsItem> items = null;
            try {
                items = repo.fetchNews();
            } catch (Exception ignored) {
            }
            final List<DataRepo.NewsItem> result = items;
            ui.post(() -> {
                if (!running) return;
                if (result != null) {
                    newsTime = System.currentTimeMillis();
                    newsOffline = false;
                    setNews(result);
                } else {
                    newsOffline = true;
                }
                updateStatus();
                ui.postDelayed(newsJob, result != null ? NEWS_EVERY : RETRY);
            });
        });
    }

    private void setNews(List<DataRepo.NewsItem> items) {
        reel.removeAllViews();
        if (items.isEmpty()) return;
        for (DataRepo.NewsItem n : items) reel.addView(newsItem(n));
        // A second copy below the first lets the list loop without a jump.
        final int count = items.size();
        for (DataRepo.NewsItem n : items) reel.addView(newsItem(n));
        pos = 0;
        loopHeight = 0;
        newsScroll.scrollTo(0, 0);
        reel.post(() -> {
            if (reel.getChildCount() > count) loopHeight = reel.getChildAt(count).getTop();
        });
    }

    private View newsItem(DataRepo.NewsItem n) {
        LinearLayout item = new LinearLayout(getContext());
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(0, px(10), 0, px(10));

        TextView meta = text(11, "World".equals(n.region) ? WORLD : INDIA, true);
        meta.setText((n.source + " · " + n.region).toUpperCase(Locale.ROOT));
        meta.setLetterSpacing(0.06f);
        item.addView(meta);

        TextView title = text(16, TEXT, true);
        title.setText(n.title);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, px(3), 0, 0);
        item.addView(title);

        if (!n.summary.isEmpty()) {
            TextView sum = text(13, MUTED, false);
            sum.setText(n.summary);
            sum.setMaxLines(2);
            sum.setEllipsize(TextUtils.TruncateAt.END);
            sum.setPadding(0, px(3), 0, 0);
            item.addView(sum);
        }

        LinearLayout wrap = new LinearLayout(getContext());
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(item);
        View rule = new View(getContext());
        rule.setBackgroundColor(LINE);
        wrap.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
        return wrap;
    }

    private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (lastFrame != 0 && loopHeight > newsScroll.getHeight() / 2) {
                float dt = (frameTimeNanos - lastFrame) / 1e9f;
                if (dt > 0.1f) dt = 0.1f;
                pos += SPEED_DP * density * dt;
                if (pos >= loopHeight) pos -= loopHeight;
                newsScroll.scrollTo(0, (int) pos);
            }
            lastFrame = frameTimeNanos;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    // --------------------------------------------------------------- weather

    private void refreshWeather() {
        runInBackground(() -> {
            JSONObject j = null;
            try {
                j = repo.fetchWeather();
            } catch (Exception ignored) {
            }
            final JSONObject result = j;
            ui.post(() -> {
                if (!running) return;
                if (result != null) {
                    weatherTime = System.currentTimeMillis();
                    weatherOffline = false;
                    showWeather(result);
                } else {
                    weatherOffline = true;
                    if (weatherTime == 0) wxCond.setText("No internet, weather will load when it's back");
                }
                updateStatus();
                ui.postDelayed(weatherJob, result != null ? WEATHER_EVERY : RETRY);
            });
        });
    }

    private void showWeather(JSONObject j) {
        try {
            JSONObject cur = j.getJSONObject("current");
            int code = cur.getInt("weather_code");
            boolean day = cur.optInt("is_day", 1) == 1;
            wxIcon.setText(icon(code, day));
            wxTemp.setText(Math.round(cur.getDouble("temperature_2m")) + "°C");
            wxCond.setText(label(code));
            wxMeta.setText("Feels like " + Math.round(cur.getDouble("apparent_temperature")) + "°  ·  Humidity "
                    + cur.getInt("relative_humidity_2m") + "%  ·  Wind " + Math.round(cur.getDouble("wind_speed_10m")) + " km/h");

            // Every 3 hours from the next full hour
            JSONObject h = j.getJSONObject("hourly");
            JSONArray ht = h.getJSONArray("time");
            JSONArray htemp = h.getJSONArray("temperature_2m");
            JSONArray hcode = h.getJSONArray("weather_code");
            JSONArray hrain = h.optJSONArray("precipitation_probability");
            String curHour = cur.getString("time").substring(0, 13);
            int start = 0;
            for (int i = 0; i < ht.length(); i++) {
                if (ht.getString(i).substring(0, 13).compareTo(curHour) > 0) {
                    start = i;
                    break;
                }
            }
            hoursRow.removeAllViews();
            boolean is24 = DateFormat.is24HourFormat(getContext());
            for (int k = 0; k < 6; k++) {
                int i = start + k * 3;
                if (i >= ht.length()) break;
                int hr = Integer.parseInt(ht.getString(i).substring(11, 13));
                String lbl = is24 ? String.format(Locale.US, "%02d:00", hr)
                        : ((hr % 12 == 0 ? 12 : hr % 12) + (hr < 12 ? " AM" : " PM"));
                boolean d = hr >= 6 && hr < 18;
                int rain = hrain != null ? hrain.optInt(i, 0) : 0;
                hoursRow.addView(cell(lbl, icon(hcode.getInt(i), d),
                        Math.round(htemp.getDouble(i)) + "°", rain), cellParams());
            }

            // Today and the next 4 days
            JSONObject dl = j.getJSONObject("daily");
            JSONArray dt = dl.getJSONArray("time");
            JSONArray dmax = dl.getJSONArray("temperature_2m_max");
            JSONArray dmin = dl.getJSONArray("temperature_2m_min");
            JSONArray dcode = dl.getJSONArray("weather_code");
            JSONArray drain = dl.optJSONArray("precipitation_probability_max");
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            in.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            SimpleDateFormat out = new SimpleDateFormat("EEE", Locale.ENGLISH);
            out.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            String today = in.format(new Date());
            daysRow.removeAllViews();
            int shown = 0;
            for (int i = 0; i < dt.length() && shown < 5; i++) {
                String ds = dt.getString(i);
                if (ds.compareTo(today) < 0) continue;
                String name = ds.equals(today) ? "Today" : out.format(in.parse(ds));
                int rain = drain != null ? drain.optInt(i, 0) : 0;
                daysRow.addView(cell(name, icon(dcode.getInt(i), true),
                        Math.round(dmax.getDouble(i)) + "° / " + Math.round(dmin.getDouble(i)) + "°", rain), cellParams());
                shown++;
            }
        } catch (Exception ignored) {
            // Keep what is already on screen.
        }
    }

    private LinearLayout.LayoutParams cellParams() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private View cell(String top, String emoji, String temp, int rain) {
        LinearLayout c = new LinearLayout(getContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView a = text(12, MUTED, false);
        a.setText(top);
        c.addView(a);
        TextView b = text(20, TEXT, false);
        b.setText(emoji);
        c.addView(b);
        TextView t = text(13, TEXT, false);
        t.setText(temp);
        c.addView(t);
        TextView r = text(11, RAIN, false);
        r.setText(rain > 0 ? "💧" + rain + "%" : " ");
        c.addView(r);
        return c;
    }

    private static String icon(int code, boolean day) {
        if (code == 0) return day ? "☀️" : "🌙";
        if (code == 1) return day ? "🌤️" : "🌙";
        if (code == 2) return "⛅";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 57) return "🌦️";
        if (code >= 61 && code <= 67) return "🌧️";
        if (code >= 71 && code <= 77) return "❄️";
        if (code >= 80 && code <= 82) return "🌦️";
        if (code == 85 || code == 86) return "🌨️";
        if (code >= 95) return "⛈️";
        return "🌡️";
    }

    private static String label(int code) {
        if (code == 0) return "Clear sky";
        if (code == 1) return "Mainly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Rain showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "—";
    }

    // ---------------------------------------------------------------- status

    private void updateStatusLoop() {
        updateStatus();
        refreshNote();
        ui.postDelayed(statusJob, 60_000L);
    }

    private void updateStatus() {
        newsStatus.setText(status(newsTime, newsOffline));
        wxStatus.setText(status(weatherTime, weatherOffline));
    }

    private String status(long time, boolean offline) {
        if (time == 0) return offline ? "No internet" : "Loading…";
        String t = DateFormat.getTimeFormat(getContext()).format(new Date(time));
        return offline ? "No internet · from " + t : "Updated " + t;
    }
}
