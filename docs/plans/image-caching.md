# Remote Image Caching Plan (Coil-Style — `birch-image-cache`)

> **Status: Planned** (design proposal; builds directly on shipped `Image`, `ImageSource`, and `ImageNetworkEngine` from `PR #37` & `PR #51`).
> **Priority: P2.8 — High Practical Need (Zero-Skiko Remote Image Pipeline)** | **Complexity: Medium–High** | **Late-Change Risk: Low–Medium (Additive Core SPI + Opt-In Module)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

Birch's `Image` widget (`PR #37`) delegates rendering directly to each platform's native image view (`Image` / `ImageView`, `UIImageView`, SwiftUI `Image`, `GtkPicture`, `<img>`) and fetches `ImageSource.Remote` bytes through `ImageNetworkEngine`. However, **no memory cache, disk cache, singleflight deduplication, HTTP `Cache-Control`/`ETag` revalidation, or size-aware downsampling exists yet** — every mount or `LazyColumn` scroll-back re-fetches and re-decodes remote images from scratch.

This plan specifies an opt-in, **Coil-style layered image pipeline** (`:birch-image-cache`) paired with a tiny neutral SPI in `:birch-core` — covering all **11 Kotlin targets** (including `linuxX64` and `mingwX64`) with **zero Compose UI, zero Skiko, and zero third-party rendering runtime**.

---

## Problem Statement (Current Codebase at `d31fbb28`)

Every renderer currently handles `ImageSource.Remote` independently with no caching layer:

| Renderer | File | Current Remote Behavior |
|---|---|---|
| **Android & CMP (`:birch-compose`)** | `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeDirectRenderer.kt` (`produceState`) | Calls `fetchRemoteImageBytes` + `decodeImageBitmap` on every mount or scroll-back. No memory cache, no disk cache, no in-flight deduplication, and no downsampling. |
| **Desktop GTK4 (`:birch-gtk`)** | `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt` (`GtkImageNode`) | Re-fetches via `fetchGtkUriBytes` / `ImageNetworkEngine` and rebuilds `GdkTexture` on every mount. |
| **iOS UIKit (`:birch-ios`)** | `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/Renderer.kt` (`UIKitImageNode`) | Re-fetches and decodes `UIImage.imageWithData` on every mount. |
| **iOS SwiftUI (`birch-swiftui`)** | `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUIKitRenderer.kt` (`SwiftUIImagePeer`) | Re-fetches and Base64-encodes full image payloads into `swift.imageDataBase64` across the Kotlin/Swift bridge on every mount. |
| **Web DOM (`:birch-web`)** | `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomRenderer.kt` (`DomImageNode`) | Uses browser-native `<img src>` only when `networkEngine == null`; when a custom engine is installed (e.g. auth headers), fetches and writes `data:;base64,...` strings into DOM attributes with zero caching or `Blob` URL reuse. |

Additionally, `DefaultImageNetworkEngine` currently returns only `ByteArray` (discarding HTTP status codes and response headers such as `Cache-Control`, `ETag`, `Last-Modified`, and `Age`), and `Image(...)` has no `placeholder` / `error` / `fallback` state contract.

---

## Why Coil-Style — Without Pulling Coil 3 / Skiko

Coil's architecture (`ImageLoader` → `MemoryCache` → `InFlightDeduplicator` → `DiskCache` → HTTP `CacheStrategy` → `Fetcher` → native `Decoder`) solves every real-world remote image problem cleanly. Birch cannot adopt `coil-compose` directly because:

1. **`coil-compose` depends on Compose UI / Skiko** (breaking Birch's zero-Skiko guarantee and `linuxX64`/`mingwX64` native targets).
2. **Native image views stay native:** Birch hands encoded files/bytes or native handles (`ImageBitmap`, `UIImage`, `GdkTexture`, `Blob` Object URL) directly to each platform's own widget rather than painting bitmaps on a Skia canvas.

Implementing Coil's proven caching semantics inside a small, pure-KMP module keeps `:birch-core` lean and lets apps opt into full disk/HTTP caching without adding Skia or locking into a single HTTP client (Ktor, OkHttp, `HttpURLConnection`, `NSURLSession`, `libsoup`, and `fetch` all plug into the same SPI).

---

## Architecture Overview & Module Boundaries

```mermaid
flowchart TD
    Widget["Image(source, placeholder, error, ...)"] --> Loader["BirchImageLoader (LocalBirchImageLoader)"]
    Loader --> MemStrong["MemoryCache: Strong LRU (decoded handles + encoded bytes)"]
    MemStrong -->|"miss"| MemWeak["MemoryCache: Weak ref map (JVM / Android / Native)"]
    MemWeak -->|"miss"| Flight["InFlightDeduplicator (singleflight, ref-counted cancel)"]
    Flight --> Disk["DiskCache: bounded LRU journal + atomic files (or Web Cache Storage)"]
    Disk -->|"fresh hit"| Decode["Size-aware native decoder (inSampleSize / CGImageSource / GdkPixbuf / createImageBitmap)"]
    Disk -->|"stale / miss"| Strategy["CacheStrategy (RFC 9111 + ETag / Last-Modified)"]
    Strategy -->|"conditional / full GET"| Net["ImageNetworkClient (adapts legacy ImageNetworkEngine)"]
    Net -->|"304 Not Modified"| Disk
    Net -->|"200 OK"| Store["Write metadata + bytes atomically to DiskCache"]
    Store --> Decode
    Decode --> MemStrong
    MemStrong --> View["Native view: Compose Image / UIImageView / SwiftUI Image / GtkPicture / img"]
```

### 1. Minimal Additive SPI in `:birch-core` (Zero Disk / HTTP Dependencies)

Keep `:birch-core` free of filesystem, hashing, and cache-journal code:

- **`CachePolicy`** (`dev.babananick.birch.core.image`):
  ```kotlin
  public enum class CachePolicy(public val readEnabled: Boolean, public val writeEnabled: Boolean) {
      ENABLED(readEnabled = true, writeEnabled = true),
      READ_ONLY(readEnabled = true, writeEnabled = false),
      WRITE_ONLY(readEnabled = false, writeEnabled = true),
      DISABLED(readEnabled = false, writeEnabled = false),
  }
  ```
- **Request metadata & backward-compatible `ImageSource.Remote`:**
  Preserve `ImageSource.Remote(url, headers)` source compatibility while adding optional cache controls (either optional defaulted properties or a dedicated `ImageRequest` overload — see [Open Decisions](#open-decisions)):
  - `memoryCachePolicy: CachePolicy = CachePolicy.ENABLED`
  - `diskCachePolicy: CachePolicy = CachePolicy.ENABLED`
  - `networkCachePolicy: CachePolicy = CachePolicy.ENABLED`
  - `memoryCacheKey: String? = null`
  - `diskCacheKey: String? = null`
  - `respectCacheHeaders: Boolean = true`
  - `sizeHint: ImageSizeHint? = null` (`Original` or target pixel `Exact(widthPx, heightPx)`)
  - `crossfadeMillis: Int = 0`
- **Response-aware network SPI:**
  - `ImageNetworkResponse(val statusCode: Int, val headers: Map<String, String>, val body: ByteArray)` (case-insensitive header lookup helper).
  - `public fun interface ImageNetworkClient { public suspend fun execute(url: String, headers: Map<String, String>): ImageNetworkResponse }`
  - Automatic adapter `ImageNetworkEngine.asNetworkClient()` returning synthetic `200 OK` responses with empty headers so existing Ktor / OkHttp / Retrofit `ImageNetworkEngine` providers continue working unmodified.
- **Loader SPI & load state:**
  - `public interface BirchImageLoader` (`load(request, targetSize)` returning `ImageLoadResult`, `memoryCache` trim/clear hooks, `dispose()`).
  - `public val LocalBirchImageLoader: ProvidableCompositionLocal<BirchImageLoader?>`
  - `ImageLoadState`: `Empty`, `Loading`, `Success(data, dataSource: DataSource)`, `Error(throwable)`.
  - `DataSource`: `MEMORY_CACHE`, `DISK_CACHE`, `NETWORK`, `LOCAL` (useful for tests, DevTools hit-rate counters, and disabling crossfade on instant memory hits like Coil).
  - Optional `placeholder`, `error`, and `fallback` composable or `ImageSource` slots on `Image(...)`.

### 2. Opt-In Pure-KMP Engine: `:birch-image-cache` (Zero Compose UI / Zero Skiko)

Targets all 11 Birch platforms: `android`, `jvm`, `js(IR)`, `wasmJs`, `iosArm64`, `iosSimulatorArm64`, `macosArm64`, `linuxX64`, `mingwX64`.

#### A. `MemoryCache` (Coil-Style Strong LRU + Weak Reference Cache)
- **Strong LRU:** Bounded by total estimated byte weight (configurable; sensible platform defaults: ~20–25% available heap on Android/JVM, `64 MiB` on Native Desktop/iOS, `32 MiB` on Web).
- **Weak secondary cache (`WeakMemoryCache`):** On JVM, Android, and Kotlin/Native, evicted entries move into a weak-reference map so images still referenced on screen resurrect immediately without re-decoding from disk or bytes.
- **Dual namespaces:**
  - **Decoded platform handles** keyed by `(cacheKey, widthBucket, heightBucket, contentScale)` for zero-redecode scroll-back.
  - **Encoded byte arrays** keyed by `cacheKey` (shared across differently sized thumbnails of the same URL).
- **Deterministic eviction cleanup hooks:** Invoke platform release callbacks when strong+weak ownership ends (`g_object_unref` for GTK4 `GdkTexture`, ref-counted `URL.revokeObjectURL` for Web `Blob` URLs, ARC release for `UIImage`).
- **OS memory-pressure integration:** Register `ComponentCallbacks2` on Android, `UIApplicationDidReceiveMemoryWarningNotification` on iOS, and expose `trimMemory(level)` / `clear()` across all targets.

#### B. `DiskCache` (Bounded LRU Journal + Atomic File Store)
- **Platform cache directories:**
  - **Android:** `context.cacheDir/birch_image_cache`
  - **Apple (iOS/macOS):** `NSCachesDirectory/birch_image_cache`
  - **Linux (`linuxX64`):** `$XDG_CACHE_HOME/birch/image_cache` (fallback `~/.cache/birch/image_cache`)
  - **Windows (`mingwX64`):** `%LOCALAPPDATA%\birch\image_cache`
  - **JVM:** configurable directory (default `java.io.tmpdir/birch_image_cache`)
- **On-disk layout (Coil / OkHttp `DiskLruCache` style):**
  - Append-only journal tracking `DIRTY`, `CLEAN`, `REMOVE`, and `READ` entries with periodic compaction.
  - `<sha256>.0` — serialized HTTP metadata (status code, response headers, `sentRequestAtMillis`, `receivedResponseAtMillis`, `ETag`, `Last-Modified`, `Cache-Control`).
  - `<sha256>.1` — raw encoded image bytes.
  - Atomic temp-file write + rename on commit; per-key `Snapshot` / `Editor` locking so concurrent readers never observe half-written files; default bounded cap (e.g., 2% available disk clamped to `10–250 MiB`, configurable); automatic self-healing reset on corrupted journal records.
- **Web (`js(IR)` / `wasmJs`) storage strategy:**
  - When `networkEngine == null`, `LocalBirchImageLoader == null`, and no custom headers/policies are set, stay on native `<img src>` so the browser's own HTTP cache handles caching at zero Kotlin cost.
  - When `BirchImageLoader` or custom auth headers are active, back `DiskCache` with the Browser **Cache Storage API** (`caches.open("birch-image-cache")`) with graceful fallback to in-memory-only in opaque/private contexts where Cache Storage throws, and render cached bytes via ref-counted **`Blob` Object URLs** (`acquireBlobObjectUrl`) instead of Base64 `data:` URIs.

#### C. `InFlightDeduplicator` (Singleflight)
- Coalesces concurrent loads sharing a normalized key (`url` + sorted cache-relevant request headers, or explicit `diskCacheKey` / `memoryCacheKey`) onto one shared `Deferred<ImageLoadResult>`.
- **Ref-counted waiter cancellation:** If 10 `LazyColumn` rows request the same avatar simultaneously and 1 row scrolls offscreen immediately, only that waiter decrements the count; the underlying network fetch is cancelled **only** when active waiters drop to `0`.

#### D. `CacheStrategy` (RFC 9111 HTTP Cache Semantics)
- Evaluates `Cache-Control` (`max-age`, `s-maxage`, `no-cache`, `no-store`, `must-revalidate`, `only-if-cached`), `Expires`, `Age`, `ETag` (`If-None-Match`), and `Last-Modified` (`If-Modified-Since`).
- Handles **`304 Not Modified`**: merges refreshed response headers into `<sha256>.0` and returns the cached `<sha256>.1` bytes without re-downloading the body.
- **`respectCacheHeaders: Boolean` toggle** (matching Coil): when `false`, ignores restrictive server headers so apps dealing with misconfigured CDNs can still cache aggressively.

#### E. Size-Aware Native Downsampling (`DecodeSize`)
- Passes target pixel bounds (derived from `Modifier.size`, `LayoutRect`, or `ImageSizeHint`) directly into native decoders to avoid decoding 4K images into 48dp avatars (4×–16× peak RAM reduction):
  - **Android:** `BitmapFactory.Options.inJustDecodeBounds` + power-of-two `inSampleSize`.
  - **Apple (iOS/macOS):** `CGImageSourceCreateThumbnailAtIndex` with `kCGImageSourceThumbnailMaxPixelSize`.
  - **Desktop GTK4:** scaled `GdkPixbuf` loader (`gdk_pixbuf_new_from_file_at_scale` / `GdkPixbufLoader` size callback) converted to `GdkTexture`.
  - **Web / Compose:** `createImageBitmap(blob, { resizeWidth, resizeHeight })` on Web; Skia/Android sampling in `:birch-compose`.

---

## Per-Renderer Integration Matrix

| Renderer | Encoded Cache Backing | Decoded Handle Cached | Native View Path | Special Improvement |
|---|---|---|---|---|
| **Android & CMP (`:birch-compose`)** | `DiskCache` (files / Cache Storage) | `ImageBitmap` / `BitmapPainter` | `androidx.compose.foundation.Image` | Zero refetch/redecode on `LazyColumn` recycle; skips crossfade on `MEMORY_CACHE` hit |
| **Web DOM (`:birch-web`)** | Browser HTTP cache (default) or Cache Storage API | Ref-counted `Blob` Object URL | `<img src="blob:...">` | Eliminates Base64 `data:` attribute bloat when custom headers/engines are used |
| **Desktop GTK4 (`:birch-gtk`)** | Journaled `DiskCache` (`$XDG_CACHE_HOME` / `%LOCALAPPDATA%`) | `GdkTexture` (ref-counted `g_object_unref`) | `GtkPicture` | Avoids `libsoup` refetch and enables `GdkPixbuf` downsampling |
| **iOS UIKit (`:birch-ios`)** | Journaled `DiskCache` (`NSCachesDirectory`) | `UIImage` | `UIImageView` | `CGImageSource` thumbnail downsampling + memory-warning trimming |
| **iOS SwiftUI (`birch-swiftui`)** | Journaled `DiskCache` (`NSCachesDirectory`) | Cached file path / `UIImage` handle | SwiftUI `Image` | Replaces `swift.imageDataBase64` cross-bridge Base64 copy on every mount |

---

## Phased Implementation Plan (`C0`–`C4`)

| Phase | Scope | Verification |
|---|---|---|
| **C0 — Core SPI & Response Headers (`:birch-core`)** | Add `CachePolicy`, `DataSource`, `ImageLoadState`, `ImageSizeHint`, `ImageNetworkResponse`, `ImageNetworkClient` (+ `ImageNetworkEngine.asNetworkClient()` adapter), `BirchImageLoader`, `LocalBirchImageLoader`, and optional `placeholder`/`error`/`fallback` slots on `Image(...)`. Expose real HTTP status/headers from `DefaultImageNetworkEngine` actuals (Android/JVM `HttpURLConnection`, Apple `NSURLSession`, JS `fetch`, GTK `libsoup`). | `:birch-core:jvmTest`, `:birch-core:linuxX64Test`, `:birch-core:jsBrowserTest`, `:birch-core:wasmJsBrowserTest` verifying backward compatibility with existing `ImageNetworkEngine` callers and header case-insensitivity. |
| **C1 — Pure-KMP Cache Core (`:birch-image-cache`)** | Create `:birch-image-cache` (all 11 targets, zero Compose UI / Skiko). Implement `MemoryCache` (strong byte-weighted LRU + weak secondary map + eviction hooks), `InFlightDeduplicator` (ref-counted singleflight), `CacheStrategy` (RFC 9111 + `304 Not Modified` + `respectCacheHeaders`), and deterministic SHA-256 key hashing. | Cross-target unit tests covering byte-weight eviction, weak resurrection, 10-way singleflight dedupe, partial-waiter cancellation, and the full RFC 9111 / `CachePolicy` matrix. |
| **C2 — Platform `DiskCache` Backends** | Implement journaled atomic LRU file `DiskCache` for JVM, Android, Apple, Linux (`linuxX64`), and Windows (`mingwX64`), plus Browser Cache Storage API + ref-counted `Blob` Object URL bridge for `js(IR)` / `wasmJs` (with graceful in-memory fallback). | Crash/corruption recovery tests (truncated journal, missing `.0`/`.1` file, concurrent readers/writers), LRU cap enforcement, and Web Karma Cache Storage / Blob URL revocation tests. |
| **C3 — Renderer Integration & Native Downsampling** | Wire `LocalBirchImageLoader`, native decoded-handle caching, size-aware downsampling, `placeholder`/`error` rendering, OS memory-pressure listeners, and SwiftUI file-path/handle delivery (removing Base64 transfer for cached remote images) across all 5 active renderers. | `:birch-compose:jvmTest`, `:birch-web:jsBrowserTest`, `:birch-web:wasmJsBrowserTest`, `:birch-gtk:linuxX64Test` (`xvfb-run`), and macOS `:birch-ios:iosSimulatorArm64Test`. |
| **C4 — Showcase, DevTools & Docs** | Update `ImageDemo` / `LazyDemo` in `:samples:showcase:views` to demonstrate cached remote scrolling + placeholders; add optional DevTools cache hit-rate/memory stats hook (coordinate with `#26`); publish user docs (`docs/core/images.md`); wire `:birch-image-cache` into `.github/workflows/ci.yml`. | Full CI matrix passing + manual/automated `LazyColumn` scroll-back check showing zero repeat network requests. |

---

## Verification & Leak-Prevention Strategy

Per [`.agents/skills/compose-applier-native-testing/SKILL.md`](../../.agents/skills/compose-applier-native-testing/SKILL.md), tests must verify:

1. **Singleflight concurrency & cancellation:** 10 simultaneous mounts of the same URL produce exactly **1** network request; cancelling 1 waiter while 9 remain active does not abort the shared request; cancelling all 10 cancels the underlying fetch cleanly.
2. **HTTP cache & policy matrix:** Fresh `max-age` skips network (`DISK_CACHE`), expired `ETag` sends `If-None-Match` and merges headers on `304`, `no-store` skips disk write, `READ_ONLY`/`WRITE_ONLY`/`DISABLED` behave strictly per policy, and `respectCacheHeaders = false` overrides restrictive headers.
3. **Disk journal integrity & eviction:** Truncated journal lines, orphaned `.0`/`.1` files, concurrent `Snapshot`/`Editor` access, and LRU eviction under tight byte caps recover cleanly with zero exceptions.
4. **`LazyColumn` scroll-back parity:** Rapidly scrolling remote image rows offscreen and back verifies zero duplicate network fetches and zero redundant native decodes on `MEMORY_CACHE` hits.
5. **Native memory, refcount & GC hygiene:**
   - **GTK4 (`linuxX64Test`):** `GdkTexture` refcount drops to `0` after cache eviction + node unmount.
   - **Web (`jsBrowserTest`/`wasmJsBrowserTest`):** `Blob` Object URL create/revoke balance returns to `0` after eviction + disposal.
   - **Kotlin/Native (`linuxX64Test`, `iosSimulatorArm64Test`):** `WeakReference` + `GC.collect()` confirms evicted decoded handles and unmounted image peers are reclaimed with zero leaks.

---

## Open Decisions

1. **Disk I/O abstraction:** Use minimal zero-dependency platform `expect`/`actual` file handles (`java.io`, POSIX `fopen`/`rename`/`fsync`, Win32) vs. depending on `kotlinx-io` or `okio`.
2. **Default loader installation:** Keep `LocalBirchImageLoader` strictly opt-in (`null` by default, zero overhead unless provided) vs. installing a tiny default in-memory + singleflight loader automatically in `:birch-core` while disk caching stays opt-in in `:birch-image-cache`.
3. **API shape for request options:** Add optional defaulted parameters to `ImageSource.Remote` vs. introducing a separate `ImageRequest` overload on `Image(...)` (matching Coil's `ImageRequest.Builder`).
4. **`respectCacheHeaders` default:** Default to `true` (matching RFC 9111 and Coil 2/3) vs. `false` for convenience with CDNs that omit cache headers.

---

## Key Files & Symbols

- [`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageSource.kt`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageSource.kt) — `@Immutable` `ImageSource` (`LocalFile`, `Bytes`, `Remote`, `PlatformHandle`)
- [`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageNetworkEngine.kt`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageNetworkEngine.kt) — Current `ImageNetworkEngine` SPI & `fetchRemoteImageBytes`
- [`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/BirchImageNode.kt`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/BirchImageNode.kt) — `BirchImageNode` leaf contract
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/DefaultImageNetworkEngine.*.kt` — Platform HTTP actuals to expose status/headers
- [`birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeDirectRenderer.kt`](../../birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeDirectRenderer.kt) — Compose `produceState` image loading path
- [`birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomRenderer.kt`](../../birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomRenderer.kt) — `DomImageNode` & ref-counted `Blob` URL helpers
- [`birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt`](../../birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt) — `GtkImageNode` & `fetchGtkUriBytes`
- [`birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/Renderer.kt`](../../birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/Renderer.kt) — `UIKitImageNode`
- [`birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUIKitRenderer.kt`](../../birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUIKitRenderer.kt) — `SwiftUIImagePeer` (target for removing Base64 bridge transfer)
- [`docs/plans/roadmap.md`](roadmap.md) — Overall roadmap, prioritization (`P2.8`), and sequencing
- [`docs/plans/resources.md`](resources.md) — Sibling opt-in asset module (`:birch-resources`)
