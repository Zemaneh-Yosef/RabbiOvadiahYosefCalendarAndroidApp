package com.ej.rovadiahyosefcalendar.classes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What SharedPlace reads from shared text, without the network. */
class SharedPlaceTest {
    private fun coords(f: SharedPlace.Found) = "${f.latitude},${f.longitude}"

    @Test
    fun googleShareIsNameAndShortLink() {
        val f = SharedPlace.parse("Western Wall\nhttps://maps.app.goo.gl/AbCdEf123")
        assertFalse(f.hasCoordinates)// the short link is followed by find(), not parse()
        assertEquals("Western Wall", f.query)// the link is not sent to the Geocoder
        assertTrue(SharedPlace.isShortLink("https://maps.app.goo.gl/AbCdEf123"))
    }

    @Test
    fun googleFullLinks() {
        // the place pin (!3d!4d) wins over the map centre (@)
        val pin = SharedPlace.parse("https://www.google.com/maps/place/Western+Wall/@31.7768,35.2330,17z/data=!3m1!4b1!4m6!3m5!1s0x1!8m2!3d31.7767!4d35.2345")
        assertEquals("31.7767,35.2345", coords(pin))
        assertEquals("Western Wall", SharedPlace.nameIn("https://www.google.com/maps/place/Western+Wall/@31.7768,35.2330,17z"))
        assertEquals("47.5951518,-122.3316393", coords(SharedPlace.parse("https://www.google.com/maps/search/?api=1&query=47.5951518,-122.3316393")))
        assertEquals("31.77,35.23", coords(SharedPlace.parse("https://maps.google.com/?q=31.77,35.23")))
    }

    @Test
    fun appleLinks() {
        val f = SharedPlace.parse("https://maps.apple.com/?ll=31.7767,35.2345&q=Western%20Wall")
        assertEquals("31.7767,35.2345", coords(f))
        assertEquals("Western Wall", f.name)
        assertEquals("40.7075,-74.0113", coords(SharedPlace.parse("https://maps.apple.com/?coordinate=40.7075,-74.0113&name=Manhattan")))
        val address = SharedPlace.parse("https://maps.apple.com/place?address=1%20Main%20St%2C%20Lakewood%2C%20NJ")
        assertFalse(address.hasCoordinates)
        assertEquals("1 Main St, Lakewood, NJ", address.query)
    }

    @Test
    fun plainText() {
        assertEquals("31.7767,35.2345", coords(SharedPlace.parse("31.7767, 35.2345")))
        val name = SharedPlace.parse("Bnei Brak")
        assertFalse(name.hasCoordinates)
        assertEquals("Bnei Brak", name.query)
        assertNull(SharedPlace.coordinatesIn("Route 1, Jerusalem"))
    }
}
