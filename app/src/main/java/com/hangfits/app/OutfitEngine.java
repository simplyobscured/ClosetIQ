package com.hangfits.app;

import android.graphics.Color;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Pure Java outfit matching, HSV color harmony, weather-aware boost,
 * 5-day no-repeat penalty, and 2/3/5-day Trip Capsule Packer.
 */
public class OutfitEngine {

    private static final int MAX_EVALS = 1800;

    public static List<Outfit> generateOutfits(
            List<Garment> allItems,
            List<HistoryEntry> history,
            String occasion,
            String lockedId,
            Double tempCelsius
    ) {
        List<Garment> tops = new ArrayList<>();
        List<Garment> bottoms = new ArrayList<>();
        List<Garment> outers = new ArrayList<>();
        List<Garment> shoes = new ArrayList<>();
        List<Garment> accs = new ArrayList<>();

        for (Garment g : allItems) {
            if (g.inLaundry) continue;
            switch (g.category) {
                case "Top":
                    tops.add(g);
                    break;
                case "Bottom":
                    bottoms.add(g);
                    break;
                case "Jacket":
                case "Pullover":
                    outers.add(g);
                    break;
                case "Shoes":
                    shoes.add(g);
                    break;
                case "Accessory":
                    accs.add(g);
                    break;
                default:
                    tops.add(g);
                    break;
            }
        }

        if (tops.isEmpty() || bottoms.isEmpty()) {
            return new ArrayList<>();
        }

        List<Garment> outerPool = new ArrayList<>();
        outerPool.add(null);
        outerPool.addAll(outers);

        List<Garment> shoePool = new ArrayList<>();
        if (shoes.isEmpty()) shoePool.add(null);
        else shoePool.addAll(shoes);

        List<Garment> accPool = new ArrayList<>();
        accPool.add(null);
        accPool.addAll(accs);

        Set<String> recentOutfitIds = getRecentOutfitIds(history, 5);
        List<Outfit> results = new ArrayList<>();
        int evals = 0;

        for (Garment top : tops) {
            for (Garment bottom : bottoms) {
                for (Garment outer : outerPool) {
                    for (Garment shoe : shoePool) {
                        for (Garment acc : accPool) {
                            if (evals++ > MAX_EVALS) break;

                            Outfit outfit = new Outfit();
                            outfit.top = top;
                            outfit.bottom = bottom;
                            outfit.outer = outer;
                            outfit.shoes = shoe;
                            outfit.accessory = acc;
                            outfit.id = buildOutfitId(outfit);

                            if (lockedId != null && !lockedId.isEmpty()
                                    && !outfit.getItemIds().contains(lockedId)) {
                                continue;
                            }

                            if (occasion != null && !"Any".equalsIgnoreCase(occasion)) {
                                boolean matches = occasion.equalsIgnoreCase(top.occasion)
                                        || occasion.equalsIgnoreCase(bottom.occasion)
                                        || (outer != null && occasion.equalsIgnoreCase(outer.occasion));
                                if (!matches) continue;
                            }

                            scoreOutfit(outfit, recentOutfitIds, tempCelsius);
                            results.add(outfit);
                        }
                    }
                }
            }
        }

        Collections.sort(results, (a, b) -> Integer.compare(b.score, a.score));
        return results;
    }

    private static void scoreOutfit(Outfit o, Set<String> recentOutfitIds, Double tempCelsius) {
        int score = 62;
        StringBuilder reason = new StringBuilder();

        // 1. Color harmony
        int colorPts = colorHarmonyScore(o.top.colorHex, o.bottom.colorHex);
        score += colorPts;
        if (colorPts >= 14) reason.append("Balanced colors");
        else if (colorPts >= 8) reason.append("Clean contrast");

        // 2. Layering bonus
        if (o.outer != null) {
            int layerPts = colorHarmonyScore(o.outer.colorHex, o.top.colorHex);
            score += Math.max(4, layerPts / 2 + 4);
            if (reason.length() > 0) reason.append(" · ");
            reason.append("Pullover".equals(o.outer.category) ? "Hem-peek layer" : "Open-V layer");
            o.trendTag = "Pullover".equals(o.outer.category) ? "Cozy Layer" : "Smart Layer";
        } else {
            o.trendTag = colorPts >= 14 ? "Clean Fit" : "Everyday";
        }

        // 3. Weather-aware boost (Open-Meteo live temp)
        if (tempCelsius != null) {
            if (tempCelsius < 22.0 && o.outer != null) {
                score += 6;
                if (reason.length() > 0) reason.append(" · ");
                reason.append("Cool-weather fit");
            } else if (tempCelsius >= 28.0 && o.outer == null) {
                score += 5;
                if (reason.length() > 0) reason.append(" · ");
                reason.append("Breathable");
            } else if (tempCelsius >= 30.0 && o.outer != null) {
                score -= 6;
            }
        }

        // 4. Occasion & completeness
        if (o.top.occasion.equalsIgnoreCase(o.bottom.occasion)) score += 8;
        if (o.shoes != null) score += 5;
        if (o.accessory != null) score += 3;

        // 5. Gentle "No Repeats" penalty for outfits worn in the last 5 days
        if (recentOutfitIds.contains(o.id)) {
            score -= 12;
            if (reason.length() > 0) reason.append(" · ");
            reason.append("Worn recently");
        }

        o.score = Math.max(25, Math.min(99, score));
        o.reason = reason.length() > 0 ? reason.toString() : "Mix & match pick";
    }

    public static int colorHarmonyScore(String hexA, String hexB) {
        try {
            float[] a = new float[3];
            float[] b = new float[3];
            Color.colorToHSV(Color.parseColor(hexA), a);
            Color.colorToHSV(Color.parseColor(hexB), b);

            boolean aNeutral = a[1] < 0.22f || a[2] < 0.22f;
            boolean bNeutral = b[1] < 0.22f || b[2] < 0.22f;
            if (aNeutral && bNeutral) return 15;
            if (aNeutral || bNeutral) return 16;

            float hueDiff = Math.abs(a[0] - b[0]);
            if (hueDiff > 180f) hueDiff = 360f - hueDiff;
            if (hueDiff <= 25f) return 12;
            if (hueDiff <= 60f) return 10;
            if (hueDiff >= 145f) return 13;
            return 5;
        } catch (Exception e) {
            return 8;
        }
    }

    private static Set<String> getRecentOutfitIds(List<HistoryEntry> history, int days) {
        Set<String> set = new HashSet<>();
        if (history == null) return set;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        long now = System.currentTimeMillis();
        for (HistoryEntry h : history) {
            try {
                Date d = fmt.parse(h.date);
                if (d == null) continue;
                long diffDays = TimeUnit.MILLISECONDS.toDays(now - d.getTime());
                if (diffDays >= 0 && diffDays < days) {
                    set.add(h.outfitId);
                }
            } catch (Exception ignored) {
            }
        }
        return set;
    }

    private static String buildOutfitId(Outfit o) {
        return (o.outer != null ? o.outer.id : "_") + "|"
                + (o.top != null ? o.top.id : "_") + "|"
                + (o.bottom != null ? o.bottom.id : "_") + "|"
                + (o.shoes != null ? o.shoes.id : "_") + "|"
                + (o.accessory != null ? o.accessory.id : "_");
    }

    public static List<Garment> buildTripCapsule(List<Garment> allItems, int days) {
        int wantTops = Math.max(2, Math.min(days, 5));
        int wantBottoms = days <= 3 ? 2 : 3;
        int wantLayers = days <= 2 ? 1 : 2;

        List<Garment> capsule = new ArrayList<>();
        addUpTo(capsule, allItems, "Top", wantTops);
        addUpTo(capsule, allItems, "Bottom", wantBottoms);
        addUpTo(capsule, allItems, "Pullover", wantLayers);
        if (countCategory(capsule, "Pullover") < wantLayers) {
            addUpTo(capsule, allItems, "Jacket", wantLayers - countCategory(capsule, "Pullover"));
        }
        addUpTo(capsule, allItems, "Shoes", 1);
        addUpTo(capsule, allItems, "Accessory", 1);
        return capsule;
    }

    private static void addUpTo(List<Garment> dest, List<Garment> src, String category, int limit) {
        int added = 0;
        for (Garment g : src) {
            if (g.inLaundry) continue;
            if (category.equalsIgnoreCase(g.category)) {
                dest.add(g);
                if (++added >= limit) break;
            }
        }
    }

    private static int countCategory(List<Garment> list, String category) {
        int c = 0;
        for (Garment g : list) {
            if (category.equalsIgnoreCase(g.category)) c++;
        }
        return c;
    }
}
