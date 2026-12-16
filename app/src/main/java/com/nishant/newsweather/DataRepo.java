package com.nishant.newsweather;

import android.content.Context;
import android.text.Html;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Fetches news (RSS) and weather (Open-Meteo), and keeps the last copy on disk for offline use. */
final class DataRepo {

    static final class NewsItem {
        final String title, summary, source, region;

        NewsItem(String title, String summary, String source, String region) {
            this.title = title;
            this.summary = summary;
            this.source = source;
            this.region = region;
        }
    }

    static final class Cached<T> {
        final T data;
        final long time;

        Cached(T data, long time) {
            this.data = data;
            this.time = time;
        }
    }

    private static final class Feed {
        final String url, source, region;

        Feed(String url, String source, String region) {
            this.url = url;
            this.source = source;
            this.region = region;
        }
    }

    private static final Feed[] FEEDS = {
            new Feed("https://www.thehindu.com/news/national/feeder/default.rss", "The Hindu", "India"),
            new Feed("https://feeds.bbci.co.uk/news/world/rss.xml", "BBC News", "World"),
            new Feed("https://indianexpress.com/section/india/feed/", "Indian Express", "India"),
            new Feed("https://www.aljazeera.com/xml/rss/all.xml", "Al Jazeera", "World"),
            new Feed("https://feeds.feedburner.com/ndtvnews-top-stories", "NDTV", "India"),
            new Feed("https://www.thehindu.com/news/international/feeder/default.rss", "The Hindu", "World"),
            new Feed("https://timesofindia.indiatimes.com/rssfeedstopstories.cms", "Times of India", "India"),
            new Feed("https://feeds.bbci.co.uk/news/world/asia/india/rss.xml", "BBC News", "India"),
    };

    /** Weather place used until one is set (see README). */
    static final String DEFAULT_PLACE = "New Delhi, India";
    private static final double DEFAULT_LAT = 28.6139, DEFAULT_LON = 77.2090;

    private static final int PER_FEED = 12;
    private static final int MAX_ITEMS = 40;
    private static final int MAX_SUMMARY = 240;
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    private final File dir;
    private final android.content.SharedPreferences prefs;

    DataRepo(Context context) {
        dir = context.getFilesDir();
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    // ----------------------------------------------------------------- place

    String placeName() {
        return prefs.getString("place", DEFAULT_PLACE);
    }

    /** Looks a city up with Open-Meteo's free geocoder and saves it. Returns the saved name. */
    String setPlace(String query) throws Exception {
        String url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name="
                + java.net.URLEncoder.encode(query.trim(), "UTF-8");
        JSONObject j = new JSONObject(new String(httpGet(url), StandardCharsets.UTF_8));
        JSONArray r = j.optJSONArray("results");
        if (r == null || r.length() == 0) throw new IOException("not found");
        JSONObject o = r.getJSONObject(0);
        StringBuilder name = new StringBuilder(o.getString("name"));
        String admin = o.optString("admin1", "");
        if (!admin.isEmpty() && !admin.equals(o.getString("name"))) name.append(", ").append(admin);
        String country = o.optString("country", "");
        if (!country.isEmpty()) name.append(", ").append(country);
        prefs.edit()
                .putString("place", name.toString())
                .putString("lat", String.valueOf(o.getDouble("latitude")))
                .putString("lon", String.valueOf(o.getDouble("longitude")))
                .apply();
        //noinspection ResultOfMethodCallIgnored
        new File(dir, "weather.json").delete();
        return name.toString();
    }

    // ------------------------------------------------------------------ news

    List<NewsItem> fetchNews() throws IOException {
        List<List<NewsItem>> perFeed = new ArrayList<>();
        for (Feed f : FEEDS) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("stopped");
            try {
                List<NewsItem> l = parseFeed(httpGet(f.url), f);
                if (!l.isEmpty()) perFeed.add(l);
            } catch (Exception ignored) {
                // One feed failing is fine; the others still fill the list.
            }
        }
        if (perFeed.isEmpty()) throw new IOException("no feed answered");

        // Take each feed's top story in turn, so India and World stay mixed.
        List<NewsItem> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; out.size() < MAX_ITEMS; i++) {
            boolean any = false;
            for (List<NewsItem> l : perFeed) {
                if (i >= l.size()) continue;
                any = true;
                NewsItem n = l.get(i);
                if (seen.add(key(n.title))) out.add(n);
                if (out.size() >= MAX_ITEMS) break;
            }
            if (!any) break;
        }
        saveNews(out);
        return out;
    }

    private static List<NewsItem> parseFeed(byte[] data, Feed f) {
        List<NewsItem> list = new ArrayList<>();
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            try {
                p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true);
            } catch (Exception ignored) {
                // Not every parser has a relaxed mode.
            }
            p.setInput(new ByteArrayInputStream(data), null);

            boolean inItem = false;
            String title = null, desc = null;
            int ev = p.getEventType();
            while (ev != XmlPullParser.END_DOCUMENT && list.size() < PER_FEED) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = p.getName();
                    if (isItem(n)) {
                        inItem = true;
                        title = null;
                        desc = null;
                    } else if (inItem && "title".equalsIgnoreCase(n)) {
                        title = readText(p);
                    } else if (inItem && desc == null && isSummary(n)) {
                        desc = readText(p);
                    }
                } else if (ev == XmlPullParser.END_TAG && inItem && isItem(p.getName())) {
                    inItem = false;
                    String t = clean(title);
                    if (!t.isEmpty()) {
                        String s = clean(desc);
                        if (s.equalsIgnoreCase(t)) s = "";
                        list.add(new NewsItem(t, clip(s), f.source, f.region));
                    }
                }
                ev = p.next();
            }
        } catch (Exception ignored) {
            // Keep whatever was read before the feed went wrong.
        }
        return list;
    }

    private static boolean isItem(String n) {
        return "item".equalsIgnoreCase(n) || "entry".equalsIgnoreCase(n);
    }

    private static boolean isSummary(String n) {
        return "description".equalsIgnoreCase(n) || "summary".equalsIgnoreCase(n);
    }

    private static String readText(XmlPullParser p) throws Exception {
        StringBuilder sb = new StringBuilder();
        int depth = 1;
        while (depth > 0) {
            int ev = p.next();
            if (ev == XmlPullParser.TEXT) sb.append(p.getText());
            else if (ev == XmlPullParser.START_TAG) depth++;
            else if (ev == XmlPullParser.END_TAG) depth--;
            else if (ev == XmlPullParser.END_DOCUMENT) break;
        }
        return sb.toString();
    }

    @SuppressWarnings("deprecation")
    private static String clean(String s) {
        if (s == null) return "";
        String t = s;
        if (t.indexOf('<') >= 0 || t.indexOf('&') >= 0) {
            t = Html.fromHtml(t, Html.FROM_HTML_MODE_LEGACY).toString();
        }
        return t.replace('￼', ' ').replaceAll("\\s+", " ").trim();
    }

    private static String clip(String s) {
        if (s.length() <= MAX_SUMMARY) return s;
        int cut = s.lastIndexOf(' ', MAX_SUMMARY);
        if (cut < MAX_SUMMARY / 2) cut = MAX_SUMMARY;
        return s.substring(0, cut).trim() + "…";
    }

    private static String key(String title) {
        String k = title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return k.length() > 60 ? k.substring(0, 60) : k;
    }

    private void saveNews(List<NewsItem> items) {
        try {
            JSONArray arr = new JSONArray();
            for (NewsItem n : items) {
                JSONObject o = new JSONObject();
                o.put("t", n.title);
                o.put("s", n.summary);
                o.put("src", n.source);
                o.put("r", n.region);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("time", System.currentTimeMillis());
            root.put("items", arr);
            writeFile("news.json", root.toString());
        } catch (Exception ignored) {
        }
    }

    Cached<List<NewsItem>> loadNews() {
        try {
            JSONObject root = new JSONObject(readFile("news.json"));
            JSONArray arr = root.getJSONArray("items");
            List<NewsItem> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new NewsItem(o.optString("t"), o.optString("s"), o.optString("src"), o.optString("r")));
            }
            return out.isEmpty() ? null : new Cached<>(out, root.optLong("time"));
        } catch (Exception e) {
            return null;
        }
    }

    // --------------------------------------------------------------- weather

    JSONObject fetchWeather() throws Exception {
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,is_day"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                        + "&timezone=Asia%%2FKolkata&forecast_days=6",
                Double.parseDouble(prefs.getString("lat", String.valueOf(DEFAULT_LAT))),
                Double.parseDouble(prefs.getString("lon", String.valueOf(DEFAULT_LON))));
        String body = new String(httpGet(url), StandardCharsets.UTF_8);
        JSONObject j = new JSONObject(body);
        j.getJSONObject("current"); // throws if the answer is not a forecast
        JSONObject root = new JSONObject();
        root.put("time", System.currentTimeMillis());
        root.put("data", j);
        try {
            writeFile("weather.json", root.toString());
        } catch (Exception ignored) {
        }
        return j;
    }

    Cached<JSONObject> loadWeather() {
        try {
            JSONObject root = new JSONObject(readFile("weather.json"));
            return new Cached<>(root.getJSONObject("data"), root.optLong("time"));
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ util

    static byte[] httpGet(String url) throws IOException {
        String current = url;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            try {
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Linux; Android 11; Google TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36");
                c.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, application/json, */*");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("redirect without location");
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                try (InputStream in = new BufferedInputStream(c.getInputStream())) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream(64 * 1024);
                    byte[] buf = new byte[16 * 1024];
                    int r;
                    while ((r = in.read(buf)) != -1) {
                        bo.write(buf, 0, r);
                        if (bo.size() > MAX_BYTES) break;
                    }
                    return bo.toByteArray();
                }
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    private void writeFile(String name, String text) throws IOException {
        File tmp = new File(dir, name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(new File(dir, name))) throw new IOException("rename failed");
    }

    private String readFile(String name) throws IOException {
        File f = new File(dir, name);
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) bo.write(buf, 0, r);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
