<h1 align="center">VeritasAI 🛡️</h1>

<p align="center">
  <strong>Your personal AI shield against deception, deepfakes, and digital fraud.</strong>
</p>

<p align="center">
  Built for Android, VeritasAI is a unified, privacy-first security platform that analyzes SMS, missed calls, texts, images, and audio/video media to protect users from the exploding threat of digital scams in India. 
</p>

---

## 🌟 Key Features

*   **Multi-Modal Unified Scanning:** Don't use 4 different apps for security. VeritasAI analyzes Text, SMS, Calls, Images, Audio, and Video in one place.
*   **Explainable AI (XAI):** Doesn't just give a binary "Spam" label. It provides a **0-100 Confidence Score** and a simple English explanation of *why* the content is dangerous (e.g., *“Contains a suspicious URL designed to mimic SBI.”*).
*   **Hybrid AI Architecture:** 
    *   **Edge ML (Offline):** Core Text and SMS scam detection runs entirely offline using a custom-trained local TensorFlow Lite model—zero latency and complete privacy.
    *   **Cloud LLMs (Online):** Complex media metadata reasoning and deep-context analysis leverage the OpenRouter API (Gemini/Llama).
*   **Cloud Synchronized History:** Securely logs your past scans to a centralized dashboard using Supabase, protected by robust Row Level Security (RLS).
*   **Glassmorphism UI:** Built with modern Android Jetpack Compose for a sleek, highly intuitive user experience. 

## 🏗️ Technology Stack

*   **Mobile Frontend:** Android (Kotlin), Jetpack Compose
*   **Backend & Auth:** Supabase (Auth, PostgreSQL DB, RLS)
*   **Cloud Intelligence:** OpenRouter API
*   **On-Device Machine Learning:** TensorFlow Lite (`.tflite`), Scikit-learn (for python training pipelines)
*   **Data Serialization:** Kotlinx Coroutines & Serialization, Ktor

## 🚀 Getting Started

To run this project locally, you will need to set up your own Supabase project and OpenRouter API key.

### Prerequisites
*   Android Studio (Ladybug or newer recommended)
*   A free [Supabase](https://supabase.com/) account
*   An [OpenRouter](https://openrouter.ai/) API Key

### Installation

1.  **Clone the Repository**
    ```bash
    git clone https://github.com/muzamilaminmir/Veritas-AI.git
    cd Veritas-AI
    ```

2.  **Configure API Keys & Environment Variables**
    Create a `local.properties` file in the root directory (this file is gitignored safely) and add your keys:
    ```properties
    SUPABASE_URL=YOUR_SUPABASE_PROJECT_URL
    SUPABASE_ANON_KEY=YOUR_SUPABASE_ANON_KEY
    OPEN_ROUTER_API_KEY=YOUR_OPEN_ROUTER_API_KEY
    ```

3.  **Setup Supabase Database**
    Navigate to the Supabase SQL Editor and run the commands found in `supabase_setup.md` to create the `scan_results` table and strictly configure the Row Level Security (RLS) policies.

4.  **Build and Run**
    Sync the project with Gradle files in Android Studio and run it on an emulator or a physical device targeting API 26+.

## 🧠 Local AI Model Training

If you wish to modify or improve the offline text detection model, the Python training pipeline is included in the project root:

1.  Place your classified message datasets inside `sms and message dataset/spam_parsed.csv`.
2.  Run the TF-IDF and Neural Network training script:
    ```bash
    python train_sms_model.py
    ```
3.  The script will automatically export a new `sms_spam_detector.tflite` model and `tfidf_vocab.json` directly to the Android app's `assets/` folder.

## 🤝 Contributing & Roadmap
VeritasAI is actively expanding. The future roadmap includes deep OS dialer-level integration, automated background SMS hooks, text-to-speech warnings, and custom NLP models for regional Indian languages (Hindi, Marathi, Tamil, etc.). 

Read the full long-term vision in `VeritasAI_Future_Roadmap.md`.

---
<h2 align="center">Developed By — Team Unity</h2>

**VeritasAI** was developed by **Team Unity** as part of a hackathon project to create an AI-powered multimodal fraud and misinformation detection system.

### Team Members & Roles

*   **Muzamil Mir — Lead Developer & Team Leader**
    *   Led the overall project development and implementation.
    *   Designed the system architecture and integrated AI models.
    *   Developed the Android application using Kotlin and Jetpack Compose.
    *   Coordinated team tasks and ensured successful project completion.

*   **Aditya Yadav — Data Research & Dataset Specialist**
    *   Researched fraud patterns and misinformation trends.
    *   Collected and prepared datasets for SMS, call, image, and media fraud detection.
    *   Supported testing and validation of AI detection logic.

*   **Simar Kaur — Idea Lead & Design Contributor**
    *   Played a key role in selecting the project idea and defining its objectives.
    *   Contributed to system concept, feature planning, and workflow design.
    *   Helped shape the overall user experience and application vision.
