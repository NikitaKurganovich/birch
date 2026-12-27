# Accessibility & Automated Testing Plan

> **Status: Planned** (design & scaffolding proposal).
> **Priority: P2 — Alongside `TextField` & Core Hardening Wave 2** | **Complexity: Medium** | **Late-Change Risk: Medium (`Modifier.Element` / Semantics SPI)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

**Scope:** Answer two questions for Birch (KMP declarative UI, Compose Runtime only, native renderers per platform):

1. Does the library have accessibility support today, and if not, how hard is it to add?
2. Is automated test support possible in the current state?

**Constraint from the user:** plan only — no implementation code except scaffolding (type/element stubs + test-harness sketches). This matches the prior thread's accepted scope (DSL-style `Modifier` preferred, parametrized fallback OK, `contentDescription` first, CI-runnable later).

---

## 1. Accessibility support today

### 1.1 What exists (partial, image-only)

| Layer | File | What's there |
|---|---|---|
| Node contract | `birch-core/.../core/Nodes.kt` (image/BirchImageNode.kt:36-37) | `BirchImageNode.contentDescription: String?` — accessibility label; `null` = decorative |
| Widget API | `birch-core/.../core/widgets/Widgets.kt:601` | `Image(..., contentDescription: String? = null)` |
| Compose renderer | `birch-compose/.../ComposeDirectRenderer.kt:751` | Passes `contentDescription` to `androidx.compose.foundation.Image` |
| GTK renderer | `birch-gtk/.../GtkNodes.kt:1894` | `birch_gtk_image_set_alternative_text(widget, contentDescription)` |
| iOS UIKit | `birch-ios/.../Renderer.kt:1355-1356` | `imageView.isAccessibilityElement`, `imageView.accessibilityLabel` |
| iOS SwiftUI | `birch-ios/.../SwiftUIKitRenderer.kt:572` | `swift.imageDescription = contentDescription` |
| Web renderer | `birch-web/.../DomRenderer.kt:970` | `val desc = contentDescription` consumed by the DOM image path |
| Contract test | `birch-test/.../RendererContractTest.kt:441,451` | `Image(source = src, contentDescription = "logo")` + asserts `image.contentDescription == "logo"` |

**Verdict:** Accessibility exists only as `contentDescription` on `Image`, wired per-renderer. Everything else a screen reader needs is missing.

### 1.2 What's missing

- **No `Modifier.semantics`** — there is no general way to attach a content description (or any semantic metadata) to a non-image node (`Button`, `Text`, `Switch`, `Checkbox`, `RadioButton`, `Column`, `Row`, `Box`, …). *(Update: `Modifier.Element` is now unsealed and `Modifier.findLast` / `ResolvedModifier` landed in Wave 2A, so custom `SemanticsElement` can now be added without unsealing.)*
- **No roles/traits** — `BirchButtonNode`, `BirchSwitchNode`, `BirchCheckboxNode`, `BirchRadioButtonNode` carry no accessibility role (`button`, `switch`, `checkbox`, `radio`). GTK's real leaf widgets (`GtkButton`, `GtkSwitch`, `GtkCheckButton`) would get roles for free via AT-SPI, but Birch never tells them which role to expose.
- **No state exposure** — `enabled`/`checked`/`selected` are node properties but are not mapped to any accessibility state (disabled, checked, selected, pressed).
- **No focus / traversal ordering** — no `focusable`, no focus-direction semantics, no screen-reader traversal hints.
- **No live regions / announce** — nothing for dynamic content changes to be announced.
- **No testTag / semantics-based querying** — tests cannot locate nodes by accessibility label or tag.

Docs confirm the gap:
- [Roadmap & Design Decisions](roadmap.md#core-hardening-and-base-contracts-wave-2) (Core Hardening Wave 2): add `Modifier.clickable`, `Modifier.focusable`, and `Modifier.semantics` (`contentDescription`, `role`, `testTag`, `enabled`) on top of unsealing `Modifier.Element` (`#5`, `#9`, `#15`).
- [GTK Desktop Renderer Plan](gtk-renderer.md) (G4): Accerciser AT-SPI audit queued, after `TextField`.
- [Overlays & App Readiness](../core/overlays.md): "✖ Accessibility semantics, ContentDescription, roles, LiveRegion, Traversal, contrast helpers, screen-reader hints."

### 1.3 How hard to add (current state)

**Effort: medium.** The architecture is amenable — every node already carries `modifier` + `style` on `BirchNode` (`BirchNode.kt:35,44`), and properties are equality-guarded with `notifyPropertyChanged()` hooking `onUpdated()`/`onChildUpdated()` per apply pass. The missing piece is a semantics carrier.

Required changes (phased):

**Phase A — Core semantics carrier (birch-core)**
1. Unseal / extend `Modifier.Element` so a `SemanticsElement` can be added (`Modifier.kt`). User prefers DSL; a parametrized data class (`SemanticsElement(val contentDescription: String?, val role: String?, val testTag: String?, ...)`) is the fallback if DSL proves fragile.
2. Add `BirchNode.semantics` (or read from `modifier.elements()`) so renderers can read it without type dispatch — consistent with how `modifier`/`style` already live on `BirchNode`.
3. Add semantics accessors on the leaf contracts that need them (`BirchButtonNode`, `BirchSwitchNode`, `BirchCheckboxNode`, `BirchRadioButtonNode`, `BirchTextNode`) OR read semantics from the modifier at render time (simpler, no contract churn).
4. Add `Modifier.semantics { ... }` builder extension.

**Phase B — Renderer mappings (5 backends)**
Each renderer translates semantics into its native accessibility tree:
- **Web (`birch-web`):** `aria-label`, `aria-describedby`, `role`, `aria-disabled/aria-checked/aria-selected`, `aria-hidden` on the `HTMLElement`.
- **GTK4 (`birch-gtk`):** `gtk_accessible_update_property` (`gtk_accessible_set_label`, role via `GtkAccessible`, state via `gtk_accessible_update_state`). Builds on the GTK plan's existing AT-SPI intent (G4).
- **Android / Compose Direct (`birch-android`, `birch-compose`):** Compose `Modifier.semantics { contentDescription = ...; role = ...; stateDescription = ... }` inside `ComposeDirectRenderer` (zero-mirror direct `UiApplier`).
- **iOS UIKit (`birch-ios`):** `UIAccessibility` protocol: `accessibilityLabel`, `accessibilityHint`, `accessibilityTraits`, `accessibilityValue`, `isAccessibilityElement`.
- **iOS SwiftUI (`birch-swiftui`):** `.accessibilityLabel(...)`, `.accessibilityRole(...)`, `.accessibilityValue(...)`, `.accessibilityAddTraits(...)`.

**Phase C — Tests**
- `birch-test` contract test asserting `contentDescription` flows from widget → node → renderer mock (extends the existing `imageWidgetMutationAndDisposal` test).
- A `TestSemanticsNode` or recording fake that captures semantics elements (mirrors `Recording*Fake` pattern in `TestSupport.kt`).

**Risk:** `Modifier.Element` is currently `internal`-sealed with `internal data class` implementations (`Modifier.kt:32,42`). Unsealing it is the largest single change and touches every renderer's modifier-consumption path. The fallback is a parametrized `SemanticsElement` added to the existing sealed set without unsealing — less flexible but lower risk. Given the user's preference (DSL first, parametrized if too fragile), the plan should prototype the parametrized form first and evaluate DSL after.

---

## 2. Automated test support in the current state

### 2.1 What exists (strong foundation)

`birch-core/src/commonTest` + `birch-test` module already ship most of what a ComposeTest-like API needs:

| Artifact | File | Purpose |
|---|---|---|
| Deterministic clock | `TestSupport.kt:19` `ManualFrameClock` (suspends until `sendFrame`) | Drive recomposition deterministically |
| Budget clock | `TestSupport.kt:33` `BudgetFrameClock` (pulse-based, frame-cap) | Catch infinite recomposition loops in tests |
| Test node doubles | `TestSupport.kt:45-101` `TestRootNode`, `TestBoxNode`, `TestColumnNode`, `TestRowNode`, `TestFlowRowNode`, `TestFlowColumnNode`, `TestScrollNode`, `TestLazyListNode`, `TestTextNode`, `TestButtonNode`, `TestSwitchNode`, `TestCheckboxNode`, `TestRadioButtonNode`, `TestLayoutNode`, `TestSpacerNode`, `TestDialogNode`, `TestBottomSheetNode`, `TestPopupNode`, `TestImageNode` | Stand-ins for every widget contract |
| Test factory | `TestSupport.kt:81` `TestWidgetFactory : WidgetFactory` | Builds all `Test*` nodes |
| Recording fakes | `TestSupport.kt:119-436` `RecordingFakeBackend`, `RecordingBirchNode`, `Recording*Fake`, `RecordingWidgetFactory` | Record attach/insert/remove/move/dispose ops, native-handle counts, disposal order |
| Harness | `TestSupport.kt:442` `RecompositionBudgetHarness` | Standalone composition over `RecordingWidgetFactory`, `BudgetFrameClock`, `setContent`, `sendFrame`, `pumpFrames`, `dispose` with strict frame cap |
| Contract test module | `birch-test/.../RendererContractTest.kt` | `pumpFrames`, `triggerButtonClick`, `isNodeDisposed`, `verifyDetached`, `afterDisposeVerify`, image mutation/disposal contract |
| Lazy-list windowing | `TestLazyListNode` records `attachedKeys`/`detachedKeys`/`disposedKeys`; `LazyViewportWindow.computeActiveRange()` | In-memory factory windowing is observable |
| Overlays in tree | `FlexLiteLayout.kt:391` `if (child is BirchOverlayNode) continue` — overlays are children of `Box` but skipped for intrinsic sizing; `layoutOverlayContent` lays them out separately | Overlays sit in the normal tree as `BirchOverlayNode` children of `Box`, rendered on an overlay surface per renderer |
| Layout engine | `FlexLiteLayoutEngine.layout(layoutSubtree, measureOuterSize, measureOverlayContent)` | Two-phase flex-lite engine; public API for measuring/placing any subtree |

**Verdict:** Automated test support is possible today. The harness + clock + recording fakes already give deterministic, CI-runnable JVM tests (`:birch-core:jvmTest`). What's missing is a **query/assertion layer on top** — a ComposeTest-like `onNodeWithContentDescription` / `performClick` / `assertExists` API.

### 2.2 What's needed for a ComposeTest-like API

The previous thread stopped while checking four test-API dependencies. Findings:

1. **Lazy-list windowing in the in-memory factory** — `TestLazyListNode` already records `attachedKeys`/`detachedKeys`/`disposedKeys`, and `LazyViewportWindow.computeActiveRange()` tells you the visible range. A test API can assert which keys are attached at a given scroll offset. ✅ Feasible.
2. **Where overlays sit in the tree** — Overlays (`BirchDialogNode`/`BottomSheetNode`/`PopupNode`) are normal `BirchContainerNode` children of `Box`, skipped in `Box` intrinsic measurement but laid out via `layoutOverlayContent`. A test API can traverse the tree to find them, but must know they render on an overlay surface (not in-flow). ✅ Understood.
3. **Layout engine API** — `FlexLiteLayoutEngine.layoutSubtree(node, bounds, measurer)` returns `LayoutResult { bounds: Map<BirchNode, LayoutRect> }`, so a test can assert a node's on-screen rect. ✅ Public and usable.
4. **Radio/overlay node contracts** — `BirchRadioButtonNode` (`selected`, `onClick`, `enabled`) and `BirchOverlayNode` (`presented`, `animationProgress`, `onDismissRequest`, `dismissOnOutsideClick`, `dismissOnEscape`, `scrimColor`) are equality-guarded properties syncing via `notifyPropertyChanged()`. ✅ Understood.

**Missing for a compose-test-like API:**
- A node query engine (find by type, by `contentDescription`/semantics, by `testTag`) — needs the semantics modifier from Part 1 for label/tag-based queries; type-based queries work today via `filterIsInstance`.
- Action primitives (`performClick`, `setChecked`, `scrollTo`) — can be built on top of the existing node contracts (`BirchButtonNode.onClick`, `BirchSwitchNode.checked`, `BirchScrollNode`) plus `RecompositionBudgetHarness.pumpFrames`.
- Assertions (`assertExists`, `assertDoesNotExist`, `assertContentDescription`) — thin wrappers over the query engine.
- CI optimizations — headless JVM runs already work (`:birch-core:jvmTest`); GTK tests need `xvfb-run` (documented in `text-field.md`). No changes needed to ship local-dev tests; CI gating is a build-config task.

### 2.3 Effort to ship a ComposeTest-like API

**Effort: medium (depends on Part 1 for label/tag queries).**

Without the semantics modifier, a test API can already do type-based queries and action simulation on `Recording*Fake`/`Test*` nodes. With `Modifier.semantics` + `contentDescription`/`testTag`, it can do the label-based queries users expect from Compose Test (`onNodeWithContentDescription`, `onNodeWithTag`).

Suggested phasing:
1. **Scaffold now (no semantics):** `birch-test` `BirchTest`/`createBirchTest` with `onNode(type)`, `assertExists`, `performClick(node)`, `pumpFrames()` — reusing `RecompositionBudgetHarness`.
2. **After semantics lands:** `onNodeWithContentDescription(...)`, `onNodeWithTag(...)`, `assertContentDescription(...)`, `assertEnabled(...)`.

---

## 3. Recommended plan (scaffolding only)

### Deliverable 1: `Modifier.semantics` scaffold (birch-core)

Add a parametrized semantics element (user said DSL preferred; parametrized fallback acceptable):

```kotlin
// birch-core/.../core/ui/Modifier.kt  (scaffolding sketch)
@Immutable
public data class SemanticsElement(
    val contentDescription: String? = null,
    val role: String? = null,          // "button" | "switch" | "checkbox" | "radio" | "text" | "image" | ...
    val testTag: String? = null,
    val enabled: Boolean = true,
) : Modifier.Element

public fun Modifier.semantics(
    contentDescription: String? = null,
    role: String? = null,
    testTag: String? = null,
    enabled: Boolean = true,
): Modifier = then(SemanticsElement(contentDescription, role, testTag, enabled))
```

Read helper (align with Core Hardening Wave 2 — use zero-allocation `Modifier.forEachElement` / cached `ResolvedModifier` and canonical last-wins semantics per `#5`, `#9`, `#15` once landed, rather than `elements().filterIsInstance<...>().firstOrNull()`):

```kotlin
public fun BirchNode.semanticsElement(): SemanticsElement? =
    modifier.findLast<SemanticsElement>() // Wave 2 zero-allocation helper (no list allocation)
```

Wire `contentDescription` through `Image` (already done) and let renderers read `semanticsElement()` on any node.

### Deliverable 2: Renderer mapping scaffold (one file per backend)

Each renderer adds a `syncSemantics(node, peer)` step inside its existing `onInserted`/`onUpdated` hooks:

- Web: `element.setAttribute("aria-label", ...)`, `role`, `aria-disabled`, etc.
- GTK: `gtk_accessible_update_property(...)` / `gtk_accessible_set_label(...)`.
- Android / Compose Direct: `Modifier.semantics { ... }` in `ComposeDirectRenderer`.
- iOS UIKit: `accessibilityLabel`, `accessibilityTraits`, `accessibilityValue`.
- iOS SwiftUI: `.accessibilityLabel(...)`, `.accessibilityRole(...)`, etc.

### Deliverable 3: Test API scaffold (birch-test)

```kotlin
// birch-test/.../test/BirchTest.kt  (scaffolding sketch)
public class BirchTest internal constructor(
    public val harness: RecompositionBudgetHarness,
) {
    public fun setContent(content: @Composable @BirchComposable () -> Unit) =
        harness.setContent(content)
    public fun pumpFrames(maxFrames: Int = 10): Int = harness.pumpFrames(maxFrames)

    /** Type-based query (works today; no semantics needed). */
    public fun onNode(type: KClass<out BirchNode>): List<BirchNode> =
        collectAllNodes().filter { it::class == type || type.isInstance(it) }

    public fun assertExists(type: KClass<out BirchNode>) { ... }
    public fun performClick(node: BirchButtonNode) { node.onClick(); pumpFrames() }
    // ... label/tag queries wait on Modifier.semantics
}

public fun createBirchTest(): BirchTest = BirchTest(RecompositionBudgetHarness())
```

### Deliverable 4: Tests

- Extend `RendererContractTest.kt` (or a new `AccessibilityContractTest.kt`) asserting `contentDescription` flows `Image` → `BirchImageNode.contentDescription` → renderer mock (recording fake captures the element).
- Add a semantics test asserting `Modifier.semantics(contentDescription = "submit")` produces a `SemanticsElement` on the node.

---

## 4. Bottom-line answers

| Question | Answer |
|---|---|
| Does Birch have accessibility support? | Partially: `contentDescription` on `Image` only, mapped per-renderer. No general semantics modifier, no roles, no states, no focus/traversal, no live regions. |
| How hard to add accessibility? | Medium. Architecture supports it (`modifier`+`style` already on `BirchNode`, equality-guarded property writes, per-renderer sync hooks). Biggest task: unsealing/extending `Modifier.Element` + 5 renderer mappings + tests. |
| Is automated test support possible now? | Yes. `RecompositionBudgetHarness`, `ManualFrameClock`/`BudgetFrameClock`, `Test*` nodes, `TestWidgetFactory`, `Recording*Fake` already give deterministic JVM tests. Missing: a ComposeTest-like query/assertion layer, which needs `Modifier.semantics` for label/tag-based queries. |

**Next step (per user scope):** produce this plan only; no implementation except the scaffolding sketches above. When ready to implement, start with Deliverable 1 (`SemanticsElement` + `Modifier.semantics`), then Deliverable 3 (test API), then renderer mappings.
