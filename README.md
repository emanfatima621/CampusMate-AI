🎓 CampusMate AI

An Intelligent Hybrid Cloud & On-Device Academic Productivity App for Android
CampusMate AI is a smart student companion designed to organize university workflows—combining Google Cloud Gemini AI for multimodal online study assistance with an On-Device Offline AI Engine (MediaPipe Qwen2.5 LLM + Apache PDFBox NLP) so students can study, summarize notes, and track deadlines anytime, even without internet connectivity.

✨ Key Features


🧠 Hybrid Cloud + On-Device AI Study Copilot

• Online Mode (Cloud Gemini): Real-time streaming responses for open-ended Q&A, PDF/image analysis, concept explanations, and custom-count MCQ generation.
• Offline Neural AI (MediaPipe GenAI): Runs a locally loaded .task model (Qwen2.5-0.5B-Instruct) directly on the Android device with zero internet access.
• Instant Offline Engine (0.1s): Built-in Apache PDFBox text extractor and extractive NLP summarizer for instant offline PDF summaries, fill-in-the-blank MCQs, and core CS reference notes.
• AI Study History: Save generated summaries, explanations, and practice quizzes to Firestore for offline revision.

⚡ One-Tap Auto-Study Planner

• Automatically reads the student's pending assignments and today's scheduled classes to generate a personalized, conflict-free daily study schedule.

📚 Assignments & Deadline Tracker

• Create, edit, search, and complete assignments using a modern BottomSheet interface.
• Smart Push Notifications: Automatically schedules local AlarmManager deadline reminders for upcoming tasks.

🗓️ Weekly Class Timetable

• Day-wise class schedule (Monday–Sunday) with time pickers, room numbers, edit/delete actions, and live search filtering backed by Firestore's offline cache.

📂 Cloud & Offline Study Material Vault

• Subject-wise folder organization for PDFs, lecture slides, and images.
• Local-First Vault Caching: Files open in 0.05 seconds offline via an In-App PDF & Image Viewer (PdfRenderer) while syncing in chunks to Cloud Firestore.

⏱️ Pomodoro Focus Timer & Streak Tracker

• Circular countdown timer with 25-minute Deep Focus and 5-minute Recharge Break modes that logs daily focused study minutes directly to the Dashboard.

🛠️ Tech Stack

• Language & UI: Java, XML, Material Design Components
• Authentication: Firebase Authentication (Email/Password & Google Sign-In)
• Database: Cloud Firestore (with Persistent Local Cache)
• Cloud AI: Firebase AI Logic SDK (gemini-3.5-flash-lite)
• On-Device LLM: Google MediaPipe Tasks GenAI (LlmInference)
• Document Processing: Apache PDFBox Android, Android PdfRenderer, Markwon

🚀 Setup & Installation

1. Clone the repository:bash
git clone https://github.com/emanfatima621/CampusMate-AI.git
Use code with caution.
3. Open in Android Studio (Ladybug or newer recommended) and sync Gradle.
4. Firebase Configuration:
	• Create a project in the Firebase Console.
	• Enable Authentication (Email/Password & Google Sign-In), Cloud Firestore, and Firebase AI Logic (Gemini API).
	• Download google-services.json and place it inside the app/ directory.
5. Optional Offline Neural Model Setup:
	• Download a MediaPipe-compatible .task bundle (e.g., Qwen2.5-0.5B-Instruct from litert-community on Hugging Face) onto your Android device.
	• Inside the app, open AI Study Copilot and tap Offline AI: Instant Mode (Tap to Load .task) to import the model.
6. Build & Run on an Android device (API 26+ recommended).
