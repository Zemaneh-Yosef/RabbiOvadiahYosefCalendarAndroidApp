package com.ej.rovadiahyosefcalendar.classes.royzmanim

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Runs the parts of a load side by side; they mostly wait on the network, or on one another (so there is no limit on how many). */
internal val fetchers = Executors.newCachedThreadPool { r -> Thread(r, "refraction-fetch").apply { isDaemon = true } }

internal fun <T> fetch(body: () -> T): Future<T> = fetchers.submit(Callable { body() })

/** The answer once it is in; throws what it failed with. */
internal fun <T> Future<T>.await(): T = try { get() } catch (e: ExecutionException) { throw e.cause ?: e }

/** Like [fetch], but a failure is an answer too. */
internal fun <T> fetchSettled(body: () -> T): Future<Result<T>> =
    fetch { try { Result.success(body()) } catch (e: Exception) { Result.failure(e) } }
