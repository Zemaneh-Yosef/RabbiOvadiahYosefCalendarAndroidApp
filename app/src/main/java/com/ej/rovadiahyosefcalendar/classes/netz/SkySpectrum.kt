package com.ej.rovadiahyosefcalendar.classes.netz

import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The colour of the sky's light in any direction, worked out wavelength by wavelength (400-700 nm) through a round Earth's
 * air, as the physical skies of planetariums and games do it:
 *  - the air's molecules (Rayleigh, ~lambda^-4: the blue), thinning with height on a scale set by the air's temperature;
 *  - the haze (Mie): the day's aerosol optical depth at 550 nm, falling off with height on its scale height, its colour
 *    (Angstrom exponent), how much it scatters forward (the whitish glow around the Sun) and how much it absorbs, all by
 *    what the haze is ([Optics], from [SkyAir]);
 *  - the ozone layer (the standard profile, peaking at ~22 km, scaled to the day's total), whose Chappuis band takes out orange and yellow: little by day, but the
 *    twilight's light crosses so much of it that it makes the blue hour;
 *  - the Earth's shadow: air the Sun no longer reaches is lit only by the rest of the sky, so the twilight colours and the
 *    shadow's rise come out by themselves;
 *  - the light scattered more than once, by S. Hillaire's method ("A Scalable and Production Ready Sky and Atmosphere
 *    Rendering Technique", Eurographics 2020): at every height and Sun angle, the light reaching that air from the whole
 *    sky and the ground after one scattering, with all higher orders added as a geometric series (each order taken as
 *    scattering evenly in all directions). It depends only on the air, not on where the Sun is, so it is worked out once
 *    per air ([of]) and looked up.
 * It gives the light's brightness (cd/m^2) and its colour; the Moon's light is worked out the same way, from its direction.
 */
internal class SkySpectrum private constructor(o: Optics) {
    /**
     * The air, as the spectrum needs it: the haze's optical depth at 550 nm, scale height (m), Angstrom exponent, forward
     * scattering (g) and single-scattering albedo at 440 and 670 nm; the air's temperature (C); the observer's height (m); the
     * total ozone (Dobson units).
     */
    data class Optics(
        val aod: Double,
        val temperatureC: Double,
        val elevationM: Double,
        val hazeScaleM: Double = 1_200.0,
        val angstrom: Double = 1.3,
        val g: Double = 0.76,
        val albedoBlue: Double = 0.9,
        val albedoRed: Double = 0.9,
        val ozoneDu: Double = 300.0,
    )

    private val r0 = R + max(0.0, o.elevationM)
    /** the air's density (relative to sea level's, for its column: 8 km of sea-level air) every [RHO_STEP_M] up to the top */
    private val rho = densityProfile(o.temperatureC, o.elevationM)
    private fun rhoR(h: Double): Double {
        val f = min(max(h, 0.0), TOP - R - 1) / RHO_STEP_M
        val i = f.toInt()
        return rho[i] + (rho[i + 1] - rho[i]) * (f - i)
    }
    /** the haze's profile (per m: its column is 1) every [RHO_STEP_M] */
    private val haze = hazeProfile(o.aod, o.hazeScaleM, o.elevationM)
    private fun rhoM(h: Double): Double {
        val f = min(max(h, 0.0), TOP - R - 1) / RHO_STEP_M
        val i = f.toInt()
        return haze[i] + (haze[i + 1] - haze[i]) * (f - i)
    }
    private val g = o.g
    private val betaR = DoubleArray(NL) { 0.0088 * (L[it] / 1000).pow(-4.05) / 8000.0 }// per m at sea level
    private val betaMe = DoubleArray(NL) { max(0.0, o.aod) * (L[it] / 550).pow(-o.angstrom) }
    private val betaMs = DoubleArray(NL) {
        val f = ((L[it] - 440) / (670 - 440)).coerceIn(0.0, 1.0)
        (o.albedoBlue + (o.albedoRed - o.albedoBlue) * f) * betaMe[it]
    }
    private val betaO = DoubleArray(NL) { OZONE_XS[it] * o.ozoneDu * DOBSON_CM2 / OZONE_THICKNESS_M }

    // to the top of the air toward the Sun, from height h with the Sun at cos mu from the zenith: the path through each kind
    // of air (m of sea-level-dense air), on a grid (heights finer low down); NaN: the Sun is below that point's horizon
    private val lutR = FloatArray(NH * NM)
    private val lutM = FloatArray(NH * NM)
    private val lutO = FloatArray(NH * NM)

    /** the light scattered more than once, per unit of scattering, by height, Sun angle and wavelength (ln W m^-2 sr^-1 nm^-1) */
    private val ms = FloatArray(NHM * NMM * NL)

    init {
        IntStream.range(0, NH).parallel().forEach { i ->
            val h = hOf(i)
            for (j in 0 until NM) {
                val mu = muOf(j)
                val k = i * NM + j
                val r = R + h
                // the Sun's ray from here meets the ground: in the Earth's shadow
                if (mu < 0 && r * sqrt(1 - mu * mu) < R) { lutR[k] = Float.NaN; continue }
                val b = r * mu
                val len = -b + sqrt(b * b - (r * r - TOP * TOP))
                var dR = 0.0; var dM = 0.0; var dO = 0.0
                val n = 96
                for (s in 0 until n) {
                    val t = (s + 0.5) / n * len
                    val hs = sqrt(r * r + t * t + 2 * r * t * mu) - R
                    val ds = len / n
                    dR += rhoR(hs) * ds; dM += rhoM(hs) * ds; dO += ozone(hs) * ds
                }
                lutR[k] = dR.toFloat(); lutM[k] = dM.toFloat(); lutO[k] = dO.toFloat()
            }
        }
        buildMultipleScattering()
    }

    /**
     * The table of light scattered more than once: at height h with the Sun at cos mu from the zenith, the light reaching that
     * air from all around (its mean over directions), from every order of scattering from the second up. The second order
     * is Hillaire's (sunlight scattered once, toward here, from all around, plus the lit ground's); each higher order is
     * gathered the same way from the order before, looked up where it was scattered (each order taken as scattering evenly
     * in all directions), so light scattered high in the still-sunlit air reaches the air in the Earth's shadow below, as
     * in the deep twilight it does (a local series, Hillaire's L2 / (1 - f), leaves most of that out). The orders past the
     * last gathered are added as a geometric series of the last two.
     */
    private fun buildMultipleScattering() {
        val size = NHM * NMM * NL
        val total = DoubleArray(size)
        var cur = DoubleArray(size)
        var prev: DoubleArray? = null
        // what each height's surroundings are, worked out once for every Sun angle and order
        val around = arrayOfNulls<Around>(NHM)
        IntStream.range(0, NHM).parallel().forEach { around[it] = around(it) }
        val arounds = Array(NHM) { around[it]!! }
        for (order in 2..MS_ORDERS) {
            val next = DoubleArray(size)
            gather(cur.takeIf { order > 2 }, next, arounds)
            for (k in 0 until size) total[k] += next[k]
            prev = cur; cur = next
        }
        // the rest: each further order about the last's share of the one before
        for (k in 0 until size) {
            val p = prev!![k]
            val q = if (p > 0) (cur[k] / p).coerceIn(0.0, 0.9) else 0.0
            total[k] += cur[k] * q / (1 - q)
            // kept as a logarithm: across the Earth's shadow it falls by orders of magnitude within a cell, which a straight
            // interpolation would overstate
            ms[k] = ln(max(total[k], MS_FLOOR)).toFloat()
        }
    }

    /**
     * The air around one height of the table, looked at along each of [SPHERE]'s directions: at each step, where it is (its
     * height, and its up direction's x and z, which give the Sun's angle there for any Sun in the x-z plane) and how much
     * it scatters toward here, dimmed on the way (per wavelength); and where a direction meets the ground, the same for the
     * ground. None of it depends on the Sun, so every Sun angle and every order uses the same.
     */
    private class Around(val cx: DoubleArray, val cz: DoubleArray, val h: DoubleArray, val sc: DoubleArray,
                         val ground: BooleanArray, val gx: DoubleArray, val gz: DoubleArray, val tg: DoubleArray)

    private fun around(i: Int): Around {
        val r = R + hOfMs(i)
        val n = SPHERE_N * NS
        val cx = DoubleArray(n); val cz = DoubleArray(n); val hs = DoubleArray(n); val sc = DoubleArray(n * NL)
        val ground = BooleanArray(SPHERE_N); val gx = DoubleArray(SPHERE_N); val gz = DoubleArray(SPHERE_N)
        val tg = DoubleArray(SPHERE_N * NL)
        for ((di, d) in SPHERE.withIndex()) {
            val b = r * d[2]
            val disc = b * b - (r * r - R * R)
            val hitsGround = d[2] < 0 && disc >= 0
            val len = if (hitsGround) -b - sqrt(disc) else -b + sqrt(b * b - (r * r - TOP * TOP))
            val ds = len / NS
            var vR = 0.0; var vM = 0.0; var vO = 0.0
            for (s in 0 until NS) {
                val t = (s + 0.5) * ds
                val px = d[0] * t; val py = d[1] * t; val pz = r + d[2] * t
                val ry = sqrt(px * px + py * py + pz * pz)
                val h = ry - R
                val rhoR = rhoR(h); val rhoM = rhoM(h); val rhoO = ozone(h)
                val aR = vR + rhoR * ds / 2; val aM = vM + rhoM * ds / 2; val aO = vO + rhoO * ds / 2
                vR += rhoR * ds; vM += rhoM * ds; vO += rhoO * ds
                val k = di * NS + s
                cx[k] = px / ry; cz[k] = pz / ry; hs[k] = h
                for (l in 0 until NL)
                    sc[k * NL + l] = (betaR[l] * rhoR + betaMs[l] * rhoM) * exp(-(betaR[l] * aR + betaMe[l] * aM + betaO[l] * aO)) * ds
            }
            if (hitsGround) {
                val px = d[0] * len; val py = d[1] * len; val pz = r + d[2] * len
                val rg = sqrt(px * px + py * py + pz * pz)
                ground[di] = true; gx[di] = px / rg; gz[di] = pz / rg
                for (l in 0 until NL) tg[di * NL + l] = exp(-(betaR[l] * vR + betaMe[l] * vM + betaO[l] * vO))
            }
        }
        return Around(cx, cz, hs, sc, ground, gx, gz, tg)
    }

    /**
     * One order of scattering into out (by cell and wavelength: the mean light reaching that air): from sunlight scattered
     * once (src null) or from the previous order's light src, scattered evenly, plus the ground's reflection of either.
     * The cells are shared out among the device's cores.
     */
    private fun gather(src: DoubleArray?, out: DoubleArray, arounds: Array<Around>) {
        IntStream.range(0, NHM * NMM).parallel().forEach { cell ->
            val a = arounds[cell / NMM]
            val mu = -1 + 2.0 * (cell % NMM) / (NMM - 1)
            val sx = sqrt(max(0.0, 1 - mu * mu)); val sz = mu
            val acc = DoubleArray(NL)
            val sp = DoubleArray(3)
            val w = DoubleArray(4)
            for (k in 0 until SPHERE_N * NS) {
                val muP = a.cx[k] * sx + a.cz[k] * sz
                val h = a.h[k]
                val o = k * NL
                if (src == null) {
                    val lit = sunPath(h, muP, sp)
                    if (lit <= 0) continue
                    for (l in 0 until NL)
                        acc[l] += a.sc[o + l] * lit * exp(-(betaR[l] * sp[0] + betaMe[l] * sp[1] + betaO[l] * sp[2])) * SOLAR[l] * PU
                } else {
                    val c = msCorners(h, muP, w)
                    for (l in 0 until NL)
                        acc[l] += a.sc[o + l] * (w[0] * src[c + l] + w[1] * src[c + NL + l] + w[2] * src[c + NMM * NL + l] + w[3] * src[c + NMM * NL + NL + l])
                }
            }
            // the ground where a direction meets it, reflecting evenly what reaches it: the Sun's light, or the sky's of the
            // order before (an even sky of mean radiance J lights it with pi J)
            for (di in 0 until SPHERE_N) {
                if (!a.ground[di]) continue
                val muG = a.gx[di] * sx + a.gz[di] * sz
                val o = di * NL
                if (src == null) {
                    val lit = if (muG > 0) sunPath(0.0, muG, sp) else 0.0
                    if (lit > 0) for (l in 0 until NL)
                        acc[l] += a.tg[o + l] * lit * exp(-(betaR[l] * sp[0] + betaMe[l] * sp[1] + betaO[l] * sp[2])) * SOLAR[l] * muG * GROUND_ALBEDO / PI
                } else {
                    val c = msCorners(0.0, muG, w)
                    for (l in 0 until NL)
                        acc[l] += a.tg[o + l] * GROUND_ALBEDO * (w[0] * src[c + l] + w[1] * src[c + NL + l] + w[2] * src[c + NMM * NL + l] + w[3] * src[c + NMM * NL + NL + l])
                }
            }
            val k = cell * NL
            for (l in 0 until NL) out[k + l] = acc[l] / SPHERE_N
        }
    }

    /**
     * The light from direction d (unit, east-north-up; below the horizon: as far above it) with the Sun toward sun, as CIE
     * XYZ, Y in cd/m^2 (this model's scale).
     */
    fun xyz(d: DoubleArray, sun: DoubleArray): DoubleArray = toXyz(spectrum(d, sun))

    /**
     * The same for moonlight: the Moon toward moon, its light share of the Sun's (V band); the Moon reflects red light a
     * little better than blue (its reflectance rises about in proportion to the wavelength).
     */
    fun xyz(d: DoubleArray, moon: DoubleArray, share: Double): DoubleArray {
        val s = spectrum(d, moon)
        for (l in 0 until NL) s[l] *= share * MOON_TINT[l]
        return toXyz(s)
    }

    private fun spectrum(d0: DoubleArray, sun: DoubleArray): DoubleArray {
        val out = DoubleArray(NL)
        val d = doubleArrayOf(d0[0], d0[1], abs(d0[2]))
        val b = r0 * d[2]
        val len = -b + sqrt(b * b - (r0 * r0 - TOP * TOP))
        val cosT = d[0] * sun[0] + d[1] * sun[1] + d[2] * sun[2]
        val pR = 3 / (16 * PI) * (1 + cosT * cosT)
        val pM = (1 - g * g) / (4 * PI * (1 + g * g - 2 * g * cosT).pow(1.5))
        val sp = DoubleArray(3)
        val w = DoubleArray(4)
        var vR = 0.0; var vM = 0.0; var vO = 0.0
        var prev = 0.0
        for (s in 1..NV) {
            // samples closer together near the eye, where the air is dense
            val u = s.toDouble() / NV
            val t1 = len * u * u
            val ds = t1 - prev
            val t = prev + ds / 2
            prev = t1
            val px = d[0] * t; val py = d[1] * t; val pz = r0 + d[2] * t
            val r = sqrt(px * px + py * py + pz * pz)
            val h = r - R
            val rhoR = rhoR(h); val rhoM = rhoM(h); val rhoO = ozone(h)
            // the view's path to the midpoint
            val aR = vR + rhoR * ds / 2; val aM = vM + rhoM * ds / 2; val aO = vO + rhoO * ds / 2
            vR += rhoR * ds; vM += rhoM * ds; vO += rhoO * ds
            val mu = (px * sun[0] + py * sun[1] + pz * sun[2]) / r
            val lit = sunPath(h, mu, sp)
            val k = msCorners(h, mu, w)
            for (l in 0 until NL) {
                val tv = betaR[l] * aR + betaMe[l] * aM + betaO[l] * aO
                if (tv > 50) continue
                val e = exp(-tv) * ds
                val msL = exp(w[0] * ms[k + l] + w[1] * ms[k + NL + l] + w[2] * ms[k + NMM * NL + l] + w[3] * ms[k + NMM * NL + NL + l])
                var add = (betaR[l] * rhoR + betaMs[l] * rhoM) * msL
                if (lit > 0) {
                    val ts = betaR[l] * sp[0] + betaMe[l] * sp[1] + betaO[l] * sp[2]
                    if (ts < 50) add += lit * SOLAR[l] * (betaR[l] * rhoR * pR + betaMs[l] * rhoM * pM) * exp(-ts)
                }
                out[l] += add * e
            }
        }
        return out
    }

    /** The multiple-scattering table's corner (index of its first wavelength) for h, mu, with the bilinear weights into w. */
    private fun msCorners(h: Double, mu: Double, w: DoubleArray): Int {
        val fi = sqrt(min(max(h, 0.0), TOP - R) / (TOP - R)) * (NHM - 1)
        val fj = (mu.coerceIn(-1.0, 1.0) + 1) / 2 * (NMM - 1)
        val i = min(fi.toInt(), NHM - 2); val j = min(fj.toInt(), NMM - 2)
        val a = fi - i; val c = fj - j
        w[0] = (1 - a) * (1 - c); w[1] = (1 - a) * c; w[2] = a * (1 - c); w[3] = a * c
        return (i * NMM + j) * NL
    }

    /**
     * The path to the Sun from height h with the Sun at cos mu from the zenith, bilinear in the table, into out; returns how
     * much of the point is lit (the lit corners' share: the shadow's edge fades rather than stepping), 0 in the shadow.
     */
    private fun sunPath(h: Double, mu: Double, out: DoubleArray): Double {
        val fi = hIndex(min(max(h, 0.0), TOP - R))
        val fj = (mu - MU_MIN) / (1 - MU_MIN) * (NM - 1)
        if (fj < 0) return 0.0
        val i = min(fi.toInt(), NH - 2); val j = min(fj.toInt(), NM - 2)
        val a = fi - i; val c = min(fj - j, 1.0)
        var wSum = 0.0
        out[0] = 0.0; out[1] = 0.0; out[2] = 0.0
        for (di in 0..1) for (dj in 0..1) {
            val k = (i + di) * NM + j + dj
            val wt = (if (di == 0) 1 - a else a) * (if (dj == 0) 1 - c else c)
            if (lutR[k].isNaN()) continue
            out[0] += wt * lutR[k]; out[1] += wt * lutM[k]; out[2] += wt * lutO[k]; wSum += wt
        }
        if (wSum <= 0) return 0.0
        out[0] /= wSum; out[1] /= wSum; out[2] /= wSum
        return wSum
    }

    companion object {
        /** A spectrum at [L] as CIE XYZ (Y in cd/m^2 for radiance in W m^-2 sr^-1 nm^-1). */
        /**
         * The colour (CIE xy) of lamplight as the sky glows with it: lamps of colour temperature lampK (as a black body),
         * scattered by the air (Rayleigh) and the haze (aod at 550 nm, Angstrom exponent) in proportion to each one's optical
         * depth: the blue is scattered more, so the glow is bluer than the lamps.
         */
        fun skyglowXy(lampK: Double, aod: Double, angstrom: Double): DoubleArray {
            val s = DoubleArray(NL) {
                val um = L[it] / 1000
                val planck = 1 / (um.pow(5) * (exp(14_388.0 / (um * lampK)) - 1))
                planck * (0.0088 * um.pow(-4.05) + max(0.0, aod) * (L[it] / 550).pow(-angstrom))
            }
            val c = toXyz(s)
            val t = c[0] + c[1] + c[2]
            return doubleArrayOf(c[0] / t, c[1] / t)
        }

        fun toXyz(s: DoubleArray): DoubleArray {
            var X = 0.0; var Y = 0.0; var Z = 0.0
            for (l in 0 until NL) { X += s[l] * CIE_X[l]; Y += s[l] * CIE_Y[l]; Z += s[l] * CIE_Z[l] }
            return doubleArrayOf(X * LUMEN, Y * LUMEN, Z * LUMEN)
        }

        /** How many airs' tables are kept: the horizon view goes between a day's sunrise and sunset air (and back). */
        private const val KEPT = 4
        private val kept = object : LinkedHashMap<Optics, SkySpectrum>(KEPT + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Optics, SkySpectrum>?) = size > KEPT
        }

        /** The tables for an air (the last few are kept: the air changes far less often than the Sun moves). */
        @JvmStatic
        fun of(optics: Optics): SkySpectrum = synchronized(this) {
            kept.getOrPut(optics) { SkySpectrum(optics) }
        }

        private const val RHO_STEP_M = 100.0

        /**
         * The air's density with height, as the U.S. Standard Atmosphere (1976) has its temperature (falling 6.5 K / km from the
         * day's, at the observer, to the tropopause at -56.5 C, then the stratosphere's and mesosphere's layers) and the
         * barometric law; scaled so that its column is the standard one (8 km of sea-level air, the Rayleigh optical depth's).
         * The cold stratosphere's air is half as dense at 30 km as an even temperature would make it: what the twilight sky,
         * lit only from above ~15 km, and the Sun's grazing rays cross.
         */
        private fun densityProfile(temperatureC: Double, elevationM: Double): DoubleArray {
            val n = ((TOP - R) / RHO_STEP_M).toInt() + 1
            val t0 = temperatureC + 273.15 + 0.0065 * max(0.0, elevationM)// at sea level
            fun temperature(hKm: Double): Double {
                val trop = max(1.0, (t0 - 216.65) / 6.5)
                return when {
                    hKm < trop -> t0 - 6.5 * hKm
                    hKm < 20 -> 216.65
                    hKm < 32 -> 216.65 + (hKm - 20)
                    hKm < 47 -> 228.65 + 2.8 * (hKm - 32)
                    hKm < 51 -> 270.65
                    hKm < 71 -> 270.65 - 2.8 * (hKm - 51)
                    hKm < 86 -> 214.65 - 2.0 * (hKm - 71)
                    else -> 184.65
                }
            }
            val out = DoubleArray(n)
            // d ln(rho) / dh = -(g M / (R T) + d ln T / dh)
            var lnRho = 0.0
            var tPrev = temperature(0.0)
            out[0] = 1.0
            for (i in 1 until n) {
                val hKm = i * RHO_STEP_M / 1000
                val t = temperature(hKm)
                val tMid = (t + tPrev) / 2
                lnRho += -(0.0341632 / tMid) * RHO_STEP_M - kotlin.math.ln(t / tPrev)
                out[i] = exp(lnRho)
                tPrev = t
            }
            var column = 0.0
            for (i in 0 until n - 1) column += (out[i] + out[i + 1]) / 2 * RHO_STEP_M
            val k = 8000.0 / column
            for (i in 0 until n) out[i] *= k
            return out
        }

        /**
         * The haze above the troposphere (extinction at 550 nm, per km, by height in km): the stratosphere's background layer
         * (the Junge layer, when no volcano has added to it; ~0.007 in all) and the upper atmosphere's thin dust above it, as
         * the AFGL / MODTRAN standard profiles (Shettle 1989, spring-summer) have them. The same every day: the surface's haze
         * does not reach it.
         */
        private val STRATOSPHERE_KM = doubleArrayOf(10.0, 11.0, 12.0, 13.0, 14.0, 15.0, 16.0, 17.0, 18.0, 19.0, 20.0, 21.0, 22.0,
            23.0, 24.0, 25.0, 30.0, 35.0, 40.0, 45.0, 50.0, 70.0, 100.0)
        private val STRATOSPHERE_EXT = doubleArrayOf(0.0, 7.99e-4, 6.41e-4, 5.17e-4, 4.42e-4, 3.95e-4, 3.82e-4, 4.25e-4, 5.20e-4,
            5.81e-4, 5.89e-4, 5.02e-4, 4.20e-4, 3.00e-4, 1.98e-4, 1.31e-4, 3.32e-5, 1.64e-5, 7.99e-6, 4.01e-6, 2.10e-6, 1.60e-7, 1e-9)
        /** the share of the rest above the boundary layer (the free troposphere, 2-10 km), and its scale height (m) */
        private const val FREE_TROPOSPHERE_SHARE = 0.3
        private const val FREE_TROPOSPHERE_SCALE_M = 2_700.0

        /** the stratosphere's haze (per m) at height h (m): straight between the table's heights, exponential above 25 km */
        private fun stratosphere(h: Double): Double {
            val km = h / 1000
            if (km <= STRATOSPHERE_KM[0] || km >= STRATOSPHERE_KM.last()) return 0.0
            var i = 0
            while (STRATOSPHERE_KM[i + 1] < km) i++
            val f = (km - STRATOSPHERE_KM[i]) / (STRATOSPHERE_KM[i + 1] - STRATOSPHERE_KM[i])
            val a = STRATOSPHERE_EXT[i]; val b = STRATOSPHERE_EXT[i + 1]
            val v = if (km > 25 && a > 0 && b > 0) a * (b / a).pow(f) else a + (b - a) * f
            return v / 1000
        }

        /**
         * Where the haze is, by height above sea level (per m; its column is 1), as measured climatologies have it (and
         * the AFGL / MODTRAN standard profiles, libRadtran's): most in the boundary layer, falling off from the ground on the
         * day's scale height; some in the free troposphere above (30%, on ~2.7 km); and the stratosphere's thin background
         * haze and the upper atmosphere's dust above that. Those last are little, but they are still sunlit long after the low
         * air is in the Earth's shadow, and scatter forward: much of the deep twilight's glow over where the Sun is.
         */
        private fun hazeProfile(aod: Double, scaleM: Double, elevationM: Double): DoubleArray {
            val n = ((TOP - R) / RHO_STEP_M).toInt() + 1
            val ground = max(0.0, elevationM)
            val strat = DoubleArray(n) { stratosphere(it * RHO_STEP_M) }
            var stratAod = 0.0
            for (i in 0 until n - 1) stratAod += (strat[i] + strat[i + 1]) / 2 * RHO_STEP_M
            // the stratosphere's share of the day's haze (at most half, for the very clearest air)
            val s = if (aod <= 0) 0.0 else min(0.5, stratAod / aod)
            val ft = (1 - s) * FREE_TROPOSPHERE_SHARE
            val bl = 1 - s - ft
            val out = DoubleArray(n)
            for (i in 0 until n) {
                val above = i * RHO_STEP_M - ground
                var v = if (stratAod > 0) s * strat[i] / stratAod else 0.0
                if (above >= 0) v += bl * exp(-above / scaleM) / scaleM + ft * exp(-above / FREE_TROPOSPHERE_SCALE_M) / FREE_TROPOSPHERE_SCALE_M
                out[i] = v
            }
            return out
        }

        /** 683 lm/W times the 20 nm step: the sums to cd/m^2 */
        private const val LUMEN = 683.0 * 20
        private const val R = 6_371_000.0
        /** the air's top: high enough that its thin last layers still catch the deep twilight's light */
        private const val TOP = R + 100_000.0
        /** the ground's reflectance (land on average) */
        private const val GROUND_ALBEDO = 0.15
        private const val PU = 1 / (4 * PI)
        /** a Dobson unit of ozone (molecules per cm^2); the ozone is spread over a layer peaking at 25 km between 10 and 40 km */
        private const val DOBSON_CM2 = 2.687e16
        /**
         * The ozone's density by height, relative to its peak, every 2 km from 0 to 60 km: the U.S. Standard Atmosphere's (AFGL)
         * profile, peaking at ~22 km, with a little in the troposphere and a tail to ~45 km (the deep twilight's light grazes
         * through that tail); scaled to the day's column. OZONE_THICKNESS_M: its column, in metres of peak density.
         */
        private val OZONE_PROFILE = doubleArrayOf(0.138, 0.138, 0.118, 0.115, 0.133, 0.231, 0.410, 0.487, 0.615, 0.820, 0.974,
            1.000, 0.923, 0.791, 0.638, 0.513, 0.407, 0.321, 0.248, 0.183, 0.124, 0.084, 0.056, 0.036, 0.022, 0.014, 0.010, 0.006,
            0.004, 0.003, 0.001)
        private const val OZONE_THICKNESS_M = 18_988.0
        private fun ozone(h: Double): Double {
            val f = h / 2_000
            if (f <= 0) return OZONE_PROFILE[0]
            val i = f.toInt()
            if (i >= OZONE_PROFILE.size - 1) return 0.0
            return OZONE_PROFILE[i] + (OZONE_PROFILE[i + 1] - OZONE_PROFILE[i]) * (f - i)
        }

        /** steps along a line of sight */
        private const val NV = 24
        /** the path-to-the-Sun table: heights x Sun angles */
        private const val NH = 48
        private const val NM = 160
        private const val MU_MIN = -0.5
        private fun hOf(i: Int): Double { val u = i.toDouble() / (NH - 1); return u * u * (TOP - R) }
        private fun hIndex(h: Double) = sqrt(h / (TOP - R)) * (NH - 1)
        private fun muOf(j: Int) = MU_MIN + (1 - MU_MIN) * j / (NM - 1)

        /** the multiple-scattering table: heights x Sun angles, directions around each point, steps along each */
        private const val NHM = 16
        private const val NMM = 64
        /** the least multiple-scattered light kept (W m^-2 sr^-1 nm^-1): far below a starlit sky's */
        private const val MS_FLOOR = 1e-30
        private const val NS = 16
        /** the orders of scattering gathered one by one (the rest as a series) */
        private const val MS_ORDERS = 6
        private const val SPHERE_N = 36
        private fun hOfMs(i: Int): Double { val u = i.toDouble() / (NHM - 1); return u * u * (TOP - R) }
        /** directions spread evenly over the sphere (a Fibonacci lattice) */
        private val SPHERE = Array(SPHERE_N) { i ->
            val z = 1 - 2 * (i + 0.5) / SPHERE_N
            val ph = i * PI * (3 - sqrt(5.0))
            val s = sqrt(1 - z * z)
            doubleArrayOf(s * cos(ph), s * sin(ph), z)
        }

        /** wavelengths (nm) */
        private val L = DoubleArray(16) { 400.0 + 20 * it }
        private val NL = L.size
        /** the Sun's spectrum above the air (W m^-2 nm^-1, roughly as ASTM E-490, at 20 nm steps) */
        private val SOLAR = doubleArrayOf(1.69, 1.75, 1.80, 2.05, 2.03, 1.92, 1.83, 1.86, 1.80, 1.77, 1.74, 1.67, 1.60, 1.51, 1.48, 1.42)
        /** the Moon's colour against the Sun's: reflectance ~ wavelength, scaled to keep the V band's (photopic) light */
        private val MOON_TINT: DoubleArray by lazy {
            val t = DoubleArray(NL) { L[it] / 550 }
            var a = 0.0; var b = 0.0
            for (l in 0 until NL) { a += SOLAR[l] * CIE_Y[l]; b += SOLAR[l] * t[l] * CIE_Y[l] }
            DoubleArray(NL) { t[it] * a / b }
        }
        /** ozone's absorption cross-section (cm^2): the Chappuis band, peaking at ~5e-21 near 600 nm, rounded */
        private val OZONE_XS = doubleArrayOf(0.01e-21, 0.06e-21, 0.2e-21, 0.4e-21, 0.85e-21, 1.5e-21, 2.3e-21, 3.0e-21,
            3.9e-21, 4.6e-21, 5.1e-21, 4.6e-21, 3.4e-21, 2.3e-21, 1.7e-21, 1.2e-21)
        /** CIE 1931 2-degree colour matching functions */
        private val CIE_X = doubleArrayOf(0.01431, 0.13438, 0.34828, 0.29080, 0.09564, 0.00490, 0.06327, 0.29040, 0.59450, 0.91630, 1.06220, 0.85445, 0.44790, 0.16490, 0.04677, 0.01136)
        private val CIE_Y = doubleArrayOf(0.000396, 0.004, 0.023, 0.060, 0.13902, 0.323, 0.710, 0.954, 0.995, 0.870, 0.631, 0.381, 0.175, 0.061, 0.017, 0.004102)
        private val CIE_Z = doubleArrayOf(0.06785, 0.6456, 1.74706, 1.6692, 0.81295, 0.272, 0.07825, 0.0203, 0.0039, 0.00165, 0.0008, 0.00019, 0.00002, 0.0, 0.0, 0.0)
    }
}
