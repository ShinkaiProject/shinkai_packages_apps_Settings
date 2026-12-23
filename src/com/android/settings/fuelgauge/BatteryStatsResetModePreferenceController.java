package com.android.settings.fuelgauge;

import android.content.Context;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.settings.core.BasePreferenceController;

public class BatteryStatsResetModePreferenceController extends BasePreferenceController
        implements Preference.OnPreferenceChangeListener {

    public static final String KEY_RESET_ON_FULL_ONLY = "battery_stats_reset_on_full_only";

    public BatteryStatsResetModePreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    public static boolean isResetOnFullChargeOnly(Context context) {
        return Settings.Global.getInt(
                context.getContentResolver(), KEY_RESET_ON_FULL_ONLY, 0) == 1;
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public void updateState(Preference preference) {
        if (preference instanceof ListPreference listPreference) {
            final int mode = Settings.Global.getInt(
                    mContext.getContentResolver(), KEY_RESET_ON_FULL_ONLY, 0);
            final String value = String.valueOf(mode);
            listPreference.setValue(value);
            listPreference.setSummary(listPreference.getEntry());
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference instanceof ListPreference listPreference) {
            final String value = String.valueOf(newValue);
            final int intValue;
            try {
                intValue = Integer.parseInt(value);
            } catch (NumberFormatException e) {
                return false;
            }
            Settings.Global.putInt(
                    mContext.getContentResolver(), KEY_RESET_ON_FULL_ONLY, intValue);
            final int index = listPreference.findIndexOfValue(value);
            if (index >= 0) {
                listPreference.setSummary(listPreference.getEntries()[index]);
            }
            return true;
        }
        return false;
    }
}
