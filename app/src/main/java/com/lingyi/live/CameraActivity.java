package com.lingyi.live;

import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.content.ContentValues;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class CameraActivity extends AppCompatActivity {
    private PreviewView previewView;
    private TextView resultView, statusView;
    private ImageCapture imageCapture;
    private ProcessCameraProvider cameraProvider;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean analyzing = new AtomicBoolean(false);
    private final AtomicBoolean translating = new AtomicBoolean(false);
    private TextRecognizer latinRecognizer, chineseRecognizer;
    private String mode = "live";
    private volatile long lastFrameTime = 0;

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mode = getIntent().getStringExtra("mode") == null ? "live" : getIntent().getStringExtra("mode");
        latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        chineseRecognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        buildUi();
        startCamera();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        previewView = new PreviewView(this);
        root.addView(previewView, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(10), dp(14), dp(12));
        panel.setBackgroundColor(0xEFFFFFFF);
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        root.addView(panel, panelParams);

        statusView = new TextView(this);
        statusView.setText(mode.equals("live") ? "实时识别已开启：请将文字对准摄像头" : "拍照模式：对准文字后点击拍照");
        statusView.setTextColor(0xFF173FA8);
        statusView.setTextSize(14);
        panel.addView(statusView);

        ScrollView scroll = new ScrollView(this);
        resultView = new TextView(this);
        resultView.setText("译文将在这里显示");
        resultView.setTextColor(0xFF172033);
        resultView.setTextSize(16);
        resultView.setPadding(0, dp(8), 0, dp(8));
        scroll.addView(resultView);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, dp(125)));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button capture = new Button(this);
        capture.setText("拍照识别");
        capture.setAllCaps(false);
        capture.setOnClickListener(v -> takePhoto());
        buttons.addView(capture, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button back = new Button(this);
        back.setText("返回");
        back.setAllCaps(false);
        back.setOnClickListener(v -> finish());
        buttons.addView(back, new LinearLayout.LayoutParams(0, dp(48), 1));
        panel.addView(buttons);
        setContentView(root);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                cameraProvider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                if ("live".equals(mode)) analysis.setAnalyzer(cameraExecutor, this::analyzeFrame);
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis);
            } catch (Exception e) {
                Toast.makeText(this, "相机启动失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeFrame(ImageProxy proxy) {
        long now = System.currentTimeMillis();
        if (now - lastFrameTime < 2200 || !analyzing.compareAndSet(false, true)) {
            proxy.close();
            return;
        }
        lastFrameTime = now;
        recognizeProxy(proxy, true);
    }

    private void recognizeProxy(ImageProxy proxy, boolean live) {
        if (proxy.getImage() == null) {
            proxy.close();
            analyzing.set(false);
            return;
        }
        InputImage image = InputImage.fromMediaImage(proxy.getImage(), proxy.getImageInfo().getRotationDegrees());
        latinRecognizer.process(image)
            .addOnSuccessListener(latin -> chineseRecognizer.process(image)
                .addOnSuccessListener(chinese -> {
                    String text = combine(latin, chinese);
                    proxy.close();
                    analyzing.set(false);
                    if (!text.isEmpty()) dispatchTranslation(text, live);
                })
                .addOnFailureListener(e -> {
                    String text = latin.getText();
                    proxy.close();
                    analyzing.set(false);
                    if (!text.trim().isEmpty()) dispatchTranslation(text, live);
                }))
            .addOnFailureListener(e -> {
                proxy.close();
                analyzing.set(false);
            });
    }

    private String combine(Text a, Text b) {
        String one = a == null ? "" : a.getText().trim();
        String two = b == null ? "" : b.getText().trim();
        if (one.isEmpty()) return two;
        if (two.isEmpty() || two.equals(one)) return one;
        return one + "\n" + two;
    }

    private void dispatchTranslation(String source, boolean live) {
        if (translating.compareAndSet(false, true)) {
            runOnUiThread(() -> statusView.setText("已识别文字，正在翻译…"));
            Translator.translate(this, source, translated -> {
                translating.set(false);
                if (!isFinishing()) {
                    resultView.setText("识别原文：\n" + source + "\n\n中文译文：\n" + translated);
                    statusView.setText(live ? "实时翻译运行中" : "拍照翻译完成");
                }
            });
        }
    }

    private void takePhoto() {
        if (imageCapture == null) return;
        statusView.setText("正在拍照…");
        File photo = new File(getCacheDir(), "lingyi_capture_" + System.currentTimeMillis() + ".jpg");
        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(photo).build();
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(this), new ImageCapture.OnImageSavedCallback() {
            @Override public void onImageSaved(@NonNull ImageCapture.OutputFileResults output) {
                try {
                    InputImage image = InputImage.fromFilePath(CameraActivity.this, Uri.fromFile(photo));
                    statusView.setText("正在识别照片文字…");
                    latinRecognizer.process(image).addOnSuccessListener(latin ->
                        chineseRecognizer.process(image).addOnSuccessListener(chinese -> {
                            String source = combine(latin, chinese);
                            if (source.isEmpty()) {
                                statusView.setText("没有识别到文字，请调整角度和光线后重试");
                            } else {
                                resultView.setText("识别原文：\n" + source + "\n\n正在翻译…");
                                dispatchTranslation(source, false);
                            }
                            photo.delete();
                        }).addOnFailureListener(e -> {
                            String source = latin.getText();
                            if (source.trim().isEmpty()) statusView.setText("没有识别到文字");
                            else dispatchTranslation(source, false);
                            photo.delete();
                        })
                    ).addOnFailureListener(e -> {
                        statusView.setText("照片文字识别失败：" + e.getMessage());
                        photo.delete();
                    });
                } catch (Exception e) {
                    statusView.setText("读取照片失败：" + e.getMessage());
                    photo.delete();
                }
            }
            @Override public void onError(@NonNull ImageCaptureException e) {
                statusView.setText("拍照失败：" + e.getMessage());
            }
        });
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (cameraProvider != null) cameraProvider.unbindAll();
        cameraExecutor.shutdown();
        if (latinRecognizer != null) latinRecognizer.close();
        if (chineseRecognizer != null) chineseRecognizer.close();
    }
}
