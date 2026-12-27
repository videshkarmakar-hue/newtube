package com.newtube.mobile.ui.update;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * The circular progress ring of the App Update hero card: a quiet track with a round-capped
 * primary arc sweeping from twelve o'clock as the download advances. Colors are read on
 * every draw so a theme flip (which recolours this screen in place) is picked up at once.
 */
public final class UpdateProgressRingView extends View {
    private static final float STROKE_DP = 4f;

    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mArcBounds = new RectF();
    private int mProgress;

    public UpdateProgressRingView(Context context) {
        super(context);
        init();
    }

    public UpdateProgressRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public UpdateProgressRingView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mTrackPaint.setStyle(Paint.Style.STROKE);
        mTrackPaint.setStrokeCap(Paint.Cap.ROUND);
        mArcPaint.setStyle(Paint.Style.STROKE);
        mArcPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setProgress(int progress) {
        int clamped = Math.max(0, Math.min(100, progress));
        if (clamped != mProgress) {
            mProgress = clamped;
            invalidate();
        }
    }

    public int getProgress() {
        return mProgress;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float stroke = STROKE_DP * getResources().getDisplayMetrics().density;
        float inset = stroke / 2f;
        mArcBounds.set(inset, inset, getWidth() - inset, getHeight() - inset);

        mTrackPaint.setStrokeWidth(stroke);
        mTrackPaint.setColor(getContext().getColor(R.color.mobile_you_surface_container_highest));
        canvas.drawArc(mArcBounds, 0f, 360f, false, mTrackPaint);

        if (mProgress > 0) {
            mArcPaint.setStrokeWidth(stroke);
            mArcPaint.setColor(getContext().getColor(R.color.mobile_you_primary));
            canvas.drawArc(mArcBounds, -90f, mProgress * 3.6f, false, mArcPaint);
        }
    }
}
