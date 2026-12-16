/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.settings.gestures;

import android.app.settings.SettingsEnums;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.internal.R;
import com.android.settings.overlay.FeatureFactory;
import com.android.settingslib.core.instrumentation.MetricsFeatureProvider;

/** Common code for double tap power settings shared between controllers. */
final class DoubleTapPowerSettingsUtils {

    /** Configuration value indicating double tap power button gesture is disabled. */
    static final int DOUBLE_TAP_POWER_DISABLED_MODE = 0;
    /** Configuration value indicating double tap power button gesture should launch camera. */
    static final int DOUBLE_TAP_POWER_LAUNCH_CAMERA_MODE = 1;
    /**
     * Configuration value indicating double tap power button gesture should launch one of many
     * target actions.
     */
    static final int DOUBLE_TAP_POWER_MULTI_TARGET_MODE = 2;

    /** Setting storing whether the double tap power button gesture is enabled. */
    private static final String DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED =
            Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED;

    static final Uri DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED_URI =
            Settings.Secure.getUriFor(DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED);

    /** Setting storing the target action of the double tap power button gesture. */
    private static final String DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION =
            Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE;

    static final Uri DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION_URI =
            Settings.Secure.getUriFor(DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION);

    /** Setting storing the custom app package name for double tap power button gesture. */
    private static final String DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP =
            Settings.Secure.DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP;

    static final Uri DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP_URI =
            Settings.Secure.getUriFor(DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP);

    static final int DOUBLE_TAP_POWER_BUTTON_CAMERA_LAUNCH_VALUE = 0;
    static final int DOUBLE_TAP_POWER_BUTTON_WALLET_LAUNCH_VALUE = 1;
    static final int DOUBLE_TAP_POWER_BUTTON_FLASHLIGHT_VALUE = 2;
    static final int DOUBLE_TAP_POWER_BUTTON_CUSTOM_APP_VALUE = 3;

    static final int ON = 1;
    static final int OFF = 0;

    /**
     * @return true if double tap power button gesture is available.
     */
    public static boolean isMultiTargetDoubleTapPowerButtonGestureAvailable(
            @NonNull Context context) {
        return context.getResources()
                .getInteger(
                        R.integer.config_doubleTapPowerGestureMode)
                == DOUBLE_TAP_POWER_MULTI_TARGET_MODE;
    }

    /**
     * Gets double tap power button gesture enable or disable flag from Settings provider.
     *
     * @param context App context
     * @return true if double tap on the power button gesture is currently enabled.
     */
    public static boolean isDoubleTapPowerButtonGestureEnabled(@NonNull Context context) {
        return Settings.Secure.getInt(
                context.getContentResolver(), DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED, ON)
                == ON;
    }

    /**
     * Sets double tap power button gesture enable or disable flag to Settings provider.
     *
     * @param context App context
     * @param enable  enable or disable double tap power button gesture.
     * @return {@code true} if the setting is updated.
     */
    public static boolean setDoubleTapPowerButtonGestureEnabled(
            @NonNull Context context, boolean enable) {
        getMetricsFeatureProvider().action(
                context, SettingsEnums.ACTION_DOUBLE_TAP_POWER_ENABLED, enable);
        return Settings.Secure.putInt(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED,
                enable ? ON : OFF);
    }

    public static int getDoubleTapPowerButtonGestureAction(@NonNull Context context) {
        return Settings.Secure.getInt(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION,
                context.getResources()
                        .getInteger(
                                com.android.internal.R.integer
                                        .config_doubleTapPowerGestureMultiTargetDefaultAction));
    }

    /**
     * @param context App context
     * @return true if double tap on the power button gesture for camera launch is currently
     * enabled.
     */
    public static boolean isDoubleTapPowerButtonGestureForCameraLaunchEnabled(
            @NonNull Context context) {
        return getDoubleTapPowerButtonGestureAction(context)
                == DOUBLE_TAP_POWER_BUTTON_CAMERA_LAUNCH_VALUE;
    }

    /**
     * @param context App context
     * @return true if double tap on the power button gesture for wallet launch is currently
     * enabled.
     */
    public static boolean isDoubleTapPowerButtonGestureForWalletLaunchEnabled(
            @NonNull Context context) {
        return getDoubleTapPowerButtonGestureAction(context)
                == DOUBLE_TAP_POWER_BUTTON_WALLET_LAUNCH_VALUE;
    }

    /**
     * @param context App context
     * @return true if double tap on the power button gesture for flashlight toggle is currently
     * enabled.
     */
    public static boolean isDoubleTapPowerButtonGestureForFlashlightEnabled(
            @NonNull Context context) {
        return getDoubleTapPowerButtonGestureAction(context)
                == DOUBLE_TAP_POWER_BUTTON_FLASHLIGHT_VALUE;
    }

    /**
     * @param context App context
     * @return true if double tap on the power button gesture for custom app launch is currently
     * enabled.
     */
    public static boolean isDoubleTapPowerButtonGestureForCustomAppEnabled(
            @NonNull Context context) {
        return getDoubleTapPowerButtonGestureAction(context)
                == DOUBLE_TAP_POWER_BUTTON_CUSTOM_APP_VALUE;
    }

    /**
     * Sets double tap power button gesture behavior to launch the camera.
     *
     * @param context App context
     * @return {@code true} if the setting is updated.
     */
    public static boolean setDoubleTapPowerButtonForCameraLaunch(@NonNull Context context) {
        getMetricsFeatureProvider().action(
                context, SettingsEnums.ACTION_DOUBLE_TAP_POWER_BUTTON_BEHAVIOR,
                DOUBLE_TAP_POWER_BUTTON_CAMERA_LAUNCH_VALUE);
        return Settings.Secure.putInt(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION,
                DOUBLE_TAP_POWER_BUTTON_CAMERA_LAUNCH_VALUE);
    }

    /**
     * Sets double tap power button gesture behavior to launch the wallet.
     *
     * @param context App context
     * @return {@code true} if the setting is updated.
     */
    public static boolean setDoubleTapPowerButtonForWalletLaunch(@NonNull Context context) {
        getMetricsFeatureProvider().action(
                context, SettingsEnums.ACTION_DOUBLE_TAP_POWER_BUTTON_BEHAVIOR,
                DOUBLE_TAP_POWER_BUTTON_WALLET_LAUNCH_VALUE);
        return Settings.Secure.putInt(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION,
                DOUBLE_TAP_POWER_BUTTON_WALLET_LAUNCH_VALUE);
    }

    /**
     * Sets double tap power button gesture behavior to toggle flashlight.
     *
     * @param context App context
     * @return {@code true} if the setting is updated.
     */
    public static boolean setDoubleTapPowerButtonForFlashlight(@NonNull Context context) {
        getMetricsFeatureProvider().action(
                context, SettingsEnums.ACTION_DOUBLE_TAP_POWER_BUTTON_BEHAVIOR,
                DOUBLE_TAP_POWER_BUTTON_FLASHLIGHT_VALUE);
        return Settings.Secure.putInt(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION,
                DOUBLE_TAP_POWER_BUTTON_FLASHLIGHT_VALUE);
    }

    /**
     * Sets double tap power button gesture behavior to launch a custom app.
     *
     * @param context App context
     * @return {@code true} if the setting is updated.
     */
    public static boolean setDoubleTapPowerButtonForCustomApp(@NonNull Context context) {
        getMetricsFeatureProvider().action(
                context, SettingsEnums.ACTION_DOUBLE_TAP_POWER_BUTTON_BEHAVIOR,
                DOUBLE_TAP_POWER_BUTTON_CUSTOM_APP_VALUE);
        return Settings.Secure.putInt(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION,
                DOUBLE_TAP_POWER_BUTTON_CUSTOM_APP_VALUE);
    }

    /**
     * Gets the selected custom app package name for double tap power button gesture.
     */
    @Nullable
    public static String getCustomAppPackage(@NonNull Context context) {
        return Settings.Secure.getString(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP);
    }

    /**
     * Sets the custom app package name for double tap power button gesture.
     */
    public static boolean setCustomAppPackage(
            @NonNull Context context, @Nullable String packageName) {
        return Settings.Secure.putString(
                context.getContentResolver(),
                DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP,
                packageName != null ? packageName : "");
    }

    /**
     * Resolves the human-readable label for the selected custom app, or {@code null} if unset
     * or no longer installed.
     */
    @Nullable
    public static CharSequence getCustomAppLabel(@NonNull Context context) {
        final String pkg = getCustomAppPackage(context);
        if (TextUtils.isEmpty(pkg)) {
            return null;
        }
        try {
            final PackageManager pm = context.getPackageManager();
            final ApplicationInfo appInfo = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(appInfo);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /**
     * Returns the localized summary text for the currently selected double tap power action.
     */
    @NonNull
    public static CharSequence getSelectedActionSummary(@NonNull Context context) {
        switch (getDoubleTapPowerButtonGestureAction(context)) {
            case DOUBLE_TAP_POWER_BUTTON_WALLET_LAUNCH_VALUE:
                return context.getText(
                        com.android.settings.R.string.double_tap_power_wallet_action_summary);
            case DOUBLE_TAP_POWER_BUTTON_FLASHLIGHT_VALUE:
                return context.getText(
                        com.android.settings.R.string.double_tap_power_flashlight_action_summary);
            case DOUBLE_TAP_POWER_BUTTON_CUSTOM_APP_VALUE:
                final CharSequence appLabel = getCustomAppLabel(context);
                if (!TextUtils.isEmpty(appLabel)) {
                    return context.getString(
                            com.android.settings.R.string.double_tap_power_custom_app_action_summary,
                            appLabel);
                }
                return context.getText(
                        com.android.settings.R.string.double_tap_power_custom_app_action_title);
            case DOUBLE_TAP_POWER_BUTTON_CAMERA_LAUNCH_VALUE:
            default:
                return context.getText(
                        com.android.settings.R.string.double_tap_power_camera_action_summary);
        }
    }

    /**
     * Registers observer for settings state.
     *
     * @param observer Settings Content Observer
     */
    public static void registerObserver(
            @NonNull Context context, @NonNull ContentObserver observer) {
        final ContentResolver resolver = context.getContentResolver();
        resolver.registerContentObserver(
                DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED_URI, true, observer);
        resolver.registerContentObserver(
                DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION_URI, true, observer);
        resolver.registerContentObserver(
                DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP_URI, true, observer);
    }

    /** Unregisters observer. */
    public static void unregisterObserver(
            @NonNull Context context, @NonNull ContentObserver observer) {
        final ContentResolver resolver = context.getContentResolver();
        resolver.unregisterContentObserver(observer);
    }

    private static MetricsFeatureProvider getMetricsFeatureProvider() {
        return FeatureFactory.getFeatureFactory().getMetricsFeatureProvider();
    }
}
