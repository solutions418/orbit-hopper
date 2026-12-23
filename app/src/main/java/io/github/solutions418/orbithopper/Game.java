package io.github.solutions418.orbithopper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The game itself, with no Android in it.
 *
 * World units: the screen is {@link #WIDTH} units wide, y points UP, and the
 * camera value is the world y at the bottom of the screen. The ship circles a
 * planet; a tap sends it off in a straight line along the way it is moving. If
 * that line crosses the orbit ring of a planet further up, the ship is caught
 * there and the score goes up by how many planets it climbed. If not, it is
 * lost and drifts away.
 */
public final class Game {

    public static final float WIDTH = 1000f;
    /** Speed of the ship after a launch, units per second. */
    public static final float LAUNCH_SPEED = 1500f;
    /** The current planet sits this far up the screen. */
    static final float CAMERA_FRACTION = 0.28f;
    static final float STEP = 1f / 240f;
    static final float EDGE = 70f;
    static final float MAX_FLIGHT = 3f;
    /** How many planets are kept generated above the current one. */
    static final int AHEAD = 4;
    /**
     * The ship is caught a hair outside the drawn ring, and only counted as
     * lost a hair further out still, so rounding can never turn a pass that
     * the aiming maths calls a catch into a miss.
     */
    static final float CATCH_SLACK = 1f;
    static final float MISS_SLACK = 2f;

    public enum State { ORBITING, FLYING, LOST }

    public interface Listener {
        void onLaunch();

        void onCapture(Planet p, int gained);

        void onLost();
    }

    public static final class Planet {
        public final int index;
        public final float x, y, radius, orbit;
        /** Angular speed, radians per second; positive = anticlockwise. */
        public final float spin;
        public final int look;

        Planet(int index, float x, float y, float radius, float orbit, float spin, int look) {
            this.index = index;
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.orbit = orbit;
            this.spin = spin;
            this.look = look;
        }
    }

    private Random rng;
    private final ArrayList<Planet> planets = new ArrayList<>();
    private Listener listener;

    private State state;
    private Planet current;
    private float angle;
    private float sx, sy, vx, vy;
    private float flightTime;
    private float tumble;
    private int score;
    private float camY;
    private float viewH = 2000f;
    private float clock;
    private float leftover;

    public Game(long seed) {
        reset(seed);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void reset(long seed) {
        rng = new Random(seed);
        planets.clear();
        Planet first = new Planet(0, WIDTH / 2f, 0f, 70f, 150f, 1.5f, rng.nextInt(1 << 16));
        planets.add(first);
        current = first;
        state = State.ORBITING;
        angle = (float) (-Math.PI / 2);
        score = 0;
        flightTime = 0;
        tumble = 0;
        leftover = 0;
        fillAhead();
        snapCamera();
        placeOnOrbit();
    }

    /** Visible height of the screen in world units (depends on the phone's shape). */
    public void setViewHeight(float h) {
        if (h <= 0 || Math.abs(h - viewH) < 0.5f) return;
        viewH = h;
        if (state == State.ORBITING) snapCamera();
    }

    private void snapCamera() {
        camY = cameraTarget();
    }

    private float cameraTarget() {
        return current.y - CAMERA_FRACTION * viewH;
    }

    // ------------------------------------------------------------ generation

    /** 0 at the start, rising slowly to 1 by planet 80. */
    public static float difficulty(int index) {
        return Math.min(1f, index / 80f);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private void fillAhead() {
        while (last().index < current.index + AHEAD) {
            planets.add(next(last()));
        }
        // forget planets well below the screen
        while (planets.size() > 2 && planets.get(0).index < current.index - 1) {
            planets.remove(0);
        }
    }

    private Planet last() {
        return planets.get(planets.size() - 1);
    }

    private Planet next(Planet prev) {
        int n = prev.index + 1;
        float d = difficulty(n);
        float radius = 36f + rng.nextFloat() * 50f;
        float gap = lerp(74f, 48f, d) * (0.9f + 0.2f * rng.nextFloat());
        float orbit = radius + gap;
        float margin = orbit + 34f;
        float x = margin + rng.nextFloat() * (WIDTH - 2 * margin);
        float dy = lerp(480f, 620f, d) + (rng.nextFloat() - 0.5f) * 120f;
        dy = Math.max(dy, prev.orbit + orbit + 110f);
        float speed = lerp(1.6f, 2.8f, d) * (0.85f + 0.3f * rng.nextFloat());
        boolean reverse = rng.nextFloat() < lerp(0.3f, 0.5f, d);
        return new Planet(n, x, prev.y + dy, radius, orbit, reverse ? -speed : speed,
                rng.nextInt(1 << 16));
    }

    // ------------------------------------------------------------ play

    /** A tap. Returns true if it launched the ship. */
    public boolean tap() {
        if (state != State.ORBITING) return false;
        float dir = Math.signum(current.spin);
        vx = (float) (-Math.sin(angle)) * dir * LAUNCH_SPEED;
        vy = (float) Math.cos(angle) * dir * LAUNCH_SPEED;
        state = State.FLYING;
        flightTime = 0;
        if (listener != null) listener.onLaunch();
        return true;
    }

    public void update(float dt) {
        dt = Math.min(dt, 0.05f);
        clock += dt;
        leftover += dt;
        while (leftover >= STEP) {
            leftover -= STEP;
            step();
        }
        if (state != State.LOST) {
            float k = 1f - (float) Math.exp(-dt * 3.2f);
            camY += (cameraTarget() - camY) * k;
        }
    }

    private void step() {
        switch (state) {
            case ORBITING:
                angle += current.spin * STEP;
                placeOnOrbit();
                break;
            case FLYING:
                // Catch on the first ring the path crosses during this step
                // (exact, so a grazing pass can't slip between two steps).
                Planet hit = null;
                double hitT = STEP;
                double a = vx * (double) vx + vy * (double) vy;
                for (Planet p : planets) {
                    if (p.index <= current.index) continue;
                    double dx = sx - p.x, dy = sy - p.y;
                    double b = 2 * (dx * vx + dy * vy);
                    double reach = p.orbit + CATCH_SLACK;
                    double c = dx * dx + dy * dy - reach * reach;
                    double disc = b * b - 4 * a * c;
                    if (disc < 0) continue;
                    double t = c <= 0 ? 0 : (-b - Math.sqrt(disc)) / (2 * a);
                    if (t >= 0 && t <= hitT) {
                        hitT = t;
                        hit = p;
                    }
                }
                sx += vx * (float) hitT;
                sy += vy * (float) hitT;
                flightTime += (float) hitT;
                if (hit != null) {
                    capture(hit);
                    return;
                }
                if (offScreen() || flightTime > MAX_FLIGHT || clearlyMissed()) lose();
                break;
            case LOST:
                // drift on, slowing to a gentle float, tumbling
                float slow = (float) Math.exp(-STEP * 2.5f);
                float drift = 90f;
                float sp = (float) Math.hypot(vx, vy);
                if (sp > drift) {
                    float ns = Math.max(drift, sp * slow);
                    vx *= ns / sp;
                    vy *= ns / sp;
                }
                sx += vx * STEP;
                sy += vy * STEP;
                tumble += STEP * 5f;
                break;
        }
    }

    private void placeOnOrbit() {
        sx = current.x + current.orbit * (float) Math.cos(angle);
        sy = current.y + current.orbit * (float) Math.sin(angle);
    }

    private boolean offScreen() {
        return sx < -EDGE || sx > WIDTH + EDGE || sy < bottomEdge() || sy > topEdge();
    }

    // The camera may still be gliding to its target, so allow for both.
    private float bottomEdge() {
        return Math.min(camY, cameraTarget()) - EDGE;
    }

    private float topEdge() {
        return Math.max(camY, cameraTarget()) + viewH + EDGE;
    }

    /** No ring ahead can still be reached, and the ship is past the next planet. */
    private boolean clearlyMissed() {
        if (predict(sx, sy, vx, vy, MISS_SLACK) != null) return false;
        Planet next = planet(current.index + 1);
        if (next == null) return true;
        return (sx - next.x) * vx + (sy - next.y) * vy > 0;
    }

    private void capture(Planet p) {
        int gained = p.index - current.index;
        score += gained;
        current = p;
        angle = (float) Math.atan2(sy - p.y, sx - p.x);
        state = State.ORBITING;
        placeOnOrbit();
        fillAhead();
        if (listener != null) listener.onCapture(p, gained);
    }

    private void lose() {
        state = State.LOST;
        float sp = (float) Math.hypot(vx, vy);
        if (sp > 0) {
            vx *= 0.3f;
            vy *= 0.3f;
        }
        if (listener != null) listener.onLost();
    }

    /**
     * Which planet a straight flight from (x, y) with velocity (vx, vy) would be
     * caught by, or null. Exact ray / circle test, for tests and the miss check.
     */
    Planet predict(float x, float y, float vx, float vy, float slack) {
        Planet best = null;
        double bestT = Double.MAX_VALUE;
        double a = vx * (double) vx + vy * (double) vy;
        if (a == 0) return null;
        for (Planet p : planets) {
            if (p.index <= current.index) continue;
            double dx = x - p.x, dy = y - p.y;
            double b = 2 * (dx * vx + dy * vy);
            double reach = p.orbit + slack;
            double c = dx * dx + dy * dy - reach * reach;
            double disc = b * b - 4 * a * c;
            if (disc < 0) continue;
            double t = (-b - Math.sqrt(disc)) / (2 * a);
            if (c <= 0) t = 0;
            if (t < 0 || t >= bestT) continue;
            double hx = x + vx * t, hy = y + vy * t;
            if (hx < -EDGE || hx > WIDTH + EDGE || hy > topEdge()) continue;
            if (t + flightTimeIfFlying() > MAX_FLIGHT - 2 * STEP) continue;
            bestT = t;
            best = p;
        }
        return best;
    }

    private float flightTimeIfFlying() {
        return state == State.FLYING ? flightTime : 0;
    }

    /** Where a launch right now would end up (null = a miss). For tests. */
    Planet aimedAt() {
        return aimedAt(0f);
    }

    /** Same, with rings counted as {@code slack} units wider. */
    Planet aimedAt(float slack) {
        if (state != State.ORBITING) return null;
        float dir = Math.signum(current.spin);
        return predict(sx, sy, (float) -Math.sin(angle) * dir * LAUNCH_SPEED,
                (float) Math.cos(angle) * dir * LAUNCH_SPEED, slack);
    }

    // ------------------------------------------------------------ reading

    public State state() {
        return state;
    }

    public int score() {
        return score;
    }

    public Planet current() {
        return current;
    }

    public Planet planet(int index) {
        for (Planet p : planets) if (p.index == index) return p;
        return null;
    }

    public List<Planet> planets() {
        return planets;
    }

    public float shipX() {
        return sx;
    }

    public float shipY() {
        return sy;
    }

    /** Direction the ship points, radians (world, y up). */
    public float heading() {
        if (state == State.ORBITING) {
            return angle + (float) (Math.PI / 2) * Math.signum(current.spin);
        }
        return (float) Math.atan2(vy, vx) + (state == State.LOST ? tumble : 0f);
    }

    public float camera() {
        return camY;
    }

    public float viewHeight() {
        return viewH;
    }

    /** Seconds of play time, for animation. */
    public float clock() {
        return clock;
    }
}
