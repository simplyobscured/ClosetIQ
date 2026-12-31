package com.hangfits.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles saving and loading the wardrobe, cutout PNGs, and wear history locally.
 * No internet or database server needed: everything lives in app filesDir.
 */
public class WardrobeStore {

    private static final String DATA_FILE = "wardrobe.json";
    private static final String GARMENT_DIR = "garments";

    private final File dataFile;
    private final File garmentDir;

    public List<Garment> items = new ArrayList<>();
    public List<HistoryEntry> history = new ArrayList<>();

    public WardrobeStore(Context context) {
        this.dataFile = new File(context.getFilesDir(), DATA_FILE);
        this.garmentDir = new File(context.getFilesDir(), GARMENT_DIR);
        if (!garmentDir.exists()) {
            garmentDir.mkdirs();
        }
        load();
    }

    public void load() {
        items.clear();
        history.clear();
        if (!dataFile.exists()) return;
        try {
            String raw = readFileText(dataFile);
            JSONObject root = new JSONObject(raw);
            JSONArray itemArr = root.optJSONArray("items");
            if (itemArr != null) {
                for (int i = 0; i < itemArr.length(); i++) {
                    items.add(Garment.fromJson(itemArr.getJSONObject(i)));
                }
            }
            JSONArray histArr = root.optJSONArray("history");
            if (histArr != null) {
                for (int i = 0; i < histArr.length(); i++) {
                    history.add(HistoryEntry.fromJson(histArr.getJSONObject(i)));
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void save() {
        try {
            JSONObject root = buildJsonObject();
            writeFileText(dataFile, root.toString(2));
        } catch (Exception ignored) {
        }
    }

    /** Serializes the wardrobe + history as formatted JSON for backup export. */
    public String exportBackupJson() {
        try {
            return buildJsonObject().toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    /** Imports items + history from a backup JSON string (keeps existing PNG paths if present). */
    public int importBackupJson(String jsonText) throws Exception {
        JSONObject root = new JSONObject(jsonText);
        JSONArray itemArr = root.optJSONArray("items");
        List<Garment> loadedItems = new ArrayList<>();
        if (itemArr != null) {
            for (int i = 0; i < itemArr.length(); i++) {
                loadedItems.add(Garment.fromJson(itemArr.getJSONObject(i)));
            }
        }
        List<HistoryEntry> loadedHist = new ArrayList<>();
        JSONArray histArr = root.optJSONArray("history");
        if (histArr != null) {
            for (int i = 0; i < histArr.length(); i++) {
                loadedHist.add(HistoryEntry.fromJson(histArr.getJSONObject(i)));
            }
        }
        this.items = loadedItems;
        this.history = loadedHist;
        save();
        return items.size();
    }

    public String saveBitmap(String garmentId, Bitmap bitmap) {
        File outFile = new File(garmentDir, garmentId + ".png");
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            return outFile.getAbsolutePath();
        } catch (Exception e) {
            return "";
        }
    }

    public Bitmap loadBitmap(Garment g) {
        if (g == null || g.imagePath == null || g.imagePath.isEmpty()) return null;
        File f = new File(g.imagePath);
        if (!f.exists()) return null;
        return BitmapFactory.decodeFile(f.getAbsolutePath());
    }

    public void deleteGarment(String id) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).id.equals(id)) {
                File f = new File(items.get(i).imagePath);
                if (f.exists()) f.delete();
                items.remove(i);
            }
        }
        save();
    }

    private JSONObject buildJsonObject() throws Exception {
        JSONObject root = new JSONObject();
        root.put("version", 1);
        JSONArray itemArr = new JSONArray();
        for (Garment g : items) {
            itemArr.put(g.toJson());
        }
        root.put("items", itemArr);
        JSONArray histArr = new JSONArray();
        for (HistoryEntry h : history) {
            histArr.put(h.toJson());
        }
        root.put("history", histArr);
        return root;
    }

    private String readFileText(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = fis.read(buf)) != -1) {
                bos.write(buf, 0, len);
            }
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void writeFileText(File f, String text) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
    }
}
