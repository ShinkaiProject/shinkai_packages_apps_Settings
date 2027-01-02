/*
 * Copyright (C) 2027 Shinkai Project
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

package com.android.settings.widget;

import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Triggers a subtle scroll-limit haptic pulse when a scrollable Settings container
 * reaches its top or bottom boundary while scrolling.
 */
public final class ScrollEdgeHapticHelper {

    private static final long COOLDOWN_MS = 150L;

    private ScrollEdgeHapticHelper() {}

    /** Attaches edge-haptic feedback to a {@link RecyclerView}. */
    public static void attach(@NonNull RecyclerView recyclerView) {
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private boolean mWasAtTop = true;
            private boolean mWasAtBottom = false;
            private long mLastHapticTimeMs = 0L;

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    mWasAtTop = !rv.canScrollVertically(-1);
                    mWasAtBottom = !rv.canScrollVertically(1);
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy == 0) {
                    return;
                }
                final boolean canScrollUp = rv.canScrollVertically(-1);
                final boolean canScrollDown = rv.canScrollVertically(1);
                if (!canScrollUp && !canScrollDown) {
                    mWasAtTop = true;
                    mWasAtBottom = true;
                    return;
                }
                final boolean atTop = !canScrollUp;
                final boolean atBottom = !canScrollDown;
                if ((dy < 0 && atTop && !mWasAtTop) || (dy > 0 && atBottom && !mWasAtBottom)) {
                    mLastHapticTimeMs = triggerIfReady(rv, mLastHapticTimeMs);
                }
                mWasAtTop = atTop;
                mWasAtBottom = atBottom;
            }
        });
    }

    /** Tracks edge-haptic feedback for a {@link NestedScrollView} scroll callback. */
    public static final class NestedScrollEdgeTracker {
        private long mLastHapticTimeMs = 0L;

        public void onScrollChange(@NonNull NestedScrollView v, int y, int oldY) {
            final int dy = y - oldY;
            if (dy == 0 || v.getChildCount() == 0) {
                return;
            }
            final View child = v.getChildAt(0);
            final int maxScroll = Math.max(
                    0,
                    child.getHeight() + v.getPaddingTop() + v.getPaddingBottom() - v.getHeight());
            if (maxScroll <= 0) {
                return;
            }
            if ((dy < 0 && y <= 0 && oldY > 0)
                    || (dy > 0 && y >= maxScroll && oldY < maxScroll)) {
                mLastHapticTimeMs = triggerIfReady(v, mLastHapticTimeMs);
            }
        }
    }

    private static long triggerIfReady(@NonNull View view, long lastTimeMs) {
        final long now = SystemClock.uptimeMillis();
        if (now - lastTimeMs < COOLDOWN_MS) {
            return lastTimeMs;
        }
        view.performHapticFeedback(HapticFeedbackConstants.SCROLL_LIMIT);
        return now;
    }
}
