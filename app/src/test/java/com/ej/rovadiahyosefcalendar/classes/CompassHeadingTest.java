package com.ej.rovadiahyosefcalendar.classes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

/** Row-major rotation matrices: column 0 is the screen's right, column 1 its top, column 2 its front, in (east, north, up). */
public class CompassHeadingTest {

    /** Facing north, tipped up by {@code pitch} from flat, and leaning to a side by {@code lean} (turned around the screen's front). */
    private static float[] held(double pitch, double lean) {
        double p = Math.toRadians(pitch), l = Math.toRadians(lean);
        double[] right = {1, 0, 0}, top = {0, Math.cos(p), Math.sin(p)}, front = {0, -Math.sin(p), Math.cos(p)};
        float[] m = new float[9];
        for (int i = 0; i < 3; i++) {
            m[i * 3] = (float) (Math.cos(l) * right[i] - Math.sin(l) * top[i]);
            m[i * 3 + 1] = (float) (Math.sin(l) * right[i] + Math.cos(l) * top[i]);
            m[i * 3 + 2] = (float) front[i];
        }
        return m;
    }

    @Test
    public void raisingThePhoneNeverJumps() {
        for (int pitch = 0; pitch <= 90; pitch++) {
            assertEquals(0, CompassHeading.headingDegrees(held(pitch, 0)), 1e-3);
        }
        double before = CompassHeading.headingDegrees(held(0, 15));
        for (double pitch = 0.5; pitch <= 90; pitch += 0.5) {
            double heading = CompassHeading.headingDegrees(held(pitch, 15));
            assertEquals("at " + pitch, before, heading, 2);
            before = heading;
        }
    }

    @Test
    public void needleTurnsTheShortWay() {
        assertEquals(-10, CompassHeading.turnTo(0, 350), 1e-3);// also when it first opens
        assertEquals(361, CompassHeading.turnTo(359, 1), 1e-3);
        assertEquals(-1, CompassHeading.turnTo(1, 359), 1e-3);
        assertEquals(725, CompassHeading.turnTo(719, 5), 1e-3);
        assertEquals(-725, CompassHeading.turnTo(-719, 355), 1e-3);
    }

    @Test
    public void needleNeverSpinsOnItsOwn() {
        Random random = new Random(1);
        float needle = 0;
        for (int i = 0; i < 180_000; i++) {// an hour lying still, with the readings jumping across north
            needle = CompassHeading.turnTo(needle, (float) ((random.nextGaussian() * 5 + 360) % 360));
            assertTrue("spun to " + needle, Math.abs(needle) < 40);
        }
        double facing = 0;
        for (int i = 0; i < 20 * 360; i++) {// 20 times around, and back
            facing += i < 10 * 360 ? 2 : -2;
            float before = needle;
            needle = CompassHeading.turnTo(needle, (float) ((facing % 360 + 360) % 360));
            assertTrue(Math.abs(needle - before) < 40);
        }
        assertEquals(0, needle, 1);
    }

    @Test
    public void warnsOnlyWhenTheDirectionIsOff() {
        float degree = (float) Math.toRadians(1);
        assertFalse(CompassHeading.isDirectionOff(30 * degree, 1));// low accuracy, but close enough
        assertFalse(CompassHeading.isDirectionOff(180 * degree, 3));// the magnetometer is calibrated
        assertTrue(CompassHeading.isDirectionOff(180 * degree, 0));
        assertTrue(CompassHeading.isDirectionOff(45 * degree, 1));
        assertFalse(CompassHeading.isDirectionOff(0, 1));// no estimate
        assertTrue(CompassHeading.isDirectionOff(-1, 0));
    }

    @Test
    public void warnsOnlyAfterTwoSeconds() {
        long second = 1_000_000_000L;
        CompassHeading.DirectionCheck check = new CompassHeading.DirectionCheck();
        assertFalse(check.update(true, 0));
        assertFalse(check.update(true, second));
        assertFalse(check.update(false, 2 * second));// a moment only
        assertFalse(check.update(true, 3 * second));
        assertFalse(check.update(true, 4 * second));
        check.restart();// the screen was off
        assertFalse(check.update(true, 60 * second));
        assertTrue(check.update(true, 62 * second));
        assertTrue(check.isOff);
        assertFalse(check.update(true, 63 * second));// said once
        assertFalse(check.update(false, 64 * second));
        assertTrue(check.update(false, 66 * second));
        assertFalse(check.isOff);
    }
}
