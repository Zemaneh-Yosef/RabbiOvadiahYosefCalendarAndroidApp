package com.ej.rovadiahyosefcalendar.classes

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.ForkJoinWorkerThread
import java.util.stream.IntStream

/**
 * A thread a core, at one priority, for work shared out among the cores: the calculations ([Calculations], above normal) and the
 * Netz screen's pictures ([com.ej.rovadiahyosefcalendar.classes.netz.Visuals], normal), so that the shared ForkJoin pool's
 * normal priority doesn't put the two level. Android maps Java priorities to nice values: 4 -> 10 (the background priority),
 * 5 -> 0, 6 -> -2; the screen's own drawing runs at -10, ahead of both.
 */
class CorePool(private val name: String, val priority: Int) {
    private val pool: ForkJoinPool by lazy {
        ForkJoinPool(Runtime.getRuntime().availableProcessors(), { p ->
            object : ForkJoinWorkerThread(p) {}.apply {
                name = "${this@CorePool.name}-$poolIndex"
                priority = this@CorePool.priority
                isDaemon = true
            }
        }, null, false)
    }

    /** How many threads the pool has (the device's cores). */
    val size: Int get() = Runtime.getRuntime().availableProcessors()

    /** Runs [body] for 0 until [n] on the pool's threads, as `IntStream.range(0, n).parallel().forEach(body)`, and returns once all have run. */
    fun parallelFor(n: Int, body: (Int) -> Unit) = run { IntStream.range(0, n).parallel().forEach(body) }

    /** Runs [block] on the pool (a parallel stream started in it shares out among the pool's threads), blocking until it is done. */
    fun <T> run(block: () -> T): T {
        val here = Thread.currentThread()
        if (here is ForkJoinWorkerThread && here.pool === pool) return block()
        val task = pool.submit(Callable(block))
        try {
            return task.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } catch (e: InterruptedException) {
            task.cancel(true)
            throw e
        }
    }
}

/**
 * The cores the calculations the zmanim are made of (the visible sunrise's ray tracing) are shared out among: above normal
 * priority, as the visible sunrise's own thread (see RefractionSupport), so the Netz screen's pictures never hold them up.
 */
object Calculations {
    val pool = CorePool("calculations", Thread.NORM_PRIORITY + 1)
}
