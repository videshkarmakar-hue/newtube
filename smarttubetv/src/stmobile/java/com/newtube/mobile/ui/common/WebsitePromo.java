package com.newtube.mobile.ui.common;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.update.AppUpdateManager;

import java.lang.ref.WeakReference;

/**
 * Random, rarely-shown developer website promotion: a clean bottom sheet ("Visit My Official
 * Website!") that slides up with an iOS-style ease, on the Home screen only, some time after
 * the user starts browsing. It never repeats in the same app session (process), stays away
 * for {@link #MIN_GAP_MS} after any showing, and only shows in a random share of sessions
 * ({@link #SESSION_CHANCE}). Every way out (X, "Maybe Later", scrim tap, swipe down, or leaving
 * Home) closes it; the user is never blocked.
 *
 * <p>The sheet surface, 24dp top corners and scrim come from
 * {@code ThemeOverlay.MYtube.WebsiteSheet} (a theme setting - see AGENTS.md); only the content
 * motion lives here.</p>
 */
public final class WebsitePromo {
    /** The developer's site the popup promotes. */
    private static final String SITE_URL = "https://videshkarmakarlive.vercel.app/";
    private static final String PREFS = "website_promo";
    private static final String KEY_LAST_SHOWN = "last_shown_at";
    /** Any showing keeps the popup away for this long. */
    private static final long MIN_GAP_MS = 3L * 24L * 60L * 60L * 1000L;
    /** Share of app sessions (cold starts) that may show the popup at all. */
    private static final double SESSION_CHANCE = 0.4;
    /** "Suddenly, at a random time" after Home comes to the front. */
    private static final long MIN_DELAY_MS = 7_000L;
    private static final long MAX_DELAY_MS = 18_000L;
    private static final long ENTER_MS = 420L;
    private static final long CHILD_MS = 360L;
    private static final long CHILD_STAGGER_MS = 60L;
    private static final long EXIT_MS = 200L;
    /** Mockup sheet animation: cubic-bezier(0.22, 1, 0.36, 1). */
    private static final Interpolator IOS_EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static boolean sSessionDecided;
    private static boolean sSessionWillShow;
    private static boolean sShownThisSession;
    @Nullable private static Runnable sPending;
    @Nullable private static BottomSheetDialog sDialog;

    private WebsitePromo() {
    }

    /**
     * Call from the host screen's onResume. Decides random timing for this session and posts the
     * popup; never throws and never blocks.
     */
    public static void onHostResumed(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || sShownThisSession || sDialog != null || sPending != null) {
            return;
        }
        if (AppUpdateManager.hasForcedUpdate(activity) || MobileSheets.isPickerShown()
                || DeveloperCredit.isBusy()) {
            return;
        }
        if (insideGap(activity) || DeveloperCredit.recentlyShown(activity)) {
            return;
        }
        if (!sSessionDecided) {
            sSessionDecided = true;
            sSessionWillShow = Math.random() < SESSION_CHANCE;
        }
        if (!sSessionWillShow) {
            return;
        }

        long delay = MIN_DELAY_MS + (long) (Math.random() * (MAX_DELAY_MS - MIN_DELAY_MS));
        WeakReference<Activity> ref = new WeakReference<>(activity);
        sPending = () -> {
            sPending = null;
            Activity host = ref.get();
            if (host == null || host.isFinishing() || host.isDestroyed() || !host.hasWindowFocus()) {
                return;
            }
            if (AppUpdateManager.hasForcedUpdate(host) || MobileSheets.isPickerShown()
                    || DeveloperCredit.isBusy()) {
                return;
            }
            show(host);
        };
        HANDLER.postDelayed(sPending, delay);
    }

    /** Call from the host screen's onPause: cancel a pending popup and close a showing one. */
    public static void onHostPaused() {
        if (sPending != null) {
            HANDLER.removeCallbacks(sPending);
            sPending = null;
        }
        if (sDialog != null) {
            BottomSheetDialog dialog = sDialog;
            sDialog = null;
            dialog.dismiss();
        }
    }

    /** True while a website promo is showing or waiting its random delay. */
    static boolean isBusy() {
        return sDialog != null || sPending != null;
    }

    /** True while inside the minimum gap after a previous showing. */
    static boolean recentlyShown(Context context) {
        return insideGap(context);
    }

    private static boolean insideGap(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long last = prefs.getLong(KEY_LAST_SHOWN, 0L);
        if (last <= 0L) {
            return false;
        }
        long now = System.currentTimeMillis();
        // A clock set back also counts as "not yet": no burst of popups.
        return now < last || now - last < MIN_GAP_MS;
    }

    private static void show(Activity activity) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putLong(KEY_LAST_SHOWN, System.currentTimeMillis()).apply();
        sShownThisSession = true;

        BottomSheetDialog dialog = new BottomSheetDialog(activity, R.style.ThemeOverlay_MYtube_WebsiteSheet);
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_website_promo, null);
        dialog.setContentView(content);
        sDialog = dialog;

        // Banner keeps the mockup's 16:9 frame at any screen width.
        FrameLayout bannerFrame = content.findViewById(R.id.website_promo_banner_frame);
        bannerFrame.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int height = Math.round(width * 9f / 16f);
            if (width > 0 && bottom - top != height) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                lp.height = height;
                v.setLayoutParams(lp);
            }
        });

        View header = content.findViewById(R.id.website_promo_header);
        View banner = content.findViewById(R.id.website_promo_banner_frame);
        View actions = content.findViewById(R.id.website_promo_actions);

        content.findViewById(R.id.website_promo_close).setOnClickListener(v -> animateClose(dialog, content));
        content.findViewById(R.id.website_promo_later).setOnClickListener(v -> animateClose(dialog, content));
        content.findViewById(R.id.website_promo_visit).setOnClickListener(v -> {
            animateClose(dialog, content);
            openSite(activity);
        });

        dialog.setOnShowListener(d -> {
            if (sDialog == dialog) {
                animateIn(activity, content, header, banner, actions);
            }
        });
        dialog.setOnDismissListener(d -> {
            if (sDialog == dialog) {
                sDialog = null;
            }
        });
        dialog.show();
    }

    /** Sheet rises and fades in (420 ms iOS ease); header, banner and actions follow in a stagger. */
    private static void animateIn(Activity activity, View content, View header, View banner, View actions) {
        if (animationsDisabled(activity)) {
            return;
        }
        float risePx = 40f * activity.getResources().getDisplayMetrics().density;
        float childRisePx = 12f * activity.getResources().getDisplayMetrics().density;

        content.setAlpha(0f);
        content.setTranslationY(risePx);
        content.animate().alpha(1f).translationY(0f)
                .setDuration(ENTER_MS).setInterpolator(IOS_EASE).start();

        View[] children = {header, banner, actions};
        long delay = CHILD_STAGGER_MS;
        for (View child : children) {
            if (child == null) {
                continue;
            }
            child.setAlpha(0f);
            child.setTranslationY(childRisePx);
            child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(delay).setDuration(CHILD_MS).setInterpolator(IOS_EASE).start();
            delay += CHILD_STAGGER_MS;
        }
    }

    /** Fades and slides the sheet content down (200 ms), then dismisses the dialog. */
    private static void animateClose(BottomSheetDialog dialog, View content) {
        if (Boolean.TRUE.equals(content.getTag())) {
            return; // already closing
        }
        content.setTag(Boolean.TRUE);
        if (animationsDisabled(content.getContext())) {
            if (sDialog == dialog) {
                sDialog = null;
            }
            dialog.dismiss();
            return;
        }
        content.animate().cancel();
        content.animate().alpha(0f).translationY(28f * content.getResources().getDisplayMetrics().density)
                .setDuration(EXIT_MS).setInterpolator(Motion.STANDARD)
                .withEndAction(() -> {
                    if (sDialog == dialog) {
                        sDialog = null;
                    }
                    dialog.dismiss();
                }).start();
    }

    private static void openSite(Activity activity) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(SITE_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.mobile_website_promo_no_browser, Toast.LENGTH_SHORT).show();
        }
    }

    /** True when the system animator duration scale is off (reduced-motion setting). */
    private static boolean animationsDisabled(Context context) {
        try {
            return Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }
}
