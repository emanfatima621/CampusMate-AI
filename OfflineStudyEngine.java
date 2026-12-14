package com.example.campusmateai;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class OfflineStudyEngine {

    public interface Callback {
        void onResult(String markdownResponse);
    }

    public static void generate(Context context, String uid, String mode, String userText, Uri fileUri, String mimeType, Callback callback) {
        new Thread(() -> {
            String safeUserText = userText != null ? userText.trim() : "";

            if (mode.startsWith("Create") || safeUserText.contains("pending assignments")) {
                buildCachedStudyPlan(uid, safeUserText, callback);
                return;
            }

            if (fileUri != null) {
                String extractedText = extractPdfOrTextPublic(context, fileUri, mimeType);
                if (TextUtils.isEmpty(extractedText.trim())) {
                    callback.onResult("### 📴 Scanned / Image PDF Detected\n\n"
                            + "This PDF contains **scanned images** rather than selectable text, so offline text extraction could not read it.\n\n"
                            + "**How to read this file:**\n"
                            + "* Connect to the internet so **Gemini AI Vision** can read scanned pages and images.\n"
                            + "* Or attach a text-based PDF / paste notes directly into the text box for offline summaries and MCQs.");
                    return;
                }

                String combined = (extractedText + "\n" + safeUserText).trim();
                if (mode.startsWith("Generate")) {
                    callback.onResult(generateOfflineMCQs(combined));
                } else if (mode.startsWith("Explain")) {
                    callback.onResult(generateOfflineExplanation(combined));
                } else {
                    callback.onResult(generateOfflineSummary(combined));
                }
                return;
            }

            if (TextUtils.isEmpty(safeUserText)) {
                callback.onResult("### 📴 Offline Study Assistant\n\nAttach a **PDF / TXT** file or type a topic/notes above first!");
                return;
            }

            String[] words = safeUserText.split("\\s+");
            if (words.length < 15) {
                answerShortQuestionOffline(uid, safeUserText, callback);
            } else if (mode.startsWith("Generate")) {
                callback.onResult(generateOfflineMCQs(safeUserText));
            } else if (mode.startsWith("Explain")) {
                callback.onResult(generateOfflineExplanation(safeUserText));
            } else {
                callback.onResult(generateOfflineSummary(safeUserText));
            }
        }).start();
    }

    private static void answerShortQuestionOffline(String uid, String query, Callback callback) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        String builtIn = lookupBuiltInTopic(q);
        if (builtIn != null) {
            callback.onResult("### 📴 Offline Study Knowledge Base\n\n" + builtIn);
            return;
        }

        if (uid != null && q.length() >= 4) {
            FirebaseFirestore.getInstance().collection("Users").document(uid).collection("AIHistory")
                    .get(Source.CACHE)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful() && task.getResult() != null) {
                            for (DocumentSnapshot doc : task.getResult()) {
                                String savedPrompt = doc.getString("prompt");
                                String savedResp = doc.getString("response");
                                if (savedPrompt != null && savedPrompt.trim().length() >= 4 && savedResp != null &&
                                        (savedPrompt.toLowerCase().contains(q) || q.contains(savedPrompt.toLowerCase()))) {
                                    callback.onResult("### 📴 Found in Your Saved Study History\n\n" + savedResp);
                                    return;
                                }
                            }
                        }
                        callback.onResult("### 📴 Offline Mode Active\n\n"
                                + "You asked: **" + query + "**\n\n"
                                + "Load the **Qwen2.5 Offline AI Model (.task)** at the top of this screen to answer any open-ended question completely offline!\n\n"
                                + "**Or without loading the model:**\n"
                                + "* Attach a text-based **PDF / TXT** or paste lecture notes for instant summaries & MCQs.\n"
                                + "* Ask core CS topics (*Python, OOP, Polymorphism, DBMS, Normalization, OS, Deadlock, COAL, Data Structures*).");
                    });
        }
    }

    public static String extractPdfOrTextPublic(Context context, Uri uri, String mimeType) {
        try {
            String uriStr = uri.toString().toLowerCase(Locale.ROOT);
            boolean isPdf = (mimeType != null && mimeType.contains("pdf")) || uriStr.endsWith(".pdf");
            if (isPdf) {
                PDFBoxResourceLoader.init(context.getApplicationContext());
                try (InputStream is = context.getContentResolver().openInputStream(uri);
                     PDDocument document = PDDocument.load(is)) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    stripper.setStartPage(1);
                    stripper.setEndPage(Math.min(document.getNumberOfPages(), 10));
                    return stripper.getText(document);
                }
            } else if (mimeType != null && mimeType.startsWith("text")) {
                StringBuilder sb = new StringBuilder();
                try (InputStream is = context.getContentResolver().openInputStream(uri);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(is))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append("\n");
                    }
                }
                return sb.toString();
            }
        } catch (Exception ignored) {
        }
        return "";
    }
    private static String lookupBuiltInTopic(String q) {
        if (q.contains("librar") && q.contains("python")) {
            return "**Why Libraries Are Used in Python:**\n"
                    + "* **Code Reusability:** Pre-written modules save time so you don't write complex algorithms from scratch.\n"
                    + "* **Performance:** Libraries like **NumPy** and **Pandas** run optimized C/C++ code under the hood for fast computation.\n"
                    + "* **Domain Power:** **TensorFlow/PyTorch** (AI/ML), **Django/Flask** (Web), **Matplotlib** (Data Visualization), and **Requests** (APIs).\n"
                    + "* **Reliability:** Maintained and tested by thousands of developers worldwide.";
        } else if (q.contains("python")) {
            return "**Python** is a high-level, interpreted programming language known for clean, readable syntax.\n"
                    + "* **Key Features:** Dynamically typed, object-oriented, huge standard library.\n"
                    + "* **Common Uses:** AI/ML, Data Science, Web Development (Django/Flask), and Automation.";
        } else if (q.contains("polymorphism")) {
            return "**Polymorphism in OOP** means *'many forms'*—allowing one interface or method name to behave differently.\n"
                    + "* **Compile-Time (Method Overloading):** Same method name with different parameter lists in the same class.\n"
                    + "* **Run-Time (Method Overriding):** A child class provides its own specific implementation of a parent class method.";
        } else if (q.contains("inheritance")) {
            return "**Inheritance in OOP** allows a child (subclass) to acquire properties and methods of a parent (superclass).\n"
                    + "* **Benefits:** Promotes code reusability and establishes an **IS-A** relationship (e.g., *Student IS-A Person*).\n"
                    + "* **Types:** Single, Multilevel, Hierarchical, and Multiple (via interfaces in Java).";
        } else if (q.contains("encapsulation") || q.contains("abstraction")) {
            return "**Encapsulation vs. Abstraction:**\n"
                    + "* **Encapsulation:** Wrapping data (private variables) and methods (public getters/setters) into a single unit for security.\n"
                    + "* **Abstraction:** Hiding internal implementation details and showing only essential functionality (via abstract classes or interfaces).";
        } else if (q.contains("oop") || q.contains("object oriented")) {
            return "**Object-Oriented Programming (OOP)** organizes code around objects and classes.\n"
                    + "* **1. Encapsulation:** Data hiding via private fields and public methods.\n"
                    + "* **2. Inheritance:** Reusing code from parent classes.\n"
                    + "* **3. Polymorphism:** Method overloading and overriding.\n"
                    + "* **4. Abstraction:** Hiding complexity using interfaces and abstract classes.";
        } else if (q.contains("normalization") || q.contains("1nf") || q.contains("2nf") || q.contains("3nf")) {
            return "**Database Normalization** organizes tables to reduce data redundancy and improve integrity:\n"
                    + "* **1NF (First Normal Form):** Atomic values only; no repeating groups.\n"
                    + "* **2NF (Second Normal Form):** Must be in 1NF + no partial dependency on a composite primary key.\n"
                    + "* **3NF (Third Normal Form):** Must be in 2NF + no transitive dependency (non-key attributes depend only on the primary key).";
        } else if (q.contains("dbms") || q.contains("database") || q.contains("sql") || q.contains("key")) {
            return "**Database Management System (DBMS) Core Concepts:**\n"
                    + "* **Primary Key:** Uniquely identifies every row in a table (cannot be NULL).\n"
                    + "* **Foreign Key:** Links a column to a Primary Key in another table.\n"
                    + "* **ACID Properties:** Atomicity, Consistency, Isolation, and Durability for reliable transactions.";
        } else if (q.contains("deadlock")) {
            return "**Deadlock in Operating Systems** occurs when two or more processes wait indefinitely for resources held by each other.\n"
                    + "* **4 Necessary Conditions (Coffman):** Mutual Exclusion, Hold and Wait, No Preemption, and Circular Wait.\n"
                    + "* **Prevention/Handling:** Resource ordering, Banker's Algorithm (avoidance), or process termination.";
        } else if (q.contains("operating system") || q.contains("process") || q.contains("thread") || q.contains("scheduling")) {
            return "**Operating System (OS) Core Concepts:**\n"
                    + "* **Process vs. Thread:** A process has its own isolated memory; threads share memory within the same process.\n"
                    + "* **CPU Scheduling Algorithms:** FCFS, SJF (Shortest Job First), Priority Scheduling, and Round Robin (time quantum).";
        } else if (q.contains("coal") || q.contains("assembly") || q.contains("register") || q.contains("cpu")) {
            return "**Computer Organization & Assembly Language (COAL):**\n"
                    + "* **General Registers (x86):** **AX** (Accumulator), **BX** (Base), **CX** (Counter for loops), **DX** (Data).\n"
                    + "* **Pointer/Index Registers:** **SP** (Stack Pointer), **BP** (Base Pointer), **SI/DI** (Source/Destination Index), **IP** (Instruction Pointer).";
        } else if (q.contains("data structure") || q.contains("array") || q.contains("linked list") || q.contains("stack") || q.contains("queue")) {
            return "**Core Data Structures Comparison:**\n"
                    + "* **Array:** Fixed size, contiguous memory, **O(1)** random access.\n"
                    + "* **Linked List:** Dynamic size, node pointers, **O(1)** insertion/deletion at head.\n"
                    + "* **Stack (LIFO):** Last-In-First-Out (`push`, `pop`) — used in recursion & expression parsing.\n"
                    + "* **Queue (FIFO):** First-In-First-Out (`enqueue`, `dequeue`) — used in task scheduling & BFS.";
        }
        return null;
    }

    private static String generateOfflineSummary(String text) {
        List<String> keySentences = rankTopSentences(text, 6);
        List<String> keywords = extractTopKeywords(text, 6);

        StringBuilder sb = new StringBuilder();
        sb.append("### 📴 Offline Document & Notes Summary\n\n");
        if (!keywords.isEmpty()) {
            sb.append("**Key Concepts:** ").append(TextUtils.join(" • ", keywords)).append("\n\n");
        }
        sb.append("**Main Exam Takeaways:**\n");
        for (String s : keySentences) {
            sb.append("* ").append(s).append("\n");
        }
        return sb.toString();
    }

    private static String generateOfflineExplanation(String text) {
        List<String> keySentences = rankTopSentences(text, 5);
        List<String> keywords = extractTopKeywords(text, 5);

        StringBuilder sb = new StringBuilder();
        sb.append("### 📴 Simplified Concept Breakdown\n\n");
        if (!keySentences.isEmpty()) {
            sb.append("**Core Idea:**\n").append(keySentences.get(0)).append("\n\n");
        }
        if (keySentences.size() > 1) {
            sb.append("**Step-by-Step Breakdown:**\n");
            for (int i = 1; i < keySentences.size(); i++) {
                sb.append("* **Point ").append(i).append(":** ").append(keySentences.get(i)).append("\n");
            }
        }
        if (!keywords.isEmpty()) {
            sb.append("\n**Important Terms:** `").append(TextUtils.join("`, `", keywords)).append("`");
        }
        return sb.toString();
    }
    private static String generateOfflineMCQs(String text) {
        List<String> sentences = rankTopSentences(text, 5);
        List<String> keywords = extractTopKeywords(text, 12);

        StringBuilder sb = new StringBuilder();
        sb.append("### 📴 Offline Practice MCQs\n\n");
        List<String> answers = new ArrayList<>();
        char[] labels = {'A', 'B', 'C', 'D'};
        int qNum = 1;

        for (String sentence : sentences) {
            String targetWord = findKeywordInSentence(sentence, keywords);
            if (targetWord == null) continue;

            String blanked = sentence.replaceFirst("(?i)\\b" + targetWord + "\\b", "________");
            List<String> options = new ArrayList<>();
            options.add(targetWord);

            for (String kw : keywords) {
                if (!kw.equalsIgnoreCase(targetWord) && options.size() < 4) {
                    options.add(kw);
                }
            }
            while (options.size() < 4) {
                options.add("None of these");
            }
            Collections.shuffle(options);

            int correctIdx = options.indexOf(targetWord);
            answers.add("**Q" + qNum + ":** " + labels[correctIdx] + " (" + targetWord + ")");

            sb.append("**Q").append(qNum).append(". Fill in the blank:**\n")
                    .append(blanked).append("\n");
            for (int i = 0; i < 4; i++) {
                sb.append("* **").append(labels[i]).append(")** ").append(options.get(i)).append("\n");
            }
            sb.append("\n");
            qNum++;
        }

        if (answers.isEmpty()) {
            sb.append("Please attach a PDF or paste a longer paragraph of notes to generate MCQs offline.");
        } else {
            sb.append("---\n**✅ Answer Key:**\n").append(TextUtils.join("  |  ", answers));
        }
        return sb.toString();
    }

    private static void buildCachedStudyPlan(String uid, String fallbackTopic, Callback callback) {
        if (uid == null) {
            callback.onResult("### 📴 Offline Study Plan\n\n* **Block 1 (45m):** Core Concept Revision\n* **Block 2 (45m):** Practice Problems & Notes");
            return;
        }
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        String today = new SimpleDateFormat("EEEE", Locale.ENGLISH).format(new Date());

        db.collection("Users").document(uid).collection("Assignments").get(Source.CACHE)
                .addOnCompleteListener(taskTask -> {
                    List<String> tasks = new ArrayList<>();
                    if (taskTask.isSuccessful() && taskTask.getResult() != null) {
                        for (DocumentSnapshot d : taskTask.getResult()) {
                            Boolean done = d.getBoolean("completed");
                            if (done == null || !done) {
                                tasks.add(d.getString("title") + " (" + d.getString("subject") + " — Due: " + d.getString("dueDate") + ")");
                            }
                        }
                    }

                    db.collection("Users").document(uid).collection("Timetable").get(Source.CACHE)
                            .addOnCompleteListener(ttTask -> {
                                List<String> classes = new ArrayList<>();
                                if (ttTask.isSuccessful() && ttTask.getResult() != null) {
                                    for (DocumentSnapshot d : ttTask.getResult()) {
                                        if (today.equalsIgnoreCase(d.getString("day"))) {
                                            classes.add(d.getString("subject") + " at " + d.getString("time"));
                                        }
                                    }
                                }

                                StringBuilder plan = new StringBuilder();
                                plan.append("### 📴 Personalized Offline Study Plan (").append(today).append(")\n\n");

                                if (!classes.isEmpty()) {
                                    plan.append("**🏫 Today's Scheduled Classes:**\n");
                                    for (String c : classes) plan.append("* ").append(c).append("\n");
                                    plan.append("\n");
                                }

                                plan.append("**🎯 Priority Study Blocks:**\n");
                                if (!tasks.isEmpty()) {
                                    int slot = 1;
                                    for (String t : tasks) {
                                        plan.append("* **Focus Block ").append(slot++).append(" (50 mins):** Complete **").append(t).append("**\n");
                                    }
                                } else {
                                    String cleanTopic = fallbackTopic.contains("I am a") ? "Core Semester Subjects" : fallbackTopic;
                                    plan.append("* **Morning Block (50 mins):** Revise lecture notes for **").append(cleanTopic).append("**\n")
                                            .append("* **Afternoon Block (45 mins):** Solve past paper questions & active recall\n");
                                }
                                plan.append("* **Evening Review (20 mins):** Review saved summaries in **AI History**.");
                                callback.onResult(plan.toString());
                            });
                });
    }

    private static List<String> rankTopSentences(String text, int limit) {
        String cleaned = text.replaceAll("\\s+", " ").trim();
        String[] rawSentences = cleaned.split("(?<=[.!?])\\s+");
        List<String> valid = new ArrayList<>();
        for (String s : rawSentences) {
            if (s.length() >= 30 && s.length() <= 260) {
                valid.add(s.trim());
            }
        }
        if (valid.isEmpty() && !cleaned.isEmpty()) {
            valid.add(cleaned.substring(0, Math.min(cleaned.length(), 220)));
        }

        List<String> keywords = extractTopKeywords(text, 10);
        valid.sort((a, b) -> scoreSentence(b, keywords) - scoreSentence(a, keywords));

        List<String> top = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, valid.size()); i++) {
            top.add(valid.get(i));
        }
        return top;
    }

    private static int scoreSentence(String sentence, List<String> keywords) {
        int score = 0;
        String lower = sentence.toLowerCase();
        for (String kw : keywords) {
            if (lower.contains(kw.toLowerCase())) score += 2;
        }
        return score;
    }

    private static List<String> extractTopKeywords(String text, int limit) {
        Set<String> stopWords = new HashSet<>(Arrays.asList(
                "the", "and", "that", "have", "for", "not", "with", "you", "this", "but", "his",
                "from", "they", "say", "her", "she", "will", "one", "all", "would", "there", "their",
                "what", "about", "which", "when", "make", "can", "like", "time", "just", "know", "take",
                "into", "year", "your", "some", "could", "them", "see", "other", "than", "then", "now",
                "only", "come", "its", "over", "also", "back", "after", "use", "two", "how", "our", "well",
                "because", "these", "give", "most", "are", "was", "were", "been", "being", "has", "had"
        ));

        Map<String, Integer> freq = new HashMap<>();
        String[] words = text.replaceAll("[^a-zA-Z ]", " ").split("\\s+");
        for (String w : words) {
            if (w.length() >= 5 && !stopWords.contains(w.toLowerCase())) {
                String cap = w.substring(0, 1).toUpperCase() + w.substring(1).toLowerCase();
                freq.put(cap, freq.getOrDefault(cap, 0) + 1);
            }
        }

        List<Map.Entry<String, Integer>> list = new ArrayList<>(freq.entrySet());
        list.sort((a, b) -> b.getValue().compareTo(a.getValue()));

        List<String> result = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, list.size()); i++) {
            result.add(list.get(i).getKey());
        }
        return result;
    }

    private static String findKeywordInSentence(String sentence, List<String> keywords) {
        for (String kw : keywords) {
            if (sentence.matches("(?i).*\\b" + kw + "\\b.*")) {
                return kw;
            }
        }
        return null;
    }
}
