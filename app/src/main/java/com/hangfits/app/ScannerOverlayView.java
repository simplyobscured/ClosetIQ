package com.hangfits.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Draws the dashed garment framing box and optional 3x3 alignment grid over the camera preview.
 */
public class ScannerOverlayView extends View {

    private boolean showGrid = false;
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frameRect = new RectF();

    public ScannerOverlayView(Context context) {
        super(context);
        init();
    }

    public ScannerOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        guidePaint.setColor(Color.argb(190, 245, 158, 11));
        guidePaint.setStyle(Paint.Style.STROKE);
        guidePaint.setStrokeWidth(4f);
        guidePaint.setPathEffect(new DashPathEffect(new float[]{22f, 14f}, 0f));

        gridPaint.setColor(Color.argb(115, 255, 255, 255));
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(2f);
    }

    public void setShowGrid(boolean show) {
        this.showGrid = show;
        invalidate();
    }

    public boolean isShowGrid() {
        return showGrid;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();

        // Optional 3x3 rule-of-thirds alignment grid
        if (showGrid) {
            canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint);
            canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, gridPaint);
            canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint);
            canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, gridPaint);
        }

        // Dashed garment placement guide centered in frame
        float padX = w * 0.12f;
        float topY = h * 0.18f;
        float botY = h * 0.76f;
        frameRect.set(padX, topY, w - padX, botY);
        canvas.drawRoundRect(frameRect, 28f, 28f, guidePaint);
    }
}
