package com.ej.rovadiahyosefcalendar.classes;

import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereSpec;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.Limb;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.ROYSPACalculator;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionStatus;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionSupport;

import com.ej.rovadiahyosefcalendar.classes.royzmanim.StarNightfall;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.VisibleOptions;
import com.kosherjava.zmanim.AstronomicalCalendar;
import com.kosherjava.zmanim.ZmanimCalendar;
import com.kosherjava.zmanim.util.GeoLocation;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * This class extends the ZmanimCalendar class to add a few methods that are specific to the opinion of the Rabbi Ovadiah Yosef ZT"L.
 * The zmanim that are added are based on the zmanim published in the calendar "Luach Hamaor, Ohr HaChaim" which was created under the guidance of
 * Rabbi Ovadiah Yosef ZT"L, Rabbi Shlomo Benizri Shlita, and Rabbi Asher Darshan Shlita.
 * <br><br>
 * It is important to note that Rabbi Ovadiah Yosef ZT"L used the Ohr HaChaim calendar himself, and it is the only calendar that he
 * used. Therefore, it is a strong base of knowledge for what Rabbi Ovadiah Yosef ZT"L held to use for zmanim.
 * <br><br>
 * Thankfully, KosherJava's ZmanimCalendar class has all the zmanim and tools that are needed to calculate the zmanim in the
 * "Luach Hamaor, Ohr HaChaim" except for the zmanim that are based on visible sunrise. Visible sunrise is the exact time that the sun is visible
 * above the horizon. This time needs to take into account the horizon around the city. The {@link #getHaNetz()} method computes the
 * visible sunrise over the terrain horizon of the place from the ROYZmanim refraction server.
 * <br><br>
 * All the other zmanim that were not included in KosherJava's zmanim calculator are calculated in this class.
 * <br><br>
 * For zmanim outside of Israel, Rabbi Ovadiah Yosef ZT"L never gave a definite psak on how to calculate zmanim outside of Israel, and
 * it is not so simple to say that the same way the Ohr HaChaim calendar calculates the zmanim should be used also outside of Israel. The Ohr HaChaim
 * calendar calculates the zmanim based on the Minchat Cohen that used Shaot Zmaniyot. This works well in Israel, however, even the Minchat Cohen
 * agrees that outside of Israel there should be a slight adjustment to the times for alot and tzait because of the curvature of the earth.
 * <br><br>
 * Therefore, Rabbi Leeor Dahan Shlita, who authored the Amudei Horaah calendar (and the sefarim under the same name on the Mishna Berurah) uses
 * degrees to adjust the times for the zmanim reliant on alot and tzait. I have sat
 * down with him, and he explained to me exactly how he calculated his zmanim, and I have implemented his calculations in this class as well.
 * <br><br>
 * I have also spoken with Rabbi Asher Darshan Shlita (programmer of the Ohr HaChaim Calendar) about this subject, and he said to ask Rabbi Shlomo
 * Benizri Shlita's opinion as he was the decision maker on the Ohr HaChaim calendar based on his talks with Rabbi Ovadiah Yosef ZT"L.
 * <br><br>
 * I then talked with Rabbi Shlomo Benizri Shlita about this subject, and he is of the firm opinion that the same way the Ohr HaChaim calendar
 * calculates the zmanim in Israel, that same way can be used anywhere in the world. He also said that he heard about Rabbi Leeor Dahan Shlita's
 * calculations for alot and tzait, and he disagrees because Rabbi Ovadiah Yosef ZT"L never liked to used degrees since it is not our minhag.
 * Rabbi Shlomo Benizri Shlita also said that he has spoken with Rabbi Ovadiah Yosef ZT"L several times, while creating the calendar, about whether
 * or not to use degrees for zmanim, and Rabbi Ovadiah Yosef ZT"L always told him not to use degrees. He firmly told me that he believes that the Ohr
 * HaChaim calendars calculation should be used anywhere in the world.
 * <br><br>
 * Of course, when I asked Rabbi Dahan about this, he said that he disagrees with Rabbi Shlomo Benizri Shlita's opinion, since the Minchat Cohen which
 * Rabbi Ovadiah Yosef ZT"L bases his zmanim on says to apply a deviation using degrees in Northern/Southern areas of the world. The Halacha Berurah
 * writes this clearly in Chelek 14, Siman 261, halacha 13. However, the Yalkut Yosef (Siman 293:1) seems to say like Rabbi Benizri.
 * <br><br>
 * UPDATE: We have since confirmed with Rabbi Yitchak Yosef (through Rabbi Meir Gavriel Elbaz) that the zmanim do need to be adjusted as
 * Rabbi Dahan has done in his calendar. There does not seem to be a machloket anymore.
 * <br><br>
 * Note: Rabbi Dahan used an Excel spreadsheet to calculate the zmanim for the Amudei Horaah calendar. I could not just copy the calculations from
 * the spreadsheet, because the spreadsheet uses different methods to calculate the zmanim than those found in KosherJava. However, I have talked
 * with Rabbi Dahan about his methodology and once I understood it, I was able to implement it in this class. I have also tested the zmanim based
 * on his calendars (with the seconds of the zmanim added) that he publishes, and I have gone over the zmanim with him personally to make sure that
 * they are correct.
 * <br><br>
 * Methods used to replicate the Ohr Hachaim calendar's zmanim:
 * {@link #getAlotHashachar()}
 * <br>
 * {@link #getMisheyakir66ZmaniyotMinutes()} not in KosherJava, but implemented by this class.
 * <br>
 * {@link #getHaNetz()} is the visible sunrise over the terrain horizon, otherwise we should default to {@link #getSeaLevelSunrise()} since it is similar to visible sunrise.
 * <br>
 * {@link #getSofZmanShmaMGA72MinutesZmanis()}
 * <br>
 * {@link #getSofZmanShmaGRA()}
 * <br>
 * {@link #getSofZmanTfilaMGA72MinutesZmanis()} for sof zman achilat chametz.
 * <br>
 * {@link #getSofZmanTfilaGRA()}
 * <br>
 * {@link #getSofZmanBiurChametzMGA()} for sof zman biur chametz, not in kosherjava.
 * <br>
 * {@link #getChatzot()} is when the Sun is highest ({@link #getSunTransit()}), not halfway between sunrise and sunset, so it doesn't depend on
 * the weather or the elevation. (The Ohr Hachaim calendar takes the halfway point, up to half a minute away at most latitudes.)
 * <br>
 * {@link #getMinchaGedolaGreaterThan30()}
 * <br>
 * {@link #getMinchaKetanaGRA()}
 * <br>
 * {@link #getPlagHaminchaYalkutYosef()} not in kosherjava.
 * <br>
 * {@link #getCandleLighting()} reimplemented to use elevation.
 * Remember to change {@link #setCandleLightingOffset(double)} to 20 if you want to replicate
 * the exact times of the Ohr Hachaim calendar. Note that the calendar also shows 40 minutes before sunset.
 * <br>
 * {@link #getSunset()}
 * <br>
 * {@link #getTzeit()} Not in KosherJava as of now since it is a very early zman for Tzeit and
 * Eliyahu Hershfeld is concerned about how people will use the method.
 * <br>
 * {@link #getTzaisAteretTorah()} is used for the end time for Shabbat/Yom Tov. The method
 * {@link #setAteretTorahSunsetOffset(double)} is used to set the time to 30 minutes after sunset in
 * Israel and outside of Israel (as instructed by Rabbi Meir Gavriel Elbaz) the time is set to
 * 40 minutes (which it is set to by default)
 * <br>
 * {@link #getTzais72Zmanis()} is used for the zman of Rabbeinu Tam
 * <br>
 * {@link #getSolarMidnight()} is used for the zman of Chatzot Layla
 * <br><br>
 * The Amudei Horaah calendar uses all the methods above, however, the Alot Hashachar and
 * Tzeit Hacochavim methods are changed to include a slight adjustment based on degrees and the distance from the equator, and two
 * additional zmanim are added in that calendar. The two additional zmanim are for Plag HaMincha
 * according to the Halacha Berurah (also known as the GRA's Plag HaMincha) and Tzeit HaCochavim
 * L'Chumra which is a zman that is only used for ending fasts and determining which day a baby is
 * born on for a brit milah.
 * <br><br>
 * See these methods for more information on the Amudei Horaah's zmanim:
 * <br>
 * {@link #getTzeitLChumra()},
 * {@link #getTzeitShabbatAmudeiHoraah()},
 * {@link #getTzais72ZmanisAmudeiHoraahLkulah()}
 * <br><br>
 * The base level (website ROYZmanim.js baseLevelDay): where the refraction server's terrain horizon carries base candidates, the
 * elevated sunrise and sunset are measured from the land the horizon lies on, not from the sea
 * ({@link ROYSPACalculator#getBaseLevelFromSet}). Two pairs come from it:
 * <ul>
 * <li>The listed pair ({@link #getSunrise()} / {@link #getSunset()}, {@link #getListedSunrise()} / {@link #getListedSunset()}): each
 * over its own base. Sunset, candle lighting and the fixed-minute times after sunset count from the listed sunset.</li>
 * <li>The hours' pair ({@link #getSunriseBasedOnElevationSetting()} / {@link #getSunsetBasedOnElevationSetting()}): one base at
 * both ends, the one giving the longer day, so the seasonal hours are equal and the day is centred on chatzot. Every seasonal
 * zman counts from it.</li>
 * </ul>
 * Without base candidates (or without a terrain horizon: elevation off) both pairs are KosherJava's.
 * <br><br>
 * Backported from the ROYZmanim website (ROYZmanim.js and its KosherJava 3.0 libraries):
 * <ul>
 * <li>The astronomical calculator is {@link ROYSPACalculator}: KosherJava's SPA with the website's corrections (34.48'
 * refraction, Sweer's dip for the elevation, the WGS84 radius of curvature, VSOP87 / IAU 2000B / IAU 2006 / IERS Delta-T for
 * the Sun's place) and, where data for the place are stored, sunrise and sunset ray traced through the day's actual air
 * (Open-Meteo path profiles, the refraction server's profiles, monthly normals: {@link RefractionRepository}).</li>
 * <li>{@link #getHaNetz()} is the visible sunrise over the refraction server's terrain horizon.</li>
 * <li>With degrees ({@link #isUseAmudehHoraah()}), Alot Hashachar is never later than the Sun 8.5 degrees down (previous
 * solar midnight where it never gets that low), and Misheyakir is its fraction of the time from dawn to sunrise.</li>
 * <li>Tzet Shabbat by degrees falls back to 5.2 degrees (then solar midnight) where the Sun doesn't reach 7.165 degrees before
 * solar midnight, and moves by the haze delay (nightfall by the stars at the evening's haze against the place's average:
 * {@link StarNightfall}).</li>
 * </ul>
 * Created by EJ on 9/13/2021.
 */
public class ROZmanimCalendar extends ZmanimCalendar {

    private static final long MINUTES_PER_HOUR = 60L;

    /**
     * Enable the calculations of the Amudeh Horaah calendar where applicable.
     */
    private boolean amudehHoraah = false;

    /**
     * The offset in minutes (defaults to 40) after sunset used for <em>tzeit</em> based on calculations of
     * <em>Chacham</em> Yosef Harari-Raful of Yeshivat Ateret Torah.
     * @see #getTzaisAteretTorah()
     * @see #getAteretTorahSunsetOffset()
     * @see #setAteretTorahSunsetOffset(double)
     */
    private double ateretTorahSunsetOffset = 40;

    /**
     * The weather, terrain and haze data this calendar computes with (null = none: the calculator's default model), as stored
     * by {@link RefractionRepository} for the place.
     */
    private RefractionRepository.RefractionData refractionData;

    /** Set once the constructor has run (the superclass constructor calls setGeoLocation before the fields exist). */
    private boolean constructed = false;

    /** A calendar with the refraction data stored for the place (none until they have been loaded once). */
    public ROZmanimCalendar(GeoLocation location) {
        this(location, RefractionSupport.dataFor(location));
    }

    /** A calendar with the given refraction data (null = the calculator's default model). */
    public ROZmanimCalendar(GeoLocation location, RefractionRepository.RefractionData refractionData) {
        super(location);
        setUseElevation(true);
        constructed = true;
        setRefractionData(refractionData);
    }

    /** When set, builds the calendar {@link #getCopy()} returns, in place of {@link #newInstance}. */
    public static volatile java.util.function.BiFunction<GeoLocation, RefractionRepository.RefractionData, ROZmanimCalendar> sCopyFactory;

    /**
     * A new calendar of this class for a place, with the given data. Subclasses override it so that {@link #getCopy()} (and so
     * every calculation done on another date) stays in the subclass.
     */
    protected ROZmanimCalendar newInstance(GeoLocation location, RefractionRepository.RefractionData refractionData) {
        return new ROZmanimCalendar(location, refractionData);
    }

    public RefractionRepository.RefractionData getRefractionData() {
        return refractionData;
    }

    /** Use these refraction data (e.g. after a new download); the calculator is the one shared for the data and place. */
    public void setRefractionData(RefractionRepository.RefractionData refractionData) {
        this.refractionData = refractionData;
        setAstronomicalCalculator(RefractionSupport.calculatorFor(refractionData, getGeoLocation()));
    }

    @Override
    public void setGeoLocation(GeoLocation geoLocation) {
        super.setGeoLocation(geoLocation);
        // the shared calculators are per latitude: swap rather than reconfigure one other calendars use
        if (constructed) {
            setAstronomicalCalculator(RefractionSupport.calculatorFor(refractionData, geoLocation));
        }
    }

    /** The calculator, when it is the corrected one (it always is unless a caller set another). */
    public ROYSPACalculator getROYCalculator() {
        return getAstronomicalCalculator() instanceof ROYSPACalculator c ? c : null;
    }

    /**
     * The air the current date's sunrise / sunset is traced through; null = none (the default 34.48' refraction).
     */
    public AtmosphereSpec getAtmosphereSpec(com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent event) {
        if (refractionData == null || refractionData.getProvider() == null) {
            return null;
        }
        try {
            return refractionData.getProvider().airFor(getLocalDate(), event, getGeoLocation());
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isUseAmudehHoraah() {
        return amudehHoraah;
    }

    public void setAmudehHoraah(boolean amudehHoraah) {
        this.amudehHoraah = amudehHoraah;
    }

    /**
     * Method to return <em>alos</em> (dawn) calculated using 72 minutes <em>zmaniyos</em> or 1/10th of the day before
     * sunrise. This is based on an 18-minute <em>Mil</em> so the time for 4 <em>Mil</em> is 72 minutes which is 1/10th
     * of a day (12 * 60 = 720) based on the day being from {@link #getSeaLevelSunrise() sea level sunrise} to
     * {@link #getSeaLevelSunrise sea level sunset} or {@link #getSunrise() sunrise} to {@link #getSunset() sunset}
     * (depending on the {@link #isUseElevation()} setting).
     * The actual calculation is {@link #getSeaLevelSunrise()} - ({@link #getShaahZmanisGRA()} * 1.2). This calculation
     * is used in the calendars published by the <a href=
     * "https://en.wikipedia.org/wiki/Central_Rabbinical_Congress">Hisachdus Harabanim D'Artzos Habris Ve'Canada</a>.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunrise and when the sun is 16.04° below the horizon on the equinox.
     *
     * @return the <code>Instant</code> representing the time. If the calculation can't be computed such as in the Arctic
     *         Circle where there is at least one day a year where the sun does not rise, and one where it does not set,
     *         a null will be returned. See detailed explanation on top of the {@link AstronomicalCalendar}
     *         documentation.
     * @see #getShaahZmanisGRA()
     */
    public Instant getAlotHashachar() {
        if (!amudehHoraah) {
            return getZmanisBasedOffset(-1.2);
        }
        // the equinox offset in seasonal time before sunrise, never later than the Sun at 8.5 degrees below the horizon (the
        // longer of the two offsets); where the Sun never gets that low, the previous solar midnight
        Instant floor = getSunriseOffsetByDegrees(GEOMETRIC_ZENITH + 8.5);
        if (floor == null) {
            return getPreviousSolarMidnight();
        }
        Instant seasonal = getAmudeiHoraahBeforeSunrise(1);
        if (seasonal == null) {
            return floor;
        }
        return seasonal.isAfter(floor) ? floor : seasonal;
    }

    /** Solar midnight of the night before this date's morning. */
    public Instant getPreviousSolarMidnight() {
        ROZmanimCalendar yesterday = getCopy();
        yesterday.setLocalDate(getLocalDate().minusDays(1));
        return yesterday.getSolarMidnight();
    }

    /**
     * Misheyakir as a fraction of the time from {@link #getAlotHashachar() dawn} to sunrise before sunrise (5/6 = 60 of 72
     * minutes). The same as the zmaniyot offsets without degrees, and with them it follows dawn's 8.5 degree limit.
     * @param fraction the part of the dawn-to-sunrise time before sunrise
     */
    public Instant getMisheyakir(double fraction) {
        Instant alot = getAlotHashachar();
        Instant sunrise = getSunriseBasedOnElevationSetting();
        if (alot == null || sunrise == null) {
            return null;
        }
        long nanos = (long) (Duration.between(alot, sunrise).toNanos() * fraction);
        return sunrise.minusNanos(nanos);
    }

    /**
     * This method returns the earliest time that you are allowed to put on your Talit and Tefilin according to the Pri Chadash,
     * otherwise known as Misheyakir. THIS TIME SHOULD ONLY BE USED FOR PEOPLE IN GREAT NEED. This is calculated by taking
     * 1.1 zmaniyot hours and subtracting it from sunrise.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunrise and when the sun is 16.04° below the horizon on the equinox.
     * @return the earliest time that you are allowed to put on your Talit and Tefilin IN GREAT NEED. 66 zmaniyot minutes before sunrise.
     */
    public Instant getMisheyakir66ZmaniyotMinutes() {
        if (!amudehHoraah) {
            return getZmanisBasedOffset(-1.1);
        }
        return getMisheyakir(11.0 / 12.0);// 11 / 12 == 66 / 72
    }

    /**
     * This method returns the earliest time that you are allowed to put on your Talit and Tefilin L'chatchila, otherwise known as Misheyakir.
     * This is calculated by taking one zmaniyot hour and subtracting it from sunrise.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunrise and when the sun is 16.04° below the horizon on the equinox.
     * @return the earliest time that you are allowed to put on your Talit and Tefilin. 60 zmaniyot minutes before sunrise.
     */
    public Instant getMisheyakir60ZmaniyotMinutes() {
        if (!amudehHoraah) {
            return getZmanisBasedOffset(-1);
        }
        return getMisheyakir(5.0 / 6.0);// 5 / 6 == 60 / 72
    }

    /**
     * Options for the first glimpse of the Sun over the terrain horizon (any part of the disk), with Keller & Hall's dawn-inversion
     * correction (on by default, as on the website's getNetz since 2 December 2026).
     */
    private static final VisibleOptions FIRST_GLIMPSE = new VisibleOptions(10.0, null, true, Limb.ANY, null);
    /** Options for the whole disk over the terrain horizon (Halacha Berura). */
    private static final VisibleOptions FULL_DISK = new VisibleOptions(10.0, null, false, Limb.FULL, null);

    /**
     * The visible sunrise: the first glimpse of the Sun over the refraction server's terrain horizon, traced through the day's air.
     * On a cache miss it is computed in the background (see {@link #getHaNetz(boolean)}).
     * @return the visible sunrise, or null without a terrain horizon for the place, while it is still being computed with no
     * neighbouring day to estimate from (a horizon that can't be the place's terrain is refused when it is loaded).
     */
    public Instant getHaNetz() {
        return getHaNetz(false);
    }

    /**
     * The visible sunrise (see {@link #getHaNetz()}).
     * @param computeNow compute it on this thread when it isn't cached yet, instead of in the background (which returns an estimate
     *                   from a neighbouring day, or null, in the meantime). Used for the times sent to the watch.
     */
    public Instant getHaNetz(boolean computeNow) {
        return getTerrainSunrise(FIRST_GLIMPSE, !computeNow);
    }

    /**
     * Whether {@link #getHaNetz()} for the current date gives the final time right away (it is in memory or stored), rather than an
     * estimate or null while it is computed in the background. Also true when there is no terrain horizon (nothing to compute).
     */
    public boolean isHaNetzKnown() {
        return RefractionSupport.isVisibleSunriseKnown(refractionData, getGeoLocation(), getLocalDate(), FIRST_GLIMPSE, "");
    }

    /**
     * Whether the times shown for a place and date are still going to change: the place's data are downloading (or the server is
     * still building its terrain horizon), or the newest data are in but the date's visible sunrise isn't computed with them yet.
     * The second part has no gap after the first: the moment a download lands, its visible sunrise is not computed yet. It ends
     * when that is done (or failed twice: that is kept until the next launch), without any timer.
     *
     * @param geo the place as the calendar shown has it (its elevation and time zone are part of what is computed)
     * @param fullDisk the full-disk visible sunrise rather than the first glimpse (the Netz countdown's "full reveal")
     */
    public static boolean isUpdating(GeoLocation geo, LocalDate date, boolean fullDisk) {
        if (!RefractionSupport.getEnabled() || geo == null || date == null) {
            return false;
        }
        if (RefractionStatus.isUpdating(geo.getLatitude(), geo.getLongitude(), date)) {
            return true;
        }
        RefractionRepository.RefractionData data = RefractionSupport.dataFor(geo);// in memory (not read from storage on the main thread)
        return data != null && !RefractionSupport.isVisibleSunriseKnown(data, geo, date, fullDisk ? FULL_DISK : FIRST_GLIMPSE, "");
    }

    /** Whether {@link #getHaNetz()} for the current date is being computed in the background right now. */
    public boolean isHaNetzPending() {
        return RefractionSupport.isVisibleSunrisePending(refractionData, getGeoLocation(), getLocalDate(), FIRST_GLIMPSE, "");
    }

    /**
     * Whether the current date's sunrise is traced through weather data (a forecast, the refraction server's profiles or the
     * monthly normals) rather than the default 34.48' refraction.
     */
    public boolean isSunriseWeatherBased() {
        return getAtmosphereSpec(com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent.SUNRISE) != null;
    }

    /**
     * Sunrise with the whole disk above the horizon (Halacha Berura): over the terrain horizon when there is one, else the
     * {@link #getHaNetz() visible} (or sea-level) sunrise moved by the solar diameter.
     */
    public Instant getSunriseFullDisk() {
        Instant full = getTerrainSunrise(FULL_DISK, true);
        if (full != null) {
            return full;
        }
        Instant netz = getHaNetz();
        if (netz == null) {
            netz = getSeaLevelSunrise();
        }
        Instant seaLevel = getSeaLevelSunrise();
        Instant diameter = getSunriseOffsetByDegrees(GEOMETRIC_ZENITH - getAstronomicalCalculator().getSolarRadius() + getAstronomicalCalculator().getRefraction());
        if (netz == null || seaLevel == null || diameter == null) {
            return null;
        }
        return netz.plus(Duration.between(seaLevel, diameter));
    }

    /** Whether {@link #getSunriseFullDisk()} is the whole disk over the terrain horizon (not moved by the solar diameter). */
    public boolean isSunriseFullDiskFromTerrain() {
        return getTerrainSunrise(FULL_DISK, true) != null;
    }

    /**
     * Sunrise over the terrain horizon for a part of the disk, or null without a terrain horizon.
     * @param defer on a cache miss, compute it in the background (returning an estimate from a neighbouring day, or null)
     */
    private Instant getTerrainSunrise(VisibleOptions options, boolean defer) {
        if (refractionData == null || refractionData.getHorizon() == null) {
            return null;
        }
        kotlin.Pair<Double, Boolean> r = RefractionSupport.visibleSunrise(refractionData, getGeoLocation(), getLocalDate(), options, defer, "");
        // checkedInstant no longer compares with the sunrise (see it), and working that out traces it through the day's air: up to
        // seconds the first time for a place and elevation, which the Netz countdown waited for before it could show anything
        return RefractionSupport.checkedInstant(r.getFirst(), null);
    }

    /**
     * This method returns the latest <em>zman krias shema</em> (time to recite <em>Shema</em> in the morning) according
     * to the opinion of the <a href="https://en.wikipedia.org/wiki/Avraham_Gombinern">Magen Avraham (MGA)</a> based
     * on <em>alos</em> being {@link #getAlotHashachar() 72} minutes <em>zmaniyos</em>, or 1/10th of the day before
     * {@link #getSunrise() sunrise}. This time is 3 shaot zemaniyot (solar hours) after {@link #getAlotHashachar() dawn}
     * based on the opinion of the MGA that the day is calculated from a {@link #getAlotHashachar() dawn} of 72 minutes
     * <em>zmaniyos</em>, or 1/10th of the day before {@link #getSeaLevelSunrise() sea level sunrise} to
     * {@link #getTzais72Zmanis() nightfall} of 72 minutes <em>zmaniyos</em> after {@link #getSeaLevelSunset() sea level
     * sunset}.
     *
     * @return the <code>Instant</code> of the latest <em>zman krias shema</em>. If the calculation can't be computed such
     *         as in the Arctic Circle where there is at least one day a year where the sun does not rise, and one where
     *         it does not set, a null will be returned. See detailed explanation on top of the
     *         {@link AstronomicalCalendar} documentation.
     * @see #getAlotHashachar()
     */
    public Instant getSofZmanShmaMGA72MinutesZmanis() {
        return getSofZmanShma(getAlotHashachar(), getTzais72Zmanis());
    }

    /**
     * This method returns the latest <em>zman tfila</em> (time to the morning prayers) according to the opinion of the
     * <a href="https://en.wikipedia.org/wiki/Avraham_Gombinern">Magen Avraham (MGA)</a> based on <em>alos</em>
     * being {@link #getAlotHashachar() 72} minutes <em>zmaniyos</em> before {@link #getSunrise() sunrise}. This time is 4
     * shaot zemaniyot (solar hours) after {@link #getAlotHashachar() dawn} based on the opinion of the MGA that the day is
     * calculated from a {@link #getAlotHashachar() dawn} of 72 minutes <em>zmaniyos</em> before sunrise to
     * {@link #getTzais72Zmanis() nightfall} of 72 minutes <em>zmaniyos</em> after sunset.
     *
     * @return the <code>Instant</code> of the latest <em>zman krias shema</em>. If the calculation can't be computed such
     *         as in the Arctic Circle where there is at least one day a year where the sun does not rise, and one where
     *         it does not set, a null will be returned. See detailed explanation on top of the
     *         {@link AstronomicalCalendar} documentation.
     * @see #getAlotHashachar()
     */
    public Instant getSofZmanTfilaMGA72MinutesZmanis() {
        return getSofZmanTfila(getAlotHashachar(), getTzais72Zmanis());
    }

    /**
     * This method returns the time for the latest time to do Biur Chametz (Burning Chametz). The calculation is based on the Ohr HaChaim calendar
     * which uses 5 zmaniyot hours into the day based on the MG"A.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunrise and when the sun is 16.04° below (and above) the horizon on the equinox.
     * @return the time for the latest time to do Biur Chametz (Burning Chametz).
     */
    public Instant getSofZmanBiurChametzMGA() {
        Instant alos = getAlotHashachar();
        Duration shaahZmanit = getTemporalHour(alos, getTzais72Zmanis());
        return shaahZmanit == null ? null : getTimeOffset(alos, shaahZmanit.multipliedBy(5));
    }

    /**
     * Midday: when the Sun is highest. It needs no sunrise or sunset, so it is known without the weather and never moves when that loads.
     * Halachic midnight ({@link #getSolarMidnight()}) is likewise when the Sun is lowest, the night after this date's day.
     */
    public Instant getChatzot() {
        return getSunTransit();
    }

    public Instant getMinchaGedolaGreaterThan30() {
        Instant minchaGedola30 = getTimeOffset(getChatzot(), Duration.of(30, ChronoUnit.MINUTES));
        Instant minchaGedola = getMinchaGedolaGRA();

        if (minchaGedola != null && minchaGedola30 != null) {
            return minchaGedola30.compareTo(minchaGedola) > 0 ? minchaGedola30 : minchaGedola;
        } else {
            return minchaGedola30;// should never be null, but even if it is, return it.
        }
    }

    /**
     * The Yalkut Yosef holds that the time for Plag Hamincha is calculated by taking 1.25 seasonal hours (based on sunrise to sunset) from tzait hacochavim.
     * This is how the Ohr HaChaim calendar calculates Plag HaMincha as well.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunset and when the sun is 3.7° below the horizon on the equinox.
     * @return the time for Plag HaMincha as calculated by the Yalkut Yosef.
     */
    public Instant getPlagHaminchaYalkutYosef() {
        Duration shaahZmanit = getTemporalHour(getSunriseBasedOnElevationSetting(), getSunsetBasedOnElevationSetting());
        if (shaahZmanit == null) {
            return null;
        }
        Duration dakahZmanit = shaahZmanit.dividedBy(MINUTES_PER_HOUR);
        return getTimeOffset(getTzeit(), dakahZmanit.multipliedBy(15).plus(shaahZmanit).negated());
    }

    // ---------------------------------------------------------------------------------------- base level

    /** The current date's base level: the listed and the hours' pairs, and the bases. Null = none (KosherJava's times). */
    private BaseLevelDay baseLevelDay;
    /** What {@link #baseLevelDay} was computed for (the date, the place and the data). */
    private String baseLevelDayKey;
    /** The marker for "computed: no base level". */
    private static final BaseLevelDay NO_BASE_LEVEL = new BaseLevelDay(null, null, null, null, Double.NaN, Double.NaN, false);

    /**
     * A day's sunrise and sunset over its base levels (heights in metres above sea level).
     * @param hoursFromSunset whether the seasonal hours use the sunset's base (the longer day) rather than the sunrise's
     */
    public record BaseLevelDay(Instant listedSunrise, Instant listedSunset, Instant hoursSunrise, Instant hoursSunset,
                               double sunriseBaseM, double sunsetBaseM, boolean hoursFromSunset) {}

    /** The current date's base level, or null when there is none (no terrain horizon, or no candidates that day). */
    public BaseLevelDay getBaseLevelDay() {
        String key = getLocalDate() + "|" + getGeoLocation().getLatitude() + "|" + getGeoLocation().getLongitude() + "|"
                + getGeoLocation().getElevation() + "|" + getGeoLocation().getZoneId() + "|" + isUseElevation() + "|"
                + RefractionSupport.getElevation() + "|" + com.ej.rovadiahyosefcalendar.classes.royzmanim.OwnBases.getVersion() + "|"
                + System.identityHashCode(refractionData);
        if (!key.equals(baseLevelDayKey)) {
            BaseLevelDay day = computeBaseLevelDay();
            baseLevelDay = day == null ? NO_BASE_LEVEL : day;
            baseLevelDayKey = key;
        }
        return baseLevelDay == NO_BASE_LEVEL ? null : baseLevelDay;
    }

    /** Whether the place's terrain horizon carries base candidates (the base level may still be missing on a given day). */
    public boolean isBaseLevelAvailable() {
        return refractionData != null && refractionData.getHorizon() != null && hasBaseCandidates(refractionData.getHorizon());
    }

    private static boolean hasBaseCandidates(com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet set) {
        for (com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSetPoint p : set.getPoints()) {
            for (com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonProfile profile : new com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonProfile[]{p.getSunrise(), p.getSunset()}) {
                if (profile == null) continue;
                for (com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonPoint q : profile.getPoints()) {
                    if (q instanceof com.ej.rovadiahyosefcalendar.classes.royzmanim.DemHorizonPoint d && d.getBaseCandidates() != null) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The listed pair over each event's own base, and the hours' pair with one base at both ends (the longer day). Null without
     * a base level: elevation off, no terrain horizon, a calculator other than ROYSPACalculator, or no candidates in the
     * directions of the day's sunrise or sunset.
     */
    private BaseLevelDay computeBaseLevelDay() {
        ROYSPACalculator calc = getROYCalculator();
        if (!isUseElevation() || !RefractionSupport.getElevation() || calc == null || refractionData == null || refractionData.getHorizon() == null) {
            return null;
        }
        com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet set = refractionData.getHorizon();
        GeoLocation geo = getGeoLocation();
        LocalDate date = getLocalDate();
        // the candidates for this very place and elevation; while they aren't here (they are asked for), the nearest vantage point's
        com.ej.rovadiahyosefcalendar.classes.royzmanim.OwnBase own = hasBaseCandidates(set) ? com.ej.rovadiahyosefcalendar.classes.royzmanim.OwnBases.forCalendar(geo, set) : null;
        ROYSPACalculator.SetBaseLevel rise = calc.baseLevel(date, geo, set, com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent.SUNRISE, getSeaLevelSunrise(), own);
        ROYSPACalculator.SetBaseLevel set_ = calc.baseLevel(date, geo, set, com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent.SUNSET, getSeaLevelSunset(), own);
        if (rise == null || set_ == null) {
            return null;
        }
        Instant listedSunrise = elevatedAt(true, rise.getEyeM(), rise.getBaseM());
        Instant listedSunset = elevatedAt(false, set_.getEyeM(), set_.getBaseM());
        if (listedSunrise == null || listedSunset == null) {
            return null;
        }
        Instant riseBaseSunset = elevatedAt(false, rise.getEyeM(), rise.getBaseM());
        Instant setBaseSunrise = elevatedAt(true, set_.getEyeM(), set_.getBaseM());
        boolean fromSunset = dayLength(setBaseSunrise, listedSunset) > dayLength(listedSunrise, riseBaseSunset);
        return new BaseLevelDay(listedSunrise, listedSunset,
                fromSunset ? setBaseSunrise : listedSunrise, fromSunset ? listedSunset : riseBaseSunset,
                rise.getBaseM(), set_.getBaseM(), fromSunset);
    }

    /**
     * The elevated sunrise or sunset for an eye at eyeM over a base at baseM (metres above sea level). KosherJava takes no
     * negative heights but uses only their difference, so an eye or base below sea level raises both by the same amount.
     */
    private Instant elevatedAt(boolean sunrise, double eyeM, double baseM) {
        GeoLocation g = getGeoLocation();
        double lift = Math.max(0, -Math.min(eyeM, baseM));
        GeoLocation raised = new GeoLocation(g.getLocationName(), g.getLatitude(), g.getLongitude(), eyeM + lift, g.getZoneId());
        raised.setHorizonElevationAtSunrise(Math.min(baseM, eyeM) + lift);
        raised.setHorizonElevationAtSunset(Math.min(baseM, eyeM) + lift);
        ZmanimCalendar zc = new ZmanimCalendar(raised);
        zc.setAstronomicalCalculator(getAstronomicalCalculator());
        zc.setUseElevation(true);
        zc.setLocalDate(getLocalDate());
        return sunrise ? zc.getSunrise() : zc.getSunset();
    }

    private static long dayLength(Instant from, Instant to) {
        return from == null || to == null ? Long.MIN_VALUE : to.toEpochMilli() - from.toEpochMilli();
    }

    /** The elevated sunrise: over its own base level when the day has one, else KosherJava's. */
    @Override
    public Instant getSunrise() {
        BaseLevelDay day = getBaseLevelDay();
        return day != null ? day.listedSunrise() : super.getSunrise();
    }

    /** The elevated sunset: over its own base level when the day has one, else KosherJava's. */
    @Override
    public Instant getSunset() {
        BaseLevelDay day = getBaseLevelDay();
        return day != null ? day.listedSunset() : super.getSunset();
    }

    /** The sunrise the seasonal hours start from: the base level's hours pair, else by the elevation setting. */
    @Override
    public Instant getSunriseBasedOnElevationSetting() {
        BaseLevelDay day = getBaseLevelDay();
        return day != null ? day.hoursSunrise() : super.getSunriseBasedOnElevationSetting();
    }

    /** The sunset the seasonal hours end at: the base level's hours pair, else by the elevation setting. */
    @Override
    public Instant getSunsetBasedOnElevationSetting() {
        BaseLevelDay day = getBaseLevelDay();
        return day != null ? day.hoursSunset() : super.getSunsetBasedOnElevationSetting();
    }

    /** The sunrise to show: over its base level when the day has one, else by the elevation setting. */
    public Instant getListedSunrise() {
        BaseLevelDay day = getBaseLevelDay();
        return day != null ? day.listedSunrise() : super.getSunriseBasedOnElevationSetting();
    }

    /**
     * The sunset to show, and the one candle lighting and the fixed-minute times after sunset count from: over its base level
     * when the day has one, else by the elevation setting.
     */
    public Instant getListedSunset() {
        BaseLevelDay day = getBaseLevelDay();
        return day != null ? day.listedSunset() : super.getSunsetBasedOnElevationSetting();
    }

    /** The sunrise shown when there is no visible sunrise: the later of the sea-level and the listed sunrise. */
    public Instant getHaNetzFallback() {
        Instant seaLevel = getSeaLevelSunrise();
        Instant listed = getListedSunrise();
        if (seaLevel == null || listed == null) {
            return seaLevel != null ? seaLevel : listed;
        }
        return listed.isAfter(seaLevel) ? listed : seaLevel;
    }

    /**
     * The Ohr Hachaim calendar uses elevation adjusted sunrise and sunset for all of its zmanim. This method reimplements the getCandleLighting method
     * to use the {@link #getListedSunset() listed sunset} instead of sea level sunset.
     * @return the time for candle lighting as calculated by the Ohr HaChaim calendar.
     */
    @Override
    public Instant getCandleLighting() {
        long totalNanos = (long) (-getCandleLightingOffset() * MINUTE_NANOS);
        return getTimeOffset(getListedSunset(), Duration.ofNanos(totalNanos));
    }

    /**
     * This method returns the time for tzeit hacochavim (nightfall) calculated by the Ohr HaChaim calendar according to the opinion of the
     * Geonim. This is calculated as 13.5 zmaniyot minutes after elevated sunset.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunset and when the sun is 3.7° below the horizon on the equinox.
     * @return the time for tzeit hacochavim (nightfall) according to the opinion of the Geonim.
     */
    public Instant getTzeit() {
        if (!amudehHoraah) {
            return getZmanisBasedOffset(0.225); // 13.5 / 60
        }
        return getAmudeiHoraahAfterSunset(3.7);
    }

    /**
     * This method returns a time for tzeit l'chumra (stringent) as shown on the Amudei Horaah Calendar. This time is calculated as 20
     * zmaniyot minutes after sunset.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunset and when the sun is 5.075° below the horizon on the equinox.
     * @return the Instant representing 20 zmaniyot minutes after sunset. Adjusted to the users location using degrees if {@link #isUseAmudehHoraah()} is true.
     */
    public Instant getTzeitLChumra() {
        if (!amudehHoraah) {
            Duration shaahZmanis = getShaahZmanisGRA();
            if (shaahZmanis == null) {
                return null;
            }
            return getTimeOffset(getSunsetBasedOnElevationSetting(), shaahZmanis.dividedBy(MINUTES_PER_HOUR).multipliedBy(20));// avoid using getZmanisOffset because of the trailing 33333
        }
        return getAmudeiHoraahAfterSunset(5.075);
    }

    /**
     * This method returns <em>tzais</em> usually calculated as 40 minutes (configurable to any offset via
     * {@link #setAteretTorahSunsetOffset(double)}) after sunset. Please note that <em>Chacham</em> Yosef Harari-Raful
     * of Yeshivat Ateret Torah who uses this time, does so only for calculating various other <em>zmanai hayom</em>
     * such as <em>Sof Zman Krias Shema</em> and <em>Plag Hamincha</em>. His calendars do not publish a <em>zman</em>
     * for <em>Tzais</em>. It should also be noted that <em>Chacham</em> Harari-Raful provided a 25 minute <em>zman</em>
     * for Israel. This API uses 40 minutes year round in any place on the globe by default. This offset can be change
     *  by calling {@link #setAteretTorahSunsetOffset(double)}. It is never later than {@link #getSolarMidnight() halachic midnight},
     *  which comes first only in the far north or south (from about 65 degrees).
     *
     * @return the <code>Instant</code> representing 40 minutes (configurable via {@link #setAteretTorahSunsetOffset})
     *         after sea level sunset. If the calculation can't be computed such as in the Arctic Circle where there is
     *         at least one day a year where the sun does not rise, and one where it does not set, a null will be
     *         returned. See detailed explanation on top of the {@link AstronomicalCalendar} documentation.
     * @see #getAteretTorahSunsetOffset()
     * @see #setAteretTorahSunsetOffset(double)
     */
    public Instant getTzaisAteretTorah() {
        long totalNanos = (long) (getAteretTorahSunsetOffset() * MINUTE_NANOS);
        Instant tzais = getTimeOffset(getListedSunset(), Duration.ofNanos(totalNanos));
        Instant midnight = getSolarMidnight();
        return tzais != null && midnight != null && tzais.isAfter(midnight) ? midnight : tzais;
    }

    /**
     * Returns the offset in minutes after sunset used to calculate <em>tzais</em> based on the calculations of
     * <em>Chacham</em> Yosef Harari-Raful of Yeshivat Ateret Torah calculations. The default value is 40 minutes.
     * This affects most <em>zmanim</em>, since almost all zmanim use subset as part of their calculation.
     *
     * @return the number of minutes after sunset for <em>Tzait</em>.
     * @see #setAteretTorahSunsetOffset(double)
     */
    public double getAteretTorahSunsetOffset() {
        return ateretTorahSunsetOffset;
    }

    /**
     * Allows setting the offset in minutes after sunset for the Ateret Torah <em>zmanim</em>. The default if unset is
     * 40 minutes. <em>Chacham</em> Yosef Harari-Raful of Yeshivat Ateret Torah uses 40 minutes globally except
     * Israel where a 25-minute offset is used. This 40 minute (or any other) offset can be overridden by this method.
     * This offset impacts all Ateret Torah <em>zmanim</em>.
     *
     * @param ateretTorahSunsetOffset
     *            the number of minutes after sunset to use as an offset for the Ateret Torah <em>tzais</em>
     * @see #getAteretTorahSunsetOffset()
     */
    public void setAteretTorahSunsetOffset(double ateretTorahSunsetOffset) {
        this.ateretTorahSunsetOffset = ateretTorahSunsetOffset;
    }

    /**
     * Method to return <em>tzais</em> (dusk) calculated as 72 minutes zmaniyos, or 1/10th of the day after
     * {@link #getSeaLevelSunset() sea level sunset}. This is the way that the <a href=
     * "https://en.wikipedia.org/wiki/Abraham_Cohen_Pimentel">Minchas Cohen</a> in Ma'amar 2:4 calculates Rebbeinu Tam's
     * time of <em>tzeis</em>. It should be noted that this calculation results in the shortest time from sunset to
     * <em>tzais</em> being during the winter solstice, the longest at the summer solstice and 72 clock minutes at the
     * equinox. This does not match reality, since there is no direct relationship between the length of the day and
     * twilight. The shortest twilight is during the equinox, the longest is during the the summer solstice, and in the
     * winter with the shortest daylight, the twilight period is longer than during the equinoxes.
     * If {@link #isUseAmudehHoraah()} is true, the calculation will take into account the distance from the equator by
     * checking the time difference between sunset and when the sun is 16.04° below the horizon on the equinox.
     *
     * @return the <code>Instant</code> representing the time. If the calculation can't be computed such as in the Arctic
     *         Circle where there is at least one day a year where the sun does not rise, and one where it does not set,
     *         a null will be returned. See detailed explanation on top of the {@link AstronomicalCalendar}
     *         documentation.
     * @see #getAlotHashachar()
     */
    public Instant getTzais72Zmanis() {
        if (!amudehHoraah) {
            return getTzais72ForceRegZmanis();
        }
        // the equinox offset (72 minutes at the equinox) in seasonal time after sunset, and never before the Sun is 8.5 degrees
        // below the horizon (the later of the two): dawn's mirror image (getAlotHashachar). Where the Sun never gets that low,
        // solar midnight. (The website's port had always used the seasonal time, which its own note called a mistake: fixed there
        // on 16 November 2026.)
        Instant floor = getSunsetOffsetByDegrees(GEOMETRIC_ZENITH + 8.5);
        if (floor == null) {
            return getSolarMidnight();
        }
        Instant seasonal = getAmudeiHoraahAfterSunset(16.04);
        if (seasonal == null) {
            return floor;
        }
        return seasonal.isBefore(floor) ? floor : seasonal;
    }

    public Instant getTzais72ForceRegZmanis() {
        return getZmanisBasedOffset(1.2);
    }

    /**
     * The halachic night is divided into 3 ashmoras (watches). Each ashmora is 2 seasonal hours, for a total of 6 seasonal hours.
     * This method returns the time for the second ashmora, which is two seasonal hours after sunset. Right now, this method is used to get the
     * earliest time possible to say selichot according to Rabbi David Yosef in Halacha Berurah.
     * @return the time for the second ashmora, which is two seasonal hours after sunset. A.K.A. earliest selichot time
     */
    public Instant getSecondAshmora() {
        ROZmanimCalendar clonedCal = getCopy();
        clonedCal.setLocalDate(getLocalDate().plusDays(1));
        Instant sunsetForToday = getSunsetBasedOnElevationSetting();
        Instant sunriseForTomorrow = clonedCal.getSunriseBasedOnElevationSetting();
        return getShaahZmanisBasedZman(sunsetForToday, sunriseForTomorrow, 4);
    }

    public boolean isNowBeforeSecondAshmora() {
        ZoneId zone = getGeoLocation().getZoneId();
        Instant now = Instant.now();
        Instant solarMidnight = getSolarMidnight();
        Instant secondAshmora = getSecondAshmora();
        // After 12 AM the calendar has already rolled to the new date. If solar midnight is also between 12 AM and 3 AM,
        // we need yesterday's second ashmora. If solar midnight is before 12 AM we are already looking at the right one.
        if (ZonedDateTime.ofInstant(now, zone).getHour() <= 3
                && solarMidnight != null
                && ZonedDateTime.ofInstant(solarMidnight, zone).getHour() <= 3) {
            ROZmanimCalendar yesterday = getCopy();
            yesterday.setLocalDate(getLocalDate().minusDays(1));
            secondAshmora = yesterday.getSecondAshmora();
        }
        return now.isBefore(secondAshmora == null ? now : secondAshmora);
    }

    public boolean isNowAfterHalachicSolarMidnight() {
        Instant now = Instant.now();
        Instant alotHashachar = getAlotHashachar();
        Instant solarMidnight = getSolarMidnight();
        if (alotHashachar == null) {
            alotHashachar = now;
        }
        if (solarMidnight == null) {
            solarMidnight = now;
        }
        if (now.isAfter(alotHashachar) && now.isBefore(solarMidnight)) {// the majority of cases, except when now and solar midnight are both after 12 AM
            return false;
        } else if (now.isBefore(alotHashachar)) {// the date has changed, so solar midnight is yesterday's and now could still be before it
            ROZmanimCalendar yesterday = getCopy();
            yesterday.setLocalDate(getLocalDate().minusDays(1));
            Instant yesterdaysSolarMidnight = yesterday.getSolarMidnight();
            return yesterdaysSolarMidnight != null && now.isAfter(yesterdaysSolarMidnight);
        } else {// now is after alot hashachar and solar midnight, so it is definitely after solar midnight
            return true;
        }
    }

    /**
     * This time is when the sun is 7.165° below {@link #GEOMETRIC_ZENITH geometric zenith} (90°). The method for this calculation was taught to us
     * by Rabbi Dahan himself. The way Rabbi Dahan calculated this time for motzei shabbat was to find out at what degree would the sun always be
     * 30 minutes or more after sunset throughout the entire year. As Rabbi Ovadiah Yosef held that Shabbat ends 30 minutes after sunset in Israel.
     * Rabbi Dahan used degrees to calculate when the sun is 30 minutes after sunset all year round in the northern most point of Israel.
     * There is a hard bottom limit of 20 regular minutes after sunset as instructed by Rabbi Dahan. If halachic midnight occurs before the sun
     * reaches 7.165°, this method wil return halachic midnight as it does not make sense to go past that point.
     * @return the <code>Instant</code> of 7.165° below {@link #GEOMETRIC_ZENITH geometric zenith} (90°). If the calculation can't be computed such as in the Arctic
     * Circle where there is at least one day a year where the sun does not rise, and one where it does not set, a null will be returned. See detailed
     * explanation on top of the {@link AstronomicalCalendar} documentation.
     */
    public Instant getTzeitShabbatAmudeiHoraah() {
        Instant tzait = getDegreeTzetWithHaze(7.165);
        if (tzait != null) {
            Instant tzait20 = getTimeOffset(getListedSunset(), Duration.of(20, ChronoUnit.MINUTES));
            if (tzait20 != null && tzait20.isAfter(tzait)) { // if shabbat ends before 20 minutes after sunset, use 20 minutes
                return tzait20;
            }
            if (getSolarMidnight().isBefore(tzait)) { // if chatzot is before when shabbat ends, just use chatzot
                return getSolarMidnight();
            }
        }
        return tzait;
    }

    /**
     * Tzet when the Sun is `degree` below the horizon, moved by the {@link #getHazeDelay(double) haze delay}, never past solar midnight. Where the Sun
     * doesn't get that low before solar midnight: 5.2 degrees (from a higher degree), else solar midnight.
     */
    public Instant getDegreeTzetWithHaze(double degree) {
        Instant tzait = getSunsetOffsetByDegrees(GEOMETRIC_ZENITH + degree);
        Instant midnight = getSolarMidnight();
        if (tzait == null || (midnight != null && tzait.isAfter(midnight))) {
            return degree > 5.2 ? getDegreeTzetWithHaze(5.2) : midnight;
        }
        Duration haze = getHazeDelay(degree);
        if (haze == null) {
            return tzait;
        }
        Instant moved = tzait.plus(haze);
        return midnight != null && moved.isAfter(midnight) ? midnight : moved;
    }

    /**
     * How much later (negative: earlier) nightfall by the stars comes this evening at the haze when the Sun is `degree` down
     * than at the place's average haze then ({@link StarNightfall#hazeDelay}), within 15 minutes either way; null without
     * haze data or with the haze setting off.
     */
    public Duration getHazeDelay(double degree) {
        RefractionSupport.HazeDelayEntry e = RefractionSupport.hazeDelay(refractionData, getGeoLocation(), getLocalDate(), degree);
        return e == null ? null : Duration.ofMillis(Math.round(e.ms));
    }

    /**
     * Convenience method that returns the earlier of {@link #getTzaisAteretTorah()} and {@link #getTzeitShabbatAmudeiHoraah()}.
     * I created this method myself and it is not part of Rabbi Dahan's calendar. I created it because I believe that we do not need to follow the
     * degree based zman for Motzei Shabbat L'chumra. I believe that we can use the {@link #getTzeitShabbatAmudeiHoraah()} for Motzei Shabbat L'kulah,
     * however, we don't need to be so stringent to follow it L'chumra as well. 40 minutes is good enough for Motzei Shabbat all around the world,
     * as instructed to me by Rabbi Meir Gavriel Elbaz, and that is the default time used in {@link #getTzaisAteretTorah()}.
     * @return the earlier of {@link #getTzaisAteretTorah()} and {@link #getTzeitShabbatAmudeiHoraah()}.
     */
    public Instant getTzeitShabbatAmudeiHoraahLesserThan40() {
        if (getTzaisAteretTorah() != null && getTzeitShabbatAmudeiHoraah() != null) {
            if (getTzaisAteretTorah().isBefore(getTzeitShabbatAmudeiHoraah())) {//return the earlier of the two times
                return getTzaisAteretTorah();
            } else {
                return getTzeitShabbatAmudeiHoraah();
            }
        } else {
            if (getTzaisAteretTorah() != null) {
                return getTzaisAteretTorah();
            } else {
                return getTzeitShabbatAmudeiHoraah();
            }
        }
    }

    /**
     * Convenience method that returns the earlier of {@link #getTzais72Minutes()} and {@link #getTzais72Zmanis()}.
     * This is the time printed for Rabbeinu Tam in the Amudei Horaah for Motzei Shabbat every week.
     * Note: Rabbi Ovadiah ZT"L himself was machmir to follow Rabbeinu Tam for Motzei Shabbat/Chag bein lehakel bein lehachmir. No matter what the
     * time was he followed Rabbeinu tam and never used 72 regular minutes. Rabbi Dahan told me that many poskim (including his sons) argue on him
     * and that we do not need to be machmir for that extra time especially when it will take so long in more northern locations.
     * @return the earlier of {@link #getTzais72Minutes()} and {@link #getTzais72Zmanis()}.
     */
    public Instant getTzais72ZmanisAmudeiHoraahLkulah() {
        if (getTzais72Minutes() != null && getTzais72Zmanis() != null) {
            if (getTzais72Minutes().isBefore(getTzais72Zmanis())) {//return the earlier of the two times
                return getTzais72Minutes();
            } else {
                return getTzais72Zmanis();
            }
        }
        return null;
    }

    /**
     * Method to return a <em>shaah zmanis</em> (temporal hour) according to the opinion of the <a href=
     * "https://en.wikipedia.org/wiki/Avraham_Gombinern">Magen Avraham (MGA)</a> based on <em>alos</em> being
     * {@link #getAlotHashachar() 72} minutes <em>zmaniyos</em> before {@link #getSunrise() sunrise}. This calculation
     * divides the day based on the opinion of the MGA that the day runs from dawn to dusk. Dawn for this calculation
     * is 72 minutes <em>zmaniyos</em> before sunrise and dusk is 72 minutes <em>zmaniyos</em> after sunset. This day
     * is split into 12 equal parts with each part being a <em>shaah zmanis</em>. This is identical to 1/10th of the day
     * from {@link #getSunrise() sunrise} to {@link #getSunset() sunset}.
     *
     * @return the <code>long</code> millisecond length of a <em>shaah zmanis</em>. If the calculation can't be computed
     *         such as in the Arctic Circle where there is at least one day a year where the sun does not rise, and one
     *         where it does not set, a {@link Long#MIN_VALUE} will be returned. See detailed explanation on top of the
     *         {@link AstronomicalCalendar} documentation.
     * @see #getAlotHashachar()
     * @see #getTzais72Zmanis()
     */
    public Duration getShaahZmanis72MinutesZmanis() {
        return getTemporalHour(getAlotHashachar(), getTzais72Zmanis());
    }

    private Duration getAmudeiHoraahOffset(double degrees, boolean sunset, double fraction) {
        Double percentage = getEquinoxPercentOfShaahZmanis(degrees, sunset);
        Duration shaahZmanis = getShaahZmanisGRA();
        if (percentage == null || shaahZmanis == null) {
            return null;
        }
        return Duration.ofNanos(Math.round(shaahZmanis.toNanos() * percentage * fraction));
    }

    private Instant getAmudeiHoraahBeforeSunrise(double fraction) {
        Duration offset = getAmudeiHoraahOffset(16.04, false, fraction);
        return offset == null ? null : getTimeOffset(getSunriseBasedOnElevationSetting(), offset.negated());
    }

    private Instant getAmudeiHoraahAfterSunset(double degrees) {
        Duration offset = getAmudeiHoraahOffset(degrees, true, 1);
        return offset == null ? null : getTimeOffset(getSunsetBasedOnElevationSetting(), offset);
    }

    /**
     * Percentage of a shaah zmanis for a dip of the given degrees, measured on the equinox (March 17) in the place's monthly
     * average air, so that one day's weather doesn't move the rest of the year.
     * @return the percentage, or null if it can't be computed
     */
    public Double getEquinoxPercentOfShaahZmanis(double degrees, boolean sunset) {
        int year = getLocalDate().getYear();
        // the same for every date of a year, but asked for by every calendar of the place: cached per data, place and year
        double percentage = RefractionSupport.cachedNumber(refractionData, getGeoLocation(),
                "equinox|" + year + "|" + degrees + "|" + sunset + "|" + isUseElevation(), () -> {
                    ROZmanimCalendar equinox = getCopy();
                    equinox.setAstronomicalCalculator(RefractionSupport.equinoxCalculatorFor(refractionData, getGeoLocation()));
                    equinox.setLocalDate(LocalDate.of(year, Month.MARCH, 17));
                    return equinox.getPercentOfShaahZmanisFromDegrees(degrees, sunset);
                });
        return percentage == Double.MIN_VALUE ? null : percentage;
    }

    /**
     * This method creates a copy of the ROZmanimCalendar object in order for date changes to not affect the original object.
     * @return a copy of this ROZmanimCalendar object
     */
    public ROZmanimCalendar getCopy() {
        java.util.function.BiFunction<GeoLocation, RefractionRepository.RefractionData, ROZmanimCalendar> factory = sCopyFactory;
        ROZmanimCalendar copy = factory != null ? factory.apply(getGeoLocation(), refractionData) : newInstance(getGeoLocation(), refractionData);
        copy.setUseElevation(isUseElevation());
        copy.setCandleLightingOffset(getCandleLightingOffset());
        copy.setAteretTorahSunsetOffset(getAteretTorahSunsetOffset());
        copy.setAmudehHoraah(isUseAmudehHoraah());
        copy.setLocalDate(getLocalDate());
        return copy;
    }
}
