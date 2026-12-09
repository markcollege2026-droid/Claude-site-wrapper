package app.claudewebview.locked.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.claudewebview.locked.R;

/**
 * A native, in-app panel that covers the WebView when there is nothing legitimate to show: a blocked
 * page, a network error, an unavailable network guard, or the "blocked" notice for a refused
 * navigation.
 *
 * <p>It is a real view hierarchy (not HTML), so it cannot be reached, styled or scripted by the page,
 * and it stays visible regardless of what the WebView is doing underneath. The alternative - an
 * {@code about:blank} page with injected markup - would be a second, weaker rendering surface for the
 * same message.</p>
 */
public final class StatusOverlay extends FrameLayout {

    /** Callbacks the activity implements. */
    public interface Listener {
        /** "Back to claude.ai" was pressed. */
        void onReloadRequested();

        /** "Copy diagnostics" was pressed. */
        void onCopyDiagnosticsRequested();

        /** "Dismiss" was pressed. */
        void onDismissRequested();
    }

    private final TextView titleView;
    private final TextView bodyView;
    private final TextView detailView;
    private final Button reloadButton;
    private final Button dismissButton;

    public StatusOverlay(Context context, final Listener listener) {
        super(context);
        setId(R.id.status_overlay);
        setBackgroundResource(R.drawable.overlay_scrim);
        setClickable(true);
        setFocusable(true);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.overlay_card);
        int padding = dp(16);
        card.setPadding(padding, padding, padding, padding);

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(getResources().getColor(R.color.on_card));
        card.addView(titleView);

        bodyView = new TextView(context);
        bodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bodyView.setTextColor(getResources().getColor(R.color.on_card));
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = dp(8);
        bodyView.setLayoutParams(bodyParams);
        card.addView(bodyView);

        ScrollView detailScroll = new ScrollView(context);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollParams.topMargin = dp(8);
        detailScroll.setLayoutParams(scrollParams);
        detailView = new TextView(context);
        detailView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        detailView.setTextColor(getResources().getColor(R.color.on_card_muted));
        detailView.setTypeface(Typeface.MONOSPACE);
        detailView.setTextIsSelectable(true);
        detailScroll.addView(detailView);
        card.addView(detailScroll);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonsParams.topMargin = dp(12);
        buttons.setLayoutParams(buttonsParams);

        Button copyButton = new Button(context);
        copyButton.setText(R.string.overlay_copy);
        copyButton.setId(R.id.overlay_copy);
        copyButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onCopyDiagnosticsRequested();
            }
        });
        buttons.addView(copyButton);

        reloadButton = new Button(context);
        reloadButton.setText(R.string.overlay_reload);
        reloadButton.setId(R.id.overlay_reload);
        reloadButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onReloadRequested();
            }
        });
        buttons.addView(reloadButton);

        dismissButton = new Button(context);
        dismissButton.setText(R.string.overlay_dismiss);
        dismissButton.setId(R.id.overlay_dismiss);
        dismissButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onDismissRequested();
            }
        });
        buttons.addView(dismissButton);

        card.addView(buttons);

        TextView footer = new TextView(context);
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        footer.setTextColor(getResources().getColor(R.color.on_card_muted));
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(6);
        footer.setLayoutParams(footerParams);
        footer.setText(R.string.overlay_footer);
        card.addView(footer);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        int margin = dp(16);
        cardParams.setMargins(margin, margin, margin, margin);
        addView(card, cardParams);

        setVisibility(GONE);
    }

    /**
     * Show the panel.
     *
     * @param title  short headline
     * @param body   one or two sentences the user can act on
     * @param detail technical detail (a sanitised URL, a reason name) - selectable, never a token
     */
    public void show(String title, String body, String detail, boolean allowDismissAndReload) {
        titleView.setText(title == null ? "" : title);
        bodyView.setText(body == null ? "" : body);
        detailView.setText(detail == null ? "" : detail);
        reloadButton.setVisibility(allowDismissAndReload ? VISIBLE : GONE);
        dismissButton.setVisibility(allowDismissAndReload ? VISIBLE : GONE);
        setVisibility(VISIBLE);
        bringToFront();
    }

    /** Show a blocked-destination panel. */
    public void showBlocked(String title, String body, String detail) {
        show(title == null ? getContext().getString(R.string.overlay_title_blocked) : title,
                body, detail, true);
    }

    /** Show an error panel (no network, guard unavailable, TLS failure). */
    public void showError(String body) {
        show(getContext().getString(R.string.overlay_title_error), body, "", true);
    }

    public void hide() {
        setVisibility(GONE);
    }

    public boolean isOverlayVisible() {
        return getVisibility() == VISIBLE;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
