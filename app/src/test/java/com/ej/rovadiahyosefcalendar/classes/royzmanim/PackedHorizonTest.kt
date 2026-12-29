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

    /** The server's packed form, as the website's own test has it (horizon-pack.test.mjs), and stored. */
    @Test
    fun readsTheServersPackedForm() {
        val columns = """"count":[2,1],"sunrise.azimuth":[6010,10],"sunrise.distance":[12345,-345],"sunrise.height":[152,-3],"sunrise.hasFloor":[1,0],"sunrise.floor":[-4],"sunrise.alternates.count":[3,0],"sunrise.alternates.distance":[1001,1],"sunrise.alternates.height":[55,-60],"sunset.azimuth":[24000],"sunset.distance":[2000],"sunset.height":[0],"sunset.hasFloor":[1],"sunset.floor":[0],"sunset.alternates.count":[0],"sunset.alternates.distance":[],"sunset.alternates.height":[]"""
        val bases = ""","sunrise.baseCandidates.count":[0,1],"sunrise.baseCandidates.distance":[],"sunrise.baseCandidates.height":[],"sunset.baseCandidates.count":[2],"sunset.baseCandidates.distance":[30500],"sunset.baseCandidates.height":[12]"""
        fun answer(columns: String, packed: Int = 1) = """{"mode":"vantage","fullHorizons":true,"packed":$packed,"id":"abc","hasBase":true,"area":null,"points":[{"lat":40,"lon":-74,"ground":5,"height":6.8,"wins":{}}],"columns":{$columns}}"""
        fun values(p: HorizonProfile?) = p!!.points.map { q ->
            q as DemHorizonPoint
            listOf(q.azimuthDeg, q.distanceKm, q.heightM, q.floorM?.takeIf { it.isFinite() }, q.alternates?.map { it.toList() } ?: emptyList<Any>(), q.baseCandidates?.map { it.toList() })
        }
        val set = horizon(answer(columns + bases)).set
        val p = set.points[0]
        assertEquals(listOf(listOf(60.1, 12.345, 15.2, -0.4, listOf(listOf(1.001, 5.5), listOf(1.002, -0.5)), null),
            listOf(60.2, 12.0, 14.9, null, emptyList<Any>(), emptyList<Any>())), values(p.sunrise))
        assertEquals(listOf(listOf(240.0, 2.0, 0.0, 0.0, emptyList<Any>(), listOf(listOf(30.5, 1.2)))), values(p.sunset))
        assertEquals("abc", set.id)
        assertEquals(6.8, p.height, 0.0)
        assertEquals(listOf(true, false), listOf(set.carriesBase, set.baseLeftOut))
        val bare = horizon(answer(columns)).set
        assertEquals("without base candidates: known to have been left out", listOf(true, true), listOf(bare.carriesBase, bare.baseLeftOut))
        sameAfterPacking(answer(columns + bases), "packed")
        sameAfterPacking(answer(columns), "packed without bases")
        val kept = horizon(answer(columns)).let { HorizonClient.ServerHorizon(PackedHorizon.unpack(PackedHorizon.pack(it.meta, it.set)!!)!!).set }
        assertEquals(listOf(true, true, "abc"), listOf(kept.carriesBase, kept.baseLeftOut, kept.id))
        for (bad in listOf(answer(columns, packed = 2), answer(columns.replace("\"count\":[2,1]", "\"count\":[2,2]")), answer(columns.replace("\"sunset.height\":[0]", "\"sunset.height\":[]"))))
            assertEquals("refused", null, runCatching { horizon(bad) }.getOrNull())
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
