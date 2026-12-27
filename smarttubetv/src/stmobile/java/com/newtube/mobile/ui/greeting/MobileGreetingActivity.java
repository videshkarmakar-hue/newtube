package com.newtube.mobile.ui.greeting;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;
import com.newtube.mobile.ui.common.MobileActivity;

/**
 * First-run Greetings splash: a Material 3 note from the creator, shown exactly once -
 * on the first launcher open after install (SplashActivity.routeToApp gates on
 * {@link #shouldShow}), never again after that. Continue (or Back) marks it seen and
 * routes into the app through SplashActivity's non-launcher path, so the presenter
 * chain that normally opens Home runs unchanged.
 *
 * <p>Entrance follows the design mockup's fade-slide-up (480 ms, cubic-bezier(.22,1,.36,1)
 * ≈ DecelerateInterpolator(2)), staggered header → image → note → signature → button.
 * With system animations off it appears at rest with no choreography.
 */
public class MobileGreetingActivity extends MobileActivity {
    private static final String PREFS = "app_greeting";
    private static final String KEY_SEEN = "seen_v1";
    private static final String ACTION_GREETING_DONE = "com.videshkarmakar.mytube.GREETING_DONE";
    private static final long ENTER_DURATION_MS = 480;
    private static final long ENTER_STAGGER_MS = 70;

    /** True until the greeting has been dismissed once on this install. */
    public static boolean shouldShow(Context context) {
        return !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_SEEN, false);
    }

    public static void markSeen(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_SEEN, false)) {
            prefs.edit().putBoolean(KEY_SEEN, true).apply();
        }
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, MobileGreetingActivity.class);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mobile_greeting);

        MaterialButton continueButton = findViewById(R.id.mobile_greeting_continue);
        continueButton.setOnClickListener(v -> onContinue());
        // Back means the same as Continue: this screen is a greeting, not a gate.
        registerBackHandler(this::onContinue);

        animateEntrance();
    }

    @Override
    protected boolean isBackStackScreen() {
        // Transient sheet over SplashActivity: stay out of ViewManager's back stack.
        return false;
    }

    @Override
    protected boolean onThemeChanged(int night) {
        return recolourInPlace(night);
    }

    private void onContinue() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        markSeen(this);
        // Non-launcher intent: SplashActivity routes straight to the app (no animated
        // splash replay), and its presenter finishes it behind Home.
        Intent intent = new Intent(ACTION_GREETING_DONE)
                .setClass(this, SplashActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void animateEntrance() {
        if (animationsDisabled()) {
            return;
        }
        View[] steps = {
                findViewById(R.id.mobile_greeting_header),
                findViewById(R.id.mobile_greeting_image_frame),
                findViewById(R.id.mobile_greeting_note),
                findViewById(R.id.mobile_greeting_signature),
        };
        MaterialButton button = findViewById(R.id.mobile_greeting_continue);
        LinearLayout footer = findViewById(R.id.mobile_greeting_footer);
        float risePx = 14f * getResources().getDisplayMetrics().density;

        long delay = 0;
        for (View step : steps) {
            if (step != null) {
                animateStep(step, risePx, delay);
                delay += ENTER_STAGGER_MS;
            }
        }
        if (footer != null && button != null) {
            animateStep(footer, risePx, delay);
        }
    }

    private void animateStep(View view, float risePx, long delayMs) {
        view.setAlpha(0f);
        view.setTranslationY(risePx);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(ENTER_DURATION_MS)
                .setStartDelay(delayMs)
                .setInterpolator(new DecelerateInterpolator(2f))
                .start();
    }

    /** True when the system animator duration scale is off (reduced-motion setting). */
    private boolean animationsDisabled() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }
}
