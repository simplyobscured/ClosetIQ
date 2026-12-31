Hangfits — Pure Java Android Edition (v2 Full Spec)
===================================================

Zero WebView, zero HTML, zero JavaScript. Every screen, camera scanner,
weather lookup, algorithm, and ML Kit pipeline is written in clean Java.

Java Classes (app/src/main/java/com/hangfits/app/):
 1. Garment.java            - Clothing model (price, wearCount, cost-per-wear, laundry, JSON).
 2. Outfit.java             - Outfit combination model (top, bottom, Jacket/Pullover, shoes, accessory).
 3. HistoryEntry.java       - Logged "Wore Today" entry for the 7-day calendar strip.
 4. WardrobeStore.java      - Local wardrobe.json + cutout PNG storage + JSON Export/Import.
 5. WeatherHelper.java      - Open-Meteo live temperature fetch for weather-aware layering boosts.
 6. OutfitEngine.java       - HSV color harmony, weather boost, -12 no-repeat penalty, 2/3/5-day Trip Packer.
 7. CutoutProcessor.java    - ML Kit Subject Segmentation + white-bg Image Labeling + trim/rotate + 900x1200 Lookbook PNG.
 8. OutfitPreviewView.java  - Custom Canvas View with spotlight glow, Pullover hem peek & Jacket open-V clip.
 9. CutoutBrushView.java    - Manual Erase / Restore cutout touch-up brush with Undo stack.
10. ScannerOverlayView.java - Dashed garment framing guide + toggleable 3x3 alignment grid.
11. ScannerActivity.java    - Inbuilt Camera2 scanner with Torch toggle, 3x3 grid, live low-light warning pill, and Gallery shortcut.
12. MainActivity.java       - Rack (with swipe), 2-column filtered Wardrobe, Lookbook + 7-day History, Edit/Brush/Trip dialogs.
