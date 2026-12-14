package com.example.campusmateai;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class FocusTimerActivity extends AppCompatActivity {

    private static final long STUDY_DURATION_MS = 25 * 60 * 1000L;
    private static final long BREAK_DURATION_MS = 5 * 60 * 1000L;

    private TextView tvTodayStudyStats, tvTimerCountdown, tvTimerStatus;
    private CircularProgressIndicator timerIndicator;
    private Button btnModeStudy, btnModeBreak, btnStartPauseTimer, btnResetTimer;

    private CountDownTimer countDownTimer;
    private boolean isRunning = false;
    private boolean isStudyMode = true;
    private long totalDurationMs = STUDY_DURATION_MS;
    private long timeLeftMs = STUDY_DURATION_MS;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_focus_timer);
        NavigationHelper.setupBackButton(this);

        tvTodayStudyStats = findViewById(R.id.tvTodayStudyStats);
        tvTimerCountdown = findViewById(R.id.tvTimerCountdown);
        tvTimerStatus = findViewById(R.id.tvTimerStatus);
        timerIndicator = findViewById(R.id.timerIndicator);

        btnModeStudy = findViewById(R.id.btnModeStudy);
        btnModeBreak = findViewById(R.id.btnModeBreak);
        btnStartPauseTimer = findViewById(R.id.btnStartPauseTimer);
        btnResetTimer = findViewById(R.id.btnResetTimer);

        updateStatsDisplay();
        updateTimerUI();

        btnModeStudy.setOnClickListener(v -> switchMode(true));
        btnModeBreak.setOnClickListener(v -> switchMode(false));

        btnStartPauseTimer.setOnClickListener(v -> {
            if (isRunning) {
                pauseTimer();
            } else {
                startTimer();
            }
        });

        btnResetTimer.setOnClickListener(v -> resetTimer());
    }

    private void switchMode(boolean study) {
        pauseTimer();
        isStudyMode = study;
        totalDurationMs = study ? STUDY_DURATION_MS : BREAK_DURATION_MS;
        timeLeftMs = totalDurationMs;

        if (study) {
            btnModeStudy.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2563EB));
            btnModeStudy.setTextColor(0xFFFFFFFF);
            btnModeBreak.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
            btnModeBreak.setTextColor(0xFF0F172A);
            timerIndicator.setIndicatorColor(0xFF2563EB);
            tvTimerStatus.setText("Deep Focus Session");
        } else {
            btnModeBreak.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF059669));
            btnModeBreak.setTextColor(0xFFFFFFFF);
            btnModeStudy.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
            btnModeStudy.setTextColor(0xFF0F172A);
            timerIndicator.setIndicatorColor(0xFF059669);
            tvTimerStatus.setText("Short Recharge Break");
        }
        updateTimerUI();
    }

    private void startTimer() {
        countDownTimer = new CountDownTimer(timeLeftMs, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                timeLeftMs = millisUntilFinished;
                updateTimerUI();
            }

            @Override
            public void onFinish() {
                isRunning = false;
                btnStartPauseTimer.setText("▶ Start Focus");
                if (isStudyMode) {
                    addStudyMinutes(25);
                    Toast.makeText(FocusTimerActivity.this, "🎉 +25 Study Minutes Logged!", Toast.LENGTH_LONG).show();
                    switchMode(false);
                } else {
                    Toast.makeText(FocusTimerActivity.this, "Break over! Ready to study again.", Toast.LENGTH_SHORT).show();
                    switchMode(true);
                }
            }
        }.start();

        isRunning = true;
        btnStartPauseTimer.setText("⏸ Pause");
    }

    private void pauseTimer() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        isRunning = false;
        btnStartPauseTimer.setText("▶ Resume");
    }

    private void resetTimer() {
        pauseTimer();
        timeLeftMs = totalDurationMs;
        btnStartPauseTimer.setText("▶ Start Focus");
        updateTimerUI();
    }

    private void updateTimerUI() {
        int minutes = (int) (timeLeftMs / 1000) / 60;
        int seconds = (int) (timeLeftMs / 1000) % 60;
        tvTimerCountdown.setText(String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds));

        int progress = (int) ((timeLeftMs * 100) / totalDurationMs);
        timerIndicator.setProgress(progress);
    }

    private void addStudyMinutes(int mins) {
        String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(new Date());
        SharedPreferences prefs = getSharedPreferences("StudyStats", MODE_PRIVATE);
        int current = prefs.getInt(todayKey, 0);
        prefs.edit().putInt(todayKey, current + mins).apply();
        updateStatsDisplay();
    }

    private void updateStatsDisplay() {
        String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(new Date());
        int mins = getSharedPreferences("StudyStats", MODE_PRIVATE).getInt(todayKey, 0);
        tvTodayStudyStats.setText("🔥 Studied Today: " + mins + " mins");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
    }
}
