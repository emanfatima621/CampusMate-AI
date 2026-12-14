package com.example.campusmateai;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.FirebaseApp;
import com.google.firebase.ai.FirebaseAI;
import com.google.firebase.ai.GenerativeModel;
import com.google.firebase.ai.java.GenerativeModelFutures;
import com.google.firebase.ai.type.Content;
import com.google.firebase.ai.type.GenerateContentResponse;
import com.google.firebase.ai.type.GenerativeBackend;
import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import org.reactivestreams.Publisher;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import io.noties.markwon.Markwon;

public class AIAssistantActivity extends AppCompatActivity {

    private Spinner spinnerAiMode;
    private TextInputEditText etAiInput;
    private Button btnGenerateAi, btnSaveAiHistory, btnUploadFile, btnViewAiHistory, btnLoadOfflineModel;
    private ProgressBar aiProgressBar;
    private MaterialCardView cardAiOutput;
    private TextView tvAiOutput, tvSelectedFileName;

    private FirebaseFirestore db;
    private String uid;
    private String lastGeneratedResponse = "";
    private GenerativeModelFutures modelFutures;
    private Markwon markwon;

    private Uri selectedFileUri = null;
    private String selectedFileMimeType = null;
    private long lastUiUpdateMs = 0;

    private final ActivityResultLauncher<String> filePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedFileUri = uri;
                    selectedFileMimeType = getContentResolver().getType(uri);
                    String fileName = getFileName(uri);
                    tvSelectedFileName.setText("Attached: " + fileName);
                    tvSelectedFileName.setTextColor(0xFF059669);
                }
            });

    private final ActivityResultLauncher<String> modelPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    btnLoadOfflineModel.setEnabled(false);
                    btnLoadOfflineModel.setText("⏳ Importing Offline Model...");
                    LocalLLMManager.importModelFromUri(this, uri, new LocalLLMManager.StreamCallback() {
                        @Override
                        public void onPartialResult(String partialText) {
                        }

                        @Override
                        public void onComplete(String response) {
                            runOnUiThread(() -> {
                                btnLoadOfflineModel.setEnabled(true);
                                updateOfflineModelButtonStatus();
                                Toast.makeText(AIAssistantActivity.this, response, Toast.LENGTH_LONG).show();
                            });
                        }

                        @Override
                        public void onError(String error) {
                            runOnUiThread(() -> {
                                btnLoadOfflineModel.setEnabled(true);
                                updateOfflineModelButtonStatus();
                                Toast.makeText(AIAssistantActivity.this, error, Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai_assistant);
        NavigationHelper.setupBackButton(this);

        FirebaseApp.initializeApp(this);
        getSharedPreferences("com.google.firebase.appcheck.debug.store." + FirebaseApp.getInstance().getPersistenceKey(), MODE_PRIVATE)
                .edit()
                .putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", "c5519835-8576-464f-8e2e-0de8a716384c")
                .apply();
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance());

        db = FirebaseFirestore.getInstance();
        uid = FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;

        markwon = Markwon.create(this);

        spinnerAiMode = findViewById(R.id.spinnerAiMode);
        etAiInput = findViewById(R.id.etAiInput);
        btnGenerateAi = findViewById(R.id.btnGenerateAi);
        btnSaveAiHistory = findViewById(R.id.btnSaveAiHistory);
        btnViewAiHistory = findViewById(R.id.btnViewAiHistory);
        btnUploadFile = findViewById(R.id.btnUploadFile);
        btnLoadOfflineModel = findViewById(R.id.btnLoadOfflineModel);
        aiProgressBar = findViewById(R.id.aiProgressBar);
        cardAiOutput = findViewById(R.id.cardAiOutput);
        tvAiOutput = findViewById(R.id.tvAiOutput);
        tvSelectedFileName = findViewById(R.id.tvSelectedFileName);

        updateOfflineModelButtonStatus();
        btnLoadOfflineModel.setOnClickListener(v -> {
            if (LocalLLMManager.isModelConfigured(this)) {
                new AlertDialog.Builder(this)
                        .setTitle("Offline AI Mode")
                        .setMessage("Choose how offline queries should run:")
                        .setPositiveButton("⚡ Fast Instant Engine (0.1s)", (d, w) -> {
                            getSharedPreferences("OfflineLLM", MODE_PRIVATE).edit().clear().apply();
                            updateOfflineModelButtonStatus();
                            Toast.makeText(this, "Switched to Instant Offline Engine!", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Load Different .task File", (d, w) -> modelPickerLauncher.launch("*/*"))
                        .show();
            } else {
                modelPickerLauncher.launch("*/*");
            }
        });

        String[] modes = {
                "Ask Anything (Open AI Chat)",
                "Summarize Notes / Document",
                "Explain Concept Simply",
                "Generate Practice MCQs",
                "Create Exam Study Plan"
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, modes);
        spinnerAiMode.setAdapter(adapter);

        GenerativeModel ai = FirebaseAI.getInstance(GenerativeBackend.googleAI())
                .generativeModel("gemini-3.5-flash-lite");
        modelFutures = GenerativeModelFutures.from(ai);

        btnUploadFile.setOnClickListener(v -> filePickerLauncher.launch("*/*"));
        btnGenerateAi.setOnClickListener(v -> generateStudyResponse());
        btnSaveAiHistory.setOnClickListener(v -> saveToHistory());
        btnViewAiHistory.setOnClickListener(v ->
                startActivity(new Intent(this, AIHistoryActivity.class)));

        String autoPrompt = getIntent().getStringExtra("AUTO_PLAN_PROMPT");
        if (!TextUtils.isEmpty(autoPrompt)) {
            spinnerAiMode.setSelection(4);
            etAiInput.setText(autoPrompt);
            generateStudyResponse();
        }
    }

    private void updateOfflineModelButtonStatus() {
        if (LocalLLMManager.isModelConfigured(this)) {
            btnLoadOfflineModel.setText("✅ Offline AI: Neural Model (Tap to Switch)");
            btnLoadOfflineModel.setTextColor(0xFF059669);
        } else {
            btnLoadOfflineModel.setText("⚡ Offline AI: Instant Mode (Tap to Load .task)");
            btnLoadOfflineModel.setTextColor(0xFF5B21B6);
        }
    }
    private boolean isInternetAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return nc != null && (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
    }

    private void generateStudyResponse() {
        String userText = etAiInput.getText() != null ? etAiInput.getText().toString().trim() : "";

        if (TextUtils.isEmpty(userText) && selectedFileUri == null) {
            etAiInput.setError("Please enter a prompt or attach a file");
            return;
        }

        String mode = spinnerAiMode.getSelectedItem().toString();
        String instructionPrefix;
        if (mode.startsWith("Ask Anything")) {
            instructionPrefix = "";
        } else if (mode.startsWith("Summarize")) {
            instructionPrefix = "Summarize clearly in structured bullet points:\n\n";
        } else if (mode.startsWith("Explain")) {
            instructionPrefix = "Explain clearly with examples:\n\n";
        } else if (mode.startsWith("Generate")) {
            instructionPrefix = "Generate multiple-choice questions (A, B, C, D + answer key at the end) matching the exact count requested:\n\n";
        } else {
            instructionPrefix = "Create a realistic daily study schedule for:\n\n";
        }

        if (!isInternetAvailable()) {
            runOfflineStudyAssistant(mode, instructionPrefix, userText);
            return;
        }

        aiProgressBar.setVisibility(View.VISIBLE);
        btnGenerateAi.setEnabled(false);
        cardAiOutput.setVisibility(View.VISIBLE);
        tvAiOutput.setText("Generating response...");
        lastGeneratedResponse = "";
        lastUiUpdateMs = 0;

        try {
            Content.Builder contentBuilder = new Content.Builder();
            String finalPrompt = instructionPrefix + userText;
            if (!TextUtils.isEmpty(finalPrompt.trim())) {
                contentBuilder.addText(finalPrompt);
            } else {
                contentBuilder.addText("Analyze and summarize this attached document clearly.");
            }

            if (selectedFileUri != null) {
                byte[] fileBytes = readBytesFromUri(selectedFileUri);
                String mime = selectedFileMimeType != null ? selectedFileMimeType : "application/pdf";
                contentBuilder.addInlineData(fileBytes, mime);
            }

            Content prompt = contentBuilder.build();
            Publisher<GenerateContentResponse> streamingResponse = modelFutures.generateContentStream(prompt);
            final StringBuilder fullResponseBuilder = new StringBuilder();

            streamingResponse.subscribe(new Subscriber<GenerateContentResponse>() {
                @Override
                public void onSubscribe(Subscription s) {
                    s.request(Long.MAX_VALUE);
                }

                @Override
                public void onNext(GenerateContentResponse response) {
                    String chunk = response.getText();
                    if (chunk != null) {
                        fullResponseBuilder.append(chunk);
                        lastGeneratedResponse = cleanFormatting(fullResponseBuilder.toString());
                        long now = System.currentTimeMillis();
                        if (now - lastUiUpdateMs > 120) {
                            lastUiUpdateMs = now;
                            runOnUiThread(() -> tvAiOutput.setText(lastGeneratedResponse));
                        }
                    }
                }

                @Override
                public void onError(Throwable t) {
                    runOnUiThread(() -> {
                        aiProgressBar.setVisibility(View.GONE);
                        btnGenerateAi.setEnabled(true);
                        if (!isInternetAvailable()) {
                            runOfflineStudyAssistant(mode, instructionPrefix, userText);
                        } else {
                            tvAiOutput.setText("⚠️ Gemini Error: " + t.getMessage());
                        }
                    });
                }

                @Override
                public void onComplete() {
                    runOnUiThread(() -> {
                        aiProgressBar.setVisibility(View.GONE);
                        btnGenerateAi.setEnabled(true);
                        if (!lastGeneratedResponse.isEmpty()) {
                            markwon.setMarkdown(tvAiOutput, lastGeneratedResponse);
                        }
                    });
                }
            });

        } catch (Exception e) {
            aiProgressBar.setVisibility(View.GONE);
            btnGenerateAi.setEnabled(true);
            tvAiOutput.setText("⚠️ Error: " + e.getMessage());
        }
    }
    private void runOfflineStudyAssistant(String mode, String instructionPrefix, String userText) {
        cardAiOutput.setVisibility(View.VISIBLE);
        aiProgressBar.setVisibility(View.VISIBLE);
        btnGenerateAi.setEnabled(false);
        lastUiUpdateMs = 0;

        if (LocalLLMManager.isModelConfigured(this)) {
            tvAiOutput.setText("🧠 Thinking offline...");
            new Thread(() -> {
                String docText = selectedFileUri != null
                        ? OfflineStudyEngine.extractPdfOrTextPublic(this, selectedFileUri, selectedFileMimeType)
                        : "";

                if (selectedFileUri != null && TextUtils.isEmpty(docText.trim())) {
                    runOnUiThread(() -> {
                        aiProgressBar.setVisibility(View.GONE);
                        btnGenerateAi.setEnabled(true);
                        lastGeneratedResponse = "### 📴 Scanned / Image PDF Detected\n\n"
                                + "This PDF contains **scanned images** rather than selectable text, so the offline model cannot read its pages.\n\n"
                                + "**How to use this file:**\n"
                                + "* Turn on internet so **Cloud Gemini Vision** can read scanned pages and images.\n"
                                + "* Or attach a **text-based PDF** or paste notes directly in the text box!";
                        markwon.setMarkdown(tvAiOutput, lastGeneratedResponse);
                    });
                    return;
                }

                String fullPrompt = instructionPrefix + (!TextUtils.isEmpty(docText)
                        ? "Based ONLY on this document text:\n" + docText.substring(0, Math.min(docText.length(), 1200)) + "\n\nRequest: " + userText
                        : userText);

                LocalLLMManager.generateResponseStream(this, fullPrompt, new LocalLLMManager.StreamCallback() {
                    @Override
                    public void onPartialResult(String partialText) {
                        long now = System.currentTimeMillis();
                        if (now - lastUiUpdateMs > 120) {
                            lastUiUpdateMs = now;
                            runOnUiThread(() -> {
                                lastGeneratedResponse = "🧠 Offline On-Device AI:\n\n" + cleanFormatting(partialText);
                                tvAiOutput.setText(lastGeneratedResponse);
                            });
                        }
                    }

                    @Override
                    public void onComplete(String fullText) {
                        runOnUiThread(() -> {
                            aiProgressBar.setVisibility(View.GONE);
                            btnGenerateAi.setEnabled(true);
                            lastGeneratedResponse = "### 🧠 Offline On-Device AI Response\n\n" + cleanFormatting(fullText);
                            markwon.setMarkdown(tvAiOutput, lastGeneratedResponse);
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> {
                            aiProgressBar.setVisibility(View.GONE);
                            btnGenerateAi.setEnabled(true);
                            tvAiOutput.setText("⚠️ Offline Model Error: " + error);
                        });
                    }
                });
            }).start();
        } else {
            tvAiOutput.setText("Analyzing offline...");
            OfflineStudyEngine.generate(this, uid, mode, userText, selectedFileUri, selectedFileMimeType, result ->
                    runOnUiThread(() -> {
                        aiProgressBar.setVisibility(View.GONE);
                        btnGenerateAi.setEnabled(true);
                        lastGeneratedResponse = result;
                        markwon.setMarkdown(tvAiOutput, lastGeneratedResponse);
                    })
            );
        }
    }

    private String cleanFormatting(String raw) {
        if (raw == null) return "";
        return raw.replace("$$", "").replace("$", "").replace("\\(", "").replace("\\)", "")
                .replace("\\[", "").replace("\\]", "").replace("\\", "");
    }

    private byte[] readBytesFromUri(Uri uri) throws Exception {
        try (InputStream is = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] data = new byte[4096];
            int nRead;
            while ((nRead = is.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, nRead);
            }
            return buffer.toByteArray();
        }
    }

    private String getFileName(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) result = cursor.getString(idx);
                }
            }
        }
        if (result == null && uri.getPath() != null) {
            int cut = uri.getPath().lastIndexOf('/');
            if (cut != -1) result = uri.getPath().substring(cut + 1);
        }
        return result != null ? result : "Attached_Document.pdf";
    }

    private void saveToHistory() {
        if (uid == null || TextUtils.isEmpty(lastGeneratedResponse)) return;

        String promptText = etAiInput.getText() != null ? etAiInput.getText().toString().trim() : "";
        if (TextUtils.isEmpty(promptText) && selectedFileUri != null) {
            promptText = "File: " + getFileName(selectedFileUri);
        }

        Map<String, Object> history = new HashMap<>();
        history.put("mode", spinnerAiMode.getSelectedItem().toString());
        history.put("prompt", promptText);
        history.put("response", lastGeneratedResponse);
        history.put("timestamp", System.currentTimeMillis());

        db.collection("Users").document(uid).collection("AIHistory").add(history);
        Toast.makeText(this, "Saved to Study History!", Toast.LENGTH_SHORT).show();
    }
}
