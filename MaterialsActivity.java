package com.example.campusmateai;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.WriteBatch;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MaterialsActivity extends AppCompatActivity {

    private TextInputEditText etMaterialTitle, etMaterialSubject;
    private MaterialButton btnPickMaterial, btnUploadMaterial;
    private TextView tvPickedFileName;
    private ProgressBar uploadProgressBar;
    private RecyclerView rvMaterials;

    private FirebaseFirestore db;
    private String currentUserId;

    private Uri pickedFileUri = null;
    private String pickedFileName = "";
    private String pickedFileType = "Document";
    private String pickedMimeType = "application/pdf";

    private final List<Map<String, Object>> folderList = new ArrayList<>();
    private final List<Map<String, Object>> currentFolderFiles = new ArrayList<>();

    private String currentFolderId = null;
    private String currentFolderName = null;
    private ListenerRegistration filesListener = null;

    private FolderAdapter folderAdapter;
    private FileAdapter fileAdapter;

    private static final int CHUNK_SIZE = 720 * 1024;

    private final ActivityResultLauncher<String[]> fileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    pickedFileUri = uri;
                    pickedFileName = getFileName(uri);
                    String mime = getContentResolver().getType(uri);
                    if (mime != null) {
                        pickedMimeType = mime;
                        if (mime.contains("pdf")) {
                            pickedFileType = "PDF";
                        } else if (mime.startsWith("image")) {
                            pickedFileType = "Image";
                        } else if (mime.contains("word") || mime.contains("document")) {
                            pickedFileType = "DOCX";
                        } else {
                            pickedFileType = "File";
                        }
                    }
                    tvPickedFileName.setText(pickedFileName);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_materials);
        NavigationHelper.setupBackButton(this);

        db = FirebaseFirestore.getInstance();

        if (FirebaseAuth.getInstance().getCurrentUser() != null) {
            currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        }

        etMaterialTitle = findViewById(R.id.etMaterialTitle);
        etMaterialSubject = findViewById(R.id.etMaterialSubject);
        btnPickMaterial = findViewById(R.id.btnPickMaterial);
        btnUploadMaterial = findViewById(R.id.btnUploadMaterial);
        tvPickedFileName = findViewById(R.id.tvPickedFileName);
        uploadProgressBar = findViewById(R.id.uploadProgressBar);
        rvMaterials = findViewById(R.id.rvMaterials);

        rvMaterials.setLayoutManager(new LinearLayoutManager(this));
        folderAdapter = new FolderAdapter();
        fileAdapter = new FileAdapter();

        btnPickMaterial.setOnClickListener(v ->
                fileLauncher.launch(new String[]{"*/*"})
        );

        showFoldersMode();
        loadFolders();
    }

    @Override
    public void onBackPressed() {
        if (currentFolderId != null) {
            showFoldersMode();
        } else {
            super.onBackPressed();
        }
    }

    private void showFoldersMode() {
        if (filesListener != null) {
            filesListener.remove();
            filesListener = null;
        }
        currentFolderId = null;
        currentFolderName = null;
        currentFolderFiles.clear();

        ((View) etMaterialTitle.getParent().getParent()).setVisibility(View.GONE);
        ((View) btnPickMaterial.getParent()).setVisibility(View.GONE);

        TextInputLayout subjectLayout = (TextInputLayout) etMaterialSubject.getParent().getParent();
        subjectLayout.setVisibility(View.VISIBLE);
        subjectLayout.setHint("New Folder Name (e.g. DB, OS)");
        etMaterialSubject.setEnabled(true);
        etMaterialSubject.setText("");

        btnUploadMaterial.setText("📁 + Create New Folder");
        btnUploadMaterial.setOnClickListener(v -> createFolder());

        rvMaterials.setAdapter(folderAdapter);
        folderAdapter.notifyDataSetChanged();
    }

    private void openFolderMode(String folderId, String folderName) {
        currentFolderId = folderId;
        currentFolderName = folderName;

        currentFolderFiles.clear();
        fileAdapter.notifyDataSetChanged();

        ((View) etMaterialSubject.getParent().getParent()).setVisibility(View.GONE);

        TextInputLayout titleLayout = (TextInputLayout) etMaterialTitle.getParent().getParent();
        titleLayout.setVisibility(View.VISIBLE);
        titleLayout.setHint("Lecture / File Title inside " + folderName);
        etMaterialTitle.setText("");

        ((View) btnPickMaterial.getParent()).setVisibility(View.VISIBLE);
        tvPickedFileName.setText("No file selected");
        pickedFileUri = null;

        btnUploadMaterial.setText("☁️ Upload File to " + folderName);
        btnUploadMaterial.setOnClickListener(v -> uploadFileInstant());

        rvMaterials.setAdapter(fileAdapter);
        loadFilesInsideFolder(folderId);
    }

    private void createFolder() {
        String folderName = etMaterialSubject.getText() != null ? etMaterialSubject.getText().toString().trim() : "";
        if (TextUtils.isEmpty(folderName)) {
            etMaterialSubject.setError("Enter a folder name");
            return;
        }

        String folderId = db.collection("MaterialFolders").document().getId();
        Map<String, Object> folderData = new HashMap<>();
        folderData.put("folderId", folderId);
        folderData.put("userId", currentUserId);
        folderData.put("folderName", folderName);
        folderData.put("createdAt", Timestamp.now());

        db.collection("MaterialFolders").document(folderId).set(folderData);
        etMaterialSubject.setText("");
        Toast.makeText(this, "Folder '" + folderName + "' created!", Toast.LENGTH_SHORT).show();
    }
    private void loadFolders() {
        if (currentUserId == null) return;
        db.collection("MaterialFolders")
                .whereEqualTo("userId", currentUserId)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null || snapshots == null) return;
                    folderList.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        if (doc.getData() != null) {
                            folderList.add(doc.getData());
                        }
                    }
                    if (currentFolderId == null) {
                        folderAdapter.notifyDataSetChanged();
                    }
                });
    }

    private void loadFilesInsideFolder(String folderId) {
        if (filesListener != null) {
            filesListener.remove();
        }
        filesListener = db.collection("StudyMaterials")
                .whereEqualTo("folderId", folderId)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null || snapshots == null) return;
                    currentFolderFiles.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        if (doc.getData() != null) {
                            currentFolderFiles.add(doc.getData());
                        }
                    }
                    fileAdapter.notifyDataSetChanged();
                });
    }

    private void uploadFileInstant() {
        if (currentUserId == null || currentFolderId == null) return;
        String title = etMaterialTitle.getText() != null ? etMaterialTitle.getText().toString().trim() : "";
        if (TextUtils.isEmpty(title)) {
            etMaterialTitle.setError("Enter a file title");
            return;
        }
        if (pickedFileUri == null) {
            Toast.makeText(this, "Please choose a file first", Toast.LENGTH_SHORT).show();
            return;
        }

        uploadProgressBar.setVisibility(View.VISIBLE);
        btnUploadMaterial.setEnabled(false);

        final Uri fileUriToUpload = pickedFileUri;
        final String fileNameToUpload = pickedFileName;
        final String fileTypeToUpload = pickedFileType;
        final String mimeTypeToUpload = pickedMimeType;

        new Thread(() -> {
            try {
                byte[] fileBytes = readBytesFromUri(fileUriToUpload);
                String materialId = db.collection("StudyMaterials").document().getId();

                File vaultDir = new File(getFilesDir(), "vault");
                if (!vaultDir.exists()) vaultDir.mkdirs();
                try (FileOutputStream localFos = new FileOutputStream(new File(vaultDir, materialId))) {
                    localFos.write(fileBytes);
                }

                Map<String, Object> meta = new HashMap<>();
                meta.put("materialId", materialId);
                meta.put("userId", currentUserId);
                meta.put("folderId", currentFolderId);
                meta.put("title", title);
                meta.put("fileName", fileNameToUpload);
                meta.put("fileType", fileTypeToUpload);
                meta.put("mimeType", mimeTypeToUpload);
                meta.put("uploadedAt", Timestamp.now());

                WriteBatch batch = db.batch();
                DocumentReference mainDoc = db.collection("StudyMaterials").document(materialId);
                batch.set(mainDoc, meta);

                int index = 0;
                for (int offset = 0; offset < fileBytes.length; offset += CHUNK_SIZE) {
                    int len = Math.min(CHUNK_SIZE, fileBytes.length - offset);
                    byte[] chunk = new byte[len];
                    System.arraycopy(fileBytes, offset, chunk, 0, len);

                    Map<String, Object> chunkData = new HashMap<>();
                    chunkData.put("index", index);
                    chunkData.put("data", Base64.encodeToString(chunk, Base64.NO_WRAP));
                    batch.set(mainDoc.collection("Chunks").document(String.valueOf(index)), chunkData);
                    index++;
                }

                batch.commit();

                runOnUiThread(() -> {
                    uploadProgressBar.setVisibility(View.GONE);
                    btnUploadMaterial.setEnabled(true);
                    etMaterialTitle.setText("");
                    tvPickedFileName.setText("No file selected");
                    pickedFileUri = null;
                    Toast.makeText(this, "✅ Added to " + currentFolderName + "!", Toast.LENGTH_SHORT).show();
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    uploadProgressBar.setVisibility(View.GONE);
                    btnUploadMaterial.setEnabled(true);
                    Toast.makeText(this, "File error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }
    private void openFileFast(String materialId, String fileName, String mimeType) {
        String safeName = (fileName != null && !fileName.isEmpty()) ? fileName : "document.pdf";

        File localVaultFile = new File(new File(getFilesDir(), "vault"), materialId);
        if (localVaultFile.exists() && localVaultFile.length() > 0) {
            openLocalOrBuiltIn(localVaultFile, safeName, mimeType);
            return;
        }

        uploadProgressBar.setVisibility(View.VISIBLE);
        Toast.makeText(this, "Downloading " + safeName + "...", Toast.LENGTH_SHORT).show();

        db.collection("StudyMaterials").document(materialId).get()
                .addOnSuccessListener(mainDoc -> {
                    String directUrl = mainDoc.getString("fileUrl");
                    if (directUrl != null && directUrl.startsWith("http")) {
                        uploadProgressBar.setVisibility(View.GONE);
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(directUrl)));
                        return;
                    }

                    String directBase64 = mainDoc.getString("fileData");
                    if (directBase64 == null) directBase64 = mainDoc.getString("data");

                    if (directBase64 != null && !directBase64.isEmpty()) {
                        saveToVaultAndOpen(materialId, Base64.decode(directBase64, Base64.DEFAULT), safeName, mimeType);
                        return;
                    }

                    db.collection("StudyMaterials").document(materialId).collection("Chunks")
                            .get()
                            .addOnSuccessListener(snapshots -> {
                                try {
                                    List<DocumentSnapshot> docs = new ArrayList<>(snapshots.getDocuments());
                                    docs.sort((a, b) -> {
                                        Long i1 = a.getLong("index");
                                        Long i2 = b.getLong("index");
                                        return Long.compare(i1 != null ? i1 : 0, i2 != null ? i2 : 0);
                                    });

                                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                    for (DocumentSnapshot doc : docs) {
                                        String b64 = doc.getString("data");
                                        if (b64 != null) {
                                            baos.write(Base64.decode(b64, Base64.DEFAULT));
                                        }
                                    }
                                    saveToVaultAndOpen(materialId, baos.toByteArray(), safeName, mimeType);
                                } catch (Exception e) {
                                    uploadProgressBar.setVisibility(View.GONE);
                                    Toast.makeText(this, "Decode error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            })
                            .addOnFailureListener(e -> {
                                uploadProgressBar.setVisibility(View.GONE);
                                Toast.makeText(this, "Load error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            });
                })
                .addOnFailureListener(e -> {
                    uploadProgressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void saveToVaultAndOpen(String materialId, byte[] fileBytes, String safeName, String mimeType) {
        try {
            uploadProgressBar.setVisibility(View.GONE);
            if (fileBytes == null || fileBytes.length == 0) {
                Toast.makeText(this, "File is empty or still syncing—try again in 2 seconds", Toast.LENGTH_LONG).show();
                return;
            }
            File vaultDir = new File(getFilesDir(), "vault");
            if (!vaultDir.exists()) vaultDir.mkdirs();
            File cachedFile = new File(vaultDir, materialId);
            try (FileOutputStream fos = new FileOutputStream(cachedFile)) {
                fos.write(fileBytes);
            }
            openLocalOrBuiltIn(cachedFile, safeName, mimeType);
        } catch (Exception e) {
            Toast.makeText(this, "Save error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openLocalOrBuiltIn(File file, String safeName, String mimeType) {
        try {
            boolean isPdfOrImage = (mimeType != null && (mimeType.contains("pdf") || mimeType.startsWith("image")))
                    || safeName.toLowerCase().endsWith(".pdf")
                    || safeName.toLowerCase().endsWith(".png")
                    || safeName.toLowerCase().endsWith(".jpg")
                    || safeName.toLowerCase().endsWith(".jpeg");

            if (isPdfOrImage) {
                openInBuiltViewer(file, safeName, mimeType);
            } else {
                Uri contentUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(contentUri, mimeType != null ? mimeType : "*/*");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(Intent.createChooser(intent, "Open File With"));
            }
        } catch (Exception e) {
            Toast.makeText(this, "Open error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openInBuiltViewer(File file, String title, String mimeType) {
        try {
            ScrollView scrollView = new ScrollView(this);
            LinearLayout container = new LinearLayout(this);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setPadding(16, 16, 16, 16);
            scrollView.addView(container);

            boolean isPdf = (mimeType != null && mimeType.contains("pdf")) || title.toLowerCase().endsWith(".pdf");
            if (isPdf) {
                ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer renderer = new PdfRenderer(pfd);
                int pageCount = renderer.getPageCount();

                for (int i = 0; i < pageCount; i++) {
                    PdfRenderer.Page page = renderer.openPage(i);
                    Bitmap bmp = Bitmap.createBitmap(page.getWidth() * 2, page.getHeight() * 2, Bitmap.Config.ARGB_8888);
                    bmp.eraseColor(Color.WHITE);
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    page.close();

                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(bmp);
                    iv.setAdjustViewBounds(true);
                    iv.setPadding(0, 0, 0, 24);
                    container.addView(iv);
                }
                renderer.close();
                pfd.close();
            } else {
                Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bmp != null) {
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(bmp);
                    iv.setAdjustViewBounds(true);
                    container.addView(iv);
                } else {
                    Toast.makeText(this, "Unsupported file preview format", Toast.LENGTH_SHORT).show();
                    return;
                }
            }

            new AlertDialog.Builder(this)
                    .setTitle("📄 " + title)
                    .setView(scrollView)
                    .setPositiveButton("Close", null)
                    .show();

        } catch (Exception e) {
            Toast.makeText(this, "Preview error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    private byte[] readBytesFromUri(Uri uri) throws Exception {
        InputStream inputStream = getContentResolver().openInputStream(uri);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] data = new byte[16384];
        int nRead;
        while (inputStream != null && (nRead = inputStream.read(data, 0, data.length)) != -1) {
            buffer.write(data, 0, nRead);
        }
        if (inputStream != null) inputStream.close();
        return buffer.toByteArray();
    }

    private String getFileName(Uri uri) {
        String name = "file";
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = cursor.getString(idx);
            }
        }
        return name;
    }

    private class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_material, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Map<String, Object> folder = folderList.get(position);
            String folderId = (String) folder.get("folderId");
            String folderName = (String) folder.get("folderName");
            holder.tvTitle.setText("📁  " + folderName);
            holder.tvDetails.setText("Tap to view or upload files");
            holder.btnOpen.setText("Open");
            holder.btnDelete.setVisibility(View.VISIBLE);
            holder.itemView.setOnClickListener(v -> {
                if (folderId != null) openFolderMode(folderId, folderName);
            });
            holder.btnOpen.setOnClickListener(v -> {
                if (folderId != null) openFolderMode(folderId, folderName);
            });
            holder.btnDelete.setOnClickListener(v -> {
                if (folderId != null) {
                    db.collection("MaterialFolders").document(folderId).delete();
                    Toast.makeText(MaterialsActivity.this, "Folder deleted", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return folderList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvDetails, btnOpen, btnDelete;
            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvMatTitle);
                tvDetails = itemView.findViewById(R.id.tvMatDetails);
                btnOpen = itemView.findViewById(R.id.btnOpenMat);
                btnDelete = itemView.findViewById(R.id.btnDeleteMat);
            }
        }
    }

    private class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_material, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Map<String, Object> item = currentFolderFiles.get(position);
            String id = (String) item.get("materialId");
            String title = (String) item.get("title");
            String fileType = (String) item.get("fileType");
            String fileName = (String) item.get("fileName");
            String mimeType = (String) item.get("mimeType");
            holder.tvTitle.setText("📄  " + title);
            holder.tvDetails.setText(fileName + "  •  " + fileType);
            holder.btnOpen.setText("Open");
            holder.btnDelete.setVisibility(View.VISIBLE);
            holder.btnOpen.setOnClickListener(v -> {
                if (id != null) openFileFast(id, fileName, mimeType);
            });
            holder.btnDelete.setOnClickListener(v -> {
                if (id != null) {
                    new File(new File(getFilesDir(), "vault"), id).delete();
                    db.collection("StudyMaterials").document(id).delete();
                    Toast.makeText(MaterialsActivity.this, "File deleted", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return currentFolderFiles.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvDetails, btnOpen, btnDelete;
            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvMatTitle);
                tvDetails = itemView.findViewById(R.id.tvMatDetails);
                btnOpen = itemView.findViewById(R.id.btnOpenMat);
                btnDelete = itemView.findViewById(R.id.btnDeleteMat);
            }
        }
    }
}
