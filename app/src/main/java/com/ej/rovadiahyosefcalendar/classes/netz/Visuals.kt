package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.CorePool

/**
 * The cores the Netz screen's pictures (the sky's tables and frames, the panorama) are worked out on: one
 * normal-priority thread a core, so the calculations the zmanim are made of (the visible sunrise, at above-normal priority;
 * see RefractionSupport and Calculations) and the screen's own drawing come first. Not the background priority: with it the
 * pictures got almost no time until the visible sunrise was done, and the screen stayed empty for seconds.
 */
object Visuals {
    /** Java priority 5: Android maps it to nice 0. */
    const val PRIORITY = Thread.NORM_PRIORITY

    private val pool = CorePool("visuals", PRIORITY)

    /** Runs [body] for 0 until [n] on the pool's threads, and returns once all have run (see [CorePool.parallelFor]). */
    fun parallelFor(n: Int, body: (Int) -> Unit) = pool.parallelFor(n, body)

    /** Runs [block] on the pool, blocking until it is done (see [CorePool.run]). */
    fun <T> run(block: () -> T): T = pool.run(block)
}
