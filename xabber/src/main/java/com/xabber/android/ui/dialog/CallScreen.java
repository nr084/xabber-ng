package com.xabber.android.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xabber.android.R;
import com.xabber.android.data.call.OutgoingMediaSession;

/** Shared call surface for calls started from a chat and answered from a notification. */
public final class CallScreen extends Dialog {
    private final FrameLayout mediaArea;
    private final LinearLayout controlsArea;
    private final TextView avatar;
    private final TextView status;
    private final TextView connectionQuality;
    private final android.widget.Chronometer duration;
    private OutgoingMediaSession media;
    private OutgoingMediaSession.LinkQuality currentQuality;
    private final Runnable sampleConnection = this::sampleConnectionQuality;

    public CallScreen(Context context, int title, String contact, int initialStatus) {
        super(context, R.style.NgCallScreen);
        setTitle(title);
        setCanceledOnTouchOutside(false);
        var window = getWindow();
        if (window != null) WindowCompat.setDecorFitsSystemWindows(window, false);

        var root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(safe.left + dp(16), safe.top + dp(10), safe.right + dp(16), safe.bottom + dp(16));
            return insets;
        });

        connectionQuality = label(12, Color.WHITE);
        connectionQuality.setMaxLines(2);
        connectionQuality.setPadding(dp(10), dp(4), dp(10), dp(4));
        connectionQuality.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        var indicatorSize = new LinearLayout.LayoutParams(-2, -2);
        indicatorSize.gravity = Gravity.RIGHT;
        indicatorSize.bottomMargin = dp(4);
        root.addView(connectionQuality, indicatorSize);
        showConnectionQuality(OutgoingMediaSession.LinkQuality.CHECKING);

        var body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        var content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        body.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView kind = label(14, 0xFFA9B9D2);
        kind.setText(title);
        content.addView(kind);

        TextView name = label(30, Color.WHITE);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setText(contact);
        var nameSize = new LinearLayout.LayoutParams(-1, -2);
        nameSize.topMargin = dp(6);
        content.addView(name, nameSize);

        status = label(15, 0xFFB8C2D3);
        ViewCompat.setAccessibilityLiveRegion(status, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText(initialStatus);
        content.addView(status);
        duration = new android.widget.Chronometer(getContext());
        duration.setTextColor(Color.WHITE);
        duration.setTextSize(20);
        duration.setGravity(Gravity.CENTER);
        duration.setVisibility(View.GONE);
        content.addView(duration);
        setStatus(initialStatus);

        mediaArea = new FrameLayout(getContext());
        var mediaSize = new LinearLayout.LayoutParams(-1, 0, 1);
        mediaSize.setMargins(0, dp(12), 0, dp(12));
        content.addView(mediaArea, mediaSize);

        avatar = label(36, 0xFFDCE8FF);
        var badge = new GradientDrawable();
        badge.setShape(GradientDrawable.OVAL);
        badge.setColors(new int[]{0xFF243E66, 0xFF172030});
        avatar.setBackground(badge);
        if (!contact.isBlank()) avatar.setText(contact.substring(0, contact.offsetByCodePoints(0, 1)));
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        var badgeSize = new FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER);
        mediaArea.addView(avatar, badgeSize);

        controlsArea = new LinearLayout(getContext());
        controlsArea.setOrientation(LinearLayout.VERTICAL);
        var controlsScroll = new ScrollView(getContext());
        controlsScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        controlsScroll.addView(controlsArea, new ScrollView.LayoutParams(-1, -2));
        body.addView(controlsScroll, new LinearLayout.LayoutParams(-1, -2));
        root.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int height = bottom - top;
            boolean wide = width >= dp(600) && width > height;
            int orientation = wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
            if (body.getOrientation() != orientation) {
                body.setOrientation(orientation);
                body.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);
                content.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 1)
                        : new LinearLayout.LayoutParams(-1, 0, 1));
            }
            int availableHeight = height - root.getPaddingTop() - root.getPaddingBottom()
                    - connectionQuality.getMeasuredHeight() - indicatorSize.bottomMargin;
            int panelHeight = !wide && availableHeight < dp(360)
                    ? Math.max(dp(48), availableHeight - dp(100)) : -2;
            int availableWidth = Math.max(0, width - root.getPaddingLeft() - root.getPaddingRight());
            int panelWidth = Math.min(availableWidth, dp(wide ? 310 : 360));
            var size = controlsScroll.getLayoutParams();
            if (size.width != panelWidth || size.height != panelHeight) {
                controlsScroll.setLayoutParams(new LinearLayout.LayoutParams(panelWidth, panelHeight));
            }
        });
        setContentView(root);
    }

    public void setStatus(int text) {
        status.setText(text);
        if (text == R.string.ng_media_connected && duration.getVisibility() != View.VISIBLE) {
            duration.setBase(android.os.SystemClock.elapsedRealtime());
            duration.setVisibility(View.VISIBLE);
            if (isShowing()) duration.start();
        }
    }

    public void monitorConnection(OutgoingMediaSession session) {
        media = session;
    }

    private void sampleConnectionQuality() {
        if (!isShowing() || media == null) return;
        media.readLinkQuality(level -> connectionQuality.post(() -> {
            if (!isShowing()) return;
            showConnectionQuality(level);
            connectionQuality.postDelayed(sampleConnection, 2_000);
        }));
    }

    private void showConnectionQuality(OutgoingMediaSession.LinkQuality quality) {
        if (quality == currentQuality) return;
        currentQuality = quality;
        int text;
        int color;
        int background;
        switch (quality) {
            case GOOD -> { text = R.string.ng_call_link_good; color = 0xFF91E5B0; background = 0xFF13271D; }
            case UNSTABLE -> { text = R.string.ng_call_link_unstable; color = 0xFFFFDA86; background = 0xFF302516; }
            case WEAK -> { text = R.string.ng_call_link_weak; color = 0xFFFFA9AB; background = 0xFF351B20; }
            default -> { text = R.string.ng_call_link_checking; color = 0xFFC0C9D8; background = 0xFF20252E; }
        }
        var badge = new GradientDrawable();
        badge.setCornerRadius(dp(14));
        badge.setColor(background);
        connectionQuality.setBackground(badge);
        connectionQuality.setTextColor(color);
        connectionQuality.setText(text);
    }

    void setControls(View controls) {
        controlsArea.addView(controls);
    }

    void addRemoteVideo(View video) {
        mediaArea.addView(video, new FrameLayout.LayoutParams(-1, -1));
    }

    void showRemoteVideo(View video) {
        avatar.setVisibility(View.GONE);
        video.setVisibility(View.VISIBLE);
    }

    @Override protected void onStart() {
        super.onStart();
        var window = getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        connectionQuality.post(sampleConnection);
        if (duration.getVisibility() == View.VISIBLE) duration.start();
    }

    @Override protected void onStop() {
        connectionQuality.removeCallbacks(sampleConnection);
        duration.stop();
        super.onStop();
    }

    private TextView label(int size, int color) {
        var text = new TextView(getContext());
        text.setGravity(Gravity.CENTER);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }
}
