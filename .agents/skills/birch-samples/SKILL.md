---
name: birch-samples
description: >-
  Build, test, benchmark, and host Birch multiplatform samples (Android, iOS, Desktop, Web Kotlin/JS, Kotlin/Wasm)
  and Native counterparts (Jetpack Compose, C/raylib, Vanilla Web), including Tailscale mobile testing and APK distribution.
---

# Birch Samples: Build, Benchmark, and Distribution Runbook

This skill documents how to build, test, profile, and distribute Birch multiplatform sample applications alongside their native reference implementations across Android, Web (JS and Wasm), Desktop, and iOS.

---

## 1. Directory Structure Overview

The `samples/` directory is partitioned cleanly into Birch multiplatform code and native reference implementations:

```text
samples/
├── birch/
│   ├── app/         # Shared Birch reactive UI & animation code (commonMain, webMain, nativeMain, iosMain)
│   ├── android/     # Android app hosting BirchView (applicationId: birch.sample.birchandroid)
│   └── ios/         # iOS app hosting BirchUIKitView (SwiftUI + Birch framework)
├── native/
│   ├── desktop/     # Native C99 + raylib desktop implementation
│   ├── web/         # Vanilla ES6 + CSS reference implementation
│   └── android/     # Idiomatic Jetpack Compose implementation (applicationId: birch.sample.nativeandroid)
└── COMPARISON.md    # Architecture analysis, feature parity matrix, and automated benchmarks
```

---

## 2. Environment Prerequisites

- **Java JDK Version**:
  - The host system default may point to JDK 27+, which causes Gradle Kotlin daemon failures (`IllegalArgumentException: 27.0.1.0.2`).
  - **Always** export JDK 21 before invoking Gradle:
    ```bash
    export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
    export PATH="$JAVA_HOME/bin:$PATH"
    ```
- **Android SDK**:
  - Platform tools: `/home/babananick/Android/Sdk/platform-tools/adb`
  - Build tools (`aapt2`, `apksigner`, `zipalign`): `~/Android/Sdk/build-tools/<latest>`

---

## 3. Build Procedures

### A. Web Targets (Kotlin/JS & Kotlin/Wasm)

1. **Birch Kotlin/JS (Production Webpack)**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:app:jsBrowserProductionWebpack
   ```
   *Output Directory*: `samples/birch/app/build/dist/js/productionExecutable/`

2. **Birch Kotlin/Wasm (Production Webpack)**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:app:wasmJsBrowserProductionWebpack
   ```
   *Output Directory*: `samples/birch/app/build/dist/wasmJs/productionExecutable/`
   *Artifacts*: `index.html`, `app.js`, `*.wasm`

3. **Native Web**:
   *Location*: `samples/native/web/`
   Zero-build static files: `index.html`, `app.js`, `styles.css`.

### B. Android Targets (Birch vs Native Compose)

- **Package IDs**:
  - `:samples:birch:android` -> `birch.sample.birchandroid` (label: `Birch Demo`)
  - `:samples:native:android` -> `birch.sample.nativeandroid` (label: `Birch Native Demo`)
- **Debug Keystore Conflict Pitfall**:
  - Android refuses to install an APK if the same `applicationId` is already installed on the device signed by a different debug keystore (`~/.android/debug.keystore`, e.g., an older `birch.example.android` build from another machine or keystore reset). Uninstall any conflicting package or use distinct `applicationId`s as configured above.

1. **Build Both Android Sample APKs**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:android:assembleDebug :samples:native:android:assembleDebug
   ```
   *Outputs*:
   - `samples/birch/android/build/outputs/apk/debug/android-debug.apk`
   - `samples/native/android/build/outputs/apk/debug/android-debug.apk`

2. **Stage Distributable APK Copies**:
   ```bash
   mkdir -p build/apks
   cp samples/birch/android/build/outputs/apk/debug/android-debug.apk build/apks/birch-sample-debug.apk
   cp samples/native/android/build/outputs/apk/debug/android-debug.apk build/apks/native-sample-debug.apk
   ```

### C. Desktop Native (C + raylib)
```bash
make -C samples/native/desktop run       # release build + run
```

---

## 4. Local Hosting & Mobile Testing via Tailscale

**CRITICAL**: Do **not** run `serve_samples.py` using an agent tool `IsDaemon` background task — T3 Code cancels agent background tasks on server restarts or cancellations, killing the web server for the user. Run it as a detached `systemd --user` service instead so it survives T3 Code restarts.

### Key Requirements for Mobile & Wasm Serving
1. **MIME Types**:
   - `.wasm` -> `application/wasm`
   - `.apk` -> `application/vnd.android.package-archive`
2. **HTTP Range Requests (RFC 7233)**:
   - Android DownloadManager and mobile browsers require `Accept-Ranges: bytes` and `206 Partial Content` support. Standard Python `SimpleHTTPRequestHandler` without range support causes mobile APK downloads to fail.
3. **Cache-Busting & Portal Metadata**:
   - `serve_samples.py` renders the portal dynamically per request with APK sizes, timestamps, `?v=<mtime>` cache-busters, and host-aware port links (`8080` portal + `/health` JSON + `/apks/*`, `8081` Native Web, `8082` Birch JS, `8083` Birch Wasm).

### Running & Managing the `systemd --user` Service

Always invoke `/usr/bin/python3` (avoid mise shims inside systemd units):

```bash
systemctl --user stop birch-samples-server.service 2>/dev/null || true
systemctl --user reset-failed birch-samples-server.service 2>/dev/null || true

systemd-run --user \
  --unit=birch-samples-server \
  --description="Birch Samples Tailscale HTTP Server" \
  --working-directory=/home/babananick/Projects/birch/.worktrees/main \
  --setenv=BIRCH_WORKSPACE_DIR=/home/babananick/Projects/birch/.worktrees/main \
  /usr/bin/python3 /home/babananick/.gemini/config/skills/birch-samples/scripts/serve_samples.py
```

Check status, inspect logs, or stop the server:
```bash
systemctl --user status birch-samples-server.service
journalctl --user -u birch-samples-server -n 50
systemctl --user stop birch-samples-server.service
```

### Sharing Links in Chat
- When sharing Tailscale URLs (`http://<tailscale-ip>:8080/`, etc.) with the user in chat or tables, **always format them as clickable Markdown links** (`[http://100.127.80.124:8080/](http://100.127.80.124:8080/)`) rather than backtick inline code spans so mobile/desktop users can tap them directly without copy-pasting.

---

## 5. Verification Checklist

After starting `birch-samples-server`:
```bash
TAILSCALE_IP=$(tailscale ip -4)
systemctl --user is-active birch-samples-server.service
curl -sf "http://${TAILSCALE_IP}:8080/health"
curl -sI "http://${TAILSCALE_IP}:8080/apks/birch-sample-debug.apk"
curl -si -H "Range: bytes=0-63" "http://${TAILSCALE_IP}:8080/apks/birch-sample-debug.apk" | head -12
```

---

## 6. Telegram APK Delivery Workflow

On Linux (Hyprland / Omarchy), send APKs directly to the user's Telegram Saved Messages:

1. **Open Telegram to Saved Messages**:
   The user's username is `@babananick`. Resolving this username in Telegram Desktop opens the self-chat ("Saved Messages"):
   ```bash
   Telegram "tg://resolve?domain=babananick"
   ```
2. **Copy APKs to Wayland Clipboard**:
   Using `wl-copy` with the `text/uri-list` MIME type allows instant pasting in Telegram as file attachments:
   ```bash
   printf "file://%s\r\nfile://%s\r\n" \
     "$PWD/build/apks/birch-sample-debug.apk" \
     "$PWD/build/apks/native-sample-debug.apk" | \
     WAYLAND_DISPLAY=wayland-1 XDG_RUNTIME_DIR=/run/user/1000 wl-copy -t text/uri-list
   ```
3. Switching to Telegram and pressing `Ctrl + V` will prompt to send both files.
