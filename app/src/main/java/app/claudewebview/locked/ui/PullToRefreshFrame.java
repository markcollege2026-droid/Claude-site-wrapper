package app.claudewebview.locked.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import app.claudewebview.locked.R;

/**
 * Pull-to-refresh for the primary WebView, started from the top edge only.
 *
 * <p>This is a dependency-free reimplementation of the gesture the original wrapper delegated to
 * {@code SwipeRefreshLayout}: a stock pull-to-refresh takes over any downward drag as soon as its
 * child cannot scroll up, and a WebView reports that for the <em>document</em> scroll position - so
 * on a page whose content lives in its own scroll container (a chat transcript, say) every drag
 * towards the top of that container would become a refresh instead. Two rules keep the gesture out
 * of the page's way: it only counts when it <em>starts</em> within the top {@link #EDGE_DP} of the
 * WebView and the document itself is already at the top, and it needs a long pull
 * ({@link #TRIGGER_DP}) before it fires. Everything else goes to the page untouched.</p>
 *
 * <p>What a refresh does is decided by the activity: the current URL is verified again before it is
 * reloaded, and anything that no longer passes is replaced by the start page. This view only reports
 * the gesture and shows the spinner.</p>
 */
public final class PullToRefreshFrame extends FrameLayout {

    /** The gesture must begin within this distance from the top of the visible page. */
    private static final int EDGE_DP = 72;
    /** How far the finger has to travel before a refresh fires. */
    private static final int TRIGGER_DP = 128;
    /**
     * Tolerance (px) for treating the WebView as scrolled to the document top.
     * {@link View#getScrollY()} can be off by a pixel or two on some WebView builds.
     */
    private static final int SCROLL_TOP_TOLERANCE_PX = 2;

    public interface Listener {
        void onRefreshRequested();
    }

    private final int edgePx;
    private final int triggerPx;
    private final Listener listener;
    private final ProgressBar spinner;

    /**
     * Top system-window inset (status bar / display cutout), so the edge zone is measured from the
     * visible page top rather than from the absolute window top.
     */
    private int topInsetPx;
    private boolean gestureDeclined;
    private boolean trackingPull;
    private float pullStartY;
    private boolean refreshing;

    public PullToRefreshFrame(Context context, Listener listener) {
        super(context);
        if (listener == null) {
            throw new IllegalArgumentException("listener");
        }
        this.listener = listener;
        setFitsSystemWindows(true);
        edgePx = dp(EDGE_DP);
        triggerPx = dp(TRIGGER_DP);

        spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            spinner.setIndeterminateTintList(
                    ColorStateList.valueOf(context.getColor(R.color.accent)));
        }
        LayoutParams spinnerParams = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        spinnerParams.topMargin = dp(12);
        spinner.setLayoutParams(spinnerParams);
        spinner.setVisibility(GONE);
        addView(spinner);

        setOnApplyWindowInsetsListener(new OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                topInsetPx = insets.getSystemWindowInsetTop();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                        && insets.getDisplayCutout() != null) {
                    topInsetPx =
                            Math.max(topInsetPx, insets.getDisplayCutout().getSafeInsetTop());
                }
                LayoutParams params = (LayoutParams) spinner.getLayoutParams();
                params.topMargin = topInsetPx + dp(12);
                spinner.setLayoutParams(params);
                return insets;
            }
        });
    }

    /** True while the document is at (or within a pixel of) the top and the page can drag down. */
    private boolean childAtDocumentTop() {
        View child = getChildCount() > 0 ? getChildAt(0) : null;
        if (child == null) {
            return false;
        }
        // View.getScrollY() measures the actual scroll position and is more reliable than
        // canScrollVertically(-1), which Chromium's render-view can misreport on some builds
        // (after flings, programmatic scrolls, CSS overflow containers, iframes or transformed
        // layers) - returning "can scroll up" even though the page is at the top.
        return child.getScrollY() <= SCROLL_TOP_TOLERANCE_PX;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Measure from the visible page top (below the status bar / display cutout) so the
                // edge zone has the same effective size on every device shape, instead of starting
                // from the absolute window top where notches and tall status bars shrink it.
                pullStartY = event.getY();
                gestureDeclined = pullStartY > topInsetPx + edgePx || refreshing
                        || !childAtDocumentTop();
                trackingPull = !gestureDeclined;
                break;
            case MotionEvent.ACTION_MOVE:
                if (trackingPull && event.getY() - pullStartY > touchSlop()) {
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                trackingPull = false;
                gestureDeclined = false;
                break;
            default:
                break;
        }
        if (gestureDeclined) {
            return false;
        }
        return super.onInterceptTouchEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (gestureDeclined) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!refreshing && event.getY() - pullStartY >= triggerPx) {
                    setRefreshing(true);
                    listener.onRefreshRequested();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                trackingPull = false;
                gestureDeclined = false;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    /**
     * Show or hide the spinner. Called by the activity while a user-requested reload is in flight;
     * the gesture path calls it with {@code true} right before {@link Listener#onRefreshRequested()}.
     */
    public void setRefreshing(boolean refreshing) {
        this.refreshing = refreshing;
        spinner.setVisibility(refreshing ? VISIBLE : GONE);
    }

    public boolean isRefreshing() {
        return refreshing;
    }

    /** End the spinner (the page finished loading, or the reload was replaced by something else). */
    public void finishRefreshing() {
        if (isRefreshing()) {
            setRefreshing(false);
        }
    }

    private int touchSlop() {
        return android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
