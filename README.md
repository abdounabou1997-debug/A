# Sarah AI (`com.aistudio.sarahai.kqzxvm`)

Android Kotlin + Jetpack Compose personal AI assistant built around a **Google-authenticated Neural Portal** (`AuthScreen`) and a unified single-surface interactive workspace (`SarahHubScreen` + `SarahStageHost` powered by `SceneDirector`).

## Stack & Toolchain

- **Android Gradle Plugin**: `9.1.1`
- **Gradle**: `9.3.1` (`gradle/wrapper/gradle-wrapper.properties`)
- **Kotlin**: `2.2.10` (`gradle/libs.versions.toml`)
- **Compile / Target SDK**: `36` (`minSdk = 24`)
- **JDK**: `21` (Robolectric's Android SDK 36 tests refuse to run on Java 17)

## Repository Layout

- `app/` — Android application (`com.example` namespace, `com.aistudio.sarahai.kqzxvm` applicationId)
  - `app/src/main/java/com/example/ai/v2/` — `ThermalGovernor`, `NetworkGate`, `SarahToolRegistry` (20-tool schema), `ProsodyPlanParser`, `SassPersonaEngine`, `SceneDirector` (17 scenes), `HybridCognitiveEngine`, `SarahBenchRunner`
  - `app/src/main/java/com/example/ai/` — `SarahNeuralEngine`, `SarahCognitiveOrchestrator`, `MaxBlackVoiceSynthesizer`, `VoiceInteractionPipeline`, `CameraVisionPipeline`, `OnDeviceObjectDetector`, `RoomKnowledgeGraphLinker`
  - `app/src/main/java/com/example/controller/` — DualShock 4 driver & `SarahControllerAccessibilityService`
  - `app/src/main/java/com/example/integrations/` — `WebResearchTool`, `GitHubService`, `OnionResearchAgent`, `SarahFileStudio`, `StorageIndexer`
  - `app/src/main/java/com/example/ui/` — `AuthScreen`, `SarahHubScreen`, `SarahStageHost`, `SarahApp`, `SarahViewModel`
- `scripts/fetch_native.sh` — Workstation/Colab prebuilt fetcher for `llama.cpp`, `sherpa-onnx`, and GGUF model manifest
- `tools/specialize/` — Offline LoRA dataset builder (`build_dataset.py`) and trainer (`train_lora.py`) for Qwen3-0.6B / 1.7B
- `.github/workflows/` — GitHub Actions CI (`android.yml`) and APK artifact verification (`main.yml`)

## Local Build & Tests

1. Decode the debug keystore (first run outside AI Studio):
   ```bash
   base64 -d debug.keystore.base64 > debug.keystore
   ```
2. Run local JVM & Robolectric tests:
   ```bash
   ./gradlew :app:testDebugUnitTest \
     --tests "com.example.ai.*" \
     --tests "com.example.ui.*" \
     --tests "com.example.controller.*" \
     --tests "com.example.core.*" \
     --tests "com.example.integrations.*" \
     --tests "com.example.data.local.*" \
     --tests "com.example.data.sync.*" \
     --tests "com.example.appscli.*" \
     --tests "com.example.headtracking.*" \
     --tests "com.example.shortcuts.*" \
     --tests "com.example.Example*"
   ```
3. Build Debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`.
