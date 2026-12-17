package com.nishant.newsweather;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.StandardCharsets;

/**
 * A short note another app or a computer can send to the screen, for example a morning summary
 * sent when you wake up. It shows on the dashboard for {@link #SHOW_MS} and then goes away.
 * Nothing is stored in this repo; the note only lives on the TV.
 *
 * adb shell am start -n com.nishant.newsweather/.PreviewActivity --es note "Hello"
 * or, for text with quotes or new lines, send it Base64 (URL-safe) encoded as note_b64.
 */
public final class MorningNote {
    static final long SHOW_MS = 4 * 60 * 60_000L;
    private static final String PREFS = "morning_note";

    private MorningNote() {
    }

    /** Saves the note carried by an intent, if any. Returns true when one was saved. */
    public static boolean saveFrom(Context c, Intent i) {
        if (i == null) return false;
        String text = i.getStringExtra("note");
        String b64 = i.getStringExtra("note_b64");
        if (b64 != null) {
            try {
                text = new String(Base64.decode(b64.trim(), Base64.URL_SAFE), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        if (text == null || text.trim().isEmpty()) return false;
        save(c, text.trim());
        return true;
    }

    public static void save(Context c, String text) {
        prefs(c).edit().putString("text", text).putLong("at", System.currentTimeMillis()).commit();
    }

    /** The note if it was sent in the last few hours, else null. */
    public static String current(Context c) {
        SharedPreferences p = prefs(c);
        String text = p.getString("text", null);
        long at = p.getLong("at", 0);
        long age = System.currentTimeMillis() - at;
        return text != null && age >= 0 && age < SHOW_MS ? text : null;
    }

    public static void clear(Context c) {
        prefs(c).edit().clear().commit();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
