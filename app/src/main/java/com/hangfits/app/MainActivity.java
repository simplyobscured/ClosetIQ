package com.hangfits.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure Java Hangfits main controller.
 * Connects Rack, 2-column Wardrobe with filters, Lookbook + 7-day History,
 * native Camera2 ScannerActivity, ML Kit cutout/labeling, Brush touch-up,
 * Weather boost, Trip Packer, PNG Lookbook share, and JSON backup.
 */
public class MainActivity extends AppCompatActivity {

    private static final String[] CATEGORIES = {"Top", "Bottom", "Jacket", "Pullover", "Shoes", "Accessory"};
    private static final String[] WARDROBE_FILTERS = {"All", "Top", "Bottom", "Jacket", "Pullover", "Shoes", "Accessory", "Unworn"};
    private static final String[] OCCASIONS = {"Any", "Casual", "Formal", "Party", "Sport", "Ethnic"};

    private WardrobeStore store;
    private CutoutProcessor processor;

    private List<Outfit> outfits = new ArrayList<>();
    private int currentOutfitIdx = 0;
    private String occasionFilter = "Any";
    private String wardrobeFilter = "All";
    private String lockedGarmentId = "";
    private Double currentTempC = null;
    private float swipeStartX = 0f;

    // Views
    private View tabRack, tabWardrobe, tabLookbook, processingOverlay;
    private Button navRack, navWardrobe, navLookbook, btnLockFilter;
    private OutfitPreviewView outfitPreview;
    private TextView outfitTitle, outfitScore, outfitMeta, rackCounter, wardrobeCountText, weatherPill;
    private LinearLayout wardrobeFilterBar, wardrobeListContainer, historyStripContainer, lookbookListContainer;

    // Launchers
    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchInbuiltScanner();
                else toast("Camera permission needed for scanner");
            });

    private final ActivityResultLauncher<Intent> scannerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                Intent data = result.getData();
                if (data.getBooleanExtra(ScannerActivity.EXTRA_OPEN_GALLERY, false)) {
                    openGallery();
                    return;
                }
                String path = data.getStringExtra(ScannerActivity.EXTRA_IMAGE_PATH);
                if (path != null && !path.isEmpty()) {
                    Bitmap bmp = BitmapFactory.decodeFile(path);
                    new File(path).delete();
                    if (bmp != null) processNewBitmap(bmp);
                }
            });

    private final ActivityResultLauncher<Intent> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                Intent data = result.getData();
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    for (int i = 0; i < count; i++) {
                        handleGalleryUri(data.getClipData().getItemAt(i).getUri());
                    }
                } else if (data.getData() != null) {
                    handleGalleryUri(data.getData());
                }
            });

    private final ActivityResultLauncher<Intent> importLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null
                        || result.getData().getData() == null) return;
                try (InputStream is = getContentResolver().openInputStream(result.getData().getData());
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    if (is == null) return;
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                    int count = store.importBackupJson(bos.toString(StandardCharsets.UTF_8.name()));
                    refreshAll();
                    toast("Imported " + count + " pieces");
                } catch (Exception e) {
                    toast("Could not read backup JSON");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = new WardrobeStore(this);
        processor = new CutoutProcessor();

        bindViews();
        setupListeners();
        renderWardrobeFilters();
        refreshAll();

        // Fetch live weather for smart layering boosts
        WeatherHelper.fetchCurrentTemp(temp -> runOnUiThread(() -> {
            currentTempC = temp;
            weatherPill.setText(Math.round(temp) + "°C");
            weatherPill.setVisibility(View.VISIBLE);
            refreshRack();
        }));
    }

    private void bindViews() {
        tabRack = findViewById(R.id.tabRack);
        tabWardrobe = findViewById(R.id.tabWardrobe);
        tabLookbook = findViewById(R.id.tabLookbook);
        processingOverlay = findViewById(R.id.processingOverlay);

        navRack = findViewById(R.id.navRack);
        navWardrobe = findViewById(R.id.navWardrobe);
        navLookbook = findViewById(R.id.navLookbook);
        btnLockFilter = findViewById(R.id.btnLockFilter);

        outfitPreview = findViewById(R.id.outfitPreview);
        outfitTitle = findViewById(R.id.outfitTitle);
        outfitScore = findViewById(R.id.outfitScore);
        outfitMeta = findViewById(R.id.outfitMeta);
        rackCounter = findViewById(R.id.rackCounter);
        wardrobeCountText = findViewById(R.id.wardrobeCountText);
        weatherPill = findViewById(R.id.weatherPill);

        wardrobeFilterBar = findViewById(R.id.wardrobeFilterBar);
        wardrobeListContainer = findViewById(R.id.wardrobeListContainer);
        historyStripContainer = findViewById(R.id.historyStripContainer);
        lookbookListContainer = findViewById(R.id.lookbookListContainer);

        Spinner occasionSpinner = findViewById(R.id.occasionSpinner);
        ArrayAdapter<String> occAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, OCCASIONS);
        occAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        occasionSpinner.setAdapter(occAdapter);
        occasionSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                occasionFilter = OCCASIONS[pos];
                currentOutfitIdx = 0;
                refreshRack();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setupListeners() {
        findViewById(R.id.btnScan).setOnClickListener(v -> startScan());
        findViewById(R.id.btnGallery).setOnClickListener(v -> openGallery());

        navRack.setOnClickListener(v -> switchTab(0));
        navWardrobe.setOnClickListener(v -> switchTab(1));
        navLookbook.setOnClickListener(v -> switchTab(2));

        findViewById(R.id.btnPrevOutfit).setOnClickListener(v -> stepOutfit(-1));
        findViewById(R.id.btnNextOutfit).setOnClickListener(v -> stepOutfit(1));

        // Swipe left/right on outfit rack to browse looks naturally
        outfitPreview.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                swipeStartX = event.getX();
                return true;
            } else if (event.getAction() == MotionEvent.ACTION_UP) {
                float dx = event.getX() - swipeStartX;
                if (Math.abs(dx) > 80f) {
                    stepOutfit(dx < 0 ? 1 : -1);
                }
                return true;
            }
            return false;
        });

        btnLockFilter.setOnClickListener(v -> showLockPieceDialog());
        findViewById(R.id.btnWoreToday).setOnClickListener(v -> markWoreToday());
        findViewById(R.id.btnShareCard).setOnClickListener(v -> shareCurrentLookbookCard());

        findViewById(R.id.btnTripPack).setOnClickListener(v -> showTripPackerDialog(3));
        findViewById(R.id.btnExport).setOnClickListener(v -> exportBackup());
        findViewById(R.id.btnImport).setOnClickListener(v -> importBackup());
    }

    private void stepOutfit(int delta) {
        if (outfits.isEmpty()) return;
        currentOutfitIdx = (currentOutfitIdx + delta + outfits.size()) % outfits.size();
        showCurrentOutfit();
    }

    private void switchTab(int index) {
        tabRack.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        tabWardrobe.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        tabLookbook.setVisibility(index == 2 ? View.VISIBLE : View.GONE);

        int accent = ContextCompat.getColor(this, R.color.accent);
        int muted = ContextCompat.getColor(this, R.color.ink_muted);
        navRack.setTextColor(index == 0 ? accent : muted);
        navWardrobe.setTextColor(index == 1 ? accent : muted);
        navLookbook.setTextColor(index == 2 ? accent : muted);

        if (index == 1) renderWardrobe();
        if (index == 2) renderLookbook();
    }

    private void startScan() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchInbuiltScanner();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void launchInbuiltScanner() {
        scannerLauncher.launch(new Intent(this, ScannerActivity.class));
    }

    private void openGallery() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            galleryLauncher.launch(intent);
        } catch (Exception e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.addCategory(Intent.CATEGORY_OPENABLE);
            fallback.setType("image/*");
            fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            galleryLauncher.launch(Intent.createChooser(fallback, "Select Clothes"));
        }
    }

    private void handleGalleryUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return;
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) processNewBitmap(bmp);
        } catch (Exception e) {
            toast("Failed to load image");
        }
    }

    private void processNewBitmap(Bitmap bmp) {
        processingOverlay.setVisibility(View.VISIBLE);
        processor.processGarment(bmp, (cutout, detectedCategory, colorHex, shoulderRatio, usedAi) ->
                runOnUiThread(() -> {
                    processingOverlay.setVisibility(View.GONE);
                    if (cutout == null) {
                        toast("Could not process image");
                        return;
                    }
                    Garment g = new Garment();
                    g.category = detectedCategory;
                    g.name = detectedCategory + " " + (store.items.size() + 1);
                    g.colorHex = colorHex;
                    g.shoulderRatio = shoulderRatio;
                    g.imagePath = store.saveBitmap(g.id, cutout);
                    store.items.add(g);
                    store.save();

                    refreshAll();
                    toast((usedAi ? "AI cutout: " : "Added: ") + g.category);
                    showEditDialog(g);
                }));
    }

    private void refreshAll() {
        refreshRack();
        renderWardrobe();
        renderLookbook();
    }

    private void refreshRack() {
        outfits = OutfitEngine.generateOutfits(
                store.items, store.history, occasionFilter, lockedGarmentId, currentTempC);
        if (currentOutfitIdx >= outfits.size()) currentOutfitIdx = 0;
        showCurrentOutfit();
    }

    private void showCurrentOutfit() {
        if (outfits.isEmpty()) {
            outfitPreview.setOutfit(null, null, null, null, null);
            outfitTitle.setText("Need at least 1 Top & 1 Bottom");
            outfitScore.setText("--");
            outfitMeta.setText(store.items.size() + " piece(s) saved · Tap Scan or Gallery");
            rackCounter.setText("0 / 0");
            return;
        }
        Outfit o = outfits.get(currentOutfitIdx);
        outfitPreview.setOutfit(
                o,
                store.loadBitmap(o.top),
                store.loadBitmap(o.outer),
                store.loadBitmap(o.bottom),
                store.loadBitmap(o.shoes)
        );
        outfitTitle.setText(o.getTitle());
        outfitScore.setText(o.score + "/100");
        outfitMeta.setText(o.trendTag + " · " + o.reason);
        rackCounter.setText((currentOutfitIdx + 1) + " / " + outfits.size());
    }

    private void markWoreToday() {
        if (outfits.isEmpty()) {
            toast("No outfit to log");
            return;
        }
        Outfit o = outfits.get(currentOutfitIdx);
        for (Garment g : o.getItems()) {
            g.wearCount += 1;
        }
        HistoryEntry entry = new HistoryEntry();
        entry.date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        entry.outfitId = o.id;
        entry.label = o.getTitle();
        entry.itemIds = o.getItemIds();
        store.history.add(0, entry);
        store.save();

        refreshAll();
        toast("Logged for today!");
    }

    private void showLockPieceDialog() {
        if (store.items.isEmpty()) {
            toast("Add clothes first");
            return;
        }
        String[] labels = new String[store.items.size() + 1];
        labels[0] = "No lock (show all)";
        for (int i = 0; i < store.items.size(); i++) {
            Garment g = store.items.get(i);
            labels[i + 1] = g.name + " (" + g.category + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Lock One Piece")
                .setItems(labels, (d, which) -> {
                    lockedGarmentId = (which == 0) ? "" : store.items.get(which - 1).id;
                    btnLockFilter.setText(which == 0 ? "Lock" : "Locked");
                    currentOutfitIdx = 0;
                    refreshRack();
                })
                .show();
    }

    private void renderWardrobeFilters() {
        wardrobeFilterBar.removeAllViews();
        for (String filter : WARDROBE_FILTERS) {
            Button chip = new Button(this);
            chip.setText(filter);
            chip.setAllCaps(false);
            chip.setTextSize(11f);
            boolean active = filter.equalsIgnoreCase(wardrobeFilter);
            chip.setBackgroundResource(active ? R.drawable.bg_btn_accent : R.drawable.bg_btn_surface);
            chip.setTextColor(ContextCompat.getColor(this, active ? R.color.bg_dark : R.color.ink));
            chip.setPadding(24, 0, 24, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, 82);
            lp.rightMargin = 14;
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                wardrobeFilter = filter;
                renderWardrobeFilters();
                renderWardrobe();
            });
            wardrobeFilterBar.addView(chip);
        }
    }

    private void renderWardrobe() {
        wardrobeListContainer.removeAllViews();
        List<Garment> shown = new ArrayList<>();
        for (Garment g : store.items) {
            if ("All".equalsIgnoreCase(wardrobeFilter)) shown.add(g);
            else if ("Unworn".equalsIgnoreCase(wardrobeFilter) && g.wearCount == 0) shown.add(g);
            else if (wardrobeFilter.equalsIgnoreCase(g.category)) shown.add(g);
        }
        wardrobeCountText.setText(shown.size() + " / " + store.items.size() + " pieces");

        if (shown.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(store.items.isEmpty()
                    ? "Your wardrobe is empty. Tap Scan or Gallery to add clothes."
                    : "No pieces match \"" + wardrobeFilter + "\".");
            empty.setTextColor(ContextCompat.getColor(this, R.color.ink_muted));
            empty.setPadding(16, 48, 16, 16);
            empty.setGravity(Gravity.CENTER);
            wardrobeListContainer.addView(empty);
            return;
        }

        // Clean 2-column visual garment grid
        for (int i = 0; i < shown.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = 16;
            row.setLayoutParams(rlp);

            row.addView(buildGarmentCard(shown.get(i), true));
            if (i + 1 < shown.size()) {
                row.addView(buildGarmentCard(shown.get(i + 1), false));
            } else {
                View spacer = new View(this);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
                slp.leftMargin = 8;
                row.addView(spacer, slp);
            }
            wardrobeListContainer.addView(row);
        }
    }

    private View buildGarmentCard(Garment g, boolean isLeft) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(18, 18, 18, 18);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (isLeft) lp.rightMargin = 8;
        else lp.leftMargin = 8;
        card.setLayoutParams(lp);

        ImageView thumb = new ImageView(this);
        Bitmap b = store.loadBitmap(g);
        if (b != null) thumb.setImageBitmap(b);
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 240);
        tlp.bottomMargin = 12;
        card.addView(thumb, tlp);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(g.name);
        title.setTextColor(ContextCompat.getColor(this, R.color.ink));
        title.setTextSize(13f);
        title.setMaxLines(1);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nameRow.addView(title);

        View swatch = new View(this);
        try { swatch.setBackgroundColor(Color.parseColor(g.colorHex)); }
        catch (Exception ignored) { swatch.setBackgroundColor(Color.GRAY); }
        nameRow.addView(swatch, new LinearLayout.LayoutParams(22, 22));
        card.addView(nameRow);

        TextView sub = new TextView(this);
        sub.setText(g.category + (g.inLaundry ? " · LAUNDRY" : " · " + g.occasion));
        sub.setTextColor(ContextCompat.getColor(this, g.inLaundry ? R.color.danger : R.color.ink_muted));
        sub.setTextSize(11f);
        card.addView(sub);

        TextView cpw = new TextView(this);
        cpw.setText(g.getCostPerWearLabel());
        cpw.setTextColor(ContextCompat.getColor(this, g.wearCount == 0 ? R.color.accent : R.color.success));
        cpw.setTextSize(11f);
        card.addView(cpw);

        card.setOnClickListener(v -> showEditDialog(g));
        return card;
    }

    private void showEditDialog(Garment g) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 24, 40, 12);

        EditText nameInput = new EditText(this);
        nameInput.setHint("Article Name");
        nameInput.setText(g.name);
        nameInput.setTextColor(ContextCompat.getColor(this, R.color.ink));
        nameInput.setHintTextColor(ContextCompat.getColor(this, R.color.ink_muted));
        box.addView(nameInput);

        Spinner catSpin = new Spinner(this);
        ArrayAdapter<String> catAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, CATEGORIES);
        catAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        catSpin.setAdapter(catAdapter);
        for (int i = 0; i < CATEGORIES.length; i++) {
            if (CATEGORIES[i].equalsIgnoreCase(g.category)) catSpin.setSelection(i);
        }
        box.addView(catSpin);

        Spinner occSpin = new Spinner(this);
        String[] itemOcc = {"Casual", "Formal", "Party", "Sport", "Ethnic"};
        ArrayAdapter<String> occAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, itemOcc);
        occAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        occSpin.setAdapter(occAdapter);
        for (int i = 0; i < itemOcc.length; i++) {
            if (itemOcc[i].equalsIgnoreCase(g.occasion)) occSpin.setSelection(i);
        }
        box.addView(occSpin);

        EditText priceInput = new EditText(this);
        priceInput.setHint("Price (₹) — optional");
        priceInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        priceInput.setTextColor(ContextCompat.getColor(this, R.color.ink));
        priceInput.setHintTextColor(ContextCompat.getColor(this, R.color.ink_muted));
        if (g.price > 0) priceInput.setText(String.valueOf(g.price));
        box.addView(priceInput);

        TextView cpwText = new TextView(this);
        cpwText.setText("Stats: " + g.getCostPerWearLabel());
        cpwText.setTextColor(ContextCompat.getColor(this, R.color.accent));
        cpwText.setPadding(0, 12, 0, 8);
        box.addView(cpwText);

        CheckBox laundryCheck = new CheckBox(this);
        laundryCheck.setText("In Laundry (skip in outfits)");
        laundryCheck.setTextColor(ContextCompat.getColor(this, R.color.ink));
        laundryCheck.setChecked(g.inLaundry);
        box.addView(laundryCheck);

        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setPadding(0, 12, 0, 4);

        Button btnRotate = new Button(this);
        btnRotate.setText("Rotate 90°");
        btnRotate.setAllCaps(false);
        btnRotate.setTextColor(ContextCompat.getColor(this, R.color.ink));
        btnRotate.setBackgroundResource(R.drawable.bg_btn_surface);
        btnRotate.setPadding(24, 0, 24, 0);
        btnRotate.setOnClickListener(v -> {
            Bitmap b = store.loadBitmap(g);
            if (b != null) {
                Bitmap rot = CutoutProcessor.rotate90(b);
                g.shoulderRatio = CutoutProcessor.computeShoulderRatio(rot);
                store.saveBitmap(g.id, rot);
                store.save();
                refreshAll();
                toast("Rotated 90°");
            }
        });
        LinearLayout.LayoutParams rotLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 88);
        rotLp.rightMargin = 14;
        toolsRow.addView(btnRotate, rotLp);

        Button btnBrush = new Button(this);
        btnBrush.setText("Touch-up Brush");
        btnBrush.setAllCaps(false);
        btnBrush.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
        btnBrush.setBackgroundResource(R.drawable.bg_btn_accent);
        btnBrush.setPadding(24, 0, 24, 0);
        btnBrush.setOnClickListener(v -> showBrushDialog(g));
        toolsRow.addView(btnBrush, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 88));
        box.addView(toolsRow);

        new AlertDialog.Builder(this)
                .setTitle("Edit Article")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    g.name = nameInput.getText().toString().trim();
                    if (g.name.isEmpty()) g.name = g.category;
                    g.category = CATEGORIES[catSpin.getSelectedItemPosition()];
                    g.occasion = itemOcc[occSpin.getSelectedItemPosition()];
                    try {
                        String pStr = priceInput.getText().toString().trim();
                        g.price = pStr.isEmpty() ? 0 : Integer.parseInt(pStr);
                    } catch (Exception ignored) {
                        g.price = 0;
                    }
                    g.inLaundry = laundryCheck.isChecked();
                    store.save();
                    refreshAll();
                })
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Delete", (d, w) -> {
                    store.deleteGarment(g.id);
                    refreshAll();
                    toast("Deleted");
                })
                .show();
    }

    private void showBrushDialog(Garment g) {
        Bitmap bmp = store.loadBitmap(g);
        if (bmp == null) {
            toast("No image found");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(24, 16, 24, 8);

        CutoutBrushView brushView = new CutoutBrushView(this);
        brushView.setBitmap(bmp);
        box.addView(brushView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 760));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(0, 12, 0, 8);
        Button btnErase = new Button(this);
        btnErase.setText("Erase");
        btnErase.setAllCaps(false);
        btnErase.setOnClickListener(v -> brushView.setEraseMode(true));
        Button btnRestore = new Button(this);
        btnRestore.setText("Restore");
        btnRestore.setAllCaps(false);
        btnRestore.setOnClickListener(v -> brushView.setEraseMode(false));
        Button btnUndo = new Button(this);
        btnUndo.setText("Undo");
        btnUndo.setAllCaps(false);
        btnUndo.setOnClickListener(v -> brushView.undo());
        controls.addView(btnErase);
        controls.addView(btnRestore);
        controls.addView(btnUndo);
        box.addView(controls);

        SeekBar sizeBar = new SeekBar(this);
        sizeBar.setMax(80);
        sizeBar.setProgress(26);
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                brushView.setBrushSize(10f + progress);
            }

            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(sizeBar);

        new AlertDialog.Builder(this)
                .setTitle("Touch-up Cutout")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    Bitmap cleaned = brushView.getResultBitmap();
                    if (cleaned != null) {
                        g.shoulderRatio = CutoutProcessor.computeShoulderRatio(cleaned);
                        store.saveBitmap(g.id, cleaned);
                        store.save();
                        refreshAll();
                        toast("Cutout updated!");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void renderLookbook() {
        historyStripContainer.removeAllViews();
        Map<String, HistoryEntry> byDate = new HashMap<>();
        for (HistoryEntry h : store.history) {
            if (!byDate.containsKey(h.date)) byDate.put(h.date, h);
        }

        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat dayLabel = new SimpleDateFormat("EEE", Locale.US);
        SimpleDateFormat dayNum = new SimpleDateFormat("d", Locale.US);
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -6);

        for (int i = 0; i < 7; i++) {
            Date d = cal.getTime();
            HistoryEntry entry = byDate.get(iso.format(d));

            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(24, 16, 24, 16);
            cell.setBackgroundResource(entry != null ? R.drawable.bg_pill_gold : R.drawable.bg_card);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = 12;
            cell.setLayoutParams(clp);

            TextView tDay = new TextView(this);
            tDay.setText(dayLabel.format(d));
            tDay.setTextColor(ContextCompat.getColor(this, R.color.ink_muted));
            tDay.setTextSize(11f);
            cell.addView(tDay);

            TextView tNum = new TextView(this);
            tNum.setText(dayNum.format(d));
            tNum.setTextColor(ContextCompat.getColor(this, entry != null ? R.color.accent : R.color.ink));
            tNum.setTextSize(16f);
            cell.addView(tNum);

            TextView tDot = new TextView(this);
            tDot.setText(entry != null ? "Logged" : "—");
            tDot.setTextColor(ContextCompat.getColor(this, entry != null ? R.color.accent : R.color.ink_muted));
            tDot.setTextSize(9f);
            cell.addView(tDot);

            historyStripContainer.addView(cell);
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }

        lookbookListContainer.removeAllViews();
        int limit = Math.min(outfits.size(), 12);
        for (int i = 0; i < limit; i++) {
            final int idx = i;
            Outfit o = outfits.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(22, 18, 22, 18);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 12;
            card.setLayoutParams(lp);

            TextView t = new TextView(this);
            t.setText(o.getTitle());
            t.setTextColor(ContextCompat.getColor(this, R.color.ink));
            t.setTextSize(14f);
            card.addView(t);

            TextView m = new TextView(this);
            m.setText(o.score + "/100 · " + o.trendTag + " · " + o.reason);
            m.setTextColor(ContextCompat.getColor(this, R.color.accent));
            m.setTextSize(12f);
            card.addView(m);

            card.setOnClickListener(v -> {
                currentOutfitIdx = idx;
                switchTab(0);
                showCurrentOutfit();
            });
            lookbookListContainer.addView(card);
        }
    }

    private void showTripPackerDialog(int days) {
        List<Garment> capsule = OutfitEngine.buildTripCapsule(store.items, days);
        StringBuilder sb = new StringBuilder();
        sb.append(days).append("-Day Trip Capsule (").append(capsule.size()).append(" pieces):\n\n");
        for (Garment g : capsule) {
            sb.append("• [").append(g.category).append("] ").append(g.name).append("\n");
        }
        String text = sb.toString();

        int nextDays = (days == 2) ? 3 : (days == 3 ? 5 : 2);
        new AlertDialog.Builder(this)
                .setTitle("Trip Capsule Packer")
                .setMessage(text)
                .setPositiveButton("Copy List", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Hangfits Trip", text));
                        toast("Packing list copied!");
                    }
                })
                .setNeutralButton(nextDays + " Days", (d, w) -> showTripPackerDialog(nextDays))
                .setNegativeButton("Close", null)
                .show();
    }

    private void shareCurrentLookbookCard() {
        if (outfits.isEmpty()) {
            toast("No outfit to share");
            return;
        }
        Outfit o = outfits.get(currentOutfitIdx);
        Bitmap card = CutoutProcessor.renderLookbookCard(
                o,
                store.loadBitmap(o.top),
                store.loadBitmap(o.outer),
                store.loadBitmap(o.bottom),
                store.loadBitmap(o.shoes)
        );
        try {
            File dir = new File(getCacheDir(), "shared");
            if (!dir.exists()) dir.mkdirs();
            File outFile = new File(dir, "hangfits_lookbook.png");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                card.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", outFile);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("image/png");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_TEXT, "Styled with Hangfits: " + o.getTitle() + " (" + o.score + "/100)");
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share Lookbook Card"));
        } catch (Exception e) {
            toast("Could not share card");
        }
    }

    private void exportBackup() {
        try {
            File dir = new File(getCacheDir(), "shared");
            if (!dir.exists()) dir.mkdirs();
            File outFile = new File(dir, "hangfits_backup.json");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(store.exportBackupJson().getBytes(StandardCharsets.UTF_8));
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", outFile);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/json");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Save Hangfits Backup"));
        } catch (Exception e) {
            toast("Export failed");
        }
    }

    private void importBackup() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        try {
            importLauncher.launch(Intent.createChooser(intent, "Import Hangfits Backup"));
        } catch (Exception e) {
            toast("File picker unavailable");
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        processor.close();
        super.onDestroy();
    }
}
