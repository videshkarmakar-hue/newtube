package com.newtube.mobile.ui.browse;

import android.app.Activity;
import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * NEWTUBE(you-subscreen): Browse's top bar. On a bottom-nav tab it is the MYtube wordmark
 * (play badge + two-tone name); a section opened from a You row (Sports, Playlists, ...) is a
 * sub-screen of You, so it gets a back arrow and the section's name - like YouTube's You
 * sub-pages - instead of a wordmark that gave no hint where the user was or that back returns
 * to You.
 */
final class BrowseTopBar {
    private static final float WORDMARK_SP = 24f;
    private static final float SUBSCREEN_TITLE_SP = 20f;
    private static final int WORDMARK_GAP_DP = 8;

    private final TextView mTitle;
    private final View mBack;
    private final View mBadge;
    private final ImageView mBadgeIcon;
    private final ConstraintLayout.LayoutParams mTitleParams;
    private final int mSubscreenInset;
    private final int mWordmarkGap;

    BrowseTopBar(Activity activity, Runnable onBack) {
        mTitle = activity.findViewById(R.id.mobile_title_bar);
        mBack = activity.findViewById(R.id.mobile_title_back);
        mBadge = activity.findViewById(R.id.mobile_title_badge);
        mBadgeIcon = mBadge instanceof ViewGroup && ((ViewGroup) mBadge).getChildCount() > 0
                && ((ViewGroup) mBadge).getChildAt(0) instanceof ImageView
                ? (ImageView) ((ViewGroup) mBadge).getChildAt(0) : null;
        mTitleParams = (ConstraintLayout.LayoutParams) mTitle.getLayoutParams();
        mSubscreenInset = activity.getResources()
                .getDimensionPixelSize(R.dimen.mobile_dialog_title_inset_with_back);
        mWordmarkGap = Math.round(WORDMARK_GAP_DP * activity.getResources().getDisplayMetrics().density);
        mBack.setOnClickListener(v -> onBack.run());
    }

    /**
     * A tab shows the wordmark; a sub-screen shows the back arrow and {@code title} (the wordmark
     * text if the section came without one - the arrow is what matters).
     */
    void show(boolean subScreen, CharSequence title, boolean homeAccent) {
        mBack.setVisibility(subScreen ? View.VISIBLE : View.GONE);
        mBadge.setVisibility(subScreen ? View.GONE : View.VISIBLE);
        // Home design: green pill badge on the Home tab; the You design keeps the dark
        // secondary-container pill on the other tabs.
        Context badgeContext = mBadge.getContext();
        mBadge.setBackgroundResource(homeAccent
                ? R.drawable.bg_mobile_home_title_badge : R.drawable.bg_mobile_you_title_badge);
        if (mBadgeIcon != null) {
            mBadgeIcon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(
                    badgeContext, homeAccent ? R.color.mobile_you_on_secondary
                            : R.color.mobile_you_on_secondary_container)));
        }

        mTitleParams.startToEnd = subScreen ? R.id.mobile_title_back : R.id.mobile_title_badge;
        mTitleParams.setMarginStart(subScreen ? 0 : mWordmarkGap);
        mTitle.setLayoutParams(mTitleParams);

        if (subScreen) {
            mTitle.setPaddingRelative(mSubscreenInset, mTitle.getPaddingTop(),
                    mTitle.getPaddingEnd(), mTitle.getPaddingBottom());
            mTitle.setText(title != null && title.length() > 0
                    ? title : mTitle.getContext().getString(R.string.app_name));
            mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, SUBSCREEN_TITLE_SP);
        } else {
            mTitle.setPaddingRelative(0, mTitle.getPaddingTop(),
                    mTitle.getPaddingEnd(), mTitle.getPaddingBottom());
            mTitle.setText(buildWordmark());
            mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, WORDMARK_SP);
        }
    }

    /** "MY" in on-surface ink, "tube" in the green secondary accent. */
    private CharSequence buildWordmark() {
        Context context = mTitle.getContext();
        String name = context.getString(R.string.app_name);
        SpannableString text = new SpannableString(name);
        int split = name.indexOf("tube");
        if (split < 0) {
            split = name.length();
        }
        if (split > 0) {
            text.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.mobile_you_on_surface)),
                    0, split, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (split < name.length()) {
            text.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.mobile_you_secondary)),
                    split, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }
}
