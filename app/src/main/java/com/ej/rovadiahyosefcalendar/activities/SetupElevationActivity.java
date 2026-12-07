package com.ej.rovadiahyosefcalendar.activities;

import com.ej.rovadiahyosefcalendar.classes.ElevationSetting;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sCurrentLocationName;

import android.content.SharedPreferences;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Lets the user choose the elevation used for the current location: none (Mishor, sea level), typed in, or the ground height
 * from the ROYZmanim refraction server's terrain (hanetz.royzmanim.com: the terrain its horizons use).
 * Opened from the location dialog and the elevation zeman's dialog. The zemanim screen reads the new value when it comes back
 * to the front. (The visible sunrise doesn't depend on this: it comes from the refraction server's terrain horizon.)
 */
public class SetupElevationActivity extends AppCompatActivity {

    private SharedPreferences mSharedPreferences;
    private Button mMishorButton;
    private Button mManualButton;
    private Button mServerElevationButton;
    private ProgressBar mProgressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_setup_elevation);
        mSharedPreferences = getSharedPreferences(SHARED_PREF, MODE_PRIVATE);

        MaterialToolbar materialToolbar = findViewById(R.id.topAppBar);
        materialToolbar.setNavigationIcon(AppCompatResources.getDrawable(this, R.drawable.baseline_arrow_back_24));
        materialToolbar.setNavigationOnClickListener(v -> finish());
        if (Utils.isLocaleHebrew(this)) {
            materialToolbar.setSubtitle("");
        }
        materialToolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.help) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.help_using_this_app)
                        .setPositiveButton(R.string.ok, null)
                        .setMessage(R.string.helper_text)
                        .show();
                return true;
            }
            return false;
        });

        TextView setupHeader = findViewById(R.id.setup_header);
        setupHeader.setPaintFlags(setupHeader.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        showCurrentElevation();

        mProgressBar = findViewById(R.id.progressBarElevation);
        mMishorButton = findViewById(R.id.mishor);
        mManualButton = findViewById(R.id.manual);
        mServerElevationButton = findViewById(R.id.serverElevationButton);

        mMishorButton.setOnClickListener(v -> {
            mSharedPreferences.edit()
                    .putString("elevation" + sCurrentLocationName, "0")// some readers (the widget, the watch) don't check the setting
                    .putString(ElevationSetting.SOURCE_KEY_PREFIX + sCurrentLocationName, ElevationSetting.SOURCE_USER)
                    .putBoolean("isSetup", true).apply();
            ElevationSetting.set(this, false);// mishor: neither the ground elevation nor the terrain horizon
            finish();
        });

        mManualButton.setOnClickListener(v -> showManualElevationDialog());

        mServerElevationButton.setOnClickListener(v -> {
            disableButtons();
            mProgressBar.setVisibility(View.VISIBLE);
            mSharedPreferences.edit()
                    .putBoolean("isSetup", true).apply();
            ElevationSetting.set(this, true);
            LocationResolver locationResolver = new LocationResolver(this, this);
            new Thread(() -> locationResolver.getElevationFromWebService(new Handler(getMainLooper()), null, this::finish)).start();
        });

        // keep the last button above the navigation bar
        View content = findViewById(R.id.setup_elevation_content);
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(insets.left, v.getPaddingTop(), insets.right, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /** "Elevation: 23 meters" (or Mishor) for the current location, so the user knows what is set before changing it. */
    private void showCurrentElevation() {
        TextView current = findViewById(R.id.current_elevation);
        String value = ElevationSetting.isEnabled(this)
                ? mSharedPreferences.getString("elevation" + sCurrentLocationName, "0") + " " + getString(R.string.meters)
                : getString(R.string.mishor_sea_level);
        current.setText(sCurrentLocationName + "\n" + getString(R.string.elevation) + " " + value + temporaryElevationNote());
    }

    /**
     * For AWS's stand-in: that it is temporary, and when the ROYZmanim terrain server expected its own height to be ready (it
     * replaces the stand-in then, and the times move with it). Empty for any other elevation.
     */
    private String temporaryElevationNote() {
        if (!ElevationSetting.isEnabled(this) || !ElevationSetting.hasTemporaryElevation(mSharedPreferences, sCurrentLocationName)) {
            return "";
        }
        long readyAt = mSharedPreferences.getLong(ElevationSetting.READY_AT_KEY_PREFIX + sCurrentLocationName, 0);
        long left = readyAt - System.currentTimeMillis();
        if (left <= 0) {
            return "\n" + getString(R.string.elevation_temporary);
        }
        int minutes = (int) Math.max(1, Math.round(left / 60000.0));
        return "\n" + getResources().getQuantityString(R.plurals.elevation_temporary_ready_in, minutes, minutes);
    }

    private void showManualElevationDialog() {
        final EditText input = new EditText(this);
        input.setGravity(Gravity.CENTER_HORIZONTAL);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint(R.string.enter_elevation_in_meters);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.enter_elevation_in_meters)
                .setView(input)
                .setPositiveButton(R.string.ok, (dialog, which) -> {
                    String elevation = input.getText().toString();
                    if (!elevation.matches("[0-9]+(\\.[0-9]+)?")) {// a whole or decimal number of meters, e.g. 30 or 30.5
                        Toast.makeText(this, R.string.please_enter_a_valid_value_for_example_30_or_30_0, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    mSharedPreferences.edit()
                            .putString("elevation" + sCurrentLocationName, elevation)
                            .putString(ElevationSetting.SOURCE_KEY_PREFIX + sCurrentLocationName, ElevationSetting.SOURCE_USER)
                            .putBoolean("isSetup", true).apply();
                    ElevationSetting.set(this, true);
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void disableButtons() {
        mMishorButton.setEnabled(false);
        mManualButton.setEnabled(false);
        mServerElevationButton.setEnabled(false);
    }
}
