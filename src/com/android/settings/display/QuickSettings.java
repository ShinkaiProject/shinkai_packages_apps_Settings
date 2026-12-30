/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * Compact media player toggle key adapted from Evolution-X's "Evolver: Bring in features from
 * rising [SQUASH]" by minaripenguin <minaripenguin@users.noreply.github.com>.
 *
 * Data usage reset cycle controls adapted from Lunaris-AOSP's "base/Settings: Add support for
 * daily and weekly data usage cycles" by Ido Ben-Hur <idoybh2@gmail.com>, Pranav Vashi
 * <neobuddy89@gmail.com> and Ghosuto <clash.raja10@gmail.com>.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.display;

import android.app.settings.SettingsEnums;
import android.content.ContentResolver;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

@SearchIndexable
public class QuickSettings extends DashboardFragment {
    private static final String TAG = "QuickSettings";
    private static final String KEY_QS_SINGLE_TONE = "qs_single_tone";
    private static final String KEY_QS_ONEUI_LAYOUT = "qs_oneui_layout";
    private static final String KEY_DISABLE_SPLIT_SHADE = "qs_disable_split_shade";
    private static final String KEY_COMPACT_MEDIA_PLAYER = "qs_compact_media_player_mode";
    private static final String KEY_MEDIA_PLAYER_POSITION = "qs_media_player_position";
    private static final String KEY_BRIGHTNESS_SLIDER_MODE = "qs_show_brightness_slider";
    private static final String KEY_BRIGHTNESS_SLIDER_POSITION = "qs_brightness_slider_position";
    private static final String KEY_SHOW_AUTO_BRIGHTNESS = "qs_show_auto_brightness";
    private static final String KEY_VOLUME_SLIDER_MODE = "qs_show_volume_slider";
    private static final String KEY_VOLUME_SLIDER_POSITION = "qs_volume_slider_position";
    private static final String KEY_SHOW_RINGER_MODE = "qs_show_ringer_mode";
    private static final String KEY_SHOW_DATA_USAGE = "qs_show_data_usage_tile";
    private static final String KEY_DATA_USAGE_CYCLE = "qs_data_usage_cycle";

    private static final int DEFAULT_QS_SINGLE_TONE = 0;
    private static final int DEFAULT_QS_ONEUI_LAYOUT = 0;
    private static final int DEFAULT_DISABLE_SPLIT_SHADE = 0;
    private static final int DEFAULT_MEDIA_PLAYER_POSITION = 0;
    private static final int DEFAULT_BRIGHTNESS_SLIDER_MODE = 1;
    private static final int DEFAULT_VOLUME_SLIDER_MODE = 0;
    private static final int DEFAULT_SLIDER_POSITION = 0;
    private static final int DEFAULT_SHOW_AUTO_BRIGHTNESS = 0;
    private static final int DEFAULT_SHOW_RINGER_MODE = 0;
    private static final int DEFAULT_SHOW_DATA_USAGE = 0;
    private static final int DEFAULT_DATA_USAGE_CYCLE = 0;
    private static final int SLIDER_MODE_NEVER = 0;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.PAGE_UNKNOWN;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.quick_settings;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);
        bindSwitch(KEY_QS_SINGLE_TONE);
        bindSwitch(KEY_QS_ONEUI_LAYOUT);
        bindSwitch(KEY_DISABLE_SPLIT_SHADE);
        bindSwitch(KEY_COMPACT_MEDIA_PLAYER);
        bindList(KEY_MEDIA_PLAYER_POSITION);
        bindList(KEY_BRIGHTNESS_SLIDER_MODE);
        bindList(KEY_BRIGHTNESS_SLIDER_POSITION);
        bindSwitch(KEY_SHOW_AUTO_BRIGHTNESS);
        bindList(KEY_VOLUME_SLIDER_MODE);
        bindList(KEY_VOLUME_SLIDER_POSITION);
        bindSwitch(KEY_SHOW_RINGER_MODE);
        bindSwitch(KEY_SHOW_DATA_USAGE);
        bindList(KEY_DATA_USAGE_CYCLE);
    }

    private void bindSwitch(String key) {
        ContentResolver cr = requireContext().getContentResolver();
        SwitchPreferenceCompat preference = findPreference(key);
        if (preference == null) return;
        preference.setPersistent(false);
        preference.setOnPreferenceChangeListener((p, value) -> {
            Settings.System.putIntForUser(
                    cr,
                    key,
                    Boolean.TRUE.equals(value) ? 1 : 0,
                    UserHandle.USER_CURRENT);
            if (KEY_SHOW_DATA_USAGE.equals(key)) {
                updateDataUsageCycleEnabled();
            }
            return true;
        });
    }

    private void bindList(String key) {
        ContentResolver cr = requireContext().getContentResolver();
        ListPreference preference = findPreference(key);
        if (preference == null) return;
        preference.setPersistent(false);
        preference.setOnPreferenceChangeListener((p, value) -> {
            String stringValue = String.valueOf(value);
            int intValue;
            try {
                intValue = Integer.parseInt(stringValue);
            } catch (NumberFormatException e) {
                return false;
            }
            Settings.System.putIntForUser(cr, key, intValue, UserHandle.USER_CURRENT);
            updateListSummary(preference, stringValue);
            if (KEY_BRIGHTNESS_SLIDER_MODE.equals(key)) {
                updateBrightnessControlsEnabled(intValue);
            } else if (KEY_VOLUME_SLIDER_MODE.equals(key)) {
                updateVolumeControlsEnabled(intValue);
            }
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        bindChecked(KEY_QS_SINGLE_TONE, DEFAULT_QS_SINGLE_TONE);
        bindChecked(KEY_QS_ONEUI_LAYOUT, DEFAULT_QS_ONEUI_LAYOUT);
        bindChecked(KEY_DISABLE_SPLIT_SHADE, DEFAULT_DISABLE_SPLIT_SHADE);
        bindChecked(KEY_COMPACT_MEDIA_PLAYER, 0);
        bindListValue(KEY_MEDIA_PLAYER_POSITION, DEFAULT_MEDIA_PLAYER_POSITION);
        int brightnessMode = bindListValue(
                KEY_BRIGHTNESS_SLIDER_MODE, DEFAULT_BRIGHTNESS_SLIDER_MODE);
        bindListValue(KEY_BRIGHTNESS_SLIDER_POSITION, DEFAULT_SLIDER_POSITION);
        bindChecked(KEY_SHOW_AUTO_BRIGHTNESS, DEFAULT_SHOW_AUTO_BRIGHTNESS);
        int volumeMode = bindListValue(KEY_VOLUME_SLIDER_MODE, DEFAULT_VOLUME_SLIDER_MODE);
        bindListValue(KEY_VOLUME_SLIDER_POSITION, DEFAULT_SLIDER_POSITION);
        bindChecked(KEY_SHOW_RINGER_MODE, DEFAULT_SHOW_RINGER_MODE);
        bindChecked(KEY_SHOW_DATA_USAGE, DEFAULT_SHOW_DATA_USAGE);
        bindListValue(KEY_DATA_USAGE_CYCLE, DEFAULT_DATA_USAGE_CYCLE);
        updateBrightnessControlsEnabled(brightnessMode);
        updateVolumeControlsEnabled(volumeMode);
        updateDataUsageCycleEnabled();
    }

    private void bindChecked(String key, int defaultValue) {
        SwitchPreferenceCompat preference = findPreference(key);
        if (preference == null) return;
        preference.setChecked(
                Settings.System.getIntForUser(
                        requireContext().getContentResolver(),
                        key,
                        defaultValue,
                        UserHandle.USER_CURRENT) != 0);
    }

    private int bindListValue(String key, int defaultValue) {
        ListPreference preference = findPreference(key);
        int value = Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                key,
                defaultValue,
                UserHandle.USER_CURRENT);
        if (preference != null) {
            preference.setValue(String.valueOf(value));
            updateListSummary(preference, String.valueOf(value));
        }
        return value;
    }

    private void updateListSummary(ListPreference preference, String value) {
        int index = preference.findIndexOfValue(value);
        if (index >= 0) {
            preference.setSummary(preference.getEntries()[index]);
        }
    }

    private void updateBrightnessControlsEnabled(int brightnessMode) {
        boolean enabled = brightnessMode != SLIDER_MODE_NEVER;
        ListPreference position = findPreference(KEY_BRIGHTNESS_SLIDER_POSITION);
        if (position != null) {
            position.setEnabled(enabled);
        }
        SwitchPreferenceCompat autoBrightness = findPreference(KEY_SHOW_AUTO_BRIGHTNESS);
        if (autoBrightness != null) {
            autoBrightness.setEnabled(enabled);
        }
    }

    private void updateVolumeControlsEnabled(int volumeMode) {
        boolean enabled = volumeMode != SLIDER_MODE_NEVER;
        ListPreference position = findPreference(KEY_VOLUME_SLIDER_POSITION);
        if (position != null) {
            position.setEnabled(enabled);
        }
        SwitchPreferenceCompat ringer = findPreference(KEY_SHOW_RINGER_MODE);
        if (ringer != null) {
            ringer.setEnabled(enabled);
        }
    }

    private void updateDataUsageCycleEnabled() {
        ListPreference cycle = findPreference(KEY_DATA_USAGE_CYCLE);
        if (cycle == null) return;
        boolean showDataUsage = Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                KEY_SHOW_DATA_USAGE,
                DEFAULT_SHOW_DATA_USAGE,
                UserHandle.USER_CURRENT) != 0;
        cycle.setEnabled(showDataUsage);
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.quick_settings);
}
