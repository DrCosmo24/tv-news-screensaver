package com.nishant.newsweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.util.Base64;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

@RunWith(AndroidJUnit4.class)
public class MorningNoteTest {
    private static final String NOTE = "Sleep: 7 h 05 min\nSteps yesterday: 8,432\nIt's a \"test\"";

    private Context ctx() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Before
    public void clean() {
        MorningNote.clear(ctx());
    }

    @Test
    public void noNoteMeansNoCard() {
        assertNull(MorningNote.current(ctx()));
        try (ActivityScenario<PreviewActivity> sc = ActivityScenario.launch(PreviewActivity.class)) {
            sc.onActivity(a -> assertEquals(View.GONE, a.getWindow().getDecorView().findViewWithTag("morningNote").getVisibility()));
        }
    }

    /** Sends the note exactly the way the phone does (am start over a shell), then checks the screen shows it. */
    @Test
    public void noteSentOverShellIsShown() throws Exception {
        String b64 = Base64.encodeToString(NOTE.getBytes(StandardCharsets.UTF_8), Base64.URL_SAFE | Base64.NO_WRAP);
        ParcelFileDescriptor pfd = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(
                "am start -W -n com.nishant.newsweather/.PreviewActivity --es note_b64 '" + b64 + "'");
        try (FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            byte[] buf = new byte[4096];
            while (in.read(buf) != -1) { /* wait for am start to finish */ }
        }
        long end = System.currentTimeMillis() + 10_000;
        while (MorningNote.current(ctx()) == null && System.currentTimeMillis() < end) Thread.sleep(200);
        assertEquals(NOTE, MorningNote.current(ctx()));

        try (ActivityScenario<PreviewActivity> sc = ActivityScenario.launch(PreviewActivity.class)) {
            sc.onActivity(a -> {
                View card = a.getWindow().getDecorView().findViewWithTag("morningNote");
                assertNotNull(card);
                assertEquals(View.VISIBLE, card.getVisibility());
                TextView t = a.getWindow().getDecorView().findViewWithTag("morningNoteText");
                assertEquals(NOTE, t.getText().toString());
            });
        }
    }
}
