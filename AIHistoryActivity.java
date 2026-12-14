package com.example.campusmateai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.noties.markwon.Markwon;

public class AIHistoryActivity extends AppCompatActivity {

    private RecyclerView rvAiHistory;
    private ProgressBar progressBar;
    private TextView tvEmptyHistory;
    private FirebaseFirestore db;
    private String uid;
    private Markwon markwon;

    private final List<HistoryItem> historyList = new ArrayList<>();
    private HistoryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai_history);

        db = FirebaseFirestore.getInstance();
        uid = FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;
        markwon = Markwon.create(this);

        rvAiHistory = findViewById(R.id.rvAiHistory);
        progressBar = findViewById(R.id.historyProgressBar);
        tvEmptyHistory = findViewById(R.id.tvEmptyHistory);

        rvAiHistory.setLayoutManager(new LinearLayoutManager(this));
        adapter = new HistoryAdapter();
        rvAiHistory.setAdapter(adapter);

        loadHistory();
    }

    private void loadHistory() {
        if (uid == null) {
            Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show();
            return;
        }
        progressBar.setVisibility(View.VISIBLE);

        db.collection("Users").document(uid).collection("AIHistory")
                .get()
                .addOnSuccessListener(snapshots -> {
                    progressBar.setVisibility(View.GONE);
                    historyList.clear();
                    for (DocumentSnapshot doc : snapshots) {
                        String id = doc.getId();
                        String mode = doc.getString("mode");
                        String prompt = doc.getString("prompt");
                        String response = doc.getString("response");
                        Long ts = doc.getLong("timestamp");
                        historyList.add(new HistoryItem(
                                id,
                                mode != null ? mode : "AI Study Note",
                                prompt != null ? prompt : "Saved Note",
                                response != null ? response : "",
                                ts != null ? ts : 0L
                        ));
                    }
                    Collections.sort(historyList, (a, b) -> Long.compare(b.timestamp, a.timestamp));
                    adapter.notifyDataSetChanged();
                    tvEmptyHistory.setVisibility(historyList.isEmpty() ? View.VISIBLE : View.GONE);
                })
                .addOnFailureListener(e -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void deleteItem(int position) {
        HistoryItem item = historyList.get(position);
        db.collection("Users").document(uid).collection("AIHistory")
                .document(item.id)
                .delete()
                .addOnSuccessListener(unused -> {
                    historyList.remove(position);
                    adapter.notifyItemRemoved(position);
                    tvEmptyHistory.setVisibility(historyList.isEmpty() ? View.VISIBLE : View.GONE);
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
                });
    }

    static class HistoryItem {
        final String id, mode, prompt, response;
        final long timestamp;
        HistoryItem(String id, String mode, String prompt, String response, long timestamp) {
            this.id = id;
            this.mode = mode;
            this.prompt = prompt;
            this.response = response;
            this.timestamp = timestamp;
        }
    }

    class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_ai_history, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            HistoryItem item = historyList.get(position);
            holder.tvMode.setText("✨ " + item.mode);
            holder.tvPrompt.setText(item.prompt);
            markwon.setMarkdown(holder.tvResponse, item.response);
            holder.btnDelete.setOnClickListener(v -> {
                int pos = holder.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) deleteItem(pos);
            });
        }

        @Override
        public int getItemCount() {
            return historyList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvMode, tvPrompt, tvResponse, btnDelete;
            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvMode = itemView.findViewById(R.id.tvHistoryMode);
                tvPrompt = itemView.findViewById(R.id.tvHistoryPrompt);
                tvResponse = itemView.findViewById(R.id.tvHistoryResponse);
                btnDelete = itemView.findViewById(R.id.btnDeleteHistory);
            }
        }
    }
}
