package com.example.campusmateai;

import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class TimetableActivity extends AppCompatActivity {

    private TextInputEditText etSearchTimetable;
    private ExtendedFloatingActionButton fabAddClass;
    private RecyclerView rvTimetable;

    private FirebaseFirestore db;
    private String uid;

    private final List<Map<String, Object>> allClasses = new ArrayList<>();
    private final List<Map<String, Object>> filteredClasses = new ArrayList<>();
    private TimetableAdapter adapter;

    private static final List<String> DAYS = Arrays.asList(
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_timetable);
        NavigationHelper.setupBackButton(this);

        db = FirebaseFirestore.getInstance();
        uid = FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;

        etSearchTimetable = findViewById(R.id.etSearchTimetable);
        fabAddClass = findViewById(R.id.fabAddClass);
        rvTimetable = findViewById(R.id.rvTimetable);

        rvTimetable.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TimetableAdapter();
        rvTimetable.setAdapter(adapter);

        fabAddClass.setOnClickListener(v -> showClassBottomSheet(null, "Monday", "", "", ""));

        etSearchTimetable.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterClasses(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        loadTimetableInstant();
    }

    private void showClassBottomSheet(String editId, String existingDay, String existingSubject, String existingTime, String existingRoom) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 48, 52, 52);

        TextView heading = new TextView(this);
        heading.setText(editId == null ? "🗓️ Add Scheduled Class" : "✏️ Edit Class");
        heading.setTextSize(20f);
        heading.setTextColor(0xFF0F172A);
        heading.getPaint().setFakeBoldText(true);
        heading.setPadding(0, 0, 0, 24);
        root.addView(heading);

        Spinner spinnerDay = new Spinner(this);
        ArrayAdapter<String> dayAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, DAYS);
        spinnerDay.setAdapter(dayAdapter);
        int dayIdx = DAYS.indexOf(existingDay);
        if (dayIdx >= 0) spinnerDay.setSelection(dayIdx);
        root.addView(spinnerDay);

        TextInputLayout tilSubject = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        tilSubject.setHint("Course / Subject (e.g. Database Systems)");
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpSub.topMargin = 20;
        tilSubject.setLayoutParams(lpSub);
        TextInputEditText etSubject = new TextInputEditText(tilSubject.getContext());
        etSubject.setText(existingSubject);
        tilSubject.addView(etSubject);
        root.addView(tilSubject);

        TextInputLayout tilTime = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        tilTime.setHint("Class Time (Tap to pick time)");
        LinearLayout.LayoutParams lpTime = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpTime.topMargin = 20;
        tilTime.setLayoutParams(lpTime);
        TextInputEditText etTime = new TextInputEditText(tilTime.getContext());
        etTime.setText(existingTime);
        etTime.setFocusable(false);
        etTime.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            new TimePickerDialog(this, (view, h, m) -> {
                String amPm = h >= 12 ? "PM" : "AM";
                int hour12 = h % 12 == 0 ? 12 : h % 12;
                etTime.setText(String.format(Locale.ENGLISH, "%02d:%02d %s", hour12, m, amPm));
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show();
        });
        tilTime.addView(etTime);
        root.addView(tilTime);

        TextInputLayout tilRoom = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        tilRoom.setHint("Room / Lab (e.g. Lab 3 / Room 204)");
        LinearLayout.LayoutParams lpRoom = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpRoom.topMargin = 20;
        tilRoom.setLayoutParams(lpRoom);
        TextInputEditText etRoom = new TextInputEditText(tilRoom.getContext());
        etRoom.setText(existingRoom);
        tilRoom.addView(etRoom);
        root.addView(tilRoom);

        MaterialButton btnSave = new MaterialButton(this);
        LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 140);
        lpBtn.topMargin = 32;
        btnSave.setLayoutParams(lpBtn);
        btnSave.setText(editId == null ? "Save Class" : "Update Class");
        btnSave.setAllCaps(false);
        btnSave.setCornerRadius(28);
        btnSave.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF0F766E));
        btnSave.setOnClickListener(v -> {
            String day = spinnerDay.getSelectedItem().toString();
            String subject = etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
            String time = etTime.getText() != null ? etTime.getText().toString().trim() : "";
            String room = etRoom.getText() != null ? etRoom.getText().toString().trim() : "";

            if (TextUtils.isEmpty(subject)) {
                tilSubject.setError("Enter subject name");
                return;
            }
            if (TextUtils.isEmpty(time)) {
                tilTime.setError("Select class time");
                return;
            }
            if (TextUtils.isEmpty(room)) room = "Main Campus";

            if (uid != null) {
                if (editId == null) {
                    String docId = db.collection("Users").document(uid).collection("Timetable").document().getId();
                    Map<String, Object> data = new HashMap<>();
                    data.put("id", docId);
                    data.put("day", day);
                    data.put("subject", subject);
                    data.put("time", time);
                    data.put("room", room);
                    db.collection("Users").document(uid).collection("Timetable").document(docId).set(data);
                    Toast.makeText(this, "Class added!", Toast.LENGTH_SHORT).show();
                } else {
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("day", day);
                    updates.put("subject", subject);
                    updates.put("time", time);
                    updates.put("room", room);
                    db.collection("Users").document(uid).collection("Timetable").document(editId).update(updates);
                    Toast.makeText(this, "Class updated!", Toast.LENGTH_SHORT).show();
                }
                sheet.dismiss();
            }
        });
        root.addView(btnSave);

        sheet.setContentView(root);
        sheet.show();
    }
    private void loadTimetableInstant() {
        if (uid == null) return;
        db.collection("Users").document(uid).collection("Timetable")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null || snapshots == null) return;
                    allClasses.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Map<String, Object> item = doc.getData();
                        if (item != null) {
                            item.put("id", doc.getId());
                            allClasses.add(item);
                        }
                    }
                    allClasses.sort((a, b) -> {
                        int d1 = DAYS.indexOf(String.valueOf(a.get("day")));
                        int d2 = DAYS.indexOf(String.valueOf(b.get("day")));
                        return Integer.compare(d1, d2);
                    });
                    String q = etSearchTimetable.getText() != null ? etSearchTimetable.getText().toString() : "";
                    filterClasses(q);
                });
    }

    private void filterClasses(String query) {
        filteredClasses.clear();
        String q = query.toLowerCase(Locale.ROOT).trim();
        for (Map<String, Object> item : allClasses) {
            String day = String.valueOf(item.get("day")).toLowerCase(Locale.ROOT);
            String subject = String.valueOf(item.get("subject")).toLowerCase(Locale.ROOT);
            String room = String.valueOf(item.get("room")).toLowerCase(Locale.ROOT);
            if (q.isEmpty() || day.contains(q) || subject.contains(q) || room.contains(q)) {
                filteredClasses.add(item);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private class TimetableAdapter extends RecyclerView.Adapter<TimetableAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_timetable, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Map<String, Object> cls = filteredClasses.get(position);
            String id = (String) cls.get("id");
            String day = (String) cls.get("day");
            String subject = (String) cls.get("subject");
            String time = (String) cls.get("time");
            String room = (String) cls.get("room");

            holder.tvDayBadge.setText(day);
            holder.tvSubject.setText(subject);
            holder.tvDetails.setText(time + "  •  " + (room != null ? room : "Main Campus"));

            holder.btnEdit.setOnClickListener(v -> {
                if (id != null) {
                    showClassBottomSheet(id, day, subject, time, room);
                }
            });

            holder.btnDelete.setOnClickListener(v -> {
                if (uid != null && id != null) {
                    db.collection("Users").document(uid).collection("Timetable").document(id).delete();
                    Toast.makeText(TimetableActivity.this, "Class removed", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return filteredClasses.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvDayBadge, tvSubject, tvDetails, btnEdit, btnDelete;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvDayBadge = itemView.findViewById(R.id.tvTtDayBadge);
                tvSubject = itemView.findViewById(R.id.tvTtSubject);
                tvDetails = itemView.findViewById(R.id.tvTtDetails);
                btnEdit = itemView.findViewById(R.id.btnEditTt);
                btnDelete = itemView.findViewById(R.id.btnDeleteTt);
            }
        }
    }
}
