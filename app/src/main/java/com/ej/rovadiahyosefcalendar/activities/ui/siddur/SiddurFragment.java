package com.ej.rovadiahyosefcalendar.activities.ui.siddur;

import static android.content.Context.MODE_PRIVATE;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.materialToolbar;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sCurrentDateShown;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sJewishDateInfo;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sROZmanimCalendar;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sSettingsPreferences;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.activities.AllTehillimActivity;
import com.ej.rovadiahyosefcalendar.activities.JerusalemDirectionMapsActivity;
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity;
import com.ej.rovadiahyosefcalendar.activities.SiddurViewActivity;
import com.ej.rovadiahyosefcalendar.classes.HideOnScrollDateBar;
import com.ej.rovadiahyosefcalendar.classes.CustomPreferenceView;
import com.ej.rovadiahyosefcalendar.classes.HebrewDayMonthYearPickerDialog;
import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo;
import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar;
import com.ej.rovadiahyosefcalendar.classes.SecondTreatment;
import com.ej.rovadiahyosefcalendar.classes.SiddurMaker;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.ej.rovadiahyosefcalendar.databinding.FragmentSiddurBinding;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.kosherjava.zmanim.hebrewcalendar.Daf;
import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar;
import com.kosherjava.zmanim.hebrewcalendar.JewishDate;
import com.kosherjava.zmanim.hebrewcalendar.TefilaRules;
import com.kosherjava.zmanim.hebrewcalendar.YomiCalculator;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

public class SiddurFragment extends Fragment {

    private FragmentSiddurBinding binding;
    @Nullable
    private Context mContext;
    @Nullable
    private FragmentActivity mActivity;
    private static LinearLayout dateButtons;
    private Button mCalendarButton;
    private static boolean showAllPrayers = false;

    public SiddurFragment() {}

    public static SiddurFragment newInstance(String data) {
        SiddurFragment fragment = new SiddurFragment();
        Bundle args = new Bundle();
        args.putString("key", data);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        mContext = context;
        mActivity = requireActivity();
    }

    @NonNull
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentSiddurBinding.inflate(inflater, container, false);
        View root = binding.getRoot();
        if (mActivity != null) {
            EdgeToEdge.enable(mActivity);
        }
        return root;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        updateView();
        setupButtons();
    }

    public void updateView() {
        getChildFragmentManager()
                .beginTransaction()
                .replace(R.id.siddur_preferences_container, new SiddurPreferenceFragment())
                .commitNow();
    }

    @Override
    public void onDetach() {
        super.onDetach();
        mContext = null;
        mActivity = null;
    }

    public static class SiddurPreferenceFragment extends PreferenceFragmentCompat {

        @Nullable
        private Context mContext;
        @Nullable
        private FragmentActivity mActivity;
        private ROZmanimCalendar currentZmanimCalendar;
        private JewishDateInfo currentJewishDateInfo;
        private static final List<String> masechtosBavli = Arrays.asList(
                "ברכות",
                "שבת",
                "עירובין",
                "פסחים",
                "שקלים",
                "יומא",
                "סוכה",
                "ביצה",
                "ראש השנה",
                "תענית",
                "מגילה",
                "מועד קטן",
                "חגיגה",
                "יבמות",
                "כתובות",
                "נדרים",
                "נזיר",
                "סוטה",
                "גיטין",
                "קידושין",
                "בבא קמא",
                "בבא מציעא",
                "בבא בתרא",
                "סנהדרין",
                "מכות",
                "שבועות",
                "עבודה זרה",
                "הוריות",
                "זבחים",
                "מנחות",
                "חולין",
                "בכורות",
                "ערכין",
                "תמורה",
                "כריתות",
                "מעילה",
                "קינים",
                "תמיד",
                "מידות",
                "נדה");
        private String[] selectedMasechtot;
        private String[] selectedShaloshItems;
        private boolean isNightTikkunChatzot = true;
        private boolean isAfterSunset = false;
        private boolean isArvitAfterPlagBeforeSunset = false;
        private boolean isMinchaAfterSunsetBeforeTzeit = false;

        @Override
        public void onAttach(@NonNull Context context) {
            super.onAttach(context);
            mContext = context;
            mActivity = requireActivity();
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.siddur_preference_screen, rootKey);
            initView();
        }

        @Override
        public void onResume() {
            super.onResume();
            initView();
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            // The date bar belongs to SiddurFragment's layout, which holds this list
            View parentView = getParentFragment() != null ? getParentFragment().getView() : null;
            View dateBar = parentView != null ? parentView.findViewById(R.id.date_buttons) : null;
            if (dateBar != null) {
                HideOnScrollDateBar.of(dateBar).follow(getListView());
            }
        }

        /** The list's own bottom padding, before room was made for the date bar; -1 until the list has been seen */
        private int mListBottomPadding = -1;

        /**
         * The date bar floats over the bottom of the list while it shows: leave room under the last prayer so it can scroll out
         * from under the bar. The list does not exist yet on the first call, from onCreatePreferences; onResume calls again.
         */
        private void padListForDateBar(boolean dateBarShown) {
            RecyclerView list = getListView();
            if (list == null) return;
            if (mListBottomPadding < 0) {
                mListBottomPadding = list.getPaddingBottom();
            }
            int bottom = mListBottomPadding + (dateBarShown ? getResources().getDimensionPixelSize(R.dimen.date_bar_clearance) : 0);
            list.setClipToPadding(false);
            list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), bottom);
        }

        @Override
        public void onDetach() {
            super.onDetach();
            mContext = null;
            mActivity = null;
        }

        private void initView() {
            if (mActivity == null || mContext == null) return;
            currentZmanimCalendar = new ROZmanimCalendar(new LocationResolver(mContext, mActivity).getRealtimeNotificationData(null, true));// the logic here is that because isForWidget returns right away. It is better than getting a callback for the current location and therefore causing the UI to delay. Besides, the location was already gotten by the Zmanim Fragment and saved when the user started the app, so there is no need to get it again.
            currentZmanimCalendar.setLocalDate(LocalDate.now());// make sure the date is for right now when the user gets back to the page
            currentZmanimCalendar.setAmudehHoraah(PreferenceManager.getDefaultSharedPreferences(mContext).getBoolean("LuachAmudeiHoraah", false));
            currentJewishDateInfo = new JewishDateInfo(sJewishDateInfo.getJewishCalendar().getInIsrael());
            currentJewishDateInfo.resetLocale(mContext);
            isAfterSunset = currentZmanimCalendar.getListedSunset() != null && Instant.now().isAfter(currentZmanimCalendar.getListedSunset());
            Preference seeMoreTitle = findPreference("siddur_see_more_title");
            Preference seeMore = findPreference("siddur_see_more");
            if (seeMore != null) {
                seeMore.setOnPreferenceClickListener(v -> {
                    showAllPrayers = !showAllPrayers;
                    sCurrentDateShown = LocalDate.now();
                    sROZmanimCalendar.setLocalDate(sCurrentDateShown);
                    sJewishDateInfo.setLocalDate(sCurrentDateShown);
                    initView();
                    MainFragmentManagerActivity.refreshSidebar();
                    return true;
                });
                if (seeMoreTitle != null) {
                    seeMoreTitle.setVisible(!showAllPrayers);
                }
                seeMore.setTitle(showAllPrayers ? mContext.getString(R.string.see_prayers_currently_applicable) : mContext.getString(R.string.see_all_prayers));
            }
            if (dateButtons != null) {
                dateButtons.setVisibility(showAllPrayers ? View.VISIBLE : View.GONE);
            }
            padListForDateBar(showAllPrayers);
            if (dateButtons != null && showAllPrayers) {
                HideOnScrollDateBar.of(dateButtons).show();
            }

            Preference specialDay = findPreference("siddur_day_text");
            String dateAndSpecialDay = sJewishDateInfo.getJewishCalendar().getLocalDate().getDayOfWeek().getDisplayName(TextStyle.FULL,
                    getResources()
                    .getConfiguration()
                    .getLocales()
                    .get(0));
            if (sJewishDateInfo.getJewishCalendar().getLocalDate().equals(LocalDate.now())) {
                dateAndSpecialDay += " (" + mContext.getString(R.string.today) + ")";
            }
            dateAndSpecialDay += "\n" + sJewishDateInfo.getJewishCalendar().toString();
            String specialDayString = sJewishDateInfo.getSpecialDay(false);
            if (!specialDayString.isEmpty()) {
                dateAndSpecialDay += "\n" + specialDayString;
            }
            if (specialDay != null) {
                if (showAllPrayers) {
                    specialDay.setTitle(dateAndSpecialDay);
                } else {
                    specialDay.setTitle(mContext.getString(R.string.prayers_able_to_be_said_now) + "\n" +
                            currentJewishDateInfo.getJewishCalendar().currentToString(currentZmanimCalendar));
                }
            }

            CustomPreferenceView selichot = findPreference("siddur_selichot");
            if (selichot != null) {
                selichot.setVisible(showAllPrayers ? sJewishDateInfo.isSelichotSaid() : getSunsetBasedJewishDateInfo().isSelichotSaid() && isPrayerCurrentlySaid(selichot.getKey()));
                ZoneId zone = currentZmanimCalendar.getGeoLocation().getZoneId();
                Instant now = Instant.now();
                Instant secondAshmora = currentZmanimCalendar.getSecondAshmora();
                Instant solarMidnight = currentZmanimCalendar.getSolarMidnight();
                if (ZonedDateTime.ofInstant(now, zone).getHour() <= 3 && // i.e. right now is after midnight
                        solarMidnight != null && ZonedDateTime.ofInstant(solarMidnight, zone).getHour() <= 3) {// i.e. halachic midnight is after 12AM
                    ROZmanimCalendar yesterday = currentZmanimCalendar.getCopy();
                    yesterday.setLocalDate(yesterday.getLocalDate().minusDays(1));
                    secondAshmora = yesterday.getSecondAshmora();
                    solarMidnight = yesterday.getSolarMidnight();
                }
                selichot.setDimmed((secondAshmora != null && now.isAfter(secondAshmora)) &&
                        (solarMidnight != null && now.isBefore(solarMidnight)));
                selichot.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.selichot));
                    return true;
                });
                CharSequence title = selichot.getTitle();
                if (title != null) {
                    selichot.setSummary(getSecondaryText(title));
                }
                selichot.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView shacharit = findPreference("siddur_shacharit");
            if (shacharit != null) {
                shacharit.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.shacharit));
                    return true;
                });
                CharSequence title = shacharit.getTitle();
                if (title != null) {
                    shacharit.setSummary(getSecondaryText(title));
                }
                shacharit.setVisible(showAllPrayers || isPrayerCurrentlySaid(shacharit.getKey()));
                shacharit.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView mussaf = findPreference("siddur_mussaf");
            if (mussaf != null) {
                mussaf.setVisible((getSunsetBasedJewishDateInfo().getJewishCalendar().isRoshChodesh() || getSunsetBasedJewishDateInfo().getJewishCalendar().isCholHamoed())
                        && (showAllPrayers || isPrayerCurrentlySaid(mussaf.getKey())));
                mussaf.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.mussaf));
                    return true;
                });
                CharSequence title = mussaf.getTitle();
                if (title != null) {
                    mussaf.setSummary(getSecondaryText(title));
                }
                mussaf.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView mincha = findPreference("siddur_mincha");
            if (mincha != null) {
                Instant sunset = currentZmanimCalendar.getSunset();
                Instant tzeit = currentZmanimCalendar.getTzeit();
                if (sunset != null && tzeit != null) {
                    isMinchaAfterSunsetBeforeTzeit = Instant.now().isAfter(sunset) && Instant.now().isBefore(tzeit);
                }
                mincha.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.mincha));
                    return true;
                });
                CharSequence title = mincha.getTitle();
                if (title != null) {
                    mincha.setSummary(getSecondaryText(title));
                }

                mincha.setVisible(showAllPrayers || isPrayerCurrentlySaid(mincha.getKey()));
                mincha.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            Preference nightDayOfWeek = findPreference("siddur_night_text");
            String nextDateAndSpecialDay = sJewishDateInfo.getJewishCalendar().getLocalDate().getDayOfWeek().getDisplayName(TextStyle.FULL, getResources()
                    .getConfiguration()
                    .getLocales()
                    .get(0));
            if (sJewishDateInfo.getJewishCalendar().getLocalDate().equals(LocalDate.now())) {
                nextDateAndSpecialDay += " (" + mContext.getString(R.string.today) + ")";
            }
            nextDateAndSpecialDay += "\n" + mContext.getString(R.string.after_sunset) + "\n" + sJewishDateInfo.tomorrow().getJewishCalendar().toString();

            String nextSpecialDayString = sJewishDateInfo.tomorrow().getSpecialDay(false);
            if (!nextSpecialDayString.isEmpty()) {
                nextDateAndSpecialDay += "\n" + nextSpecialDayString;
            }
            if (nightDayOfWeek != null) {
                nightDayOfWeek.setTitle(nextDateAndSpecialDay);
                nightDayOfWeek.setVisible(showAllPrayers);
            }

            CustomPreferenceView arvit = findPreference("siddur_arvit");
            if (arvit != null) {
                Instant plag = currentZmanimCalendar.getPlagHaminchaGRA();
                Instant sunset = currentZmanimCalendar.getSunset();
                if (plag != null && sunset != null) {
                    isArvitAfterPlagBeforeSunset = Instant.now().isAfter(plag) && Instant.now().isBefore(sunset);
                }
                arvit.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.arvit), true);
                    return true;
                });
                CharSequence title = arvit.getTitle();
                if (title != null) {
                    arvit.setSummary(getSecondaryText(title));
                }
                arvit.setVisible(showAllPrayers || isPrayerCurrentlySaid(arvit.getKey()));
                arvit.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView sefiratHaomer = findPreference("siddur_sefirat_haomer");
            if (sefiratHaomer != null) {
                sefiratHaomer.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.sefirat_haomer), true);
                    return true;
                });
                CharSequence title = sefiratHaomer.getTitle();
                if (title != null) {
                    sefiratHaomer.setSummary(getSecondaryText(title));
                }
                if (showAllPrayers) {
                    sefiratHaomer.setVisible((getSunsetBasedJewishDateInfo().tomorrow().getJewishCalendar().getDayOfOmer() != -1 && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfOmer() <= 49));
                } else {
                    sefiratHaomer.setVisible((getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfOmer() != -1 && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfOmer() <= 49) && isPrayerCurrentlySaid(sefiratHaomer.getKey()));
                }
                sefiratHaomer.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView hadlakatNeirotChanuka = findPreference("siddur_hadlakat_neirot_chanuka");
            if (hadlakatNeirotChanuka != null) {
                hadlakatNeirotChanuka.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.hadlakat_neirot_chanuka), true);
                    return true;
                });
                CharSequence title = hadlakatNeirotChanuka.getTitle();
                if (title != null) {
                    hadlakatNeirotChanuka.setSummary(getSecondaryText(title));
                }
                boolean isErevShabbatChanuka = getSunsetBasedJewishDateInfo(false).getJewishCalendar().getDayOfWeek() == Calendar.FRIDAY
                        && getSunsetBasedJewishDateInfo(false).tomorrow().getJewishCalendar().isChanukah();

                hadlakatNeirotChanuka.setVisible((showAllPrayers ? getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfChanukah() != 8
                        && (getSunsetBasedJewishDateInfo().getJewishCalendar().isChanukah() || getSunsetBasedJewishDateInfo().tomorrow().getJewishCalendar().isChanukah())
                        : isPrayerCurrentlySaid(hadlakatNeirotChanuka.getKey()) && (getSunsetBasedJewishDateInfo().getJewishCalendar().isChanukah() || isErevShabbatChanuka)));
                hadlakatNeirotChanuka.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView havdalah = findPreference("siddur_havdala");
            if (havdalah != null) {
                havdalah.setOnPreferenceClickListener(v -> {
                    MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(mContext)
                            .setTitle(R.string.havdalah_is_only_said_on_a_flame_tonight)
                            .setMessage(mContext.getString(R.string.havdalah_will_be_completed_after_the_fast) + "\n\n" + "בָּרוּךְ אַתָּה יְהֹוָה, אֱלֹהֵֽינוּ מֶֽלֶךְ הָעוֹלָם, בּוֹרֵא מְאוֹרֵי הָאֵשׁ:")
                            .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> dialog.dismiss());
                    if (showAllPrayers && getSunsetBasedJewishDateInfo().tomorrow().getJewishCalendar().isTishaBav() && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY) {
                        builder.show();
                    } else {
                        if (!showAllPrayers && getSunsetBasedJewishDateInfo().getJewishCalendar().isTishaBav() && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.SUNDAY) {
                            builder.show();
                        } else {
                            startSiddurActivity(mContext.getString(R.string.havdala), true);
                        }
                    }
                    return true;
                });

                if (showAllPrayers) {
                    havdalah.setVisible(!getSunsetBasedJewishDateInfo().getJewishCalendar().hasCandleLighting()
                            && getSunsetBasedJewishDateInfo().getJewishCalendar().isAssurBemelacha()
                            || (getSunsetBasedJewishDateInfo().getJewishCalendar().isTishaBav()
                            && (getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY
                            || getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.SUNDAY)));
                } else {
                    havdalah.setVisible((!getSunsetBasedJewishDateInfo().yesterday().getJewishCalendar().hasCandleLighting()
                            && getSunsetBasedJewishDateInfo().yesterday().getJewishCalendar().isAssurBemelacha()
                            || (getSunsetBasedJewishDateInfo().yesterday().getJewishCalendar().isTishaBav()
                            && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.MONDAY))// because after sunset
                            && isPrayerCurrentlySaid(havdalah.getKey()));
                }
                havdalah.setDimmed(showAllPrayers ?
                        getSunsetBasedJewishDateInfo().tomorrow().getJewishCalendar().isTishaBav()
                                && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.SATURDAY
                        : getSunsetBasedJewishDateInfo().getJewishCalendar().isTishaBav()
                        && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.SUNDAY
                        && isPrayerCurrentlySaid(havdalah.getKey()));

                CharSequence title = havdalah.getTitle();
                if (title != null) {
                    havdalah.setSummary(getSecondaryText(title));
                }
                havdalah.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView kriatShemaAlHamita = findPreference("siddur_kriatShema");
            if (kriatShemaAlHamita != null) {
                kriatShemaAlHamita.setVisible(showAllPrayers || isPrayerCurrentlySaid(kriatShemaAlHamita.getKey()));
                kriatShemaAlHamita.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.kriatShema), true);
                    return true;
                });
                CharSequence title = kriatShemaAlHamita.getTitle();
                if (title != null) {
                    kriatShemaAlHamita.setSummary(getSecondaryText(title));
                }
                kriatShemaAlHamita.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView tehilim = findPreference("siddur_tehilim");
            if (tehilim != null) {
                tehilim.setOnPreferenceClickListener(v -> {
                    startActivity(new Intent(mContext, AllTehillimActivity.class));
                    return true;
                });
                tehilim.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
                tehilim.setDimmed((currentZmanimCalendar.getTzeit() != null && Instant.now().isAfter(currentZmanimCalendar.getTzeit()))
                        || (currentZmanimCalendar.getAlotHashachar() != null && Instant.now().isBefore(currentZmanimCalendar.getAlotHashachar())));
            }

            CustomPreferenceView tikkunChatzot = findPreference("siddur_tikkun_chatzot");
            CustomPreferenceView tikkunChatzot3Weeks = findPreference("siddur_tikkun_chatzot_3_weeks");

            Preference.OnPreferenceClickListener tikkunChatzotOnClickListener;
            if (showAllPrayers) {
                tikkunChatzotOnClickListener = v -> {
                    if (getSunsetBasedJewishDateInfo().is3Weeks()) {
                        boolean isNightTikkunSaid = getSunsetBasedJewishDateInfo().tomorrow().isNightTikkunChatzotSaid();
                        boolean isDayTikkunSaid = getSunsetBasedJewishDateInfo().isDayTikkunChatzotSaid();
                        if (isNightTikkunSaid && isDayTikkunSaid) {// ask the user
                            new MaterialAlertDialogBuilder(mContext)
                                    .setTitle(R.string.do_you_want_to_say_tikkun_chatzot_for_the_day)
                                    .setMessage(R.string.looking_to_say_this_version_of_tikkun_chatzot)
                                    .setPositiveButton(mContext.getString(R.string.yes), (dialog, which) -> {
                                        isNightTikkunChatzot = false;
                                        startSiddurActivity(mContext.getString(R.string.tikkun_chatzot));
                                    })
                                    .setNegativeButton(mContext.getString(R.string.no), (dialog, which) -> {
                                        isNightTikkunChatzot = true;
                                        startSiddurActivity(mContext.getString(R.string.tikkun_chatzot), true);
                                    })
                                    .show();
                        } else if (isDayTikkunSaid) {
                            isNightTikkunChatzot = false;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot));
                        } else if (isNightTikkunSaid) {
                            isNightTikkunChatzot = true;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot), true);
                        } else {
                            new MaterialAlertDialogBuilder(mContext)
                                    .setTitle(R.string.tikkun_chatzot_is_not_said_today_or_tonight)
                                    .setMessage(R.string.tikkun_chatzot_is_not_said_today_or_tonight_possible_reasons)
                                    .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> dialog.dismiss())
                                    .show();
                        }
                    } else {// not the 3 weeks
                        if (getSunsetBasedJewishDateInfo().tomorrow().isNightTikkunChatzotSaid()) {
                            isNightTikkunChatzot = true;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot), true);
                        } else {
                            new MaterialAlertDialogBuilder(mContext)
                                    .setTitle(R.string.tikkun_chatzot_is_not_said_tonight)
                                    .setMessage(R.string.tikkun_chatzot_is_not_said_tonight_possible_reasons)
                                    .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> dialog.dismiss())
                                    .show();
                        }
                    }
                    return true;
                };
            } else {// based on current time
                tikkunChatzotOnClickListener = v -> {
                    if (getSunsetBasedJewishDateInfo().is3Weeks()) {
                        boolean isNightTikkunSaid = getSunsetBasedJewishDateInfo().isNightTikkunChatzotSaid();
                        boolean isDayTikkunSaid = getSunsetBasedJewishDateInfo().isDayTikkunChatzotSaid();
                        boolean isNowForDayTikkun = (currentZmanimCalendar.getChatzot() != null && Instant.now().isAfter(currentZmanimCalendar.getChatzot()))
                                && (currentZmanimCalendar.getSunset() != null && Instant.now().isBefore(currentZmanimCalendar.getSunset()));
                        if (isNightTikkunSaid && isDayTikkunSaid) {// figure out which it is by the time
                            isNightTikkunChatzot = !isNowForDayTikkun;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot), isNightTikkunChatzot);
                        } else if (isDayTikkunSaid && isNowForDayTikkun) {
                            isNightTikkunChatzot = false;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot));
                        } else if (isNightTikkunSaid && !isNowForDayTikkun) {
                            isNightTikkunChatzot = true;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot), true);
                        } else {
                            new MaterialAlertDialogBuilder(mContext)
                                    .setTitle(R.string.tikkun_chatzot_is_not_said_today_or_tonight)
                                    .setMessage(R.string.tikkun_chatzot_is_not_said_today_or_tonight_possible_reasons)
                                    .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> dialog.dismiss())
                                    .show();
                        }
                    } else {// not the 3 weeks
                        if (getSunsetBasedJewishDateInfo().isNightTikkunChatzotSaid()) {
                            isNightTikkunChatzot = true;
                            startSiddurActivity(mContext.getString(R.string.tikkun_chatzot), true);
                        } else {
                            new MaterialAlertDialogBuilder(mContext)
                                    .setTitle(R.string.tikkun_chatzot_is_not_said_tonight)
                                    .setMessage(R.string.tikkun_chatzot_is_not_said_tonight_possible_reasons)
                                    .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> dialog.dismiss())
                                    .show();
                        }
                    }
                    return true;
                };
            }

            if (tikkunChatzot != null) {
                tikkunChatzot.setVisible(showAllPrayers ? !getSunsetBasedJewishDateInfo(false).is3Weeks() : isPrayerCurrentlySaid(tikkunChatzot.getKey()));
                tikkunChatzot.setOnPreferenceClickListener(tikkunChatzotOnClickListener);
                CharSequence title = tikkunChatzot.getTitle();
                if (title != null) {// only add summary if not during the 3 weeks
                    tikkunChatzot.setSummary(getSecondaryText(title));
                }
                tikkunChatzot.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }
            if (tikkunChatzot3Weeks != null) {
                tikkunChatzot3Weeks.setVisible(showAllPrayers ? getSunsetBasedJewishDateInfo(false).is3Weeks() : isPrayerCurrentlySaid(tikkunChatzot3Weeks.getKey()));
                tikkunChatzot3Weeks.setOnPreferenceClickListener(tikkunChatzotOnClickListener);
                tikkunChatzot3Weeks.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            // dimming code
            if (showAllPrayers) {
                if (getSunsetBasedJewishDateInfo(false).is3Weeks()) {
                    if (tikkunChatzot3Weeks != null) {
                        tikkunChatzot3Weeks.setDimmed(!getSunsetBasedJewishDateInfo(false).isDayTikkunChatzotSaid() &&
                                !getSunsetBasedJewishDateInfo(false).tomorrow().isNightTikkunChatzotSaid());// dim it if both the night and day are not said
                    }
                } else {// not the 3 weeks
                    if (tikkunChatzot != null) {
                        tikkunChatzot.setDimmed(!getSunsetBasedJewishDateInfo(false).tomorrow().isNightTikkunChatzotSaid());
                    }
                }
            } else {
                if (getSunsetBasedJewishDateInfo().is3Weeks()) {
                    if (tikkunChatzot3Weeks != null) {
                        tikkunChatzot3Weeks.setDimmed(!getSunsetBasedJewishDateInfo().isDayTikkunChatzotSaid() && !getSunsetBasedJewishDateInfo().isNightTikkunChatzotSaid());// dim it if both the night and day are not said
                    }
                } else {
                    if (tikkunChatzot != null) {
                        tikkunChatzot.setDimmed(!getSunsetBasedJewishDateInfo().isNightTikkunChatzotSaid());
                    }
                }
            }
            // end of dimming code

            String sunset = Utils.formatZmanTime(mContext, currentZmanimCalendar.getSunset() != null ? currentZmanimCalendar.getSunset() : Instant.now(), SecondTreatment.ROUND_EARLIER);

            CustomPreferenceView bh = findPreference("siddur_birchat_hamazon");
            if (bh != null) {
                bh.setOnPreferenceClickListener(v -> {
                    if (new SiddurMaker(getSunsetBasedJewishDateInfo(false), Color.BLACK, mContext).getBirchatHamazonPrayers().equals(new SiddurMaker(getSunsetBasedJewishDateInfo(false).tomorrow(), Color.BLACK, mContext).getBirchatHamazonPrayers())) {
                        startSiddurActivity(mContext.getString(R.string.birchat_hamazon));//doesn't matter which day
                    } else {
                        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(mContext)
                                .setTitle(R.string.when_did_you_start_your_meal)
                                .setMessage(mContext.getString(R.string.did_you_start_your_meal_during_the_day) + " (" + sunset + ")")
                                .setPositiveButton(mContext.getString(R.string.yes), (dialog, which) -> startSiddurActivity(mContext.getString(R.string.birchat_hamazon)))
                                .setNegativeButton(mContext.getString(R.string.no), (dialog, which) -> startSiddurActivity(mContext.getString(R.string.birchat_hamazon), true));
                        if (showAllPrayers) {
                            builder.show();
                        } else {
                            if (currentZmanimCalendar.getSunset() != null && Instant.now().isAfter(currentZmanimCalendar.getSunset())) {
                                builder.setPositiveButton(mContext.getString(R.string.yes), (dialog, which) -> {// it is after sunset and the user started before sunset, go back to yesterday
                                    currentJewishDateInfo.back();
                                    startSiddurActivity(mContext.getString(R.string.birchat_hamazon));
                                    currentJewishDateInfo.forward();
                                }).setNegativeButton(mContext.getString(R.string.no), (dialog, which) -> startSiddurActivity(mContext.getString(R.string.birchat_hamazon), true));
                                builder.show();
                            } else {
                                startSiddurActivity(mContext.getString(R.string.birchat_hamazon));
                            }
                        }
                    }
                    return true;
                });
                CharSequence title = bh.getTitle();
                if (title != null) {
                    bh.setSummary(getSecondaryText(title));
                }
                bh.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView bms = findPreference("siddur_birchat_meyin_shalosh");
            if (bms != null) {
                String[] options = {mContext.getString(R.string.wine), mContext.getString(R.string._5_grains), mContext.getString(R.string._7_fruits), mContext.getString(R.string.other)};
                bms.setOnPreferenceLongClickListener(view -> {
                    boolean[] checkedItems = new boolean[options.length];

                    new MaterialAlertDialogBuilder(mContext)
                            .setTitle(R.string.what_did_you_eat_drink)
                            .setMultiChoiceItems(options, checkedItems, (dialog, which, isChecked) -> checkedItems[which] = isChecked)
                            .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> {
                                List<String> selectedOptions = new ArrayList<>();
                                for (int i = 0; i < options.length; i++) {
                                    if (checkedItems[i]) {
                                        selectedOptions.add(options[i]);
                                    }
                                }
                                if (selectedOptions.isEmpty()) {
                                    Toast.makeText(mContext, R.string.please_select_at_least_one_option, Toast.LENGTH_SHORT).show();
                                } else {
                                    selectedShaloshItems = selectedOptions.toArray(new String[0]);
                                    if (new SiddurMaker(getSunsetBasedJewishDateInfo(false), -1, mContext).getBirchatMeeyinShaloshPrayers(options).equals(new SiddurMaker(getSunsetBasedJewishDateInfo(false).tomorrow(), -1, mContext).getBirchatMeeyinShaloshPrayers(options))) {
                                        startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh));//doesn't matter which day
                                    } else {
                                        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(mContext)
                                                .setTitle(R.string.when_did_you_start_your_meal)
                                                .setMessage(mContext.getString(R.string.did_you_start_your_meal_during_the_day) + " (" + sunset + ")")
                                                .setPositiveButton(mContext.getString(R.string.yes), (dialog2, which2) -> startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh)))
                                                .setNegativeButton(mContext.getString(R.string.no), (dialog2, which2) -> startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh), true));
                                        if (showAllPrayers) {
                                            builder.show();
                                        } else {
                                            if (currentZmanimCalendar.getSunset() != null && Instant.now().isAfter(currentZmanimCalendar.getSunset())) {
                                                builder.setPositiveButton(mContext.getString(R.string.yes), (dialog2, which2) -> {// it is after sunset and the user started before sunset, go back to yesterday
                                                            currentJewishDateInfo.back();
                                                            startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh));
                                                            currentJewishDateInfo.forward();
                                                        })
                                                        .setNegativeButton(mContext.getString(R.string.no), (dialog2, which2) -> startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh), true));
                                                builder.show();
                                            } else {
                                                startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh));
                                            }
                                        }
                                    }
                                }
                            })
                            .setNegativeButton(mContext.getString(R.string.cancel), (dialog, which) -> dialog.dismiss())
                            .show();
                    return true;
                });
                bms.setOnPreferenceClickListener(v -> {
                    selectedShaloshItems = options;
                    if (new SiddurMaker(getSunsetBasedJewishDateInfo(false), -1, mContext).getBirchatMeeyinShaloshPrayers(options).equals(new SiddurMaker(getSunsetBasedJewishDateInfo(false).tomorrow(), -1, mContext).getBirchatMeeyinShaloshPrayers(options))) {
                        startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh));//doesn't matter which day
                    } else {
                        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(mContext)
                                .setTitle(R.string.when_did_you_start_your_meal)
                                .setMessage(mContext.getString(R.string.did_you_start_your_meal_during_the_day) + " (" + sunset + ")")
                                .setPositiveButton(mContext.getString(R.string.yes), (dialog2, which2) -> startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh)))
                                .setNegativeButton(mContext.getString(R.string.no), (dialog2, which2) -> startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh), true));
                        if (showAllPrayers) {
                            builder.show();
                        } else {
                            if (currentZmanimCalendar.getSunset() != null && Instant.now().isAfter(currentZmanimCalendar.getSunset())) {
                                builder.setPositiveButton(mContext.getString(R.string.yes), (dialog2, which2) -> {// it is after sunset and the user started before sunset, go back to yesterday
                                            currentJewishDateInfo.back();
                                            startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh));
                                            currentJewishDateInfo.forward();
                                        })
                                        .setNegativeButton(mContext.getString(R.string.no), (dialog2, which2) -> startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh), true));
                                builder.show();
                            } else {
                                startSiddurActivity(mContext.getString(R.string.birchat_meyin_shalosh));
                            }
                        }
                    }
                    return true;
                });
                CharSequence title = bms.getTitle();
                if (title != null) {
                    bms.setSummary(mContext.getString(R.string.hold_for_more_options));
                }
                bms.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView tefilatHaderech = findPreference("siddur_tefilat_haderech");
            if (tefilatHaderech != null) {
                tefilatHaderech.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.tefilat_haderech));
                    return true;
                });
                tefilatHaderech.setVisible(!(getSunsetBasedJewishDateInfo().getJewishCalendar().isAssurBemelacha() && currentZmanimCalendar.getTzeit() != null && Instant.now().isBefore(currentZmanimCalendar.getTzeit()) // if today is Assur Bemelacha and it is before tzeit, don't show the button
                        || (getSunsetBasedJewishDateInfo().getJewishCalendar().hasCandleLighting() && currentZmanimCalendar.getSunset() != null && Instant.now().isAfter(currentZmanimCalendar.getSunset()))));
                CharSequence title = tefilatHaderech.getTitle();
                if (title != null) {
                    tefilatHaderech.setSummary(getSecondaryText(title));
                }
                tefilatHaderech.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView sederSiyumMasechet = findPreference("siddur_seder_siyum_masechet");
            if (sederSiyumMasechet != null) {
                sederSiyumMasechet.setOnPreferenceClickListener(v -> {
                    String[] masechtosArray = masechtosBavli.toArray(new String[0]);
                    boolean[] checkedItems = new boolean[masechtosArray.length];

                    Daf currentDaf = YomiCalculator.getDafYomiBavli(getSunsetBasedJewishDateInfo().getJewishCalendar());
                    Daf nextDaf = YomiCalculator.getDafYomiBavli(getSunsetBasedJewishDateInfo().tomorrow().getJewishCalendar());

                    if (!currentDaf.getMasechta().equals(nextDaf.getMasechta())) {// we know there is a siyum today
                        for (int i = 0; i < masechtosArray.length; i++) {
                            if (masechtosArray[i].equals(currentDaf.getMasechta())) {
                                checkedItems[i] = true;// preset it
                            }
                        }
                    }

                    new MaterialAlertDialogBuilder(mContext)
                            .setTitle(Utils.isLocaleHebrew(mContext) ? "בחר מסכתות" : "Choose Masekhtot")
                            .setMultiChoiceItems(masechtosArray, checkedItems, (dialog, which, isChecked) -> checkedItems[which] = isChecked)
                            .setPositiveButton(mContext.getString(R.string.ok), (dialog, which) -> {
                                List<String> selectedMasechtos = new ArrayList<>();
                                for (int i = 0; i < masechtosArray.length; i++) {
                                    if (checkedItems[i]) {
                                        selectedMasechtos.add(masechtosArray[i]);
                                    }
                                }
                                if (selectedMasechtos.isEmpty()) {
                                    Toast.makeText(mContext, R.string.please_select_at_least_one_option, Toast.LENGTH_SHORT).show();
                                } else {
                                    selectedMasechtot = selectedMasechtos.toArray(new String[0]);
                                    startSiddurActivity(mContext.getString(R.string.seder_siyum_masechet));
                                }
                            })
                            .setNegativeButton(mContext.getString(R.string.cancel), (dialog, which) -> dialog.dismiss())
                            .show();
                    return true;
                });
                CharSequence title = sederSiyumMasechet.getTitle();
                if (title != null) {
                    sederSiyumMasechet.setSummary(getSecondaryText(title));
                }
                sederSiyumMasechet.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView birchatLevana = findPreference("siddur_birchat_levana");
            if (birchatLevana != null) {
                birchatLevana.setOnPreferenceClickListener(v -> {
                    startSiddurActivity(mContext.getString(R.string.birchat_levana));
                    return true;
                });
                birchatLevana.setVisible(!getSunsetBasedJewishDateInfo().getBirchatLevana(currentZmanimCalendar.getGeoLocation().getZoneId()).isEmpty());// hide the button if there's no status text returned
                CharSequence title = birchatLevana.getTitle();
                if (title != null) {
                    birchatLevana.setSummary(getSecondaryText(title));
                }
                birchatLevana.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
            }

            CustomPreferenceView miscPrayer = findPreference("siddur_misc_prayer");
            if (miscPrayer != null) {
                miscPrayer.setForceLTRTextDirection(!Utils.isLocaleHebrew(mContext));
                String title = "";
                String summary = "";
                boolean isTefilatEtrogSaid = getSunsetBasedJewishDateInfo().getJewishCalendar().getYomTovIndex() == JewishCalendar.TU_BESHVAT;
                boolean isParshatHamanSaid = getSunsetBasedJewishDateInfo().getJewishCalendar().getUpcomingParshah() == JewishCalendar.Parshah.BESHALACH &&
                        getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() == Calendar.TUESDAY;
                boolean isTefilatHaShelahSaid = getSunsetBasedJewishDateInfo().getJewishCalendar().isErevRoshChodesh() &&
                        getSunsetBasedJewishDateInfo().getJewishCalendar().getJewishMonth() == JewishDate.IYAR;
                if (isTefilatEtrogSaid) {
                    if (Utils.isLocaleHebrew(mContext)) {
                        title = "תפילה לאתרוג";
                        summary = "טוב לאמר את התפילה הזו בטו בשבט";
                    } else {
                        title = "Prayer for an Etrog";
                        summary = "It is good to say this prayer on Tu'Beshvat";
                    }
                    miscPrayer.setOnPreferenceClickListener(v -> {
                        Utils.startActivitySafely(mContext, new Intent(Intent.ACTION_VIEW).setData(Uri.parse("https://elyahu41.github.io/Prayer%20for%20an%20Etrog.pdf")));
                        return true;
                    });
                }

                if (isParshatHamanSaid) {
                    if (Utils.isLocaleHebrew(mContext)) {
                        title = "פרשת המן";
                        summary = "טוב לאמר את התפילה הזו היום";
                    } else {
                        title = "Parshat Haman";
                        summary = "It is good to say this prayer today";
                    }
                    miscPrayer.setOnPreferenceClickListener(v -> {
                        Utils.startActivitySafely(mContext, new Intent(Intent.ACTION_VIEW).setData(Uri.parse("https://elyahu41.github.io/Parshat-Haman-3.pdf")));
                        return true;
                    });
                }

                if (isTefilatHaShelahSaid) {
                    if (Utils.isLocaleHebrew(mContext)) {
                        title = "תפילת השל\"ה";
                        summary = "טוב לאמר את התפילה הזו היום";
                    } else {
                        title = "Tefilat HaShelah";
                        summary = "It is good to say this prayer today";
                    }
                    miscPrayer.setOnPreferenceClickListener(v -> {
                        Utils.startActivitySafely(mContext, new Intent(Intent.ACTION_VIEW).setData(Uri.parse("https://elyahu41.github.io/tefillas_hasheloh.pdf")));
                        return true;
                    });
                }

                miscPrayer.setTitle(title);
                miscPrayer.setSummary(summary);
                miscPrayer.setVisible(isTefilatEtrogSaid || isParshatHamanSaid || isTefilatHaShelahSaid);
            }
        }

        /**
         * Returns a {@link JewishDateInfo} based on the current date and time. If showAllPrayers is true, the public editable date is returned.
         * Otherwise, the current date is returned taking into account if it is before/after sunset.
         *
         * @return a {@link JewishDateInfo} based on the current time or the public editable date.
         */
        private JewishDateInfo getSunsetBasedJewishDateInfo(boolean adjust) {
            if (isAfterSunset && adjust) {
                currentJewishDateInfo.forward();
            }
            JewishDateInfo jdi = showAllPrayers ? sJewishDateInfo.getCopy() : currentJewishDateInfo.getCopy();
            currentJewishDateInfo.setLocalDate(LocalDate.now());
            return jdi;
        }

        private JewishDateInfo getSunsetBasedJewishDateInfo() {
            return getSunsetBasedJewishDateInfo(true);
        }

        private boolean isNoTachanunPurimMeshulash(JewishDateInfo jewishDateInfo) {
            if (mContext != null) {
                SharedPreferences sharedPreferences = mContext.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
                return jewishDateInfo.isPurimMeshulash() && (sharedPreferences.getBoolean("isSafekMukafChoma", false) || sharedPreferences.getBoolean("isMukafChoma", false));
            } else {
                return false;
            }
        }

        private boolean isPrayerCurrentlySaid(String key) {
            if (currentZmanimCalendar.getSunset() == null || currentZmanimCalendar.getSunrise() == null) {
                return true;// show the prayer by default
            }
            return switch (key) {
                case "siddur_selichot" -> !(Instant.now().isAfter(currentZmanimCalendar.getSunset()) && currentZmanimCalendar.isNowBeforeSecondAshmora());
                case "siddur_shacharit" ->
                        Instant.now().isAfter(currentZmanimCalendar.getAlotHashachar()) && Instant.now().isBefore(currentZmanimCalendar.getChatzot());
                case "siddur_mussaf" ->
                        Instant.now().isAfter(currentZmanimCalendar.getAlotHashachar()) && Instant.now().isBefore(currentZmanimCalendar.getSunset());
                case "siddur_mincha" ->
                        Instant.now().isAfter(currentZmanimCalendar.getMinchaGedolaGreaterThan30()) && Instant.now().isBefore(currentZmanimCalendar.getTzeit());
                case "siddur_arvit" ->
                        Instant.now().isAfter(currentZmanimCalendar.getPlagHaminchaGRA()) || Instant.now().isBefore(currentZmanimCalendar.getAlotHashachar());
                // a night of Chanukah (after sunset, or before dawn), or erev Shabbat of Chanukah from plag hamincha (the candles
                // are lit before Shabbat); not the night before that Friday
                case "siddur_hadlakat_neirot_chanuka" ->
                        ((Instant.now().isAfter(currentZmanimCalendar.getSunset()) || Instant.now().isBefore(currentZmanimCalendar.getAlotHashachar()))
                                && getSunsetBasedJewishDateInfo().getJewishCalendar().isChanukah())
                                || (getSunsetBasedJewishDateInfo(false).getJewishCalendar().getDayOfWeek() == Calendar.FRIDAY
                                && Instant.now().isAfter(currentZmanimCalendar.getPlagHaminchaGRA())
                                && getSunsetBasedJewishDateInfo(false).tomorrow().getJewishCalendar().isChanukah());
                case "siddur_sefirat_haomer",
                     "siddur_havdala",
                     "siddur_kriatShema" ->
                        Instant.now().isAfter(currentZmanimCalendar.getSunset()) || Instant.now().isBefore(currentZmanimCalendar.getAlotHashachar());
                case "siddur_tikkun_chatzot" ->
                        !getSunsetBasedJewishDateInfo().is3Weeks() && currentZmanimCalendar.isNowAfterHalachicSolarMidnight();
                case "siddur_tikkun_chatzot_3_weeks" -> getSunsetBasedJewishDateInfo().is3Weeks() &&
                        (currentZmanimCalendar.isNowAfterHalachicSolarMidnight() // night tikkun chatzot
                                || (Instant.now().isAfter(currentZmanimCalendar.getChatzot()) && Instant.now().isBefore(currentZmanimCalendar.getSunset()) && getSunsetBasedJewishDateInfo().getJewishCalendar().getDayOfWeek() != Calendar.SATURDAY)); // day tikkun chatzot, even though beki'im behalacha says to NOT say it after mincha ketana. However, that is not brought down by Rabbi Ovadiah and his sons
                default -> true;
            };
        }

        @Nullable
        public String getSecondaryText(CharSequence prayer) {
            String result = "";
            JewishDateInfo timeAdjustedJDI = getSunsetBasedJewishDateInfo();

            if (prayer.equals("סליחות")) {
                if (timeAdjustedJDI.getJewishCalendar().isAseresYemeiTeshuva()) {
                    result = "עשרת ימי תשובה";
                }
            } else if (prayer.equals("שחרית")) {
                List<String> entries = new ArrayList<>();
                if (timeAdjustedJDI.getJewishCalendar().isRoshChodesh() || timeAdjustedJDI.getJewishCalendar().isCholHamoed()) {
                    entries.add("יעלה ויבוא");
                }
                if (timeAdjustedJDI.getJewishCalendar().isPurim() || timeAdjustedJDI.getJewishCalendar().getYomTovIndex() == JewishCalendar.SHUSHAN_PURIM) {
                    entries.add("[על הניסים]");
                }
                if (timeAdjustedJDI.getJewishCalendar().isChanukah()) {
                    entries.add("על הניסים");
                }
                if (timeAdjustedJDI.getJewishCalendar().isTaanis()) {
                    entries.add("ענינו");
                }
                String hallel = timeAdjustedJDI.getHallelOrChatziHallel();
                if (hallel.isEmpty()) {
                    String tachanun = isNoTachanunPurimMeshulash(timeAdjustedJDI) ? "יהי שם" : switch (timeAdjustedJDI.getIsTachanunSaid()) {
                        case "צדקתך" -> "";
                        case "לא אומרים תחנון", "No Tachanun today" -> "יהי שם";
                        case "יש אומרים תחנון", "Some say Tachanun today",
                             "יש אומרים תחנון בשחרית; אין תחנון במנחה", "Some say Tachanun in the morning; no Tachanun by mincha" -> "יש אומרים תחנון";
                        default -> "תחנון";
                    };
                    if (!tachanun.isEmpty()) entries.add(tachanun);
                } else {
                    entries.add(hallel);
                }
                result = TextUtils.join(", ", entries);
            } else if (prayer.equals("מוסף")) {
                List<String> entries = new ArrayList<>();
                String ulChaparat = timeAdjustedJDI.getIsUlChaparatPeshaSaid();
                if ("אומרים וּלְכַפָּרַת פֶּשַׁע".equals(ulChaparat) || "Say וּלְכַפָּרַת פֶּשַׁע".equals(ulChaparat)) {
                    entries.add(ulChaparat.replace("אומרים ", "").replace("Say ", ""));
                }
                if (timeAdjustedJDI.getJewishCalendar().isPurim() || timeAdjustedJDI.getJewishCalendar().getYomTovIndex() == JewishCalendar.SHUSHAN_PURIM) {
                    entries.add("[על הניסים]");
                }
                if (timeAdjustedJDI.getJewishCalendar().isChanukah()) {
                    entries.add("על הניסים");
                }
                result = TextUtils.join(", ", entries);
            } else if (prayer.equals("מנחה")) {
                List<String> entries = new ArrayList<>();
                if (isMinchaAfterSunsetBeforeTzeit && !showAllPrayers) {
                    timeAdjustedJDI.back();
                }
                if (timeAdjustedJDI.getJewishCalendar().isRoshChodesh() || timeAdjustedJDI.getJewishCalendar().isCholHamoed()) {
                    entries.add("יעלה ויבוא");
                }
                if (timeAdjustedJDI.getJewishCalendar().isPurim() || timeAdjustedJDI.getJewishCalendar().getYomTovIndex() == JewishCalendar.SHUSHAN_PURIM) {
                    entries.add("[על הניסים]");
                }
                if (timeAdjustedJDI.getJewishCalendar().isChanukah()) {
                    entries.add("על הניסים");
                }
                if (timeAdjustedJDI.getJewishCalendar().isTaanis()) {
                    entries.add("ענינו");
                }
                String tachanun = isNoTachanunPurimMeshulash(timeAdjustedJDI) ? "יהי שם" : switch (timeAdjustedJDI.getIsTachanunSaid()) {
                    case "לא אומרים תחנון", "No Tachanun today",
                         "אומרים תחנון רק בבוקר", "Tachanun only in the morning",
                         "יש אומרים תחנון בשחרית; אין תחנון במנחה", "Some say Tachanun in the morning; no Tachanun by mincha" -> "יהי שם";
                    case "יש מדלגים תחנון במנחה", "Some skip Tachanun by mincha",
                         "יש אומרים תחנון", "Some say Tachanun today" -> "יש אומרים תחנון";
                    case "צדקתך" -> "צדקתך";
                    default -> "תחנון";
                };
                entries.add(tachanun);
                result = TextUtils.join(", ", entries);
                if (isMinchaAfterSunsetBeforeTzeit && !showAllPrayers) {
                    timeAdjustedJDI.forward();
                }
            } else if (prayer.equals("ערבית")) {
                if (showAllPrayers || isArvitAfterPlagBeforeSunset) {
                    timeAdjustedJDI.forward();
                }
                List<String> entries = new ArrayList<>();
                if (timeAdjustedJDI.getJewishCalendar().isRoshChodesh()) {
                    entries.add("ברכי נפשי");
                }
                if (new TefilaRules().isVeseinTalUmatarStartDate(timeAdjustedJDI.getJewishCalendar())) {
                    entries.add("ברך עלינו");
                }
                if (timeAdjustedJDI.getJewishCalendar().isRoshChodesh() || timeAdjustedJDI.getJewishCalendar().isCholHamoed()) {
                    entries.add("יעלה ויבוא");
                }
                if (timeAdjustedJDI.getJewishCalendar().isPurim() || timeAdjustedJDI.getJewishCalendar().getYomTovIndex() == JewishCalendar.SHUSHAN_PURIM) {
                    entries.add("[על הניסים]");
                }
                if (timeAdjustedJDI.getJewishCalendar().isChanukah()) {
                    entries.add("על הניסים");
                }
                if (timeAdjustedJDI.getJewishCalendar().isTishaBav()) {
                    entries.add("ענינו");
                }
                result = TextUtils.join(", ", entries);
                if (showAllPrayers || isArvitAfterPlagBeforeSunset) {
                    timeAdjustedJDI.back();
                }
            } else if (prayer.equals("ספירת העומר")) {
                int omer = timeAdjustedJDI.getJewishCalendar().getDayOfOmer();
                if (showAllPrayers) {
                    omer = getSunsetBasedJewishDateInfo(false).tomorrow().getJewishCalendar().getDayOfOmer();
                }
                if (omer != -1) {
                    return String.valueOf(omer);
                }
            } else if (prayer.equals("ברכת המזון")) {
                List<String> entries = new ArrayList<>();
                if (timeAdjustedJDI.getJewishCalendar().isPurim() || timeAdjustedJDI.getJewishCalendar().getYomTovIndex() == JewishCalendar.SHUSHAN_PURIM) {
                    entries.add("[על הניסים]");
                }
                if (timeAdjustedJDI.getJewishCalendar().isChanukah()) {
                    entries.add("על הניסים");
                }
                if (showAllPrayers && timeAdjustedJDI.getJewishCalendar().getDayOfWeek() == 7 &&
                        currentZmanimCalendar.getTzeit() != null && !Instant.now().isBefore(currentZmanimCalendar.getTzeit())) {
                    entries.add("[רצה]");
                }
                if (timeAdjustedJDI.getJewishCalendar().isRoshChodesh() || timeAdjustedJDI.getJewishCalendar().isCholHamoed()
                        || timeAdjustedJDI.getJewishCalendar().isYomTovAssurBemelacha() && !timeAdjustedJDI.getJewishCalendar().isYomKippur()) {
                    entries.add("יעלה ויבוא");
                }
                result = TextUtils.join(", ", entries);
            } else if (prayer.equals("תיקון חצות")) {
                if (showAllPrayers) {
                    timeAdjustedJDI.forward();
                }
                if (timeAdjustedJDI.isNightTikkunChatzotSaid()) {
                    if (timeAdjustedJDI.getJewishCalendar().isTishaBav()) {
                        result = "תיקון רחל";
                    } else {
                        result = timeAdjustedJDI.isOnlyTikkunLeiaSaid(true) ? "תיקון לאה" : "תיקון רחל ,תיקון לאה";
                    }
                }
                if (showAllPrayers) {
                    timeAdjustedJDI.back();
                }
            } else if (prayer.equals("סדר סיום מסכת")) {
                Daf currentDaf = YomiCalculator.getDafYomiBavli(timeAdjustedJDI.getJewishCalendar());
                Daf nextDaf = YomiCalculator.getDafYomiBavli(timeAdjustedJDI.tomorrow().getJewishCalendar());
                if (currentDaf != null && nextDaf != null && !currentDaf.getMasechta().equals(nextDaf.getMasechta())) {
                    return currentDaf.getMasechta();
                }
                return "";
            } else {
                return "";
            }

            return result;
        }

        /**
         * Convenience method to start the SiddurViewActivity with a prayer based on the DAY.
         *
         * @param prayer a string representing the prayer. For example: "שחרית"
         */
        private void startSiddurActivity(String prayer) {
            startSiddurActivity(prayer, false);
        }

        /**
         * Actual method to start the SiddurViewActivity with a prayer based on the DAY. However, if forNextDay is true, the prayer passed in is for
         * the NEXT DAY. I.E. Night
         *
         * @param prayer     a string representing the prayer. For example: "שחרית"
         * @param forNextDay if true, the prayer passed in is for the NEXT DAY. I.E. Night
         */
        private void startSiddurActivity(String prayer, boolean forNextDay) {
            if (forNextDay) {
                sJewishDateInfo.forward();// forNextDay is only for the editable date. We will adjust the date for the current jdi object in the get method
            }
            if (mContext != null && prayer.equals(mContext.getString(R.string.mincha)) && isMinchaAfterSunsetBeforeTzeit) {
                currentJewishDateInfo.back();// edge case for mincha after sunset but before tzeit so date has changed
            }
            if (mContext != null && prayer.equals(mContext.getString(R.string.arvit)) && isArvitAfterPlagBeforeSunset) {
                currentJewishDateInfo.forward();// edge case for arvit after plag but before sunset so date hasn't changed
            }
            JewishDateInfo intentDate = getSunsetBasedJewishDateInfo();
            Intent intent = new Intent(mContext, SiddurViewActivity.class)
                    .putExtra("prayer", prayer)
                    .putExtra("JewishDay", intentDate.getJewishCalendar().getJewishDayOfMonth())
                    .putExtra("JewishMonth", intentDate.getJewishCalendar().getJewishMonth())
                    .putExtra("JewishYear", intentDate.getJewishCalendar().getJewishYear())
                    .putExtra("masechtas", selectedMasechtot)
                    .putExtra("itemsForMeyinShalosh", selectedShaloshItems)
                    .putExtra("isNightTikkunChatzot", isNightTikkunChatzot)
                    .putExtra("isAfterSunrise", Instant.now().isAfter(currentZmanimCalendar.getSunrise()))// only used for selichot
                    .putExtra("isAfterChatzot", currentZmanimCalendar.isNowAfterHalachicSolarMidnight());// used for kriat shema she'al hamita and selichot
            if (forNextDay) {
                sJewishDateInfo.back();
            }
            if (prayer.equals(mContext.getString(R.string.mincha)) && isMinchaAfterSunsetBeforeTzeit) {
                currentJewishDateInfo.forward();
            }
            if (prayer.equals(mContext.getString(R.string.arvit)) && isArvitAfterPlagBeforeSunset) {
                currentJewishDateInfo.back();
            }

            if ((intentDate.getJewishCalendar().getYomTovIndex() == JewishCalendar.PURIM ||
                    intentDate.getJewishCalendar().getYomTovIndex() == JewishCalendar.SHUSHAN_PURIM ||
                    intentDate.isPurimMeshulash())
                    && !prayer.equals(mContext.getString(R.string.birchat_meyin_shalosh))// no text for purim in birchat meyin shalosh unlike birchat hamazon
                    && !prayer.equals(mContext.getString(R.string.birchat_levana))
                    && !prayer.equals(mContext.getString(R.string.tefilat_haderech))
                    && !prayer.equals(mContext.getString(R.string.seder_siyum_masechet))
                    && !prayer.equals(mContext.getString(R.string.tikkun_chatzot))
                    && !prayer.equals(mContext.getString(R.string.kriatShema))) {// if the prayer is dependent on isMukafChoma, we ask the user
                SharedPreferences.Editor sharedPreferences = mContext.getSharedPreferences(SHARED_PREF, MODE_PRIVATE).edit();
                new MaterialAlertDialogBuilder(mContext)
                        .setTitle(R.string.are_you_in_a_walled_mukaf_choma_city)
                        .setMessage(R.string.are_you_located_in_a_walled_mukaf_choma_city_from_the_time_of_yehoshua_bin_nun)
                        .setPositiveButton(mContext.getString(R.string.yes) + " (" + mContext.getString(R.string.jerusalem) + ")", (dialog, which) -> {
                            sharedPreferences
                                    .putBoolean("isMukafChoma", true)
                                    .putBoolean("isSafekMukafChoma", false).apply();
                            startActivity(intent);
                        })
                        .setNeutralButton(R.string.safek_doubt, (dialog, which) -> {
                            sharedPreferences
                                    .putBoolean("isMukafChoma", false)
                                    .putBoolean("isSafekMukafChoma", true).apply();
                            startActivity(intent);
                        })
                        .setNegativeButton(mContext.getString(R.string.no), (dialog, which) -> {
                            sharedPreferences
                                    .putBoolean("isMukafChoma", false)
                                    .putBoolean("isSafekMukafChoma", false).apply();
                            startActivity(intent);
                        })
                        .show();
            } else {
                startActivity(intent);
            }
        }
    }

    private void initMenu() {
        if (materialToolbar == null) {
            return;
        }
        if (mContext != null) {
            materialToolbar.setTitle(mContext.getString(R.string.show_siddur));
            materialToolbar.setSubtitle(mContext.getString(R.string.short_app_name));
        }
        // materialToolbar.setNavigationIcon(AppCompatResources.getDrawable(mContext, R.drawable.baseline_arrow_back_24)); // if you want to show the back button
        // materialToolbar.setNavigationOnClickListener(v -> finish());
        materialToolbar.getMenu().clear();
        materialToolbar.inflateMenu(R.menu.siddur_chooser_menu);
        materialToolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.jerDirection) {
                startActivity(new Intent(mContext, JerusalemDirectionMapsActivity.class));
            }
            return false;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        initMenu();
        if (mActivity != null && mActivity.findViewById(R.id.siddur_preferences_container) != null) {
            updateView();
        }
        if (mCalendarButton != null) {
            mCalendarButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, Utils.getCurrentCalendarDrawable(sSettingsPreferences, sCurrentDateShown));
        }
    }

    private void setupButtons() {
        setupPreviousDayButton();
        setupCalendarButton();
        setupNextDayButton();
        if (binding != null) {
            dateButtons = binding.dateButtons;
        }
    }

    /**
     * Sets up the previous day button
     */
    private void setupPreviousDayButton() {
        if (binding != null) {
            Button previousDate = binding.prevDay;
            previousDate.setOnClickListener(v -> {
                sCurrentDateShown = sCurrentDateShown.minusDays(1);
                sROZmanimCalendar.setLocalDate(sCurrentDateShown);
                sJewishDateInfo.setLocalDate(sCurrentDateShown);
                updateView();
                MainFragmentManagerActivity.refreshSidebar();
                mCalendarButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, Utils.getCurrentCalendarDrawable(sSettingsPreferences, sCurrentDateShown));
            });
        }
    }

    /**
     * Sets up the next day button
     */
    private void setupNextDayButton() {
        if (binding != null) {
            Button nextDate = binding.nextDay;
            nextDate.setOnClickListener(v -> {
                sCurrentDateShown = sCurrentDateShown.plusDays(1);
                sROZmanimCalendar.setLocalDate(sCurrentDateShown);
                sJewishDateInfo.setLocalDate(sCurrentDateShown);
                updateView();
                MainFragmentManagerActivity.refreshSidebar();
                mCalendarButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, Utils.getCurrentCalendarDrawable(sSettingsPreferences, sCurrentDateShown));
            });
        }
    }

    /**
     * Setup the calendar button to show a DatePickerDialog with an additional button to switch the calendar to the hebrew one.
     */
    private void setupCalendarButton() {
        if (binding != null) {
            mCalendarButton = binding.calendar;

            mCalendarButton.setOnClickListener(v -> {
                MaterialDatePicker.Builder<Long> builder = MaterialDatePicker.Builder.datePicker();
                MaterialDatePicker<Long> materialDatePicker = builder
                        .setPositiveButtonText(R.string.ok)
                        .setNegativeButtonText(R.string.switch_calendar)
                        .setSelection(sCurrentDateShown.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                        .build();
                materialDatePicker.addOnPositiveButtonClickListener(selection -> {
                    // Convert the UTC milliseconds selection directly to a LocalDate
                    sCurrentDateShown = Instant.ofEpochMilli(selection)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate();
                    sROZmanimCalendar.setLocalDate(sCurrentDateShown);
                    sJewishDateInfo.setLocalDate(sCurrentDateShown);
                    sROZmanimCalendar.setLocalDate(sCurrentDateShown);
                    sJewishDateInfo.setLocalDate(sCurrentDateShown);
                    updateView();
                    MainFragmentManagerActivity.refreshSidebar();
                    mCalendarButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, Utils.getCurrentCalendarDrawable(sSettingsPreferences, sCurrentDateShown));
                });
                DatePickerDialog.OnDateSetListener onDateSetListener = (view, year, month, day) -> {
                    LocalDate userChosenDate = LocalDate.of(year, month, day);
                    sROZmanimCalendar.setLocalDate(userChosenDate);
                    sJewishDateInfo.setLocalDate(userChosenDate);
                    sCurrentDateShown = userChosenDate;
                    updateView();
                    MainFragmentManagerActivity.refreshSidebar();
                    mCalendarButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, Utils.getCurrentCalendarDrawable(sSettingsPreferences, sCurrentDateShown));
                };
                materialDatePicker.addOnNegativeButtonClickListener(selection -> {
                    HebrewDayMonthYearPickerDialog hdmypd = null;
                    if (mActivity != null) {
                        hdmypd = new HebrewDayMonthYearPickerDialog(materialDatePicker, mActivity.getSupportFragmentManager(), MainFragmentManagerActivity.sJewishDateInfo.getJewishCalendar());
                    }
                    if (hdmypd != null) {
                        hdmypd.updateDate(sJewishDateInfo.getJewishCalendar().getLocalDate());
                        hdmypd.setListener(onDateSetListener);
                        hdmypd.show(mActivity.getSupportFragmentManager(), null);
                    }
                });
                if (mActivity != null) {
                    materialDatePicker.show(mActivity.getSupportFragmentManager(), null);
                }
            });

            mCalendarButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, Utils.getCurrentCalendarDrawable(sSettingsPreferences, sCurrentDateShown));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        dateButtons = null;
    }
}