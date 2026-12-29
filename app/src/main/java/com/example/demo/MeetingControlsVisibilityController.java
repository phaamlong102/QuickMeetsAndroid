package com.example.demo;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/** View-only chrome transitions. Never owns a meeting session or a video sink. */
final class MeetingControlsVisibilityController {
    private static final String STATE_HIDDEN = "meeting_controls_hidden";
    interface TileLayout { void resize(int releasedHeight); }

    private final View root, header, toolbar;
    private final TileLayout tileLayout;
    private final int touchSlop;
    private final Rect bounds = new Rect();
    private ValueAnimator animator;
    private int headerHeight, toolbarHeight;
    private float hiddenFraction;
    private boolean hidden, tracking, moved, consumeGesture;
    private float downX, downY;

    MeetingControlsVisibilityController(View root, View header, View toolbar,
                                        Bundle state, TileLayout tileLayout) {
        this.root = root;
        this.header = header;
        this.toolbar = toolbar;
        this.tileLayout = tileLayout;
        hidden = state != null && state.getBoolean(STATE_HIDDEN);
        touchSlop = ViewConfiguration.get(root.getContext()).getScaledTouchSlop();
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (headerHeight == 0 && header.getHeight() > 0) {
                headerHeight = header.getHeight();
                toolbarHeight = toolbar.getHeight();
                apply(hidden ? 1f : 0f);
            } else if (headerHeight > 0) {
                tileLayout.resize(releasedHeight());
            }
        });
    }

    boolean revealForBack() {
        if (!hidden) return false;
        setHidden(false);
        return true;
    }

    void save(Bundle state) { state.putBoolean(STATE_HIDDEN, hidden); }

    void settle() {
        if (animator != null) animator.cancel();
        if (headerHeight > 0) apply(hidden ? 1f : 0f);
    }

    void refreshLayout() { tileLayout.resize(releasedHeight()); }

    private int releasedHeight() {
        return Math.round((headerHeight + toolbarHeight) * hiddenFraction);
    }

    private void setHidden(boolean value) {
        hidden = value;
        if (animator != null) animator.cancel();
        if (headerHeight == 0) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            apply(value ? 1f : 0f);
            return;
        }
        animator = ValueAnimator.ofFloat(hiddenFraction, value ? 1f : 0f);
        animator.setDuration(200L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> apply((float) a.getAnimatedValue()));
        animator.start();
    }

    private void apply(float fraction) {
        hiddenFraction = fraction;
        collapse(header, headerHeight, fraction, -1);
        collapse(toolbar, toolbarHeight, fraction, 1);
        tileLayout.resize(releasedHeight());
    }

    private void collapse(View view, int height, float fraction, int direction) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        int next = Math.round(height * (1f - fraction));
        if (lp.height != next) { lp.height = next; view.setLayoutParams(lp); }
        view.setAlpha(1f - fraction);
        view.setTranslationY(direction * Math.min(height, 12f * root.getResources()
                .getDisplayMetrics().density) * fraction);
        // ConstraintLayout treats height=0 as MATCH_CONSTRAINT, not a collapsed view.
        // GONE removes its solver space and touch/accessibility targets at the endpoint.
        view.setVisibility(fraction == 1f ? View.GONE : View.VISIBLE);
        view.setImportantForAccessibility(hidden ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    /** Called before the Activity dispatches to children. True consumes a restore tap. */
    boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX(); downY = event.getRawY();
                moved = false;
                // Clickable controls/cards keep their gestures. Hidden camera tiles restore chrome.
                boolean blocked = hasInteractiveTarget(root, downX, downY, hidden);
                tracking = !blocked;
                consumeGesture = hidden && tracking;
                // Let drags reach the scroll view; cancel a child's pending click only on tap-up.
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                moved = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getRawX() - downX, event.getRawY() - downY) > touchSlop)
                    moved = true;
                break;
            case MotionEvent.ACTION_UP:
                boolean consume = consumeGesture && !moved;
                if (tracking && !moved) setHidden(!hidden);
                tracking = false; consumeGesture = false;
                return consume;
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                boolean wasConsumed = consumeGesture;
                consumeGesture = false;
                return wasConsumed;
            default:
                break;
        }
        return false;
    }

    private boolean hasInteractiveTarget(View view, float x, float y, boolean restoring) {
        if (view.getVisibility() != View.VISIBLE || !view.getGlobalVisibleRect(bounds)
                || !bounds.contains((int) x, (int) y)) return false;
        int id = view.getId();
        // These surfaces have no actions of their own other than gallery focus navigation.
        if (id == R.id.card_video_tile || id == R.id.card_tile_focused
                || id == R.id.card_participant_tile) return !restoring;
        if (id == R.id.layout_invite_card || id == R.id.card_screen_share_spotlight) return true;
        if (view.isClickable() || view.isLongClickable()) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--)
                if (hasInteractiveTarget(group.getChildAt(i), x, y, restoring)) return true;
        }
        return false;
    }
}
