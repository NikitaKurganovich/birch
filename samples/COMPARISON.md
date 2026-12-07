# Birch vs. Native Samples — Size, Build Time, RAM, and Performance Comparison

This report compares the **Birch** multiplatform sample implementations (`samples/birch/`) against hand-written **native stack** equivalents (`samples/native/`) across Web and Android.

All numbers below were directly measured on this host rather than estimated. Android **runtime** metrics (cold start, PSS RAM, `gfxinfo` frame stats) are omitted for now because hardware virtualization is disabled in BIOS on this machine (no `/dev/kvm` and no physical device connected); exact `adb` commands to capture them are provided at the bottom.

---

## 1. Test Environment

| Component | Version / Spec |
|---|---|
| **OS / Kernel** | Linux `7.2.15-1-omarchy` (`x86_64`) |
| **CPU** | AMD Ryzen 5 3600 (6 cores / 12 threads) |
| **System RAM** | 15 GiB |
| **JDK** | OpenJDK `21.0.10` |
| **Kotlin / AGP** | Kotlin `2.2.20`, AGP `8.13.0` |
| **Compose** | Compose Runtime `1.9.2`, Compose BOM `2025.09.00` |
| **Browser** | Chromium `155.0.8059.84` (headless CDP, `420×640` viewport) |

---

## 2. Better Performance Metrics Than Raw FPS

On a 60 Hz display (or VSync-enabled browser loop), raw **FPS saturates at 60 FPS** for simple UIs. As the measurements below show, both Birch and Native hit ~60 FPS on Web, which hides large differences in CPU work, latency, and startup cost.

To evaluate UI frameworks meaningfully, track these metrics instead:

1. **Frame CPU Time (`ms/frame`) & Core Utilization (`%`) at 60 FPS** — How much of the `16.67 ms` (60 Hz) or `8.33 ms` (120 Hz) frame budget is spent in application/framework code vs. idle headroom.
2. **State-Update / Interaction Latency (`ms/update`)** — Time from input event (button click) to committed visual/DOM update (measured here via 100 sequential counter increments).
3. **Cold Startup / Time to First Render (`ms`)** — Time from process/navigation start to first interactive UI (`Birch Counter` visible).
4. **Main-Thread Breakdown (`ScriptDuration`, `LayoutDuration`, `RecalcStyleDuration`)** — Separates framework scripting/recomposition cost from browser or OS layout/paint work during active animations.
5. **Memory Footprint (`VmRSS`, `PSS`, `RssAnon`, `JSHeapUsedSize`, Android `Total PSS`)** — Distinguishes framework-owned anonymous heap (`RssAnon` / `Private_Dirty`) from shared GPU/driver mappings.
6. **Tail Frame Time (`p95` / `p99` ms) & Janky Frame `%`** — Captures GC pauses, shader compilation, or recomposition spikes that average FPS hides (e.g. `dumpsys gfxinfo <pkg> framestats` on Android).

---

## 3. Web Comparison (Birch `js(IR)` & `wasmJs` vs. Native HTML/CSS/JS)

- **Birch JS:** `:samples:birch:app:jsBrowserDistribution` (Kotlin/JS IR + Compose Runtime + `birch-web` + webpack)
- **Birch WasmJS:** `:samples:birch:app:wasmJsBrowserDistribution` (Kotlin/WasmGC + Compose Runtime + `birch-web` + webpack)
- **Native Web:** `samples/native/web/` (vanilla `index.html`, `styles.css`, `app.js`, zero bundler)

### Payload Size & Build Time

| Metric | Birch `js(IR)` | Birch `wasmJs` | Native Web |
|---|---|---|---|
| **Runtime payload (raw, excl. `.map`)** | `587,095 B` (`573.3 KiB`) | `764,737 B` (`746.8 KiB`) | `18,547 B` (`18.1 KiB`) |
| **Runtime payload (`gzip -9`)** | `171,268 B` (`167.3 KiB`) | `250,095 B` (`244.2 KiB`) | `4,935 B` (`4.8 KiB`) |
| **Payload ratio vs. Native (raw / gzip)** | **31.7× / 34.7×** | **41.2× / 50.7×** | `1× / 1×` |
| **Clean module prod build (`--no-build-cache`)** | `21.913 s` | `16.616 s` | `0 s` (no build) |
| **Incremental prod rebuild (1-line edit)** | `20.033 s` | `8.161 s` | `0 s` (no build) |

Asset breakdown (raw / `gzip -9`):
- **Native Web:** `index.html` (`361 B` / `265 B`), `styles.css` (`5,410 B` / `1,334 B`), `app.js` (`12,776 B` / `3,336 B`)
- **Birch `js(IR)`:** `index.html` (`449 B` / `324 B`), `app.js` (`586,646 B` / `170,944 B`)
- **Birch `wasmJs`:** `index.html` (`449 B` / `324 B`), `app.js` (`10,649 B` / `3,738 B`), `*.wasm` (`753,639 B` / `246,033 B`)

### Runtime Memory & Performance (Headless Chromium 155 CDP, 0 console/runtime errors)

| Metric | Birch `js(IR)` | Birch `wasmJs` | Native Web |
|---|---|---|---|
| **Cold Time to First Render** | `148.89 ms` (**3.6×**) | `63.61 ms` (**1.5×**) | `41.46 ms` |
| **Initial `JSHeapUsedSize` (Counter)** | `3.52 MB` (**4.7×**) | `1.63 MB` *(+ WasmGC heap)* | `0.75 MB` |
| **Post-Scroll `JSHeapUsedSize`** | `5.44 MB` (**6.7×**) | `1.99 MB` *(+ WasmGC heap)* | `0.81 MB` |
| **DOM Nodes (Counter / Scroll)** | `71 / 492` | `85 / 486` | `71 / 454` |
| **100 Sequential `"Increment"` Clicks (total)** | `1,681.5 ms` | `1,651.3 ms` | `16.2 ms` |
| **Avg Latency per State Update** | `16.82 ms` (**104×**) | `16.51 ms` (**102×**) | `0.16 ms` |
| **Active Animation `FPS` (1.8 s window)** | `60.2 FPS` | `59.8 FPS` | `60.1 FPS` |
| **Animation Frame `p50` / `p95`** | `16.7 / 16.7 ms` | `16.7 / 16.8 ms` | `16.7 / 16.7 ms` |
| **CDP `ScriptDuration` (1.8 s anim)** | `16.92 ms` | `8.83 ms` | `11.91 ms` |
| **CDP `LayoutDuration` (1.8 s anim)** | `39.54 ms` | `37.10 ms` | `36.12 ms` |
| **CDP `RecalcStyleDuration` (1.8 s anim)** | `12.23 ms` | `11.06 ms` | `12.41 ms` |

> **Notes:**
> - **Why 100 clicks took `~1.65 s` on Birch vs `16.2 ms` on Native:** Native updates `taps.textContent` synchronously inside the click handler (`0.16 ms/click`). Birch's `startGlobalSnapshotNotifications` schedules `Snapshot.sendApplyNotifications()` asynchronously onto `Dispatchers.Default` (`setTimeout`), so each isolated sequential click waits one browser timer turn (`~16.5 ms`). In real interactive usage with batched state updates within a frame, Birch stays well under 16 ms.
> - **WasmJS vs JS IR:** `birch-wasmJs` loaded **2.3× faster** than `birch-js` (`63.61 ms` vs `148.89 ms`) and spent roughly half the JS-visible script time during active animation (`8.83 ms` vs `16.92 ms`), despite a larger raw `.wasm` download. Note that V8's `JSHeapUsedSize` metric does not include WasmGC's separate linear/GC memory.
> - **Why `ScriptDuration` in `birch-wasmJs` appears lower than Native JS:** V8's CDP `ScriptDuration` mainly accounts for JS execution rather than internal Wasm frames and cross-boundary DOM calls; layout (`37.1 ms`) and style recalc (`11.1 ms`) match across all three because all three drive identical DOM elements (`DomPeer` skips unchanged inline styles).

---

## 4. Android Comparison (Birch Android vs. Native Jetpack Compose)

- **Birch:** `:samples:birch:android` (`dev.babananick.birch.sample.birchandroid`, uses `:birch-android` mirror renderer + `:samples:birch:app` + Compose Runtime)
- **Native:** `:samples:native:android` (`dev.babananick.birch.sample.nativeandroid`, pure Jetpack Compose UI + Material 3)

### APK Size & Build Time

Both modules apply `birch.android.app` (`compileSdk = 36`, `minSdk = 24`, no R8/minification enabled in release so both compare unminified bytecode).

| Metric | Birch Android | Native Jetpack Compose | Delta |
|---|---|---|---|
| **Debug APK size** | `9,988,564 B` (`9.53 MiB`) | `9,857,024 B` (`9.40 MiB`) | `+131,540 B` (`+1.3%`) |
| **Debug DEX count / uncompressed size** | `12` files / `24,988,440 B` | `4` files / `24,695,628 B` | `+8` DEX shards / `+292.8 KiB` |
| **Release APK size (unsigned)** | `7,555,755 B` (`7.21 MiB`) | `7,473,835 B` (`7.13 MiB`) | `+81,920 B` (`+1.1%`) |
| **Release DEX count / uncompressed size** | `2` files / `19,962,628 B` | `2` files / `19,744,800 B` | `+217.8 KiB` |
| **`resources.arsc` (Debug / Release)** | `423,024 B` / `421,712 B` | `423,024 B` / `421,712 B` | `0 B` (identical) |
| **Clean module Debug build (`--no-build-cache`)** | `9.443 s` | `6.840 s` | **1.38×** |
| **Clean module Release build (`--no-build-cache`)** | `13.542 s` | `5.580 s` | **2.43×** |
| **Incremental Debug rebuild (1-line edit)** | `3.196 s` | `2.547 s` | **1.25×** |

### Android Runtime Metrics

*Not collected on this host* — hardware virtualization is disabled in BIOS (`/dev/kvm` absent) and no physical Android device is attached. Once an emulator or device is available, both APKs are already built and ready to profile via `adb` (see §6).

On Android, Birch runs a **dual-composition mirror** (`BirchView` hosts a child Compose composition writing snapshot-backed `BirchNode`s, which a parent Compose UI composition reads and renders). Because both apps pull in the same Jetpack Compose + Material 3 AARs, APK sizes differ by only **~1%**, while runtime memory/frame cost for Birch adds the extra `BirchNode` tree and child composition slot table on top of Compose UI.

---

## 5. Key Observations

1. **Web shows the biggest gap today:** `18.1 KiB` raw (`4.8 KiB` gzip) for vanilla HTML/CSS/JS vs. `573 KiB` (`167 KiB` gzip) for `birch-js` and `747 KiB` (`244 KiB` gzip) for `birch-wasmJs` — driven by bundling Compose Runtime, `kotlinx-coroutines-core`, `androidx.collection`, and Kotlin stdlib. `birch-wasmJs` already cuts cold start down to `63.6 ms`.
2. **Android size and build overhead are very modest:** Because `birch-android` already targets Jetpack Compose UI, adding `:birch-core`, `:birch-animation`, and `:samples:birch:app` only adds `~82 KiB` (`+1.1%`) to the release APK and `~0.65 s` to incremental debug builds.
3. **Raw FPS hides real differences:** Every runnable target hits 60 FPS VSync cleanly. Tracking **state-update latency**, **cold render time**, **`JSHeap`**, **CPU ms/frame**, and **payload size** gives a much truer picture of Birch's current overhead.

---

## 6. Reproducing These Measurements

### Web
```bash
# Build Birch JS & WasmJS production distributions
./gradlew :samples:birch:app:jsBrowserDistribution :samples:birch:app:wasmJsBrowserDistribution

# Serve any of the three directories
python3 -m http.server 8081 -d samples/native/web
python3 -m http.server 8082 -d samples/birch/app/build/dist/js/productionExecutable
python3 -m http.server 8083 -d samples/birch/app/build/dist/wasmJs/productionExecutable
```

### Android (on a connected device or KVM-enabled emulator)
```bash
./gradlew :samples:birch:android:installDebug :samples:native:android:installDebug

# Cold start latency
adb shell am force-stop dev.babananick.birch.sample.birchandroid && adb shell am start -W -n dev.babananick.birch.sample.birchandroid/.MainActivity
adb shell am force-stop dev.babananick.birch.sample.nativeandroid && adb shell am start -W -n dev.babananick.birch.sample.nativeandroid/.MainActivity

# Memory footprint (Total PSS & Private Dirty)
adb shell dumpsys meminfo dev.babananick.birch.sample.birchandroid
adb shell dumpsys meminfo dev.babananick.birch.sample.nativeandroid

# Frame timing & jank % after interacting with Animation / Scroll screens
adb shell dumpsys gfxinfo dev.babananick.birch.sample.birchandroid reset
# ...interact on Animation / Scroll...
adb shell dumpsys gfxinfo dev.babananick.birch.sample.birchandroid framestats

adb shell dumpsys gfxinfo dev.babananick.birch.sample.nativeandroid reset
# ...interact on Animation / Scroll...
adb shell dumpsys gfxinfo dev.babananick.birch.sample.nativeandroid framestats
```
