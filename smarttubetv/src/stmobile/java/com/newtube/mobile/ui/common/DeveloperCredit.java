package com.newtube.mobile.ui.common;

import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;
import com.newtube.mobile.update.AppUpdateManager;

import java.lang.ref.WeakReference;

/**
 * Random, rarely-shown Developer Credit popup (Bento UI): a centered card over a dark scrim
 * with the developer photo banner and five 3D bento tiles. It enters with an iOS spring
 * zoom-in (card scales 0.91 -> 1.012 -> 1 while fading and rising; tiles tilt in from
 * rotateX(-22) one after another) and leaves with a quick zoom-out.
 *
 * <p>Shown only on the Home screen, some random seconds after it resumes, in a random share of
 * app sessions, never while playback is active (full player or a docked mini player) and never
 * when a dialog, the App Update prompt or the website promo is up. Any showing keeps it away
 * for {@link #MIN_GAP_MS}, and it never shows twice in one app session. Every way out (X,
 * Close tile, backdrop tap, Back) dismisses it.</p>
 */
public final class DeveloperCredit {
    private static final String SITE_URL = "https://videshkarmakarlive.vercel.app/";
    private static final String PREFS = "developer_credit";
    private static final String KEY_LAST_SHOWN = "last_shown_at";
    /** Any showing keeps this popup (and the website promo) away for this long. */
    private static final long MIN_GAP_MS = 3L * 24L * 60L * 60L * 1000L;
    /** Share of app sessions (cold starts) that may show the popup at all. */
    private static final double SESSION_CHANCE = 0.35;
    /** "Suddenly, at a random time" after Home comes to the front. */
    private static final long MIN_DELAY_MS = 9_000L;
    private static final long MAX_DELAY_MS = 24_000L;
    /** Mockup motion: cubic-bezier(0.22, 1, 0.36, 1) for the pop-in / tiles, (0.32, 0.72, 0, 1) out. */
    private static final Interpolator IOS_EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Interpolator IOS_BACKDROP = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    private static final long BACKDROP_IN_MS = 320L;
    private static final long CARD_IN_MS = 460L;
    private static final long TILE_IN_MS = 360L;
    private static final long EXIT_MS = 240L;
    /** Mockup tile stagger delays: 40, 80, 115, 150, 185 ms (plus 60 ms so the card is visible). */
    private static final long[] TILE_DELAY_MS = {100L, 140L, 175L, 210L, 245L};

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static boolean sSessionDecided;
    private static boolean sSessionWillShow;
    private static boolean sShownThisSession;
    @Nullable private static Runnable sPending;
    @Nullable private static Dialog sDialog;

    private DeveloperCredit() {
    }

    /** Call from the host screen's onResume. Never blocks and never throws. */
    public static void onHostResumed(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || sShownThisSession || sDialog != null || sPending != null) {
            return;
        }
        if (AppUpdateManager.hasForcedUpdate(activity) || MobileSheets.isPickerShown()
                || MiniPlayerBridge.isActive() || WebsitePromo.isBusy()) {
            return;
        }
        if (recentlyShown(activity) || WebsitePromo.recentlyShown(activity)) {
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
            // Never interrupt playback or another overlay.
            if (AppUpdateManager.hasForcedUpdate(host) || MobileSheets.isPickerShown()
                    || MiniPlayerBridge.isActive() || WebsitePromo.isBusy()) {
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
            Dialog dialog = sDialog;
            sDialog = null;
            dialog.dismiss();
        }
    }

    /** True while a credit popup is showing or waiting its random delay. */
    static boolean isBusy() {
        return sDialog != null || sPending != null;
    }

    /** True while inside the minimum gap after a previous showing. */
    static boolean recentlyShown(Context context) {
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

        Dialog dialog = new Dialog(activity, R.style.Theme_MYtube_Dialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View root = LayoutInflater.from(activity).inflate(R.layout.dialog_mobile_developer_credit, null);
        dialog.setContentView(root);
        sDialog = dialog;

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.setGravity(Gravity.CENTER);
            window.setDimAmount(0f);
            WindowCompat.setDecorFitsSystemWindows(window, false);
        }

        // Draw the scrim under the system bars; the card stays inside the safe area.
        View safe = root.findViewById(R.id.credit_safe);
        ViewCompat.setOnApplyWindowInsetsListener(safe, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(safe);

        TextView version = root.findViewById(R.id.credit_version);
        version.setText(activity.getString(R.string.mobile_credit_version, versionName(activity)));

        View backdrop = root.findViewById(R.id.credit_backdrop);
        View card = root.findViewById(R.id.credit_card);
        View[] tiles = {
                root.findViewById(R.id.credit_tile_1),
                root.findViewById(R.id.credit_tile_2),
                root.findViewById(R.id.credit_tile_3),
                root.findViewById(R.id.credit_tile_4),
                root.findViewById(R.id.credit_tile_5),
        };

        backdrop.setOnClickListener(v -> animateClose(dialog, backdrop, card));
        root.findViewById(R.id.credit_close).setOnClickListener(v -> animateClose(dialog, backdrop, card));
        root.findViewById(R.id.credit_tile_5).setOnClickListener(v -> animateClose(dialog, backdrop, card));
        root.findViewById(R.id.credit_tile_4).setOnClickListener(v -> {
            animateClose(dialog, backdrop, card);
            openSite(activity);
        });

        dialog.setOnShowListener(d -> {
            if (sDialog == dialog) {
                animateIn(activity, backdrop, card, tiles);
            }
        });
        dialog.setOnDismissListener(d -> {
            if (sDialog == dialog) {
                sDialog = null;
            }
        });
        dialog.show();
    }

    private static String versionName(Context context) {
        try {
            String name = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
            return name != null ? name : "";
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /**
     * iOS spring zoom-in: backdrop fades in (320 ms); the card pops from 0.91 / +26dp to
     * 1.012 / -3dp at 65% and settles at 1.0 (460 ms); the five bento tiles tilt in from
     * rotateX(-22) + scale 0.94, staggered.
     */
    private static void animateIn(Activity activity, View backdrop, View card, View[] tiles) {
        if (animationsDisabled(activity)) {
            return;
        }
        float density = activity.getResources().getDisplayMetrics().density;
        float cardRise = 26f * density;
        float cardOvershoot = -3f * density;
        float tileRise = 16f * density;

        backdrop.setAlpha(0f);
        backdrop.animate().alpha(1f).setDuration(BACKDROP_IN_MS)
                .setInterpolator(IOS_BACKDROP).start();

        card.setAlpha(0f);
        card.setTranslationY(cardRise);
        card.setScaleX(0.91f);
        card.setScaleY(0.91f);
        ObjectAnimator pop = ObjectAnimator.ofPropertyValuesHolder(card,
                PropertyValuesHolder.ofKeyframe(View.ALPHA,
                        Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(0.65f, 1f), Keyframe.ofFloat(1f, 1f)),
                PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y,
                        Keyframe.ofFloat(0f, cardRise), Keyframe.ofFloat(0.65f, cardOvershoot),
                        Keyframe.ofFloat(1f, 0f)),
                PropertyValuesHolder.ofKeyframe(View.SCALE_X,
                        Keyframe.ofFloat(0f, 0.91f), Keyframe.ofFloat(0.65f, 1.012f),
                        Keyframe.ofFloat(1f, 1f)),
                PropertyValuesHolder.ofKeyframe(View.SCALE_Y,
                        Keyframe.ofFloat(0f, 0.91f), Keyframe.ofFloat(0.65f, 1.012f),
                        Keyframe.ofFloat(1f, 1f)));
        pop.setDuration(CARD_IN_MS);
        pop.setInterpolator(IOS_EASE);
        pop.start();

        for (int i = 0; i < tiles.length; i++) {
            View tile = tiles[i];
            if (tile == null) {
                continue;
            }
            tile.setCameraDistance(960f * density);
            tile.setAlpha(0f);
            tile.setTranslationY(tileRise);
            tile.setScaleX(0.94f);
            tile.setScaleY(0.94f);
            tile.setRotationX(-22f);
            long delay = i < TILE_DELAY_MS.length ? TILE_DELAY_MS[i] : TILE_DELAY_MS[TILE_DELAY_MS.length - 1];
            ObjectAnimator enter = ObjectAnimator.ofPropertyValuesHolder(tile,
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, tileRise, 0f),
                    PropertyValuesHolder.ofFloat(View.ROTATION_X, -22f, 0f),
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.94f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.94f, 1f));
            enter.setStartDelay(delay);
            enter.setDuration(TILE_IN_MS);
            enter.setInterpolator(IOS_EASE);
            enter.start();
        }
    }

    /** Quick iOS style zoom-out: backdrop fades, card shrinks to 0.94 and slides 18dp down. */
    private static void animateClose(Dialog dialog, View backdrop, View card) {
        if (Boolean.TRUE.equals(card.getTag())) {
            return; // already closing
        }
        card.setTag(Boolean.TRUE);
        if (animationsDisabled(card.getContext())) {
            if (sDialog == dialog) {
                sDialog = null;
            }
            dialog.dismiss();
            return;
        }
        float density = card.getResources().getDisplayMetrics().density;
        card.animate().cancel();
        backdrop.animate().cancel();
        backdrop.animate().alpha(0f).setDuration(EXIT_MS).setInterpolator(IOS_BACKDROP).start();
        card.animate().alpha(0f).translationY(18f * density)
                .scaleX(0.94f).scaleY(0.94f)
                .setDuration(EXIT_MS).setInterpolator(IOS_BACKDROP)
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
