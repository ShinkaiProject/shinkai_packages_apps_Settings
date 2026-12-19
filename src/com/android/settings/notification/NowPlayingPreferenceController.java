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

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

public class NowPlayingPreferenceController extends BasePreferenceController {

    private static final String PIXEL_NOW_PLAYING_PACKAGE =
            "com.google.android.apps.pixel.nowplaying";

    public NowPlayingPreferenceController(@NonNull Context context, @NonNull String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return getPixelNowPlayingLaunchIntent() != null ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    @NonNull
    public CharSequence getSummary() {
        return mContext.getText(R.string.now_playing_main_switch_title);
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        if (!TextUtils.equals(preference.getKey(), getPreferenceKey())) {
            return super.handlePreferenceTreeClick(preference);
        }
        final Intent launchIntent = getPixelNowPlayingLaunchIntent();
        if (launchIntent != null) {
            final ContentResolver resolver = mContext.getContentResolver();
            if (Settings.Secure.getInt(resolver, Settings.Secure.NOW_PLAYING_ENABLED, 0) == 0) {
                Settings.Secure.putInt(resolver, Settings.Secure.NOW_PLAYING_ENABLED, 1);
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(launchIntent);
            return true;
        }
        return false;
    }

    @Nullable
    private Intent getPixelNowPlayingLaunchIntent() {
        return mContext.getPackageManager().getLaunchIntentForPackage(PIXEL_NOW_PLAYING_PACKAGE);
    }
}
