---
name: pr-creation
description: >-
  End-to-end Birch PR creation workflow: implement a feature or fix, run multiplatform tests,
  use automated GitHub Pages + Pre-Release PR sample hosting (with commit-message --NO-* skip flags)
  and optional local Tailscale previewing, and request `NikitaKurganovich` as reviewer.
---

# Birch PR Creation, Sample Hosting & Review Runbook

This skill defines the Birch-specific workflow for delivering a change in `NikitaKurganovich/birch`: validating multiplatform tests, opening a PR that automatically builds and hosts live Web bundles, Android APKs, and portable Linux/macOS/Windows desktop builds on GitHub Pages + GitHub Releases, and requesting `NikitaKurganovich` as reviewer.

---

## 1. End-to-End Workflow (At a Glance)

### Step 1: Implement Feature or Fix & Run Tests
1. Export **JDK 21** before running any Gradle task (see [Environment Prerequisites](#2-environment-prerequisites)).
2. Implement the feature or fix. Whenever creating or modifying widgets, Applier logic, layout nodes, navigation, or native bindings, follow the five mandatory verification invariants in [`.agents/skills/compose-applier-native-testing/SKILL.md`](../compose-applier-native-testing/SKILL.md).
3. Run the relevant multiplatform test suites (matching `.github/workflows/ci.yml`):
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"

   ./gradlew :birch-core:jvmTest :birch-interop:jvmTest :birch-animation:jvmTest :birch-compose:jvmTest --console=plain
   ./gradlew :birch-core:linuxX64Test :birch-interop:linuxX64Test :birch-animation:linuxX64Test :birch-gtk:linuxX64Test --console=plain
   ./gradlew :birch-core:jsBrowserTest :birch-core:wasmJsBrowserTest :birch-web:jsBrowserTest :birch-web:wasmJsBrowserTest --console=plain
   ```

### Step 2: Automated GitHub Pages & Pre-Release PR Hosting (Default)
Once a non-draft, same-repo PR targeting `main` is opened or updated (`opened`, `synchronize`, `reopened`, `ready_for_review`), GitHub Actions automatically builds and publishes samples without needing any local Tailscale server:
1. **Build workflow** ([`.github/workflows/pr-samples.yml`](../../.github/workflows/pr-samples.yml)) builds enabled targets in parallel across Ubuntu, macOS, and Windows:
   - **7 Web bundles**: `birch-wasm`, `birch-js`, `native`, `interop-wasm`, `interop-js`, `views-wasm`, `views-js`
   - **4 Android APKs**: `birch-sample-debug.apk`, `native-sample-debug.apk`, `interop-sample-debug.apk`, `views-sample-debug.apk`
   - **12 Self-Contained Desktop Binaries** (single-file Linux x64 ELF executables, macOS arm64 `.dmg` disk images, and Windows x64 `.exe` executables — with `libbirch_interop_gtk` statically linked into `c_host` and bundled GTK4/`jpackage` runtimes inside each file)
   - **Offscreen Linux Xvfb screenshots** (best-effort Cairo captures embedded on the PR portal)
2. **Publish workflow** ([`.github/workflows/pr-samples-publish.yml`](../../.github/workflows/pr-samples-publish.yml)) deploys:
   - **PR Preview Portal**: `https://nikitakurganovich.github.io/birch/previews/pr-<N>/`
   - **All Active PR Previews Index**: `https://nikitakurganovich.github.io/birch/previews/`
   - **Rolling Pre-Release Downloads**: `https://github.com/NikitaKurganovich/birch/releases/tag/pr-preview-<N>`
   - **Sticky PR Comment (`<!-- birch-pr-samples -->`)**: automatically posted/updated on the PR with direct Web launch links, APK/Desktop download tables, active `--NO-*` flags, and any partial-failure badges.
3. **Automatic Cleanup on PR Merge / Close** ([`.github/workflows/pr-samples-cleanup.yml`](../../.github/workflows/pr-samples-cleanup.yml)):
   - Removes `/previews/pr-<N>/` from GitHub Pages (squashing `gh-pages-previews` history to a single fresh commit), redeploys Pages, deletes the `pr-preview-<N>` Release and git tag, removes PR sample workflow artifacts, and updates the sticky PR comment with a cleanup notice.

### Step 3: Controlling Rebuilds with Commit-Message Skip Flags (`--NO-*`)
Put whole-token flags (case-insensitive) in the **PR head commit message** (subject or body) to skip unnecessary builds when pushing updates:

| Flag | Effect |
|---|---|
| `--NO-HOST` / `--NO-SAMPLES` | Skips all sample builds and leaves any existing hosted PR preview untouched |
| `--NO-WEB` | Skips all 7 Web JS/Wasm/Native bundles |
| `--NO-ANDROID` | Skips all 4 Android APKs |
| `--NO-LINUX` | Skips Linux x64 desktop packages (and Linux screenshots) |
| `--NO-MACOS` | Skips macOS arm64 `.dmg` disk images |
| `--NO-WINDOWS` | Skips Windows x64 single-file `.exe` binaries |
| `--NO-DESKTOP` | Skips all 3 desktop OS builds (`--NO-LINUX` + `--NO-MACOS` + `--NO-WINDOWS`) |
| `--NO-SCREENSHOTS` | Skips Linux offscreen Xvfb screenshot capture while still building Linux binaries |
| `--NO-CORE` | Skips core parity samples (`birch-wasm`, `birch-js`, `birch` APK, `birch-gtk`) |
| `--NO-NATIVE-ANDROID` | Skips `native` Jetpack Compose APK |
| `--NO-NATIVE-WEB` | Skips `native` vanilla ES6/CSS web bundle |
| `--NO-INTEROP` | Skips Interop Showcase across Web, Android, `interop-gtk`, and `interop-jvm` |
| `--NO-VIEWS` | Skips Views Showcase across Web, Android, and `views-gtk` |
| `--NO-JVM` | Skips `interop-jvm` (`jpackage` desktop JVM bundles) |

- **Carry-Forward Behavior**: Skipped targets preserve their previously published Web bundles and Release binaries for that PR, displaying the original commit SHA and a `Carried from <sha>` badge on the portal and sticky PR comment.
- **Partial Failures**: If one platform job fails, succeeded platforms still publish normally while previously built artifacts for the failed platform are preserved and annotated with a failure badge linking to the failed run.

### Step 4: Birch PR & Reporting Requirements
1. Never commit `build/`, `.gradle/`, `_previews_work/`, or preview artifacts.
2. Target `main` and request `NikitaKurganovich` as reviewer (`--base main --reviewer NikitaKurganovich`).
3. Include the predictable GitHub Pages preview links in the PR body (or wait for the sticky PR comment from `PR Samples Publish`):
   - PR Portal: `[https://nikitakurganovich.github.io/birch/previews/pr-<N>/](https://nikitakurganovich.github.io/birch/previews/pr-<N>/)`
   - All PR Previews: `[https://nikitakurganovich.github.io/birch/previews/](https://nikitakurganovich.github.io/birch/previews/)`
4. When reporting back to the user, format both the GitHub PR URL and preview URLs as clickable Markdown links rather than backtick inline code spans so desktop and mobile reviewers can open them with one tap.

---

## 2. Environment Prerequisites

- **Java JDK Version**:
  - The host default may point to JDK 27+, which causes Gradle Kotlin daemon failures (`IllegalArgumentException: 27.0.1.0.2`).
  - **Always** export JDK 21 before invoking Gradle:
    ```bash
    export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
    export PATH="$JAVA_HOME/bin:$PATH"
    ```
- **Android SDK**:
  - Platform tools: `~/Android/Sdk/platform-tools/adb`
  - Build tools (`aapt2`, `apksigner`, `zipalign`): `~/Android/Sdk/build-tools/<latest>`

---

## 3. Samples Directory Overview

```text
samples/
├── birch/
│   ├── app/         # Core 4-screen Birch parity gallery & Web/iOS entry points (commonMain, webMain, iosMain, pure native targets)
│   ├── android/     # Android app hosting BirchView (applicationId: dev.babananick.birch.sample.birchandroid)
│   ├── gtk/         # Thin GTK4 desktop shell consuming :samples:birch:app + :birch-gtk
│   └── ios/         # iOS app hosting BirchUIKitView (SwiftUI + Birch framework)
├── showcase/
│   ├── interop/     # Unified Native + CMP interop showcase (shared + app + android + gtk + ios)
│   └── views/       # Pure-Birch Lazy/Grid/Paint/Theme views showcase (app + android + gtk)
├── native/
│   ├── web/         # Vanilla ES6 + CSS reference implementation
│   └── android/     # Idiomatic Jetpack Compose implementation (applicationId: dev.babananick.birch.sample.nativeandroid)
└── COMPARISON.md    # Architecture analysis, feature parity matrix, and automated benchmarks
```

---

## 4. Optional: Local / Offline Tailscale Preview & Build Commands

For local iteration before pushing (or when testing offline on Tailscale devices), you can still build targets locally and host them via `.agents/skills/pr-creation/scripts/publish_static_site.py` and `.agents/skills/pr-creation/scripts/capture_desktop_screenshots.py`.

### A. Web Targets (Kotlin/JS & Kotlin/Wasm)

Use `*BrowserDistribution` (not `*BrowserProductionWebpack` alone) so Gradle copies `index.html`, resources, and compiled bundles into `build/dist/<target>/productionExecutable/`:

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew \
  :samples:birch:app:jsBrowserDistribution \
  :samples:birch:app:wasmJsBrowserDistribution \
  :samples:showcase:interop:app:jsBrowserDistribution \
  :samples:showcase:interop:app:wasmJsBrowserDistribution \
  :samples:showcase:views:app:jsBrowserDistribution \
  :samples:showcase:views:app:wasmJsBrowserDistribution
```

### B. Android Targets (Core, Native Compose, Interop & Views)

- **Package IDs**:
  - `:samples:birch:android` -> `dev.babananick.birch.sample.birchandroid` (`Birch Demo`)
  - `:samples:native:android` -> `dev.babananick.birch.sample.nativeandroid` (`Birch Native Demo`)
  - `:samples:showcase:interop:android` -> `dev.babananick.birch.sample.interop` (`Birch Interop Showcase`)
  - `:samples:showcase:views:android` -> `dev.babananick.birch.sample.views` (`Birch Views Showcase`)

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew \
  :samples:birch:android:assembleDebug \
  :samples:native:android:assembleDebug \
  :samples:showcase:interop:android:assembleDebug \
  :samples:showcase:views:android:assembleDebug
```

### C. Desktop Birch (GTK4, C Host & JVM Portable Packaging)

1. **Interactive Local Runs**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:gtk:runDebugExecutableLinuxX64
   ./gradlew :samples:showcase:interop:app:runDesktop
   ./gradlew :samples:showcase:views:gtk:runDebugExecutableLinuxX64
   ```
   Optional flags: GTK4 samples (`:samples:birch:gtk`, `:samples:showcase:views:gtk`) accept `--devtools` and `--css <path>`.

2. **Local Release Build + Portable Linux Packaging Smoke Test**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew \
     :samples:birch:gtk:linkReleaseExecutableLinuxX64 \
     :samples:showcase:views:gtk:linkReleaseExecutableLinuxX64 \
     :samples:showcase:interop:gtk:linkReleaseStaticLinuxX64 \
     :samples:showcase:interop:app:prepareDesktopJpackageInput
   make -C samples/showcase/interop/gtk/c_host BUILD_TYPE=release LINK_MODE=static
   /usr/bin/python3 .github/scripts/package_desktop.py --os linux --workspace "$PWD" --out build/portable/linux
   ```

3. **Capture Offscreen Desktop Screenshots (Hyprland Headless)**:
   ```bash
   /usr/bin/python3 .agents/skills/pr-creation/scripts/capture_desktop_screenshots.py
   ```
   Outputs land in `build/screenshots/`: `birch-gtk.png`, `views-gtk.png`, `interop-jvm.png`, `interop-gtk.png`.

### D. Local Tailscale Static Hosting & Guardrails

- **NEVER run `tailscale serve reset`** — on this machine, port `443` proxies T3 Code (`http://127.0.0.1:3773`). Always serve local previews on port `8443` via `publish_static_site.py`.
- **CRITICAL**: Do **not** launch preview servers via an agent tool `IsDaemon` background task; use `publish_static_site.py`'s detached `systemd --user` service (`birch-pr-previews.service`).

```bash
# Publish current branch's built samples locally to Tailscale HTTPS :8443
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py \
  --title "Add XYZ widget" \
  --summary "Local Web JS/Wasm, Android APKs, and desktop screenshots"

# List or prune local previews
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py --list
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py --prune <slug>
```
