package com.hangfits.app;

import org.json.JSONObject;

import java.util.UUID;

/**
 * Represents one piece of clothing in the user's wardrobe.
 */
public class Garment {

    public String id;
    public String name;
    /** One of: "Top", "Bottom", "Jacket", "Pullover", "Shoes", "Accessory" */
    public String category;
    /** Hex color like "#D9D2C3" */
    public String colorHex;
    public String style;
    public String season;
    public String occasion;
    /** Optional purchase price in INR (₹) for cost-per-wear tracking */
    public int price;
    /** How many times the user tapped "Wore Today" with this garment */
    public int wearCount;
    /** Normalized width ratio of upper torso (used to layer Pullovers/Jackets over Tops) */
    public float shoulderRatio;
    /** Local PNG cutout file path inside app filesDir */
    public String imagePath;
    public boolean inLaundry;

    public Garment() {
        this.id = UUID.randomUUID().toString();
        this.name = "New Piece";
        this.category = "Top";
        this.colorHex = "#A8A29E";
        this.style = "Casual";
        this.season = "All";
        this.occasion = "Casual";
        this.price = 0;
        this.wearCount = 0;
        this.shoulderRatio = 0.72f;
        this.imagePath = "";
        this.inLaundry = false;
    }

    /** Returns formatted cost-per-wear badge text, e.g. "₹500/wear (2x)" or "Unworn". */
    public String getCostPerWearLabel() {
        if (wearCount <= 0) {
            return price > 0 ? "Unworn · ₹" + price : "Unworn";
        }
        if (price <= 0) {
            return "Worn " + wearCount + "x";
        }
        int cpw = Math.round((float) price / (float) wearCount);
        return "₹" + cpw + "/wear (" + wearCount + "x)";
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", id);
            obj.put("name", name);
            obj.put("category", category);
            obj.put("colorHex", colorHex);
            obj.put("style", style);
            obj.put("season", season);
            obj.put("occasion", occasion);
            obj.put("price", price);
            obj.put("wearCount", wearCount);
            obj.put("shoulderRatio", shoulderRatio);
            obj.put("imagePath", imagePath);
            obj.put("inLaundry", inLaundry);
        } catch (Exception ignored) {
        }
        return obj;
    }

    public static Garment fromJson(JSONObject obj) {
        Garment g = new Garment();
        g.id = obj.optString("id", g.id);
        g.name = obj.optString("name", "Piece");
        String cat = obj.optString("category", "Top");
        // Migrate legacy "Outerwear" label to "Jacket"
        if ("Outerwear".equalsIgnoreCase(cat)) {
            cat = "Jacket";
        }
        g.category = cat;
        g.colorHex = obj.optString("colorHex", "#A8A29E");
        g.style = obj.optString("style", "Casual");
        g.season = obj.optString("season", "All");
        g.occasion = obj.optString("occasion", "Casual");
        g.price = obj.optInt("price", 0);
        g.wearCount = obj.optInt("wearCount", 0);
        g.shoulderRatio = (float) obj.optDouble("shoulderRatio", 0.72);
        g.imagePath = obj.optString("imagePath", "");
        g.inLaundry = obj.optBoolean("inLaundry", false);
        return g;
    }
}
