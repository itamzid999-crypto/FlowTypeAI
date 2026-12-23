# FlowType AI — Native Android Voice Typing Assistant

FlowType AI is a native Android application built with Kotlin, Jetpack Compose, Material 3, a Foreground Service floating overlay (`SYSTEM_ALERT_WINDOW`), `AccessibilityService` cross-app text insertion, `SpeechRecognizer` live dictation, and configurable AI Smart Cleanup.

## Architecture & Phases Included

- **Phase 1 — Project Structure & UI**: Complete Gradle Kotlin DSL project targeting Android 10 (API 29) through Android 15 (API 35), iOS 27-inspired glassmorphism design system, Dark AMOLED and Light themes, and tabbed Home / Test Lab / History / Settings interface.
- **Phase 2 — Floating Bubble & Permissions**: `OverlayBubbleService` foreground service (`FOREGROUND_SERVICE_TYPE_MICROPHONE`), Minmin-inspired draggable cloud bubble with edge snapping, persisted bubble coordinates, show/hide controls, and runtime permission orchestration.
- **Phase 3 — Voice Recognition & Language Selector**: `FlowSpeechManager` wrapping Android `SpeechRecognizer` with live RMS audio waveform bars, partial transcription updates, error handling, and a persistent 2x2 top language selector (`বাংলা`, `English`, `Banglish`, `বাংলা + English`) that switches without closing the popup. Includes `BanglishTransliterator` for immediate offline phonetic Romanization of Bengali speech.
- **Phase 4 — AI Smart Cleanup**: `AiCleanupEngine` supporting Raw Text and Improved Text modes, grammar/spelling/punctuation cleanup, filler word removal, strict script preservation, and zero automatic translation. Configurable via an HTTPS proxy endpoint so no API secrets are ever embedded in the APK.
- **Phase 5 — Cross-App Text Insertion**: `FlowTypeAccessibilityService` inserting confirmed text into focused editable fields via `ACTION_SET_TEXT` with a clipboard `ACTION_PASTE` fallback, clear error messages when a field is unsupported, and zero automatic message submission.
- **Phase 6 — Cloud APK Build**: `.github/workflows/build-apk.yml` ready to compile a debug APK in GitHub Actions and publish it as a downloadable artifact.

## Project Structure

```
FlowTypeAI/
├── .github/workflows/build-apk.yml
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/flowtype/ai/
│       │   ├── FlowTypeApp.kt
│       │   ├── ai/AiCleanupEngine.kt
│       │   ├── data/local/PreferencesRepository.kt
│       │   ├── data/model/
│       │   │   ├── AppSettings.kt
│       │   │   ├── LanguageMode.kt
│       │   │   └── TranscriptRecord.kt
│       │   ├── service/
│       │   │   ├── FlowTypeAccessibilityService.kt
│       │   │   └── OverlayBubbleService.kt
│       │   ├── speech/
│       │   │   ├── BanglishTransliterator.kt
│       │   │   └── FlowSpeechManager.kt
│       │   └── ui/
│       │       ├── MainActivity.kt
│       │       ├── components/
│       │       │   ├── FloatingVoicePopup.kt
│       │       │   └── GlassComponents.kt
│       │       ├── screens/MainScreen.kt
│       │       └── theme/Theme.kt
│       └── res/
│           ├── drawable/
│           ├── mipmap-anydpi-v26/
│           ├── values/
│           └── xml/accessibility_service_config.xml
├── build.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml
├── local.properties.example
└── settings.gradle.kts
```

## Export to GitHub & Build APK in the Cloud

1. Download the project ZIP from FlowType AI Studio (or copy the `android-project/` folder) and extract it locally.
2. Create a new GitHub repository (public or private).
3. Push the extracted project root (the folder containing `settings.gradle.kts` and `.github/`):
   ```bash
   git init
   git add .
   git commit -m "Initial FlowType AI native Android project"
   git branch -M main
   git remote add origin https://github.com/<your-username>/<your-repo>.git
   git push -u origin main
   ```
4. (Optional) Add your AI cleanup proxy URL as a repository secret: **Settings > Secrets and variables > Actions > New repository secret** named `FLOWTYPE_API_PROXY_URL` pointing to your HTTPS backend endpoint (for example, your deployed FlowType AI server `/api/cleanup`).
5. Open the **Actions** tab on GitHub. The **Build FlowType AI Debug APK** workflow runs automatically on push (or trigger it manually with **Run workflow**).
6. When the build completes, open the workflow run and download `FlowTypeAI-debug-apk` from **Artifacts**.
7. Unzip and install `app-debug.apk` on an Android 10+ (API 29+) device.

## AI API Setup & Security

FlowType AI never hardcodes API keys inside the APK or source code.

1. Deploy a small HTTPS proxy endpoint that accepts `POST` JSON:
   ```json
   {
     "text": "raw dictation text",
     "language": "BANGLISH",
     "mode": "IMPROVED"
   }
   ```
   and returns:
   ```json
   {
     "cleanedText": "processed text",
     "provider": "gemini"
   }
   ```
2. Set `FLOWTYPE_API_PROXY_URL` in either:
   - `local.properties` for local Android Studio builds,
   - GitHub Actions Secrets for cloud APK builds, or
   - inside **FlowType AI > Settings > AI Cleanup Proxy URL** at runtime on your device.
3. Keep all LLM provider API keys exclusively on the server side of your proxy.

## Privacy & Permissions

- `RECORD_AUDIO`: Used strictly when the user taps the microphone/bubble to dictate. No hidden background recording.
- `SYSTEM_ALERT_WINDOW`: Renders the movable floating bubble and glassmorphism popup over other apps.
- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MICROPHONE`: Keeps the overlay bubble responsive with a persistent visible notification.
- `AccessibilityService`: Reads only the currently focused editable node on Confirm to insert text via `ACTION_SET_TEXT` (or clipboard `ACTION_PASTE` fallback). Never auto-submits messages and never scrapes unrelated screen content.
- `POST_NOTIFICATIONS`: Shows the active foreground service notification on Android 13+.
- Recording history is stored locally on-device only and can be disabled or wiped at any time in **Settings**.

## Verification Note

This repository was generated as complete Android Studio source code. It has not been executed on a physical Android device or compiled inside an Android emulator in this web workspace; run the GitHub Actions workflow or open it in Android Studio Ladybug+ (JDK 17, Android SDK 35) to compile and test on-device.
