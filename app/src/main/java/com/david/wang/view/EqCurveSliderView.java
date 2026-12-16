package com.david.wang.view;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import com.david.wang.control.onemore.OneMoreProtocol;

import java.util.Arrays;

/**
 * 10 段自定义 EQ 曲线滑块控件（范围 -6 ~ +6，对应 -3.0 dB ~ +3.0 dB，步长 0.5 dB）。
 * 支持直接上下拖动各频点滑块，松手时回调最终数组下发给耳机。
 */
public class EqCurveSliderView extends View {

    public interface OnChangeListener {
        void onStepsChanged(int[] steps, boolean fromUserFinal);
    }

    private static final int BAND_COUNT = 10;
    private static final int MIN_STEP = -6;
    private static final int MAX_STEP = 6;

    private final int[] steps = new int[BAND_COUNT];
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint curvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curvePath = new Path();

    private float density;
    private int activeBand = -1;
    @Nullable private OnChangeListener listener;

    public EqCurveSliderView(Context context) {
        super(context);
        init(context);
    }

    public EqCurveSliderView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public EqCurveSliderView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        density = context.getResources().getDisplayMetrics().density;

        int textColor = resolveColor(context, android.R.attr.textColorPrimary, Color.BLACK);
        int secondaryText = resolveColor(context, android.R.attr.textColorSecondary, Color.GRAY);

        trackPaint.setColor(0x40888888);
        trackPaint.setStrokeWidth(3f * density);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);

        curvePaint.setColor(textColor);
        curvePaint.setStyle(Paint.Style.STROKE);
        curvePaint.setStrokeWidth(2.5f * density);

        thumbFillPaint.setColor(Color.WHITE);
        thumbFillPaint.setStyle(Paint.Style.FILL);

        thumbStrokePaint.setColor(textColor);
        thumbStrokePaint.setStyle(Paint.Style.STROKE);
        thumbStrokePaint.setStrokeWidth(2f * density);

        labelPaint.setColor(secondaryText);
        labelPaint.setTextSize(10f * density);
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    private static int resolveColor(Context context, int attr, int fallback) {
        TypedArray a = context.obtainStyledAttributes(new int[]{attr});
        try {
            return a.getColor(0, fallback);
        } finally {
            a.recycle();
        }
    }

    public void setOnChangeListener(@Nullable OnChangeListener listener) {
        this.listener = listener;
    }

    public void setSteps(int[] newSteps) {
        if (newSteps == null) return;
        for (int i = 0; i < BAND_COUNT; i++) {
            steps[i] = i < newSteps.length ? OneMoreProtocol.clampStep(newSteps[i]) : 0;
        }
        invalidate();
    }

    public int[] getSteps() {
        return Arrays.copyOf(steps, BAND_COUNT);
    }

    public void resetFlat() {
        Arrays.fill(steps, 0);
        invalidate();
        if (listener != null) {
            listener.onStepsChanged(getSteps(), true);
        }
    }

    private float leftMargin() {
        return 30f * density;
    }

    private float rightMargin() {
        return 14f * density;
    }

    private float topMargin() {
        return 22f * density;
    }

    private float bottomMargin() {
        return 28f * density;
    }

    private float bandX(int index) {
        float usableW = Math.max(1f, getWidth() - leftMargin() - rightMargin());
        return leftMargin() + (usableW * index) / (BAND_COUNT - 1);
    }

    private float stepY(int step) {
        float top = topMargin();
        float bottom = getHeight() - bottomMargin();
        float ratio = (MAX_STEP - step) / (float) (MAX_STEP - MIN_STEP);
        return top + ratio * Math.max(1f, bottom - top);
    }

    private int yToStep(float y) {
        float top = topMargin();
        float bottom = getHeight() - bottomMargin();
        float ratio = (y - top) / Math.max(1f, bottom - top);
        ratio = Math.max(0f, Math.min(1f, ratio));
        int step = Math.round(MAX_STEP - ratio * (MAX_STEP - MIN_STEP));
        return OneMoreProtocol.clampStep(step);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float top = topMargin();
        float bottom = getHeight() - bottomMargin();
        float mid = (top + bottom) / 2f;

        // 左侧 dB 刻度
        labelPaint.setTextAlign(Paint.Align.LEFT);
        float textOffset = 3.5f * density;
        canvas.drawText("dB", 2f * density, top - 10f * density, labelPaint);
        canvas.drawText("+3", 2f * density, top + textOffset, labelPaint);
        canvas.drawText("0", 6f * density, mid + textOffset, labelPaint);
        canvas.drawText("-3", 3f * density, bottom + textOffset, labelPaint);

        // 10 条竖直滑轨 & 底部频点文字
        labelPaint.setTextAlign(Paint.Align.CENTER);
        float[] xs = new float[BAND_COUNT];
        float[] ys = new float[BAND_COUNT];
        for (int i = 0; i < BAND_COUNT; i++) {
            float x = bandX(i);
            xs[i] = x;
            ys[i] = stepY(steps[i]);
            canvas.drawLine(x, top, x, bottom, trackPaint);
            canvas.drawText(String.valueOf(OneMoreProtocol.HC905_FREQS[i]), x, getHeight() - 6f * density, labelPaint);
        }

        // 平滑连接曲线
        curvePath.reset();
        curvePath.moveTo(xs[0], ys[0]);
        for (int i = 1; i < BAND_COUNT; i++) {
            float midX = (xs[i - 1] + xs[i]) / 2f;
            curvePath.cubicTo(midX, ys[i - 1], midX, ys[i], xs[i], ys[i]);
        }
        canvas.drawPath(curvePath, curvePaint);

        // 10 个滑块圆点
        float r = 7.5f * density;
        for (int i = 0; i < BAND_COUNT; i++) {
            canvas.drawCircle(xs[i], ys[i], r, thumbFillPaint);
            canvas.drawCircle(xs[i], ys[i], r, thumbStrokePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                getParent().requestDisallowInterceptTouchEvent(true);
                activeBand = findNearestBand(event.getX());
                updateActiveBand(event.getY(), false);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (activeBand >= 0) {
                    updateActiveBand(event.getY(), false);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (activeBand >= 0) {
                    updateActiveBand(event.getY(), true);
                    activeBand = -1;
                }
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    private int findNearestBand(float x) {
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < BAND_COUNT; i++) {
            float d = Math.abs(x - bandX(i));
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private void updateActiveBand(float y, boolean isFinal) {
        int newStep = yToStep(y);
        if (steps[activeBand] != newStep || isFinal) {
            steps[activeBand] = newStep;
            invalidate();
            if (listener != null) {
                listener.onStepsChanged(getSteps(), isFinal);
            }
        }
    }
}
