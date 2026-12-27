package com.liskovsoft.smartyoutubetv2.tv.ui.main;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SplashPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView;
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity;
import com.liskovsoft.smartyoutubetv2.tv.R;

public class SplashActivity extends MotherActivity implements SplashView {
    private static final String TAG = SplashActivity.class.getSimpleName();
    /**
     * MYtube splash, cinematic cut (about 1.75 s end to end): the frosted card settles up
     * into place while the logo pops in, the wordmark's letter-spacing tightens to rest,
     * the tagline rises, and the hairline sweeps once across enter+hold; then the card
     * lifts a touch and fades into Browse's own fade. A tap skips straight into the app,
     * and with system animations off the splash routes immediately.
     */
    private static final long BRAND_ENTER_DURATION_MS = 700;
    private static final long LOGO_ENTER_DURATION_MS = 520;
    private static final long LOGO_ENTER_DELAY_MS = 80;
    private static final long NAME_SETTLE_DURATION_MS = 780;
    private static final long NAME_SETTLE_DELAY_MS = 120;
    private static final long TAGLINE_ENTER_DURATION_MS = 520;
    private static final long TAGLINE_ENTER_DELAY_MS = 340;
    private static final long PROGRESS_SWEEP_DURATION_MS = 1150;
    private static final long PROGRESS_SWEEP_DELAY_MS = 150;
    private static final long HOLD_DURATION_MS = 400;
    private static final long EXIT_DURATION_MS = 450;
    private static final float ENTER_START_SCALE = 1.12f;
    private static final float ENTER_RISE_DP = 14f;
    private static final float LOGO_START_SCALE = 0.75f;
    private static final float NAME_SPACING_START = 0.22f;
    private static final float NAME_SPACING_END = 0.01f;
    private static final float EXIT_END_SCALE = 0.96f;
    private static final float EXIT_RISE_DP = -10f;
    private static final float BLUR_RADIUS_DP = 48f;
    private Intent mNewIntent;
    private SplashPresenter mPresenter;
    private View mRoot;
    private View mBrand;
    private View mLogo;
    private TextView mName;
    private View mTagline;
    private View mProgress;
    private AnimatorSet mSplashAnimation;
    private boolean mAnimationCancelled;
    private boolean mRouted;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                "splash onCreate data=" + (getIntent() != null ? getIntent().getDataString() : null));
        mNewIntent = getIntent();

        if (restorePictureInPictureIfLauncherIntent(mNewIntent)) {
            finish();
            return;
        }

        if (isLauncherIntent(mNewIntent)) {
            showAnimatedSplash();
        } else {
            routeToApp();
        }

        //finish();
    }

    /**
     * Keep the manifest's Theme.MYtube.Splash. The TV base applies MainUIData's color-scheme
     * theme here, which would replace the frosted splash window with a Leanback theme.
     */
    @Override
    protected void initTheme() {
        // No TV color-scheme overlay on the splash.
    }

    private void showAnimatedSplash() {
        // MotherActivity resets the theme to FitSystemWindows; restore the splash theme before
        // the decor is created so windowIsTranslucent and the 40% cream background apply.
        setTheme(R.style.Theme_MYtube_Splash);
        if (Build.VERSION.SDK_INT >= 31) {
            float blurPx = BLUR_RADIUS_DP * getResources().getDisplayMetrics().density;
            getWindow().setBackgroundBlurRadius(Math.round(blurPx));
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        getWindow().setBackgroundDrawableResource(R.color.mobile_splash_background);

        // Reduced motion: no choreography, straight into the app.
        if (animationsDisabled()) {
            routeToApp();
            return;
        }

        setContentView(R.layout.activity_splash);
        mRoot = findViewById(R.id.splash_root);
        mBrand = findViewById(R.id.splash_brand);
        mLogo = findViewById(R.id.splash_logo);
        mName = findViewById(R.id.splash_name);
        mTagline = findViewById(R.id.splash_tagline);
        mProgress = findViewById(R.id.splash_progress);
        if (mBrand == null || mLogo == null || mName == null || mProgress == null) {
            routeToApp();
            return;
        }

        // A tap anywhere skips the rest of the sequence.
        if (mRoot != null) {
            mRoot.setOnTouchListener((view, event) -> {
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN && !mRouted) {
                    mAnimationCancelled = true;
                    cancelSplashAnimation();
                    routeToApp();
                    return true;
                }
                return false;
            });
        }

        float density = getResources().getDisplayMetrics().density;
        float enterRisePx = ENTER_RISE_DP * density;

        // Initial states: card slightly large, low and transparent; logo shrunk; the
        // wordmark wide-tracked; tagline sunk; the hairline not yet swept.
        mBrand.setAlpha(0f);
        mBrand.setScaleX(ENTER_START_SCALE);
        mBrand.setScaleY(ENTER_START_SCALE);
        mBrand.setTranslationY(enterRisePx);
        mLogo.setAlpha(0f);
        mLogo.setScaleX(LOGO_START_SCALE);
        mLogo.setScaleY(LOGO_START_SCALE);
        mName.setLetterSpacing(NAME_SPACING_START);
        if (mTagline != null) {
            mTagline.setAlpha(0f);
            mTagline.setTranslationY(6f * density);
        }
        mProgress.setPivotX(0f);
        mProgress.setScaleX(0f);

        // The card settles up into place (the main move).
        AnimatorSet brandEnter = new AnimatorSet();
        brandEnter.playTogether(
                ObjectAnimator.ofFloat(mBrand, View.SCALE_X, ENTER_START_SCALE, 1f),
                ObjectAnimator.ofFloat(mBrand, View.SCALE_Y, ENTER_START_SCALE, 1f),
                ObjectAnimator.ofFloat(mBrand, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(mBrand, View.TRANSLATION_Y, enterRisePx, 0f));
        brandEnter.setDuration(BRAND_ENTER_DURATION_MS);
        brandEnter.setInterpolator(new DecelerateInterpolator(1.8f));

        // The logo pops in just behind it.
        AnimatorSet logoEnter = new AnimatorSet();
        logoEnter.playTogether(
                ObjectAnimator.ofFloat(mLogo, View.SCALE_X, LOGO_START_SCALE, 1f),
                ObjectAnimator.ofFloat(mLogo, View.SCALE_Y, LOGO_START_SCALE, 1f),
                ObjectAnimator.ofFloat(mLogo, View.ALPHA, 0f, 1f));
        logoEnter.setDuration(LOGO_ENTER_DURATION_MS);
        logoEnter.setStartDelay(LOGO_ENTER_DELAY_MS);
        logoEnter.setInterpolator(new DecelerateInterpolator(2f));

        // The wordmark's tracking tightens onto its resting spacing.
        ObjectAnimator nameSettle = ObjectAnimator.ofFloat(
                mName, "letterSpacing", NAME_SPACING_START, NAME_SPACING_END);
        nameSettle.setDuration(NAME_SETTLE_DURATION_MS);
        nameSettle.setStartDelay(NAME_SETTLE_DELAY_MS);
        nameSettle.setInterpolator(new DecelerateInterpolator(1.6f));

        AnimatorSet enter = new AnimatorSet();
        enter.playTogether(brandEnter, logoEnter, nameSettle);
        if (mTagline != null) {
            AnimatorSet taglineEnter = new AnimatorSet();
            taglineEnter.playTogether(
                    ObjectAnimator.ofFloat(mTagline, View.ALPHA, 0f, 1f),
                    ObjectAnimator.ofFloat(mTagline, View.TRANSLATION_Y, 6f * density, 0f));
            taglineEnter.setDuration(TAGLINE_ENTER_DURATION_MS);
            taglineEnter.setStartDelay(TAGLINE_ENTER_DELAY_MS);
            taglineEnter.setInterpolator(new DecelerateInterpolator(1.8f));
            enter.play(taglineEnter);
        }

        // A held beat with everything at rest (the hairline is still sweeping).
        ValueAnimator hold = ValueAnimator.ofFloat(0f, 1f);
        hold.setDuration(HOLD_DURATION_MS);

        // Exit: the card lifts a touch and fades, handing over to Browse's own fade.
        AnimatorSet exit = new AnimatorSet();
        exit.playTogether(
                ObjectAnimator.ofFloat(mBrand, View.SCALE_X, 1f, EXIT_END_SCALE),
                ObjectAnimator.ofFloat(mBrand, View.SCALE_Y, 1f, EXIT_END_SCALE),
                ObjectAnimator.ofFloat(mBrand, View.TRANSLATION_Y, 0f, EXIT_RISE_DP * density),
                ObjectAnimator.ofFloat(mBrand, View.ALPHA, 1f, 0f));
        exit.setDuration(EXIT_DURATION_MS);
        exit.setInterpolator(new AccelerateDecelerateInterpolator());

        // The hairline sweeps once across enter+hold, in parallel with the sequence.
        ObjectAnimator progressSweep = ObjectAnimator.ofFloat(mProgress, View.SCALE_X, 0f, 1f);
        progressSweep.setDuration(PROGRESS_SWEEP_DURATION_MS);
        progressSweep.setStartDelay(PROGRESS_SWEEP_DELAY_MS);
        progressSweep.setInterpolator(new DecelerateInterpolator(1.3f));

        AnimatorSet sequence = new AnimatorSet();
        sequence.playSequentially(enter, hold, exit);

        mSplashAnimation = new AnimatorSet();
        mSplashAnimation.playTogether(sequence, progressSweep);
        mSplashAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                mAnimationCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!mAnimationCancelled && !isFinishing() && !isDestroyed()) {
                    routeToApp();
                }
            }
        });
        mSplashAnimation.start();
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

    private void routeToApp() {
        if (mRouted || isFinishing() || isDestroyed()) {
            return;
        }
        // NEWTUBE(greeting): the first launcher open detours through the one-time
        // Greetings splash; it routes back here (non-launcher intent) after Continue,
        // with the seen-flag set, so this runs exactly once per install.
        if (com.newtube.mobile.ui.greeting.MobileGreetingActivity.shouldShow(this)) {
            mRouted = true;
            com.newtube.mobile.ui.greeting.MobileGreetingActivity.start(this);
            finish();
            return;
        }
        mRouted = true;
        mPresenter = SplashPresenter.instance(this);
        mPresenter.setView(this);
        mPresenter.onViewInitialized();
    }

    private boolean isLauncherIntent(Intent intent) {
        return intent == null
                || (Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                && intent.getData() == null);
    }

    private void cancelSplashAnimation() {
        if (mSplashAnimation != null) {
            mSplashAnimation.cancel();
            mSplashAnimation = null;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);

        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                "splash onNewIntent data=" + (intent != null ? intent.getDataString() : null));
        mNewIntent = intent;

        if (restorePictureInPictureIfLauncherIntent(intent)) {
            finish();
            return;
        }

        if (mRouted && mPresenter != null) {
            mPresenter.onViewInitialized();
        } else if (!isLauncherIntent(intent)) {
            cancelSplashAnimation();
            routeToApp();
        }
    }

    @Override
    protected void onDestroy() {
        cancelSplashAnimation();
        super.onDestroy();
        if (mPresenter != null) {
            mPresenter.onViewDestroyed();
        }
    }

    @Override
    public Intent getNewIntent() {
        return mNewIntent;
    }

    @Override
    public void finishView() {
        try {
            finish();
        } catch (NullPointerException e) {
            // NullPointerException: Attempt to invoke virtual method 'void com.android.server.wm.DisplayContent.moveStack(com.android.server.wm.TaskStack, boolean)'
            e.printStackTrace();
        }
    }

    private boolean restorePictureInPictureIfLauncherIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_MAIN.equals(intent.getAction())
                || !intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                || !(getApplication() instanceof MainApplication)) {
            return false;
        }
        return ((MainApplication) getApplication()).restorePictureInPictureFromLauncher(this);
    }
}
