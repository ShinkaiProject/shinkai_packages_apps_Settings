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

package com.android.settings.gestures;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;
import com.android.settingslib.widget.SelectorWithWidgetPreference;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DoubleTapPowerForCustomAppPreferenceController extends BasePreferenceController
        implements LifecycleObserver, OnStart, OnStop {

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    @Nullable private SelectorWithWidgetPreference mPreference;
    @Nullable private AlertDialog mAppPickerDialog;
    private boolean mStarted = false;

    private final ContentObserver mSettingsObserver =
            new ContentObserver(mMainHandler) {
                @Override
                public void onChange(boolean selfChange, @Nullable Uri uri) {
                    if (mPreference == null || uri == null) {
                        return;
                    }
                    if (uri.equals(
                            DoubleTapPowerSettingsUtils
                                    .DOUBLE_TAP_POWER_BUTTON_GESTURE_ENABLED_URI)) {
                        mPreference.setEnabled(
                                DoubleTapPowerSettingsUtils.isDoubleTapPowerButtonGestureEnabled(
                                        mContext));
                    } else if (uri.equals(
                            DoubleTapPowerSettingsUtils
                                    .DOUBLE_TAP_POWER_BUTTON_GESTURE_TARGET_ACTION_URI)
                            || uri.equals(
                                    DoubleTapPowerSettingsUtils
                                            .DOUBLE_TAP_POWER_BUTTON_GESTURE_CUSTOM_APP_URI)) {
                        updateState(mPreference);
                    }
                }
            };

    public DoubleTapPowerForCustomAppPreferenceController(
            @NonNull Context context, @NonNull String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        if (!DoubleTapPowerSettingsUtils
                .isMultiTargetDoubleTapPowerButtonGestureAvailable(mContext)) {
            return UNSUPPORTED_ON_DEVICE;
        }
        return DoubleTapPowerSettingsUtils.isDoubleTapPowerButtonGestureEnabled(mContext)
                ? AVAILABLE
                : DISABLED_DEPENDENT_SETTING;
    }

    @Override
    public void displayPreference(@NonNull PreferenceScreen screen) {
        super.displayPreference(screen);
        mPreference = screen.findPreference(getPreferenceKey());
        if (mPreference != null) {
            mPreference.setExtraWidgetOnClickListener(v -> showAppPickerDialog());
        }
    }

    @Override
    public void updateState(@NonNull Preference preference) {
        super.updateState(preference);
        final CharSequence appLabel = DoubleTapPowerSettingsUtils.getCustomAppLabel(mContext);
        if (!TextUtils.isEmpty(appLabel)) {
            preference.setSummary(appLabel);
        } else {
            preference.setSummary(R.string.double_tap_power_custom_app_none_summary);
        }
        if (preference instanceof SelectorWithWidgetPreference) {
            ((SelectorWithWidgetPreference) preference)
                    .setChecked(
                            DoubleTapPowerSettingsUtils
                                    .isDoubleTapPowerButtonGestureForCustomAppEnabled(mContext));
        }
    }

    @Override
    public boolean handlePreferenceTreeClick(@NonNull Preference preference) {
        if (!getPreferenceKey().equals(preference.getKey())) {
            return false;
        }
        final CharSequence appLabel = DoubleTapPowerSettingsUtils.getCustomAppLabel(mContext);
        if (TextUtils.isEmpty(appLabel)) {
            showAppPickerDialog();
            return true;
        }
        DoubleTapPowerSettingsUtils.setDoubleTapPowerButtonForCustomApp(mContext);
        if (preference instanceof SelectorWithWidgetPreference) {
            ((SelectorWithWidgetPreference) preference).setChecked(true);
        }
        return true;
    }

    @Override
    public void onStart() {
        mStarted = true;
        DoubleTapPowerSettingsUtils.registerObserver(mContext, mSettingsObserver);
    }

    @Override
    public void onStop() {
        mStarted = false;
        DoubleTapPowerSettingsUtils.unregisterObserver(mContext, mSettingsObserver);
        if (mAppPickerDialog != null && mAppPickerDialog.isShowing()) {
            mAppPickerDialog.dismiss();
        }
        mAppPickerDialog = null;
    }

    private void showAppPickerDialog() {
        if (mAppPickerDialog != null && mAppPickerDialog.isShowing()) {
            mAppPickerDialog.dismiss();
        }

        final float density = mContext.getResources().getDisplayMetrics().density;
        final int iconSizePx = Math.round(40 * density);
        final int topPaddingPx = Math.round(8 * density);
        final int loadingPaddingPx = Math.round(32 * density);

        final FrameLayout container = new FrameLayout(mContext);
        final ProgressBar progressBar = new ProgressBar(mContext);
        final FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        progressBar.setPadding(0, loadingPaddingPx, 0, loadingPaddingPx);
        container.addView(progressBar, progressParams);

        final RecyclerView recyclerView = new RecyclerView(mContext);
        recyclerView.setLayoutManager(new LinearLayoutManager(mContext));
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(24);
        recyclerView.setVerticalScrollBarEnabled(true);
        recyclerView.setClipToPadding(false);
        recyclerView.setPadding(0, topPaddingPx, 0, topPaddingPx);
        recyclerView.setVisibility(View.GONE);
        container.addView(
                recyclerView,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog dialog = new AlertDialog.Builder(mContext)
                .setTitle(R.string.double_tap_power_custom_app_picker_title)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        mAppPickerDialog = dialog;
        dialog.show();

        mExecutor.execute(() -> {
            final List<AppEntry> apps = loadLaunchableApps(iconSizePx);
            mMainHandler.post(() -> {
                if (!mStarted || mAppPickerDialog != dialog || !dialog.isShowing()) {
                    return;
                }
                final AppListAdapter adapter = new AppListAdapter(
                        mContext,
                        apps,
                        iconSizePx,
                        selected -> {
                            DoubleTapPowerSettingsUtils.setCustomAppPackage(
                                    mContext, selected.packageName);
                            DoubleTapPowerSettingsUtils.setDoubleTapPowerButtonForCustomApp(
                                    mContext);
                            if (mPreference != null) {
                                updateState(mPreference);
                            }
                            dialog.dismiss();
                        });
                recyclerView.setAdapter(adapter);
                progressBar.setVisibility(View.GONE);
                recyclerView.setVisibility(View.VISIBLE);
            });
        });
    }

    @NonNull
    private List<AppEntry> loadLaunchableApps(int iconSizePx) {
        final PackageManager pm = mContext.getPackageManager();
        final Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> resolveInfos = pm.queryIntentActivities(mainIntent, 0);

        final Set<String> seenPackages = new HashSet<>();
        final List<AppEntry> entries = new ArrayList<>();
        for (ResolveInfo info : resolveInfos) {
            if (info.activityInfo == null) {
                continue;
            }
            final String pkg = info.activityInfo.packageName;
            if (TextUtils.isEmpty(pkg) || !seenPackages.add(pkg)) {
                continue;
            }
            final CharSequence label = info.loadLabel(pm);
            final String labelStr = !TextUtils.isEmpty(label) ? label.toString() : pkg;
            final Bitmap iconBitmap = rasterizeDrawable(info.loadIcon(pm), iconSizePx);
            entries.add(new AppEntry(pkg, labelStr, iconBitmap));
        }

        final Collator collator = Collator.getInstance();
        entries.sort((a, b) -> collator.compare(a.label, b.label));
        return entries;
    }

    @Nullable
    private static Bitmap rasterizeDrawable(@Nullable Drawable drawable, int sizePx) {
        if (drawable == null || sizePx <= 0) {
            return null;
        }
        if (drawable instanceof BitmapDrawable) {
            final Bitmap src = ((BitmapDrawable) drawable).getBitmap();
            if (src != null) {
                if (src.getWidth() == sizePx && src.getHeight() == sizePx) {
                    return src;
                }
                return Bitmap.createScaledBitmap(src, sizePx, sizePx, true);
            }
        }
        final Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, sizePx, sizePx);
        drawable.draw(canvas);
        return bitmap;
    }

    private interface OnAppSelectedListener {
        void onAppSelected(@NonNull AppEntry entry);
    }

    private static final class AppEntry {
        final String packageName;
        final String label;
        @Nullable final Bitmap icon;

        AppEntry(String packageName, String label, @Nullable Bitmap icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class AppListAdapter
            extends RecyclerView.Adapter<AppListAdapter.AppViewHolder> {

        private final Context mContext;
        private final List<AppEntry> mItems;
        private final OnAppSelectedListener mListener;
        private final int mIconSizePx;
        private final int mPaddingHorizontalPx;
        private final int mPaddingVerticalPx;
        private final int mIconSpacingPx;
        private final int mSelectableItemBgResId;

        AppListAdapter(
                @NonNull Context context,
                @NonNull List<AppEntry> items,
                int iconSizePx,
                @NonNull OnAppSelectedListener listener) {
            mContext = context;
            mItems = items;
            mIconSizePx = iconSizePx;
            mListener = listener;
            final float density = context.getResources().getDisplayMetrics().density;
            mPaddingHorizontalPx = Math.round(24 * density);
            mPaddingVerticalPx = Math.round(10 * density);
            mIconSpacingPx = Math.round(16 * density);

            final TypedValue outValue = new TypedValue();
            context.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackground, outValue, true);
            mSelectableItemBgResId = outValue.resourceId;
            setHasStableIds(true);
        }

        @Override
        public long getItemId(int position) {
            return mItems.get(position).packageName.hashCode();
        }

        @NonNull
        @Override
        public AppViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            final LinearLayout row = new LinearLayout(mContext);
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(
                    mPaddingHorizontalPx,
                    mPaddingVerticalPx,
                    mPaddingHorizontalPx,
                    mPaddingVerticalPx);
            row.setClickable(true);
            row.setFocusable(true);
            if (mSelectableItemBgResId != 0) {
                row.setBackgroundResource(mSelectableItemBgResId);
            }

            final ImageView iconView = new ImageView(mContext);
            final LinearLayout.LayoutParams iconParams =
                    new LinearLayout.LayoutParams(mIconSizePx, mIconSizePx);
            iconParams.setMarginEnd(mIconSpacingPx);
            iconView.setLayoutParams(iconParams);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);

            final TextView titleView = new TextView(mContext);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            titleView.setMaxLines(1);
            titleView.setEllipsize(TextUtils.TruncateAt.END);

            row.addView(iconView);
            row.addView(titleView);
            return new AppViewHolder(row, iconView, titleView);
        }

        @Override
        public void onBindViewHolder(@NonNull AppViewHolder holder, int position) {
            final AppEntry item = mItems.get(position);
            holder.iconView.setImageBitmap(item.icon);
            holder.titleView.setText(item.label);
            holder.itemView.setOnClickListener(v -> mListener.onAppSelected(item));
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        static final class AppViewHolder extends RecyclerView.ViewHolder {
            final ImageView iconView;
            final TextView titleView;

            AppViewHolder(
                    @NonNull View itemView,
                    @NonNull ImageView iconView,
                    @NonNull TextView titleView) {
                super(itemView);
                this.iconView = iconView;
                this.titleView = titleView;
            }
        }
    }
}
