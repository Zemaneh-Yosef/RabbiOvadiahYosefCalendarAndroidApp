package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The stored form of a horizon ([PackedHorizon]) gives back exactly what the server's JSON says. */
class PackedHorizonTest {
    private fun horizon(json: String) = HorizonClient.ServerHorizon(HorizonClient.read(json.reader()))

    private fun bits(v: Double?) = v?.toRawBits()
    private fun bits(l: List<DoubleArray>?) = l?.map { p -> p.map { it.toRawBits() } }
    private fun bits(p: HorizonProfile?) = p?.points?.map { q ->
        q as DemHorizonPoint
        listOf(bits(q.azimuthDeg), bits(q.distanceKm), bits(q.heightM), bits(q.floorM), bits(q.alternates), bits(q.baseCandidates))
    }
    private fun bits(s: HorizonSet) = listOf(s.mode, s.algorithm, s.terrainKey, bits(s.minKm), s.fullHorizons, s.contentHash) + s.points.map { p ->
        listOf(bits(p.lat), bits(p.lon), bits(p.ground), bits(p.height), p.wins.mapValues { bits(it.value) }, bits(p.sunrise), bits(p.sunset))
    }

    private fun sameAfterPacking(json: String, name: String) {
        val h = horizon(json)
        val bytes = PackedHorizon.pack(h.meta, h.set)
        assertNotNull("$name: not packed", bytes)
        val back = PackedHorizon.unpack(bytes!!)
        assertNotNull("$name: not read", back)
        val again = HorizonClient.ServerHorizon(back!!)
        assertEquals(name, bits(h.set), bits(again.set))
        assertEquals("$name: the hash stored is the one computed", h.set.contentHash, HorizonSet(again.set.mode, again.set.points).contentHash)
        assertEquals("$name: the other members", h.meta.toString(), again.meta.toString())
        assertEquals(h.terrain, again.terrain)
        assertEquals(h.areaName, again.areaName)
    }

    @Test
    fun givesBackTheServersNumbers() {
        for (name in listOf("horizon-jerusalem.json", "horizon-jerusalem-base.json", "horizon-jerusalem-vantage.json", "horizon-telaviv-coast.json"))
            sameAfterPacking(Fixtures.text(name), name)
    }

    private fun small(height: String) = """{"mode":"vantage","terrain":{"algo":3,"fine":"a","layers":"b"},"params":{"minKm":1.0},"points":[
        {"lat":31.78,"lon":35.21,"ground":-0.0,"height":1.8,"sunrise":[{"azimuthDeg":90.0,"distanceKm":4.266,"heightM":$height,"floorM":-420.3,
        "alternates":[[5.0,12.5]],"baseCandidates":[[5.0,12.5]]},{"azimuthDeg":90.1,"distanceKm":4.27,"heightM":3.0,"baseCandidates":[]}],"sunset":null}]}"""

    @Test
    fun keepsMinusZeroMissingAndEmptyLists() = sameAfterPacking(small("-0.0"), "small")

    @Test
    fun aNumberItCannotHoldExactlyIsNotPacked() {
        for (v in listOf("70.12345", "3000000.0")) { val h = horizon(small(v)); assertNull(v, PackedHorizon.pack(h.meta, h.set)) }
        val measured = horizon("""{"points":[{"lat":1.0,"lon":2.0,"sunrise":[{"azimuthDeg":90.0,"elevationDeg":1.5}]}]}""")
        assertNull(PackedHorizon.pack(measured.meta, measured.set))
    }

    @Test
    fun aDamagedFileIsNotRead() {
        val h = horizon(small("70.1"))
        val bytes = PackedHorizon.pack(h.meta, h.set)!!
        for (i in bytes.indices) assertNull("byte $i", PackedHorizon.unpack(bytes.clone().also { it[i] = (it[i] + 1).toByte() }))
        for (n in 0 until bytes.size) assertNull("cut at $n", PackedHorizon.unpack(bytes.copyOf(n)))
    }
}
