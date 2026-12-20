/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.settings.notification;

import android.app.settings.SettingsEnums;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.widget.CompoundButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.android.settingslib.widget.MainSwitchPreference;

import org.json.JSONArray;
import org.json.JSONObject;

@SearchIndexable
public class NowPlayingSettings extends DashboardFragment
        implements CompoundButton.OnCheckedChangeListener {

    private static final String TAG = "NowPlayingSettings";
    private static final String ACTION_RECOGNIZE =
            "com.android.systemui.nowplaying.ACTION_RECOGNIZE";
    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";

    private static final String KEY_ENABLED = "shinkai_now_playing_enabled";
    private static final String KEY_LOCKSCREEN_BUTTON = "now_playing_lockscreen_button";
    private static final String KEY_AUTO_DETECT = "now_playing_auto_detect";
    private static final String KEY_IDENTIFY_NOW = "now_playing_identify_now";
    private static final String KEY_HISTORY_CATEGORY = "now_playing_history_category";
    private static final String KEY_CLEAR_HISTORY = "now_playing_clear_history";

    private MainSwitchPreference mMainSwitch;
    private SwitchPreferenceCompat mLockscreenButtonPref;
    private SwitchPreferenceCompat mAutoDetectPref;
    private Preference mIdentifyNowPref;
    private PreferenceCategory mHistoryCategory;
    private Preference mClearHistoryPref;

    private final ContentObserver mHistoryObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange, @Nullable Uri uri) {
                    refreshHistory();
                }
            };

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.SOUND;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.now_playing_settings;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);

        final ContentResolver resolver = requireContext().getContentResolver();
        final boolean enabled = Settings.Secure.getInt(
                resolver, Settings.Secure.NOW_PLAYING_ENABLED, 1) == 1;
        final boolean lockscreenBtn = Settings.Secure.getInt(
                resolver, Settings.Secure.NOW_PLAYING_LOCKSCREEN_BUTTON, 1) == 1;
        final boolean autoDetect = Settings.Secure.getInt(
                resolver, Settings.Secure.NOW_PLAYING_AUTO_DETECT, 0) == 1;

        mMainSwitch = findPreference(KEY_ENABLED);
        mLockscreenButtonPref = findPreference(KEY_LOCKSCREEN_BUTTON);
        mAutoDetectPref = findPreference(KEY_AUTO_DETECT);
        mIdentifyNowPref = findPreference(KEY_IDENTIFY_NOW);
        mHistoryCategory = findPreference(KEY_HISTORY_CATEGORY);
        mClearHistoryPref = findPreference(KEY_CLEAR_HISTORY);

        if (mMainSwitch != null) {
            mMainSwitch.setChecked(enabled);
            mMainSwitch.addOnSwitchChangeListener(this);
        }

        if (mLockscreenButtonPref != null) {
            mLockscreenButtonPref.setChecked(lockscreenBtn);
            mLockscreenButtonPref.setOnPreferenceChangeListener((pref, newValue) -> {
                final boolean checked = Boolean.TRUE.equals(newValue);
                Settings.Secure.putInt(
                        resolver,
                        Settings.Secure.NOW_PLAYING_LOCKSCREEN_BUTTON,
                        checked ? 1 : 0);
                return true;
            });
        }

        if (mAutoDetectPref != null) {
            mAutoDetectPref.setChecked(autoDetect);
            mAutoDetectPref.setOnPreferenceChangeListener((pref, newValue) -> {
                final boolean checked = Boolean.TRUE.equals(newValue);
                Settings.Secure.putInt(
                        resolver,
                        Settings.Secure.NOW_PLAYING_AUTO_DETECT,
                        checked ? 1 : 0);
                return true;
            });
        }

        if (mIdentifyNowPref != null) {
            mIdentifyNowPref.setOnPreferenceClickListener(pref -> {
                final Intent intent = new Intent(ACTION_RECOGNIZE);
                intent.setPackage(SYSTEMUI_PACKAGE);
                requireContext().sendBroadcast(intent);
                Toast.makeText(
                        requireContext(),
                        R.string.now_playing_identify_now_toast,
                        Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        if (mClearHistoryPref != null) {
            mClearHistoryPref.setOnPreferenceClickListener(pref -> {
                Settings.Secure.putString(resolver, Settings.Secure.NOW_PLAYING_HISTORY, "");
                refreshHistory();
                return true;
            });
        }

        updateDependentEnabled(enabled);
        refreshHistory();
    }

    @Override
    public void onStart() {
        super.onStart();
        requireContext().getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.NOW_PLAYING_HISTORY),
                false,
                mHistoryObserver);
        refreshHistory();
    }

    @Override
    public void onStop() {
        super.onStop();
        requireContext().getContentResolver().unregisterContentObserver(mHistoryObserver);
    }

    @Override
    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
        Settings.Secure.putInt(
                requireContext().getContentResolver(),
                Settings.Secure.NOW_PLAYING_ENABLED,
                isChecked ? 1 : 0);
        updateDependentEnabled(isChecked);
    }

    private void updateDependentEnabled(boolean enabled) {
        if (mLockscreenButtonPref != null) {
            mLockscreenButtonPref.setEnabled(enabled);
        }
        if (mAutoDetectPref != null) {
            mAutoDetectPref.setEnabled(enabled);
        }
        if (mIdentifyNowPref != null) {
            mIdentifyNowPref.setEnabled(enabled);
        }
    }

    private void refreshHistory() {
        final Context context = getContext();
        if (context == null || mHistoryCategory == null) {
            return;
        }
        mHistoryCategory.removeAll();

        final String raw = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.NOW_PLAYING_HISTORY);
        JSONArray array = null;
        if (!TextUtils.isEmpty(raw)) {
            try {
                array = new JSONArray(raw);
            } catch (Exception ignored) {
                array = null;
            }
        }

        if (array == null || array.length() == 0) {
            final Preference emptyPref = new Preference(context);
            emptyPref.setTitle(R.string.now_playing_history_empty);
            emptyPref.setSelectable(false);
            mHistoryCategory.addPreference(emptyPref);
            if (mClearHistoryPref != null) {
                mClearHistoryPref.setVisible(false);
            }
            return;
        }

        final long now = System.currentTimeMillis();
        for (int i = 0; i < array.length(); i++) {
            final JSONObject obj = array.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            final String title = obj.optString("title", "");
            final String artist = obj.optString("artist", "");
            final String url = obj.optString("url", "");
            final long timestamp = obj.optLong("timestamp", 0L);
            if (TextUtils.isEmpty(title)) {
                continue;
            }

            final Preference item = new Preference(context);
            item.setTitle(title);
            final CharSequence relTime = timestamp > 0L
                    ? DateUtils.getRelativeTimeSpanString(
                            timestamp, now, DateUtils.MINUTE_IN_MILLIS)
                    : "";
            item.setSummary(TextUtils.isEmpty(relTime) ? artist : artist + " \u2022 " + relTime);
            item.setOnPreferenceClickListener(pref -> {
                final String targetUrl = !TextUtils.isEmpty(url)
                        ? url
                        : "https://www.google.com/search?q=" + Uri.encode(title + " " + artist);
                final Intent viewIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl));
                context.startActivity(viewIntent);
                return true;
            });
            mHistoryCategory.addPreference(item);
        }

        if (mClearHistoryPref != null) {
            mClearHistoryPref.setVisible(true);
        }
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.now_playing_settings);
}
