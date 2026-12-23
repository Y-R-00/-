<div align="center">
  <img src="https://i.postimg.cc/mgF69RnC/yr-00.png" alt="Glock Yousivar Emblem" width="140" />
  <h1>𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑</h1>
  <p><strong>Autonomous Android AI Platform — Cloud, Multi-Provider, Hybrid RAG & On-Device Inference</strong></p>
  <p>
    <a href="https://github.com/OWNER/REPO/actions/workflows/android-release.yml"><img src="https://img.shields.io/github/actions/workflow/status/OWNER/REPO/android-release.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI%20Build" alt="Workflow Status" /></a>
    <a href="https://github.com/OWNER/REPO/releases/latest"><img src="https://img.shields.io/github/v/release/OWNER/REPO?style=for-the-badge&logo=android&logoColor=white&label=Latest%20Release&color=22D3EE" alt="Latest Release" /></a>
    <a href="https://github.com/OWNER/REPO/releases/latest"><img src="https://img.shields.io/badge/Download-Direct%20APK-34D399?style=for-the-badge&logo=android&logoColor=white" alt="Direct APK Download" /></a>
    <img src="https://img.shields.io/badge/AI-Gemini%20%7C%20Ollama%20%7C%20OpenAI%20%7C%20llama.cpp-818CF8?style=for-the-badge" alt="AI Engines" />
    <img src="https://img.shields.io/badge/License-MIT-34D399?style=for-the-badge" alt="License" />
  </p>
</div>

---

## Overview

**𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑** is a production-ready native Android AI platform built with **Kotlin**, **Jetpack Compose (Material 3)**, **Firebase (Auth, Firestore, App Check, AI Logic)**, **Room**, **DataStore**, and **OkHttp**. It brings together cloud Gemini reasoning, multi-server load-balanced Ollama clusters, OpenAI-compatible APIs, local Hybrid RAG knowledge bases, a complete RBAC Admin Panel, Arena evaluations, bilingual **Arabic (RTL) / English (LTR)** UI, Dark/Light themes, and on-device AI readiness (**Android AICore / Gemini Nano** and **llama.cpp**).

- **Official Project Image:** `https://i.postimg.cc/mgF69RnC/yr-00.png`
- **Official Welcome Video:** `https://files.catbox.moe/f7cxnk.mp4`
- **Official Showcase Website:** [`index.html`](./index.html)

---

## Key Features

### 1. Admin Control Panel (Admin Role Only)
- **Operations:** Users & RBAC Roles (`ADMIN`, `USER`, `PENDING`), Work Groups with granular feature flags, Evaluations & Feedback, Pipelines/Filters/Actions toggles, and live Runtime Logs.
- **System Settings:** Sign-Up toggle, Default Role, hashed User API Key generator, Community Integration, Announcement Banners (`INFO`/`WARN`/`MAINT`), Slack/Discord/Telegram Webhooks with Test Ping, Multi-Server Ollama Load Balancing + Discover/Pull/Delete, OpenAI-Compatible API connectors (OpenAI, OpenRouter, Groq, vLLM, LiteLLM), Custom Models Registry, RAG parameters, Web Search engines, Image/STT/TTS config, full JSON Export/Import Backup, and Visual Identity / Accent customization.

### 2. Chat, Multimodal & Rich Output
- Real-time streaming chat backed by Firestore (`users/{uid}/chats/{chatId}/messages`).
- Search, Pin, Archive, Delete, Export JSON, and Import JSON chat history.
- Rich Markdown rendering: headings, quotes, lists, syntax-highlighted **Code Blocks** with one-tap Copy, **LaTeX** math cards, and native Compose **Canvas Charts**.
- Zero-permission Android Photo Picker image attachments (`PickVisualMedia`), SAF file attachments (`OpenDocument`), Speech-to-Text (`RECORD_AUDIO`), and bilingual Text-to-Speech.
- Built-in & custom **Prompts Library** with `/shortcut` insertion.

### 3. Knowledge Bases & Hybrid RAG
- Import TXT, MD, CSV, JSON, and PDF files via SAF.
- Configurable **Chunk Size** and **Chunk Overlap** indexed in **Room** (`glock_yousivar_rag.db`).
- Normalized TF vector embeddings, **Hybrid Search** (Keyword + Cosine Similarity), optional **Reranking**, and inline `[S#]` citations.

### 4. On-Device AI Integration
- **Android AICore (Gemini Nano):** Real device probe (`Build.VERSION.SDK_INT >= 34` and `com.google.android.aicore` availability check) with automatic graceful fallback to Cloud Gemini (`gemini-3.5-flash-lite`) when hardware lacks AICore.
- **llama.cpp (`Qwen2.5-1.5B-Instruct Q4_K_M`):** Configured with `use_mmap = true`, ChatML prompt template formatter (`<|im_start|>...<|im_end|>`), context window & thread controls, ABI/RAM diagnostics, and SAF `.gguf` model selector.

### 5. Arena & Leaderboard
- Run side-by-side comparisons between two live models, vote for the winner, submit thumbs ratings & tags, and view the live Firestore Leaderboard.

---

## Project Architecture

```text
├── app/
│   └── src/main/java/com/example/
│       ├── MainActivity.kt              # App Check init, edge-to-edge, Auth/Video gating
│       ├── core/                        # AppCheck, Constants, AppStrings (AR/EN), DataStore, Errors
│       ├── data/model/                  # Firestore & Domain models (@Keep/@IgnoreExtraProperties)
│       ├── data/local/                  # Room database for RAG chunks, docs & logs
│       ├── data/repository/             # FirestoreRepository (named DB, RBAC, Result<T>)
│       ├── ai/                          # GeminiAiClient, ExternalProvidersClient, RagEngine,
│       │                                # OnDeviceAiManager, WebSearch/Webhook/Pipeline, VoiceManager
│       └── ui/                          # Theme, WelcomeVideo, Auth, Chat, Knowledge, Arena, Admin, Developer
├── firebase-blueprint.json              # Schema IR
├── firestore.rules                      # Hardened zero-trust RBAC rules
├── firestore.test.js                    # JS Emulator rules tests
├── index.html                           # Bilingual official showcase website
├── README.md                            # Complete documentation
└── LICENSE                              # MIT License
```

---

## Build & Setup Instructions

### Requirements
- Android Studio (latest stable) with AGP 9.x & JDK 11+
- Android device or emulator (API 24+ minSdk, API 34+ for AICore probe)
- Firebase project (pre-provisioned via `app/google-services.json` & `firebase_applet_config.xml`)

### Build APK
```bash
./gradlew :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### Run Tests
```bash
./gradlew :app:testDebugUnitTest
# Firestore security rules test (requires Firebase CLI & Node):
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

### External Service Configuration (No Hardcoded Keys)
- **Cloud Gemini (Firebase AI Logic):** Requires **no API key**; attested automatically via Firebase App Check.
- **Ollama:** Start Ollama locally (e.g. `http://10.0.2.2:11434` on emulator or LAN IP) and add URLs inside **Admin → Models**.
- **OpenAI / OpenRouter / Groq / vLLM / LiteLLM:** Enter Base URL and API key inside **Admin → Models** (stored strictly locally in app DataStore, never bundled in APK).
- **Web Search:** DuckDuckGo Instant Answer works out of the box with no key. Brave / Tavily / SearXNG endpoints & keys are configured in **Admin → Web**.
- **llama.cpp Native Inference:** Import `Qwen2.5-1.5B-Instruct-Q4_K_M.gguf` via SAF in **Admin → Branding** and pair with a compiled native `libllama.so` JNI module for offline token generation (`use_mmap = true`).

---

## Automated GitHub Releases & CI/CD

Every push to `main`, version tag (`v*.*.*`), or manual **Actions → Android Release Build & Publish** run automatically builds a minified, resource-shrunk APK (`GLOCK_YOUSIVAR-<version>-release.apk`), generates `SHA256SUMS.txt`, uploads workflow artifacts, and publishes a bilingual (Arabic + English) **GitHub Release** with attached APK assets.

> **Badge URLs:** Replace `OWNER/REPO` in the badges at the top of this file with your GitHub username and repository name after syncing.

### Required GitHub Secrets

Configure these under **Settings → Secrets and variables → Actions → New repository secret**:

| Secret Name | Required | Description |
| --- | :---: | --- |
| `GOOGLE_SERVICES_JSON` | Recommended | Full JSON contents of `app/google-services.json` from Firebase Console (written during CI; never committed to Git). |
| `KEYSTORE_BASE64` | Optional (fallback included) | Base64-encoded release keystore (`.jks` / `.keystore`). If omitted, CI generates a temporary self-signed keystore so builds still succeed. |
| `KEYSTORE_PASSWORD` | Required with `KEYSTORE_BASE64` | Password for the release keystore store (`storePassword`). |
| `KEY_ALIAS` | Required with `KEYSTORE_BASE64` | Key alias inside the keystore (if different from `upload`, CI safely aligns the ephemeral copy's alias while keeping identical keys & SHA fingerprints). |
| `KEY_PASSWORD` | Required with `KEYSTORE_BASE64` | Password for the signing key (`keyPassword`). |

Generate `KEYSTORE_BASE64` locally without committing your keystore:
```bash
# macOS / Linux
base64 -w 0 release.keystore > keystore.b64
# Windows (PowerShell)
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore")) | Set-Content keystore.b64
```

### Triggering Releases
- **Push to `main`:** Publishes a pre-release tagged `nightly-<run_number>` (`GLOCK_YOUSIVAR-1.0.<run_number>-release.apk`).
- **Push version tag (`git tag v1.2.0 && git push origin v1.2.0`):** Publishes a full latest release tagged `v1.2.0`.
- **Manual run:** **Actions → Run workflow** with an optional custom version input.

### Signing Note & Compatibility
- The existing `signingConfigs` (`release` and `debugConfig`) in `app/build.gradle.kts` remain preserved for compatibility with local and cloud builders.
- The workflow exports both `KEYSTORE_FILE`/`KEYSTORE_PASSWORD`/`KEY_ALIAS`/`KEY_PASSWORD` and `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_PASSWORD`.
- Gradle Wrapper remains pinned to **Gradle 9.3.1** (required for **AGP 9.1.1**).

---

## Developer Information

**Yousef Shaheen**

- **Gmail:** [shaheen.group000@gmail.com](mailto:shaheen.group000@gmail.com)
- **Yahoo:** [shaheen.group000@yahoo.com](mailto:shaheen.group000@yahoo.com)
- **TikTok:** https://www.tiktok.com/@zix8ii?_r=1&_d=f3c01a6371bii9&sec_uid=
- **Facebook:** https://www.facebook.com/share/19u4QUKFTL/
- **Snapchat:** https://www.snapchat.com/add/fi1_oo?share_id=ez2rePla17Q&locale=ar-JO
- **Telegram:** https://t.me/B0SS_S1
- **Instagram:** https://www.instagram.com/55.0?cplk=cGNucHY5bzlxYzl0
- **WhatsApp:** https://wa.link/lc6f5w
- **X:** https://x.com/You_sh94
- **Threads:** https://www.threads.com/@1.0_v_?invite=0
- **LinkedIn:** https://www.linkedin.com/in/yousef-z-445aba414?utm_source=share_via&utm_content=profile&utm_medium=member_android
- **Discord:** https://discord.gg/kgwKFPTmZE
- **YouTube:** https://youtube.com/@shaheenos?si=zhAQOa0MO2K6jKiS

---

## License

Released under the [MIT License](./LICENSE) © 2026 Yousef Shaheen (𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑).
