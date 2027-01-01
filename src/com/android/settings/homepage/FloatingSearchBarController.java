/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.homepage;

import android.animation.ValueAnimator;
import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import com.android.settings.R;

/** Collapses the homepage search bar into a pill on scroll down and expands it on scroll up. */
class FloatingSearchBarController {
    private static final long DURATION_MS = 300;

    private final LinearLayout mContainer;
    private final View mCard;
    private final View mToolbar;
    private final ImageView mIcon;
    private final TextView mTitle;
    private final View mFade;
    private final int mScrollThreshold;

    private ValueAnimator mAnimator;
    private boolean mCollapsed;
    private int mScrolled;

    FloatingSearchBarController(NestedScrollView scrollView, LinearLayout container, View fade) {
        mContainer = container;
        mCard = container.getChildAt(0);
        mToolbar = container.findViewById(R.id.search_action_bar);
        mIcon = container.findViewById(R.id.imageView);
        mTitle = container.findViewById(R.id.search_bar_title);
        mFade = fade;
        mScrollThreshold = ViewConfiguration.get(container.getContext()).getScaledTouchSlop();

        mContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        mContainer.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> v.post(this::updateFade));

        scrollView.setOnScrollChangeListener(
                (NestedScrollView.OnScrollChangeListener) (v, x, y, oldX, oldY) -> {
                    final int dy = y - oldY;
                    // Restart counting when the direction changes.
                    if ((dy > 0) != (mScrolled > 0)) {
                        mScrolled = 0;
                    }
                    mScrolled += dy;
                    if (y <= 0 || mScrolled < -mScrollThreshold) {
                        setCollapsed(false);
                    } else if (mScrolled > mScrollThreshold) {
                        setCollapsed(true);
                    }
                });
    }

    void setBackgroundColor(int color) {
        mFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {
                        ColorUtils.setAlphaComponent(color, 0),
                        ColorUtils.setAlphaComponent(color, 0xD9),
                        color,
                }));
    }

    private void updateFade() {
        mFade.setVisibility(mCard.getVisibility());
        final Resources res = mFade.getResources();
        final int height = mContainer.getHeight()
                + res.getDimensionPixelSize(R.dimen.search_bar_fade_extra_height);
        final ViewGroup.LayoutParams params = mFade.getLayoutParams();
        if (params.height != height) {
            params.height = height;
            mFade.setLayoutParams(params);
        }
    }

    private void setCollapsed(boolean collapsed) {
        final int fullWidth = mContainer.getWidth()
                - mContainer.getPaddingStart() - mContainer.getPaddingEnd();
        if (mCollapsed == collapsed || fullWidth <= 0) {
            return;
        }
        mCollapsed = collapsed;
        if (mAnimator != null) {
            mAnimator.cancel();
        }

        final int startWidth = mCard.getWidth();
        mTitle.setText(collapsed ? R.string.search_settings : R.string.homepage_search_hint);
        final int endWidth = collapsed ? Math.min(getCollapsedWidth(), fullWidth) : fullWidth;

        mAnimator = ValueAnimator.ofInt(startWidth, endWidth);
        mAnimator.setDuration(DURATION_MS);
        mAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        mAnimator.addUpdateListener(animation -> {
            final int width = (int) animation.getAnimatedValue();
            // Go back to MATCH_PARENT when fully expanded so rotation and resizing still work.
            setCardWidth(!mCollapsed && width == endWidth
                    ? ViewGroup.LayoutParams.MATCH_PARENT : width);
        });
        mAnimator.start();
    }

    private int getCollapsedWidth() {
        final ViewGroup.MarginLayoutParams titleParams =
                (ViewGroup.MarginLayoutParams) mTitle.getLayoutParams();
        return mToolbar.getPaddingStart() + mToolbar.getPaddingEnd() + mIcon.getWidth()
                + titleParams.getMarginStart() + titleParams.getMarginEnd()
                + mTitle.getPaddingStart() + mTitle.getPaddingEnd()
                + (int) Math.ceil(mTitle.getPaint().measureText(mTitle.getText().toString()));
    }

    private void setCardWidth(int width) {
        final ViewGroup.LayoutParams params = mCard.getLayoutParams();
        params.width = width;
        mCard.setLayoutParams(params);
    }
}
