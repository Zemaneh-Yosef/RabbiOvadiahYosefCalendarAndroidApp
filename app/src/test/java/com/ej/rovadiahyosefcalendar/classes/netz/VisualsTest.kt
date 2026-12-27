package com.ej.rovadiahyosefcalendar.classes.netz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicIntegerArray

/** The Netz screen's pictures are worked out on threads below the calculations' priority, so those come first (see Visuals). */
class VisualsTest {
    @Test
    fun picturesRunBelowTheCalculations() {
        val priorities = ConcurrentHashMap.newKeySet<Int>()
        val names = ConcurrentHashMap.newKeySet<String>()
        val ran = AtomicIntegerArray(1000)
        Visuals.parallelFor(1000) { i ->
            ran.incrementAndGet(i)
            priorities.add(Thread.currentThread().priority)
            names.add(Thread.currentThread().name)
        }
        for (i in 0 until 1000) assertEquals("each index once", 1, ran.get(i))
        assertEquals(setOf(Visuals.PRIORITY), priorities)
        assertTrue(Visuals.PRIORITY < com.ej.rovadiahyosefcalendar.classes.Calculations.pool.priority)
        assertTrue(names.all { it.startsWith("visuals-") })
        // nested: runs in place, no deadlock
        assertEquals(42, Visuals.run { Visuals.run { 42 } })
    }

    @Test(expected = IllegalStateException::class)
    fun failuresComeThroughAsThemselves() {
        Visuals.run { throw IllegalStateException("x") }
    }
}
