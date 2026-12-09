package com.ej.rovadiahyosefcalendar.classes.testsupport

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import kotlin.math.abs

/**
 * A loosely typed view of fixture JSON (the iOS app's `J`; the fixtures are written by the iOS app's generate-astro.mjs, where NaN
 * is null). org.json can misread a 17-digit number by an ulp: far below every tolerance the fixtures are compared at.
 */
class J(raw: Any?) {
    /** The value: JSONObject, JSONArray, Number, String, Boolean, or null (also for JSON null). */
    val v: Any? = if (raw == null || raw === JSONObject.NULL) null else raw

    operator fun get(k: String): J = J((v as? JSONObject)?.opt(k))
    operator fun get(i: Int): J { val a = v as? JSONArray; return J(if (a != null && i >= 0 && i < a.length()) a.opt(i) else null) }
    val array: List<J> get() = (v as? JSONArray)?.let { a -> List(a.length()) { J(a.opt(it)) } } ?: emptyList()
    val isNull: Boolean get() = v == null
    /** A number; NaN for null / missing. */
    val d: Double get() = dOpt ?: Double.NaN
    val dOpt: Double? get() = (v as? Number)?.toDouble()
    val i: Int get() = d.toInt()
    val s: String get() = sOpt ?: ""
    val sOpt: String? get() = v as? String
    val b: Boolean get() = bOpt ?: false
    val bOpt: Boolean? get() = v as? Boolean
    val doubles: List<Double> get() = array.map { it.d }
    /** The raw JSONObject / JSONArray, for the production parsers that take them. */
    val obj: JSONObject get() = v as JSONObject
    val arr: JSONArray get() = v as JSONArray
    override fun toString() = v?.toString() ?: "null"
}

object Fixtures {
    private fun text(name: String): String =
        (Fixtures::class.java.classLoader!!.getResource(name) ?: error("missing test resource $name")).readText()

    fun json(name: String): J = J(JSONObject(text(name)))
    fun obj(name: String): JSONObject = JSONObject(text(name))
}

/**
 * Equal within tol; null / NaN (null in a fixture) equal only to NaN (the iOS app's assertClose). category and what only name the
 * failure.
 */
fun assertClose(actual: Double?, expected: Double?, tol: Double, category: String, what: String) {
    val a = actual ?: Double.NaN
    val e = expected ?: Double.NaN
    if (a.isNaN() || e.isNaN()) {
        assertTrue("$category $what: expected $e, got $a", a.isNaN() && e.isNaN())
        return
    }
    if (a == e) return
    val dev = abs(a - e)
    assertTrue("$category $what: expected $e, got $a (off by $dev, tolerance $tol)", dev <= tol)
}
