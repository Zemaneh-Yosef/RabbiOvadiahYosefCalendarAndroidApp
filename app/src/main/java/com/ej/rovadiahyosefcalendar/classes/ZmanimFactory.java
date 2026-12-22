package com.ej.rovadiahyosefcalendar.classes;

import static com.ej.rovadiahyosefcalendar.classes.SecondTreatment.ALWAYS_DISPLAY;
import static com.ej.rovadiahyosefcalendar.classes.SecondTreatment.ROUND_EARLIER;
import static com.ej.rovadiahyosefcalendar.classes.SecondTreatment.ROUND_LATER;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.ALOT_HASHACHAR_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.BIRKAT_HACHMAH_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.CANDLELIGHTING_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.CHATZOT_LAYLA_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.CHATZOT_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.FAST_ENDS_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.FAST_STARTS_NON_TISHA_BAV_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.FAST_STARTS_TISHA_BAV_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.HANETZ_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.MINCHA_GEDOLAH_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.MINCHA_KETANA_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.MISHEYAKIR_60_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.MISHEYAKIR_66_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.PLAG_HAMINCHA_HB_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.PLAG_HAMINCHA_YY_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.RABBENU_TAM_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SHABBAT_CHAG_ENDS_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SOF_ZMAN_ACHILAT_CHAMETZ_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SOF_ZMAN_BERACHOT_SHMA_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SOF_ZMAN_BIUR_CHAMETZ_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SOF_ZMAN_SHMA_GRA_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SOF_ZMAN_SHMA_MGA_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SUNSET_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.TZET_HAKOKHAVIM_LCHUMRA_ZMAN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.TZET_HAKOKHAVIM_ZMAN;

import android.content.SharedPreferences;

import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public class ZmanimFactory {

    public static void addZmanim(List<ZmanListEntry> zmanim,
                                  boolean isForWeeklyZmanim,
                                  SharedPreferences mSettingsPreferences,
                                  SharedPreferences mSharedPreferences,
                                  ROZmanimCalendar roZmanimCalendar,
                                  JewishDateInfo mJewishDateInfo,
                                 boolean add66MisheyakirZman) {
        ROZmanimCalendar mROZmanimCalendar = roZmanimCalendar.getCopy();
        if (mROZmanimCalendar instanceof ZmanimListProvider listProvider) {// a calendar with its own list of zmanim
            listProvider.addZmanim(zmanim, isForWeeklyZmanim, mSettingsPreferences, mSharedPreferences, mJewishDateInfo);
            return;
        }
        mROZmanimCalendar.setAmudehHoraah(mSettingsPreferences.getBoolean("LuachAmudeiHoraah", false));

        ZmanimNames zmanimNames = names(mSharedPreferences);
        addDawn(zmanim, mROZmanimCalendar, mJewishDateInfo, zmanimNames);
        if (isForWeeklyZmanim) {
            ZmanListEntry misheyakir66 = new ZmanListEntry(zmanimNames.getTalitTefilinString() + " (66)",
                    mROZmanimCalendar.getMisheyakir66ZmaniyotMinutes(),
                    ROUND_LATER,
                    MISHEYAKIR_66_ZMAN,
                    "");
            zmanim.add(misheyakir66);
        }
        zmanim.add(new ZmanListEntry(zmanimNames.getTalitTefilinString(),
                mROZmanimCalendar.getMisheyakir60ZmaniyotMinutes(),
                ROUND_LATER,
                MISHEYAKIR_60_ZMAN,
                "TalitTefilin"));
        if (add66MisheyakirZman && !isForWeeklyZmanim) {
            ZmanListEntry misheyakir66 = new ZmanListEntry(zmanimNames.getTalitTefilinString() + " (66)",
                    mROZmanimCalendar.getMisheyakir66ZmaniyotMinutes(),
                    ROUND_LATER,
                    MISHEYAKIR_66_ZMAN,
                    "");
            zmanim.add(misheyakir66);
        }
        if (mSettingsPreferences.getBoolean("ShowElevatedSunrise", false)) {
            zmanim.add(new ZmanListEntry(zmanimNames.getHaNetzString() + " " + zmanimNames.getElevatedString(),
                    mROZmanimCalendar.getSunrise(),
                    ROUND_LATER,
                    HANETZ_ZMAN,
                    ""));
        }
        // the visible sunrise over the refraction server's terrain horizon
        boolean showVisibleSunrise = mROZmanimCalendar.getHaNetz() != null;
        if (showVisibleSunrise) {
            // to the second when it is traced through the day's weather
            boolean withSeconds = mROZmanimCalendar.isSunriseWeatherBased();
            zmanim.add(new ZmanListEntry(zmanimNames.getHaNetzString(),
                    mROZmanimCalendar.getHaNetz(),
                    withSeconds ? ALWAYS_DISPLAY : ROUND_LATER,
                    HANETZ_ZMAN,
                    "HaNetz"));
        } else {
            // no visible sunrise: the later of the sea-level and the listed sunrise
            zmanim.add(new ZmanListEntry(zmanimNames.getHaNetzString() + " (" + zmanimNames.getMishorString() + ")",
                    mROZmanimCalendar.getHaNetzFallback(),
                    ROUND_LATER,
                    HANETZ_ZMAN,
                    "HaNetz"));
        }
        if (showVisibleSunrise && mSettingsPreferences.getBoolean("ShowMishorAlways", false)) {
            zmanim.add(new ZmanListEntry(zmanimNames.getHaNetzString() + " (" + zmanimNames.getMishorString() + ")",
                    mROZmanimCalendar.getSeaLevelSunrise(),
                    ROUND_LATER,
                    HANETZ_ZMAN,
                    "HaNetz"));
        }
        zmanim.add(new ZmanListEntry(zmanimNames.getShmaMgaString(),
                mROZmanimCalendar.getSofZmanShmaMGA72MinutesZmanis(),
                ROUND_EARLIER,
                SOF_ZMAN_SHMA_MGA_ZMAN,
                "SofZmanShmaMGA"));
        if (mJewishDateInfo.getJewishCalendar().isBirkasHachamah()) {
            ZmanListEntry birchatHachama = new ZmanListEntry(zmanimNames.getBirkatHachamaString(),
                    mROZmanimCalendar.getSofZmanShmaGRA(),
                    ROUND_EARLIER,
                    BIRKAT_HACHMAH_ZMAN,
                    "");
            birchatHachama.setNoteworthyZman(true);
            zmanim.add(birchatHachama);
        }
        zmanim.add(new ZmanListEntry(zmanimNames.getShmaGraString(),
                mROZmanimCalendar.getSofZmanShmaGRA(),
                ROUND_EARLIER,
                SOF_ZMAN_SHMA_GRA_ZMAN,
                "SofZmanShmaGRA"));
        if (mJewishDateInfo.getJewishCalendar().getYomTovIndex() == JewishCalendar.EREV_PESACH) {
            ZmanListEntry zman = new ZmanListEntry(zmanimNames.getAchilatChametzString(),
                    mROZmanimCalendar.getSofZmanTfilaMGA72MinutesZmanis(),
                    ROUND_EARLIER,
                    SOF_ZMAN_ACHILAT_CHAMETZ_ZMAN,
                    "SofZmanAchilatChametz");
            zman.setNoteworthyZman(true);
            zmanim.add(zman);
            zmanim.add(new ZmanListEntry(zmanimNames.getBrachotShmaString(),
                    mROZmanimCalendar.getSofZmanTfilaGRA(),
                    ROUND_EARLIER,
                    SOF_ZMAN_BERACHOT_SHMA_ZMAN,
                    "SofZmanTefila"));
            zman = new ZmanListEntry(zmanimNames.getBiurChametzString(),
                    mROZmanimCalendar.getSofZmanBiurChametzMGA(),
                    ROUND_EARLIER,
                    SOF_ZMAN_BIUR_CHAMETZ_ZMAN,
                    "SofZmanBiurChametz");
            zman.setNoteworthyZman(true);
            zmanim.add(zman);
        } else {
            zmanim.add(new ZmanListEntry(zmanimNames.getBrachotShmaString(),
                    mROZmanimCalendar.getSofZmanTfilaGRA(),
                    ROUND_EARLIER,
                    SOF_ZMAN_BERACHOT_SHMA_ZMAN,
                    "SofZmanTefila"));
        }
        zmanim.add(new ZmanListEntry(zmanimNames.getChatzotString(),
                mROZmanimCalendar.getChatzot(),
                ROUND_EARLIER,
                CHATZOT_ZMAN,
                "Chatzot"));
        zmanim.add(new ZmanListEntry(zmanimNames.getMinchaGedolaString(),
                mROZmanimCalendar.getMinchaGedolaGreaterThan30(),
                ROUND_LATER,
                MINCHA_GEDOLAH_ZMAN,
                "MinchaGedola"));
        zmanim.add(new ZmanListEntry(zmanimNames.getMinchaKetanaString(),
                mROZmanimCalendar.getMinchaKetanaGRA(),
                ROUND_LATER,
                MINCHA_KETANA_ZMAN,
                "MinchaKetana"));
        zmanim.add(new ZmanListEntry(zmanimNames.getPlagHaminchaString() + " (" + zmanimNames.getHalachaBerurahString() + ")",
                mROZmanimCalendar.getPlagHaminchaGRA(),
                ROUND_LATER,
                PLAG_HAMINCHA_HB_ZMAN,
                "PlagHaMinchaHB"));
        zmanim.add(new ZmanListEntry(zmanimNames.getPlagHaminchaString() + " (" + zmanimNames.getYalkutYosefString() + ")",
                mROZmanimCalendar.getPlagHaminchaYalkutYosef(),
                ROUND_LATER,
                PLAG_HAMINCHA_YY_ZMAN,
                "PlagHaMinchaYY"));
        if ((mJewishDateInfo.getJewishCalendar().hasCandleLighting() &&
                !mJewishDateInfo.getJewishCalendar().isAssurBemelacha()) ||
                mJewishDateInfo.getJewishCalendar().getDayOfWeek() == Calendar.FRIDAY) {
            ZmanListEntry candleLightingZman = new ZmanListEntry(
                    zmanimNames.getCandleLightingString() + " (" + (int) mROZmanimCalendar.getCandleLightingOffset() + ")",
                    mROZmanimCalendar.getCandleLighting(),
                    ROUND_EARLIER,
                    CANDLELIGHTING_ZMAN,
                    "CandleLighting");
            candleLightingZman.setNoteworthyZman(true);
            zmanim.add(candleLightingZman);
        }
        if (mSettingsPreferences.getBoolean("ShowWhenShabbatChagEnds", false) && !isForWeeklyZmanim) {
            if (mJewishDateInfo.getJewishCalendar().isTomorrowShabbosOrYomTov()) {
                LocalDate localDate = mROZmanimCalendar.getLocalDate();
                mROZmanimCalendar.setLocalDate(localDate.plusDays(1));
                mJewishDateInfo.setLocalDate(mROZmanimCalendar.getLocalDate());
                if (!mJewishDateInfo.getJewishCalendar().isTomorrowShabbosOrYomTov()) {//only add if shabbat/yom tov ends tomorrow
                    Set<String> stringSet = mSettingsPreferences.getStringSet("displayRTOrShabbatRegTime", null);
                    if (stringSet != null) {
                        if (stringSet.contains("Show Regular Minutes")) {
                            addShabbatEndsZman(zmanim, mSettingsPreferences, mROZmanimCalendar, mJewishDateInfo, zmanimNames, false, true);
                        }
                        if (stringSet.contains("Show Rabbeinu Tam")) {
                            addRTZman(zmanim, mSettingsPreferences, mROZmanimCalendar, zmanimNames ,true);
                        }
                    }
                }
                mROZmanimCalendar.setLocalDate(localDate);
                mJewishDateInfo.setLocalDate(localDate);
            }
        }
        if (mJewishDateInfo.tomorrow().getJewishCalendar().isTishaBav()) {
            zmanim.add(new ZmanListEntry(zmanimNames.getTaanitString() + zmanimNames.getStartsString(),
                    mROZmanimCalendar.getListedSunset(),
                    ROUND_EARLIER,
                    FAST_STARTS_TISHA_BAV_ZMAN,
                    "Shkia"));
        }
        zmanim.add(new ZmanListEntry(zmanimNames.getSunsetString(),
                mROZmanimCalendar.getListedSunset(),
                ROUND_EARLIER,
                SUNSET_ZMAN,
                "Shkia"));

        ZmanListEntry[] nightfallTimes = new ZmanListEntry[2];
        nightfallTimes[0] = new ZmanListEntry(zmanimNames.getTzaitHacochavimString(),
                mROZmanimCalendar.getTzeit(),
                ROUND_LATER,
                TZET_HAKOKHAVIM_ZMAN,
                "TzeitHacochavim");
        nightfallTimes[1] = new ZmanListEntry(zmanimNames.getTzaitHacochavimString() + " " + zmanimNames.getLChumraString(),
                mROZmanimCalendar.getTzeitLChumra(),
                ROUND_LATER,
                TZET_HAKOKHAVIM_LCHUMRA_ZMAN,
                "TzeitHacochavimLChumra");

        for (ZmanListEntry nightfallTime : nightfallTimes) {
            if (mJewishDateInfo.getJewishCalendar().isAssurBemelacha() && !mJewishDateInfo.getJewishCalendar().hasCandleLighting()) {
                nightfallTime.setShouldBeDimmed(true);
            }
            zmanim.add(nightfallTime);
        }

        if (mJewishDateInfo.getJewishCalendar().hasCandleLighting() &&
                mJewishDateInfo.getJewishCalendar().isAssurBemelacha()) {
            if (mJewishDateInfo.getJewishCalendar().getDayOfWeek() != Calendar.FRIDAY) {// we already added Candles
                if (mJewishDateInfo.getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY) {// Shabbat going into Yom Tov
                    addShabbatEndsZman(zmanim, mSettingsPreferences, mROZmanimCalendar, mJewishDateInfo, zmanimNames, true, false);
                } else {// Yom Tov going into Yom Tov
                    zmanim.add(new ZmanListEntry(zmanimNames.getCandleLightingString(),
                            mROZmanimCalendar.getTzeitLChumra(),
                            ROUND_LATER,
                            CANDLELIGHTING_ZMAN,
                            "TzeitHacochavimLChumra"));
                }
            }
        }
        if (mJewishDateInfo.getJewishCalendar().isTaanis() && !mJewishDateInfo.getJewishCalendar().isYomKippur()) {
            ZmanListEntry fastEnds = new ZmanListEntry(zmanimNames.getTzaitString() + zmanimNames.getTaanitString() + zmanimNames.getEndsString(),
                    mROZmanimCalendar.getTzeitLChumra(),
                    ROUND_LATER,
                    FAST_ENDS_ZMAN,
                    "FastEnd");
            fastEnds.setNoteworthyZman(true);
            zmanim.add(fastEnds);
        }
        boolean doesChagShabbatEnd = mJewishDateInfo.getJewishCalendar().isAssurBemelacha() && !mJewishDateInfo.getJewishCalendar().isTomorrowShabbosOrYomTov();
        if (doesChagShabbatEnd) {// if it is Shabbat/Yom Tov and the next day is not Shabbat/Yom Tov, add end time and RT
            addShabbatEndsZman(zmanim, mSettingsPreferences, mROZmanimCalendar, mJewishDateInfo, zmanimNames, false, false);
            addRTZman(zmanim, mSettingsPreferences, mROZmanimCalendar, zmanimNames, false);
        } else if (mJewishDateInfo.getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY // always add RT for shabbat
                || mSettingsPreferences.getBoolean("AlwaysShowRT", false)) {
            addRTZman(zmanim, mSettingsPreferences, mROZmanimCalendar, zmanimNames, false);
        }
        addChatzotLayla(zmanim, mROZmanimCalendar, zmanimNames);
    }

    private static ZmanimNames names(SharedPreferences mSharedPreferences) {
        return new ZmanimNames(
                mSharedPreferences.getBoolean("isZmanimInHebrew", false),
                mSharedPreferences.getBoolean("isZmanimEnglishTranslated", false),
                mSharedPreferences.getBoolean("isZmanimAmericanized", false));
    }

    /** The first zman of a day's list: dawn, and on a fast day its start. */
    private static void addDawn(List<ZmanListEntry> zmanim, ROZmanimCalendar mROZmanimCalendar, JewishDateInfo mJewishDateInfo, ZmanimNames zmanimNames) {
        if (mJewishDateInfo.getJewishCalendar().isTaanis()
                && mJewishDateInfo.getJewishCalendar().getYomTovIndex() != JewishCalendar.TISHA_BEAV
                && mJewishDateInfo.getJewishCalendar().getYomTovIndex() != JewishCalendar.YOM_KIPPUR) {
            zmanim.add(new ZmanListEntry(zmanimNames.getTaanitString() + zmanimNames.getStartsString(),
                    mROZmanimCalendar.getAlotHashachar(),
                    ROUND_EARLIER,
                    FAST_STARTS_NON_TISHA_BAV_ZMAN,
                    ""));
        }
        zmanim.add(new ZmanListEntry(zmanimNames.getAlotString(),
                mROZmanimCalendar.getAlotHashachar(),
                ROUND_EARLIER,
                ALOT_HASHACHAR_ZMAN,
                "Alot"));
    }

    /** The last zman of a day's list. It needs no sunrise or sunset, so it is known without the day's weather. */
    private static void addChatzotLayla(List<ZmanListEntry> zmanim, ROZmanimCalendar mROZmanimCalendar, ZmanimNames zmanimNames) {
        zmanim.add(new ZmanListEntry(zmanimNames.getChatzotLaylaString(),
                mROZmanimCalendar.getSolarMidnight(),
                ROUND_LATER,
                CHATZOT_LAYLA_ZMAN,
                "NightChatzot"));
    }

    /**
     * What may still be to come, after 12 AM, of the calendar's date when that is yesterday: chatzot layla, the last zman of its list. The rest
     * of the list has passed by then (up to about 62 degrees north or south, where the nights are always long enough), so nothing of
     * yesterday's sunrise or sunset is calculated.
     */
    public static void addLastNight(List<ZmanListEntry> zmanim, SharedPreferences mSettingsPreferences, SharedPreferences mSharedPreferences, ROZmanimCalendar mROZmanimCalendar, JewishDateInfo mJewishDateInfo) {
        if (mROZmanimCalendar instanceof ZmanimListProvider) {// a calendar with its own list of zmanim: its last one isn't known here
            addZmanim(zmanim, false, mSettingsPreferences, mSharedPreferences, mROZmanimCalendar, mJewishDateInfo, true);
        } else {
            addChatzotLayla(zmanim, mROZmanimCalendar, names(mSharedPreferences));
        }
    }

    private static void addRTZman(List<ZmanListEntry> zmanim, SharedPreferences mSettingsPreferences, ROZmanimCalendar mROZmanimCalendar, ZmanimNames zmanimNames, boolean isForTomorrow) {
        Instant rtZman = mSettingsPreferences.getBoolean("overrideRTZman", false) ?
                mROZmanimCalendar.getTzais72ForceRegZmanis() : mROZmanimCalendar.isUseAmudehHoraah() ?
                mROZmanimCalendar.getTzais72ZmanisAmudeiHoraahLkulah() : mROZmanimCalendar.getTzais72Zmanis();

        boolean isFixed = true;
        if (rtZman != null) {
            isFixed = rtZman.equals(mROZmanimCalendar.getTzais72Minutes());
        }
        ZmanListEntry rt = new ZmanListEntry(zmanimNames.getRTString() +
                zmanimNames.getRTType(isFixed) +
                (isForTomorrow ? zmanimNames.getMacharString() : ""),
                rtZman,
                ROUND_LATER,
                RABBENU_TAM_ZMAN,
                (isForTomorrow ? "" : "RT"));

        rt.setNoteworthyZman(true);
        zmanim.add(rt);
    }

    private static void addShabbatEndsZman(List<ZmanListEntry> zmanim, SharedPreferences mSettingsPreferences, ROZmanimCalendar mROZmanimCalendar, JewishDateInfo mJewishDateInfo, ZmanimNames zmanimNames, boolean isForCandleLigthting, boolean isForTomorrow) {
        ZmanListEntry endShabbat = new ZmanListEntry(zmanimNames.getTzaitString() + getShabbatAndOrChag(zmanimNames.isZmanimInHebrew(), zmanimNames.isZmanimAmericanized(), mJewishDateInfo) + zmanimNames.getEndsString(),
                mROZmanimCalendar.isUseAmudehHoraah() ? mROZmanimCalendar.getTzeitShabbatAmudeiHoraah() : mROZmanimCalendar.getTzaisAteretTorah(),
                ROUND_LATER,
                isForCandleLigthting ? CANDLELIGHTING_ZMAN : SHABBAT_CHAG_ENDS_ZMAN,
                "ShabbatEnd");
        if (mSettingsPreferences.getBoolean("overrideAHEndShabbatTime", false)) {
            String setting = mSettingsPreferences.getString("EndOfShabbatOpinion", "1");
            switch (setting) {
                case "1" -> endShabbat.setZman(mROZmanimCalendar.getTzaisAteretTorah());
                case "2" -> endShabbat.setZman(mROZmanimCalendar.getTzeitShabbatAmudeiHoraah());
                case "3" -> endShabbat.setZman(mROZmanimCalendar.getTzeitShabbatAmudeiHoraahLesserThan40());
            }
        }
        if (isForTomorrow) {
            endShabbat.setTitle(endShabbat.getTitle() + zmanimNames.getMacharString());
            endShabbat.setNotificationKey("");
        }
        if (isForCandleLigthting) {
            endShabbat.setTitle(zmanimNames.getCandleLightingString());
        }
        endShabbat.setNoteworthyZman(true);
        zmanim.add(endShabbat);
    }

    /**
     * This is a simple convenience method to check if the current date is on shabbat or yom tov or both and return the correct string.
     * @return a string that says whether it is shabbat and chag or just shabbat or just chag (in Hebrew or English)
     */
    private static String getShabbatAndOrChag(boolean mIsZmanimInHebrew, boolean mIsZmanimAmericanized, JewishDateInfo mJewishDateInfo) {
        if (mJewishDateInfo.getJewishCalendar().isYomTovAssurBemelacha()
                && mJewishDateInfo.getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY) {
            return mIsZmanimInHebrew ? "שבת/חג" : "Shabbat/Ḥag";
        } else if (mJewishDateInfo.getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY) {
            return mIsZmanimInHebrew ? "שבת" : "Shabbat";
        } else {
            return mIsZmanimInHebrew ? "חג" :
                    mIsZmanimAmericanized ? "Chag" : "Ḥag";
        }
    }

    public static ZmanListEntry getNextUpcomingZman(LocalDate mCurrentDateShown, ROZmanimCalendar roZmanimCalendar, JewishDateInfo mJewishDateInfo, SharedPreferences mSettingsPreferences, SharedPreferences mSharedPreferences) {
        List<ZmanListEntry> upcoming = getUpcomingZmanim(mCurrentDateShown, roZmanimCalendar, mJewishDateInfo, mSettingsPreferences, mSharedPreferences, 1);
        return upcoming.isEmpty() ? null : upcoming.get(0);
    }

    /**
     * The next {@code count} zmanim after now, in time order, from the lists the app shows. Only what can hold them is calculated:
     * today's list, last night's chatzot (it may be after 12 AM), and tomorrow's list once today's hasn't enough left (only
     * tomorrow's dawn, for the single next zman).
     */
    public static List<ZmanListEntry> getUpcomingZmanim(LocalDate mCurrentDateShown, ROZmanimCalendar roZmanimCalendar, JewishDateInfo mJewishDateInfo, SharedPreferences mSettingsPreferences, SharedPreferences mSharedPreferences, int count) {
        LocalDate today = LocalDate.now(roZmanimCalendar.getGeoLocation().getZoneId());// the place's date: the phone may be in another zone
        return getUpcomingZmanim(today, Instant.now(), mCurrentDateShown, roZmanimCalendar, mJewishDateInfo, mSettingsPreferences, mSharedPreferences, count);
    }

    static List<ZmanListEntry> getUpcomingZmanim(LocalDate today, Instant now, LocalDate mCurrentDateShown, ROZmanimCalendar roZmanimCalendar, JewishDateInfo mJewishDateInfo, SharedPreferences mSettingsPreferences, SharedPreferences mSharedPreferences, int count) {
        List<ZmanListEntry> zmanim = new ArrayList<>();
        ROZmanimCalendar mROZmanimCalendar = roZmanimCalendar.getCopy();
        mROZmanimCalendar.setAmudehHoraah(mSettingsPreferences.getBoolean("LuachAmudeiHoraah", false));

        mROZmanimCalendar.setLocalDate(today.minusDays(1));
        mJewishDateInfo.setLocalDate(today.minusDays(1));
        addLastNight(zmanim, mSettingsPreferences, mSharedPreferences, mROZmanimCalendar, mJewishDateInfo);

        mROZmanimCalendar.setLocalDate(today);
        mJewishDateInfo.setLocalDate(today);
        addZmanim(zmanim, false, mSettingsPreferences, mSharedPreferences, mROZmanimCalendar, mJewishDateInfo, true);

        // today's list may also hold times of tomorrow (when Shabbat or Yom Tov ends): those come after tomorrow's own first zmanim
        Instant tonight = mROZmanimCalendar.getSolarMidnight();
        long left = zmanim.stream().filter(z -> z.getZman() != null && z.getZman().isAfter(now) && (tonight == null || !z.getZman().isAfter(tonight))).count();
        if (left < count || mROZmanimCalendar instanceof ZmanimListProvider) {
            mROZmanimCalendar.setLocalDate(today.plusDays(1));
            mJewishDateInfo.setLocalDate(today.plusDays(1));
            boolean onlyDawn = count == 1 && !(mROZmanimCalendar instanceof ZmanimListProvider) && mROZmanimCalendar.getAlotHashachar() != null;
            if (onlyDawn) {
                addDawn(zmanim, mROZmanimCalendar, mJewishDateInfo, names(mSharedPreferences));
            } else {
                addZmanim(zmanim, false, mSettingsPreferences, mSharedPreferences, mROZmanimCalendar, mJewishDateInfo, true);
            }
        }

        mJewishDateInfo.setLocalDate(mCurrentDateShown);//reset
        List<ZmanListEntry> upcoming = new ArrayList<>();
        for (ZmanListEntry zmanListEntry : zmanim) {
            if (zmanListEntry.getZman() != null && zmanListEntry.getZman().isAfter(now)) {
                upcoming.add(zmanListEntry);
            }
        }
        upcoming.sort(Comparator.comparing(ZmanListEntry::getZman));
        return upcoming.subList(0, Math.min(count, upcoming.size()));
    }

    public static List<ZmanListEntry> getDemoZmanim(boolean isZmanimInHebrew, boolean isZmanimEnglishTranslated, boolean isZmanimAmericanized) {
        List<ZmanListEntry> zmanim = new ArrayList<>();
        ZmanimNames zmanimNames = new ZmanimNames(isZmanimInHebrew, isZmanimEnglishTranslated, isZmanimAmericanized);
        zmanim.add(new ZmanListEntry(zmanimNames.getAlotString(), null, ROUND_EARLIER, ALOT_HASHACHAR_ZMAN, "Alot"));
        zmanim.add(new ZmanListEntry(zmanimNames.getTalitTefilinString(), null, ROUND_LATER, MISHEYAKIR_60_ZMAN, "TalitTefilin"));
        zmanim.add(new ZmanListEntry(zmanimNames.getHaNetzString() + " (" + zmanimNames.getMishorString() + ")", null, ROUND_LATER, HANETZ_ZMAN, "HaNetz"));
        zmanim.add(new ZmanListEntry(zmanimNames.getShmaMgaString(), null, ROUND_EARLIER, SOF_ZMAN_SHMA_MGA_ZMAN, "SofZmanShmaMGA"));
        zmanim.add(new ZmanListEntry(zmanimNames.getShmaGraString(), null, ROUND_EARLIER, SOF_ZMAN_SHMA_GRA_ZMAN, "SofZmanShmaGRA"));
        zmanim.add(new ZmanListEntry(zmanimNames.getBrachotShmaString(), null, ROUND_EARLIER, SOF_ZMAN_BERACHOT_SHMA_ZMAN, "SofZmanTefila"));
        zmanim.add(new ZmanListEntry(zmanimNames.getChatzotString(), null, ROUND_EARLIER, CHATZOT_ZMAN, "Chatzot"));
        zmanim.add(new ZmanListEntry(zmanimNames.getMinchaGedolaString(), null, ROUND_LATER, MINCHA_GEDOLAH_ZMAN, "MinchaGedola"));
        zmanim.add(new ZmanListEntry(zmanimNames.getMinchaKetanaString(), null, ROUND_LATER, MINCHA_KETANA_ZMAN, "MinchaKetana"));
        zmanim.add(new ZmanListEntry(zmanimNames.getPlagHaminchaString() + " (" + zmanimNames.getHalachaBerurahString() + ")", null, ROUND_LATER, PLAG_HAMINCHA_HB_ZMAN, "PlagHaMinchaHB"));
        zmanim.add(new ZmanListEntry(zmanimNames.getPlagHaminchaString() + " (" + zmanimNames.getYalkutYosefString() + ")", null, ROUND_LATER, PLAG_HAMINCHA_YY_ZMAN, "PlagHaMinchaYY"));
        zmanim.add(new ZmanListEntry(zmanimNames.getCandleLightingString() + " (20)", null, ROUND_EARLIER, CANDLELIGHTING_ZMAN, "CandleLighting"));
        zmanim.add(new ZmanListEntry(zmanimNames.getSunsetString(), null, ROUND_EARLIER, SUNSET_ZMAN, "Shkia"));
        zmanim.add(new ZmanListEntry(zmanimNames.getTzaitHacochavimString(), null, ROUND_LATER, TZET_HAKOKHAVIM_ZMAN, "TzeitHacochavim"));
        zmanim.add(new ZmanListEntry(zmanimNames.getTzaitHacochavimString() + " " + zmanimNames.getLChumraString(), null, ROUND_LATER, TZET_HAKOKHAVIM_LCHUMRA_ZMAN, "TzeitHacochavimLChumra"));
        zmanim.add(new ZmanListEntry(zmanimNames.getTzaitString() + getShabbatAndOrChag(isZmanimInHebrew, isZmanimAmericanized, new JewishDateInfo(false)) + zmanimNames.getEndsString(), null, ROUND_LATER, SHABBAT_CHAG_ENDS_ZMAN, "ShabbatEnd"));
        zmanim.add(new ZmanListEntry(zmanimNames.getRTString() + zmanimNames.getRTType(false), null, ROUND_LATER, RABBENU_TAM_ZMAN, "RT"));
        zmanim.add(new ZmanListEntry(zmanimNames.getChatzotLaylaString(), null, ROUND_LATER, CHATZOT_LAYLA_ZMAN, "NightChatzot"));
        return zmanim;
    }
}
