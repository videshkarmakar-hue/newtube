package com.newtube.mobile.ui.update;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.update.AppUpdateManager;
import com.newtube.mobile.update.AppUpdateManager.State;
import com.newtube.mobile.update.AppUpdateManager.Status;

import java.io.File;

/**
 * The App Update screen: one status, one button.
 *
 * <p>Opened from Settings &gt; App Update, and automatically on app open when
 * {@link AppUpdateManager} knows a newer release with a direct APK. In that state the
 * screen is deliberately non-dismissable - no back arrow, no close button, back press
 * does nothing, and there is no "skip this version" anywhere in the flow. The only way
 * out is the button: download the APK in-app, then the system installer.</p>
 *
 * <p>A newer release <em>without</em> a direct APK asset shows the in-app
 * "A direct download isn't available for this release" message and a Continue button.
 * No code path here (or in the manager) opens the GitHub release page.</p>
 */
public class MobileUpdateActivity extends MobileActivity {
    private static final int MAX_NOTES_CHARS = 1200;

    private ImageButton mBackButton;
    private TextView mVersionView;
    private TextView mStatusView;
    private View mNotesCard;
    private TextView mNotesView;
    private ProgressBar mProgressView;
    private TextView mPercentView;
    private UpdateProgressRingView mRingView;
    private MaterialButton mPrimaryButton;
    private MaterialButton mSecondaryButton;

    private State mState;
    private boolean mDownloading;
    private int mDownloadPercent;
    private File mDownloadedFile;
    private boolean mAwaitingInstallPermission;

    public static void start(Context context) {
        Intent intent = new Intent(context, MobileUpdateActivity.class);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mobile_update);

        mBackButton = findViewById(R.id.mobile_update_back);
        mVersionView = findViewById(R.id.mobile_update_version);
        mStatusView = findViewById(R.id.mobile_update_status);
        mNotesCard = findViewById(R.id.mobile_update_notes_card);
        mNotesView = findViewById(R.id.mobile_update_notes);
        mProgressView = findViewById(R.id.mobile_update_progress);
        mPercentView = findViewById(R.id.mobile_update_percent);
        mRingView = findViewById(R.id.mobile_update_ring);
        mPrimaryButton = findViewById(R.id.mobile_update_primary);
        mSecondaryButton = findViewById(R.id.mobile_update_secondary);

        mBackButton.setOnClickListener(v -> {
            if (!isBlocking()) {
                finish();
            }
        });
        mPrimaryButton.setOnClickListener(v -> onPrimaryClicked());
        mSecondaryButton.setOnClickListener(v -> {
            AppUpdateManager.checkAsync(this, true, this::render);
            render(AppUpdateManager.state(this));
        });

        // Non-dismissable means exactly that: with a forced update pending, back -
        // gesture, predictive or button - goes nowhere. Otherwise back just pops
        // this transient screen (see isBackStackScreen).
        registerBackHandler(() -> {
            if (!isBlocking()) {
                finish();
            }
        });

        AppUpdateManager.setListener(this::render);
        render(AppUpdateManager.state(this));
        // Opening this screen (Settings row or notification tap) always re-checks fresh:
        // a throttled verdict here would show a stale "up to date" over a known update.
        AppUpdateManager.checkAsync(this, true, this::render);
        AppUpdateManager.requestNotificationPermissionIfNeeded(this);
    }

    @Override
    protected boolean isBackStackScreen() {
        // A transient sheet over whatever screen is below (Settings or Home): it must
        // stay out of ViewManager's back stack, or closing it would leave the app.
        return false;
    }

    @Override
    protected boolean onThemeChanged(int night) {
        return recolourInPlace(night);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppUpdateManager.setListener(this::render);
        if (mDownloadedFile == null) {
            mDownloadedFile = AppUpdateManager.downloadedFile(this);
        }
        if (mAwaitingInstallPermission && mDownloadedFile != null
                && AppUpdateManager.canInstall(this)) {
            mAwaitingInstallPermission = false;
            install(mDownloadedFile);
            return;
        }
        render(AppUpdateManager.state(this));
    }

    @Override
    protected void onDestroy() {
        AppUpdateManager.setListener(null);
        super.onDestroy();
    }

    /** True while a forced update is pending: nothing dismisses this screen. */
    private boolean isBlocking() {
        return mState != null && mState.hasForcedUpdate();
    }

    private void onPrimaryClicked() {
        if (mState == null || mDownloading) {
            return;
        }
        switch (mState.status) {
            case UP_TO_DATE:
            case NO_DIRECT_DOWNLOAD:
                finish();
                break;
            case ERROR:
                AppUpdateManager.checkAsync(this, true, this::render);
                render(AppUpdateManager.state(this));
                break;
            case AVAILABLE:
                if (mDownloadedFile != null) {
                    installOrAskPermission(mDownloadedFile);
                } else {
                    startDownload();
                }
                break;
            default:
                break;
        }
    }

    private void startDownload() {
        mDownloading = true;
        mDownloadPercent = 0;
        render(mState);
        AppUpdateManager.downloadAsync(this, new AppUpdateManager.DownloadCallback() {
            @Override
            public void onProgress(int percent) {
                if (percent >= 0) {
                    mDownloadPercent = percent;
                    mProgressView.setProgress(percent);
                    if (mRingView != null) {
                        mRingView.setProgress(percent);
                    }
                    if (mPercentView != null) {
                        mPercentView.setText(percent + "%");
                    }
                    mPrimaryButton.setText(getString(
                            R.string.mobile_settings_update_downloading, percent));
                    mStatusView.setText(getString(
                            R.string.mobile_settings_update_downloading, percent));
                }
            }

            @Override
            public void onDone(File file) {
                mDownloading = false;
                mDownloadedFile = file;
                installOrAskPermission(file);
            }

            @Override
            public void onError(String message) {
                mDownloading = false;
                mStatusView.setText(R.string.mobile_settings_update_download_failed);
                render(AppUpdateManager.state(MobileUpdateActivity.this));
            }
        });
    }

    private void installOrAskPermission(File file) {
        if (AppUpdateManager.canInstall(this)) {
            install(file);
        } else {
            mAwaitingInstallPermission = true;
            render(mState);
            AppUpdateManager.requestInstallPermission(this);
        }
    }

    private void install(File file) {
        AppUpdateManager.install(this, file);
        render(AppUpdateManager.state(this));
    }

    private void render(State state) {
        if (state == null || isFinishing() || isDestroyed()) {
            return;
        }
        mState = state;
        boolean forced = state.hasForcedUpdate();

        mBackButton.setVisibility(forced ? View.GONE : View.VISIBLE);

        String current = AppUpdateManager.currentVersion(this);
        String latest = state.latestVersion;
        if (latest != null && latest.length() > 0 && !latest.equals(current)) {
            // myTube design: old version in on-surface, arrow and new version in on-surface-variant.
            SpannableStringBuilder versions = new SpannableStringBuilder(current);
            versions.setSpan(new ForegroundColorSpan(
                            getColor(R.color.mobile_you_on_surface)),
                    0, current.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int tailStart = versions.length();
            versions.append(" → ").append(latest);
            versions.setSpan(new ForegroundColorSpan(
                            getColor(R.color.mobile_you_on_surface_variant)),
                    tailStart, versions.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            mVersionView.setText(versions);
        } else {
            mVersionView.setText(current);
        }

        String notes = state.notes != null ? state.notes.trim() : "";
        if (notes.length() > MAX_NOTES_CHARS) {
            notes = notes.substring(0, MAX_NOTES_CHARS) + "…";
        }
        mNotesCard.setVisibility(TextUtils.isEmpty(notes) ? View.GONE : View.VISIBLE);
        mNotesView.setText(notes);

        mProgressView.setVisibility(mDownloading ? View.VISIBLE : View.GONE);
        if (mDownloading) {
            mProgressView.setProgress(mDownloadPercent);
        }
        if (mRingView != null) {
            mRingView.setProgress(mDownloading ? mDownloadPercent : 0);
        }
        if (mPercentView != null) {
            mPercentView.setVisibility(mDownloading ? View.VISIBLE : View.GONE);
            if (mDownloading) {
                mPercentView.setText(mDownloadPercent + "%");
            }
        }

        mSecondaryButton.setVisibility(View.GONE);
        switch (state.status) {
            case CHECKING:
            case UNKNOWN:
                mStatusView.setText(R.string.mobile_settings_update_checking);
                mPrimaryButton.setText(R.string.mobile_settings_update_checking);
                mPrimaryButton.setEnabled(false);
                break;
            case UP_TO_DATE:
                mStatusView.setText(R.string.mobile_settings_update_up_to_date);
                mPrimaryButton.setText(R.string.mobile_settings_update_done);
                mPrimaryButton.setEnabled(true);
                break;
            case AVAILABLE:
                mStatusView.setText(getString(R.string.mobile_settings_update_available,
                        state.latestVersion));
                if (mDownloading) {
                    mStatusView.setText(getString(
                            R.string.mobile_settings_update_downloading, mDownloadPercent));
                    mPrimaryButton.setText(getString(
                            R.string.mobile_settings_update_downloading, mDownloadPercent));
                    mPrimaryButton.setEnabled(false);
                } else if (mDownloadedFile != null && !AppUpdateManager.canInstall(this)) {
                    mPrimaryButton.setText(R.string.mobile_settings_update_allow_installs);
                    mPrimaryButton.setEnabled(true);
                } else if (mDownloadedFile != null) {
                    mPrimaryButton.setText(R.string.mobile_settings_update_install);
                    mPrimaryButton.setEnabled(true);
                } else {
                    mPrimaryButton.setText(R.string.mobile_settings_update_now);
                    mPrimaryButton.setEnabled(true);
                }
                break;
            case NO_DIRECT_DOWNLOAD:
                // In-app message only. Never a GitHub link, never the release page.
                mStatusView.setText(R.string.mobile_settings_update_no_direct);
                mPrimaryButton.setText(R.string.mobile_settings_update_continue);
                mPrimaryButton.setEnabled(true);
                mSecondaryButton.setVisibility(View.VISIBLE);
                mSecondaryButton.setText(R.string.mobile_settings_update_check_now);
                break;
            case ERROR:
                mStatusView.setText(R.string.mobile_settings_update_failed);
                mPrimaryButton.setText(R.string.mobile_settings_update_try_again);
                mPrimaryButton.setEnabled(true);
                break;
            default:
                break;
        }
    }
}
