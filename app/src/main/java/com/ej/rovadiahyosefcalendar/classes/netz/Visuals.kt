package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.CorePool

/**
 * The cores the Netz screen's pictures (the sky's tables and frames, the panorama) are worked out on: one low-priority
 * thread a core (Android nice 10, the background priority), so the calculations the zmanim are made of (the visible
 * sunrise, at above-normal priority; see RefractionSupport and Calculations) and the screen's own drawing come first. On an
 * otherwise idle phone the pictures still get every core.
 */
object Visuals {
    /** Java priority 4: Android maps it to nice 10 (THREAD_PRIORITY_BACKGROUND). */
    const val PRIORITY = Thread.NORM_PRIORITY - 1

    private val pool = CorePool("visuals", PRIORITY)

    /** Runs [body] for 0 until [n] on the pool's threads, and returns once all have run (see [CorePool.parallelFor]). */
    fun parallelFor(n: Int, body: (Int) -> Unit) = pool.parallelFor(n, body)

    /** Runs [block] on the pool, blocking until it is done (see [CorePool.run]). */
    fun <T> run(block: () -> T): T = pool.run(block)
}
