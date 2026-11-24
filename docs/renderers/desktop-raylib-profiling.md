# Desktop Raylib CPU & Memory Profiling (`birch-raylib` vs. Native C11)

This report explains **why** the desktop raylib sample applications (`app.kexe` vs. `birch-native`) consume their measured RAM (`~75–94 MiB` RSS) and idle CPU (`~6.0–11%` of one core at 60 FPS), and pinpoints the exact runtime, allocation, and code-level reasons why Birch's Kotlin/Native build takes **more memory and CPU time** than the C11 replica.

All figures below were measured directly on the host rather than estimated.

---

## 1. Executive Summary (Two Separate Layers of Cost)

Desktop raylib overhead splits cleanly into two independent layers:

1. **Shared raylib + OpenGL driver baseline (`~75.3 MiB` RSS, `~6.0–6.2%` idle CPU):**
   Both `birch-native` and `app.kexe` carry the same desktop cost regardless of language:
   - **Memory:** **`~57.1 MiB` (`58,512–58,552 KiB`) RSS** from the NVIDIA OpenGL user-space driver (`libnvidia-glcore.so` & friends) plus **`~9.5 MiB` (`9,732–9,864 KiB`)** in `glibc [heap]` for OpenGL context state and raylib's 64px `Noto Sans` font atlases (`stb_truetype`), plus **`~6.7–7.0 MiB`** for `libraylib.so` and X11/Wayland libraries.
   - **CPU:** **`747–748 µs/frame` (`~66–72%` of total idle CPU!)** inside `WaitTime()` because both apps enable **`FLAG_VSYNC_HINT` AND `SetTargetFPS(60)`** simultaneously — causing raylib to busy-spin polling `[vdso] clock_gettime` via `glfwGetTime()` at the end of every frame — inside an immediate-mode 60 FPS continuous redraw loop that also submits an OpenGL 4×MSAA swap (`~166–180 µs` CPU/frame) even when the UI is completely static.

2. **Birch Kotlin/Native + Compose delta (`+12.5 MiB` post-GC / `+16.1 MiB` peak RSS, `2.08×` app CPU in Release / `8.81×` in Debug):**
   On top of that shared baseline, `app.kexe` adds:
   - **`+8.06 MiB` steady-state (`+11.47 MiB` pre-GC peak) anonymous heap (`RssAnon`):** Kotlin/Native's `CustomAllocator` allocates `128 KiB` `FixedBlockPage` slabs continuously during steady-state layout/draw (`44 × 128 KiB = 5,632 KiB` over 262 idle frames, or `~1.29 MiB/s` churn, creating a `~3.5 MiB` GC sawtooth), on top of **`1,966.3 KiB`** transient arrays per cut from decoding Base64 fonts at startup (`4 × 1,966.3 KiB` MMAPs), Compose Runtime slot tables, and 3 extra OS threads (`GC Timer thread`, `Main GC thread`, secondary worker).
   - **`+4.31 MiB` Release (`+6.79 MiB` Debug) resident binary mappings:** `.data.rel.ro` keeps **`2.19 MiB`** of UTF-16 Base64 `Noto Sans` string literals (`BirchFontsData.kt` — `2.67×` larger than the raw TTFs) mapped in `r--p` permanently after fonts have already been uploaded to the GPU; `.text` (`1.61 MiB` RSS) is `48.7%` `androidx.compose.runtime`, `14.7%` `kotlinx.coroutines`, `13.4%` `kotlin` stdlib/cinterop, and only `9.4%` Birch/sample code.
   - **`+154.37` extra `posix_memalign`/`free` calls/frame (`9,262 allocs/sec` at idle vs. `0` in C):** `BirchRaylibHost.kt` allocates C-heap `ArenaBase` buffers via `memScoped`, `cValue<Color/Rectangle/Vector2>`, and UTF-16→UTF-8 `cstr` conversions on every node draw and text measurement every frame.
   - **Per-frame full relayout + snapshot reads:** `runLayout` clears every `measuredSize` (`clearMeasuredSizes`) on every frame, re-parses `Modifier.elements()` and `filterIsInstance` multiple times per node, and reads Compose snapshot state (`NodeProp<T>` / `SnapshotStateList`) at 60 FPS — doubling app-side CPU in Release (`225.74 µs` vs. `108.77 µs` in C) and amplifying Debug to **`957.83 µs`** (`8.81×` C) due to Kotlin/Native safepoint prologues, `EnterFrame`/`LeaveFrame` shadow stacks, and uninlined `cinterop` helpers.

---

## 2. Test Environment & Methodology

| Item | Detail |
|---|---|
| **Host OS / Kernel** | Linux `7.2.15-1-omarchy` (`x86_64`), Wayland + XWayland (`DISPLAY=:0`) |
| **CPU / RAM** | AMD Ryzen 5 3600 (6C/12T), 15 GiB RAM |
| **GPU Driver** | NVIDIA proprietary `615.78.08` (`libnvidia-glcore.so.615.78.08`) |
| **Window Config** | Idle `Counter` screen (`420×520`, `FLAG_VSYNC_HINT \| FLAG_MSAA_4X_HINT \| FLAG_WINDOW_HIGHDPI`, `SetTargetFPS(60)`) |
| **Native C Release (`birch-native`)** | `samples/native/desktop/build/release/birch-native` (`38,472 B` / `37.6 KiB`, `-O2 -std=c11`) |
| **Birch Release (`app.kexe`)** | `samples/birch/app/build/bin/linuxX64/releaseExecutable/app.kexe` (`5,672,640 B` / `5.41 MiB`) |
| **Birch Debug (`app.kexe`)** | `samples/birch/app/build/bin/linuxX64/debugExecutable/app.kexe` (`20,466,960 B` / `19.52 MiB`) |

Because `perf`, `valgrind`, and `heaptrack` are not installed on the host and `kernel.perf_event_paranoid = 2` restricts unprivileged hardware counters, runtime profiling combined three non-privileged techniques:

1. **Uninstrumented kernel `/proc` traces (`15 s` window):** Snapshots of `/proc/<pid>/smaps`, `/proc/<pid>/smaps_rollup`, and `/proc/<pid>/task/*/stat` at `t = 2 s, 5 s, 10 s, 15 s` with zero profiler overhead to capture exact RSS/PSS/Anon stability, GC reclamation, and OS threads.
2. **Custom `LD_PRELOAD` CPU + allocator tracer:** Uses `CLOCK_THREAD_CPUTIME_ID` and `CLOCK_MONOTONIC` wrappers around `BeginDrawing`, `EndDrawing`, and `WaitTime`; intercepts `malloc`, `posix_memalign`, `aligned_alloc`, `free`, and anonymous `mmap (>= 64 KiB)` with `backtrace()` stacks; and runs `ITIMER_PROF` (`1000 Hz` `SIGPROF`, `ucontext_t REG_RIP`) filtered to **steady-state frames (`frame >= 60`)**, symbolized offline via `/proc/<pid>/maps` + `nm -nC`.
3. **Static ELF analysis:** `readelf -S -W` and `nm -S --size-sort -C` on `app.kexe` and `birch-native`.

> **Note on NVIDIA RSS across runs:** Depending on compositor/GL cache state, shared+driver file mappings from `libnvidia-glcore` vary between `~58 MiB` (observed during these runs) and `~75 MiB` (observed in earlier runs in [COMPARISON.md](../../samples/COMPARISON.md)). Regardless of driver baseline shift, the **Birch − Native C delta stays consistent** (`+12.5 MiB` post-GC steady state to `+16.1–16.9 MiB` pre-GC peak RSS).

---

## 3. Memory Deep Dive: Where Every MiB Goes

### 3.1 Live Uninstrumented 15-Second Timeline (`/proc/<pid>/smaps_rollup`)

| Sample Time | Native C Release (`birch-native`, 1 thread) | Birch Release (`app.kexe`, 4 threads) |
|---|---|---|
| **`t = 2.00 s`** | `RSS 77,148` · `PSS 68,782` · `Anon 17,520 KiB` | `RSS 89,572` · `PSS 81,078` · `Anon 25,352 KiB` |
| **`t = 5.00 s`** | `RSS 77,148` · `PSS 68,782` · `Anon 17,520 KiB` | **`RSS 93,540` · `PSS 85,022` · `Anon 29,320 KiB`** *(pre-GC peak)* |
| **`t = 10.00 / 10.02 s`** | `RSS 77,148` · `PSS 68,782` · `Anon 17,520 KiB` | `RSS 89,992` · `PSS 81,474` · `Anon 25,772 KiB` *(`-3,548 KiB` GC sweep)* |
| **`t = 15.01 / 15.02 s`** | **`RSS 77,148 KiB` (`75.34 MiB`)** · `PSS 68,782` (`67.17 MiB`) · `PrivDirty 30,788` · **`Anon 17,520` (`17.11 MiB`)** | **`RSS 89,992 KiB` (`87.88 MiB`)** · `PSS 81,474` (`79.56 MiB`) · `PrivDirty 42,288` · **`Anon 25,772` (`25.17 MiB`)** |
| **Steady CPU (`5 s .. 15 s`)** | `0.60 s` / `10.01 s` = **`5.99%`** of 1 core (`~1.00 ms/frame`) | `0.67 s` / `10.02 s` = **`6.69%`** of 1 core (`~1.12 ms/frame`, `+11.7%` total CPU) |

- **Native C (`birch-native`)** allocates all working state once during initialization and stays byte-flat (`77,148 KiB` RSS / `17,520 KiB` Anon) from `t = 2 s` to `t = 15 s`.
- **Birch Release (`app.kexe`)** climbs from `89,572 KiB` (`t = 2 s`) to `93,540 KiB` (`t = 5 s`) as per-frame objects fill Kotlin/Native `128 KiB` heap pages, then drops **`-3,548 KiB`** back to `89,992 KiB` (`25,772 KiB` Anon) after a GC cycle before climbing again. At `t = 15 s` steady state, Birch sits **`+12,844 KiB` (`+12.54 MiB`) RSS**, **`+12,692 KiB` (`+12.39 MiB`) PSS**, and **`+8,252 KiB` (`+8.06 MiB`) `RssAnon`** above Native C; at its pre-GC peak (`t = 5 s`), the gap widens to **`+16,464 KiB` (`+16.08 MiB`) RSS**.
- **Birch Debug (`app.kexe`)** measures **`96,104 KiB` (`93.85 MiB`) RSS**, `87,580 KiB` (`85.53 MiB`) PSS, `29,280 KiB` (`28.59 MiB`) Anon, and `14.20%` CPU over `t = 0..5 s`.

### 3.2 Categorized `/proc/<pid>/smaps` Breakdown (`t = 5.00 s`, Uninstrumented)

| Memory Region Category | Native C Release<br>RSS / PSS / Anon (KiB) | Birch Release<br>RSS / PSS / Anon (KiB) | Birch Debug<br>RSS / PSS / Anon (KiB) | Delta<br>(Birch Rel − Native C RSS) |
|---|---:|---:|---:|---:|
| **NVIDIA / OpenGL driver** (75 VMAs) | `58,524` / `53,945` / `5,476` | `58,512` / `53,918` / `5,476` | `58,552` / `53,951` / `5,476` | `-12 KiB` *(shared baseline)* |
| **Anonymous `mmap (rw-p)`** | `1,916` / `1,916` / `1,916` *(15 VMAs)* | `13,660` / `13,660` / `13,660` *(30 VMAs; `-3,548` post-GC)* | `13,492` / `13,492` / `13,492` *(30 VMAs)* | **`+11,744 KiB` (`+11.47 MiB`)** |
| **`glibc [heap]`** (GL + 64px font atlases) | `9,732` / `9,732` / `9,732` | `9,760` / `9,760` / `9,760` | `9,864` / `9,864` / `9,864` | `+28 KiB` *(shared baseline)* |
| **System / X11 / Wayland libs** | `5,740` / `2,030` / `304` *(158 VMAs)* | `6,076` / `2,138` / `328` *(173 VMAs)* | `6,056` / `2,119` / `328` *(173 VMAs)* | `+336 KiB` (`+108 KiB` PSS) |
| **App binary `r--p` (`.data.rel.ro` / `.rodata`)** | `16` / `16` / `4` | `2,748` / `2,746` / `4` | `3,088` / `3,086` / `4` | **`+2,732 KiB` (`+2.67 MiB`)** |
| **App binary `r-xp` (`.text` machine code)** | `20` / `20` / `0` | `1,656` / `1,654` / `0` | `3,900` / `3,898` / `0` | **`+1,636 KiB` (`+1.60 MiB`)** |
| **`libraylib.so.6.2.0`** | `1,056` / `1,056` / `32` | `1,056` / `1,056` / `32` | `1,056` / `1,056` / `32` | `0 KiB` |
| **`[stack]`, `app rw-p`, `[vdso]`/`[vvar]`** | `72` / `60` / `60` | `72` / `60` / `60` | `96` / `84` / `84` | `0 KiB` |
| **Total (`t = 5.00 s`)** | **`77,076` / `68,803` / `17,524`** | **`93,540` / `85,022` / `29,320`** | **`96,104` / `87,580` / `29,280`** | **`+16,464 KiB` (`+16.08 MiB`)** |

### 3.3 Why Birch Uses More Memory — The Three Root Causes

#### (1) Kotlin/Native Custom Allocator Slabs & Steady-State GC Churn (`+8.0` to `+11.5 MiB` Anon)
- Native C's anonymous `rw-p` mappings consist purely of three NVIDIA driver buffers (`820 KiB`, `700 KiB`, `180 KiB`) — **`1,916 KiB` total**, with **0** steady-state `mmap` calls after initialization.
- Birch Release's top anonymous `rw-p` VMAs at `t = 5 s` are **`4,152 KiB`**, **`2,432 KiB`**, **`1,664 KiB`**, **`1,280 KiB`**, **`1,024 KiB`**, and **`512 KiB`** on top of the exact same `820 KiB` and `700 KiB` NVIDIA regions. These are coalesced `128 KiB` `kotlin::alloc::FixedBlockPage` and `NextFitPage` arena slabs plus Kotlin/Native GC runtime bookkeeping and 3 additional OS threads (`GC Timer thread`, `Main GC thread`, and a secondary Kotlin worker thread vs. `1` thread in C).
- Over a 6-second profiled run, `app.kexe` made **`90` anonymous `mmap (>= 64 KiB)` calls (`13,672.0 KiB`)** vs. **`1` NVIDIA call (`697.8 KiB`)** in Native C:
  - **Startup (`46` calls, `8,040.0 KiB`):**
    - **`4 × 1,966.3 KiB` (`~1.92 MiB`)** from `Base64.decode(...)` inside [`BirchFonts.forWeight`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchFonts.kt#L44-L56) — verified explicitly in Birch Debug (`2 × 1,123.6 KiB` in `Base64#charsToBytesImpl` + `2 × 842.7 KiB` in `Base64#decode`) when decoding both ~431 KB TTF fonts into managed `ByteArray`s.
    - **`697.8 KiB`** NVIDIA GL buffer + Kotlin/Native `FixedBlockPage`/`NextFitPage` slabs initialized by Compose snapshot globals (`384 KiB`), [`BirchComposition`](../../birch-core/src/commonMain/kotlin/birch/core/BirchComposition.kt) (`384 KiB`), `DeviceTheme` (`256 KiB`), and `kotlinx.coroutines.DefaultIoScheduler` (`256 KiB`).
  - **Steady state on idle `Counter` (`44` calls × `128 KiB` = `5,632.0 KiB` in `262` frames, `~21.5 KiB/frame` or `~1.29 MiB/s`):**
    - [`BirchNode.growWeight()`](../../birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt#L157-L158) → `ArrayList.<init>` (`9 × 128 KiB = 1,152 KiB`): called up to 3× per child in [`layoutLinear`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L343-L358); calls [`Modifier.elements()`](../../birch-core/src/commonMain/kotlin/birch/core/ui/Modifier.kt#L45-L50) which wraps single elements in `listOf(this)` and allocates a filtered list via `filterIsInstance<GrowElement>()`.
    - [`cColor()`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L471-L476) → `kotlinx.cinterop.readValue` (`3 × 128 KiB = 384 KiB`): boxed Kotlin `CValue<Color>` wrappers on every fill/border/text draw call.
    - [`modifierSpec()`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L139-L166) → `LayoutSpec` (`3 × 128 KiB = 384 KiB`): allocates a new `LayoutSpec` object (`2–3×` per node per frame across `outerSize`, `layoutLinear`/`layoutButton`, and `drawNode`).

#### (2) `.data.rel.ro`: `2.19 MiB` of Base64 UTF-16 Font Strings Permanently Resident (`+2.67 MiB` `r--p`)
Unlike Native C (`birch-native`, `37.6 KiB` ELF, loads raw `NotoSans-*.ttf` files from disk into temporary buffers), `birch-raylib` converts `NotoSans-Regular.ttf` (`431,364 B`) and `NotoSans-SemiBold.ttf` (`431,500 B`) — **`862,864 B` (`842.6 KiB`) total** — into Base64-encoded Kotlin `String` literals in generated `BirchFontsData.kt`.

In Kotlin/Native, string literals are stored in **UTF-16 (`Char` = 2 bytes/char)** inside ELF `.data.rel.ro` (`r--p`), causing a **`2.67×` expansion** (`4/3` Base64 × `2` bytes/char):

| ELF Section (`readelf -S -W`, `app.kexe` Release) | Size | Resident Share / Notes |
|---|---:|---|
| **`.data.rel.ro`** *(writable-relocated → `r--p`)* | `2,677,480 B` (`2,614.7 KiB`) | **85.9% (`2,301,024 B` / `2.19 MiB`)** is just two font strings: `__unnamed_768` (`1,150,696 B`) + `__unnamed_767` (`1,150,328 B`). Stays resident in `app.kexe (r--p)` (`2,748 KiB` RSS) for the lifetime of the process even after OpenGL uploads the 64px glyph atlases. |
| **`.text`** | `1,690,280 B` (`1,650.7 KiB`) | `1,656 KiB` RSS in `app.kexe (r-xp)` (see symbol breakdown below). |
| **`.eh_frame` + `.eh_frame_hdr`** | `228,768 B` (`223.4 KiB`) | Exception unwind tables. |
| **`.dynsym` + `.dynstr` + `.gnu.*` + `.rodata`** | `118,522 B` (`115.7 KiB`) | Dynamic link metadata & small constants. |
| **`.symtab` + `.strtab`** *(unmapped at runtime)* | `944,839 B` (`922.7 KiB`) | Disk-only symbol tables (`strip` removes them). |

#### (3) `.text` Code Footprint (`1,656 KiB` RSS vs. `20 KiB` in C)
Grouping `.text` symbols in `app.kexe` Release via `nm -S --size-sort -C` (`1,646,258 B` / `1,607.7 KiB` accounted):

| Subsystem | `.text` Bytes | KiB | Share |
|---|---:|---:|---:|
| `androidx.compose.runtime` | `801,986 B` | `783.2 KiB` | **48.7%** |
| `kotlinx.coroutines` | `241,223 B` | `235.6 KiB` | **14.7%** |
| Kotlin stdlib & `kotlinx.cinterop` / raylib bindings | `220,512 B` | `215.3 KiB` | **13.4%** |
| Kotlin/Native C++ runtime & GC | `140,309 B` | `137.0 KiB` | **8.5%** |
| `androidx.collection` | `87,220 B` | `85.2 KiB` | **5.3%** |
| **`birch.raylib`** | `56,362 B` | `55.0 KiB` | **3.4%** |
| **`birch.core`** | `52,078 B` | `50.9 KiB` | **3.2%** |
| **`birch.animation`** | `28,345 B` | `27.7 KiB` | **1.7%** |
| **Sample app (`birch.example`)** | `18,223 B` | `17.8 KiB` | **1.1%** |

All of Birch and the sample application combined occupy just **`155,008 B` (`151.4 KiB`, `9.4%`)** of the Release binary's `.text` section; **90.6%** is Compose Runtime, Coroutines, collections, stdlib, and the Kotlin/Native runtime/GC.

---

## 4. CPU Deep Dive: Where Every Microsecond Goes

### 4.1 Per-Frame CPU & Wall Time (`CLOCK_THREAD_CPUTIME_ID`, Steady-State Frames `>= 60`)

| Frame Phase | Native C Release<br>(`263` frames) | Birch Release<br>(`262` frames) | Birch Debug<br>(`264` frames) | Ratio<br>(Birch Rel / C) |
|---|---:|---:|---:|---:|
| **Between frames** *(clock, input, layout)* | `5.16 µs` CPU (`5.35 µs` wall) | `89.81 µs` CPU (`90.76 µs` wall) | `553.95 µs` CPU (`558.64 µs` wall) | **`17.4×`** *(`107.4×` dbg)* |
| **Draw phase** *(`BeginDrawing`..`EndDrawing`)* | `103.61 µs` CPU (`104.77 µs` wall) | `135.93 µs` CPU (`136.89 µs` wall) | `403.88 µs` CPU (`407.37 µs` wall) | **`1.31×`** *(`3.90×` dbg)* |
| **App-side subtotal (Between + Draw)** | **`108.77 µs` CPU** | **`225.74 µs` CPU** | **`957.83 µs` CPU** | **`2.08×`** *(`8.81×` dbg)* |
| **`EndDrawing()` — GL swap / flush / poll** | `180.49 µs` CPU | `165.60 µs` CPU | `175.10 µs` CPU | `0.92×` |
| **`EndDrawing()` — `WaitTime()` spin** | **`746.80 µs` CPU** (`16,230.7 µs` wall) | **`748.01 µs` CPU** (`16,354.2 µs` wall) | **`689.37 µs` CPU** (`14,920.8 µs` wall) | `1.00×` |
| **Total CPU / frame** | **`1,036.06 µs`** (`6.22%` @ 60 FPS) | **`1,139.35 µs`** (`6.84%` @ 60 FPS) | **`1,822.30 µs`** (`10.93%` @ 60 FPS) | **`1.10×`** *(`1.76×` dbg)* |

### 4.2 Why BOTH Apps Burn ~6–7% Idle CPU (The `WaitTime()` + Immediate-Mode Trap)

Both [`BirchRaylib.runWindow`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L77-L79) and Native C's [`main()`](../../samples/native/desktop/src/main.c#L807-L809) do two things together:
1. Enable **VSync** (`SetConfigFlags(FLAG_VSYNC_HINT | ...)`).
2. **Also** call `SetTargetFPS(60)` (every `EndDrawing()` then calls `WaitTime()` once per frame).

In raylib, `WaitTime()` does not block cleanly until the exact VSync deadline: it sleeps coarsely for most of the interval and **busy-spins calling `glfwGetTime()` → `_glfwPlatformGetTimerValue()` → `clock_gettime()`** for the remaining tail to hit exact 16.67 ms pacing. Directly measured via `CLOCK_THREAD_CPUTIME_ID`: **`WaitTime()` alone consumes `746.8–748.0 µs` of CPU every single frame — `72.1%` of Native C's total CPU and `65.7%` of Birch Release's CPU.**

On top of that, because raylib runs an unconditional 60 Hz immediate-mode loop (no event-driven `glfwWaitEvents()`), every frame also flushes GL vertex batches (`rlVertex3f`, MSAA framebuffer blit/swap via NVIDIA `ioctl` / `sem_trywait`), burning another `~166–180 µs` of driver CPU even when no pixel changes.

### 4.3 Steady-State 1000 Hz `SIGPROF` CPU Hotspots (Frames `>= 60`)

| Binary (`SIGPROF` Samples) | Module Share | Top Sampled Functions (`ucontext_t REG_RIP`) |
|---|---|---|
| **Native C Release** (`n = 271`) | `[vdso]` `45.8%`<br>`libraylib.so` `31.0%`<br>`libnvidia-glcore` `10.7%`<br>`libc.so.6` `8.5%`<br>**`birch-native` `0.7%`** *(2 samples)* | `[vdso] clock_gettime` `41.6%` · `glfwGetTime` `17.3%` · `_nv037glcore` `4.1%` · `_glfwPlatformGetTimerValue` `3.7%` · `rlVertex3f` `3.3%` · `libc ioctl` `2.6%` · `WaitTime` `1.8%` · `libc clock_gettime` `1.5%` *(combined `WaitTime` clock polling ≈ `70.1%`)* |
| **Birch Release** (`n = 291`) | `[vdso]` `44.3%`<br>`libraylib.so` `26.8%`<br>**`app.kexe` `10.7%`** *(31 samples, **15× C**)*<br>`libc.so.6` `9.3%`<br>`libnvidia-glcore` `5.8%` | `[vdso] clock_gettime` `37.5%` · `glfwGetTime` `14.8%` · `libc ioctl` `4.1%` · `_glfwPlatformGetTimerValue` `3.8%` · `rlVertex3f` `3.8%` · `SnapshotThreadLocal#get` `1.4%` · `snapshots.readable` `1.4%` · `sem_trywait` `1.4%` · `WaitTime` `1.4%` |
| **Birch Debug** (`n = 471`) | **`app.kexe` `46.9%`** *(221 samples)*<br>`[vdso]` `27.8%`<br>`libraylib.so` `13.6%`<br>`libc.so.6` `6.2%`<br>`libnvidia-glcore` `3.6%` | `[vdso] clock_gettime` `23.0%` · `glfwGetTime` `6.8%` · **`Kotlin_mm_safePointFunctionPrologue` `4.2%`** · `libc ioctl` `2.5%` · **`snapshots.readable` `1.9%`** · **`nativeMemUtils#putByteArray` `1.7%`** · **`LeaveFrame` `1.7%`** · **`SnapshotIdSet#get` `1.3%`** · **`CPointer.<get-rawValue>` `1.1%`** · **`EnterFrame` `1.1%`** |

### 4.4 Why Birch Takes `2.08×` (Release) and `8.81×` (Debug) More App-Side CPU Than Native C

In app-side work (`Between + Draw`, excluding raylib's shared GL swap and `WaitTime()`), **Birch Release spends `225.74 µs` vs. `108.77 µs` in Native C (`17.4×` slower between frames: `89.81 µs` vs. `5.16 µs`)**, and **Birch Debug spends `957.83 µs` (`107.4×` slower between frames: `553.95 µs`)**. Four code-level mechanisms cause this:

1. **Per-frame C-heap churn (`+154.37 posix_memalign` + `free` calls/frame = `9,262 allocs/s` vs. `0` in C):**
   While `malloc()` counts per frame are identical (`20.77` in Birch vs. `20.64` in C, ~`3.34 KiB/frame` from `libraylib`/X11/GL), Birch additionally executes **`154.37` `posix_memalign` calls (`3,632 B/frame`)** and frees all of them at `memScoped` exit every single frame. Exact top callers from the first `512` steady-state `posix_memalign` samples (`Birch Release`, all routed through `kotlinx.cinterop.nativeMemUtils#allocRaw` / `ArenaBase#alloc`):
   - **[`drawNode`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L643-L653) (`200 / 512`, `39.1%`):** Per-frame `cValue<Vector2>`, UTF-16 → UTF-8 `node.text` `.cstr` conversion for every visible text node, and `CValue<Font>` staging inside `DrawTextEx`.
   - **[`textSize`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L169-L173) (`168 / 512`, `32.8%`):** `memScoped` + `MeasureTextEx(font, text, ...)` allocates a C UTF-8 buffer and `Vector2` result on **every layout pass** (`Counter` never caches measured text bounds).
   - **[`cColor`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L471-L476) (`74 / 512`, `14.5%`):** `cValue<raylib.Color>` allocates a boxed 4-byte `Color` struct in an arena on every background, border, and text call.
   - **[`drawBackground`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L509-L526) (`66 / 512`, `12.9%`):** `cValue<raylib.Rectangle>` allocates a C `Rectangle` per shaped box/button.

2. **Full-tree relayout every frame (`89.81 µs` Release / `553.95 µs` Debug vs. `5.16 µs` C):**
   - [`runLayout`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L310-L313) calls `clearMeasuredSizes(root)` unconditionally on every tick, forcing all `Text` and `Button` nodes to re-measure strings via raylib and recompute every `Frame` even on an idle screen.
   - [`modifierSpec`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L139-L166), [`scaleOf`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L684-L685), and [`growWeight`](../../birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt#L157-L158) repeatedly scan `Modifier.elements()` (`listOf(this)` + `filterIsInstance`) — up to **3× per child** inside [`layoutLinear`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L343-L358) plus again in `drawNode`.
   - `BirchButtonNode` measurement in [`intrinsicSize`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L190-L199) allocates `filterIsInstance<BirchTextNode>()` and `joinToString("")` on every layout pass.

3. **Compose Snapshot reads on every tree walk:**
   Every property on every [`BirchNode`](../../birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt#L29-L45) (`modifier`, `style`, `_children` via `SnapshotStateList`, plus `text`, `textStyle`, `arrangement`, `alignment`, `enabled` via [`NodeProp<T>`](../../birch-core/src/commonMain/kotlin/birch/core/Nodes.kt#L17-L34)) is backed by Compose snapshot state. Because `birch-raylib` walks the live `BirchNode` tree directly 60 times a second, every single property getter runs `androidx.compose.runtime.snapshots.readable` / `SnapshotThreadLocal.get` — visible directly as top hotspots in both Release (`2.8%` combined of total CPU, `~26%` of `app.kexe` samples) and Debug (`3.2%+`). *(`SnapshotStateList` + `NodeProp` exist for mirror renderers like `birch-android`; `birch-raylib` pays their read tax without needing per-field observation inside its draw loop.)*

4. **Kotlin/Native Debug instrumentation (`Birch Debug` = `4.26×` Release app-side CPU):**
   Without `-O` inlining/dead-code elimination, Debug emits function-entry GC safepoint checks (`Kotlin_mm_safePointFunctionPrologue`: `4.2%` of total samples), shadow-stack frames (`EnterFrame` + `LeaveFrame`: `2.8%`), and uninlined cinterop array copies (`nativeMemUtils#putByteArray`: `1.7%`), pushing `app.kexe` from `10.7%` to `46.9%` of total CPU (`957.83 µs` app-side vs. `108.77 µs` in C).

---

## 5. Prioritized Optimization Roadmap

| Priority | Target Fix | Files Involved | Expected Savings |
|---|---|---|---|
| **P0** *(Shared idle CPU)* | Remove redundant `SetTargetFPS(60)` when `FLAG_VSYNC_HINT` is set (let swap wait cleanly instead of spinning in `WaitTime()`), and/or skip redraw / use event wait when no animation or pointer/scroll event is active. | [`BirchRaylibHost.kt:77-79`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L77-L79)<br>[`samples/native/desktop/src/main.c:807-809`](../../samples/native/desktop/src/main.c#L807-L809) | **`-747 µs/frame` (`-66%` to `-72%` idle CPU)** from dropping busy-spin; **`-90%+`** if dirty-driven on idle UIs |
| **P1** *(Birch static & startup RAM)* | Replace Base64 UTF-16 `String` constants in generated `BirchFontsData.kt` with raw binary embedding (C/assembler `.incbin` or external TTF files loaded directly via `FILE`/`LoadFont`) and free decoded buffers immediately after GPU upload. | [`BirchFonts.kt:44-56`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchFonts.kt#L44-L56)<br>`BirchRaylibPlugin` `generateFonts` | **`-2.19 MiB`** permanent binary RSS (`r--p`) + **`-1.9 MiB`** startup transient `mmap` spike |
| **P2** *(Birch layout CPU & GC slabs)* | Maintain a tree-level `layoutDirty` flag set from `BirchNode.onUpdated` / `onChildInserted` / `onChildrenRemoved` / window resize instead of `clearMeasuredSizes(root)` every frame; cache parsed `LayoutSpec`, `growWeight`, and `ScaleElement` on `RaylibSceneNode`. | [`BirchRaylibHost.kt:310-313`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L310-L313)<br>[`BirchNode.kt:157-158`](../../birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt#L157-L158) | Cuts `Between` CPU (`~90 µs` → near `5 µs` when static) and eliminates most of the **`1.29 MiB/s`** steady managed GC churn |
| **P3** *(Birch `cinterop` C-heap churn)* | Reuse persistent `nativeHeap` scratch `Color` / `Rectangle` / `Vector2` pointers (or call small C wrapper helpers passing packed scalars) and cache UTF-8 `CPointer<ByteVar>` + measured `Size` per `BirchTextNode` until `text`/`textStyle` changes. | [`BirchRaylibHost.kt:169-173`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L169-L173)<br>[`BirchRaylibHost.kt:471-540`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L471-L540)<br>[`BirchRaylibHost.kt:643-653`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt#L643-L653) | Eliminates **`~154 posix_memalign` + `free`/frame** (`9,262` C-heap allocs/sec) |
| **P4** *(Birch snapshot read overhead)* | Mirror `modifier`, `style`, `text`, `textStyle`, `arrangement`, and `alignment` into plain Kotlin fields on `RaylibSceneNode` inside `onUpdated()` so `layout` and `drawNode` never enter Compose `Snapshot.readable`. | [`BirchRaylibHost.kt`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt)<br>[`Nodes.kt:17-34`](../../birch-core/src/commonMain/kotlin/birch/core/Nodes.kt#L17-L34) | Removes `SnapshotThreadLocal.get` / `snapshots.readable` from 60 FPS frame loops |

---

## 6. Reproducing These Profiles

### Build Both Binaries
```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"

./gradlew :samples:birch:app:linkReleaseExecutableLinuxX64 :samples:birch:app:linkDebugExecutableLinuxX64
make -C samples/native/desktop clean release
```

### Uninstrumented Memory & Thread Snapshot (`/proc`)
```bash
DISPLAY=:0 ./samples/birch/app/build/bin/linuxX64/releaseExecutable/app.kexe &
PID=$!
sleep 5
cat /proc/$PID/smaps_rollup
ps -T -p $PID -o tid,comm,pcpu,rss
kill $PID
```

### Static ELF & Symbol Breakdown
```bash
readelf -S -W samples/birch/app/build/bin/linuxX64/releaseExecutable/app.kexe
nm -S --size-sort -C samples/birch/app/build/bin/linuxX64/releaseExecutable/app.kexe | tail -n 30
```
