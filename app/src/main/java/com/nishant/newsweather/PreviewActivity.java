package com.nishant.newsweather;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.Toast;

/**
 * Opening the app shows the screensaver right away, to check how it looks. Back closes it.
 * Press OK (or Menu) on the remote to set the weather city.
 * The city can also be set from a computer:
 * adb shell am start -n com.nishant.newsweather/.PreviewActivity --es city "Mumbai"
 * A short note (see MorningNote) can be sent the same way with --es note "text".
 */
public class PreviewActivity extends Activity {

    private DataRepo repo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        repo = new DataRepo(this);
        boolean hasNote = MorningNote.saveFrom(this, getIntent());
        showDashboard();
        String city = getIntent().getStringExtra("city");
        if (city != null && !city.trim().isEmpty()) {
            setCity(city);
        } else if (!hasNote) {
            Toast.makeText(this, "Press OK to set the weather city", Toast.LENGTH_LONG).show();
        }
    }

    private void showDashboard() {
        View v = new DashboardView(this);
        v.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(v);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_MENU) {
            askCity();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private void askCity() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint("City, e.g. Lucknow");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Weather city")
                .setMessage("Now: " + repo.placeName())
                .setView(input)
                .setPositiveButton("Save", (d, w) -> setCity(input.getText().toString()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setCity(String city) {
        if (city.trim().isEmpty()) return;
        new Thread(() -> {
            String msg;
            boolean ok;
            try {
                msg = "Weather city set to " + repo.setPlace(city);
                ok = true;
            } catch (Exception e) {
                msg = "Couldn't find \"" + city.trim() + "\". Check the spelling and the internet.";
                ok = false;
            }
            final String text = msg;
            final boolean changed = ok;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                Toast.makeText(this, text, Toast.LENGTH_LONG).show();
                if (changed) showDashboard();
            });
        }).start();
    }
}
