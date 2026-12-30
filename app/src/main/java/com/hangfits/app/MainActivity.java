package com.hangfits.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private PermissionRequest pendingWebPermission;

    private SubjectSegmenter subjectSegmenter;
    private ImageLabeler imageLabeler;
    private final ExecutorService aiExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<Intent> fileChooserLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (filePathCallback == null) return;
                Uri[] uris = null;
                Intent data = result.getData();
                if (result.getResultCode() == RESULT_OK && data != null) {
                    if (data.getClipData() != null) {
                        int count = data.getClipData().getItemCount();
                        uris = new Uri[count];
                        for (int i = 0; i < count; i++) {
                            uris[i] = data.getClipData().getItemAt(i).getUri();
                        }
                    } else if (data.getData() != null) {
                        uris = new Uri[]{ data.getData() };
                    }
                }
                filePathCallback.onReceiveValue(uris);
                filePathCallback = null;
            });

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (pendingWebPermission != null) {
                    if (isGranted) {
                        pendingWebPermission.grant(pendingWebPermission.getResources());
                    } else {
                        pendingWebPermission.deny();
                    }
                    pendingWebPermission = null;
                }
            });

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getWindow().setStatusBarColor(Color.parseColor("#0F0E0C"));
        getWindow().setNavigationBarColor(Color.parseColor("#0F0E0C"));

        // Initialize on-device Google ML Kit clients
        SubjectSegmenterOptions segOptions = new SubjectSegmenterOptions.Builder()
                .enableForegroundBitmap()
                .build();
        subjectSegmenter = SubjectSegmentation.getClient(segOptions);
        imageLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS);

        webView = findViewById(R.id.closetWebView);
        webView.setBackgroundColor(Color.parseColor("#0F0E0C"));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        webView.addJavascriptInterface(new HangfitsNativeBridge(), "HangfitsNative");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(@NonNull WebView view, @NonNull WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                    startActivity(intent);
                    return true;
                }
                return false;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    boolean needsCamera = false;
                    for (String res : request.getResources()) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) {
                            needsCamera = true;
                        }
                    }
                    if (needsCamera) {
                        if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.CAMERA)
                                == PackageManager.PERMISSION_GRANTED) {
                            request.grant(request.getResources());
                        } else {
                            pendingWebPermission = request;
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
                        }
                    } else {
                        request.grant(request.getResources());
                    }
                });
            }

            @Override
            public boolean onShowFileChooser(
                    WebView webView,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params
            ) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                // Open directly to the DCIM/Camera folder instead of showing all photos
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.setType("image/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Uri cameraUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADCIM%2FCamera");
                    intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, cameraUri);
                }
                try {
                    fileChooserLauncher.launch(intent);
                } catch (Exception e) {
                    Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                    fallback.addCategory(Intent.CATEGORY_OPENABLE);
                    fallback.setType("image/*");
                    fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    fileChooserLauncher.launch(Intent.createChooser(fallback, "Select Clothes"));
                }
                return true;
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack();
                } else {
                    finish();
                }
            }
        });

        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html");
        } else {
            webView.restoreState(savedInstanceState);
        }
    }

    private class HangfitsNativeBridge {

        @JavascriptInterface
        public boolean isAvailable() {
            return true;
        }

        @JavascriptInterface
        public boolean toggleTorch(boolean enable) {
            try {
                CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                if (cm == null) return false;
                for (String cameraId : cm.getCameraIdList()) {
                    CameraCharacteristics chars = cm.getCameraCharacteristics(cameraId);
                    Boolean hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                    if (Boolean.TRUE.equals(hasFlash) && facing != null
                            && facing == CameraCharacteristics.LENS_FACING_BACK) {
                        cm.setTorchMode(cameraId, enable);
                        return true;
                    }
                }
            } catch (Exception ignored) {
            }
            return false;
        }

        @JavascriptInterface
        public void processGarment(final String dataUrl, final String requestId) {
            aiExecutor.execute(() -> {
                final Bitmap source = decodeDataUrl(dataUrl, 900);
                if (source == null) {
                    dispatchProcessed(requestId, dataUrl, "", "[]", false);
                    return;
                }

                final InputImage inputImage = InputImage.fromBitmap(source, 0);

                // Step 1: Run Image Labeling on the original photo for garment category detection
                imageLabeler.process(inputImage)
                        .addOnSuccessListener(labels -> {
                            final String detectedCat = mapLabelsToCategory(labels);
                            final String labelsJson = buildLabelsJson(labels);
                            runSubjectSegmentation(inputImage, source, requestId, dataUrl, detectedCat, labelsJson);
                        })
                        .addOnFailureListener(e ->
                                runSubjectSegmentation(inputImage, source, requestId, dataUrl, "", "[]")
                        );
            });
        }
    }

    private void runSubjectSegmentation(
            InputImage inputImage,
            Bitmap source,
            String requestId,
            String originalDataUrl,
            String detectedCat,
            String labelsJson
    ) {
        subjectSegmenter.process(inputImage)
                .addOnSuccessListener(result -> aiExecutor.execute(() -> {
                    Bitmap fg = result.getForegroundBitmap();
                    if (fg != null) {
                        String cutoutUrl = encodePngDataUrl(fg);
                        dispatchProcessed(requestId, cutoutUrl, detectedCat, labelsJson, true);
                    } else {
                        dispatchProcessed(requestId, originalDataUrl, detectedCat, labelsJson, false);
                    }
                }))
                .addOnFailureListener(e ->
                        dispatchProcessed(requestId, originalDataUrl, detectedCat, labelsJson, false)
                );
    }

    private void dispatchProcessed(
            final String requestId,
            final String cutoutDataUrl,
            final String detectedCat,
            final String labelsJson,
            final boolean usedAiCutout
    ) {
        final String js = "window.onNativeGarmentProcessed && window.onNativeGarmentProcessed("
                + JSONObject.quote(requestId) + ","
                + JSONObject.quote(cutoutDataUrl) + ","
                + JSONObject.quote(detectedCat != null ? detectedCat : "") + ","
                + JSONObject.quote(labelsJson != null ? labelsJson : "[]") + ","
                + (usedAiCutout ? "true" : "false")
                + ");";
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript(js, null);
            }
        });
    }

    private Bitmap decodeDataUrl(String dataUrl, int maxDim) {
        if (dataUrl == null || dataUrl.isEmpty()) return null;
        try {
            int commaIdx = dataUrl.indexOf(',');
            String base64Part = commaIdx >= 0 ? dataUrl.substring(commaIdx + 1) : dataUrl;
            byte[] bytes = Base64.decode(base64Part, Base64.DEFAULT);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);

            int sampleSize = 1;
            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxSide / sampleSize > maxDim * 2) {
                sampleSize *= 2;
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = sampleSize;
            Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, decodeOpts);
            if (decoded == null) return null;

            int curMax = Math.max(decoded.getWidth(), decoded.getHeight());
            if (curMax > maxDim) {
                float scale = (float) maxDim / (float) curMax;
                int w = Math.max(1, Math.round(decoded.getWidth() * scale));
                int h = Math.max(1, Math.round(decoded.getHeight() * scale));
                return Bitmap.createScaledBitmap(decoded, w, h, true);
            }
            return decoded;
        } catch (Exception e) {
            return null;
        }
    }

    private String encodePngDataUrl(Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        String b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        return "data:image/png;base64," + b64;
    }

    private String buildLabelsJson(List<ImageLabel> labels) {
        JSONArray arr = new JSONArray();
        if (labels == null) return "[]";
        for (int i = 0; i < Math.min(labels.size(), 8); i++) {
            ImageLabel label = labels.get(i);
            arr.put(label.getText());
        }
        return arr.toString();
    }

    private String mapLabelsToCategory(List<ImageLabel> labels) {
        if (labels == null) return "";
        String bestCat = "";
        float bestScore = 0f;

        for (ImageLabel label : labels) {
            float conf = label.getConfidence();
            if (conf < 0.45f) continue;
            String text = label.getText().toLowerCase(Locale.US);
            String cat = "";

            if (text.contains("hoodie") || text.contains("sweatshirt") || text.contains("sweater")
                    || text.contains("pullover") || text.contains("fleece") || text.contains("jumper")) {
                cat = "Pullover";
            } else if (text.contains("jacket") || text.contains("coat") || text.contains("blazer")
                    || text.contains("cardigan") || text.contains("outerwear")
                    || text.contains("overcoat") || text.contains("vest") || text.contains("overshirt")
                    || text.contains("windbreaker") || text.contains("flannel")) {
                cat = "Jacket";
            } else if (text.contains("shoe") || text.contains("sneaker") || text.contains("boot")
                    || text.contains("sandal") || text.contains("footwear") || text.contains("slipper")
                    || text.contains("heel") || text.contains("loafer")) {
                cat = "Shoes";
            } else if (text.contains("jeans") || text.contains("trouser") || text.contains("pants")
                    || text.contains("pant") || text.contains("short") || text.contains("skirt")
                    || text.contains("legging") || text.contains("denim") || text.contains("jogger")
                    || text.contains("chino") || text.contains("slack")) {
                cat = "Bottom";
            } else if (text.contains("bag") || text.contains("handbag") || text.contains("backpack")
                    || text.contains("hat") || text.contains("cap") || text.contains("beanie")
                    || text.contains("watch") || text.contains("glasses") || text.contains("sunglasses")
                    || text.contains("scarf") || text.contains("belt") || text.contains("tie")
                    || text.contains("jewel") || text.contains("necklace") || text.contains("bracelet")
                    || text.contains("ring") || text.contains("wallet") || text.contains("glove")) {
                cat = "Accessory";
            } else if (text.contains("shirt") || text.contains("t-shirt") || text.contains("tee")
                    || text.contains("top") || text.contains("blouse") || text.contains("polo")
                    || text.contains("jersey") || text.contains("kurta") || text.contains("dress")
                    || text.contains("tunic") || text.contains("collar") || text.contains("sleeve")) {
                cat = "Top";
            }

            if (!cat.isEmpty() && conf > bestScore) {
                bestScore = conf;
                bestCat = cat;
            }
        }
        return bestCat;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        aiExecutor.shutdownNow();
        if (subjectSegmenter != null) {
            subjectSegmenter.close();
        }
        if (imageLabeler != null) {
            imageLabeler.close();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
