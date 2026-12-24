# Installation Guide

1. **Install APK:** Transfer `release/LocalMind.apk` to an ARM64-v8a Android device (Android 8.0 / API 26+) and install it.
2. **Import Department Documents:** Open the **Documents** tab, tap **Import**, and select `.pdf`, `.txt`, or `.docx` files from device storage.
   - Files are copied privately into `filesDir/documents/` with SHA-256 deduplication.
   - Scanned image-only PDFs are detected and flagged as unsupported (OCR is not included in v1.0).
3. **Import Local LLM (Optional for Synthesis):**
   - Download **`Qwen2.5-0.5B-Instruct Q4_K_M`** (~400–491 MB, Apache-2.0) or **`SmolLM2-360M-Instruct Q4_K_M`** (~270 MB, Apache-2.0) GGUF on a computer and copy it to your phone.
   - Open **Settings → Import GGUF**, choose the file, then tap **Load**.
   - Without a loaded model, LocalMind still works in **extractive offline mode** returning cited passages directly.
4. **Ask Questions:** Switch to the **Chat** tab and ask questions in airplane mode.
