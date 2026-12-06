---
name: pr-creation
description: >-
  End-to-end Birch PR creation workflow: implement a feature or fix, run multiplatform tests, build Birch
  core/showcase/native samples and capture offscreen desktop screenshots, publish a static preview site on
  Tailscale HTTPS (`tailscale serve`), open a GitHub PR as `t3-ai-bot[bot]` with the live preview URL, and
  set `NikitaKurganovich` as reviewer.
---

# Birch PR Creation, Sample Hosting & Review Runbook

This skill defines the full workflow for delivering a change in `NikitaKurganovich/birch`: implementing a feature or fix, validating tests, building sample targets and desktop screenshots, publishing a persistent static preview site via Tailscale HTTPS, and creating a pull request as `t3-ai-bot[bot]` with `NikitaKurganovich` requested as reviewer.

---

## 1. End-to-End Workflow (At a Glance)

### Step 1: Implement Feature or Fix & Run Tests
1. Create or check out a dedicated branch off up-to-date `main`:
   ```bash
   git fetch github main
   git checkout -b <type>/<short-topic> github/main
   ```
2. Export **JDK 21** before running any Gradle task (see [Environment Prerequisites](#2-environment-prerequisites)).
3. Implement the feature or fix. Whenever creating or modifying widgets, Applier logic, layout nodes, navigation, or native bindings, follow the five mandatory verification invariants in [`.agents/skills/compose-applier-native-testing/SKILL.md`](../compose-applier-native-testing/SKILL.md).
4. Run the relevant multiplatform test suites (matching `.github/workflows/ci.yml`):
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"

   ./gradlew :birch-core:jvmTest :birch-interop:jvmTest :birch-animation:jvmTest :birch-compose:jvmTest --console=plain
   ./gradlew :birch-core:linuxX64Test :birch-interop:linuxX64Test :birch-animation:linuxX64Test :birch-gtk:linuxX64Test :birch-raylib:linuxX64Test --console=plain
   ./gradlew :birch-core:jsBrowserTest :birch-core:wasmJsBrowserTest :birch-web:jsBrowserTest :birch-web:wasmJsBrowserTest --console=plain
   ```

### Step 2: Build Samples & Capture Desktop Screenshots
1. Build the sample targets relevant to your changes (or the full sample matrix below) — Web JS/Wasm bundles (`*BrowserDistribution`), Android APKs (`assembleDebug`), and Linux desktop binaries (`gtk`, `raylib`, `interop:app:compileKotlinJvm`, native C hosts).
2. Capture offscreen desktop screenshots using the Hyprland headless capture script:
   ```bash
   /usr/bin/python3 .agents/skills/pr-creation/scripts/capture_desktop_screenshots.py
   ```
3. Visually inspect the generated PNGs in `build/screenshots/` with `read_file` before publishing or reporting them.

### Step 3: Publish Static Preview Site on Tailscale
1. Generate the self-contained static preview site under `~/.local/share/birch-previews/<branch-slug>/` and expose `~/.local/share/birch-previews` via Tailscale HTTPS on port `8443`:
   ```bash
   /usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py \
     --title "<PR or feature title>" \
     --summary "<1-line summary of changes>"
   ```
   - `publish_static_site.py` prints JSON containing `previewUrl` (`https://<tailnet-host>:8443/<branch-slug>/`), `indexUrl`, `manifestUrl`, `localUrl`, `serviceUnit`, and artifact counts.
   - It writes self-contained static files to `~/.local/share/birch-previews/<branch-slug>/` plus a standalone server script at `~/.local/share/birch-previews/.server/static_server.py`, runs a single worktree-independent `systemd --user` unit (`birch-pr-previews.service`) bound to `127.0.0.1:8444`, and fronts it with `tailscale serve --bg --https=8443 http://127.0.0.1:8444`.
   - **CRITICAL**: Do **not** launch preview servers via an agent tool `IsDaemon` background task (T3 Code cancels agent background tasks on server restarts). Using `publish_static_site.py`'s detached `systemd --user` unit ensures previews survive both T3 Code restarts and worktree deletion.
2. Verify the published URLs with `curl` (see [Verification Checklist](#6-verification-checklist)).

### Step 4: Commit, Push & Create PR as `t3-ai-bot[bot]`
1. Confirm your git author resolves to `t3-ai-bot[bot]`:
   ```bash
   git config user.name   # must print: t3-ai-bot[bot]
   ```
2. Stage and commit only intended source/test/doc changes (do **not** commit `build/`, `.gradle/`, or preview artifacts):
   ```bash
   git status
   git add <files...>
   git commit -m "<concise commit message>"
   git push -u github HEAD
   ```
3. Write the PR body to a temporary file (e.g. `/tmp/pr-body.md`) and include the live Tailscale preview link prominently:
   ```markdown
   ## Summary
   - <what changed and why>

   ## Live Tailscale Preview
   - Preview portal: [https://<tailnet-host>:8443/<slug>/](https://<tailnet-host>:8443/<slug>/)
   - All PR previews: [https://<tailnet-host>:8443/](https://<tailnet-host>:8443/)

   ## Evidence
   - <exact Gradle/native/browser tests run and observed counts>
   - <sample targets built, desktop screenshots inspected, static site verified>

   ## Merge Risk
   - <door type (one-way vs two-way), blast radius, and known gaps>
   ```
4. Create the PR using `~/.config/birch/birch-bot-token gh` (NEVER T3 Code's GitHub write MCP tools) and set `NikitaKurganovich` as reviewer:
   ```bash
   ~/.config/birch/birch-bot-token gh pr create \
     -R NikitaKurganovich/birch \
     --base main \
     --reviewer NikitaKurganovich \
     --title "<PR title>" \
     --body-file /tmp/pr-body.md
   ```
   - **CRITICAL (`~/.agents/AGENTS.md`)**: Do **NOT** use `pull_request_create`, `pull_request_update`, `pull_request_respond`, `pull_request_review`, or `pull_request_merge` MCP tools — they act as `NikitaKurganovich` rather than `t3-ai-bot[bot]`.
   - **Never** fall back to `NikitaKurganovich` if `birch-bot-token` fails or lacks permissions; stop and report the error. Never print raw tokens.
   - **If a PR already exists for the branch**, update it and ensure `NikitaKurganovich` is assigned as reviewer:
     ```bash
     ~/.config/birch/birch-bot-token gh pr edit \
       -R NikitaKurganovich/birch <pr-number> \
       --add-reviewer NikitaKurganovich \
       --title "<PR title>" \
       --body-file /tmp/pr-body.md
     ```
5. Call T3 Code's `link_pull_request` MCP tool with the returned PR URL so T3 Code tracks the PR in the thread.

### Step 5: Report Back with Clickable Links
- Always format both the GitHub PR URL and Tailscale preview URLs (`[https://<tailnet-host>:8443/<slug>/](https://<tailnet-host>:8443/<slug>/)`) as clickable Markdown links rather than backtick inline code spans so desktop and mobile reviewers can open them with one tap.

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

## 4. Build & Screenshot Procedures

### A. Web Targets (Kotlin/JS & Kotlin/Wasm)

Use `*BrowserDistribution` (not `*BrowserProductionWebpack` alone) so Gradle copies `index.html`, resources, and compiled bundles into `build/dist/<target>/productionExecutable/`:

1. **Birch Core (Kotlin/JS & Kotlin/Wasm)**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:app:jsBrowserDistribution :samples:birch:app:wasmJsBrowserDistribution
   ```
   *Outputs*:
   - `samples/birch/app/build/dist/js/productionExecutable/`
   - `samples/birch/app/build/dist/wasmJs/productionExecutable/`

2. **Showcases (Interop & Views Web Bundles)**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew \
     :samples:showcase:interop:app:jsBrowserDistribution \
     :samples:showcase:interop:app:wasmJsBrowserDistribution \
     :samples:showcase:views:app:jsBrowserDistribution \
     :samples:showcase:views:app:wasmJsBrowserDistribution
   ```

3. **Native Web**:
   - Location: `samples/native/web/` (`index.html`, `app.js`, `styles.css` — zero-build static files, automatically bundled by `publish_static_site.py`).

### B. Android Targets (Core, Native Compose, Interop & Views)

- **Package IDs**:
  - `:samples:birch:android` -> `birch.sample.birchandroid` (label: `Birch Demo`)
  - `:samples:native:android` -> `birch.sample.nativeandroid` (label: `Birch Native Demo`)
  - `:samples:showcase:interop:android` -> `birch.sample.interop` (label: `Birch Interop Showcase`)
  - `:samples:showcase:views:android` -> `birch.sample.views` (label: `Birch Views Showcase`)
- **Debug Keystore Conflict Pitfall**:
  - Android refuses to install an APK if the same `applicationId` is already installed on the device signed by a different debug keystore (`~/.android/debug.keystore`). Uninstall any conflicting package or use distinct `applicationId`s as configured above.

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew \
  :samples:birch:android:assembleDebug \
  :samples:native:android:assembleDebug \
  :samples:showcase:interop:android:assembleDebug \
  :samples:showcase:views:android:assembleDebug
```

`publish_static_site.py` reads the Gradle outputs directly (`samples/**/build/outputs/apk/debug/android-debug.apk`) and also falls back to `build/apks/*.apk` (picking whichever is newer).

### C. Desktop Birch (GTK4, raylib & JVM) & Native (C + raylib)

1. **Interactive Local Runs**:
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"
   ./gradlew :samples:birch:gtk:runDebugExecutableLinuxX64
   ./gradlew :samples:birch:raylib:runDebugExecutableLinuxX64
   ./gradlew :samples:showcase:interop:app:runDesktop
   ./gradlew :samples:showcase:views:gtk:runDebugExecutableLinuxX64
   ./gradlew :samples:showcase:views:raylib:runDebugExecutableLinuxX64
   make -C samples/native/desktop run
   ```
   Optional flags: GTK4 (`:samples:birch:gtk`, `:samples:showcase:views:gtk`) and raylib (`:samples:birch:raylib`, `:samples:showcase:views:raylib`) samples accept `--devtools`; GTK4 targets also accept `--css <path>`.

2. **Link & Capture Offscreen Desktop Screenshots**:
   Uses a temporary Hyprland `headless` virtual output (`hyprctl output create headless`) + `grim` + Pillow crop so screenshots are captured offscreen without disturbing active monitors or focus:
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
   # Optional Interop C hosts:
   # ./gradlew :samples:showcase:interop:gtk:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/gtk/c_host
   # ./gradlew :samples:showcase:interop:raylib:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/raylib/c_host

   /usr/bin/python3 .agents/skills/pr-creation/scripts/capture_desktop_screenshots.py
   ```
   - Filter targets with `--targets gtk,raylib,views-gtk,views-raylib,native,interop-jvm,interop-gtk,interop-raylib`.
   - Pass `--build-type release` (after `linkReleaseExecutableLinuxX64`) for release binaries.
   - Outputs land in `build/screenshots/`: `birch-gtk.png`, `birch-raylib.png`, `views-gtk.png`, `views-raylib.png`, `interop-jvm.png`, `interop-gtk.png`, `interop-raylib.png`, `native-desktop.png`.
   - Inspect captured PNGs with `read_file` before publishing.

---

## 5. Static Site Hosting & Tailscale Serve Management

### How `publish_static_site.py` Works
- Stages built artifacts atomically into `~/.local/share/birch-previews/<slug>/`:
  - `index.html` & `manifest.json` (with relative links only — works cleanly under `/<slug>/`)
  - `apks/*.apk` (any built core/native/interop/views APKs)
  - `<web-app-id>/` (`birch-wasm`, `birch-js`, `native`, `interop-wasm`, `interop-js`, `views-wasm`, `views-js`)
  - `screenshots/*.png` (all captured desktop PNGs)
- Updates the root portal `~/.local/share/birch-previews/index.html` and `manifest.json` listing all published previews newest-first.
- Installs a worktree-independent stdlib static HTTP server at `~/.local/share/birch-previews/.server/static_server.py` (supporting RFC 7233 `206 Partial Content` byte ranges for Android APKs, `.wasm`/`.mjs` MIME types, trailing-slash directory redirects, and hidden-path blocking) and manages it via a single detached `systemd --user` service (`birch-pr-previews.service` on `127.0.0.1:8444`, surviving T3 Code restarts and worktree cleanup).
- Configures `tailscale serve --bg --https=8443 http://127.0.0.1:8444` (which works as the non-root `OperatorUser` without `sudo`) if not already configured.

### Tailscale Safety Guardrails
- **NEVER run `tailscale serve reset`** — on this machine, port `443` proxies T3 Code (`http://127.0.0.1:3773`). Resetting wipes it.
- Always host sample previews on dedicated port **`8443`** proxying loopback port **`8444`** (the defaults in `publish_static_site.py`). The script refuses to overwrite port `443` if another handler is bound there.

### Management Commands
```bash
# Publish current branch's built samples (auto-slug from branch name)
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py \
  --title "Add XYZ widget" \
  --summary "Web JS/Wasm, Android APKs, and desktop GTK4/raylib screenshots"

# Override slug or generate static files without starting systemd/Tailscale Serve
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py --slug pr-42 --no-serve

# List published previews
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py --list

# Remove an old preview after its PR merges and refresh the root index
/usr/bin/python3 .agents/skills/pr-creation/scripts/publish_static_site.py --prune <slug>

# Inspect or stop the loopback static server service
systemctl --user status birch-pr-previews.service
journalctl --user -u birch-pr-previews -n 50
systemctl --user stop birch-pr-previews.service

# Inspect or disable ONLY port 8443 Tailscale Serve (never use `reset`)
tailscale serve status
tailscale serve --https=8443 off
```

---

## 6. Verification Checklist

Run these checks after publishing and opening the PR:

```bash
# 1. Verify Tailscale Serve exposes port 8443 AND left port 443 (T3 Code) intact
tailscale serve status --json

# 2. Verify static preview portal, manifest, web MIME types, screenshots, and APK 206 byte ranges
TAILNET_HOST=$(tailscale status --json | /usr/bin/python3 -c 'import json,sys; print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))')
SLUG="<your-branch-slug>"
BASE_URL="https://${TAILNET_HOST}:8443/${SLUG}"

curl -sfI "https://${TAILNET_HOST}:8443/" | head -5
curl -sfI "${BASE_URL}/" | head -5
curl -sf "${BASE_URL}/manifest.json" | /usr/bin/python3 -m json.tool | head -30

# Verify Wasm/JS MIME types (for any built web bundles)
curl -sI "${BASE_URL}/birch-wasm/" | head -5
curl -sI "${BASE_URL}/interop-js/skiko.mjs" | head -5
curl -sI "${BASE_URL}/interop-js/skiko.wasm" | head -5

# Verify APK headers and HTTP 206 Partial Content (required by Android DownloadManager)
curl -sI "${BASE_URL}/apks/birch-sample-debug.apk" | head -8
curl -sD - -o /dev/null -H "Range: bytes=0-63" "${BASE_URL}/apks/birch-sample-debug.apk" | head -8

# Verify PR author is t3-ai-bot[bot] and NikitaKurganovich is requested as reviewer
~/.config/birch/birch-bot-token gh pr view -R NikitaKurganovich/birch <pr-number> \
  --json url,author,reviewRequests,headRefName,baseRefName
```
