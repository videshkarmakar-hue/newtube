package com.newtube.mobile.ui.common;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.view.menu.MenuBuilder;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MYtube navigation bar design (expanding-pill): two floating capsules on the page background.
 * The primary capsule holds every tab except the last one; the last tab ("You") sits in its own
 * capsule. The selected tab expands into a green pill with an icon and label; the other tabs
 * shrink to 40dp icon circles.
 *
 * <p>Same menu API as the BottomNavigationView it replaces (getMenu, setSelectedItemId,
 * getSelectedItemId, item listeners, item view lookup, badge dot), so Browse keeps its logic.</p>
 */
public class MobileNavBar extends LinearLayout {

    public interface OnItemSelectedListener {
        boolean onNavigationItemSelected(MenuItem item);
    }

    public interface OnItemReselectedListener {
        void onNavigationItemReselected(MenuItem item);
    }

    private final MenuBuilder mMenu;
    private final Capsule mPrimaryCapsule;
    private final Capsule mYouCapsule;
    private final SparseArray<TabView> mTabs = new SparseArray<>();
    private String mBuiltSignature = "";

    private int mSelectedItemId = Menu.NONE;
    private OnItemSelectedListener mSelectedListener;
    private OnItemReselectedListener mReselectedListener;

    private final int mPad;
    private final int mItemHeight;
    private final int mIconSize;
    private final int mGap;

    public MobileNavBar(Context context) {
        this(context, null);
    }

    public MobileNavBar(Context context, AttributeSet attrs, int defStyleAttr) {
        this(context, attrs);
    }

    /**
     * Inflation constructor - the primary one: activity_mobile_browse.xml declares this
     * view in XML, so LayoutInflater creates it through (Context, AttributeSet). It must
     * forward attrs to super: View reads android:id (and other attrs) from them, and a
     * delegating this(context) silently drops the id, leaving findViewById null and
     * crashing setupBottomNav on every cold start.
     */
    public MobileNavBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        mPad = dp(8);
        mItemHeight = dp(40);
        mIconSize = dp(20);
        mGap = dp(8);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackgroundColor(androidx.core.content.ContextCompat.getColor(context, R.color.mobile_you_background));
        setPadding(mPad, mPad, mPad, mPad);

        mMenu = new MenuBuilder(context);

        mPrimaryCapsule = new Capsule(context);
        mYouCapsule = new Capsule(context);

        LayoutParams primaryLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        addView(mPrimaryCapsule, primaryLp);

        LayoutParams youLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        youLp.setMarginStart(mPad);
        addView(mYouCapsule, youLp);

        // Draw through the gesture area: the system bar inset pads the bar itself.
        ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
            int bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
            view.setPadding(mPad, mPad, mPad, mPad + bottom);
            return insets;
        });
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }

    public Menu getMenu() {
        return mMenu;
    }

    public void setOnItemSelectedListener(OnItemSelectedListener listener) {
        mSelectedListener = listener;
    }

    public void setOnItemReselectedListener(OnItemReselectedListener listener) {
        mReselectedListener = listener;
    }

    /**
     * Builds the tab views from the current menu when the menu changed. The last menu item
     * (the synthetic "You" tab) goes into the separate capsule.
     */
    public void syncTabs() {
        StringBuilder signature = new StringBuilder();
        int count = mMenu.size();
        for (int i = 0; i < count; i++) {
            MenuItem item = mMenu.getItem(i);
            signature.append(item.getItemId()).append('\u0001').append(item.getTitle()).append('\u0002');
        }
        String newSignature = signature.toString();
        if (newSignature.equals(mBuiltSignature) && mTabs.size() == count) {
            return;
        }
        mBuiltSignature = newSignature;

        mPrimaryCapsule.removeAllViews();
        mYouCapsule.removeAllViews();
        mTabs.clear();

        for (int i = 0; i < count; i++) {
            MenuItem item = mMenu.getItem(i);
            TabView tab = new TabView(item, getContext());
            mTabs.put(item.getItemId(), tab);
            Capsule target = (i == count - 1 && count > 1) ? mYouCapsule : mPrimaryCapsule;
            target.addView(tab);
        }
        applySelection();
    }

    public int getSelectedItemId() {
        return mSelectedItemId;
    }

    public void setSelectedItemId(int itemId) {
        syncTabs();
        MenuItem item = mMenu.findItem(itemId);
        if (item == null) {
            return;
        }
        boolean changed = mSelectedItemId != itemId;
        mSelectedItemId = itemId;
        applySelection();
        if (changed && mSelectedListener != null) {
            mSelectedListener.onNavigationItemSelected(item);
        }
    }

    /** Tab view for a menu item id, or null. */
    public View getItemView(int itemId) {
        syncTabs();
        return mTabs.get(itemId);
    }

    /** Small dot on a tab (the You tab's forced-update badge). */
    public void setBadgeVisible(int itemId, boolean visible) {
        syncTabs();
        TabView tab = mTabs.get(itemId);
        if (tab != null) {
            tab.setBadgeVisible(visible);
        }
    }

    private void applySelection() {
        for (int i = 0; i < mTabs.size(); i++) {
            TabView tab = mTabs.valueAt(i);
            tab.setActive(tab.mItem.getItemId() == mSelectedItemId);
        }
        mPrimaryCapsule.requestLayout();
        mYouCapsule.requestLayout();
    }

    private void onTabClicked(TabView tab) {
        MenuItem item = tab.mItem;
        if (item.getItemId() == mSelectedItemId) {
            if (mReselectedListener != null) {
                mReselectedListener.onNavigationItemReselected(item);
            }
        } else {
            setSelectedItemId(item.getItemId());
        }
    }

    /** One tab: 40dp icon circle when idle, expanding pill with label when selected. */
    private final class TabView extends LinearLayout {
        final MenuItem mItem;
        final ImageView mIcon;
        final TextView mLabel;
        final View mBadge;

        TabView(MenuItem item, Context context) {
            super(context);
            mItem = item;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER);
            setClickable(true);
            setFocusable(true);
            setBackgroundResource(R.drawable.bg_mobile_nav_item);

            TypedValue out = new TypedValue();
            if (context.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, out, true)) {
                Drawable ripple = context.getDrawable(out.resourceId);
                if (ripple != null) {
                    setForeground(ripple);
                }
            }

            FrameLayout iconBox = new FrameLayout(context);
            iconBox.setLayoutParams(new LayoutParams(mIconSize, mIconSize));

            mIcon = new ImageView(context);
            mIcon.setLayoutParams(new FrameLayout.LayoutParams(mIconSize, mIconSize));
            mIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Drawable icon = item.getIcon();
            if (icon != null) {
                mIcon.setImageDrawable(icon);
            }
            mIcon.setImageTintList(androidx.core.content.ContextCompat.getColorStateList(
                    context, R.color.mobile_nav_item_icon));
            iconBox.addView(mIcon);

            mBadge = new View(context);
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(dp(8), dp(8),
                    Gravity.TOP | Gravity.END);
            mBadge.setLayoutParams(badgeLp);
            mBadge.setBackgroundResource(R.drawable.bg_mobile_nav_badge);
            mBadge.setVisibility(GONE);
            iconBox.addView(mBadge);

            addView(iconBox);

            mLabel = new TextView(context);
            LayoutParams labelLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.setMarginStart(dp(8));
            mLabel.setLayoutParams(labelLp);
            mLabel.setSingleLine(true);
            mLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            mLabel.setLetterSpacing(-0.01f);
            mLabel.setIncludeFontPadding(false);
            mLabel.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(
                    context, R.font.instrument_sans_semibold));
            mLabel.setText(item.getTitle());
            mLabel.setTextColor(androidx.core.content.ContextCompat.getColorStateList(
                    context, R.color.mobile_nav_item_text));
            mLabel.setVisibility(GONE);
            addView(mLabel);

            setContentDescription(item.getTitle());
            setOnClickListener(v -> onTabClicked(this));
        }

        void setBadgeVisible(boolean visible) {
            mBadge.setVisibility(visible ? VISIBLE : GONE);
        }

        void setActive(boolean active) {
            setSelected(active);
            int padH = active ? dp(16) : 0;
            setPadding(padH, 0, padH, 0);
            mLabel.setVisibility(active ? VISIBLE : GONE);
            mIcon.setImageState(active
                    ? new int[]{android.R.attr.state_checked} : new int[0], false);
        }
    }

    /** Rounded capsule that lays its tabs out like justify-between with a 4dp minimum gap. */
    private final class Capsule extends ViewGroup {
        Capsule(Context context) {
            super(context);
            setBackgroundResource(R.drawable.bg_mobile_nav_capsule);
            setClipToOutline(true);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int count = getChildCount();
            int total = 0;
            int childHeight = 0;
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                boolean active = child.isSelected();
                int childWidthSpec = active
                        ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                        : MeasureSpec.makeMeasureSpec(mItemHeight, MeasureSpec.EXACTLY);
                child.measure(childWidthSpec, MeasureSpec.makeMeasureSpec(mItemHeight, MeasureSpec.EXACTLY));
                total += child.getMeasuredWidth();
                childHeight = Math.max(childHeight, child.getMeasuredHeight());
            }
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int widthSize = MeasureSpec.getSize(widthMeasureSpec);
            int width;
            if (widthMode == MeasureSpec.EXACTLY) {
                width = widthSize;
            } else {
                width = total + getPaddingLeft() + getPaddingRight();
                if (widthMode == MeasureSpec.AT_MOST) {
                    width = Math.min(width, widthSize);
                }
            }
            int height = childHeight + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int count = getChildCount();
            if (count == 0) {
                return;
            }
            int available = getWidth() - getPaddingLeft() - getPaddingRight();
            int total = 0;
            for (int i = 0; i < count; i++) {
                total += getChildAt(i).getMeasuredWidth();
            }
            int spacing = count > 1 ? Math.max(0, (available - total) / (count - 1)) : 0;
            int left = getPaddingLeft();
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();
                int top = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom() - childHeight) / 2;
                child.layout(left, top, left + childWidth, top + childHeight);
                left += childWidth + spacing;
            }
        }
    }
}
