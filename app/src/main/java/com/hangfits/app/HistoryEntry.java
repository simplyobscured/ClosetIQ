package com.hangfits.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One logged wear entry for the 7-day history strip and no-repeat scoring rule.
 */
public class HistoryEntry {

    /** ISO date string, e.g. "2026-12-31" */
    public String date;
    public String outfitId;
    public String label;
    public List<String> itemIds = new ArrayList<>();

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("date", date);
            obj.put("outfitId", outfitId);
            obj.put("label", label);
            JSONArray arr = new JSONArray();
            for (String id : itemIds) arr.put(id);
            obj.put("itemIds", arr);
        } catch (Exception ignored) {
        }
        return obj;
    }

    public static HistoryEntry fromJson(JSONObject obj) {
        HistoryEntry h = new HistoryEntry();
        h.date = obj.optString("date", "");
        h.outfitId = obj.optString("outfitId", "");
        h.label = obj.optString("label", "");
        JSONArray arr = obj.optJSONArray("itemIds");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                h.itemIds.add(arr.optString(i));
            }
        }
        return h;
    }
}
