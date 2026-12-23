package io.github.solutions418.orbithopper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.TextView;

public class MainActivity extends Activity implements GameView.Host {

    static final String PREFS = "orbit_hopper";
    static final String KEY_BEST = "best";

    private GameView game;
    private View about;
    private AlertDialog aboutDialog;
    private boolean resumed;
    private boolean focused;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);
        game = findViewById(R.id.game);
        about = findViewById(R.id.about);
        game.setHost(this);
        about.setOnClickListener(v -> showAbout());

        View root = findViewById(R.id.root);
        if (Build.VERSION.SDK_INT >= 30) {
            // draw under the status and navigation bars; keep the info button clear of them
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                placeForInsets(i.top, i.right);
                return WindowInsets.CONSUMED;
            });
        } else {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                placeForInsets(insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight());
                return insets.consumeSystemWindowInsets();
            });
        }
    }

    private void placeForInsets(int top, int right) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) about.getLayoutParams();
        int m = Math.round(6 * getResources().getDisplayMetrics().density);
        lp.topMargin = top + m;
        lp.rightMargin = right + m;
        about.setLayoutParams(lp);
        game.setTopInset(top);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        updateRunning();
    }

    @Override
    protected void onPause() {
        resumed = false;
        updateRunning();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        focused = hasFocus;
        updateRunning();
    }

    /** The game only runs while it is in front and nothing (like the info box) covers it. */
    private void updateRunning() {
        boolean dialogUp = aboutDialog != null && aboutDialog.isShowing();
        game.setRunning(resumed && focused && !dialogUp);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override
    public int best() {
        return prefs().getInt(KEY_BEST, 0);
    }

    @Override
    public void onRunOver(int score) {
        if (score > best()) prefs().edit().putInt(KEY_BEST, score).apply();
    }

    private void showAbout() {
        TextView tv = new TextView(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad / 2, pad, 0);
        tv.setTextSize(15);
        tv.setTextColor(getColor(R.color.text_primary));
        tv.setLinkTextColor(getColor(R.color.accent));
        tv.setText(Html.fromHtml(getString(R.string.about_html, BuildConfig.VERSION_NAME),
                Html.FROM_HTML_MODE_LEGACY));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        aboutDialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.app_name)
                .setIcon(R.mipmap.ic_launcher)
                .setView(tv)
                .setPositiveButton(R.string.close, null)
                .create();
        aboutDialog.setOnDismissListener(d -> updateRunning());
        aboutDialog.show();
        updateRunning();
    }

    // ------------------------------------------------------------ tests

    GameView gameView() {
        return game;
    }

    AlertDialog aboutDialog() {
        return aboutDialog;
    }
}
