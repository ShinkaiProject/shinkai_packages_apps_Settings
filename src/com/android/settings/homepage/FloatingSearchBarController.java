/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.homepage;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import com.android.settings.R;
import com.android.settings.widget.ScrollEdgeHapticHelper;

/**
 * Manages homepage search bar position (Top / Bottom), scroll collapse animations for both modes,
 * dual top/bottom Monet gradient fades, and the long-press position switcher popup.
 */
class FloatingSearchBarController {
    private static final long DURATION_MS = 300;
    private static final String PREFS_NAME = "homepage_search_bar_prefs";
    private static final String KEY_POSITION = "search_bar_position";
    static final int POSITION_TOP = 0;
    static final int POSITION_BOTTOM = 1;

    private static final float TOP_TITLE_COLLAPSED_SCALE = 0.62f;

    private final Context mContext;
    private final SharedPreferences mPrefs;
    private final NestedScrollView mScrollView;
    private final View mAppBar;
    private final LinearLayout mContainer;
    private final View mCard;
    private final View mToolbar;
    private final ImageView mIcon;
    private final TextView mTitle;
    private final TextView mScrollableTitle;
    private final TextView mPinnedTopTitle;
    private final View mTopFade;
    private final View mBottomFade;
    private final Runnable mOnPositionChanged;
    private final int mScrollThreshold;
    private final int mDefaultToolbarPaddingH;
    private final int mCircleSizePx;
    private final int mTopHeaderGapPx;
    private final int mTopBarExtraFadePx;
    private final int mBottomEdgeFadePx;

    private ValueAnimator mAnimator;
    private boolean mCollapsed;
    private float mTopCollapseProgress;
    private int mScrolled;
    private final ScrollEdgeHapticHelper.NestedScrollEdgeTracker mScrollEdgeTracker =
            new ScrollEdgeHapticHelper.NestedScrollEdgeTracker();
    private int mPosition;
    private int mTopInset;
    private int mBottomInset;

    FloatingSearchBarController(
            NestedScrollView scrollView,
            View appBar,
            LinearLayout container,
            TextView scrollableTitle,
            TextView pinnedTopTitle,
            View topFade,
            View bottomFade,
            Runnable onPositionChanged) {
        mContext = container.getContext();
        mPrefs = mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        mScrollView = scrollView;
        mAppBar = appBar;
        mContainer = container;
        mCard = container.getChildAt(0);
        mToolbar = container.findViewById(R.id.search_action_bar);
        mIcon = container.findViewById(R.id.imageView);
        mTitle = container.findViewById(R.id.search_bar_title);
        mScrollableTitle = scrollableTitle;
        mPinnedTopTitle = pinnedTopTitle;
        mTopFade = topFade;
        mBottomFade = bottomFade;
        mOnPositionChanged = onPositionChanged;

        final Resources res = mContext.getResources();
        final float density = res.getDisplayMetrics().density;
        mScrollThreshold = ViewConfiguration.get(mContext).getScaledTouchSlop();
        mDefaultToolbarPaddingH = mToolbar.getPaddingStart();
        mCircleSizePx = res.getDimensionPixelSize(R.dimen.search_bar_floating_min_height);
        mTopHeaderGapPx = res.getDimensionPixelSize(
                com.android.settingslib.widget.theme.R.dimen.settingslib_expressive_space_small1);
        mTopBarExtraFadePx = (int) (28f * density);
        mBottomEdgeFadePx = (int) (36f * density);

        mPosition = mPrefs.getInt(KEY_POSITION, POSITION_BOTTOM);

        mContainer.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> v.post(this::updateFades));

        mToolbar.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            showPositionPopup();
            return true;
        });

        mScrollView.setOnScrollChangeListener(
                (NestedScrollView.OnScrollChangeListener) (v, x, y, oldX, oldY) -> {
                    mScrollEdgeTracker.onScrollChange(v, y, oldY);
                    if (isTopMode()) {
                        if (y <= 2) {
                            setCollapsed(false);
                        } else if (y > mScrollThreshold) {
                            setCollapsed(true);
                        }
                        return;
                    }
                    final int dy = y - oldY;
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

        applyPositionLayout(false);
    }

    boolean isTopMode() {
        return mPosition == POSITION_TOP;
    }

    void updateSystemInsets(int topInset, int bottomInset) {
        mTopInset = topInset;
        mBottomInset = bottomInset;
        applyTopTitleMargins();
        if (isTopMode()) {
            applyTopProgress(mTopCollapseProgress);
        }
        updateFades();
    }

    int getTopExpandedContentPadding() {
        final int titleH = getPinnedTitleHeight();
        return mTopInset + mTopHeaderGapPx + titleH + mTopHeaderGapPx + mCircleSizePx
                + mTopHeaderGapPx;
    }

    void setBackgroundColor(int color) {
        mBottomFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {
                        ColorUtils.setAlphaComponent(color, 0),
                        ColorUtils.setAlphaComponent(color, 0xD9),
                        color,
                }));
        mTopFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {
                        color,
                        ColorUtils.setAlphaComponent(color, 0xD9),
                        ColorUtils.setAlphaComponent(color, 0),
                }));
    }

    private void applyTopTitleMargins() {
        if (mPinnedTopTitle == null) return;
        final ViewGroup.MarginLayoutParams lp =
                (ViewGroup.MarginLayoutParams) mPinnedTopTitle.getLayoutParams();
        final int targetTop = mTopInset + mTopHeaderGapPx;
        if (lp.topMargin != targetTop) {
            lp.topMargin = targetTop;
            mPinnedTopTitle.setLayoutParams(lp);
        }
    }

    private int getPinnedTitleHeight() {
        if (mPinnedTopTitle != null && mPinnedTopTitle.getHeight() > 0) {
            return mPinnedTopTitle.getHeight();
        }
        return (int) (46f * mContext.getResources().getDisplayMetrics().density);
    }

    private int getTopExpandedSearchOffset() {
        return getPinnedTitleHeight() + mTopHeaderGapPx;
    }

    private void applyPositionLayout(boolean notifyListener) {
        if (mAnimator != null) {
            mAnimator.cancel();
        }
        mCollapsed = false;
        mTopCollapseProgress = 0f;
        mScrolled = 0;

        final CoordinatorLayout.LayoutParams appBarLp =
                (CoordinatorLayout.LayoutParams) mAppBar.getLayoutParams();
        appBarLp.gravity = isTopMode() ? Gravity.TOP : Gravity.BOTTOM;
        mAppBar.setLayoutParams(appBarLp);

        mContainer.setGravity(isTopMode() ? Gravity.END : Gravity.CENTER_HORIZONTAL);
        setCardWidth(ViewGroup.LayoutParams.MATCH_PARENT);
        mTitle.setText(R.string.homepage_search_hint);
        mTitle.setAlpha(1f);
        mTitle.setVisibility(View.VISIBLE);
        mToolbar.setPaddingRelative(
                mDefaultToolbarPaddingH,
                mToolbar.getPaddingTop(),
                mDefaultToolbarPaddingH,
                mToolbar.getPaddingBottom());

        if (mScrollableTitle != null) {
            mScrollableTitle.setVisibility(isTopMode() ? View.GONE : View.VISIBLE);
        }
        if (mPinnedTopTitle != null) {
            mPinnedTopTitle.setVisibility(isTopMode() ? View.VISIBLE : View.GONE);
            mPinnedTopTitle.setScaleX(1f);
            mPinnedTopTitle.setScaleY(1f);
            mPinnedTopTitle.setTranslationY(0f);
            applyTopTitleMargins();
        }

        if (isTopMode()) {
            mPinnedTopTitle.post(() -> {
                if (isTopMode()) {
                    applyTopProgress(mTopCollapseProgress);
                    updateFades();
                }
            });
        } else {
            mAppBar.setTranslationY(0f);
        }

        updateFades();
        if (notifyListener && mOnPositionChanged != null) {
            mOnPositionChanged.run();
        }
    }

    private void updateFades() {
        final Resources res = mContext.getResources();
        final int fadeExtra = res.getDimensionPixelSize(R.dimen.search_bar_fade_extra_height);

        // Top Monet fade (visible in both Top and Bottom modes)
        mTopFade.setVisibility(View.VISIBLE);
        final int topFadeHeight;
        if (isTopMode()) {
            final int searchTopOffset = (int) (getTopExpandedSearchOffset()
                    * (1f - mTopCollapseProgress));
            topFadeHeight = mTopInset + mTopHeaderGapPx + searchTopOffset
                    + mCircleSizePx + mTopBarExtraFadePx;
        } else {
            topFadeHeight = mTopInset + mTopBarExtraFadePx;
        }
        final ViewGroup.LayoutParams topLp = mTopFade.getLayoutParams();
        if (topLp.height != topFadeHeight) {
            topLp.height = topFadeHeight;
            mTopFade.setLayoutParams(topLp);
        }

        // Bottom Monet fade (visible in both Top and Bottom modes)
        mBottomFade.setVisibility(View.VISIBLE);
        final int bottomFadeHeight;
        if (isTopMode()) {
            bottomFadeHeight = mBottomInset + mBottomEdgeFadePx;
        } else {
            bottomFadeHeight = mContainer.getHeight() + fadeExtra;
        }
        final ViewGroup.LayoutParams bottomLp = mBottomFade.getLayoutParams();
        if (bottomLp.height != bottomFadeHeight) {
            bottomLp.height = bottomFadeHeight;
            mBottomFade.setLayoutParams(bottomLp);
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

        if (isTopMode()) {
            animateTopCollapse(collapsed, fullWidth);
        } else {
            animateBottomCollapse(collapsed, fullWidth);
        }
    }

    private void animateTopCollapse(boolean collapsed, int fullWidth) {
        final float startProgress = mTopCollapseProgress;
        final float endProgress = collapsed ? 1f : 0f;
        final int startWidth = mCard.getWidth() > 0 ? mCard.getWidth() : fullWidth;
        final int endWidth = collapsed ? mCircleSizePx : fullWidth;

        if (!collapsed) {
            mTitle.setText(R.string.homepage_search_hint);
            mTitle.setVisibility(View.VISIBLE);
        }

        mAnimator = ValueAnimator.ofFloat(startProgress, endProgress);
        mAnimator.setDuration(DURATION_MS);
        mAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        mAnimator.addUpdateListener(animation -> {
            final float progress = (float) animation.getAnimatedValue();
            final float fraction = animation.getAnimatedFraction();
            mTopCollapseProgress = progress;
            applyTopProgress(progress);

            final int width = (int) (startWidth + (endWidth - startWidth) * fraction);
            setCardWidth(!mCollapsed && fraction >= 1f
                    ? ViewGroup.LayoutParams.MATCH_PARENT : width);

            // Fade title out quickly as pill shrinks to icon-only circle.
            final float titleAlpha = Math.max(0f, 1f - progress * 2.4f);
            mTitle.setAlpha(titleAlpha);
            if (progress >= 0.6f && mTitle.getVisibility() != View.GONE) {
                mTitle.setVisibility(View.GONE);
            } else if (progress < 0.6f && mTitle.getVisibility() != View.VISIBLE) {
                mTitle.setVisibility(View.VISIBLE);
            }

            // Center search icon inside the circular collapsed button.
            final int iconW = mIcon.getWidth() > 0
                    ? mIcon.getWidth()
                    : (int) (22f * mContext.getResources().getDisplayMetrics().density);
            final int collapsedPadH = Math.max(0, (mCircleSizePx - iconW) / 2);
            final int padH = (int) (mDefaultToolbarPaddingH
                    + (collapsedPadH - mDefaultToolbarPaddingH) * progress);
            mToolbar.setPaddingRelative(
                    padH, mToolbar.getPaddingTop(), padH, mToolbar.getPaddingBottom());

            updateFades();
        });
        mAnimator.start();
    }

    private void applyTopProgress(float progress) {
        final int expandedOffset = getTopExpandedSearchOffset();
        mAppBar.setTranslationY(expandedOffset * (1f - progress));

        if (mPinnedTopTitle != null) {
            final int titleH = getPinnedTitleHeight();
            mPinnedTopTitle.setPivotX(0f);
            mPinnedTopTitle.setPivotY(titleH / 2f);
            final float scale = 1f - (1f - TOP_TITLE_COLLAPSED_SCALE) * progress;
            mPinnedTopTitle.setScaleX(scale);
            mPinnedTopTitle.setScaleY(scale);
            // Vertically align the compact title with the 50dp top-right search circle.
            final float targetDeltaY = (mCircleSizePx - titleH) / 2f;
            mPinnedTopTitle.setTranslationY(targetDeltaY * progress);
        }
    }

    private void animateBottomCollapse(boolean collapsed, int fullWidth) {
        final int startWidth = mCard.getWidth();
        mTitle.setVisibility(View.VISIBLE);
        mTitle.setAlpha(1f);
        mTitle.setText(collapsed ? R.string.search_settings : R.string.homepage_search_hint);
        final int endWidth = collapsed ? Math.min(getCollapsedWidth(), fullWidth) : fullWidth;

        mAnimator = ValueAnimator.ofInt(startWidth, endWidth);
        mAnimator.setDuration(DURATION_MS);
        mAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        mAnimator.addUpdateListener(animation -> {
            final int width = (int) animation.getAnimatedValue();
            setCardWidth(!mCollapsed && width == endWidth
                    ? ViewGroup.LayoutParams.MATCH_PARENT : width);
        });
        mAnimator.start();
    }

    private void showPositionPopup() {
        final View popupView = LayoutInflater.from(mContext)
                .inflate(R.layout.search_bar_position_popup, null);
        final View arrowTop = popupView.findViewById(R.id.search_bar_popup_arrow_top);
        final View arrowBottom = popupView.findViewById(R.id.search_bar_popup_arrow_bottom);
        final RadioButton topRadio = popupView.findViewById(R.id.search_bar_position_top_radio);
        final RadioButton bottomRadio =
                popupView.findViewById(R.id.search_bar_position_bottom_radio);
        topRadio.setChecked(mPosition == POSITION_TOP);
        bottomRadio.setChecked(mPosition == POSITION_BOTTOM);

        final boolean topMode = isTopMode();
        arrowTop.setVisibility(topMode ? View.VISIBLE : View.GONE);
        arrowBottom.setVisibility(topMode ? View.GONE : View.VISIBLE);

        final PopupWindow popup = new PopupWindow(
                popupView,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(0f);

        popupView.findViewById(R.id.search_bar_position_top_row).setOnClickListener(v -> {
            popup.dismiss();
            setPosition(POSITION_TOP);
        });
        popupView.findViewById(R.id.search_bar_position_bottom_row).setOnClickListener(v -> {
            popup.dismiss();
            setPosition(POSITION_BOTTOM);
        });

        popupView.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int popupW = popupView.getMeasuredWidth();
        final int popupH = popupView.getMeasuredHeight();
        final float density = mContext.getResources().getDisplayMetrics().density;
        final int gap = (int) (4f * density);
        final int screenW = mContext.getResources().getDisplayMetrics().widthPixels;
        final int edgeMargin = (int) (12f * density);

        final int[] cardLoc = new int[2];
        mCard.getLocationOnScreen(cardLoc);
        final int cardCenterX = cardLoc[0] + mCard.getWidth() / 2;
        final int desiredPopupX = Math.max(
                edgeMargin,
                Math.min(cardCenterX - popupW / 2, screenW - popupW - edgeMargin));

        // Keep the speech-bubble tail pointing directly at the search bar center
        // even when collapsed near the right edge.
        final View activeArrow = topMode ? arrowTop : arrowBottom;
        final float maxArrowShift = (popupW / 2f) - (28f * density);
        final float arrowShift = Math.max(
                -maxArrowShift,
                Math.min(cardCenterX - (desiredPopupX + popupW / 2f), maxArrowShift));
        activeArrow.setTranslationX(arrowShift);

        popup.setWidth(popupW);
        popup.setHeight(popupH);
        final int desiredPopupY = topMode
                ? cardLoc[1] + mCard.getHeight() + gap
                : cardLoc[1] - popupH - gap;
        popup.showAtLocation(mCard, Gravity.NO_GRAVITY, desiredPopupX, desiredPopupY);
    }

    private void setPosition(int newPosition) {
        if (mPosition == newPosition) return;
        mPosition = newPosition;
        mPrefs.edit().putInt(KEY_POSITION, newPosition).apply();
        applyPositionLayout(true);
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
