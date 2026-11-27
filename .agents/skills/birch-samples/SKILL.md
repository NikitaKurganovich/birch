---
name: birch-samples
description: >-
  Build, test, benchmark, screenshot, and host Birch multiplatform core and showcase samples (Android, iOS,
  Desktop GTK4/raylib/JVM, Web Kotlin/JS, Kotlin/Wasm) and Native counterparts (Jetpack Compose, C/raylib,
  Vanilla Web), including Tailscale mobile testing, desktop build screenshots, and APK distribution.
---

# Birch Samples: Build, Benchmark, and Distribution Runbook

This skill documents how to build, test, capture screenshots for, profile, and distribute Birch multiplatform sample applications alongside their native reference implementations across Android, Web (JS and Wasm), Desktop (GTK4 and raylib), and iOS.

---

## 1. Directory Structure Overview

The `samples/` directory is partitioned cleanly into Birch multiplatform code and native reference implementations:

```text
samples/
├── birch/
│   ├── app/         # Core 4-screen Birch parity gallery & Web/iOS entry points (commonMain, webMain, iosMain, pure native targets)
│   ├── android/     # Android app hosting BirchView (applicationId: birch.sample.birchandroid)
│   ├── gtk/         # Thin GTK4 desktop shell consuming :samples:birch:app + :birch-gtk
│   ├── raylib/      # Thin raylib desktop shell consuming :samples:birch:app + :birch-raylib
│   └── ios/         # iOS app hosting BirchUIKitView (SwiftUI + Birch framework)
├── showcase/
│   ├── interop/     # Unified Native + CMP interop showcase (shared + app + android + gtk + raylib + ios)
│   └── views/       # Pure-Birch Lazy/Grid/Paint/Theme views showcase (app + android + gtk + raylib)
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
  - Platform tools: `~/Android/Sdk/platform-tools/adb`
  - Build tools (`aapt2`, `apksigner`, `zipalign`): `~/Android/Sdk/build-tools/<latest>`

---

## 3. Build Procedures

### A. Web Targets (Kotlin/JS & Kotlin/Wasm)

Use `*BrowserDistribution` (not `*BrowserProductionWebpack` alone) so Gradle copies `index.html`, resources, and compiled bundles into `build/dist/<target>/productionExecutable/`:

1. **Birch Core Kotlin/JS (Production Distribution)**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:app:jsBrowserDistribution
   ```
   *Output Directory*: `samples/birch/app/build/dist/js/productionExecutable/`

2. **Birch Core Kotlin/Wasm (Production Distribution)**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:app:wasmJsBrowserDistribution
   ```
   *Output Directory*: `samples/birch/app/build/dist/wasmJs/productionExecutable/`
   *Artifacts*: `index.html`, `app.js`, `*.wasm`

3. **Native Web**:
   *Location*: `samples/native/web/`
   Zero-build static files: `index.html`, `app.js`, `styles.css`.

### B. Android Targets (Core, Native Compose, Interop & Views)

- **Package IDs**:
  - `:samples:birch:android` -> `birch.sample.birchandroid` (label: `Birch Demo`)
  - `:samples:native:android` -> `birch.sample.nativeandroid` (label: `Birch Native Demo`)
  - `:samples:showcase:interop:android` -> `birch.sample.interop` (label: `Birch Interop Showcase`)
  - `:samples:showcase:views:android` -> `birch.sample.views` (label: `Birch Views Showcase`)
- **Debug Keystore Conflict Pitfall**:
  - Android refuses to install an APK if the same `applicationId` is already installed on the device signed by a different debug keystore (`~/.android/debug.keystore`, e.g., an older `birch.example.android` build from another machine or keystore reset). Uninstall any conflicting package or use distinct `applicationId`s as configured above.

1. **Build All 4 Android Sample APKs**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew \
     :samples:birch:android:assembleDebug \
     :samples:native:android:assembleDebug \
     :samples:showcase:interop:android:assembleDebug \
     :samples:showcase:views:android:assembleDebug
   ```
   *Outputs*:
   - `samples/birch/android/build/outputs/apk/debug/android-debug.apk`
   - `samples/native/android/build/outputs/apk/debug/android-debug.apk`
   - `samples/showcase/interop/android/build/outputs/apk/debug/android-debug.apk`
   - `samples/showcase/views/android/build/outputs/apk/debug/android-debug.apk`

2. **Stage Distributable APK Copies**:
   ```bash
   mkdir -p build/apks
   cp samples/birch/android/build/outputs/apk/debug/android-debug.apk build/apks/birch-sample-debug.apk
   cp samples/native/android/build/outputs/apk/debug/android-debug.apk build/apks/native-sample-debug.apk
   cp samples/showcase/interop/android/build/outputs/apk/debug/android-debug.apk build/apks/interop-sample-debug.apk
   cp samples/showcase/views/android/build/outputs/apk/debug/android-debug.apk build/apks/views-sample-debug.apk
   ```

### C. Desktop Birch (GTK4, raylib & JVM) & Native (C + raylib)

1. **Build & Run Desktop Samples**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:gtk:runDebugExecutableLinuxX64      # Birch Core GTK4 desktop sample
   ./gradlew :samples:birch:raylib:runDebugExecutableLinuxX64   # Birch Core raylib desktop sample
   make -C samples/native/desktop run                           # Native C + raylib release build + run (outputs build/release/birch-native)
   ```
   Optional flags: GTK4 (`:samples:birch:gtk`, `:samples:showcase:views:gtk`) and raylib (`:samples:birch:raylib`, `:samples:showcase:views:raylib`) samples accept `--devtools`; GTK4 targets also accept `--css <path>`.

2. **Link & Capture Offscreen Screenshots of Built Desktop Samples**:
   Uses a temporary Hyprland `headless` virtual output (`hyprctl output create headless`) + `grim` + Pillow crop so screenshots of the compiled desktop executables and Desktop JVM app are captured offscreen without disturbing active monitors or window focus:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew \
     :samples:birch:gtk:linkDebugExecutableLinuxX64 \
     :samples:birch:raylib:linkDebugExecutableLinuxX64 \
     :samples:showcase:views:gtk:linkDebugExecutableLinuxX64 \
     :samples:showcase:views:raylib:linkDebugExecutableLinuxX64 \
     :samples:showcase:interop:app:compileKotlinJvm
   make -C samples/native/desktop
   /usr/bin/python3 .agents/skills/birch-samples/scripts/capture_desktop_screenshots.py
   ```
   *Outputs* (auto-detected targets when built; or filter via `--targets gtk,raylib,views-gtk,views-raylib,native,interop-jvm,interop-gtk,interop-raylib`):
   - `build/screenshots/birch-gtk.png` (`:samples:birch:gtk`)
   - `build/screenshots/birch-raylib.png` (`:samples:birch:raylib`)
   - `build/screenshots/views-gtk.png` (`:samples:showcase:views:gtk`)
   - `build/screenshots/views-raylib.png` (`:samples:showcase:views:raylib`)
   - `build/screenshots/interop-jvm.png` (`:samples:showcase:interop:app` Desktop JVM)
   - `build/screenshots/interop-gtk.png` (`samples/showcase/interop/gtk/c_host` GTK4 C host)
   - `build/screenshots/interop-raylib.png` (`samples:showcase/interop/raylib/c_host` raylib C host)
   - `build/screenshots/native-desktop.png` (`samples/native/desktop/build/release/birch-native` or `build/debug/birch-native`)
   - Pass `--build-type release` (after `linkReleaseExecutableLinuxX64`) for release binaries.
   - Visually inspect captured screenshots with `read_file` before reporting or sharing them.

### D. Feature Showcases (`samples/showcase/`)

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"

# Unified Interop Showcase (Native + CMP)
./gradlew :samples:showcase:interop:app:runDesktop
./gradlew :samples:showcase:interop:app:jsBrowserDistribution :samples:showcase:interop:app:wasmJsBrowserDistribution
./gradlew :samples:showcase:interop:android:assembleDebug    # birch.sample.interop
./gradlew :samples:showcase:interop:gtk:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/gtk/c_host run
./gradlew :samples:showcase:interop:raylib:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/raylib/c_host run

# Birch-Specific Views Showcase (Lazy, Grids, Paint, Themes — zero Skiko)
./gradlew :samples:showcase:views:app:jsBrowserDistribution :samples:showcase:views:app:wasmJsBrowserDistribution
./gradlew :samples:showcase:views:android:assembleDebug      # birch.sample.views
./gradlew :samples:showcase:views:gtk:linkDebugExecutableLinuxX64 :samples:showcase:views:raylib:linkDebugExecutableLinuxX64
./gradlew :samples:showcase:views:gtk:runDebugExecutableLinuxX64
./gradlew :samples:showcase:views:raylib:runDebugExecutableLinuxX64

# Stage showcase APKs alongside core + native APKs
mkdir -p build/apks
cp samples/showcase/interop/android/build/outputs/apk/debug/android-debug.apk build/apks/interop-sample-debug.apk
cp samples/showcase/views/android/build/outputs/apk/debug/android-debug.apk build/apks/views-sample-debug.apk
```

---

## 4. Local Hosting & Mobile Testing via Tailscale

**CRITICAL**: Do **not** run `serve_samples.py` using an agent tool `IsDaemon` background task — T3 Code cancels agent background tasks on server restarts or cancellations, killing the web server for the user. Run it as a detached `systemd --user` service instead so it survives T3 Code restarts.

### Key Requirements for Mobile & Wasm Serving
1. **MIME Types**:
   - `.wasm` -> `application/wasm`
   - `.js`, `.mjs` -> `application/javascript` (`.mjs` is required for Skiko/CMP web modules)
   - `.png` -> `image/png`
   - `.apk` -> `application/vnd.android.package-archive`
2. **HTTP Range Requests (RFC 7233)**:
   - Android DownloadManager and mobile browsers require `Accept-Ranges: bytes` and `206 Partial Content` support. Standard Python `SimpleHTTPRequestHandler` without range support causes mobile APK downloads to fail.
3. **Cache-Busting, Portal Routes & Port Mappings**:
   - `serve_samples.py` renders the portal dynamically per request with APK sizes, web bundle sizes/timestamps, desktop screenshot previews (`/screenshots/*` with pixel dimensions and capture timestamps), `?v=<mtime>` cache-busters, and host-aware port links.
   - **Unified Portal Subpath Routes (`8080`)**:
     - `/` -> HTML Portal (Core + Showcases + APKs + Screenshots)
     - `/health` -> JSON availability & metadata for `apks`, `screenshots`, and `webApps`
     - `/apks/<name>.apk` -> Core (`birch-sample-debug.apk`), Native (`native-sample-debug.apk`), Interop Showcase (`interop-sample-debug.apk`), Views Showcase (`views-sample-debug.apk`)
     - `/screenshots/<name>.png` -> `birch-gtk.png`, `birch-raylib.png`, `views-gtk.png`, `views-raylib.png`, `interop-jvm.png`, `interop-gtk.png`, `interop-raylib.png`, `native-desktop.png`
     - `/native/`, `/birch-js/`, `/birch-wasm/`, `/interop-js/`, `/interop-wasm/`, `/views-js/`, `/views-wasm/`
   - **Direct Root Port Listeners** (port `8084` is intentionally left free):
     - `8080`: Unified Portal
     - `8081`: Native Web
     - `8082`: Birch Core JS
     - `8083`: Birch Core Wasm
     - `8085`: Unified Interop Showcase (Native Web + CMP) JS
     - `8086`: Unified Interop Showcase (Native Web + CMP) Wasm
     - `8087`: Birch Views Showcase JS
     - `8088`: Birch Views Showcase Wasm

### Running & Managing the `systemd --user` Service

Always invoke `/usr/bin/python3` (avoid mise shims inside systemd units):

```bash
systemctl --user stop birch-samples-server.service 2>/dev/null || true
systemctl --user reset-failed birch-samples-server.service 2>/dev/null || true

systemd-run --user \
  --unit=birch-samples-server \
  --description="Birch Samples Tailscale HTTP Server" \
  --working-directory="$PWD" \
  --setenv="BIRCH_WORKSPACE_DIR=$PWD" \
  /usr/bin/python3 "$PWD/.agents/skills/birch-samples/scripts/serve_samples.py"
```

Check status, inspect logs, or stop the server:
```bash
systemctl --user status birch-samples-server.service
journalctl --user -u birch-samples-server -n 50
systemctl --user stop birch-samples-server.service
```

### Sharing Links in Chat
- When sharing Tailscale URLs (`http://<tailscale-ip>:8080/`, etc.) with the user in chat or tables, **always format them as clickable Markdown links** (`[http://<tailscale-ip>:8080/](http://<tailscale-ip>:8080/)`) rather than backtick inline code spans so mobile/desktop users can tap them directly without copy-pasting.

---

## 5. Verification Checklist

After starting `birch-samples-server`:
```bash
TAILSCALE_IP=$(tailscale ip -4)
systemctl --user is-active birch-samples-server.service
curl -sf "http://${TAILSCALE_IP}:8080/health" | /usr/bin/python3 -m json.tool

# Verify APK downloads (200 + Accept-Ranges + 206 Partial Content)
for apk in birch-sample-debug.apk native-sample-debug.apk interop-sample-debug.apk views-sample-debug.apk; do
  curl -sI "http://${TAILSCALE_IP}:8080/apks/${apk}" | head -8
  curl -sD - -o /dev/null -H "Range: bytes=0-63" "http://${TAILSCALE_IP}:8080/apks/${apk}" | head -8
done

# Verify desktop screenshots
for shot in birch-gtk.png birch-raylib.png views-gtk.png views-raylib.png interop-jvm.png interop-gtk.png interop-raylib.png native-desktop.png; do
  curl -sI "http://${TAILSCALE_IP}:8080/screenshots/${shot}" | head -5
done

# Verify portal routes, direct ports, and .mjs / .wasm MIME types
for route in native birch-js birch-wasm interop-js interop-wasm views-js views-wasm; do
  curl -sI "http://${TAILSCALE_IP}:8080/${route}/" | head -3
done
for port in 8080 8081 8082 8083 8085 8086 8087 8088; do
  curl -sI "http://${TAILSCALE_IP}:${port}/" | head -3
done
curl -sI "http://${TAILSCALE_IP}:8080/interop-js/skiko.mjs" | head -5
curl -sI "http://${TAILSCALE_IP}:8080/interop-js/skiko.wasm" | head -5
```
