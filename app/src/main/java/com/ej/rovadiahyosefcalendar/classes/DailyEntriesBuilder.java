package com.ej.rovadiahyosefcalendar.classes;

import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sCurrentDateShown;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sElevation;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sJewishDateInfo;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sROZmanimCalendar;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sSettingsPreferences;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sSharedPreferences;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.BIRCHAT_HALEVANA;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.BIRKAT_HACHAMAH;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.BURN_CHAMETZ;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.DAY_OF_OMER;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.DST;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.ELEVATION_VALUE;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.ERUV_TAVSHILIN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.HALLEL_OR_CHATZI_HALLEL;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.LEAP_YEAR;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.MOON_STATUS;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.MUSIC;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.NINE_DAYS;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.PURIM_MESHULASH;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SEASONAL_PRAYER_CHANGES;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SHAAH_ZMANIT_GRA;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SHAAH_ZMANIT_MGA;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SHABBAT_MEVARCHIM;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SHEVUA_SHECHAL_BO;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SHMITA_YEAR;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.SPECIAL_DAY;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.TACHANUN;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.TEKUFA_LENGTH;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.TEKUFA_TIME;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.THREE_WEEKS;
import static com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType.ULCHAPARAT_PESHA;
import static com.ej.rovadiahyosefcalendar.classes.ZmanimFactory.addZmanim;

import android.content.Context;

import androidx.annotation.NonNull;

import com.ej.rovadiahyosefcalendar.R;
import com.kosherjava.zmanim.hebrewcalendar.HebrewDateFormatter;
import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar;
import com.kosherjava.zmanim.hebrewcalendar.TefilaRules;


import java.time.Duration;
import java.util.Locale;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.zone.ZoneOffsetTransition;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Builds the list of entries shown for the current day (sROZmanimCalendar / sJewishDateInfo): the info rows
 * (Tachanun, Birchat Halevana, seasonal prayer changes, etc.) and the zmanim themselves. Phones show the whole list
 * in the zmanim tab, while wide screens split it between the sidebar ({@link #infoOnly(List)}) and the zmanim tab
 * ({@link #timesOnly(List)}).
 */
public class DailyEntriesBuilder {

    private DailyEntriesBuilder() {}

    public static List<ZmanListEntry> build(Context context, boolean add66MisheyakirZman) {
        return build(context, sROZmanimCalendar, sJewishDateInfo, sCurrentDateShown, add66MisheyakirZman);
    }

    /**
     * The same from the calendar and date info given. Neither is changed, so with copies of the shared ones this can run on a
     * background thread while the screen moves the shared ones to another date.
     */
    public static List<ZmanListEntry> build(Context context, ROZmanimCalendar calendar, JewishDateInfo dateInfo, LocalDate dateShown,
                                            boolean add66MisheyakirZman) {
        List<ZmanListEntry> zmanim = new ArrayList<>();

        if (sSettingsPreferences.getBoolean("showShabbatMevarchim", false)) {
            if (dateInfo.getJewishCalendar().isShabbosMevorchim()) {
                zmanim.add(new ZmanListEntry("שבת מברכים", SHABBAT_MEVARCHIM));
            }
        }

        String day = dateInfo.getSpecialDay(false);
        if (!day.isEmpty()) {
            zmanim.add(new ZmanListEntry(day, SPECIAL_DAY));
        }

        if (dateInfo.isEruvTavshilimMadeToday()) {
            zmanim.add(new ZmanListEntry(context.getString(R.string.eruv_tavshilin), ERUV_TAVSHILIN));
        }

        String dayOfOmer = dateInfo.addDayOfOmer("");
        if (!dayOfOmer.isEmpty()) {
            zmanim.add(new ZmanListEntry(dayOfOmer, DAY_OF_OMER));
        }

        if (dateInfo.getJewishCalendar().isRoshHashana() && dateInfo.isShmitaYear()) {
            zmanim.add(new ZmanListEntry(context.getString(R.string.this_year_is_a_shmita_year), SHMITA_YEAR));
        }

        if (dateInfo.is3Weeks()) {
            if (dateInfo.is9Days()) {
                if (dateInfo.isShevuahShechalBo()) {
                    zmanim.add(new ZmanListEntry(context.getString(R.string.shevuah_shechal_bo), SHEVUA_SHECHAL_BO));
                } else {
                    zmanim.add(new ZmanListEntry(context.getString(R.string.nine_days), NINE_DAYS));
                }
            } else {
                zmanim.add(new ZmanListEntry(context.getString(R.string.three_weeks), THREE_WEEKS));
            }
        }

        String isOKToListenToMusic = dateInfo.isOKToListenToMusic();
        if (!isOKToListenToMusic.isEmpty()) {
            zmanim.add(new ZmanListEntry(isOKToListenToMusic, MUSIC));
        }

        String hallel = dateInfo.getHallelOrChatziHallel();
        if (!hallel.isEmpty()) {
            zmanim.add(new ZmanListEntry(hallel, HALLEL_OR_CHATZI_HALLEL));
        }

        String ulChaparatPesha = dateInfo.getIsUlChaparatPeshaSaid();
        if (!ulChaparatPesha.isEmpty()) {
            zmanim.add(new ZmanListEntry(ulChaparatPesha, ULCHAPARAT_PESHA));
        }

        zmanim.add(new ZmanListEntry(dateInfo.getIsTachanunSaid(), TACHANUN));

        if (dateInfo.isPurimMeshulash()) {
            zmanim.add(new ZmanListEntry(context.getString(R.string.no_tachanun_in_yerushalayim), PURIM_MESHULASH));
        }

        String birchatLevana = dateInfo.getBirchatLevana(calendar.getGeoLocation().getZoneId());
        if (!birchatLevana.isEmpty()) {
            zmanim.add(new ZmanListEntry(birchatLevana, BIRCHAT_HALEVANA));

            ZoneId zone = calendar.getGeoLocation().getZoneId();
            Instant nightStart = calendar.getTzeit();
            if (nightStart == null) {
                nightStart = calendar.getSunset();
            }
            if (nightStart == null) {// no sunset at this latitude
                nightStart = dateShown.atTime(18, 0).atZone(zone).toInstant();
            }
            ROZmanimCalendar tomorrow = calendar.getCopy();
            tomorrow.setLocalDate(dateShown.plusDays(1));
            Instant dawn = tomorrow.getAlotHashachar();
            if (dawn == null || !dawn.isAfter(nightStart)) {
                dawn = nightStart.plus(12, ChronoUnit.HOURS);
            }
            String moonSummary = Utils.getMoonSummary(context, calendar.getGeoLocation(), nightStart, dawn);
            if (!moonSummary.isEmpty()) {
                zmanim.add(new ZmanListEntry(moonSummary, MOON_STATUS));
            }
        }

        if (dateInfo.getJewishCalendar().isBirkasHachamah()) {
            zmanim.add(new ZmanListEntry(context.getString(R.string.birchat_hachamah_is_said_today), BIRKAT_HACHAMAH));
        }

        if (dateInfo.tomorrow().getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY
                && dateInfo.tomorrow().getJewishCalendar().getYomTovIndex() == JewishCalendar.EREV_PESACH) {
            zmanim.add(new ZmanListEntry(context.getString(R.string.burn_your_ametz_today), BURN_CHAMETZ));
        }

        String tekufaOpinions = sSettingsPreferences.getString("TekufaOpinions", "1");
        switch (tekufaOpinions) {
            case "1":
                addTekufaTime(context, calendar, dateInfo, zmanim, false, sSettingsPreferences.getBoolean("LuachAmudeiHoraah", false));
                break;
            case "2":
                addTekufaTime(context, calendar, dateInfo, zmanim, false, false);
                break;
            case "3":
                addTekufaTime(context, calendar, dateInfo, zmanim, false, true);
                break;
            default:// 4
                addTekufaTime(context, calendar, dateInfo, zmanim, false, true);
                addTekufaTime(context, calendar, dateInfo, zmanim, false, false);
                break;
        }
        addTekufaLength(context, calendar, dateInfo, zmanim, tekufaOpinions, sSettingsPreferences.getBoolean("LuachAmudeiHoraah", false));

        addZmanim(zmanim, false, sSettingsPreferences, sSharedPreferences, calendar, dateInfo, add66MisheyakirZman);

        zmanim.add(new ZmanListEntry(getSeasonalPrayerChanges(dateInfo), SEASONAL_PRAYER_CHANGES));

        zmanim.add(new ZmanListEntry(context.getString(R.string.shaah_zmanit_gr_a) + " " + formatDuration(calendar.getShaahZmanisGRA()), SHAAH_ZMANIT_GRA));
        zmanim.add(new ZmanListEntry(context.getString(R.string.mg_a)
                + " (" + context.getString(calendar.isUseAmudehHoraah() ? R.string.amudei_horaah : R.string.ohr_hachaim) + ") "
                + formatDuration(calendar.getShaahZmanis72MinutesZmanis()), SHAAH_ZMANIT_MGA));

        if (sSettingsPreferences.getBoolean("ShowLeapYear", false)) {
            zmanim.add(new ZmanListEntry(dateInfo.isJewishLeapYear(), LEAP_YEAR));
        }

        if (sSettingsPreferences.getBoolean("ShowDST", false)) {
            zmanim.add(new ZmanListEntry(getDSTStatus(context, calendar), DST));
        }

        if (sSettingsPreferences.getBoolean("ShowShmitaYear", false)) {
            switch (dateInfo.getYearOfShmitaCycle()) {
                case 1:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.first_year_of_shmita), SHMITA_YEAR));
                    break;
                case 2:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.second_year_of_shmita), SHMITA_YEAR));
                    break;
                case 3:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.third_year_of_shmita), SHMITA_YEAR));
                    break;
                case 4:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.fourth_year_of_shmita), SHMITA_YEAR));
                    break;
                case 5:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.fifth_year_of_shmita), SHMITA_YEAR));
                    break;
                case 6:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.sixth_year_of_shmita), SHMITA_YEAR));
                    break;
                default:
                    zmanim.add(new ZmanListEntry(context.getString(R.string.this_year_is_a_shmita_year), SHMITA_YEAR));
                    break;
            }
        }

        if (sSettingsPreferences.getBoolean("ShowElevation", false)) {
            zmanim.add(new ZmanListEntry(context.getString(R.string.elevation) + " " + sElevation + " " + context.getString(R.string.meters), ELEVATION_VALUE));
        }

        return zmanim;
    }

    /**
     * @return the zmanim and the seasonal hours (shown under the zmanim, like the website's "Seasonal Hour" card)
     */
    public static List<ZmanListEntry> timesOnly(List<ZmanListEntry> entries) {
        List<ZmanListEntry> times = new ArrayList<>();
        for (ZmanListEntry entry : entries) {
            if (isTimeEntry(entry)) {
                times.add(entry);
            }
        }
        return times;
    }

    /**
     * @return everything that is not a zman or a seasonal hour (Tachanun, Birchat Halevana, prayer changes, etc.), in order
     */
    public static List<ZmanListEntry> infoOnly(List<ZmanListEntry> entries) {
        List<ZmanListEntry> info = new ArrayList<>();
        for (ZmanListEntry entry : entries) {
            if (!isTimeEntry(entry)) {
                info.add(entry);
            }
        }
        return info;
    }

    private static boolean isTimeEntry(ZmanListEntry entry) {
        return entry.isZman()
                || entry.getZmanListEntryType() == SHAAH_ZMANIT_GRA
                || entry.getZmanListEntryType() == SHAAH_ZMANIT_MGA;
    }

    @NonNull
    private static String getDSTStatus(Context context, ROZmanimCalendar calendar) {
        ZoneId zoneId = calendar.getGeoLocation().getZoneId();
        LocalDate currentDate = calendar.getLocalDate();

        // atStartOfDay() safely handles edge cases where 00:00 is skipped due to a DST gap
        ZonedDateTime startOfDay = currentDate.atStartOfDay(zoneId);
        ZonedDateTime endOfDay = startOfDay.plusDays(1);

        boolean isDSTAtStartOfDay = zoneId.getRules().isDaylightSavings(startOfDay.toInstant());

        String dstStatus = isDSTAtStartOfDay
                ? context.getString(R.string.daylight_savings_time_is_on)
                : context.getString(R.string.daylight_savings_time_is_off);

        // Find the next transition starting from just before the start of the day
        ZoneOffsetTransition transition = zoneId.getRules().nextTransition(startOfDay.toInstant().minusNanos(1));

        // If a transition exists and occurs before the next day begins, it happens today
        if (transition != null && transition.getInstant().isBefore(endOfDay.toInstant())) {
            String transitionTime = DateTimeFormatter
                    .ofPattern(Utils.dateFormatPattern(context, sSettingsPreferences.getBoolean("ShowSeconds", false)))
                    .withZone(zoneId)
                    .format(transition.getInstant());

            String transitionText = Utils.isLocaleHebrew(context) ? " ב " : " at ";

            // Update the base string to reflect the transition
            dstStatus = (isDSTAtStartOfDay
                    ? context.getString(R.string.daylight_savings_time_is_off)
                    : context.getString(R.string.daylight_savings_time_is_on))
                    + transitionText + transitionTime;
        }

        return dstStatus;
    }

    @NonNull
    private static String getSeasonalPrayerChanges(JewishDateInfo dateInfo) {
        TefilaRules rules = new TefilaRules();
        if (rules.isMashivHaruachEndDate(dateInfo.getJewishCalendar())) {
            return "במוסף מוריד הטל / ברכנו";
        }
        if (rules.isMashivHaruachStartDate(dateInfo.getJewishCalendar())) {
            return "במוסף משיב הרוח / ברכנו";
        }
        if (rules.isVeseinTalUmatarStartDate(dateInfo.tomorrow().getJewishCalendar())) {
            return "בערבית משיב הרוח / ברך עלינו";
        }
        return dateInfo.getIsMashivHaruchOrMoridHatalSaid()
                + " / " +
                dateInfo.getIsBarcheinuOrBarechAleinuSaid();
    }

    /**
     * True if the tekufa (checked via the given accessor) falls on the same calendar day as
     * zmanimCalendarCopy's current date. Tekufa can land a day earlier than expected, so callers
     * should have already advanced the copy by one day before checking, per the existing pattern.
     */
    private static boolean isTekufaToday(ROZmanimCalendar zmanimCalendarCopy, Instant tekufaDate) {
        if (tekufaDate == null) return false;
        LocalDate localDate = zmanimCalendarCopy.getLocalDate();
        LocalDate localDate2 = tekufaDate.atZone(zmanimCalendarCopy.getGeoLocation().getZoneId()).toLocalDate();
        return localDate.equals(localDate2);
    }

    /**
     * Adds the time for the Tekufa/Season Change to the list passed in as a string.
     * @param list the list of ZmanListEntry to add to
     * @param shortStyle if the tekufa should be added as "Tekufa Nissan : 4:30" or "Tekufa Nissan is today at 4:30"
     * @param amudeiHoraah method JewishCalendar::getTekufaAsDate or JewishCalendar::getAmudeiHoraahTekufaAsDate
     */
    public static void addTekufaTime(Context context, ROZmanimCalendar calendar, JewishDateInfo dateInfo, List<ZmanListEntry> list, boolean shortStyle, boolean amudeiHoraah) {
        DateTimeFormatter noSecondDateFormat = DateTimeFormatter.ofPattern(Utils.dateFormatPattern(context,false))
                .withLocale(context
                        .getResources()
                        .getConfiguration()
                        .getLocales()
                        .get(0))
                .withZone(calendar.getGeoLocation().getZoneId());
        ROZmanimCalendar zmanimCalendarCopy = calendar.getCopy();
        JewishDateInfo jewishDateInfoCopy = dateInfo.getCopy();

        // Check tomorrow first (tekufa can land a day earlier than expected), then today.
        for (int dayOffset : new int[]{1, 0}) {
            zmanimCalendarCopy.setLocalDate(zmanimCalendarCopy.getLocalDate().plusDays(dayOffset));
            jewishDateInfoCopy.setLocalDate(zmanimCalendarCopy.getLocalDate());
            zmanimCalendarCopy.setLocalDate(zmanimCalendarCopy.getLocalDate().plusDays(-dayOffset));

            JewishCalendarWithExtraMethods jc = jewishDateInfoCopy.getJewishCalendar();
            if (jc.getTekufaAsInstant(amudeiHoraah) == null) continue;

            Instant tekufaDate = jc.getTekufaAsInstant(amudeiHoraah);
            if (!isTekufaToday(zmanimCalendarCopy, tekufaDate)) continue;

            HebrewDateFormatter hebrewDateFormatter = new HebrewDateFormatter();
            hebrewDateFormatter.setHebrewFormat(Utils.isLocaleHebrew(context));

            String label = hebrewDateFormatter.formatTekufaName(jc) + (shortStyle ? " : " : " היום בשעה ") + noSecondDateFormat.format(tekufaDate);
            String labelEn = hebrewDateFormatter.formatTekufaName(jc)
                    .replace("Tekufas", "Tekufa")
                    .replace("Tishrei", "Tishri")
                    .replace("Teves", "Tevet")
                    + (shortStyle ? " : " : " is today at ") + noSecondDateFormat.format(tekufaDate);
            list.add(new ZmanListEntry(Utils.isLocaleHebrew(context) ? label : labelEn, TEKUFA_TIME));
        }
    }

    private static void addTekufaLength(Context context, ROZmanimCalendar calendar, JewishDateInfo dateInfo, List<ZmanListEntry> zmanim, String opinion, boolean amudeiHoraah) {
        DateTimeFormatter noSecondDateFormat = DateTimeFormatter.ofPattern(Utils.dateFormatPattern(context,false))
                .withLocale(context
                        .getResources()
                        .getConfiguration()
                        .getLocales()
                        .get(0))
                .withZone(calendar.getGeoLocation().getZoneId());

        Instant tekufa = findTodayTekufaDate(calendar, dateInfo, false);
        Instant aHTekufa = findTodayTekufaDate(calendar, dateInfo, true);

        if (tekufa == null || aHTekufa == null) return;

        Duration HALF_HOUR = Duration.ofMinutes(30);
        Instant start, end;
        switch (opinion) {
            case "1":
                Instant base = amudeiHoraah ? aHTekufa : tekufa;
                start = base.minus(HALF_HOUR);
                end = base.plus(HALF_HOUR);
                break;
            case "2":
                start = tekufa.minus(HALF_HOUR);
                end = tekufa.plus(HALF_HOUR);
                break;
            case "3":
                start = aHTekufa.minus(HALF_HOUR);
                end = aHTekufa.plus(HALF_HOUR);
                break;
            default:// 4
                start = aHTekufa.minus(HALF_HOUR);
                end = tekufa.plus(HALF_HOUR);
                break;
        }

        String startText = noSecondDateFormat.format(start);
        String endText = noSecondDateFormat.format(end);
        String range = Utils.isLocaleHebrew(context) ? endText + " - " + startText : startText + " - " + endText;
        zmanim.add(new ZmanListEntry(context.getString(R.string.tekufa_length) + range, TEKUFA_LENGTH));
    }

    /** Same tomorrow-then-today walk as addTekufaTimeUnified, but returns the Date instead of appending a ZmanListEntry. */
    private static Instant findTodayTekufaDate(ROZmanimCalendar calendar, JewishDateInfo dateInfo, boolean amudeiHoraah) {
        ROZmanimCalendar zmanimCalendarCopy = calendar.getCopy();
        JewishDateInfo jewishDateInfoCopy = dateInfo.getCopy();

        for (int dayOffset : new int[]{1, 0}) {
            zmanimCalendarCopy.setLocalDate(zmanimCalendarCopy.getLocalDate().plusDays(dayOffset));
            jewishDateInfoCopy.setLocalDate(zmanimCalendarCopy.getLocalDate());
            zmanimCalendarCopy.setLocalDate(zmanimCalendarCopy.getLocalDate().plusDays(-dayOffset));

            JewishCalendarWithExtraMethods jc = jewishDateInfoCopy.getJewishCalendar();
            if (jc.getTekufaAsInstant(amudeiHoraah) == null) continue;

            Instant tekufaDate = jc.getTekufaAsInstant(amudeiHoraah);
            if (isTekufaToday(zmanimCalendarCopy, tekufaDate)) return tekufaDate;
        }
        return null;
    }

    /**
     * A duration as "H:MM:SS" (KosherJava's SEXAGESIMAL_SECONDS_FORMAT). Not ZmanimFormatter.format(Duration): it calls
     * Duration.toSeconds(), which Android only has from 12 (API 31), and crashed the app on Android 8 to 11.
     */
    private static String formatDuration(Duration duration) {
        Duration d = duration == null ? Duration.ZERO : duration;
        long seconds = d.abs().getSeconds();
        return String.format(Locale.getDefault(), "%s%d:%02d:%02d", d.isNegative() ? "-" : "", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
}
