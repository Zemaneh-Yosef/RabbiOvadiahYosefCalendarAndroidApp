package com.ej.rovadiahyosefcalendar.activities.ui.zmanim;

import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sSettingsPreferences;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sSharedPreferences;
import static com.ej.rovadiahyosefcalendar.classes.ZmanimFactory.addZmanim;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.classes.DailyEntriesBuilder;
import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo;
import com.ej.rovadiahyosefcalendar.classes.MakamJCal;
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntry;
import com.kosherjava.zmanim.hebrewcalendar.HebrewDateFormatter;
import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar;
import com.kosherjava.zmanim.hebrewcalendar.TefilaRules;

import org.json.JSONArray;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Calculates everything the weekly view shows, without touching the screen, so it can run on a background thread. The calendar and
 * date info given are moved through the week: give it copies of the shared ones.
 */
final class WeekBuilder {

    private WeekBuilder() {}

    /** One line of a day's list. The arrow of the next upcoming zman is added when the line is drawn: it moves during the day. */
    static final class Row {
        final String text;
        @Nullable final Instant time;

        Row(String text, @Nullable Instant time) {
            this.text = text;
            this.time = time;
        }

        @NonNull
        @Override
        public String toString() {
            return text;
        }
    }

    static final class Day {
        LocalDate date;
        final List<Row> zmanim = new ArrayList<>();
        String announcements;//E.G. "Succot, Yom Kippur, etc."
        String jewishDayOfWeek;//E.G. "יום ראשון"
        String jewishDayOfMonth;//E.G. "א"
        String dayOfWeek;//E.G. "Sun"
    }

    static final class Week {
        LocalDate sunday;
        final List<Day> days = new ArrayList<>();
        String monthYear;//E.G. "June 2021 - 2022"
        String hebrewMonthYear;//E.G. "Sivan 5781 - 5782"
        String parsha;
        String haftarah;
    }

    /**
     * @param cancelled asked before each day, to stop when the week is not needed anymore
     * @return the week (Sunday to Shabbat) of the date, or null if it was cancelled
     */
    @Nullable
    static Week build(Context context, ROZmanimCalendar calendar, JewishDateInfo dateInfo, LocalDate dateShown, JSONArray makamNames,
                      BooleanSupplier cancelled) {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        boolean hebrew = Utils.isLocaleHebrew(context);
        HebrewDateFormatter formatter = new HebrewDateFormatter();
        formatter.setHebrewFormat(hebrew);
        HebrewDateFormatter dayFormatter = new HebrewDateFormatter();
        dayFormatter.setUseGershGershayim(false);

        Week week = new Week();
        week.sunday = dateShown.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        LocalDate shabbat = week.sunday.plusDays(6);
        calendar.setLocalDate(week.sunday);
        dateInfo.setLocalDate(week.sunday);
        String hebrewMonth = hebrewMonth(formatter, dateInfo);
        String hebrewYear = hebrewYear(formatter, dateInfo, hebrew);

        for (int i = 0; i < 7; i++) {
            if (cancelled.getAsBoolean()) {
                return null;
            }
            LocalDate date = week.sunday.plusDays(i);
            calendar.setLocalDate(date);
            dateInfo.setLocalDate(date);
            Day day = new Day();
            day.date = date;
            StringBuilder announcements = new StringBuilder();
            addRows(context, calendar, dateInfo, day.zmanim, announcements);
            announcements.append(announcements(context, calendar, dateInfo, makamNames));
            if (announcements.length() > 0 && announcements.charAt(announcements.length() - 1) == '\n') {
                announcements.deleteCharAt(announcements.length() - 1);
            }
            day.announcements = announcements.toString();
            day.jewishDayOfWeek = dateInfo.getJewishDayOfWeek();
            day.jewishDayOfMonth = dayFormatter.formatHebrewNumber(dateInfo.getJewishCalendar().getJewishDayOfMonth());
            day.dayOfWeek = date.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale);
            week.days.add(day);
        }

        // the date info is on Shabbat now
        String month = week.sunday.getMonth().getDisplayName(TextStyle.FULL, locale);
        String lastMonth = shabbat.getMonth().getDisplayName(TextStyle.FULL, locale);
        if (!month.equals(lastMonth)) {
            month += " - " + lastMonth;
        }
        String year = String.valueOf(week.sunday.getYear());
        if (week.sunday.getYear() != shabbat.getYear()) {
            year += " / " + shabbat.getYear();
        }
        String lastHebrewMonth = hebrewMonth(formatter, dateInfo);
        if (!hebrewMonth.equals(lastHebrewMonth)) {
            hebrewMonth += " - " + lastHebrewMonth;
        }
        String lastHebrewYear = hebrewYear(formatter, dateInfo, hebrew);
        if (!hebrewYear.equals(lastHebrewYear)) {
            hebrewYear += " / " + lastHebrewYear;
        }
        week.monthYear = month + " " + year;
        week.hebrewMonthYear = hebrewMonth + " " + hebrewYear;
        week.parsha = dateInfo.getThisWeeksParsha();
        week.haftarah = dateInfo.getThisWeeksHaftarah().toString();
        return week;
    }

    private static String hebrewMonth(HebrewDateFormatter formatter, JewishDateInfo dateInfo) {
        return formatter.formatMonth(dateInfo.getJewishCalendar())
                .replace("Tishrei", "Tishri")
                .replace("Teves", "Tevet");
    }

    private static String hebrewYear(HebrewDateFormatter formatter, JewishDateInfo dateInfo, boolean hebrew) {
        int year = dateInfo.getJewishCalendar().getJewishYear();
        return hebrew ? formatter.formatHebrewNumber(year) : String.valueOf(year);
    }

    /** Adds the day's zmanim to its list, except the noteworthy ones (e.g. candle lighting), which go first in the announcements. */
    private static void addRows(Context context, ROZmanimCalendar calendar, JewishDateInfo dateInfo, List<Row> rows, StringBuilder announcements) {
        List<ZmanListEntry> zmanim = new ArrayList<>();
        addZmanim(zmanim, true, sSettingsPreferences, sSharedPreferences, calendar, dateInfo, true);
        ZoneId zone = calendar.getGeoLocation().getZoneId();
        boolean zmanimInHebrew = sSharedPreferences.getBoolean("isZmanimInHebrew", false);
        boolean timeFirst = zmanimInHebrew && !Utils.isLocaleHebrew(context);
        for (ZmanListEntry zman : zmanim) {
            String time = zman.getZman() == null ? "XX:XX" : Utils.formatZmanTime(context, zman, zone);
            if (zman.isNoteworthyZman()) {
                String title = zman.getTitle().replaceAll("\\(.*\\)", "").trim();
                announcements.append(timeFirst ? time + " :" + title : title + ": " + time).append("\n");
                continue;
            }
            String title = zmanimInHebrew
                    ? zman.getTitle().replace("סוף זמן ", "")
                    : zman.getTitle().replace("Earliest ", "").replace("Sof Zeman ", "").replace("Latest ", "");
            title = title.replace("(", "").replace(")", "");
            rows.add(new Row(timeFirst ? time + " :" + title : title + ": " + time, zman.getZman()));
        }
    }

    private static String announcements(Context context, ROZmanimCalendar calendar, JewishDateInfo dateInfo, JSONArray makamNames) {
        StringBuilder announcements = new StringBuilder();

        String day = dateInfo.getSpecialDay(true);
        if (!day.isEmpty()) {
            announcements.append(day.replace("/ ", "\n")).append("\n");
        }

        if (dateInfo.isEruvTavshilimMadeToday()) {
            announcements.append(context.getString(R.string.eruv_tavshilin)).append("\n");
        }

        if (dateInfo.isPurimMeshulash()) {
            announcements.append(context.getString(R.string.no_tachanun_in_yerushalayim)).append("\n");
        }

        if (sSettingsPreferences.getBoolean("showShabbatMevarchim", true)) {
            if (dateInfo.getJewishCalendar().isShabbosMevorchim()) {
                announcements.append("שבת מברכים").append("\n");
            }
        }

        String isOKToListenToMusic = dateInfo.isOKToListenToMusic();
        if (!isOKToListenToMusic.isEmpty()) {
            announcements.append(isOKToListenToMusic).append("\n");
        }

        String ulChaparatPesha = dateInfo.getIsUlChaparatPeshaSaid();
        if (!ulChaparatPesha.isEmpty()) {
            announcements.append(ulChaparatPesha).append("\n");
        }

        String hallel = dateInfo.getHallelOrChatziHallel();
        if (!hallel.isEmpty()) {
            announcements.append(hallel).append("\n");
        }

        TefilaRules tefilaRules = new TefilaRules();

        if (tefilaRules.isMashivHaruachEndDate(dateInfo.getJewishCalendar())) {
            announcements.append("מוריד הטל/ברכנו").append("\n");
        }

        if (tefilaRules.isMashivHaruachStartDate(dateInfo.getJewishCalendar())) {
            announcements.append("משיב הרוח").append("\n");
        }

        if (tefilaRules.isVeseinTalUmatarStartDate(dateInfo.getJewishCalendar())) {
            announcements.append("ברך עלינו").append("\n");
        }

        String tachanun = dateInfo.getIsTachanunSaid();
        if (!tachanun.equals(context.getString(R.string.there_is_tachanun_today))) {
            announcements.append(tachanun).append("\n");
        }

        String birchatLevana = dateInfo.getBirchatLevana(calendar.getGeoLocation().getZoneId());
        if (!birchatLevana.isEmpty() && !birchatLevana.contains("until") && !birchatLevana.contains("עד")) {
            announcements.append(birchatLevana).append("\n");
        }

        if (dateInfo.getJewishCalendar().isBirkasHachamah()) {
            announcements.append(context.getString(R.string.birchat_hachamah_is_said_today)).append("\n");
        }

        if (dateInfo.tomorrow().getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY
                && dateInfo.tomorrow().getJewishCalendar().getYomTovIndex() == JewishCalendar.EREV_PESACH) {
            announcements.append(context.getString(R.string.burn_your_ametz_today)).append("\n");
        }

        String tekufaOpinions = sSettingsPreferences.getString("TekufaOpinions", "1");
        List<ZmanListEntry> tekufa = new ArrayList<>();
        switch (tekufaOpinions) {
            case "1":
                DailyEntriesBuilder.addTekufaTime(context, calendar, dateInfo, tekufa, true, sSettingsPreferences.getBoolean("LuachAmudeiHoraah", false));
                break;
            case "2":
                DailyEntriesBuilder.addTekufaTime(context, calendar, dateInfo, tekufa, true, false);
                break;
            case "3":
                DailyEntriesBuilder.addTekufaTime(context, calendar, dateInfo, tekufa, true, true);
                break;
            default:// 4
                DailyEntriesBuilder.addTekufaTime(context, calendar, dateInfo, tekufa, true, true);
                DailyEntriesBuilder.addTekufaTime(context, calendar, dateInfo, tekufa, true, false);
                break;
        }
        if (!tekufa.isEmpty()) {
            for (ZmanListEntry tekufaEntry : tekufa) {
                announcements.append(tekufaEntry.getTitle()).append("\n");
            }
        }

        try {
            Map<String, List<MakamJCal.Makam>> makamData = MakamJCal.Companion.getMakamData(dateInfo.getJewishCalendar());
            if (makamData.containsKey("GABRIEL A SHREM 1964 SUHV")) {
                List<MakamJCal.Makam> makamObj = makamData.get("GABRIEL A SHREM 1964 SUHV");
                StringBuilder makamText = new StringBuilder(context.getString(R.string.makam));
                if (makamObj != null) {
                    for (int i = 0; i < makamObj.size(); i++) {
                        makamText.append(makamNames.get(makamObj.get(i).ordinal())).append(" ");
                    }
                }

                announcements.append(makamText).append("\n");
            } else if (makamData.containsKey("ADES: 24793")) {
                List<MakamJCal.Makam> makamObj = makamData.get("ADES: 24793");
                StringBuilder makamText = new StringBuilder(context.getString(R.string.makam));
                if (makamObj != null) {
                    for (int i = 0; i < makamObj.size(); i++) {
                        makamText.append(makamNames.get(makamObj.get(i).ordinal())).append(" ");
                    }
                }

                announcements.append(makamText.toString().trim()).append("\n");
            } else if (makamData.containsKey("Eliahou Yaaqob DWECK-KESAR")) {
                List<MakamJCal.Makam> makamObj = makamData.get("Eliahou Yaaqob DWECK-KESAR");
                StringBuilder makamText = new StringBuilder(context.getString(R.string.makam));
                if (makamObj != null) {
                    for (int i = 0; i < makamObj.size(); i++) {
                        makamText.append(makamNames.get(makamObj.get(i).ordinal())).append(" ");
                    }
                }

                announcements.append(makamText.toString().trim()).append("\n");
            }
        } catch (org.json.JSONException e) {
            e.printStackTrace();
        }
        if (announcements.length() > 0 && announcements.charAt(announcements.length() - 1) == '\n') {
            announcements.deleteCharAt(announcements.length() - 1);
        }
        return announcements.toString();
    }
}
