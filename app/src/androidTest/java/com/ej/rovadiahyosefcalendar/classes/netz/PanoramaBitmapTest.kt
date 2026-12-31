package com.ej.rovadiahyosefcalendar.classes.netz

import org.junit.Assert.*
import org.junit.Test

class PanoramaBitmapTest {
    @Test fun bitmapOwnsThePixelsAndRetintDoesNotNeedTheSourceArray() {
        val view = PanoramaView(31.5, 34.6, 320.0, 95.0, 0.0, 0.5f, 30.0, 2, 2)
        val colour = 0xff2468ac.toInt()
        val spans = Spans(intArrayOf(1, colour, 0, 1, colour, 0), intArrayOf(0, 1, 2), doubleArrayOf(10000.0))
        val source = Panorama(view, intArrayOf(0, 0, colour, colour), floatArrayOf(1f, 1f), 320.0, spans = spans)
        val bitmap = source.bitmap
        assertNull(source.pendingPixels)
        assertSame(bitmap, source.bitmap)
        assertEquals(0, bitmap.getPixel(0, 0))
        assertEquals(colour, bitmap.getPixel(1, 1))
        val tinted = checkNotNull(PanoramaRenderer.retint(source, SkyAir(aod = 0.6)))
        assertSame(source.spans, tinted.spans)
        assertSame(source.skylineY, tinted.skylineY)
        assertEquals(0, tinted.bitmap.getPixel(0, 0))
        assertNotEquals(colour, tinted.bitmap.getPixel(1, 1))
        assertNull(tinted.pendingPixels)
        assertFalse(bitmap.isRecycled)
        assertEquals(colour, bitmap.getPixel(1, 1))
    }
}
