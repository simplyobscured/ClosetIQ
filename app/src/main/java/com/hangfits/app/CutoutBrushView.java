package com.hangfits.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.Stack;

/**
 * Interactive touch-up brush view for manually erasing leftover background pixels
 * or restoring pixels from the original cutout bitmap.
 */
public class CutoutBrushView extends View {

    private Bitmap originalBitmap;
    private Bitmap workingBitmap;
    private Canvas workingCanvas;
    private final Stack<Bitmap> undoStack = new Stack<>();

    private boolean eraseMode = true;
    private float brushSizePx = 36f;

    private final Paint erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint restorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkerPaint = new Paint();
    private final RectF drawRect = new RectF();

    public CutoutBrushView(Context context) {
        super(context);
        init();
    }

    public CutoutBrushView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        erasePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        erasePaint.setStyle(Paint.Style.FILL);

        // Simple dark checkerboard so transparent areas are easy to spot
        Bitmap tile = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        Canvas tc = new Canvas(tile);
        tc.drawColor(Color.parseColor("#2A2622"));
        Paint p = new Paint();
        p.setColor(Color.parseColor("#1D1A17"));
        tc.drawRect(0, 0, 12, 12, p);
        tc.drawRect(12, 12, 24, 24, p);
        checkerPaint.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    public void setBitmap(Bitmap src) {
        this.originalBitmap = src.copy(Bitmap.Config.ARGB_8888, false);
        this.workingBitmap = src.copy(Bitmap.Config.ARGB_8888, true);
        this.workingCanvas = new Canvas(workingBitmap);
        this.restorePaint.setShader(new BitmapShader(originalBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        undoStack.clear();
        invalidate();
    }

    public void setEraseMode(boolean erase) {
        this.eraseMode = erase;
    }

    public void setBrushSize(float sizePx) {
        this.brushSizePx = Math.max(10f, Math.min(90f, sizePx));
    }

    public void undo() {
        if (!undoStack.isEmpty()) {
            workingBitmap = undoStack.pop();
            workingCanvas = new Canvas(workingBitmap);
            invalidate();
        }
    }

    public Bitmap getResultBitmap() {
        return workingBitmap != null ? CutoutProcessor.trimTransparent(workingBitmap) : null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), checkerPaint);
        if (workingBitmap == null) return;
        float sc = Math.min((float) getWidth() / workingBitmap.getWidth(),
                (float) getHeight() / workingBitmap.getHeight());
        float dw = workingBitmap.getWidth() * sc;
        float dh = workingBitmap.getHeight() * sc;
        drawRect.set((getWidth() - dw) / 2f, (getHeight() - dh) / 2f,
                (getWidth() + dw) / 2f, (getHeight() + dh) / 2f);
        canvas.drawBitmap(workingBitmap, null, drawRect, null);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (workingBitmap == null || drawRect.width() <= 0f) return false;
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            if (undoStack.size() >= 10) undoStack.remove(0);
            undoStack.push(workingBitmap.copy(Bitmap.Config.ARGB_8888, true));
        }
        if (event.getAction() == MotionEvent.ACTION_DOWN
                || event.getAction() == MotionEvent.ACTION_MOVE) {
            float bx = (event.getX() - drawRect.left) / drawRect.width() * workingBitmap.getWidth();
            float by = (event.getY() - drawRect.top) / drawRect.height() * workingBitmap.getHeight();
            float r = brushSizePx * (workingBitmap.getWidth() / Math.max(1f, drawRect.width())) * 0.5f;
            workingCanvas.drawCircle(bx, by, r, eraseMode ? erasePaint : restorePaint);
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }
}
