# LocalMind — Offline Department AI for Android

**LocalMind** (`com.localmind.departmentai`) is an open-source, **100% offline** Android RAG (Retrieval-Augmented Generation) chatbot that answers questions **exclusively** from locally imported department documents (`.pdf`, `.txt`, `.docx`).

## Key Guarantees
- **Zero `INTERNET` permission** — operates completely offline in airplane mode.
- **Strict Grounding** — when evidence is insufficient, responds with:
  > `I couldn't find this information in the department documents provided.`
- **Verifiable Citations** — preserves 1-indexed PDF page numbers (`[Document.pdf, p. X]`) and section/chunk references for TXT/DOCX.
- **Conflict Detection** — flags numeric and policy-polarity disagreements across retrieved sources.
- **On-Device LLM via `llama.cpp` (`b5999`)** — compiled via Android NDK + CMake (`arm64-v8a`) with an extractive offline fallback when no GGUF model is loaded.

## Recommended Local Models (Imported via SAF)
| Model | Quantization | Approx. Size | License | Best For |
| --- | --- | --- | --- | --- |
| **`Qwen2.5-0.5B-Instruct`** *(Default recommendation)* | `Q4_K_M` | ~400–491 MB | Apache-2.0 | Stronger RAG instruction following & citation adherence on ≥4 GB RAM phones |
| **`SmolLM2-360M-Instruct`** *(Low-RAM fallback)* | `Q4_K_M` | ~270 MB | Apache-2.0 | Faster CPU inference on older/low-memory ARM64 devices |

> **Note:** Models are **not** bundled in the APK. Import any compatible `.gguf` model via **Settings → Import GGUF**. Model licenses are separate from the LocalMind Apache-2.0 app license.

## Architecture
- **UI:** Jetpack Compose + Material 3 (Light/Dark theme, 3 tabs: `Chat`, `Documents`, `Settings`)
- **Storage & Retrieval:** SQLite **FTS5** (`bm25()`) with automatic fallback to `FTS4` and normalized token-overlap scoring
- **Document Extraction:**
  - `PDF`: `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0), page-by-page with scanned-PDF detection
  - `DOCX`: lightweight pure-Kotlin `ZipFile` + `XmlPullParser` (`word/document.xml`)
  - `TXT`: streaming UTF-8/BOM-aware reader
- **Inference:** `llama.cpp` (`b5999`, MIT) via JNI (`liblocalmind_llama.so`), 16 KB page-aligned

## Build
```bash
gradle :app:testDebugUnitTest :app:assembleRelease
```
The signed release APK is copied to `release/LocalMind.apk`.

## License
Apache License 2.0 — see [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
