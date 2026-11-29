# Sarah Apps CLI — One-Command Build & Setup Guide

## 1. One-Command Build (APK)

Run this single command from the repository root (`sarah-ai-android/`):

```bash
gradle :app:assembleDebug
```

*(If running in a standard local clone with Gradle Wrapper outside this container, use `./gradlew :app:assembleDebug`.)*

**Output APK:**
```text
app/build/outputs/apk/debug/app-debug.apk
```

To build **and** run all unit & Robolectric tests in one command:

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

To run only the Sarah Apps CLI parser, registry, safety, and AI-tool test suite:

```bash
gradle :app:testDebugUnitTest --tests "com.example.appscli.*"
```

---

## 2. Full Device Mode Phone Setup (One-Time Assistive Setup)

After installing `app-debug.apk` on the Android phone (Android 13/14+ sideloaded APK):

1. **Allow Restricted Settings** *(Android 13+ sideloaded APK requirement)*:
   - Open **Android Settings -> Apps -> Sarah AI -> ⋮ (top-right menu) -> Allow restricted settings**.
2. **Enable Accessibility Service** *(required for `screen read`, `screen tap`, `screen type`, `screen scroll`, `screen back`, `screen home`)*:
   - Open **Sarah -> Workspace -> Apps CLI** and tap **Open Accessibility Settings** (or go to **Settings -> Accessibility -> Sarah Voice & Cursor Accessibility** -> toggle **ON**).
3. **Enable Notification Access** *(required for `notifications list` and `notifications open <id>`)*:
   - Open **Sarah -> Workspace -> Apps CLI** and tap **Open Notification Access** (or go to **Settings -> Notifications -> Notification access -> Sarah Notifications Reader** -> toggle **ON**).
4. **Grant Microphone Permission**:
   - Tap the Mic button on the main Sarah stage or tap **Grant Microphone Permission** inside **Workspace -> Apps CLI**.
5. **Verify Everything with Doctor**:
   - Say **"apps doctor"** or run `doctor` (or `doctor --json`) in the Terminal / Workspace Apps CLI tab to confirm `Full Voice Mode = true`.

---

## 3. CLI & Voice Commands Reference

All commands support `--json` returning `{ok, data, error}`:

- **App Discovery & Control**:
  - `apps list [--all] [--json]`
  - `apps search <name> [--json]`
  - `apps info <pkg|name> [--json]`
  - `apps open <pkg|name> [--json]` *(supports Google app names like `gmail`, `maps`, `youtube`, `calendar`, `clock`, `chrome`, `drive`, `keep`, `messages`, `photos`, `phone`, `contacts`, `files`)*
  - `apps intent <pkg|name> <share|view|send> [extras] [--confirm] [--json]`
  - `apps guide <pkg|name> [--refresh] [--json]` *(cached in `filesDir/apps_cli_guides/`)*
- **Screen Control**:
  - `screen read [--json]`
  - `screen tap <text|id|#idx|x,y> [--confirm] [--json]`
  - `screen type <text> [--json]`
  - `screen scroll [up|down|left|right] [--json]`
  - `screen back [--json]` / `screen home [--json]`
- **Notifications & Diagnostics**:
  - `notifications list [--json]`
  - `notifications open <id> [--confirm] [--json]`
  - `doctor [--json]`

---

## 4. Built-in Safety & Audit Guarantees

- **Zero-trust secure screens**: Banking, wallet, crypto, password manager, lockscreen, package installer windows, and password input fields are automatically blocked (`exitCode = 2`).
- **Confirmation gate**: Any action involving `send`, `delete`, `pay`, or `install` asks for confirmation first (`--confirm`, typing `confirm`, saying `"yes"`, or tapping **Approve**).
- **Workspace audit trail**: Every Apps CLI invocation, confirmation, and block is SHA-256 hash-chained and viewable in **Workspace -> Apps CLI -> Workspace Apps CLI Action Log**.
