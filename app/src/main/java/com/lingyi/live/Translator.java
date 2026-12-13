package com.lingyi.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Translator {
    public interface Callback { void onResult(String text); }
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Translator() {}

    public static void translate(Context context, String source, Callback callback) {
        SharedPreferences prefs = context.getSharedPreferences("lingyi_settings", Context.MODE_PRIVATE);
        String key = prefs.getString("deepseek_key", "");
        if (key == null || key.trim().isEmpty()) {
            MAIN.post(() -> callback.onResult("请先返回首页设置 DeepSeek API Key。"));
            return;
        }
        EXECUTOR.execute(() -> {
            String result;
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://api.deepseek.com/chat/completions");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("Authorization", "Bearer " + key.trim());

                JSONObject body = new JSONObject();
                body.put("model", "deepseek-chat");
                body.put("temperature", 0.1);
                JSONArray messages = new JSONArray();
                JSONObject system = new JSONObject();
                system.put("role", "system");
                system.put("content", "你是专业翻译。将用户提供的识别文本准确翻译为简体中文，只输出译文；保留数字、专有名词和原有段落。");
                messages.put(system);
                JSONObject user = new JSONObject();
                user.put("role", "user");
                user.put("content", source);
                messages.put(user);
                body.put("messages", messages);
                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) { os.write(data); }

                int code = conn.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
                StringBuilder response = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) response.append(line);
                }
                JSONObject json = new JSONObject(response.toString());
                if (code >= 200 && code < 300) {
                    result = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
                } else {
                    String message = json.optJSONObject("error") != null ? json.getJSONObject("error").optString("message", "请求失败") : "HTTP " + code;
                    result = "翻译服务错误：" + message;
                }
            } catch (Exception e) {
                result = "翻译失败：" + e.getMessage();
            } finally {
                if (conn != null) conn.disconnect();
            }
            final String output = result;
            MAIN.post(() -> callback.onResult(output));
        });
    }
}
