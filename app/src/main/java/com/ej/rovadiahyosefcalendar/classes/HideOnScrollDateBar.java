package com.ej.rovadiahyosefcalendar.classes;

import android.content.Context;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

import com.ej.rovadiahyosefcalendar.R;

/**
 * Slides the floating date bar off the bottom of its tab while the content scrolls down, and back as soon as the content
 * scrolls up or reaches its end, the way Android apps treat their bottom bars. It comes back too when the D-pad or a keyboard
 * moves the focus into it, and it never hides while a screen reader explores by touch (TalkBack), so it is always in reach.
 * The slide follows the system's animation scale, so "Remove animations" makes it instant.
 */
public final class HideOnScrollDateBar {

    private static final long HIDE_DURATION_MS = 175;
    private static final long SHOW_DURATION_MS = 225;

    private final View mBar;
    private final int mTouchSlop;
    /** Scroll in the current direction not yet acted on: positive down, negative up */
    private int mPendingScroll;
    private boolean mHidden;

    private final ViewTreeObserver.OnGlobalFocusChangeListener mShowOnFocus = (oldFocus, newFocus) -> {
        if (newFocus != null && isInBar(newFocus)) {
            show();
        }
    };

    private HideOnScrollDateBar(@NonNull View bar) {
        mBar = bar;
        mTouchSlop = ViewConfiguration.get(bar.getContext()).getScaledTouchSlop();
        bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                v.getViewTreeObserver().addOnGlobalFocusChangeListener(mShowOnFocus);
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                v.getViewTreeObserver().removeOnGlobalFocusChangeListener(mShowOnFocus);
            }
        });
        if (bar.isAttachedToWindow()) {
            bar.getViewTreeObserver().addOnGlobalFocusChangeListener(mShowOnFocus);
        }
    }

    /** The one helper of this bar, made on first use and kept on the bar's view */
    @NonNull
    public static HideOnScrollDateBar of(@NonNull View bar) {
        Object helper = bar.getTag(R.id.date_bar_hide_on_scroll);
        if (helper instanceof HideOnScrollDateBar) {
            return (HideOnScrollDateBar) helper;
        }
        HideOnScrollDateBar created = new HideOnScrollDateBar(bar);
        bar.setTag(R.id.date_bar_hide_on_scroll, created);
        return created;
    }

    /** Follows a NestedScrollView. It takes the view's only scroll-change listener. */
    public HideOnScrollDateBar follow(@NonNull NestedScrollView scrollView) {
        scrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldScrollX, oldScrollY) -> onScrolled(v, scrollY - oldScrollY));
        return this;
    }

    /** Follows a RecyclerView, beside any other scroll listeners it has */
    public HideOnScrollDateBar follow(@NonNull RecyclerView list) {
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                HideOnScrollDateBar.this.onScrolled(recyclerView, dy);
            }
        });
        return this;
    }

    private void onScrolled(View scrolled, int dy) {
        if (dy == 0) {
            return;
        }
        if (isTouchExplorationOn()) {
            show();
            return;
        }
        if (!scrolled.canScrollVertically(1)) {// at the end, where the content leaves room for the bar
            show();
            return;
        }
        mPendingScroll = (dy > 0) == (mPendingScroll > 0) ? mPendingScroll + dy : dy;
        if (mPendingScroll > mTouchSlop) {
            hide();
        } else if (mPendingScroll < -mTouchSlop) {
            show();
        }
    }

    /** Brings the bar back, as when the view switches between the day and the week, which may not scroll at all */
    public void show() {
        mPendingScroll = 0;
        if (!mHidden) {
            return;
        }
        mHidden = false;
        mBar.animate().cancel();
        mBar.animate().translationY(0).setDuration(SHOW_DURATION_MS).setInterpolator(new DecelerateInterpolator()).start();
    }

    private void hide() {
        mPendingScroll = 0;
        if (mHidden || mBar.hasFocus() || mBar.getHeight() == 0) {
            return;
        }
        mHidden = true;
        int bottomMargin = mBar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                ? ((ViewGroup.MarginLayoutParams) mBar.getLayoutParams()).bottomMargin : 0;
        mBar.animate().cancel();
        mBar.animate().translationY(mBar.getHeight() + bottomMargin + mBar.getElevation())
                .setDuration(HIDE_DURATION_MS).setInterpolator(new AccelerateInterpolator()).start();
    }

    private boolean isInBar(View view) {
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v == mBar) {
                return true;
            }
        }
        return false;
    }

    private boolean isTouchExplorationOn() {
        AccessibilityManager accessibility = (AccessibilityManager) mBar.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        return accessibility != null && accessibility.isTouchExplorationEnabled();
    }
}
