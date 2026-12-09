package com.ej.rovadiahyosefcalendar.activities;

import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;

import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.ej.rovadiahyosefcalendar.BuildConfig;
import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.classes.AppLog;
import com.ej.rovadiahyosefcalendar.classes.DeveloperEmail;
import com.ej.rovadiahyosefcalendar.classes.ExceptionHandler;

/**
 * Shows a text the user may send to the developers (Share: an email with the app's version and the device): a crash, the
 * notifications' debug log, or the app's own log (isAppLog: read here).
 */
public class ShowErrorActivity extends AppCompatActivity {
    /** The most of a text put in an email (characters): more than some email apps take in one. */
    private static final int MAX_SHARED_CHARS = 300_000;
    /** The tags of the app log the user chose to see (default: the app's own, AppLog.APP_TAGS). */
    private static final String PREF_TAGS = "appLogTags";

    /** The app log as read, before it is kept to the chosen tags (null: not the app log, or not read yet). */
    private String fullLog;

    private Set<String> chosenTags() {
        return new HashSet<>(PreferenceManager.getDefaultSharedPreferences(this).getStringSet(PREF_TAGS, AppLog.APP_TAGS));
    }

    private void showChosenTags(TextView error) {
        Set<String> chosen = chosenTags();
        Map<String, Integer> tags = AppLog.tags(fullLog);
        int shown = 0, lines = 0;
        for (Map.Entry<String, Integer> e : tags.entrySet()) {
            lines += e.getValue();
            if (chosen.contains(e.getKey())) shown += e.getValue();
        }
        ((Button) findViewById(R.id.chooseTags)).setText(getString(R.string.app_log_tags_shown, shown, lines));
        error.setText(AppLog.filter(fullLog, chosen));
    }

    /** A box per tag in the log (with its number of lines): the app's first, then the system's and the libraries'. */
    private void chooseTags(TextView error) {
        Map<String, Integer> tags = AppLog.tags(fullLog);
        String[] names = tags.keySet().toArray(new String[0]);
        String[] labels = new String[names.length];
        boolean[] checked = new boolean[names.length];
        Set<String> chosen = chosenTags();
        for (int i = 0; i < names.length; i++) {
            labels[i] = names[i] + " (" + tags.get(names[i]) + ")";
            checked[i] = chosen.contains(names[i]);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.app_log_choose_tags)
                .setMultiChoiceItems(labels, checked, (d, i, isChecked) -> {
                    if (isChecked) chosen.add(names[i]); else chosen.remove(names[i]);
                })
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    PreferenceManager.getDefaultSharedPreferences(this).edit().putStringSet(PREF_TAGS, chosen).apply();
                    showChosenTags(error);
                })
                .setNeutralButton(R.string.app_log_app_tags, (d, w) -> {
                    PreferenceManager.getDefaultSharedPreferences(this).edit().remove(PREF_TAGS).apply();
                    showChosenTags(error);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        Thread.setDefaultUncaughtExceptionHandler(new ExceptionHandler(this));
        setContentView(R.layout.activity_show_error);
        TextView error = findViewById(R.id.error);
        boolean isAppLog = getIntent().getBooleanExtra("isAppLog", false);
        if (isAppLog) {
            setTitle(R.string.app_log);
            new Thread(() -> {
                String log = AppLog.read();
                runOnUiThread(() -> {
                    fullLog = log;
                    Button tags = findViewById(R.id.chooseTags);
                    tags.setVisibility(View.VISIBLE);
                    tags.setOnClickListener(v -> chooseTags(error));
                    showChosenTags(error);
                });
            }).start();
        } else {
            error.setText(getIntent().getStringExtra("error"));
        }
        findViewById(R.id.share).setOnClickListener(v -> {
            String text = error.getText().toString();
            if (text.length() > MAX_SHARED_CHARS) text = text.substring(text.length() - MAX_SHARED_CHARS);// the latest part
            DeveloperEmail.compose(this, DeveloperEmail.SUBJECT + (isAppLog ? " - app log" : " - error"),
                    "App " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + "), Android " + Build.VERSION.RELEASE
                            + ", " + Build.MANUFACTURER + " " + Build.MODEL + "\n\n" + text);
        });
        if (getIntent().getBooleanExtra("isNotifDebug", false)) {
            Button deleteLogs = findViewById(R.id.deleteLogs);
            deleteLogs.setVisibility(View.VISIBLE);
            deleteLogs.setOnClickListener(v -> {
                error.setText("");
                getSharedPreferences(SHARED_PREF, MODE_PRIVATE).edit().putString("debugNotifs", "").apply();
            });
        }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.error_layout), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }
}