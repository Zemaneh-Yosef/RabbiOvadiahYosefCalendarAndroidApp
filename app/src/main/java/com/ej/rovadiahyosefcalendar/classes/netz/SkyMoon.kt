package com.ej.rovadiahyosefcalendar.classes.netz

import io.github.cosinekitty.astronomy.Aberration
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.EquatorEpoch
import io.github.cosinekitty.astronomy.KM_PER_AU
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Refraction
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.equator
import io.github.cosinekitty.astronomy.horizon
import io.github.cosinekitty.astronomy.illumination
import kotlin.math.max

/** The Moon for the drawn sky: where it is (apparent, as seen from the place), its phase and distance (Astronomy Engine). */
object SkyMoon {
    @JvmStatic
    fun at(epochMs: Long, latDeg: Double, lonDeg: Double, heightM: Double): PhysicalSky.Moon {
        val t = Time.fromMillisecondsSince1970(epochMs)
        val observer = Observer(latDeg, lonDeg, max(0.0, heightM))
        val eq = equator(Body.Moon, t, observer, EquatorEpoch.OfDate, Aberration.Corrected)
        val hor = horizon(t, observer, eq.ra, eq.dec, Refraction.Normal)
        return PhysicalSky.Moon(hor.altitude, hor.azimuth, illumination(Body.Moon, t).phaseAngle, eq.dist * KM_PER_AU)
    }
}
