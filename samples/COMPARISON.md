# Birch vs. Native Samples — Size, Build Time, RAM, and Performance Comparison

This report compares the **Birch** multiplatform sample implementations (`samples/birch/`) against hand-written **native stack** equivalents (`samples/native/`) across Desktop (Linux x64), Web, and Android.

All numbers below were directly measured on this host rather than estimated. Android **runtime** metrics (cold start, PSS RAM, `gfxinfo` frame stats) are omitted for now because hardware virtualization is disabled in BIOS on this machine (no `/dev/kvm` and no physical device connected); exact `adb` commands to capture them are provided at the bottom.

---

## 1. Test Environment

| Component | Version / Spec |
|---|---|
| **OS / Kernel** | Linux `7.2.15-1-omarchy` (`x86_64`) |
| **CPU** | AMD Ryzen 5 3600 (6 cores / 12 threads) |
| **System RAM** | 15 GiB |
| **C Compiler** | GCC `16.2.1 20260810` (`-std=c11`) |
| **raylib** | `6.2.0` (Homebrew, dynamically linked `libraylib.so.620`) |
| **JDK** | OpenJDK `21.0.10` |
| **Kotlin / AGP** | Kotlin `2.2.20`, AGP `8.13.0` |
| **Compose** | Compose Runtime `1.9.2`, Compose BOM `2025.09.00` |
| **Browser** | Chromium `155.0.8059.84` (headless CDP, `420×640` viewport) |

---

## 2. Better Performance Metrics Than Raw FPS

On a 60 Hz display (or VSync-enabled desktop/browser loop), raw **FPS saturates at 60 FPS** for simple UIs. As the measurements below show, both Birch and Native hit ~60 FPS on Web and Desktop, which hides large differences in CPU work, latency, and startup cost.

To evaluate UI frameworks meaningfully, track these metrics instead:

1. **Frame CPU Time (`ms/frame`) & Core Utilization (`%`) at 60 FPS** — How much of the `16.67 ms` (60 Hz) or `8.33 ms` (120 Hz) frame budget is spent in application/framework code vs. idle headroom.
2. **State-Update / Interaction Latency (`ms/update`)** — Time from input event (button click) to committed visual/DOM update (measured here via 100 sequential counter increments).
3. **Cold Startup / Time to First Render (`ms`)** — Time from process/navigation start to first interactive UI (`Birch Counter` visible).
4. **Main-Thread Breakdown (`ScriptDuration`, `LayoutDuration`, `RecalcStyleDuration`)** — Separates framework scripting/recomposition cost from browser or OS layout/paint work during active animations.
5. **Memory Footprint (`VmRSS`, `PSS`, `RssAnon`, `JSHeapUsedSize`, Android `Total PSS`)** — Distinguishes framework-owned anonymous heap (`RssAnon` / `Private_Dirty`) from shared GPU/driver mappings.
6. **Tail Frame Time (`p95` / `p99` ms) & Janky Frame `%`** — Captures GC pauses, shader compilation, or recomposition spikes that average FPS hides (e.g. `dumpsys gfxinfo <pkg> framestats` on Android).

---

## 3. Desktop Comparison (`Linux x64`: Birch raylib vs. Native C11 + raylib)

- **Birch:** `:samples:birch:app` (`app.kexe`, Kotlin/Native + Compose Runtime + `birch-raylib`)
- **Native:** `samples/native/desktop` (`birch-native`, C11 + `raylib` + `rlgl`)

### Executable Size & Build Time

| Metric | Birch (`app.kexe`) | Native C (`birch-native`) | Ratio (Birch / Native) |
|---|---|---|---|
| **Debug executable size** | `20,466,960 B` (`19.52 MiB`) | `63,376 B` (`61.9 KiB`) | **323×** |
| **Release executable size** | `5,672,640 B` (`5.41 MiB`) | `38,472 B` (`37.6 KiB`, `34.5 KiB` stripped) | **147×** (`161×` vs stripped) |
| **Release + Noto Sans TTFs** *(apples-to-apples)* | `5,672,640 B` (`5.41 MiB`, fonts embedded) | `901,336 B` (`880.2 KiB`, external TTFs) | **6.3×** |
| **Clean module build (Debug)** | `7.637 s` | `0.267 s` | **28.6×** |
| **Clean module build (Release)** | `48.247 s` | `0.470 s` | **102.7×** |
| **Incremental rebuild (Debug, 1-line edit)** | `7.596 s` | `0.267 s` *(full `.c` recompile)* | **28.4×** |
| **Incremental rebuild (Release, 1-line edit)** | `46.537 s` | `0.470 s` *(full `.c` recompile)* | **99.0×** |

> **Notes:**
> - `birch-raylib` Base64-embeds `NotoSans-Regular.ttf` (`431,364 B`) and `NotoSans-SemiBold.ttf` (`431,500 B`) directly into the binary via `BirchFontsData.kt`, whereas `birch-native` loads those TTFs from disk at startup.
> - Both binaries dynamically link `libraylib.so.620`; Birch additionally links `libresolv`, `libpthread`, `libcrypt`, `libgcc_s`, etc. for the Kotlin/Native runtime.
> - Clean Birch desktop builds above ran `:samples:birch:app:clean` + link with `--no-build-cache` (warm Gradle daemon, core libraries cached).

### Runtime Memory & CPU (`Counter` screen @ 60 FPS VSync, 5.0 s `/proc` sample)

| Metric | Birch Release (`app.kexe`) | Native Release (`birch-native`) | Delta |
|---|---|---|---|
| **Target FPS** | `60` (VSync) | `60` (VSync) | — |
| **Total `VmRSS` / `VmHWM`** | `111,560 KiB` (`108.95 MiB`) | `94,280 KiB` (`92.07 MiB`) | `+16.88 MiB` (`1.18×`) |
| **Proportional Set Size (`Pss`)** | `90,434 KiB` (`88.31 MiB`) | `73,175 KiB` (`71.46 MiB`) | `+16.85 MiB` (`1.24×`) |
| **`Private_Dirty`** | `43,696 KiB` (`42.67 MiB`) | `30,688 KiB` (`29.97 MiB`) | `+12.70 MiB` (`1.42×`) |
| **`RssAnon` (private heap/stack)** | `30,972 KiB` (`30.25 MiB`) | `17,900 KiB` (`17.48 MiB`) | `+12.77 MiB` (`1.73×`) |
| **CPU % of 1 core (Release idle)** | `4.99%` (`0.25 s` / `5.01 s`, `~0.83 ms/frame`) | `6.19%` (`0.31 s` / `5.01 s`, `~1.03 ms/frame`) | within `10 ms` `CLK_TCK` tick noise |
| **CPU % of 1 core (Debug idle, 5.1 s)** | `13.11%` (`0.67 s` / `5.11 s`) | `6.27%` (`0.32 s` / `5.11 s`) | Birch Debug `2.09×` higher |

> **Notes:**
> - Roughly `~60–75 MiB` of baseline RSS in both processes comes from shared/file-backed OpenGL/Mesa/Wayland/X11 driver mappings and `libraylib.so`. Subtracting that driver baseline highlights the actual app footprint: **`RssAnon` is `30.25 MiB` for Birch vs `17.48 MiB` for Native C**.
> - In release mode at idle, per-frame CPU is dominated in both apps by raylib's immediate-mode frame loop and OpenGL buffer swap (~`0.8–1.0 ms/frame`), whereas unoptimized Kotlin/Native debug binaries spend noticeably more CPU per frame (`13.11%` vs `6.27%`).
> - For the full symbol-, `smaps`-, and `SIGPROF`-level breakdown (why both apps spend `~747 µs/frame` in `WaitTime()` busy-spinning, plus Birch's `+2.19 MiB` UTF-16 Base64 font constants, `128 KiB` Kotlin/Native GC slabs, and `154.4/frame` `posix_memalign` cinterop churn), see [Desktop Raylib CPU & Memory Profiling](../docs/renderers/desktop-raylib-profiling.md).

---

## 4. Web Comparison (Birch `js(IR)` & `wasmJs` vs. Native HTML/CSS/JS)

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

## 5. Android Comparison (Birch Android vs. Native Jetpack Compose)

- **Birch:** `:samples:birch:android` (`birch.sample.birchandroid`, uses `:birch-android` mirror renderer + `:samples:birch:app` + Compose Runtime)
- **Native:** `:samples:native:android` (`birch.sample.nativeandroid`, pure Jetpack Compose UI + Material 3)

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

*Not collected on this host* — hardware virtualization is disabled in BIOS (`/dev/kvm` absent) and no physical Android device is attached. Once an emulator or device is available, both APKs are already built and ready to profile via `adb` (see §7).

On Android, Birch runs a **dual-composition mirror** (`BirchView` hosts a child Compose composition writing snapshot-backed `BirchNode`s, which a parent Compose UI composition reads and renders). Because both apps pull in the same Jetpack Compose + Material 3 AARs, APK sizes differ by only **~1%**, while runtime memory/frame cost for Birch adds the extra `BirchNode` tree and child composition slot table on top of Compose UI.

---

## 6. Key Observations

1. **Web shows the biggest gap today:** `18.1 KiB` raw (`4.8 KiB` gzip) for vanilla HTML/CSS/JS vs. `573 KiB` (`167 KiB` gzip) for `birch-js` and `747 KiB` (`244 KiB` gzip) for `birch-wasmJs` — driven by bundling Compose Runtime, `kotlinx-coroutines-core`, `androidx.collection`, and Kotlin stdlib. `birch-wasmJs` already cuts cold start down to `63.6 ms`.
2. **Desktop binary size is dominated by K/N + embedded fonts:** `5.41 MiB` vs. `37.6 KiB` (`~6.3×` larger even when counting the two external `NotoSans` TTFs alongside `birch-native`), and release linking takes `~48 s` vs. `0.47 s` in C.
3. **Android size and build overhead are very modest:** Because `birch-android` already targets Jetpack Compose UI, adding `:birch-core`, `:birch-animation`, and `:samples:birch:app` only adds `~82 KiB` (`+1.1%`) to the release APK and `~0.65 s` to incremental debug builds.
4. **Raw FPS hides real differences:** Every runnable target hits 60 FPS VSync cleanly. Tracking **state-update latency**, **cold render time**, **`RssAnon` / `JSHeap`**, **CPU ms/frame**, and **payload size** gives a much truer picture of Birch's current overhead.

---

## 7. Reproducing These Measurements

### Desktop (Linux x64)
```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"

# Build Birch & Native
./gradlew :samples:birch:app:linkReleaseExecutableLinuxX64
make -C samples/native/desktop clean release

# Run either app
./samples/birch/app/build/bin/linuxX64/releaseExecutable/app.kexe
./samples/native/desktop/build/release/birch-native
```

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
adb shell am force-stop birch.sample.birchandroid && adb shell am start -W -n birch.sample.birchandroid/.MainActivity
adb shell am force-stop birch.sample.nativeandroid && adb shell am start -W -n birch.sample.nativeandroid/.MainActivity

# Memory footprint (Total PSS & Private Dirty)
adb shell dumpsys meminfo birch.sample.birchandroid
adb shell dumpsys meminfo birch.sample.nativeandroid

# Frame timing & jank % after interacting with Animation / Scroll screens
adb shell dumpsys gfxinfo birch.sample.birchandroid reset
# ...interact on Animation / Scroll...
adb shell dumpsys gfxinfo birch.sample.birchandroid framestats

adb shell dumpsys gfxinfo birch.sample.nativeandroid reset
# ...interact on Animation / Scroll...
adb shell dumpsys gfxinfo birch.sample.nativeandroid framestats
```

---

## 8. Desktop Raylib Optimization ROI: What Is (and Isn't) Worth Optimizing

Based on the detailed profiles in [Desktop Raylib CPU & Memory Profiling](../docs/renderers/desktop-raylib-profiling.md), only a small set of optimizations meaningfully pay off in practice.

### Worth Optimizing (High Impact, Reasonable Effort)

1. **Idle CPU (`-66%` to `-95%`) — Highest ROI**
   - Dropping the redundant `SetTargetFPS(60)` call when `FLAG_VSYNC_HINT` is active in [`BirchRaylibHost.kt`](../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L77-L79) (and [`main.c`](native/desktop/src/main.c#L807-L809)) is a one-line fix that removes the `~747 µs/frame` `WaitTime()` busy-spin (`~66–72%` of total idle CPU).
   - Switching to **render-on-dirty** (redrawing only when Compose commits, an animation ticks, or input arrives) drops idle CPU from `~6–7%` down to near `0%`, directly improving laptop battery life and thermals.

2. **Dirty-Flag Layout + Caching `Modifier` / UTF-8 `cinterop` Buffers — Worth It for Scaling**
   - On the small `Counter` demo, Birch's app-side CPU is only `226 µs/frame` (`90 µs` layout + `136 µs` draw), so frame budgets feel effortless today.
   - However, clearing all measurements on every tick (`clearMeasuredSizes`), allocating `~1.29 MiB/s` of Kotlin GC objects (`growWeight()`, `modifierSpec()`, `cColor()`), and executing `154` `posix_memalign`/`free` calls per frame (`drawNode`, `textSize`) scale linearly with node count. Caching parsed modifier specs, dirty-flagging layout, and reusing persistent scratch C buffers / UTF-8 `CPointer`s keeps frame times flat on dense trees or 120 Hz displays and cuts Debug app-side CPU (`958 µs` → `<200 µs`).

3. **Raw Binary Font Embedding Instead of UTF-16 Base64 (`-2.2 MiB` Binary & RAM) — Clean Win**
   - Replacing `BirchFontsData.kt`'s Base64 UTF-16 string literals in [`BirchFonts.kt`](../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchFonts.kt#L44-L56) with raw binary embedding (C byte array / `.incbin` or external `.ttf` files) shrinks the `5.41 MiB` Release binary by **~40%**, saves **`2.19 MiB`** of permanently mapped `.data.rel.ro` RAM, and eliminates the **`~1.9 MiB`** startup decode allocation spike.

### Not Worth Chasing

- **The `~73.7 MiB` OpenGL/NVIDIA + `glibc [heap]` + raylib baseline:** Even the `37.6 KiB` C11 sample takes `75.3 MiB` RSS here. Driver/GL mappings cannot be shrunk meaningfully from Birch code; if ultra-low desktop memory is a primary goal, use a native toolkit backend (such as `birch-gtk`) rather than OpenGL + raylib.
- **The `~5–8 MiB` Kotlin/Native GC + `1.6 MiB` Compose Runtime `.text` baseline:** This is the fixed footprint of running Compose Runtime + Coroutines on Kotlin/Native. Running `strip` removes `~923 KiB` of disk-only `.symtab`/`.strtab` tables, but saves `0 B` of runtime RAM.
- **Mirroring every `NodeProp` out of Compose Snapshot state (for `birch-raylib` read-side frame CPU):** On Release builds of typical trees, `snapshots.readable` costs only a few microseconds per frame. However, write-side `NodeProp` overhead, redundant second snapshot flushes, and per-node `SnapshotStateList` memory across non-mirror renderers remain tracked in `#15` (and become straightforward to drop once `:birch-android` moves to direct `UiApplier` in `docs/plans/compose-interop.md`).

### Bottom Line

- **For a lightweight cross-platform dev/demo desktop host:** Fix **#1 (VSync busy-spin / dirty redraw)** and **#3 (raw font embedding)** — minimal code for maximum CPU and binary/RAM savings.
- **For dense, production desktop apps on `birch-raylib`:** Also implement **#2 (dirty layout + `cinterop`/UTF-8 caching)** so frame time and GC allocation rate stay constant as UI complexity grows.
