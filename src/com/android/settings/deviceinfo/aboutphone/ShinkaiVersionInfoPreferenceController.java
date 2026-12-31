/*
 * Copyright (C) 2026 Shinkai Project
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

package com.android.settings.deviceinfo.aboutphone;

import android.content.Context;
import android.os.SystemProperties;
import android.text.TextUtils;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

public class ShinkaiVersionInfoPreferenceController extends BasePreferenceController {

    private static final String PROP_SHINKAI_VERSION = "shinkai.version";
    private static final String PROP_RO_SHINKAI_VERSION = "ro.shinkai.version";

    public ShinkaiVersionInfoPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        String version = SystemProperties.get(PROP_SHINKAI_VERSION, "");
        if (TextUtils.isEmpty(version)) {
            version = SystemProperties.get(PROP_RO_SHINKAI_VERSION, "");
        }
        return TextUtils.isEmpty(version)
                ? mContext.getString(R.string.unknown)
                : version;
    }
}
