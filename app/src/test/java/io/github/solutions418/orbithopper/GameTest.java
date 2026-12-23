package io.github.solutions418.orbithopper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GameTest {

    private static final float FRAME = 1f / 60f;

    /** Waits on the orbit until a launch would reach the next planet, then taps. */
    private static void hopNext(Game g) {
        int target = g.current().index + 1;
        float waited = 0;
        while (g.aimedAt() == null || g.aimedAt().index != target) {
            g.update(Game.STEP);
            waited += Game.STEP;
            float period = (float) (2 * Math.PI / Math.abs(g.current().spin));
            assertTrue("no way to reach planet " + target, waited < period + 0.1f);
        }
        assertTrue(g.tap());
        float t = 0;
        while (g.state() == Game.State.FLYING) {
            g.update(FRAME);
            t += FRAME;
            assertTrue(t < Game.MAX_FLIGHT + 1);
        }
        assertEquals("caught by planet " + target, Game.State.ORBITING, g.state());
        assertEquals(target, g.current().index);
    }

    @Test
    public void everyPlanetCanBeReached() {
        for (float viewH : new float[]{2170f, 1780f, 1333f}) {
            for (long seed = 1; seed <= 6; seed++) {
                Game g = new Game(seed);
                g.setViewHeight(viewH);
                for (int i = 0; i < 160; i++) {
                    // let the camera settle a little like a real player would
                    for (int k = 0; k < 20; k++) g.update(FRAME);
                    hopNext(g);
                }
                assertEquals(160, g.score());
            }
        }
    }

    @Test
    public void launchGoesAlongTheOrbit() {
        Game g = new Game(7);
        float x0 = g.shipX(), y0 = g.shipY();
        g.update(Game.STEP);
        float dxOrbit = g.shipX() - x0, dyOrbit = g.shipY() - y0;
        float x1 = g.shipX(), y1 = g.shipY();
        g.tap();
        g.update(Game.STEP);
        float dx = g.shipX() - x1, dy = g.shipY() - y1;
        // same direction as it was moving on the orbit
        double cos = (dx * dxOrbit + dy * dyOrbit) / (Math.hypot(dx, dy) * Math.hypot(dxOrbit, dyOrbit));
        assertTrue(cos > 0.99);
        assertEquals(Game.LAUNCH_SPEED * Game.STEP, Math.hypot(dx, dy), 0.5);
        assertFalse("can't tap again mid-flight", g.tap());
    }

    @Test
    public void missingLosesTheRun() {
        Game g = new Game(3);
        g.setViewHeight(2000);
        final boolean[] lost = {false};
        g.setListener(new Game.Listener() {
            public void onLaunch() {
            }

            public void onCapture(Game.Planet p, int gained) {
            }

            public void onLost() {
                lost[0] = true;
            }
        });
        // wait for a launch angle that clearly misses
        while (g.aimedAt(40f) != null) g.update(Game.STEP);
        assertNull(g.aimedAt());
        g.tap();
        for (int i = 0; i < 300 && !lost[0]; i++) g.update(FRAME);
        assertTrue(lost[0]);
        assertEquals(Game.State.LOST, g.state());
        assertEquals(0, g.score());
        assertFalse(g.tap());
        // it drifts on, slowly
        float x = g.shipX(), y = g.shipY();
        for (int i = 0; i < 120; i++) g.update(FRAME);
        double moved = Math.hypot(g.shipX() - x, g.shipY() - y);
        assertTrue(moved > 40 && moved < 600);
    }

    @Test
    public void planetsGetHarderSlowly() {
        Game g = new Game(11);
        g.setViewHeight(2000);
        double early = 0, late = 0, earlyGap = 0, lateGap = 0;
        int reversed = 0, total = 0;
        for (int i = 0; i < 100; i++) {
            Game.Planet next = g.planet(g.current().index + 1);
            assertNotNull(next);
            if (next.index <= 10) {
                early += Math.abs(next.spin);
                earlyGap += next.orbit - next.radius;
            }
            if (next.index > 80 && next.index <= 90) {
                late += Math.abs(next.spin);
                lateGap += next.orbit - next.radius;
            }
            if (next.spin < 0) reversed++;
            total++;
            hopNext(g);
        }
        assertTrue("faster later", late > early * 1.4);
        assertTrue("tighter rings later", lateGap < earlyGap * 0.8);
        assertTrue("some spin the other way", reversed > total / 5 && reversed < total * 3 / 5);
        assertEquals(0.5f, Game.difficulty(40), 1e-6);
        assertEquals(1f, Game.difficulty(500), 0);
    }

    @Test
    public void nextPlanetIsOnScreenAndRingsFit() {
        for (float viewH : new float[]{2170f, 1333f}) {
            Game g = new Game(5);
            g.setViewHeight(viewH);
            for (int i = 0; i < 120; i++) {
                for (int k = 0; k < 180; k++) g.update(FRAME); // camera settles
                Game.Planet next = g.planet(g.current().index + 1);
                assertTrue(next.y + next.orbit < g.camera() + viewH);
                for (Game.Planet p : g.planets()) {
                    assertTrue(p.x - p.orbit > 0 && p.x + p.orbit < Game.WIDTH);
                }
                hopNext(g);
            }
        }
    }

    @Test
    public void resetStartsOver() {
        Game g = new Game(9);
        hopNext(g);
        hopNext(g);
        assertEquals(2, g.score());
        g.reset(10);
        assertEquals(0, g.score());
        assertEquals(0, g.current().index);
        assertEquals(Game.State.ORBITING, g.state());
    }
}
