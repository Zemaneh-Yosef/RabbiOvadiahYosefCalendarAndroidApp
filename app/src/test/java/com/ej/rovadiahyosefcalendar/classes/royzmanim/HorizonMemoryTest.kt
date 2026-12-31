package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/** A city's horizon takes tens of MB: it is in memory once however many places in the city are asked for, mostly
 * read in place from its file, and other cities' only while they are used. */
class HorizonMemoryTest {
    @get:Rule val data = DataHarness()

    private var downloads = 0

    /** An area of 0.2 degrees around each whole degree of latitude. */
    private fun answer(lat: Double): String {
        val c = Math.round(lat).toDouble()
        return """{"mode":"vantage","terrain":{"algo":8,"fine":"a","layers":"b"},"params":{"minKm":1.0},"area":{"name":"Area $c","bbox":[${c - 0.1},34.9,${c + 0.1},35.1]},
            "points":[{"lat":$c,"lon":35.0,"ground":10.0,"height":11.8,"sunrise":[{"azimuthDeg":90.0,"distanceKm":5.0,"heightM":80.0,"baseCandidates":[[5.0,12.5],[6.0,13.5]]},
            {"azimuthDeg":90.1,"distanceKm":5.1,"heightM":81.0,"baseCandidates":[[5.0,12.5],[6.0,13.5]]}],"sunset":null}]}"""
    }

    @Before
    fun offline() {
        data.setSwitches(weather = false, haze = false)
        data.clock.set(1_797_000_000_000L)
        data.transport { url, _, _, _ ->
            val lat = Regex("lat=([-0-9.]+)").find(url)?.groupValues?.get(1)?.toDouble()
            if ("/v1/horizon?" in url && lat != null) { downloads++; HttpResponse(200, answer(lat).toByteArray(), emptyMap()) }
            else HttpResponse(404, "{}".toByteArray(), emptyMap())
        }
    }

    @Test
    fun pressureKeepsActiveDataAndStoredHorizonsUsable() {
        val geo = GeoLocation("Test", 31.0, 35.0, 10.0, ZoneOffset.UTC)
        val stored = RefractionRepository.load(31.0, 35.0)
        val live = RefractionSupport.calculatorFor(stored, geo)
        val date = LocalDate.of(2027, 1, 1)
        val before = live.getUTCSunrise(date, geo, 90.0, true)
        RefractionSupport.releaseUnusedMemory()
        RefractionSupport.releaseUnusedMemory()
        val again = RefractionRepository.cached(31.0, 35.0)
        assertSame(stored.horizon, again?.horizon)
        assertEquals(before, live.getUTCSunrise(date, geo, 90.0, true), 0.0)
        val rebuilt = RefractionSupport.calculatorFor(stored, geo)
        assertNotSame(live, rebuilt)
        assertEquals(before, rebuilt.getUTCSunrise(date, geo, 90.0, true), 0.0)
        data.relaunch()
        assertNotNull(RefractionRepository.cached(31.0, 35.0)?.horizon)
        assertEquals(1, downloads)
    }

    @Test
    fun placesInOneAreaShareItsHorizon() {
        val first = RefractionRepository.load(31.0, 35.0).horizon
        assertNotNull(first)
        for (i in 1..20) {
            assertSame("read, fix $i", first, RefractionRepository.cached(31.0 + i * 0.001, 35.0)?.horizon)
            assertSame("loaded, fix $i", first, RefractionRepository.load(31.0 + i * 0.001, 35.0).horizon)
        }
        assertEquals(1, downloads)
        // and in the next run of the app, where it is read from storage
        data.relaunch()
        val again = RefractionRepository.cached(31.0, 35.0)?.horizon
        assertNotNull(again)
        assertNotSame(first, again)
        assertSame(again, RefractionRepository.cached(31.05, 35.0)?.horizon)
        assertSame(again, RefractionRepository.load(31.06, 35.0).horizon)
    }

    @Test
    fun aSharedHorizonIsStillCheckedForEachPlace() {
        assertNotNull(RefractionRepository.load(31.0, 35.0).horizon)
        assertNull("outside the area", RefractionRepository.cached(31.5, 35.0)?.horizon)
        assertNotNull(RefractionRepository.load(32.0, 35.0).horizon)
        assertEquals(2, downloads)
    }

    /** Another place's data stay only while something (a calendar, or a view of them with a setting off) uses them. */
    @Test
    fun onlyPlacesInUseAreKept() {
        fun data(h: HorizonSet?) = RefractionRepository.RefractionData(null, h, null, null, null, null, false, emptyList())
        fun set() = HorizonSet("vantage", emptyList())
        val m = RefractionRepository.RecentData()
        val used = data(set())
        m["used"] = used
        m["unused"] = data(set())
        val here = set()
        m["here"] = data(here)
        m["here too"] = data(here)
        collect { m["unused"] == null }
        // (asking for one makes its place the last used, so these are asked for in this order)
        assertNotNull(m["here"]); assertNotNull(m["here too"])
        assertSame(used, m["used"])
        for (i in 0 until 50) m["n$i"] = data(null)
        assertNotNull(m["n49"])
        collect { m["n0"] == null }
    }

    /** With a setting off, the calendars use a view of the data: it keeps them in memory while it is used, and no longer. */
    @Test
    fun aViewKeepsItsDataOnlyWhileUsed() {
        val haze = RefractionSupport.hazeTzet
        RefractionSupport.hazeTzet = false
        try {
            val m = RefractionRepository.RecentData()
            fun data() = RefractionRepository.RefractionData(null, HorizonSet("vantage", emptyList()), null, null, null, null, false, emptyList())
            m["place"] = data()
            var view: RefractionRepository.RefractionData? = RefractionSupport.withSettings(m["place"]!!)
            assertSame(view, RefractionSupport.withSettings(m["place"]!!))
            m["other"] = data()
            repeat(5) { System.gc(); Thread.sleep(20) }
            assertSame(view, RefractionSupport.withSettings(m["place"]!!))
            view = null
            m["other"]
            collect { m["place"] == null }
        } finally { RefractionSupport.hazeTzet = haze }
    }

    /** What two places have in common is in memory once, and only while one of them is. */
    @Test
    fun whatPlacesShareIsKeptOnceWhileUsed() {
        val shared = RefractionRepository.Shared<IntArray>()
        var made = 0
        fun make() = shared.get("a") { made++; IntArray(1000) }
        var one: IntArray? = make()
        assertSame(one, make())
        assertEquals(1, made)
        val gone = java.lang.ref.WeakReference(one)
        one = null
        collect { gone.get() == null }
        make()
        assertEquals(2, made)
    }

    /** The calculator's cached thresholds don't keep a horizon in memory that nothing else uses. */
    @Test
    fun theCalculatorLetsAHorizonGo() {
        val calc = ROYSPACalculator()
        val geo = GeoLocation("", 31.778, 35.235, 0.0, ZoneOffset.ofHours(2))
        fun use(): java.lang.ref.WeakReference<HorizonProfile> {
            val set = HorizonClient.ServerHorizon(HorizonClient.read(Fixtures.text("horizon-jerusalem-vantage.json").reader())).set
            assertTrue(calc.getVisibleSunrise(LocalDate.parse("2026-12-29"), geo, set).isFinite())
            return java.lang.ref.WeakReference(set.points.first { it.sunrise != null }.sunrise!!)
        }
        val profile = use()
        collect { profile.get() == null }
    }

    private fun collect(gone: () -> Boolean) {
        repeat(50) { System.gc(); if (gone()) return; Thread.sleep(20) }
        assertTrue("still in memory", false)
    }

    /** The JSON file an older version of the app stored is packed when it is read, with nothing in it changed. */
    @Test
    fun anOlderVersionsFileIsPackedAndReadInPlace() {
        val name = String.format(Locale.ROOT, "%.5f_%.5f", 31.0, 35.0)
        File(data.dir, "$name.static.json").writeText("""{"horizon":${answer(31.0)},"terrainCheckedAt":${data.clock.get()}}""")
        val points = RefractionRepository.cached(31.0, 35.0)!!.horizon!!.points[0].sunrise!!.points
        assertTrue(points is PackedHorizon.Directions)
        assertTrue("the older file is replaced", !File(data.dir, "$name.static.json").exists())
        for (p in points) assertEquals(listOf(listOf(5.0, 12.5), listOf(6.0, 13.5)), (p as DemHorizonPoint).baseCandidates!!.map { it.toList() })
        RefractionRepository.load(31.0, 35.0)
        assertEquals("the stored one is used", 0, downloads)
    }

    @Test
    fun aDownloadIsReadInPlaceOnceStored() {
        assertTrue(RefractionRepository.load(31.0, 35.0).horizon!!.points[0].sunrise!!.points is PackedHorizon.Directions)
    }

    private fun bits(q: HorizonPoint) = (q as DemHorizonPoint).let { p ->
        listOf(p.azimuthDeg, p.distanceKm, p.heightM, p.floorM, p.alternates.map { it.toList() }, p.baseCandidates?.map { it.toList() })
    }

    /** What the calculator needs of all a profile's points is the same from the stored numbers as from the points themselves. */
    @Test
    fun theSummariesOfAStoredHorizonAreThoseOfItsPoints() {
        val plain = HorizonClient.ServerHorizon(HorizonClient.read(Fixtures.text("horizon-jerusalem-vantage.json").reader()))
        val stored = PackedHorizon.unpack(PackedHorizon.pack(plain.meta, plain.set)!!)!!.built!!
        fun summary(p: HorizonProfile, eyeM: Double) = p.extents.from(eyeM).let { e ->
            listOf(p.lowestTerrainM, p.floors.count, p.floors.lowestM, p.byAzimuth.order.toList(), p.byAzimuth.azimuthDeg.toList(), e.topM, e.farM, e.steepest)
        }
        var compared = 0
        for ((i, p) in plain.set.points.withIndex()) for (event in SolarEvent.entries) {
            val profile = p.profile(event) ?: continue
            val other = stored.points[i].profile(event)!!
            assertTrue(other.points is PackedHorizon.Directions)
            assertEquals(summary(profile, p.height), summary(other, p.height))
            // out of order, the points are still sorted
            val turned = HorizonProfile(profile.points.reversed()).byAzimuth.azimuthDeg.toList()
            assertEquals(profile.byAzimuth.azimuthDeg.toList(), turned)
            compared++
        }
        assertTrue(compared > 0)
    }

    /** What is held in memory is a copy: every direction reads the same, held or not, and so every time is the same. */
    @Test
    fun theWeekHeldInMemoryChangesNothing() {
        val json = Fixtures.text("horizon-jerusalem-vantage.json")
        val plain = HorizonClient.ServerHorizon(HorizonClient.read(json.reader()))
        val set = PackedHorizon.unpack(PackedHorizon.pack(plain.meta, plain.set)!!)!!.built!!
        fun profiles(s: HorizonSet) = s.points.flatMap { listOf(it.sunrise, it.sunset) }.map { p -> p?.points?.map(::bits) }
        val whole = profiles(plain.set)
        assertEquals(whole, profiles(set))
        val geo = GeoLocation("", 31.778, 35.235, 0.0, ZoneOffset.ofHours(2))
        val calc = ROYSPACalculator()
        val other = ROYSPACalculator()
        for (from in listOf("2026-12-29", "2027-03-18", "2027-06-20", "2027-09-23").map(LocalDate::parse)) {
            set.holdWeek(from, 31.778)
            assertEquals("$from", whole, profiles(set))
            val held = set.points.mapNotNull { it.sunrise?.points as? PackedHorizon.Directions }
            assertTrue("$from: some are held", held.sumOf { it.heldCount } > 0)
            assertTrue("$from: not all", held.sumOf { it.heldCount } < held.sumOf { it.size } / 2)
            for (date in listOf(from, from.plusDays(7), from.plusDays(90)))
                assertEquals("$date", calc.getVisibleSunrise(date, geo, plain.set).toRawBits(), other.getVisibleSunrise(date, geo, set).toRawBits())
        }
    }
}
