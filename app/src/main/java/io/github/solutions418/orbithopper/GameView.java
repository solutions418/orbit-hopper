package io.github.solutions418.orbithopper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/** Draws the game and runs it once per screen frame. */
public class GameView extends View implements Game.Listener, Choreographer.FrameCallback {

    public interface Host {
        int best();

        /** A run ended with this score. */
        void onRunOver(int score);
    }

    enum Phase { TITLE, PLAY, OVER }

    static final int[] PLANET_COLORS = {
            0xFFFF6B6B, 0xFFFFD93D, 0xFF6BCB77, 0xFF4D96FF,
            0xFFC77DFF, 0xFFFF9F45, 0xFF2EE6D6, 0xFFFF77B7,
    };
    private static final int SHIP = 0xFFF5FBFF;
    private static final int TRAIL = 0xFF7FE7FF;
    private static final int FLAME = 0xFFFF9500;

    private final Game game = new Game(System.nanoTime());
    private Host host;
    private Phase phase = Phase.TITLE;
    private float phaseTime;
    private boolean launchedThisRun;
    private boolean newBest;
    private int bestAtStart;

    private boolean running;
    private boolean attached;
    private long lastFrame;
    private float scale = 1f;
    /** The play area is a portrait column; on a wide screen it is centred. */
    private float left;
    private int topInset;

    // effects
    private static final int MAX_PARTS = 400;
    private final float[] px = new float[MAX_PARTS], py = new float[MAX_PARTS];
    private final float[] pvx = new float[MAX_PARTS], pvy = new float[MAX_PARTS];
    private final float[] plife = new float[MAX_PARTS], pmax = new float[MAX_PARTS];
    private final float[] psize = new float[MAX_PARTS];
    private final int[] pcolor = new int[MAX_PARTS];
    private int nextPart;
    private float emitCarry;
    private float shake;
    private float pulseTime = 99f;
    private Game.Planet pulsePlanet;
    private int pulseGain;
    private final Random fx = new Random();

    private static final int STARS = 170;
    private final float[] starX = new float[STARS], starY = new float[STARS];
    private final float[] starDepth = new float[STARS], starSize = new float[STARS];
    private final float[] starPhase = new float[STARS];

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final SparseArray<Shader> planetShaders = new SparseArray<>();
    private final Typeface heavy = Typeface.create("sans-serif-black", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    public GameView(Context c) {
        this(c, null);
    }

    public GameView(Context c, AttributeSet a) {
        super(c, a);
        game.setListener(this);
        Random r = new Random(418);
        for (int i = 0; i < STARS; i++) {
            starX[i] = r.nextFloat() * Game.WIDTH;
            starY[i] = r.nextFloat();
            float d = r.nextFloat();
            starDepth[i] = 0.06f + d * d * 0.4f;
            starSize[i] = 1.2f + d * 2.6f;
            starPhase[i] = r.nextFloat() * 6.28f;
        }
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        setFocusable(true);
        setContentDescription(c.getString(R.string.game_description));
    }

    public void setHost(Host h) {
        host = h;
        bestAtStart = h.best();
    }

    public void setTopInset(int px) {
        topInset = px;
        invalidate();
    }

    // ------------------------------------------------------------ frame loop

    /** Run the clock only while the game is on screen and has focus. */
    public void setRunning(boolean r) {
        if (r == running) return;
        running = r;
        lastFrame = 0;
        if (r && attached) Choreographer.getInstance().postFrameCallback(this);
        if (!r) Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (running) Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void doFrame(long nanos) {
        if (!running) return;
        float dt = lastFrame == 0 ? 0f : (nanos - lastFrame) / 1e9f;
        lastFrame = nanos;
        advance(dt);
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    void advance(float dt) {
        dt = Math.min(dt, 0.05f);
        game.update(dt);
        phaseTime += dt;
        shake = Math.max(0f, shake - dt);
        pulseTime += dt;
        emitTrail(dt);
        for (int i = 0; i < MAX_PARTS; i++) {
            if (plife[i] <= 0) continue;
            plife[i] -= dt;
            px[i] += pvx[i] * dt;
            py[i] += pvy[i] * dt;
            float drag = (float) Math.exp(-dt * 1.6f);
            pvx[i] *= drag;
            pvy[i] *= drag;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w > 0) {
            float playW = Math.min(w, h * 0.6f);
            left = (w - playW) / 2f;
            scale = playW / Game.WIDTH;
            game.setViewHeight(h / scale);
            planetShaders.clear();
        }
    }

    // ------------------------------------------------------------ input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            tap();
            performClick();
            return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    void tap() {
        switch (phase) {
            case TITLE:
                phase = Phase.PLAY;
                phaseTime = 0;
                game.tap();
                break;
            case PLAY:
                game.tap();
                break;
            case OVER:
                if (phaseTime > 0.6f) restart();
                break;
        }
        invalidate();
    }

    private void restart() {
        game.reset(System.nanoTime());
        game.setViewHeight(getHeight() > 0 ? getHeight() / scale : game.viewHeight());
        phase = Phase.PLAY;
        phaseTime = 0;
        launchedThisRun = false;
        newBest = false;
        if (host != null) bestAtStart = host.best();
        planetShaders.clear();
        shake = 0;
        pulseTime = 99f;
    }

    // ------------------------------------------------------------ game events

    @Override
    public void onLaunch() {
        launchedThisRun = true;
        float h = game.heading();
        for (int i = 0; i < 10; i++) {
            float a = h + (float) Math.PI + (fx.nextFloat() - 0.5f) * 1.4f;
            float sp = 120f + fx.nextFloat() * 220f;
            spawn(game.shipX(), game.shipY(), (float) Math.cos(a) * sp, (float) Math.sin(a) * sp,
                    0.35f + fx.nextFloat() * 0.25f, 4f + fx.nextFloat() * 3f, FLAME);
        }
    }

    @Override
    public void onCapture(Game.Planet p, int gained) {
        pulsePlanet = p;
        pulseGain = gained;
        pulseTime = 0;
        int col = PLANET_COLORS[p.look % PLANET_COLORS.length];
        for (int i = 0; i < 14; i++) {
            float a = fx.nextFloat() * 6.283f;
            float sp = 60f + fx.nextFloat() * 160f;
            spawn(game.shipX(), game.shipY(), (float) Math.cos(a) * sp, (float) Math.sin(a) * sp,
                    0.4f + fx.nextFloat() * 0.3f, 3f + fx.nextFloat() * 3f, col);
        }
    }

    @Override
    public void onLost() {
        phase = Phase.OVER;
        phaseTime = 0;
        shake = 0.38f;
        int score = game.score();
        newBest = score > bestAtStart;
        if (host != null) host.onRunOver(score);
        for (int i = 0; i < 46; i++) {
            float a = fx.nextFloat() * 6.283f;
            float sp = 80f + fx.nextFloat() * 380f;
            int col = i % 3 == 0 ? FLAME : (i % 3 == 1 ? SHIP : TRAIL);
            spawn(clampX(game.shipX()), clampY(game.shipY()), (float) Math.cos(a) * sp,
                    (float) Math.sin(a) * sp, 0.5f + fx.nextFloat() * 0.6f, 3f + fx.nextFloat() * 5f, col);
        }
        if (Build.VERSION.SDK_INT >= 30) performHapticFeedback(HapticFeedbackConstants.REJECT);
        else performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private float clampX(float x) {
        return Math.max(10f, Math.min(Game.WIDTH - 10f, x));
    }

    private float clampY(float y) {
        float cam = game.camera();
        return Math.max(cam + 10f, Math.min(cam + game.viewHeight() - 10f, y));
    }

    private void spawn(float x, float y, float vx, float vy, float life, float size, int color) {
        int i = nextPart;
        nextPart = (nextPart + 1) % MAX_PARTS;
        px[i] = x;
        py[i] = y;
        pvx[i] = vx;
        pvy[i] = vy;
        plife[i] = life;
        pmax[i] = life;
        psize[i] = size;
        pcolor[i] = color;
    }

    private void emitTrail(float dt) {
        float rate = game.state() == Game.State.FLYING ? 140f : game.state() == Game.State.LOST ? 25f : 55f;
        emitCarry += dt * rate;
        float h = game.heading();
        float bx = game.shipX() - (float) Math.cos(h) * 10f;
        float by = game.shipY() - (float) Math.sin(h) * 10f;
        while (emitCarry >= 1f) {
            emitCarry -= 1f;
            float a = h + (float) Math.PI + (fx.nextFloat() - 0.5f) * 0.9f;
            float sp = 20f + fx.nextFloat() * 50f;
            boolean flame = game.state() == Game.State.FLYING && fx.nextFloat() < 0.35f;
            spawn(bx, by, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp,
                    0.45f + fx.nextFloat() * 0.35f, 2.5f + fx.nextFloat() * 3f, flame ? FLAME : TRAIL);
        }
    }

    // ------------------------------------------------------------ drawing

    private float sxOf(float wx) {
        return left + wx * scale;
    }

    private float syOf(float wy) {
        return getHeight() - (wy - game.camera()) * scale;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        c.drawColor(0xFF070A12);
        c.save();
        if (shake > 0) {
            float amp = 22f * scale * (shake / 0.38f);
            c.translate((fx.nextFloat() - 0.5f) * 2 * amp, (fx.nextFloat() - 0.5f) * 2 * amp);
        }
        drawStars(c);
        for (Game.Planet p : game.planets()) drawOrbit(c, p);
        for (Game.Planet p : game.planets()) drawPlanet(c, p);
        drawPulse(c);
        drawParticles(c);
        drawShip(c);
        c.restore();
        drawHud(c);
    }

    private void drawStars(Canvas c) {
        float viewH = getHeight() / scale;
        float cam = game.camera();
        float t = game.clock();
        fill.setShader(null);
        for (int i = 0; i < STARS; i++) {
            float y = starY[i] * viewH - cam * starDepth[i];
            y = ((y % viewH) + viewH) % viewH;
            float tw = 0.65f + 0.35f * (float) Math.sin(t * (0.8f + starDepth[i] * 3f) + starPhase[i]);
            int a = (int) (255 * tw * (0.35f + starDepth[i] * 1.5f));
            fill.setColor(Color.argb(Math.min(255, a), 210, 225, 255));
            c.drawCircle(starX[i] * getWidth() / Game.WIDTH, getHeight() - y * scale, starSize[i] * scale * 0.9f, fill);
        }
    }

    private void drawOrbit(Canvas c, Game.Planet p) {
        float cx = sxOf(p.x), cy = syOf(p.y);
        float r = p.orbit * scale;
        if (cy - r > getHeight() + 40 || cy + r < -40) return;
        boolean here = p == game.current() && game.state() == Game.State.ORBITING;
        boolean below = p.index < game.current().index;
        int col = PLANET_COLORS[p.look % PLANET_COLORS.length];
        int alpha = below ? 45 : here ? 210 : 120;

        // dashes that turn the way the planet carries the ship
        float circumference = (float) (2 * Math.PI * r);
        int dashes = Math.max(12, Math.round(circumference / (16f * scale)) & ~1);
        float seg = circumference / dashes;
        ring.setPathEffect(new DashPathEffect(new float[]{seg * 0.55f, seg * 0.45f}, 0));
        ring.setStrokeWidth(3.2f * scale);
        ring.setColor(here ? col : Color.WHITE);
        ring.setAlpha(alpha);
        c.save();
        c.rotate((float) Math.toDegrees(-p.spin * game.clock()), cx, cy);
        c.drawCircle(cx, cy, r, ring);
        ring.setPathEffect(null);

        // three little chevrons showing the direction
        float dir = Math.signum(p.spin);
        stroke.setColor(here ? col : Color.WHITE);
        stroke.setAlpha(Math.min(255, alpha + 30));
        stroke.setStrokeWidth(3.6f * scale);
        float k = 9f * scale;
        for (int i = 0; i < 3; i++) {
            double a = i * 2 * Math.PI / 3 + 0.3;
            float x = cx + r * (float) Math.cos(a), y = cy - r * (float) Math.sin(a);
            // tangent on screen in the direction of travel
            float tx = (float) -Math.sin(a) * dir, ty = (float) -Math.cos(a) * dir;
            float nx = (float) Math.cos(a), ny = (float) -Math.sin(a);
            path.reset();
            path.moveTo(x - tx * k + nx * k * 0.8f, y - ty * k + ny * k * 0.8f);
            path.lineTo(x, y);
            path.lineTo(x - tx * k - nx * k * 0.8f, y - ty * k - ny * k * 0.8f);
            c.drawPath(path, stroke);
        }
        c.restore();
    }

    private void drawPlanet(Canvas c, Game.Planet p) {
        float cx = sxOf(p.x), cy = syOf(p.y);
        float r = p.radius * scale;
        if (cy - r * 1.5f > getHeight() || cy + r * 1.5f < 0) return;
        int col = PLANET_COLORS[p.look % PLANET_COLORS.length];

        fill.setShader(null);
        fill.setColor(col);
        fill.setAlpha(34);
        c.drawCircle(cx, cy, r * 1.32f, fill);
        fill.setAlpha(255);

        c.save();
        c.translate(cx, cy);
        c.rotate((float) Math.toDegrees(-p.spin * game.clock() * 0.35f));
        Shader s = planetShaders.get(p.index);
        if (s == null) {
            s = new RadialGradient(-r * 0.35f, -r * 0.4f, r * 1.45f,
                    new int[]{lighten(col, 0.45f), col, darken(col, 0.45f)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            planetShaders.put(p.index, s);
        }
        // the shine stays put while the surface turns, so undo the rotation for it
        c.save();
        c.rotate((float) Math.toDegrees(p.spin * game.clock() * 0.35f));
        fill.setShader(s);
        c.drawCircle(0, 0, r, fill);
        fill.setShader(null);
        c.restore();

        // craters / spots that turn with the planet
        Random spots = new Random(p.look);
        int n = 2 + spots.nextInt(3);
        fill.setColor(darken(col, 0.25f));
        fill.setAlpha(150);
        for (int i = 0; i < n; i++) {
            double a = spots.nextDouble() * 2 * Math.PI;
            float d = (0.2f + spots.nextFloat() * 0.5f) * r;
            float sr = (0.1f + spots.nextFloat() * 0.13f) * r;
            c.drawCircle(d * (float) Math.cos(a), d * (float) Math.sin(a), sr, fill);
        }
        fill.setAlpha(255);
        c.restore();
    }

    private void drawPulse(Canvas c) {
        if (pulsePlanet == null || pulseTime > 0.7f) return;
        float t = pulseTime / 0.7f;
        float cx = sxOf(pulsePlanet.x), cy = syOf(pulsePlanet.y);
        ring.setPathEffect(null);
        ring.setColor(PLANET_COLORS[pulsePlanet.look % PLANET_COLORS.length]);
        ring.setAlpha((int) (200 * (1 - t)));
        ring.setStrokeWidth(5f * scale * (1 - t) + 1);
        c.drawCircle(cx, cy, pulsePlanet.orbit * scale * (1f + 0.35f * t), ring);

        text.setTypeface(heavy);
        text.setTextSize(44f * scale);
        text.setColor(Color.WHITE);
        text.setAlpha((int) (255 * (1 - t)));
        c.drawText("+" + pulseGain, cx, cy - (pulsePlanet.radius + 20f + 60f * t) * scale, text);
        text.setAlpha(255);
    }

    private void drawParticles(Canvas c) {
        fill.setShader(null);
        for (int i = 0; i < MAX_PARTS; i++) {
            if (plife[i] <= 0) continue;
            float f = plife[i] / pmax[i];
            fill.setColor(pcolor[i]);
            fill.setAlpha((int) (230 * f));
            c.drawCircle(sxOf(px[i]), syOf(py[i]), psize[i] * scale * (0.4f + 0.6f * f), fill);
        }
        fill.setAlpha(255);
    }

    private void drawShip(Canvas c) {
        float x = sxOf(game.shipX()), y = syOf(game.shipY());
        if (x < -50 || x > getWidth() + 50 || y < -50 || y > getHeight() + 50) return;
        float h = game.heading();
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(-h));
        float k = scale;
        if (game.state() == Game.State.FLYING) {
            float flick = 0.8f + fx.nextFloat() * 0.5f;
            path.reset();
            path.moveTo(-8 * k, -5 * k);
            path.lineTo(-8 * k - 18 * k * flick, 0);
            path.lineTo(-8 * k, 5 * k);
            path.close();
            fill.setShader(null);
            fill.setColor(FLAME);
            c.drawPath(path, fill);
        }
        // glow
        fill.setShader(null);
        fill.setColor(TRAIL);
        fill.setAlpha(60);
        c.drawCircle(0, 0, 20 * k, fill);
        fill.setAlpha(255);
        path.reset();
        path.moveTo(16 * k, 0);
        path.lineTo(-10 * k, -11 * k);
        path.lineTo(-5 * k, 0);
        path.lineTo(-10 * k, 11 * k);
        path.close();
        fill.setColor(SHIP);
        c.drawPath(path, fill);
        stroke.setColor(TRAIL);
        stroke.setAlpha(255);
        stroke.setStrokeWidth(2.2f * k);
        c.drawPath(path, stroke);
        c.restore();
    }

    private void drawHud(Canvas c) {
        float w = getWidth(), h = getHeight();
        float top = topInset;
        text.setColor(Color.WHITE);
        text.setShadowLayer(8f * scale, 0, 0, 0xAA000000);
        if (phase != Phase.TITLE) {
            text.setTypeface(heavy);
            text.setTextSize(84f * scale);
            c.drawText(String.valueOf(game.score()), w / 2, top + 110f * scale, text);
        }
        int best = host != null ? Math.max(host.best(), game.score()) : game.score();

        if (phase == Phase.TITLE) {
            fill.setShader(new RadialGradient(w / 2, top + 290f * scale, 420f * scale,
                    new int[]{0xE6070A12, 0xB3070A12, 0x00070A12}, new float[]{0f, 0.6f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, top + 720f * scale, fill);
            fill.setShader(null);
            text.setTypeface(heavy);
            text.setTextSize(96f * scale);
            text.setColor(0xFFFF9500);
            c.drawText("ORBIT", w / 2, top + 250f * scale, text);
            text.setColor(Color.WHITE);
            c.drawText("HOPPER", w / 2, top + 345f * scale, text);
            text.setTypeface(medium);
            text.setTextSize(36f * scale);
            text.setColor(0xFFB8C4D6);
            c.drawText(getContext().getString(R.string.best_score, best), w / 2, top + 420f * scale, text);
            drawTapHint(c, getContext().getString(R.string.tap_to_launch), h - 230f * scale);
            text.setTextSize(30f * scale);
            text.setColor(0xFF8090A6);
            c.drawText(getContext().getString(R.string.how_to), w / 2, h - 160f * scale, text);
        } else if (phase == Phase.PLAY) {
            if (!launchedThisRun) drawTapHint(c, getContext().getString(R.string.tap_to_launch), h - 230f * scale);
        } else {
            float f = Math.min(1f, Math.max(0f, (phaseTime - 0.35f) / 0.3f));
            if (f > 0) {
                fill.setShader(null);
                fill.setColor(Color.argb((int) (150 * f), 4, 6, 12));
                c.drawRect(0, 0, w, h, fill);
                text.setAlpha((int) (255 * f));
                text.setTypeface(heavy);
                text.setTextSize(78f * scale);
                text.setColor(Color.WHITE);
                text.setAlpha((int) (255 * f));
                c.drawText(getContext().getString(R.string.lost), w / 2, h * 0.36f, text);
                text.setTypeface(heavy);
                text.setTextSize(150f * scale);
                text.setColor(0xFFFF9500);
                text.setAlpha((int) (255 * f));
                c.drawText(String.valueOf(game.score()), w / 2, h * 0.36f + 190f * scale, text);
                text.setTypeface(medium);
                text.setTextSize(38f * scale);
                text.setColor(newBest ? 0xFFFFD93D : 0xFFB8C4D6);
                text.setAlpha((int) (255 * f));
                String line = newBest ? getContext().getString(R.string.new_best)
                        : getContext().getString(R.string.best_score, best);
                c.drawText(line, w / 2, h * 0.36f + 270f * scale, text);
                if (phaseTime > 0.6f) {
                    drawTapHint(c, getContext().getString(R.string.tap_to_retry), h * 0.36f + 420f * scale);
                }
            }
        }
        text.setShadowLayer(0, 0, 0, 0);
        text.setAlpha(255);
    }

    private void drawTapHint(Canvas c, String s, float y) {
        float pulse = 0.6f + 0.4f * (float) Math.sin(game.clock() * 4.0);
        text.setTypeface(medium);
        text.setTextSize(42f * scale);
        text.setColor(Color.WHITE);
        text.setAlpha((int) (255 * pulse));
        c.drawText(s, getWidth() / 2f, y, text);
        text.setAlpha(255);
    }

    private static int lighten(int c, float t) {
        return Color.rgb(
                (int) (Color.red(c) + (255 - Color.red(c)) * t),
                (int) (Color.green(c) + (255 - Color.green(c)) * t),
                (int) (Color.blue(c) + (255 - Color.blue(c)) * t));
    }

    private static int darken(int c, float t) {
        return Color.rgb((int) (Color.red(c) * (1 - t)), (int) (Color.green(c) * (1 - t)),
                (int) (Color.blue(c) * (1 - t)));
    }

    // ------------------------------------------------------------ tests

    Game gameForTest() {
        return game;
    }

    Phase phase() {
        return phase;
    }
}
