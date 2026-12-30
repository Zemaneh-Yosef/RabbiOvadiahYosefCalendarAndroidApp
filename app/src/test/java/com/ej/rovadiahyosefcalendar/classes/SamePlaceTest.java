package com.ej.rovadiahyosefcalendar.classes;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** GPS noise is told from a move by what each fix says of its own accuracy. */
public class SamePlaceTest {
    @Test
    public void noiseIsNotAMove() {
        assertTrue(LocationResolver.isSamePlace(0, 0, 0));
        assertTrue(LocationResolver.isSamePlace(40, 20, 20));
        assertFalse(LocationResolver.isSamePlace(50, 20, 20));
        assertFalse("two precise fixes", LocationResolver.isSamePlace(20, 5, 5));
    }

    @Test
    public void aRoughFixDoesNotReplaceAPreciseOneItAgreesWith() {
        assertTrue(LocationResolver.isSamePlace(1000, 2000, 5));
        assertFalse(LocationResolver.isSamePlace(5000, 2000, 5));
    }

    @Test
    public void aPreciseFixReplacesARoughOne() {
        assertFalse(LocationResolver.isSamePlace(300, 5, 2000));
        assertFalse("kept without its accuracy", LocationResolver.isSamePlace(300, 5, Float.MAX_VALUE));
    }
}
