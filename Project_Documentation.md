# VeritasAI - Brief Project Documentation

## 1. Executive Summary
**VeritasAI** is a comprehensive, AI-powered Android application designed to protect users from the growing threat of digital fraud. By combining on-device machine learning with advanced cloud-based LLM analysis, VeritasAI provides instant, explainable verdicts—classifying content as **Real**, **Suspicious**, or **Fake**—across multiple media types including SMS, missed calls, images, audio, and video.

## 2. Core Problem & Objective
*   **Problem:** The surge in sophisticated digital scams (phishing SMS, international premium rate missed calls, deepfake media, and voice cloning) targeting mobile users, particularly in India. Existing solutions are siloed (e.g., Truecaller for calls only) and often lack explanation.
*   **Objective:** To create a unified, privacy-first security hub on mobile devices that analyzes multi-modal content and empowers users with clear, actionable trust scores and explanations.

## 3. Key Features
*   **Multi-Modal Unified Scanning:**
    *   **Text & SMS:** Detects phishing links, false urgency, and bank fraud patterns.
    *   **Image & Video:** Scans metadata and visual cues for deepfakes and digital manipulation.
    *   **Audio:** Analyzes for AI-generated voice cloning.
    *   **Call Logs:** Identifies known spam and high-risk international numbers.
*   **Explainable AI (XAI):** Rather than a simple binary "Spam/Not Spam" label, the app provides a 0-100 Confidence Score and a simple English explanation of *why* the content was flagged (e.g., "Contains a suspicious URL designed to mimic SBI").
*   **Hybrid Analysis System:**
    *   **Offline Mode:** Critical SMS and text scans run instantly offline using a local TensorFlow Lite model.
    *   **Cloud Mode:** Complex reasoning and media metadata analysis leverage cloud-based LLMs for high accuracy.
*   **Cloud History & Dashboard:** Securely logs past scans and provides users with a central dashboard showing total threat statistics (Scans, Threats Found, Safe Items).

## 4. System Architecture & Tech Stack
The project follows a modern, scalable client-server architecture:

### 4.1 Frontend (Mobile App)
*   **Platform:** Android (Minimum SDK 26, Target SDK 35).
*   **Language & UI:** Kotlin, Jetpack Compose (Material 3 with custom Glassmorphism aesthetics).
*   **Architecture:** MVVM (Model-View-ViewModel) with Kotlin Coroutines for asynchronous operations.

### 4.2 Backend & Data Storage
*   **Platform:** Supabase (PostgreSQL).
*   **Authentication:** Supabase Auth (Email/Password, Google, GitHub, Facebook OAuth integration).
*   **Database:** `scan_results` table with Row Level Security (RLS) ensuring users can only access their personal scan history.
*   **Session Management:** `DataStore` for persistent authentication tokens.

### 4.3 AI & Machine Learning Pipeline
*   **Edge ML (On-Device):** TensorFlow Lite (`.tflite`). Custom-trained NLP model (`train_sms_model.py`) deployed locally for offline text/SMS classification and TF-IDF vocabulary mapping.
*   **Cloud AI API:** OpenRouter API dynamically routing to advanced LLMs (e.g., Gemini / Google models) for deep contextual analysis and plain-text reasoning generation.

## 5. Security & Privacy
*   **Data Minimization:** Scan content is only transmitted to the cloud AI when explicitly requested by the user, and API prompts are strictly scoped.
*   **Row Level Security (RLS):** Supabase database policies ensure robust data segregation between user accounts.
*   **Fallback Protections:** For anonymous (unregistered) users, the app functions purely via local classification and does not enforce cloud history syncing, ensuring zero-footprint usage capabilities.

## 6. Future Roadmap
*   **System Integration:** Deep integration into Android's default dialer and messaging receivers for automatic, background threat interception.
*   **Localization:** Expanding the local ML models to accurately detect fraud syntax in native Indian languages (Hindi, Tamil, Telugu, etc.).
*   **Enterprise API:** Exposing the hybrid analysis engine as a B2B API endpoint for businesses to filter user-generated content for deepfakes.
