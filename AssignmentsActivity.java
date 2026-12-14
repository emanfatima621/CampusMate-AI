package com.example.campusmateai;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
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
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AssignmentsActivity extends AppCompatActivity {

    private TextInputEditText etSearchAssignments;
    private ExtendedFloatingActionButton fabAddAssignment;
    private RecyclerView rvAssignments;

    private FirebaseFirestore db;
    private String uid;

    private final List<Map<String, Object>> allTasks = new ArrayList<>();
    private final List<Map<String, Object>> filteredTasks = new ArrayList<>();
    private TaskAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_assignments);
        NavigationHelper.setupBackButton(this);

        db = FirebaseFirestore.getInstance();
        uid = FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;

        etSearchAssignments = findViewById(R.id.etSearchAssignments);
        fabAddAssignment = findViewById(R.id.fabAddAssignment);
        rvAssignments = findViewById(R.id.rvAssignments);

        rvAssignments.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TaskAdapter();
        rvAssignments.setAdapter(adapter);

        fabAddAssignment.setOnClickListener(v -> showAssignmentBottomSheet(null, "", "", ""));

        etSearchAssignments.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterTasks(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        loadAssignments();
    }

    private void showAssignmentBottomSheet(String editId, String existingTitle, String existingSubject, String existingDue) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 48, 52, 52);

        TextView heading = new TextView(this);
        heading.setText(editId == null ? "📚 New Assignment / Task" : "✏️ Edit Assignment");
        heading.setTextSize(20f);
        heading.setTextColor(0xFF0F172A);
        heading.getPaint().setFakeBoldText(true);
        heading.setPadding(0, 0, 0, 28);
        root.addView(heading);

        TextInputLayout tilTitle = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        tilTitle.setHint("Assignment Title (e.g. Lab Report 4)");
        TextInputEditText etTitle = new TextInputEditText(tilTitle.getContext());
        etTitle.setText(existingTitle);
        tilTitle.addView(etTitle);
        root.addView(tilTitle);

        TextInputLayout tilSubject = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        tilSubject.setHint("Course / Subject (e.g. Operating Systems)");
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpSub.topMargin = 24;
        tilSubject.setLayoutParams(lpSub);
        TextInputEditText etSubject = new TextInputEditText(tilSubject.getContext());
        etSubject.setText(existingSubject);
        tilSubject.addView(etSubject);
        root.addView(tilSubject);

        TextInputLayout tilDue = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        tilDue.setHint("Due Date (Tap to pick date)");
        LinearLayout.LayoutParams lpDue = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpDue.topMargin = 24;
        tilDue.setLayoutParams(lpDue);
        TextInputEditText etDue = new TextInputEditText(tilDue.getContext());
        etDue.setText(existingDue);
        etDue.setFocusable(false);
        etDue.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            new DatePickerDialog(this, (view, y, m, d) ->
                    etDue.setText(String.format(Locale.ENGLISH, "%02d/%02d/%d", d, m + 1, y)),
                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
        });
        tilDue.addView(etDue);
        root.addView(tilDue);

        MaterialButton btnSave = new MaterialButton(this);
        LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 140);
        lpBtn.topMargin = 36;
        btnSave.setLayoutParams(lpBtn);
        btnSave.setText(editId == null ? "Save Assignment" : "Update Assignment");
        btnSave.setAllCaps(false);
        btnSave.setCornerRadius(28);
        btnSave.setOnClickListener(v -> {
            String title = etTitle.getText() != null ? etTitle.getText().toString().trim() : "";
            String subject = etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
            String due = etDue.getText() != null ? etDue.getText().toString().trim() : "";

            if (TextUtils.isEmpty(title)) {
                tilTitle.setError("Enter assignment title");
                return;
            }
            if (TextUtils.isEmpty(subject)) {
                tilSubject.setError("Enter subject name");
                return;
            }
            if (TextUtils.isEmpty(due)) {
                tilDue.setError("Select a due date");
                return;
            }

            if (uid != null) {
                if (editId == null) {
                    String docId = db.collection("Users").document(uid).collection("Assignments").document().getId();
                    Map<String, Object> data = new HashMap<>();
                    data.put("id", docId);
                    data.put("title", title);
                    data.put("subject", subject);
                    data.put("dueDate", due);
                    data.put("completed", false);
                    db.collection("Users").document(uid).collection("Assignments").document(docId).set(data);
                    Toast.makeText(this, "Assignment added!", Toast.LENGTH_SHORT).show();
                } else {
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("title", title);
                    updates.put("subject", subject);
                    updates.put("dueDate", due);
                    db.collection("Users").document(uid).collection("Assignments").document(editId).update(updates);
                    Toast.makeText(this, "Assignment updated!", Toast.LENGTH_SHORT).show();
                }
                sheet.dismiss();
            }
        });
        root.addView(btnSave);

        sheet.setContentView(root);
        sheet.show();
    }
    private void loadAssignments() {
        if (uid == null) return;
        db.collection("Users").document(uid).collection("Assignments")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null || snapshots == null) return;
                    allTasks.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Map<String, Object> item = doc.getData();
                        if (item != null) {
                            item.put("id", doc.getId());
                            allTasks.add(item);
                        }
                    }
                    String q = etSearchAssignments.getText() != null ? etSearchAssignments.getText().toString() : "";
                    filterTasks(q);
                });
    }

    private void filterTasks(String query) {
        filteredTasks.clear();
        String q = query.toLowerCase(Locale.ROOT).trim();
        for (Map<String, Object> item : allTasks) {
            String title = String.valueOf(item.get("title")).toLowerCase(Locale.ROOT);
            String subject = String.valueOf(item.get("subject")).toLowerCase(Locale.ROOT);
            if (q.isEmpty() || title.contains(q) || subject.contains(q)) {
                filteredTasks.add(item);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private class TaskAdapter extends RecyclerView.Adapter<TaskAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_assignment, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Map<String, Object> task = filteredTasks.get(position);
            String id = (String) task.get("id");
            String title = (String) task.get("title");
            String subject = (String) task.get("subject");
            String due = (String) task.get("dueDate");
            Boolean completed = (Boolean) task.get("completed");
            boolean isDone = completed != null && completed;

            holder.tvTitle.setText(title);
            holder.tvDetails.setText(subject + "  •  Due: " + due);

            holder.cbDone.setOnCheckedChangeListener(null);
            holder.cbDone.setChecked(isDone);
            holder.cbDone.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (uid != null && id != null) {
                    db.collection("Users").document(uid).collection("Assignments").document(id)
                            .update("completed", isChecked);
                }
            });

            holder.btnEdit.setOnClickListener(v -> {
                if (id != null) {
                    showAssignmentBottomSheet(id, title, subject, due);
                }
            });

            holder.btnDelete.setOnClickListener(v -> {
                if (uid != null && id != null) {
                    db.collection("Users").document(uid).collection("Assignments").document(id).delete();
                    Toast.makeText(AssignmentsActivity.this, "Task deleted", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return filteredTasks.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvDetails, btnEdit, btnDelete;
            CheckBox cbDone;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvItemTitle);
                tvDetails = itemView.findViewById(R.id.tvItemDetails);
                cbDone = itemView.findViewById(R.id.cbCompleted);
                btnEdit = itemView.findViewById(R.id.btnEditItem);
                btnDelete = itemView.findViewById(R.id.btnDeleteItem);
            }
        }
    }
}
