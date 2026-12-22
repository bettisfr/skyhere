package it.skynow.app;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ScrollView;
import java.util.function.Consumer;

/** Pulling the dashboard down from its top to refresh it, and the indicator that shows the refresh. */
final class PullToRefresh {
    interface Host {
        /** Whether the shown page can be refreshed by pulling. */
        boolean canRefresh();
        /** Whether a forecast is already being loaded. */
        boolean isLoading();
        void refresh();
    }

    private static final int PULL_DP = 72;
    private final Host host;
    private ScrollView scroll;
    /** Null on pages without a forecast. */
    private View indicator;
    private boolean canPull;
    private boolean pulling;
    private float startX;
    private float startY;

    PullToRefresh(Host host) {
        this.host = host;
    }

    /** Moves to a new page, forgetting any gesture on the old one; {@code indicator} is null if it has none. */
    void attach(ScrollView scroll, View indicator, boolean refreshing) {
        this.scroll = scroll;
        this.indicator = indicator;
        canPull = false;
        pulling = false;
        showRefreshing(refreshing);
    }

    void showRefreshing(boolean refreshing) {
        if (indicator == null) return;
        indicator.setAlpha(1f);
        indicator.setVisibility(refreshing ? View.VISIBLE : View.GONE);
    }

    /**
     * Follows a touch before the page sees it. {@code dispatch} passes an event on to the page, to cancel its
     * own handling once a pull starts.
     *
     * @return true when the event belongs to a pull and the page must not get it
     */
    boolean onTouch(MotionEvent event, Consumer<MotionEvent> dispatch) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                canPull = indicator != null && host.canRefresh() && !host.isLoading() && !scroll.canScrollVertically(-1);
                startX = event.getX();
                startY = event.getY();
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!canPull && !pulling) return false;
                float dx = Math.abs(event.getX() - startX);
                float dy = event.getY() - startY;
                if (!pulling) {
                    int slop = ViewConfiguration.get(scroll.getContext()).getScaledTouchSlop();
                    if (host.isLoading() || scroll.canScrollVertically(-1) || dy < -slop || (dx > slop && dx >= dy)) {
                        canPull = false;
                        return false;
                    }
                    if (dy <= slop) return false;
                    pulling = true;
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    dispatch.accept(cancel);
                    cancel.recycle();
                }
                indicator.setAlpha(Math.max(0f, Math.min(1f, dy / pullDistance())));
                indicator.setVisibility(View.VISIBLE);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                canPull = false;
                if (!pulling) return false;
                pulling = false;
                if (event.getActionMasked() == MotionEvent.ACTION_UP && !host.isLoading()
                        && event.getY() - startY >= pullDistance()) {
                    host.refresh();
                } else {
                    indicator.setVisibility(View.GONE);
                }
                return true;
            default:
                return false;
        }
    }

    private float pullDistance() {
        return Math.round(PULL_DP * scroll.getResources().getDisplayMetrics().density);
    }
}
