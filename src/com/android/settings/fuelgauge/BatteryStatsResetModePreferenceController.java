package com.android.settings.fuelgauge;

import android.content.Context;
import android.os.SystemProperties;

import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.settings.core.BasePreferenceController;

public class BatteryStatsResetModePreferenceController extends BasePreferenceController
        implements Preference.OnPreferenceChangeListener {

    private static final String PROP_RESET_ON_FULL_ONLY = "persist.sys.battery.reset_on_full_only";

    public BatteryStatsResetModePreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public void updateState(Preference preference) {
        if (preference instanceof ListPreference listPreference) {
            final String value = String.valueOf(
                    SystemProperties.getInt(PROP_RESET_ON_FULL_ONLY, 0));
            listPreference.setValue(value);
            listPreference.setSummary(listPreference.getEntry());
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference instanceof ListPreference listPreference) {
            final String value = String.valueOf(newValue);
            SystemProperties.set(PROP_RESET_ON_FULL_ONLY, value);
            final int index = listPreference.findIndexOfValue(value);
            if (index >= 0) {
                listPreference.setSummary(listPreference.getEntries()[index]);
            }
            return true;
        }
        return false;
    }
}
