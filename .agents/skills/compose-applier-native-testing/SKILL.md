---
name: compose-applier-native-testing
description: Enforces rigorous Compose Applier tree-mutation tests, stale-closure checks, and Kotlin/Native C-interop/Obj-C memory leak verification across GTK, Raylib, and Apple UI backends. Use whenever creating or modifying widgets, Applier logic, layout nodes, Decompose extensions, or native platform bindings.
---

# Compose Applier & Native Memory Leak Testing Skill

You are testing a custom Kotlin Multiplatform Compose runtime library that drives native UI toolkits (GTK, Raylib, SwiftUI/UIKit, Android, Web) without Compose UI/Skia. 

**CRITICAL RULE:** Never write shallow "happy-path" tests that only check if a widget mounts without crashing. Every test suite you write or update MUST validate tree invariants, closure freshness, and deterministic native resource disposal.

## 1. Multiplatform Test Constraints (`commonTest` & `nativeTest`)
- Use `kotlin.test` (`@Test`, `assertEquals`, `assertTrue`, `assertNull`) and `kotlinx.coroutines.test.runTest`.
- **DO NOT** import JVM-only libraries (`junit`, `mockk`, `mockito`, `robolectric`) in `commonTest` or `nativeTest`. Use handwritten test doubles/fakes.
- Keep `commonTest` fast and headless by testing against a **Recording Fake Backend** before testing platform-specific targets.

## 2. Mandatory Test Cases for Every Widget & Layout Change

Whenever you add or modify a widget, modifier, or `Applier` method, generate tests covering all **five** scenarios below:

### A. Minimal Tree Mutation & Index Integrity (`commonTest`)
Verify that the `Applier` executes exact, minimal tree operations (`insertBottomUp`/`insertTopDown`, `remove`, `move`, `clear`):
- **Dynamic Lists:** Render a list `[A, B, C, D]`, then mutate state to reorder (`[D, B, A, C]`), insert in the middle, and remove from start/middle/end. Assert the exact order of native child nodes matches state without full-tree teardown.
- **Conditional Nodes:** Toggle `if (show) WidgetA() else WidgetB()` repeatedly (at least 5 cycles) and verify parent child counts never drift.

### B. Stale Lambda / Event Closure Prevention (`commonTest`)
Compose widgets often pass `onClick` or `onValueChange` lambdas down to imperative native callbacks:
- Mount a widget with a lambda capturing mutable state `count = 0`.
- Recompose with `count = 1` and `count = 2` (without changing widget structure).
- Simulate a native event trigger from the fake/native node and assert the closure observed `count == 2`, not `0`.

### C. Extreme Layout & Constraint Fuzzing (`commonTest`)
- Test layout measurement/arrangement logic against boundary values: `0`, `1`, `Int.MAX_VALUE`, negative numbers, and empty/massive strings (10,000+ chars).
- Assert zero `ArithmeticException`, `IllegalArgumentException`, or infinite recomposition loops (cap recomposition frames in tests and fail if exceeded).

### D. Deterministic Disposal & Native Reference Counting (`commonTest` + `nativeTest`)
Every native wrapper (GTK `GtkWidget*`, Raylib textures/fonts/buffers, UIKit `UIView`) must implement an explicit disposal hook (`dispose()` / `unmount()`):
- **Mount -> Unmount Cycle:** Mount a nested subtree (Parent -> Child -> Leaf with event listeners), then unmount/dispose the root. Assert `dispose()` was called **exactly once** on every node in bottom-up or safe-teardown order, and all event listeners/signals were disconnected.
- **Idempotency:** Call `dispose()` twice on the same node and assert it does not crash or double-free C pointers.
- **Re-parenting / Navigation Swap:** Simulate switching screens (e.g., via Decompose stack push/pop) and assert destroyed screen nodes are completely disposed while active screen nodes remain intact.

### E. Kotlin/Native Memory & Leak Checks (`nativeTest` / Linux / iOS)
When writing tests in `linuxX64Test`, `macosArm64Test`, or `iosSimulatorArm64Test`:
- **Active Handle Registry:** Track live native allocations in a debug counter (`NativeTracker.activeCount`) incremented on widget/C-struct creation (`nativeHeap.alloc`, `g_object_ref`, `LoadTexture`) and decremented in `dispose()`. Assert `NativeTracker.activeCount == 0` at the end of every test.
- **WeakReference GC Verification:** Hold a `kotlin.native.ref.WeakReference` to a unmounted Kotlin node wrapper, trigger `kotlin.native.runtime.GC.collect()`, and assert `weakRef.get() == null` to prove native callbacks/closures do not hold strong reference cycles back to Kotlin objects.
- **C-Interop Safety:** Ensure any `StableRef` passed into C callbacks (`g_signal_connect`, C function pointers) is explicitly `.dispose()`d when the widget unmounts. Assert zero leaked `StableRef` instances.

## 3. Code Generation Checklist for the Agent
Before finishing any task involving tests, verify:
1. [ ] Did I test node removal, reordering, and conditional toggling—not just initial rendering?
2. [ ] Did I verify updated lambdas fire after recomposition?
3. [ ] Did I assert `dispose()` / `StableRef.dispose()` / C-resource cleanup runs on unmount?
4. [ ] Did I verify `WeakReference` + `GC.collect()` clears unmounted Kotlin wrappers on Kotlin/Native?

