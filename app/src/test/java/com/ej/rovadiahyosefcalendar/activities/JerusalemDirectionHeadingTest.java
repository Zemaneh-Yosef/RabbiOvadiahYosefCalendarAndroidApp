package com.ej.rovadiahyosefcalendar.activities;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Row-major rotation matrices: column 0 is the screen's right, column 1 its top, column 2 its front, in (east, north, up). */
public class JerusalemDirectionHeadingTest {

    @Test
    public void flatTopPointingNorth() {
        assertEquals(0, JerusalemDirectionMapsActivity.headingDegrees(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1}), 1e-6);
    }

    @Test
    public void flatTopPointingEast() {
        // right = south, top = east, front = up
        assertEquals(90, JerusalemDirectionMapsActivity.headingDegrees(new float[]{0, 1, 0, -1, 0, 0, 0, 0, 1}), 1e-6);
    }

    @Test
    public void heldUprightBackFacingNorth() {
        // right = east, top = up, front = south (so the back faces north)
        assertEquals(0, JerusalemDirectionMapsActivity.headingDegrees(new float[]{1, 0, 0, 0, 0, -1, 0, 1, 0}), 1e-6);
    }

    @Test
    public void turnDirection() {
        assertEquals(35, JerusalemDirectionMapsActivity.turnDegrees(20, 55), 1e-6);// Jerusalem is to the right
        assertEquals(-30, JerusalemDirectionMapsActivity.turnDegrees(85, 55), 1e-6);// to the left
        assertEquals(20, JerusalemDirectionMapsActivity.turnDegrees(350, 10), 1e-6);// across north
        assertEquals(-20, JerusalemDirectionMapsActivity.turnDegrees(10, 350), 1e-6);
    }

    @Test
    public void heldUprightBackFacingWest() {
        // right = north, top = up, front = east (so the back faces west)
        assertEquals(-90, JerusalemDirectionMapsActivity.headingDegrees(new float[]{0, 0, 1, 1, 0, 0, 0, 1, 0}), 1e-6);
    }
}
