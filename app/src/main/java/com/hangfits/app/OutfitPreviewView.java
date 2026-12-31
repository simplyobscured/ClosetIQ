package com.hangfits.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Custom native Android View rendering the layered outfit hanging on a wooden hanger:
 * - Warm overhead boutique spotlight glow
 * - Pullover: uncropped on top, inner Top peeks out right below the bottom hem
 * - Jacket: upper half clips an open V (28%-72% -> 44%-56% at 52% height) revealing the inner Top
 * - Bottom sits snugly right below the upper hem
 */
public class OutfitPreviewView extends View {

    private Outfit outfit;
    private Bitmap topBmp;
    private Bitmap outerBmp;
    private Bitmap bottomBmp;
    private Bitmap shoesBmp;

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hangerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hookPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path vClipPath = new Path();

    public OutfitPreviewView(Context context) {
        super(context);
        init();
    }

    public OutfitPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        barPaint.setColor(Color.parseColor("#C2955D"));
        barPaint.setStrokeWidth(6f);

        hangerPaint.setColor(Color.parseColor("#7C4E2B"));
        hangerPaint.setStyle(Paint.Style.FILL);

        hookPaint.setColor(Color.parseColor("#E7E5E4"));
        hookPaint.setStyle(Paint.Style.STROKE);
        hookPaint.setStrokeWidth(5f);

        emptyPaint.setColor(Color.parseColor("#A8A29E"));
        emptyPaint.setTextAlign(Paint.Align.CENTER);
        emptyPaint.setTextSize(34f);
    }

    public void setOutfit(Outfit outfit, Bitmap top, Bitmap outer, Bitmap bottom, Bitmap shoes) {
        this.outfit = outfit;
        this.topBmp = top;
        this.outerBmp = outer;
        this.bottomBmp = bottom;
        this.shoesBmp = shoes;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;

        // Warm boutique overhead spotlight
        glowPaint.setShader(new RadialGradient(cx, h * 0.16f, Math.max(w, h) * 0.65f,
                Color.argb(46, 251, 191, 36), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);

        if (outfit == null) {
            canvas.drawText("Add at least 1 Top & 1 Bottom", cx, h / 2f, emptyPaint);
            return;
        }

        // Rack rod
        float rodY = h * 0.055f;
        canvas.drawLine(w * 0.07f, rodY, w * 0.93f, rodY, barPaint);

        // Hanger hook & wooden shoulders
        float hookTop = rodY - 12f;
        RectF hookArc = new RectF(cx - 13f, hookTop, cx + 13f, hookTop + 26f);
        canvas.drawArc(hookArc, 180f, 180f, false, hookPaint);
        canvas.drawLine(cx, hookTop + 26f, cx, rodY + 30f, hookPaint);

        Path hanger = new Path();
        hanger.moveTo(cx, rodY + 26f);
        hanger.lineTo(cx - w * 0.22f, rodY + 72f);
        hanger.lineTo(cx + w * 0.22f, rodY + 72f);
        hanger.close();
        canvas.drawPath(hanger, hangerPaint);

        // Deeper collar tuck right over wooden hanger shoulders
        float upperTop = rodY + 46f;
        float upperMaxH = h * 0.37f;
        float upperMaxW = w * 0.64f;
        float hemBottom = upperTop + upperMaxH;

        if (outerBmp != null && outfit.outer != null) {
            if ("Pullover".equalsIgnoreCase(outfit.outer.category)) {
                RectF pullBox = fitRect(outerBmp, cx, upperTop, upperMaxW, upperMaxH * 0.95f);
                // Inner Top bottom-anchored so its hem peeks ~18px right below the pullover
                if (topBmp != null) {
                    float peekPx = Math.max(12f, pullBox.height() * 0.055f);
                    RectF topBox = fitRect(topBmp, cx, upperTop, upperMaxW * 0.90f, pullBox.height());
                    float shiftY = (pullBox.bottom + peekPx) - topBox.bottom;
                    topBox.offset(0f, shiftY);
                    canvas.drawBitmap(topBmp, null, topBox, bitmapPaint);
                    hemBottom = topBox.bottom;
                } else {
                    hemBottom = pullBox.bottom;
                }
                canvas.drawBitmap(outerBmp, null, pullBox, bitmapPaint);
            } else {
                // Jacket: open-V clip revealing inner Top in upper center
                RectF outerBox = fitRect(outerBmp, cx, upperTop, upperMaxW, upperMaxH);
                if (topBmp != null) {
                    canvas.save();
                    vClipPath.reset();
                    vClipPath.moveTo(outerBox.left + outerBox.width() * 0.28f, outerBox.top);
                    vClipPath.lineTo(outerBox.left + outerBox.width() * 0.72f, outerBox.top);
                    vClipPath.lineTo(outerBox.left + outerBox.width() * 0.56f, outerBox.top + outerBox.height() * 0.52f);
                    vClipPath.lineTo(outerBox.left + outerBox.width() * 0.44f, outerBox.top + outerBox.height() * 0.52f);
                    vClipPath.close();
                    canvas.clipPath(vClipPath);
                    drawFit(canvas, topBmp, cx, upperTop + 4f, upperMaxW * 0.88f, upperMaxH);
                    canvas.restore();
                }
                canvas.drawBitmap(outerBmp, null, outerBox, bitmapPaint);
                hemBottom = outerBox.bottom;
            }
        } else if (topBmp != null) {
            RectF topBox = fitRect(topBmp, cx, upperTop, upperMaxW * 0.94f, upperMaxH);
            canvas.drawBitmap(topBmp, null, topBox, bitmapPaint);
            hemBottom = topBox.bottom;
        }

        // Tight waistband stack right under the upper hem
        float bottomTop = hemBottom + 6f;
        float bottomMaxH = (shoesBmp != null) ? h * 0.36f : (h - bottomTop - 16f);
        if (bottomBmp != null && bottomMaxH > 40f) {
            RectF botBox = fitRect(bottomBmp, cx, bottomTop, w * 0.56f, bottomMaxH);
            canvas.drawBitmap(bottomBmp, null, botBox, bitmapPaint);
            if (shoesBmp != null) {
                float shoeTop = botBox.bottom + 8f;
                float shoeH = h - shoeTop - 12f;
                if (shoeH > 32f) {
                    drawFit(canvas, shoesBmp, cx, shoeTop, w * 0.42f, shoeH);
                }
            }
        }
    }

    private void drawFit(Canvas c, Bitmap bmp, float cx, float topY, float maxW, float maxH) {
        c.drawBitmap(bmp, null, fitRect(bmp, cx, topY, maxW, maxH), bitmapPaint);
    }

    private RectF fitRect(Bitmap bmp, float cx, float topY, float maxW, float maxH) {
        float sc = Math.min(maxW / bmp.getWidth(), maxH / bmp.getHeight());
        float dw = bmp.getWidth() * sc;
        float dh = bmp.getHeight() * sc;
        return new RectF(cx - dw / 2f, topY, cx + dw / 2f, topY + dh);
    }
}
