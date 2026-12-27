package com.liskovsoft.smartyoutubetv2.tv.ui.main;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SplashPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView;
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity;
import com.liskovsoft.smartyoutubetv2.tv.R;

public class SplashActivity extends MotherActivity implements SplashView {
    private static final String TAG = SplashActivity.class.getSimpleName();
    /** MYtube splash: zoom-out reveal, hold, then a smooth zoom-out into the app. */
    private static final long ENTER_DURATION_MS = 650;
    private static final long HOLD_DURATION_MS = 3500;
    private static final long EXIT_DURATION_MS = 500;
    private static final float ENTER_START_SCALE = 1.45f;
    private static final float EXIT_END_SCALE = 0.80f;
    private static final float BLUR_RADIUS_DP = 48f;
    private Intent mNewIntent;
    private SplashPresenter mPresenter;
    private View mBrand;
    private AnimatorSet mSplashAnimation;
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

        setContentView(R.layout.activity_splash);
        mBrand = findViewById(R.id.splash_brand);
        if (mBrand == null) {
            routeToApp();
            return;
        }

        // Start zoomed in and transparent, then zoom out into place.
        mBrand.setAlpha(0f);
        mBrand.setScaleX(ENTER_START_SCALE);
        mBrand.setScaleY(ENTER_START_SCALE);

        AnimatorSet enter = new AnimatorSet();
        enter.playTogether(
                ObjectAnimator.ofFloat(mBrand, View.SCALE_X, ENTER_START_SCALE, 1f),
                ObjectAnimator.ofFloat(mBrand, View.SCALE_Y, ENTER_START_SCALE, 1f),
                ObjectAnimator.ofFloat(mBrand, View.ALPHA, 0f, 1f));
        enter.setDuration(ENTER_DURATION_MS);
        enter.setInterpolator(new DecelerateInterpolator(2f));

        // Hold, then zoom out and fade before the app opens.
        AnimatorSet exit = new AnimatorSet();
        exit.playTogether(
                ObjectAnimator.ofFloat(mBrand, View.SCALE_X, 1f, EXIT_END_SCALE),
                ObjectAnimator.ofFloat(mBrand, View.SCALE_Y, 1f, EXIT_END_SCALE),
                ObjectAnimator.ofFloat(mBrand, View.ALPHA, 1f, 0f));
        exit.setDuration(EXIT_DURATION_MS);
        exit.setInterpolator(new AccelerateDecelerateInterpolator());
        exit.setStartDelay(HOLD_DURATION_MS);

        mSplashAnimation = new AnimatorSet();
        mSplashAnimation.playSequentially(enter, exit);
        mSplashAnimation.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!mCancelled && !isFinishing() && !isDestroyed()) {
                    routeToApp();
                }
            }
        });
        mSplashAnimation.start();
    }

    private void routeToApp() {
        if (mRouted || isFinishing() || isDestroyed()) {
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
