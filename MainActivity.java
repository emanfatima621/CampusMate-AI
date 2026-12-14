package com.example.campusmateai;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private TextView tvWelcomeName, tvUserSemester, tvPendingCount, tvTodayClassesCount, tvTodayLabel, tvProgressText;
    private ProgressBar progressAssignments;
    private Button btnLogout, btnOpenAI, btnAutoStudyPlan;
    private MaterialCardView cardAssignments, cardTimetable, cardMaterials, cardAiHistory;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private String currentName = "Student";
    private String currentSemester = "University Student";

    private final List<String> pendingTasksSummary = new ArrayList<>();
    private final List<String> todayClassesSummary = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        tvWelcomeName = findViewById(R.id.tvWelcomeName);
        tvUserSemester = findViewById(R.id.tvUserSemester);
        tvPendingCount = findViewById(R.id.tvPendingCount);
        tvTodayClassesCount = findViewById(R.id.tvTodayClassesCount);
        tvTodayLabel = findViewById(R.id.tvTodayLabel);
        tvProgressText = findViewById(R.id.tvProgressText);
        progressAssignments = findViewById(R.id.progressAssignments);

        btnLogout = findViewById(R.id.btnLogout);
        btnOpenAI = findViewById(R.id.btnOpenAI);
        btnAutoStudyPlan = findViewById(R.id.btnAutoStudyPlan);

        cardAssignments = findViewById(R.id.cardAssignments);
        cardTimetable = findViewById(R.id.cardTimetable);
        cardMaterials = findViewById(R.id.cardMaterials);
        cardAiHistory = findViewById(R.id.cardAiHistory);

        tvUserSemester.setOnClickListener(v -> showEditProfileDialog());
        tvProgressText.setOnClickListener(v -> startActivity(new Intent(this, FocusTimerActivity.class)));
        progressAssignments.setOnClickListener(v -> startActivity(new Intent(this, FocusTimerActivity.class)));

        btnOpenAI.setOnClickListener(v -> startActivity(new Intent(this, AIAssistantActivity.class)));
        btnAutoStudyPlan.setOnClickListener(v -> launchAutoStudyPlanner());

        cardAssignments.setOnClickListener(v -> startActivity(new Intent(this, AssignmentsActivity.class)));
        cardTimetable.setOnClickListener(v -> startActivity(new Intent(this, TimetableActivity.class)));
        cardMaterials.setOnClickListener(v -> startActivity(new Intent(this, MaterialsActivity.class)));
        cardAiHistory.setOnClickListener(v -> startActivity(new Intent(this, AIHistoryActivity.class)));

        findViewById(R.id.navTasks).setOnClickListener(v -> startActivity(new Intent(this, AssignmentsActivity.class)));
        findViewById(R.id.navCenterAi).setOnClickListener(v -> startActivity(new Intent(this, AIAssistantActivity.class)));
        findViewById(R.id.navSchedule).setOnClickListener(v -> startActivity(new Intent(this, TimetableActivity.class)));
        findViewById(R.id.navVault).setOnClickListener(v -> startActivity(new Intent(this, MaterialsActivity.class)));

        btnLogout.setOnClickListener(v -> showProfileAccountSheet());
    }
    @Override
    protected void onResume() {
        super.onResume();
        loadUserProfile();
        loadDashboardStats();
    }

    private void launchAutoStudyPlanner() {
        StringBuilder autoPrompt = new StringBuilder();
        autoPrompt.append("I am a ").append(currentSemester).append(" student. ");

        if (todayClassesSummary.isEmpty()) {
            autoPrompt.append("I have no classes scheduled today. ");
        } else {
            autoPrompt.append("My classes today are: ").append(TextUtils.join(", ", todayClassesSummary)).append(". ");
        }

        if (pendingTasksSummary.isEmpty()) {
            autoPrompt.append("I have no pending assignments right now, so suggest a productive revision and skill-building schedule for today.");
        } else {
            autoPrompt.append("My pending assignments are: ").append(TextUtils.join("; ", pendingTasksSummary))
                    .append(". Create an hour-by-hour study schedule around my classes to finish these before their deadlines.");
        }

        Intent intent = new Intent(this, AIAssistantActivity.class);
        intent.putExtra("AUTO_PLAN_PROMPT", autoPrompt.toString());
        startActivity(intent);
    }

    private void loadUserProfile() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) return;

        db.collection("Users").document(currentUser.getUid()).get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        String name = documentSnapshot.getString("fullName");
                        String semester = documentSnapshot.getString("semester");
                        if (!TextUtils.isEmpty(name)) currentName = name;
                        if (!TextUtils.isEmpty(semester)) currentSemester = semester;
                        tvWelcomeName.setText("Welcome, " + currentName + "!");
                        tvUserSemester.setText(currentSemester + "  ✎");
                    } else {
                        tvWelcomeName.setText("Welcome, Student!");
                        tvUserSemester.setText("Tap to set your semester ✎");
                    }
                });
    }

    private void loadDashboardStats() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) return;
        String uid = currentUser.getUid();

        String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(new Date());
        int focusedMins = getSharedPreferences("StudyStats", MODE_PRIVATE).getInt(todayKey, 0);

        db.collection("Users").document(uid).collection("Assignments")
                .get()
                .addOnSuccessListener(snapshots -> {
                    int total = 0;
                    int completed = 0;
                    int pending = 0;
                    pendingTasksSummary.clear();

                    for (DocumentSnapshot doc : snapshots) {
                        total++;
                        Boolean done = doc.getBoolean("completed");
                        String title = doc.getString("title");
                        String subject = doc.getString("subject");
                        String due = doc.getString("dueDate");

                        if (done != null && done) {
                            completed++;
                        } else {
                            pending++;
                            pendingTasksSummary.add(title + " (" + subject + ", due " + due + ")");
                        }
                    }

                    tvPendingCount.setText(String.valueOf(pending));
                    int percent = total > 0 ? (completed * 100 / total) : 0;
                    progressAssignments.setProgress(percent);
                    tvProgressText.setText("Tasks: " + percent + "% (" + completed + "/" + total + ")  •  ⏱️ Focus: " + focusedMins + "m (Tap)");
                });

        String todayDay = new SimpleDateFormat("EEEE", Locale.ENGLISH).format(new Date());
        tvTodayLabel.setText(todayDay + "'s Classes");

        db.collection("Users").document(uid).collection("Timetable")
                .get()
                .addOnSuccessListener(snapshots -> {
                    int todayCount = 0;
                    todayClassesSummary.clear();

                    for (DocumentSnapshot doc : snapshots) {
                        String day = doc.getString("day");
                        if (day != null && day.equalsIgnoreCase(todayDay)) {
                            todayCount++;
                            String sub = doc.getString("subject");
                            String time = doc.getString("time");
                            todayClassesSummary.add(sub + " at " + time);
                        }
                    }
                    tvTodayClassesCount.setText(String.valueOf(todayCount));
                });
    }
    private void showProfileAccountSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(56, 48, 56, 56);
        root.setBackgroundColor(0xFFFFFFFF);

        FirebaseUser user = mAuth.getCurrentUser();
        String email = (user != null && user.getEmail() != null) ? user.getEmail() : "student@campusmate.ai";

        TextView tvAvatar = new TextView(this);
        String initial = currentName.isEmpty() ? "S" : currentName.substring(0, 1).toUpperCase();
        tvAvatar.setText(initial);
        tvAvatar.setTextSize(26f);
        tvAvatar.setTextColor(0xFFFFFFFF);
        tvAvatar.getPaint().setFakeBoldText(true);
        tvAvatar.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFF1E3A8A);
        tvAvatar.setBackground(circle);
        LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(150, 150);
        avatarLp.gravity = Gravity.CENTER_HORIZONTAL;
        tvAvatar.setLayoutParams(avatarLp);
        root.addView(tvAvatar);

        TextView tvName = new TextView(this);
        tvName.setText(currentName);
        tvName.setTextSize(20f);
        tvName.setTextColor(0xFF0F172A);
        tvName.getPaint().setFakeBoldText(true);
        tvName.setGravity(Gravity.CENTER);
        tvName.setPadding(0, 24, 0, 4);
        root.addView(tvName);

        TextView tvDetails = new TextView(this);
        tvDetails.setText(email + "\n" + currentSemester);
        tvDetails.setTextSize(13f);
        tvDetails.setTextColor(0xFF64748B);
        tvDetails.setGravity(Gravity.CENTER);
        tvDetails.setPadding(0, 0, 0, 36);
        root.addView(tvDetails);

        MaterialButton btnEdit = new MaterialButton(this);
        btnEdit.setText("✏️  Edit Student Profile");
        btnEdit.setAllCaps(false);
        btnEdit.setCornerRadius(28);
        btnEdit.setBackgroundTintList(ColorStateList.valueOf(0xFF2563EB));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 136);
        btnEdit.setLayoutParams(btnLp);
        btnEdit.setOnClickListener(v -> {
            sheet.dismiss();
            showEditProfileDialog();
        });
        root.addView(btnEdit);

        MaterialButton btnTimer = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnTimer.setText("⏱️  Open Pomodoro Focus Timer");
        btnTimer.setAllCaps(false);
        btnTimer.setCornerRadius(28);
        btnTimer.setTextColor(0xFF0F172A);
        LinearLayout.LayoutParams timerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 136);
        timerLp.topMargin = 20;
        btnTimer.setLayoutParams(timerLp);
        btnTimer.setOnClickListener(v -> {
            sheet.dismiss();
            startActivity(new Intent(this, FocusTimerActivity.class));
        });
        root.addView(btnTimer);

        MaterialButton btnSignOut = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnSignOut.setText("🚪  Sign Out of Account");
        btnSignOut.setAllCaps(false);
        btnSignOut.setCornerRadius(28);
        btnSignOut.setTextColor(0xFFDC2626);
        btnSignOut.setStrokeColor(ColorStateList.valueOf(0xFFFCA5A5));
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 136);
        outLp.topMargin = 20;
        btnSignOut.setLayoutParams(outLp);
        btnSignOut.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Sign Out")
                    .setMessage("Are you sure you want to sign out of CampusMate AI?")
                    .setPositiveButton("Yes, Sign Out", (dialog, which) -> {
                        sheet.dismiss();
                        mAuth.signOut();
                        GoogleSignIn.getClient(this,
                                new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()).signOut();
                        Intent intent = new Intent(MainActivity.this, LoginActivity.class);
                        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                        finish();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        root.addView(btnSignOut);

        sheet.setContentView(root);
        sheet.show();
    }

    private void showEditProfileDialog() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 30, 50, 10);

        EditText etName = new EditText(this);
        etName.setHint("Full Name");
        etName.setText(currentName);
        layout.addView(etName);

        EditText etSem = new EditText(this);
        etSem.setHint("Semester / Section (e.g. BSCS 6th)");
        etSem.setText(currentSemester);
        layout.addView(etSem);

        new AlertDialog.Builder(this)
                .setTitle("Edit Student Profile")
                .setView(layout)
                .setPositiveButton("Save", (dialog, which) -> {
                    String newName = etName.getText().toString().trim();
                    String newSem = etSem.getText().toString().trim();
                    if (!newName.isEmpty() && !newSem.isEmpty()) {
                        Map<String, Object> updates = new HashMap<>();
                        updates.put("fullName", newName);
                        updates.put("semester", newSem);
                        db.collection("Users").document(currentUser.getUid())
                                .update(updates)
                                .addOnSuccessListener(unused -> {
                                    loadUserProfile();
                                    Toast.makeText(this, "Profile updated!", Toast.LENGTH_SHORT).show();
                                });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
