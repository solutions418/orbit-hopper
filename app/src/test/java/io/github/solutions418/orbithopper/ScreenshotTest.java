package io.github.solutions418.orbithopper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/** Drives the real screen off-device and writes PNGs to app/build/screenshots/. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-port-xxhdpi")
public class ScreenshotTest {

    private static final float FRAME = 1f / 60f;

    @Before
    public void setUp() {
        Locale.setDefault(Locale.US);
        RuntimeEnvironment.getApplication().getSharedPreferences(MainActivity.PREFS, 0)
                .edit().clear().putInt(MainActivity.KEY_BEST, 12).commit();
    }

    private MainActivity start() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        return a;
    }

    private static void run(GameView v, float seconds) {
        for (float t = 0; t < seconds; t += FRAME) v.advance(FRAME);
    }

    /** Wait for a good moment, tap, and fly until caught. */
    private static void hop(GameView v) {
        Game g = v.gameForTest();
        int target = g.current().index + 1;
        waitFor(v, () -> g.aimedAt() != null && g.aimedAt().index == target);
        v.tap();
        while (g.state() == Game.State.FLYING) v.advance(FRAME);
        assertEquals(target, g.current().index);
    }

    private static void waitFor(GameView v, java.util.function.BooleanSupplier ok) {
        for (int i = 0; !ok.getAsBoolean(); i++) {
            assertTrue("waited too long", i < 20000);
            v.advance(Game.STEP);
        }
    }

    @Test
    public void playThrough() throws Exception {
        MainActivity a = start();
        GameView v = a.gameView();
        run(v, 1.2f);
        assertEquals(GameView.Phase.TITLE, v.phase());
        render(a, "1_title");

        // first tap starts and launches; play a few planets
        Game g = v.gameForTest();
        waitFor(v, () -> g.aimedAt() != null && g.aimedAt().index == 1);
        v.tap();
        assertEquals(GameView.Phase.PLAY, v.phase());
        while (g.state() == Game.State.FLYING) v.advance(FRAME);
        for (int i = 0; i < 4; i++) {
            run(v, 0.5f);
            hop(v);
        }
        assertEquals(5, g.score());
        run(v, 0.25f);
        render(a, "2_caught");

        // mid-flight, with the trail behind
        run(v, 1.2f);
        int target = g.current().index + 1;
        waitFor(v, () -> g.aimedAt() != null && g.aimedAt().index == target);
        v.tap();
        for (int i = 0; i < 12; i++) v.advance(FRAME);
        assertEquals(Game.State.FLYING, g.state());
        render(a, "3_flying");
        while (g.state() == Game.State.FLYING) v.advance(FRAME);

        // now miss on purpose
        run(v, 1.0f);
        waitFor(v, () -> g.aimedAt(40f) == null);
        v.tap();
        while (g.state() == Game.State.FLYING) v.advance(FRAME);
        assertEquals(GameView.Phase.OVER, v.phase());
        v.advance(0.05f);
        render(a, "4_crash_shake");
        run(v, 1.0f);
        render(a, "5_game_over");
        // best kept as 12 since 6 < 12
        assertEquals(12, a.best());

        // a quick tap restarts straight away
        v.tap();
        assertEquals(GameView.Phase.PLAY, v.phase());
        assertEquals(0, g.score());
    }

    @Test
    public void newBestIsSaved() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences(MainActivity.PREFS, 0)
                .edit().clear().commit();
        MainActivity a = start();
        GameView v = a.gameView();
        Game g = v.gameForTest();
        waitFor(v, () -> g.aimedAt() != null && g.aimedAt().index == 1);
        v.tap();
        while (g.state() == Game.State.FLYING) v.advance(FRAME);
        hop(v);
        hop(v);
        run(v, 0.6f);
        waitFor(v, () -> g.aimedAt(40f) == null);
        v.tap();
        while (g.state() == Game.State.FLYING) v.advance(FRAME);
        run(v, 1.0f);
        assertEquals(3, a.best());
        render(a, "6_new_best");
        MainActivity b = start();
        assertEquals(3, b.best());
    }

    /** Android 16 may ignore the portrait lock on tablets: the game still fits. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    public void wideScreen() throws Exception {
        MainActivity a = start();
        GameView v = a.gameView();
        Game g = v.gameForTest();
        waitFor(v, () -> g.aimedAt() != null && g.aimedAt().index == 1);
        v.tap();
        while (g.state() == Game.State.FLYING) v.advance(FRAME);
        hop(v);
        run(v, 1.5f);
        assertEquals(2, g.score());
        render(a, "8_wide");
    }

    @Test
    public void aboutBox() throws Exception {
        MainActivity a = start();
        View info = a.findViewById(R.id.about);
        assertTrue(info.getAlpha() < 0.6f);
        info.performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog d = a.aboutDialog();
        assertTrue(d.isShowing());
        TextView tv = findText(d.getWindow().getDecorView());
        String s = tv.getText().toString();
        assertTrue(s, s.contains("Version " + BuildConfig.VERSION_NAME));
        assertTrue(s, s.contains("github.com/solutions418/orbit-hopper"));
        renderDialog(d, "7_about");
    }

    @Test
    public void noPermissions() throws Exception {
        PackageInfo pi = RuntimeEnvironment.getApplication().getPackageManager().getPackageInfo(
                RuntimeEnvironment.getApplication().getPackageName(), PackageManager.GET_PERMISSIONS);
        assertNull(pi.requestedPermissions);
    }

    @Test
    public void icon() throws Exception {
        Drawable icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher);
        int size = 432;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, size, size);
        icon.draw(new Canvas(bmp));
        save(bmp, "icon");
    }

    private static TextView findText(View v) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains("Version")) return (TextView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = findText(g.getChildAt(i));
                if (t != null) return t;
            }
        }
        return null;
    }

    private void render(android.app.Activity a, String name) throws Exception {
        ShadowLooper.idleMainLooper();
        View root = a.getWindow().getDecorView();
        Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(a.getColor(R.color.background));
        root.draw(c);
        save(bmp, name);
    }

    private void renderDialog(AlertDialog d, String name) throws Exception {
        View root = d.getWindow().getDecorView();
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()),
                Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        save(bmp, name);
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        File dir = new File("build/screenshots");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
