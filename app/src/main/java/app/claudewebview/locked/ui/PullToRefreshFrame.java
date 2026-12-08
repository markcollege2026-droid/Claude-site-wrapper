package app.claudewebview.locked.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import app.claudewebview.locked.R;

/**
 * Pull-to-refresh for the primary WebView, started from the top edge only.
 *
 * <p>A stock {@code SwipeRefreshLayout} takes over any downward drag as soon as its child cannot scroll
 * up. A WebView reports that for the <em>document</em> scroll position, so on a page whose content lives
 * in its own scroll container (a chat transcript, say) every drag towards the top of that container
 * would become a refresh instead - which is exactly the bug the reference app's scroll handling was
 * chasing. Two rules keep the gesture out of the page's way: it only counts when it <em>starts</em>
 * within the top {@link #EDGE_DP} of the WebView and the document itself is already at the top, and it
 * needs a long pull ({@link #TRIGGER_DP}) before it fires. Everything else goes to the page untouched.</p>
 *
 * <p>What a refresh does is decided by the activity: the current URL is verified again before it is
 * reloaded, and anything that no longer passes is replaced by the start page. This view only reports the
 * gesture and shows the spinner.</p>
 */
public final class PullToRefreshFrame extends SwipeRefreshLayout {

    /** The gesture must begin within this distance from the top of the visible page. */
    private static final int EDGE_DP = 72;
    /** How far the finger has to travel before a refresh fires. */
    private static final int TRIGGER_DP = 128;
    /** Tolerance (px) for treating the WebView as scrolled to the document top. */
    private static final int SCROLL_TOP_TOLERANCE_PX = 2;

    public interface Listener {
        void onRefreshRequested();
    }

    private final int edgePx;
    private boolean gestureDeclined;
    private float gestureStartY;

    public PullToRefreshFrame(Context context, final Listener listener) {
        super(context);
        setFitsSystemWindows(true);
        edgePx = dp(EDGE_DP);
        setDistanceToTriggerSync(dp(TRIGGER_DP));
        setColorSchemeColors(context.getColor(R.color.accent));
        setProgressBackgroundColorSchemeColor(context.getColor(R.color.card));
        setOnRefreshListener(new OnRefreshListener() {
            @Override
            public void onRefresh() {
                listener.onRefreshRequested();
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gestureDeclined = false;
                gestureStartY = event.getY();
                // A pull may only start in the top strip of the page *and* with the document at its top.
                if (event.getY() > edgePx || getScrollYOffset() > SCROLL_TOP_TOLERANCE_PX) {
                    gestureDeclined = true;
                    setEnabled(false);
                } else {
                    setEnabled(true);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (!gestureDeclined && event.getY() - gestureStartY > edgePx) {
                    // A drag that has travelled further than the edge strip is a page gesture, not a
                    // refresh: hand it back to the WebView untouched.
                    gestureDeclined = true;
                    setEnabled(false);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (gestureDeclined) {
                    setEnabled(true);
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(event);
    }

    /**
     * The document's scroll position. {@code SwipeRefreshLayout} exposes its child through
     * {@code getChildAt(0)}; a WebView's own {@code getScrollY()} is the document offset.
     */
    private int getScrollYOffset() {
        if (getChildCount() == 0) {
            return 0;
        }
        View child = getChildAt(0);
        return child == null ? 0 : child.getScrollY();
    }

    /** Stop the spinner from the activity, whatever state the gesture ended in. */
    public void finishRefreshing() {
        if (isRefreshing()) {
            setRefreshing(false);
        }
        setEnabled(true);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
