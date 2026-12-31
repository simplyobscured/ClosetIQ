package com.hangfits.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents one generated outfit combination on the Rack.
 */
public class Outfit {

    public String id;
    public Garment top;
    public Garment bottom;
    /** Optional layering piece: either a "Jacket" or a "Pullover" */
    public Garment outer;
    /** Optional footwear */
    public Garment shoes;
    /** Optional accessory */
    public Garment accessory;

    public int score;
    public String trendTag;
    public String reason;

    public List<String> getItemIds() {
        List<String> ids = new ArrayList<>();
        if (top != null) ids.add(top.id);
        if (bottom != null) ids.add(bottom.id);
        if (outer != null) ids.add(outer.id);
        if (shoes != null) ids.add(shoes.id);
        if (accessory != null) ids.add(accessory.id);
        return ids;
    }

    public List<Garment> getItems() {
        List<Garment> list = new ArrayList<>();
        if (outer != null) list.add(outer);
        if (top != null) list.add(top);
        if (bottom != null) list.add(bottom);
        if (shoes != null) list.add(shoes);
        if (accessory != null) list.add(accessory);
        return list;
    }

    public String getTitle() {
        StringBuilder sb = new StringBuilder();
        if (outer != null) sb.append(outer.name).append(" + ");
        if (top != null) sb.append(top.name);
        if (bottom != null) sb.append(" + ").append(bottom.name);
        return sb.toString();
    }
}
