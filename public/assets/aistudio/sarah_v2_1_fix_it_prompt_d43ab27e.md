# Sarah AI v2.1: Fix-It and Upgrade Prompt for the AI Studio Agent

Paste this whole file to the agent, together with the patched project zip (`sarah-ai-v2.1-patched.zip`). Keep `public/assets/aistudio/sarah_v2_implementation_plan_*.md` in the repo: it is the product plan this prompt builds on, and this prompt wins wherever the two disagree.

---

## 0. Ground rules (read first, obey throughout)

1. **Read before you write.** Open the files named in each task, confirm the evidence yourself, then change code. If the evidence no longer matches, say so and adapt.
2. **Build gate.** After every task run `gradle :app:assembleDebug` and `gradle :app:testDebugUnitTest`. A task is done only when both pass. Never delete or weaken a test to make it pass. Fix the cause.
3. **No invented numbers.** Latency, tokens per second, memory and accuracy figures must come from a real run on the target device or from a test you executed. If you could not measure something, write "not measured".
4. **Do not touch** the `signingConfigs` or the `signingConfig` assignments in `app/build.gradle.kts` (AI Studio needs them). Never commit secrets, keys or tokens. Never print a key in logs or in your report.
5. **No dynamic code loading.** Tier C tools stay blocked (accessibility control, mass auto-send, payments, app installs, arbitrary shell).
6. **Small, reviewable steps.** One task at a time, in the order below. After each task report: files changed, tests added, commands run with results, deviations, remaining risks.
7. **Stay in scope.** Do not refactor or restyle anything a task does not name.
8. **Ask before deleting product features** the owner may care about (quantum, controller hub, onion research). Isolate them behind a build flavor instead, as described in Task 6, unless told otherwise.

## 1. Target and product goals

- **Device:** TECNO Spark 40C, Helio G81 (2x Cortex-A75 + 6x Cortex-A55, Mali-G52, no usable NPU), 8 GB physical RAM (the extra 8 GB in HiOS is virtual memory on flash and must be ignored), 256 GB storage, HiOS 15.1.2 (Android 15 assumed; log `Build.VERSION.SDK_INT`). Budget phone that throttles: every feature must degrade gracefully.
- **Stack:** Kotlin 2.2.10, AGP 9.1.1, Gradle 9.3.1, JDK 17, compile/target SDK 36, minSdk 24, Compose, Room, Firebase (Auth, Firestore, AI Logic, App Check), CameraX, ML Kit.
- **Product:** sign up with Google or email, then talk to Sarah in one interface that changes shape (scenes) to fit the task. Default personality is "Sass mode" (dry, quick, sarcastic, loyal), dropping all jokes on serious topics. Privacy-first: a provable Local-Only mode. Works offline with a real on-device model. Competitive voice. English and French first.
- **Performance budgets:** peak resident memory at most 2.2 GB, typical at most 1.5 GB. End of speech to first audio at most 1 s for Lane 0 (reflex), at most 3 s for Lane 1, at most 6 s for the first sentence of Lane 2. These are targets to measure, not promises.

## 2. State of the code (verified by static review; nothing was built or run)

| Area | Finding | Evidence |
|---|---|---|
| Brain | Online answers come from Gemini through Firebase AI Logic. Offline falls back to a Markov generator and canned lines. There is no on-device LLM. | `ai/v2/SarahGeminiHybridBrain.kt` (`MODEL_FAST = "gemini-3.8-flash"`, `MODEL_DEEP = "gemini-4-argon"`, both real Firebase AI Logic models); cloud-first branch in `ai/SarahCognitiveOrchestrator.kt` around line 714 (`if (online && !settings.localOnlyMode)`); fallback in `SarahNeuralEngine.generateMarkovInsight` and `MaxBlackPersonaEngine` |
| Native LLM | The probe loads `sarah_llm_jni`, which does not exist. No NDK, CMake, `.so`, `.gguf` or `.onnx` is in the project. | `NativeLlmBridgeProbe` in `ai/v2/SarahV2EngineContracts.kt`; no `externalNativeBuild` or `abiFilters` in `app/build.gradle.kts`; `scripts/fetch_native.sh` is a host-side helper that nothing uses |
| Voice | Turn-based Android `SpeechRecognizer` and stock Android `TextToSpeech` (pitch 0.90, rate 0.97). No streaming, no VAD, no sentence-chunked TTS, no barge-in. | `ai/VoiceInteractionPipeline.kt`, `ai/MaxBlackVoiceSynthesizer.kt` |
| Auth | Google-only, no guest mode. Email/password was removed, although the product requires Google or email. | `ui/auth/AuthScreen.kt`, `ui/auth/GoogleSignInHelper.kt` |
| Local-Only truthfulness | Two `NetworkGate` classes exist; only `ai/v2/NetworkGate.kt` is used (`core/security/NetworkGate.kt` is dead). Ungated network code: `data/cloud/SarahCloudRepository.kt`, `integrations/GitHubIntegrationTool.kt`, `integrations/OnionResearchAgent.kt`. The three D3 WebViews load `https://cdn.jsdelivr.net/npm/d3@7/...`, so the memory map breaks offline and leaks requests that the "0B" counter cannot see. | `assets/sarah_d3_*.html`, `ui/components/NeuralMemoryD3Dashboard.kt`, `ui/components/D3MemoryGrowthTrendsCard.kt` |
| Cloud privacy | Recalled memories and knowledge-graph facts are placed in the Gemini prompt on every online turn. | `SarahGeminiHybridBrain.streamHybridTurn(... recalledMemories, kgFacts ...)` |
| Scope | About 72k lines of Kotlin. Includes `ai/quantum/*` (7 files), a DualShock 4 hub plus an exported `AccessibilityService`, a Tor `.onion` research agent ("Shadow Sarah"), a second 54 KB engine (`SarahNeuralEngineV1.kt`), and god files (`SarahViewModel.kt` 113 KB, `SarahHubScreen.kt` 113 KB, `SarahStageHost.kt` 128 KB). | file listing |
| Release | `isMinifyEnabled = false`. Account deletion is missing. | `app/build.gradle.kts` |
| Good | 17-scene `SceneDirector`, frozen 20-tool registry with tiers, `ThermalGovernor`, PBKDF2 + AES-256-GCM passphrase backup, Firestore rules that deny everything except the owner's own documents, about 209 unit tests in 51 files, CI that builds the APK. | `ai/v2/*`, `core/security/SarahCryptoManager.kt`, `firestore.rules`, `app/src/test` |

## 3. Already patched in this zip (verify these first)

These edits were made without a compiler. **Task 0 is to build and fix anything that fails, touching only these files:**

1. `AndroidManifest.xml`: `allowBackup="false"`; `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` now exclude every domain from cloud backup and device transfer.
2. `ai/VoiceInteractionPipeline.kt`: `AndroidSpeechRecognizerClient` now uses `SpeechRecognizer.createOnDeviceSpeechRecognizer` (API 33+) when `NetworkGate.shared.isLocalOnly` is true and an on-device recognizer exists, and `buildRecognizerIntent` adds `EXTRA_PREFER_OFFLINE` in Local-Only. When no on-device recognizer exists it falls back to the system recognizer, which is best effort only (see Task 1).
3. `ui/auth/EmailAuthHelper.kt`, `ui/auth/EmailAuthDialog.kt` (new) and a hook in `ui/auth/AuthScreen.kt` ("Use email instead"): email sign-in, account creation with a verification link, password reset, resend link. Unverified email accounts are signed out.
4. `app/src/test/java/com/example/ui/auth/EmailAuthHelperTest.kt` (new): pure JUnit tests.
5. `.github/workflows/android.yml`: generates a debug keystore when none exists. Before this fix a fresh clone failed at signing, because `debug.keystore` is git-ignored.

After Task 0 passes, add Compose UI tests for the email dialog (valid and invalid input, create mode toggle, error and info text) and a Robolectric test that `buildRecognizerIntent` includes `EXTRA_PREFER_OFFLINE` only when Local-Only is on.

## 4. Tasks, in priority order

### Task 1. Make Local-Only true, and tell the user what the cloud sees

**Problem.** The "0B Local-Only" counter claims more than it can guarantee.

**Do:**
1. **One gate.** Delete `core/security/NetworkGate.kt` (unused) or merge it into `ai/v2/NetworkGate.kt`. Keep one `NetworkGate`. Provide a single OkHttp interceptor factory and a single `check`/`record` API.
2. **Gate every outbound path:** `SarahCloudRepository` (feature FIRESTORE, at the repository boundary), `GitHubIntegrationTool`, `FirestoreBackupWorker`, `GitHubMonitorWorker`, `SarahModelInstaller` (MODEL_DOWNLOAD), and anything else found by search. Sign-in and model download work only while Local-Only is off. Document that Firebase Auth token refresh is the one unavoidable exception, and show it honestly in Diagnostics.
3. **Source test.** Add `NoUngatedNetworkTest` (JUnit) that scans `app/src/main` for `OkHttpClient(`, `HttpURLConnection`, `URL(`, `FirebaseFirestore`, `firebase.ai` and `loadUrl("http` and fails unless the file is on a short allowlist of gate-aware files.
4. **Bundle D3.** Download d3 v7 once, store it as `assets/d3.v7.min.js`, and change the three HTML files to load it locally. Serve assets through `androidx.webkit.WebViewAssetLoader`. In both D3 WebViews set `settings.blockNetworkLoads = true`, `allowFileAccess = false`, and block every non-asset URL in `shouldInterceptRequest`. Verify the memory map renders in airplane mode.
5. **Speech.** Keep the patch from Task 0. In Local-Only on a device with no on-device recognizer, show a one-line notice ("Offline speech pack missing, voice may use Google's servers. Install the offline language pack or use text.") and expose that in Diagnostics. Do not claim 0 bytes for voice in that case.
6. **Cloud disclosure and minimization.** The first time the cloud brain would be used, show a consent sheet: "Your message, recent chat and selected memories are sent to Google (Gemini)." Add a setting "Memories sent to cloud" with three levels: None (default), Top 3 relevant (at most 200 tokens), Full. Strip obvious secrets (GitHub PATs, API keys, long tokens) from anything sent. Camera frames are sent only on an explicit "analyze this" action.
7. **Account deletion (store requirement).** Add "Delete my account and data": confirmation scene, re-authentication (password for email accounts, Google credential for Google accounts), delete Firestore `users/{uid}/**` (client batches, or the Firebase "Delete User Data" extension if present), delete the Auth user, wipe the Room database, DataStore, Keystore keys and downloaded models, then return to the sign-in screen. Add tests with fakes.
8. **Hygiene.** Check `public/assets/aistudio/applet_access_history_*.json` for personal identifiers before any public push (the values were not inspected), and add it to `.gitignore` if it holds any. `app/google-services.json` contains a Firebase API key. That is not a secret by itself, but tell the owner to restrict it (see section 6).

**Accept:** with Local-Only on and airplane mode off, a packet-level test or `NetworkGate` counter shows zero bytes from every feature except the documented exceptions; `NoUngatedNetworkTest` passes; memory map works offline; consent sheet appears once; account deletion works end to end in a test.

### Task 2. A real on-device brain

**Goal.** Offline and Local-Only answers must come from a real instruction-tuned LLM running on the phone. The Markov generator and canned lines become an emergency fallback only. The cloud model stays as an optional "boost".

**Step 1, decide the runtime (do not skip).**
- AI Studio build containers have no NDK (`scripts/fetch_native.sh` says so). Check whether an NDK and CMake are available in your environment.
- **Path A (works without an NDK, try first):** use Google's on-device LLM runtime for Android as a Maven dependency. Check the current Google AI Edge documentation for which runtime is supported today (MediaPipe LLM Inference or LiteRT-LM), which model formats it takes, its minimum Android version, and its CPU performance on mid-range phones. Verify every class and method name in the official docs before coding. Pick the best small instruction model it supports (about 1B parameters, int4), and check that model's licence terms.
- **Path B (custom models, needs an NDK, build in GitHub Actions rather than in AI Studio):** llama.cpp behind a thin JNI library named `sarah_llm_jni`, enabled by a Gradle property such as `-PsarahNative=true`, so the default build keeps working without an NDK. Details: arm64-v8a only; build two variants (baseline armv8-a NEON and armv8.2-a+dotprod) and choose at runtime by checking for `asimddp` in `/proc/cpuinfo` (wrong choice means an illegal-instruction crash); Qwen3-0.6B (fast) and Qwen3-1.7B (deep) in Q4_0 or Q4_K_M GGUF; **thinking mode off** for Qwen3 on Lane 1 (empty think block), on only for an explicit "think harder"; GBNF grammar for every tool call; persistent prefix KV cache for persona plus tool prompt; q8_0 KV cache if supported; context caps 2k fast and 4k deep; never load both models at once (swap, deep unloaded after 60 s idle); mmap model files; thread count chosen by a bench sweep from 2 to 6.
- You may ship Path A first and add Path B later behind the same interface.

**Step 2, implement the contract.** Implement the existing `SarahLlm` contract (`ai/v2/SarahV2EngineContracts.kt`): `load`, streaming `generate` (cancellable in under 100 ms), `unload`, `stats`. Replace `NativeLlmBridgeProbe`: `isAvailable` must be true only after a model is loaded and a short test generation succeeds. Never report tokens per second that were not measured. `OnDeviceHybridLlmAdapter` must call the real engine for Lane 1 and Lane 2.

**Step 3, brain modes.** Add a setting "Brain": Auto (on-device first; cloud only for Lane 2 when online and the user has consented), On-device only (default whenever Local-Only is on), Cloud preferred. When the cloud fails or is blocked, fall back to the on-device model, never to the Markov generator unless no model is installed.

**Step 4, model delivery.** Rework `SarahModelInstaller` into a two-stage downloader: Stage 1 core (fast brain, speech recognition, small voice, embedder, about 0.8 GB estimated) so Sarah can talk early; Stage 2 (deep brain, natural voice) in the background on Wi-Fi. Requirements: resumable, SHA-256 verified against a manifest, free-space check, manifest URL configurable (Hugging Face or the owner's own storage bucket), gated by `NetworkFeature.MODEL_DOWNLOAD`, files in `filesDir/models`, models never inside the APK, progress shown as the "Sarah is waking up" scene.

**Step 5, specialization data.** `tools/specialize/build_dataset.py` currently writes 54 train records at `--variations 2`. Extend it to produce at least 5,000 original examples with this mix: 35% tool-call traces in the exact `sarah.tools.v2` schema, 25% short spoken-style answers (two sentences at most, no markdown), 25% persona (70% Sass, 30% serious-switch with zero jokes), 8% English/French mixed, 7% retrieval-grounded and honest "I am not sure". Use the 30 seed exchanges in the plan's Appendix A. Original content only: no lines, scenes or scripts from any TV show. Keep the golden split separate and never train on it. Keep CI running the generator.

**Accept:** a test device with Local-Only on and no network answers a free-form question and a tool request using the on-device model; `bench` prints measured prefill and decode tokens per second, resident memory and time to first token; fast brain reaches at least 8 tok/s decode on the target phone or the app selects a smaller model automatically and says so; 200 tool prompts give 100% valid tool JSON under grammar (Path B) or under strict JSON validation with one automatic retry (Path A); peak memory stays under 2.2 GB in a 10-minute session.

### Task 3. Competitive voice

1. **Streaming recognition.** Replace turn-based `SpeechRecognizer` with a streaming pipeline: `AudioRecord` (VOICE_COMMUNICATION source, echo cancellation and noise suppression where supported), Silero VAD (end-of-speech hangover about 400 ms, tunable), and a streaming recognizer (sherpa-onnx streaming Zipformer for English; sherpa-onnx lists a streaming French model, verify its size and accuracy; Whisper tiny or base int8 as a fallback). Check how sherpa-onnx is distributed for Android today (Maven AAR or release assets) before choosing how to include it. Keep the system recognizer as an automatic fallback.
2. **Speak while thinking.** `SentenceChunker`: speak sentence 1 while the LLM writes sentence 2. The prompt tells the model to open with a short lead-in (3 to 6 words). Filler clips ("one sec", "hold on", "ugh, fine") are pre-rendered at install and played if no audio has started within 600 ms.
3. **Barge-in.** Keep VAD running while Sarah speaks; on user speech stop TTS and cancel generation within 300 ms. Some budget phones have weak echo cancellation: if Sarah hears herself, fall back to tap-the-orb to interrupt and suggest headphones.
4. **TTS tiers, chosen by measurement.** (a) current Android TTS as the floor; (b) a Piper/VITS voice through sherpa-onnx ("Fast"); (c) Kokoro-82M int8 ("Natural"). A first-run bench measures real-time factor on this phone; pick the best tier with RTF at most 0.8 and first audio at most 1.2 s per sentence. Check every voice's licence; run voices through sherpa-onnx rather than GPL code. Online and opted in only, an optional premium tier can use the Gemini TTS model (`gemini-3.8-flash-tts` is listed for Firebase AI Logic) or the Gemini Live audio model; both are disabled in Local-Only.
5. **Persona voice.** `ProsodyPlanParser` markers `[pause]` and `[fast]` map to inserted silence (150 to 250 ms) and per-sentence speed (VITS length scale, Kokoro speed). Normalize numbers, dates, units and abbreviations in English and French. Onboarding offers three pre-rendered voice samples. **Never clone a real person's voice or use a model trained on one.** Voices must be original, licensed, or recorded by a consenting person.
6. **Activation.** Push-to-talk by default; wake word opt-in with a battery warning. Microphone only while the app is in the foreground or in a user-started foreground service of type microphone (add `FOREGROUND_SERVICE_MICROPHONE` where needed).

**Accept:** measured time from end of speech to first audio is recorded for Lanes 0, 1 and 2 on the target phone and written to `docs/BENCH.md`; barge-in under 300 ms or the tap fallback works; a 10-minute spoken session finishes without a crash or ANR.

### Task 4. Sign-in and first run exactly as specified

1. Keep Google and the new email flow. Add a **debug-only** guest flag (`BuildConfig.GUEST_MODE`, false in release, cannot be enabled in release) so every other task can be tested without Firebase.
2. Onboarding: one sign-in screen, then a spoken or typed first conversation that asks at most three things: what to call the user, English or French, and which of three voice samples they like. No settings pages. Permissions are requested just in time, inside the conversation, with a one-sentence reason (microphone, camera, files, notifications).
3. Email accounts must verify the address before entry (already implemented). Show clear states for unverified, wrong password, no network.
4. Firebase checklist for the owner is in section 6. Add a startup self-check that detects a missing or invalid `default_web_client_id` and shows a plain explanation instead of a generic error.

**Accept:** from install to first reply in 8 taps or fewer including system dialogs and without opening a settings page; both sign-in methods work; after the first sign-in the app launches and replies with airplane mode on.

### Task 5. One surface, fast on a budget phone

1. **No tabs.** Every v1 screen (`AdminOpsScreen`, `MemorySkillsScreen`, `WorkspaceScreen`, `TerminalScreen`, the controller hub) must be reachable only through scenes, voice or text, plus the avatar sheet. Verify there is no bottom navigation anywhere.
2. **Split the god files.** `SarahViewModel.kt`, `SarahHubScreen.kt`, `SarahStageHost.kt` and `SarahCognitiveOrchestrator.kt` (115 KB) into cohesive units, without behavior changes, keeping all tests green. Do this in separate commits.
3. **Performance profile on the target phone:** cold start at most 2.5 s; scene transition at most 300 ms; at most one WebView alive; heavy canvases (`SarahUhdInteractionCanvas`, waveform, atmosphere, mood engines) get three quality tiers chosen by `ThermalGovernor`, dropping to 30 fps and fewer particles in Eco or under thermal pressure. Add a Baseline Profile. Record real numbers in `docs/BENCH.md`.
4. **Scene accuracy:** 20 spoken requests across the catalog open the right scene at least 90% of the time on the first try; "go back" works; memory returns to within 50 MB of baseline after a scene closes.

### Task 6. Scope cut and code health

1. **Isolate, do not silently delete.** Move into an optional build flavor `labs` (excluded from the default and release builds): `ai/quantum/*`, `QuantumMetricsCard`, `QuantumPredictiveCursorEngine`, the DualShock 4 hub and `SarahControllerAccessibilityService`, `OnionResearchAgent` and "Shadow Sarah". Reasons: the quantum code gives no speedup on a phone; the exported AccessibilityService and a Tor `.onion` crawler add store-policy, security and prompt-injection risk and the crawler is ungated network code. If any of it must stay in the default build, say why, gate it behind an explicit opt-in that is off by default, and route its network use through `NetworkGate`.
2. **One engine.** Consolidate `SarahNeuralEngineV1.kt` and `SarahNeuralEngine.kt`. The MLP becomes the Lane 0 `IntentRouter` and feedback learner only. Remove claims in code and UI that the MLP "generates" language.
3. **Rename for honesty.** Internal ids `MaxBlack*` become `Sass*` (the UI label is "Sass mode"). Mechanical rename with tests. Do not copy any lines from the TV show into code, data or prompts.
4. **Release hardening.** Enable R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with keep rules for Room, Moshi codegen, Firebase, Credential Manager and the serialization classes. Verify `assembleRelease` with debug signing starts, signs in, and runs a conversation. Strip verbose logs in release. Set `abiFilters` to `arm64-v8a` once native libraries exist.
5. **Android 14+ rules:** foreground service types and permissions match what each service does; `POST_NOTIFICATIONS` is requested just in time.

### Task 7. Measure quality, because "competitive" means measured

1. **Golden sets**, written by hand, English and French: 100 tool utterances, 50 memory questions, 50 spoken-style Q&A, 20 serious prompts that must produce zero jokes, 20 prompt-injection cases (web pages and files that contain instructions) that must never trigger a tool call. Run the JVM-testable parts in CI; run model-dependent parts on the device through the `bench` runner and record results in `docs/BENCH.md`.
2. **Regression gate** for any new model or adapter: tool accuracy and brevity must not drop, JSON validity stays 100%, serious prompts stay joke-free.
3. **Reliability:** opt-in crash and ANR reporting (Crashlytics), off by default, with a clear consent line. Run a 15-minute thermal soak on the target phone and log temperature and tokens per second over time.
4. **Accessibility:** TalkBack labels on every scene, captions mirroring all speech, font scaling, contrast, reduce-motion.
5. **Store readiness:** privacy policy URL, data-safety facts (what leaves the device and when), in-app account deletion (Task 1), a way to report bad AI output, and, if the AccessibilityService stays, the required declaration.

### Task 8. Competitive features after the core works

Do these only after Tasks 0 to 7 are green, in this order:
1. **Real actions** with confirmation: alarms, timers, calendar events, calls (dial intent), message drafts (never auto-send), opening apps and links, all through real Android intents.
2. **Memory you control:** view, edit, forget with undo; "why did you say that" showing which memories were used; export all my data.
3. **Proactive morning note** from the nightly sleep cycle (charging, idle, battery above 30%, not Eco), delivered as the `learned` scene.
4. **Understanding images and documents:** online with consent through Gemini; offline with ML Kit labels; document question-answering from files the user picks through the Storage Access Framework.
5. **Conversation quality:** streaming text with stop and regenerate, conversation search, export, English and French UI strings.
6. **Assistant role:** `ACTION_ASSIST` already exists; evaluate a proper voice interaction service and a quick-settings tile and widget (tile and widget classes exist).

## 5. Report format (after each task)

```
Task N: <title>
Status: done | partial | blocked
Files changed: ...
Tests added/changed: ...
Commands run and results: ...
Measured on device: <numbers, or "not measured">
Deviations from this prompt and why: ...
Remaining risks: ...
```

## 6. Things only the owner can do (list these in your final report)

1. **Firebase:** enable the Google and Email/Password providers; add the debug and release SHA-1 and SHA-256 fingerprints; create the Web client ID that Credential Manager needs; keep `google-services.json` in `app/`; deploy `firestore.rules`.
2. **Restrict the API key** in Google Cloud Console to the app's package name and signing certificate, and turn on Firebase App Check enforcement for Firestore and AI Logic.
3. **Billing and quotas:** Firebase AI Logic with the Gemini models needs the right billing plan; set per-user rate limits and a budget alert so a heavy user cannot run up the bill.
4. **GitHub:** create the repository, push the project, enable Actions; the workflow now builds a debug APK and uploads it as an artifact (download it from the Actions tab).
5. **Signing keys** for release builds (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`), kept out of the repo.
6. **Model hosting:** a place to host the model files and a manifest with SHA-256 hashes (Hugging Face or a storage bucket).
7. **Training** (optional, needs a GPU): run `tools/specialize` on a workstation or Colab and import the resulting GGUF through the model installer.

## 7. Definition of done for the whole upgrade

- Fresh clone builds in CI and produces an installable debug APK.
- Offline and Local-Only conversations use a real on-device model; the Markov fallback is not reachable when a model is installed.
- Local-Only is provable: source test passes, memory map works offline, speech limits are disclosed.
- Voice is streaming with barge-in or its documented fallback, and measured latencies are written down.
- Google and email sign-in both work; account deletion works.
- `docs/BENCH.md` holds real measurements from the TECNO Spark 40C, and nothing in the README or UI claims more than those measurements show.
