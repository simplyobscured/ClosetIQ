package com.hangfits.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Handles Google ML Kit cutout segmentation, category labeling, color extraction,
 * auto-trimming, rotation, and shareable Lookbook PNG card rendering.
 */
public class CutoutProcessor {

    public interface Callback {
        void onComplete(Bitmap cutout, String detectedCategory, String colorHex, float shoulderRatio, boolean usedAi);
    }

    private final SubjectSegmenter segmenter;
    private final ImageLabeler labeler;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public CutoutProcessor() {
        SubjectSegmenterOptions segOpts = new SubjectSegmenterOptions.Builder()
                .enableForegroundBitmap()
                .build();
        this.segmenter = SubjectSegmentation.getClient(segOpts);

        ImageLabelerOptions labelOpts = new ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.35f)
                .build();
        this.labeler = ImageLabeling.getClient(labelOpts);
    }

    public void processGarment(Bitmap source, Callback callback) {
        if (source == null) {
            callback.onComplete(null, "Top", "#A8A29E", 0.72f, false);
            return;
        }
        executor.execute(() -> {
            Bitmap scaled = scaleDown(source, 900);
            InputImage input = InputImage.fromBitmap(scaled, 0);

            // Step 1: Segment the garment FIRST so labeling sees a clean subject without room clutter
            segmenter.process(input)
                    .addOnSuccessListener(segResult -> executor.execute(() -> {
                        Bitmap fg = segResult.getForegroundBitmap();
                        boolean usedAi = (fg != null);
                        Bitmap working = usedAi ? trimTransparent(fg) : scaled;
                        Bitmap labelTarget = usedAi ? compositeOnWhite(working) : scaled;

                        labeler.process(InputImage.fromBitmap(labelTarget, 0))
                                .addOnSuccessListener(labels -> {
                                    String cat = mapLabelsToCategory(labels);
                                    if (cat.isEmpty()) cat = inferCategoryFromSilhouette(working);
                                    callback.onComplete(
                                            working,
                                            cat,
                                            computeDominantColorHex(working),
                                            computeShoulderRatio(working),
                                            usedAi
                                    );
                                })
                                .addOnFailureListener(e -> callback.onComplete(
                                        working,
                                        inferCategoryFromSilhouette(working),
                                        computeDominantColorHex(working),
                                        computeShoulderRatio(working),
                                        usedAi
                                ));
                    }))
                    .addOnFailureListener(e -> {
                        // Fallback if segmentation model is still downloading
                        labeler.process(input)
                                .addOnSuccessListener(labels -> {
                                    String cat = mapLabelsToCategory(labels);
                                    if (cat.isEmpty()) cat = inferCategoryFromSilhouette(scaled);
                                    callback.onComplete(
                                            scaled,
                                            cat,
                                            computeDominantColorHex(scaled),
                                            computeShoulderRatio(scaled),
                                            false
                                    );
                                })
                                .addOnFailureListener(e2 -> callback.onComplete(
                                        scaled,
                                        inferCategoryFromSilhouette(scaled),
                                        computeDominantColorHex(scaled),
                                        computeShoulderRatio(scaled),
                                        false
                                ));
                    });
        });
    }

    public static Bitmap scaleDown(Bitmap src, int maxDim) {
        int maxSide = Math.max(src.getWidth(), src.getHeight());
        if (maxSide <= maxDim) return src;
        float scale = (float) maxDim / (float) maxSide;
        int w = Math.max(1, Math.round(src.getWidth() * scale));
        int h = Math.max(1, Math.round(src.getHeight() * scale));
        return Bitmap.createScaledBitmap(src, w, h, true);
    }

    public static Bitmap rotate90(Bitmap src) {
        Matrix m = new Matrix();
        m.postRotate(90f);
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    /** Crops transparent margins tightly around the garment pixels. */
    public static Bitmap trimTransparent(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] pixels = new int[w * h];
        src.getPixels(pixels, 0, w, 0, 0, w, h);

        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int alpha = (pixels[row + x] >>> 24) & 0xFF;
                if (alpha > 20) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return src;

        int pad = 6;
        minX = Math.max(0, minX - pad);
        minY = Math.max(0, minY - pad);
        maxX = Math.min(w - 1, maxX + pad);
        maxY = Math.min(h - 1, maxY + pad);
        return Bitmap.createBitmap(src, minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    /** Averages non-transparent pixels to estimate the garment's primary color hex. */
    public static String computeDominantColorHex(Bitmap src) {
        int step = Math.max(1, Math.min(src.getWidth(), src.getHeight()) / 40);
        long rSum = 0, gSum = 0, bSum = 0, count = 0;
        for (int y = 0; y < src.getHeight(); y += step) {
            for (int x = 0; x < src.getWidth(); x += step) {
                int c = src.getPixel(x, y);
                if (Color.alpha(c) < 128) continue;
                rSum += Color.red(c);
                gSum += Color.green(c);
                bSum += Color.blue(c);
                count++;
            }
        }
        if (count == 0) return "#A8A29E";
        return String.format(Locale.US, "#%02X%02X%02X",
                (int) (rSum / count), (int) (gSum / count), (int) (bSum / count));
    }

    /** Estimates upper torso width ratio for proportional pullover/jacket layering. */
    public static float computeShoulderRatio(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int yStart = (int) (h * 0.18f);
        int yEnd = Math.max(yStart + 1, (int) (h * 0.34f));
        float totalRatio = 0f;
        int rows = 0;
        for (int y = yStart; y < yEnd; y += Math.max(1, h / 60)) {
            int first = -1, last = -1;
            for (int x = 0; x < w; x += Math.max(1, w / 80)) {
                if (Color.alpha(src.getPixel(x, y)) > 30) {
                    if (first < 0) first = x;
                    last = x;
                }
            }
            if (last > first) {
                totalRatio += (float) (last - first) / (float) w;
                rows++;
            }
        }
        if (rows == 0) return 0.72f;
        return Math.max(0.45f, Math.min(0.95f, totalRatio / rows));
    }

    public static String inferCategoryFromSilhouette(Bitmap src) {
        float aspect = (float) src.getHeight() / Math.max(1f, (float) src.getWidth());
        if (aspect > 1.38f) return "Bottom";
        if (aspect < 0.72f) return "Shoes";
        return "Top";
    }

    private static Bitmap compositeOnWhite(Bitmap fg) {
        Bitmap bg = Bitmap.createBitmap(fg.getWidth(), fg.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bg);
        c.drawColor(Color.WHITE);
        c.drawBitmap(fg, 0f, 0f, null);
        return bg;
    }

    private static String mapLabelsToCategory(List<ImageLabel> labels) {
        if (labels == null || labels.isEmpty()) return "";

        float scoreTop = 0f, scoreBottom = 0f, scoreJacket = 0f;
        float scorePullover = 0f, scoreShoes = 0f, scoreAccessory = 0f;

        for (ImageLabel label : labels) {
            float conf = label.getConfidence();
            if (conf < 0.35f) continue;
            String t = label.getText().toLowerCase(Locale.US);

            if (t.contains("hoodie") || t.contains("sweatshirt") || t.contains("sweater")
                    || t.contains("pullover") || t.contains("fleece") || t.contains("jumper")
                    || t.contains("knitwear")) {
                scorePullover += conf * 1.45f;
            } else if (t.contains("jacket") || t.contains("coat") || t.contains("blazer")
                    || t.contains("cardigan") || t.contains("outerwear") || t.contains("overcoat")
                    || t.contains("parka") || t.contains("trench") || t.contains("bomber")
                    || t.contains("vest") || t.contains("waistcoat") || t.contains("overshirt")
                    || t.contains("windbreaker") || t.contains("flannel")) {
                scoreJacket += conf * 1.45f;
            } else if (t.contains("jeans") || t.contains("trouser") || t.contains("pants")
                    || t.contains("pant") || t.contains("short") || t.contains("skirt")
                    || t.contains("legging") || t.contains("denim") || t.contains("jogger")
                    || t.contains("chino") || t.contains("slack") || t.contains("cargo")) {
                scoreBottom += conf * 1.45f;
            } else if (t.contains("shoe") || t.contains("sneaker") || t.contains("boot")
                    || t.contains("sandal") || t.contains("footwear") || t.contains("slipper")
                    || t.contains("heel") || t.contains("loafer")) {
                scoreShoes += conf * 1.50f;
            } else if (t.contains("bag") || t.contains("handbag") || t.contains("backpack")
                    || t.contains("hat") || t.contains("cap") || t.contains("beanie")
                    || t.contains("watch") || t.contains("glasses") || t.contains("sunglasses")
                    || t.contains("scarf") || t.contains("belt") || t.contains("tie")
                    || t.contains("jewel") || t.contains("necklace") || t.contains("bracelet")
                    || t.contains("ring") || t.contains("wallet") || t.contains("glove")) {
                scoreAccessory += conf * 1.40f;
            } else if (t.contains("t-shirt") || t.contains("tee") || t.contains("polo")
                    || t.contains("shirt") || t.contains("blouse") || t.contains("jersey")
                    || t.contains("kurta") || t.contains("dress") || t.contains("tunic")
                    || t.contains("top")) {
                scoreTop += conf * 1.25f;
            } else if (t.contains("collar") || t.contains("sleeve") || t.contains("neck")) {
                scoreTop += conf * 0.35f;
            }
        }

        String bestCat = "";
        float best = 0.34f;
        if (scorePullover > best)  { best = scorePullover;  bestCat = "Pullover"; }
        if (scoreJacket > best)    { best = scoreJacket;    bestCat = "Jacket"; }
        if (scoreBottom > best)    { best = scoreBottom;    bestCat = "Bottom"; }
        if (scoreShoes > best)     { best = scoreShoes;     bestCat = "Shoes"; }
        if (scoreAccessory > best) { best = scoreAccessory; bestCat = "Accessory"; }
        if (scoreTop > best)       { best = scoreTop;       bestCat = "Top"; }
        return bestCat;
    }

    /** Renders a clean 900x1200 shareable PNG Lookbook card for an outfit. */
    public static Bitmap renderLookbookCard(
            Outfit outfit,
            Bitmap topBmp,
            Bitmap outerBmp,
            Bitmap bottomBmp,
            Bitmap shoesBmp
    ) {
        int W = 900, H = 1200;
        Bitmap card = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(card);

        c.drawColor(Color.parseColor("#0F0E0C"));
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(450f, 160f, 560f,
                Color.argb(56, 251, 191, 36), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, glow);

        Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
        title.setColor(Color.parseColor("#FDE68A"));
        title.setTextSize(46f);
        title.setFakeBoldText(true);
        c.drawText("Hangfits", 52f, 84f, title);

        Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        sub.setColor(Color.parseColor("#A8A29E"));
        sub.setTextSize(24f);
        c.drawText(outfit.trendTag + "  ·  " + outfit.score + "/100", 52f, 122f, sub);

        if (outerBmp != null && "Pullover".equals(outfit.outer.category)) {
            drawCenteredFit(c, topBmp, 450f, 225f, 340f, 340f);
            drawCenteredFit(c, outerBmp, 450f, 190f, 380f, 345f);
        } else if (outerBmp != null) {
            drawCenteredFit(c, topBmp, 450f, 200f, 340f, 330f);
            drawCenteredFit(c, outerBmp, 450f, 195f, 380f, 345f);
        } else {
            drawCenteredFit(c, topBmp, 450f, 205f, 370f, 360f);
        }
        drawCenteredFit(c, bottomBmp, 450f, 555f, 360f, 410f);
        drawCenteredFit(c, shoesBmp, 450f, 975f, 250f, 140f);

        // Color swatches at bottom
        List<Garment> items = outfit.getItems();
        Paint sw = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sx = 52f;
        for (Garment g : items) {
            try {
                sw.setColor(Color.parseColor(g.colorHex));
                c.drawCircle(sx + 16f, 1142f, 16f, sw);
                sx += 44f;
            } catch (Exception ignored) {
            }
        }
        sub.setTextSize(20f);
        c.drawText(outfit.reason, sx + 12f, 1150f, sub);
        return card;
    }

    private static void drawCenteredFit(Canvas c, Bitmap bmp, float cx, float topY, float maxW, float maxH) {
        if (bmp == null) return;
        float sc = Math.min(maxW / bmp.getWidth(), maxH / bmp.getHeight());
        float w = bmp.getWidth() * sc;
        float h = bmp.getHeight() * sc;
        RectF dst = new RectF(cx - w / 2f, topY, cx + w / 2f, topY + h);
        c.drawBitmap(bmp, null, dst, new Paint(Paint.FILTER_BITMAP_FLAG));
    }

    public void close() {
        executor.shutdownNow();
        segmenter.close();
        labeler.close();
    }
}
