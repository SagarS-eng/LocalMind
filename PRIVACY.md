# Privacy Policy

LocalMind is designed to be **100% offline by architecture**:
- The app declares **zero `INTERNET` permission** in `AndroidManifest.xml`.
- No cloud AI SDKs, analytics, crash reporters, ads, or telemetry libraries are included.
- Imported documents, SQLite FTS5 indexes, chat history, and GGUF models remain strictly inside app-private storage (`filesDir/` and app SQLite DB).
- You can delete individual documents, models, or clear all conversations anytime inside the app.
