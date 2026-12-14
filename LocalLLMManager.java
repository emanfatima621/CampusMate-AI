package com.example.campusmateai;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;

import com.google.mediapipe.tasks.genai.llminference.LlmInference;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

public class LocalLLMManager {

    private static LlmInference llmInference;
    private static String loadedModelPath = "";

    public interface StreamCallback {
        void onPartialResult(String partialText);
        void onComplete(String fullText);
        void onError(String error);
    }

    public static boolean isModelConfigured(Context context) {
        String path = getSavedModelPath(context);
        return path != null && new File(path).exists();
    }

    // Automatically finds an existing .task model in app storage or Downloads if not yet saved in prefs
    public static String getSavedModelPath(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("OfflineLLM", Context.MODE_PRIVATE);
        String saved = prefs.getString("model_path", null);
        if (saved != null && new File(saved).exists()) {
            return saved;
        }

        // 1. Check internal app files directory
        File internalFile = new File(context.getFilesDir(), "gemma_offline_model.task");
        if (internalFile.exists()) {
            prefs.edit().putString("model_path", internalFile.getAbsolutePath()).apply();
            return internalFile.getAbsolutePath();
        }

        // 2. Scan internal directory or Downloads folder for any .task model file
        File[] internalFiles = context.getFilesDir().listFiles();
        if (internalFiles != null) {
            for (File f : internalFiles) {
                if (f.getName().endsWith(".task")) {
                    prefs.edit().putString("model_path", f.getAbsolutePath()).apply();
                    return f.getAbsolutePath();
                }
            }
        }

        try {
            File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File[] downloadFiles = downloadsDir != null ? downloadsDir.listFiles() : null;
            if (downloadFiles != null) {
                for (File f : downloadFiles) {
                    if (f.getName().endsWith(".task")) {
                        prefs.edit().putString("model_path", f.getAbsolutePath()).apply();
                        return f.getAbsolutePath();
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        return null;
    }

    public static void preWarmInBackground(Context context) {
        new Thread(() -> {
            try {
                if (isModelConfigured(context)) {
                    ensureModelLoaded(context);
                }
            } catch (Throwable ignored) {
            }
        }).start();
    }

    private static synchronized void ensureModelLoaded(Context context) throws Exception {
        String modelPath = getSavedModelPath(context);
        if (modelPath == null || !new File(modelPath).exists()) {
            throw new Exception("NO_MODEL");
        }
        if (llmInference == null || !modelPath.equals(loadedModelPath)) {
            LlmInference.LlmInferenceOptions options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(modelPath)
                    .setMaxTokens(2048)
                    .build();
            llmInference = LlmInference.createFromOptions(context.getApplicationContext(), options);
            loadedModelPath = modelPath;
        }
    }

    public static void importModelFromUri(Context context, Uri uri, StreamCallback callback) {
        new Thread(() -> {
            try {
                File destFile = new File(context.getFilesDir(), "gemma_offline_model.task");
                try (InputStream is = context.getContentResolver().openInputStream(uri);
                     FileOutputStream fos = new FileOutputStream(destFile)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        fos.write(buffer, 0, read);
                    }
                }
                context.getSharedPreferences("OfflineLLM", Context.MODE_PRIVATE)
                        .edit()
                        .putString("model_path", destFile.getAbsolutePath())
                        .apply();
                llmInference = null;
                ensureModelLoaded(context);
                callback.onComplete("Offline AI Model ready!");
            } catch (Exception e) {
                callback.onError("Failed to import model: " + e.getMessage());
            }
        }).start();
    }

    public static void generateResponseStream(Context context, String prompt, StreamCallback callback) {
        new Thread(() -> {
            try {
                ensureModelLoaded(context);
                final StringBuilder accumulated = new StringBuilder();
                final AtomicBoolean finished = new AtomicBoolean(false);

                llmInference.generateResponseAsync(prompt, (partialResult, done) -> {
                    if (partialResult != null) {
                        accumulated.append(partialResult);
                        callback.onPartialResult(accumulated.toString());
                    }
                    if (done && finished.compareAndSet(false, true)) {
                        callback.onComplete(accumulated.toString());
                    }
                });
            } catch (Throwable t) {
                callback.onError(t.getMessage() != null ? t.getMessage() : "Offline model error");
            }
        }).start();
    }
}
