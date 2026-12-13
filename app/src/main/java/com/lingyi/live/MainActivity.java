package com.lingyi.live;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity {
    private static final int CAMERA_PERMISSION = 41;
    private String pendingMode = "live";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showHome();
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

    private void showHome() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(32), dp(24), dp(24));
        root.setBackgroundColor(0xFFF4F7FC);

        TextView title = new TextView(this);
        title.setText("灵译 Live 2.0");
        title.setTextSize(30);
        title.setTextColor(0xFF173FA8);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, dp(70)));

        TextView subtitle = new TextView(this);
        subtitle.setText("摄像头实时翻译 · 拍照翻译");
        subtitle.setTextSize(16);
        subtitle.setTextColor(0xFF53627A);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(52)));

        Button live = makeButton("实时摄像头翻译");
        live.setOnClickListener(v -> requestCamera("live"));
        root.addView(live, buttonParams());

        Button photo = makeButton("拍照翻译");
        photo.setOnClickListener(v -> requestCamera("photo"));
        root.addView(photo, buttonParams());

        Button key = makeButton("设置 DeepSeek API Key");
        key.setOnClickListener(v -> showApiKeyDialog());
        root.addView(key, buttonParams());

        TextView note = new TextView(this);
        note.setText("首次使用需允许相机权限。API Key 仅保存在本机应用私有存储中。当前 OCR 主要识别拉丁字母及中文，翻译需要网络连接。");
        note.setTextSize(13);
        note.setTextColor(0xFF68758A);
        note.setPadding(0, dp(24), 0, 0);
        root.addView(note, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        return b;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(58));
        p.topMargin = dp(14);
        return p;
    }

    private void requestCamera(String mode) {
        pendingMode = mode;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION);
        }
    }

    private void openCamera() {
        Intent i = new Intent(this, CameraActivity.class);
        i.putExtra("mode", pendingMode);
        startActivity(i);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) openCamera();
            else Toast.makeText(this, "需要相机权限才能使用摄像头翻译", Toast.LENGTH_LONG).show();
        }
    }

    private void showApiKeyDialog() {
        SharedPreferences prefs = getSharedPreferences("lingyi_settings", MODE_PRIVATE);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("粘贴 DeepSeek API Key");
        input.setText(prefs.getString("deepseek_key", ""));
        new AlertDialog.Builder(this)
            .setTitle("设置 DeepSeek API Key")
            .setMessage("密钥只保存在本机，不会写入 GitHub 源码。")
            .setView(input)
            .setPositiveButton("保存", (d, w) -> {
                String value = input.getText().toString().trim();
                prefs.edit().putString("deepseek_key", value).apply();
                Toast.makeText(this, value.isEmpty() ? "已清空密钥" : "密钥已保存在本机", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("取消", null).show();
    }
}
