package com.hangfits.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;

/**
 * Inbuilt native Camera2 scanner with 3x3 grid toggle, flashlight torch,
 * live low-light luminance check, and Gallery shortcut.
 */
public class ScannerActivity extends AppCompatActivity {

    public static final String EXTRA_IMAGE_PATH = "captured_image_path";
    public static final String EXTRA_OPEN_GALLERY = "open_gallery";

    private TextureView textureView;
    private ScannerOverlayView overlayView;
    private TextView lowLightPill;
    private Button btnGrid, btnTorch;

    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private CaptureRequest.Builder previewBuilder;
    private boolean torchOn = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable lightCheckTask = new Runnable() {
        @Override
        public void run() {
            checkFrameLuminance();
            mainHandler.postDelayed(this, 900);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_scanner);

        textureView = findViewById(R.id.scannerTextureView);
        overlayView = findViewById(R.id.scannerOverlay);
        lowLightPill = findViewById(R.id.scannerLowLightPill);
        btnGrid = findViewById(R.id.btnScannerGrid);
        btnTorch = findViewById(R.id.btnScannerTorch);

        findViewById(R.id.btnScannerClose).setOnClickListener(v -> finish());

        findViewById(R.id.btnScannerGallery).setOnClickListener(v -> {
            Intent res = new Intent();
            res.putExtra(EXTRA_OPEN_GALLERY, true);
            setResult(RESULT_OK, res);
            finish();
        });

        btnGrid.setOnClickListener(v -> {
            boolean next = !overlayView.isShowGrid();
            overlayView.setShowGrid(next);
            btnGrid.setText(next ? "Grid On" : "Grid Off");
        });

        btnTorch.setOnClickListener(v -> toggleTorch());
        findViewById(R.id.btnScannerShutter).setOnClickListener(v -> captureFrame());

        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int w, int h) {
                openBackCamera();
            }

            @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture s, int w, int h) {}
            @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture s) { return true; }
            @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture s) {}
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (textureView.isAvailable() && cameraDevice == null) {
            openBackCamera();
        }
        mainHandler.postDelayed(lightCheckTask, 900);
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(lightCheckTask);
        closeCamera();
        super.onPause();
    }

    private void openBackCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Camera permission required", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            String backId = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    backId = id;
                    break;
                }
            }
            if (backId == null && cm.getCameraIdList().length > 0) {
                backId = cm.getCameraIdList()[0];
            }
            if (backId == null) return;

            cm.openCamera(backId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    cameraDevice = camera;
                    startPreview();
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    closeCamera();
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    closeCamera();
                    Toast.makeText(ScannerActivity.this, "Camera error", Toast.LENGTH_SHORT).show();
                }
            }, mainHandler);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open camera", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void startPreview() {
        if (cameraDevice == null || !textureView.isAvailable()) return;
        try {
            SurfaceTexture st = textureView.getSurfaceTexture();
            st.setDefaultBufferSize(1280, 720);
            Surface surface = new Surface(st);

            previewBuilder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            previewBuilder.addTarget(surface);
            previewBuilder.set(CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            previewBuilder.set(CaptureRequest.FLASH_MODE,
                    torchOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);

            cameraDevice.createCaptureSession(Collections.singletonList(surface),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(@NonNull CameraCaptureSession session) {
                            captureSession = session;
                            try {
                                session.setRepeatingRequest(previewBuilder.build(), null, mainHandler);
                            } catch (Exception ignored) {
                            }
                        }

                        @Override
                        public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                        }
                    }, mainHandler);
        } catch (Exception ignored) {
        }
    }

    private void toggleTorch() {
        if (captureSession == null || previewBuilder == null) return;
        torchOn = !torchOn;
        try {
            previewBuilder.set(CaptureRequest.FLASH_MODE,
                    torchOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            captureSession.setRepeatingRequest(previewBuilder.build(), null, mainHandler);
            btnTorch.setText(torchOn ? "Torch On" : "Torch Off");
        } catch (Exception ignored) {
        }
    }

    private void checkFrameLuminance() {
        if (!textureView.isAvailable()) return;
        Bitmap sample = textureView.getBitmap(48, 64);
        if (sample == null) return;
        long sum = 0;
        int total = sample.getWidth() * sample.getHeight();
        for (int y = 0; y < sample.getHeight(); y++) {
            for (int x = 0; x < sample.getWidth(); x++) {
                int c = sample.getPixel(x, y);
                int luma = (int) (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c));
                sum += luma;
            }
        }
        sample.recycle();
        float avg = total > 0 ? (float) sum / total : 128f;
        lowLightPill.setVisibility((avg < 62f && !torchOn) ? View.VISIBLE : View.GONE);
    }

    private void captureFrame() {
        if (!textureView.isAvailable()) return;
        Bitmap frame = textureView.getBitmap();
        if (frame == null) {
            Toast.makeText(this, "Could not capture frame", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File out = new File(getCacheDir(), "scan_" + System.currentTimeMillis() + ".png");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                frame.compress(Bitmap.CompressFormat.PNG, 95, fos);
            }
            frame.recycle();
            Intent res = new Intent();
            res.putExtra(EXTRA_IMAGE_PATH, out.getAbsolutePath());
            setResult(RESULT_OK, res);
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to save capture", Toast.LENGTH_SHORT).show();
        }
    }

    private void closeCamera() {
        if (captureSession != null) {
            try { captureSession.close(); } catch (Exception ignored) {}
            captureSession = null;
        }
        if (cameraDevice != null) {
            try { cameraDevice.close(); } catch (Exception ignored) {}
            cameraDevice = null;
        }
    }
}
