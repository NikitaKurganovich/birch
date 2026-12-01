# Dialogs, Bottom Sheets & Popups

Birch ships top-layer overlays for modal and non-modal dialogues. They use **native
built-in platform views wherever a backend has them** and otherwise render a themed
native/standalone surface. Overlays are excluded from normal flow layout; the
`FlexLiteLayoutEngine` ignores `BirchOverlayNode`s in flow and exposes
`measureOverlayContent` / `layoutOverlayContent` for backends that lay out overlays
themselves.

## Two APIs per kind

Every overlay kind has a **bare** and a **ready-to-use slotted** API. Both accept a
`style`, `modifier`, `properties`, `animation`, `onDismissRequest`, `onVisibilityChanged`,
and a `@Composable` `content`/slot tree.

### Dialog

Bare (fully customizable, no forced chrome — `style ?: StyleSpec()`):

```kotlin
BasicDialog(state, onDismissRequest, properties = DialogProperties(), animation = ..., style = null) { /* anything */ }
```

Ready-to-use slots (`icon`, `title`, `text`, `dismissButton`, required `confirmButton`,
themed `DefaultStyleKeys.Dialog` surface):

```kotlin
AlertDialog(state, confirmButton = { Button(...) }, dismissButton = ..., icon = ..., title = ..., text = ...) 
```

### Bottom sheet

Bare:

```kotlin
BasicBottomSheet(state, properties = BottomSheetProperties(), detent = ..., animation = ..., style = null) { /* anything */ }
```

Ready-to-use slots (themed `DefaultStyleKeys.BottomSheet`, `dragHandle`, `header`, `footer`, `content`):

```kotlin
BottomSheet(state, dragHandle = { BottomSheetDefaults.DragHandle() }, header = ..., footer = ...) { /* content */ }
```

### Popup

Bare:

```kotlin
BasicPopup(state, alignment = Alignment2D.Center, offsetX = Dp.Zero, offsetY = Dp.Zero,
    properties = PopupProperties(), animation = ..., style = null) { /* anything */ }
```

Ready-to-use slots (themed `DefaultStyleKeys.Popup`, `header`, `footer`, `content`):

```kotlin
Popup(state, alignment = ..., header = ..., footer = ...) { /* content */ }
```

Each kind also has a declarative `visible: Boolean` overload (`visible`, `onDismissRequest`, …)
that manages an internal `OverlayState`.

## Controlling show, animation, dismissal

### `OverlayState` (and `BottomSheetState`)

```kotlin
val state = rememberDialogState() / rememberPopupState() / rememberBottomSheetState()
```

`@Stable` controller:

- `show(animation: OverlayAnimation? = null)`, `showImmediately()`
- `dismiss(reason: OverlayDismissReason = Programmatic, animation: OverlayAnimation? = null, force: Boolean = false): Boolean`
- `dismissImmediately(reason, force = false): Boolean`
- `toggle(animation = null)`
- `showAndAwait(animation = null): Boolean`, `dismissAndAwait(reason, animation, force): Boolean` (suspend until transition settles; `false` if vetoed/superseded)
- `confirmDismiss: (OverlayDismissReason) -> Boolean` — veto dismissal
- `phase: OverlayPhase` (`Hidden`/`Entering`/`Visible`/`Exiting`), `progress: Float` `[0,1]`, `targetVisible`, `isMounted`, `isVisible`, `isAnimating`, `lastDismissReason`
- `BottomSheetState`: `show(detent, animation)`, `setDetent(...)`, `expand()`, `partialExpand()`, `detent`

### `OverlayDismissReason`

`Programmatic`, `OutsideClick`, `EscapeOrBack`, `SwipeGesture`, `PlatformClose`. Delivered
to `onDismissRequest: (OverlayDismissReason) -> Unit`; default is `state.dismiss(reason)`.

### `OverlayAnimation`

`None`, `PlatformDefault`, `Fade`, `ScaleFade(initialScale)`, `SlideFromBottom`, `SlideFromTop`,
`Custom(initialAlpha, initialScale, slideYFraction, ...)`. Each carries `enterDurationMillis`,
`exitDurationMillis`, `easing`. `OverlayEasing`: `Linear`, `EaseOut`, `EaseIn`, `EaseInOut`,
`FastOutSlowIn`, `cubicBezier(...)`. Per-transition override via `show/dismiss(animation=...)`.
`OverlayAnimation.resolveVisualTransform(progress) -> OverlayVisualTransform(alpha, scale, slideYFraction)`.
Per-call `onVisibilityChanged`, and `birch-animation` adapters `TweenSpec.toOverlayFade()` /
`toOverlayScaleFade()` / `toOverlaySlideFromBottom()` + `Easing.toOverlayEasing()`.

### Properties

- `DialogProperties(dismissOnOutsideClick, dismissOnEscape, modal, alignment, scrimColor)`
- `BottomSheetProperties(dismissOnOutsideClick, dismissOnEscape, dismissOnSwipe, allowedDetents, scrimColor, showNativeDragHandle)`
- `PopupProperties(dismissOnOutsideClick, dismissOnEscape, focusable, scrimColor)`
- `BottomSheetDetent`: `FitContent`, `Half`, `Expanded`

## Native backend mapping

| Backend | Dialog | Bottom sheet | Popup | Scrim / animation |
|---|---|---|---|---|
| **Android / Compose** (`ComposeDirectRenderer`) | `androidx.compose.ui.window.Dialog` + manual scrim (`OverlayDismissReason.OutsideClick`) | `material3.ModalBottomSheet` + `SheetState`, `SheetValue`, `ModalBottomSheetProperties`, native drag handle | `androidx.compose.ui.window.Popup` + `PopupProperties`, offset, `graphicsLayer` | `visualLayer` + `graphicsLayer`, `Modifier`, `OverlayAnimation.resolveVisualTransform` |
| **iOS** (`birch-ios`) | not yet overridden → `WidgetFactory.dialog()` default throws unless a renderer opts in; native `UIAlertController`/`.fullScreenCover` binding is a follow-up | not yet | not yet | — |
| **Web** (`birch-web`, js + wasmJs) | native `<dialog>` `showModal()`/`show()`, `cancel`, backdrop click; fallback top-layer | native `<dialog>` sheet `showModal()`, CSS `::backdrop`, bottom-aligned; `BottomSheetDetent` sizing | native `popover="manual"` top-layer + `:popover-open`, fallback z-index; `document` Escape/outside listeners | CSS `opacity`/`transform`, `--_birch-scrim`, `OverlayAnimation.resolveVisualTransform`, `@keyframes`-free frame-driven progress |
| **GTK4** (`birch-gtk`) | `GtkDialogNode` custom `GtkContainer`-style surface (native `GtkWindow` dialog is a follow-up); excluded from flow | `GtkBottomSheetNode` (native `GtkRevealer` sheet is a follow-up) | `GtkPopupNode` (native `GtkPopover` is a follow-up) | `syncContainerPeer`, style sheet, `ctx.markDirty` |
| **raylib** (`birch-raylib`) | `RaylibDialogNode` + `drawOverlays` second pass; scrim + centered surface; `FlexLiteLayoutEngine.layoutOverlayContent` | `RaylibBottomSheetNode` + `drawOverlays`; `BottomSheetDetent`; scrim | `RaylibPopupNode` + `drawOverlays`; `Alignment2D` + offset | scrim rect, `styleOf`, `drawBackground`, progress-scaled alpha |
| **`BirchDirectRenderer`** | `Dialog(...)` | `BottomSheet(...)` | `Popup(...)` | `animationProgress`, `animation`, no-op defaults |
| **`WidgetFactory`** | `dialog(): BirchDialogNode` | `bottomSheet(): BirchBottomSheetNode` | `popup(): BirchPopupNode` | `BirchOverlayNode` `NodeProp`s; `presented`, `animationProgress`, `animation`, `onDismissRequest`, `dismissOnOutsideClick`, `dismissOnEscape`, `scrimColor`, `modifier`, `style` |

### Core contract

`BirchOverlayNode` (`BirchDialogNode`, `BirchBottomSheetNode`, `BirchPopupNode` in
`birch.core`) carries `presented`, `animationProgress`, `animation`, `onDismissRequest`,
`dismissOnOutsideClick`, `dismissOnEscape`, `scrimColor`, `modifier`, `style`. New
`WidgetFactory`/`BirchDirectRenderer` methods have **default no-op/throwing fallbacks**
so existing renderers stay source-compatible. Theme keys `DefaultStyleKeys.Dialog`,
`DefaultStyleKeys.BottomSheet`, `DefaultStyleKeys.Popup` + `OverlayDefaults` provide
themed surfaces & `scrimColor`; `BottomSheetDefaults.DragHandle`.

---

## Quick checklist: views still missing for "ready to build any app"

Legend: ✅ shipped · ◐ partial · ✖ missing. "Native" = uses a built-in platform view.

### Already shipped (relevant baseline)
✅ `Box`, `Column`, `Row`, `ScrollableColumn`, `LazyColumn`, `LazyRow`, `Spacer`, `Host`
✅ `Text`, `Button`, `Switch`, `Checkbox`, `RadioButton`
✅ `BasicDialog`/`AlertDialog`, `BasicBottomSheet`/`BottomSheet`, `BasicPopup`/`Popup`
✅ Native per-backend rendering (Compose; Web `<dialog>`/`popover`; Android; raylib custom; GTK containers)

### Overlay-adjacent but still missing
- ✖ **Snackbar / Toast** (transient, auto-dismiss, action, queue, `SnackbarHostState`)
- ✖ **Menu / DropdownMenu / ContextMenu / CascadingMenu** (native menus; currently popups only)
- ✖ **ActionSheet** (iOS-style; can be a bottom-sheet preset — no ready slot)
- ✖ **Tooltip / rich tooltip** (native hover/long-press)
- ✖ **ConfirmDialog presets** (`AlertDialog` covers shell; no `confirm`/`destructive`/`neutral` variants)
- ✖ **Sheet detents beyond FitContent/Half/Expanded**, swipe-to-dismiss gesture, velocity, `sheetPeekHeight`, drag callbacks (GTK/raylib native sheet TODO; Compose uses `ModalBottomSheet`, Web CSS-only)
- ✖ **Popup anchoring to a target** (`Popover` anchored to a node, not screen-center; Compose `Popup` anchors in-parent; Web top-layer fixed; `GtkPopover` native TODO)
- ✖ **Non-modal side panel / Drawer / NavigationDrawer / SideSheet**, `modal=false` scrimless presentation (core `modal` flag; rendering varies)
- ✖ **Focus trap / `autoFocus` / focus restoration** (Compose `focusable`, Web `<dialog>`; no explicit API)

### Core interactive views a general-purpose app needs
- ✖ **TextField / TextInput / EditText** (single-line, multi-line/`TextArea`, read-only, `onValueChange`, IME, keyboard type, autocorrect, autocapitalize, clear button, placeholder, prefix/suffix, error state) — *biggest gap*
- ✖ **SecureField / password** (masking, visibility toggle, `contentType`)
- ✖ **Slider / RangeSlider / SeekBar**, step, range, continuous vs discrete
- ✖ **Progress** `LinearProgressIndicator` / `CircularProgressIndicator` / `Spinner`, indeterminate, `progress` `[0,1]`
- ✖ **SegmentedControl / Tabs / TabView**, selected index, badge, `Badge`
- ✖ **Dropdown / Select / Picker / ComboBox / Autocomplete** (searchable, native pickers, `Picker` wheel/dialog)
- ✖ **Stepper / NumberField**, `DatePicker` / `Calendar`, `TimePicker`, `ColorPicker`, `FilePicker`, `ImagePicker`
- ✖ **SearchBar** + suggestions, submitted/changed callbacks
- ✖ **Icon** (vector/image icon, tint, `ContentDescription`), `IconButton`, `FAB`, `FloatingActionButton`
- ✖ **Image / AsyncImage** (URL/bytes/resource, `contentScale`, `ContentDescription`, placeholder/error, `RoundedImage`, avatar)
- ✖ **Card**, `ListItem`/`Row` semantics, **`Divider`/`Separator`**, `ListSection`, `StickyHeader`, `PullToRefresh`, `SwipeActions`
- ✖ **Chip** / `FilterChip` / `InputChip`, `Badge`, `AssistChip`, `SuggestionChip`
- ✖ **Button variants** (`Outlined`, `Text`, `Elevated`, `Tonal`, `Icon`, `Link`, `Destructive`; currently single `Button`)
- ✖ **Toggle / TriStateCheckbox** (currently binary `Checkbox`; `RadioButton` group helper missing)
- ✖ **Drag & drop**, `Modifier.draggable` / `swipeable` / `gesture` / `onLongClick`, `SharedElement`, `AnimatedContent` (`Crossfade` only)
- ✖ **Grid / FlowRow / FlowColumn / StaggeredGrid / `LazyGrid` / `LazyStaggeredGrid`** (only linear `LazyColumn`/`LazyRow`)
- ✖ **Navigation** `NavHost` / `Scaffold`, back-stack, `TopAppBar`, `BottomAppBar`, `NavigationBar`, `NavigationRail`, `BottomSheetScene` (see `docs/plans/navigation.md`)
- ✖ **SafeArea / WindowInsets / keyboard `imePadding`** (partial `Modifier.safeArea`), `Scaffold`, `SystemBars`, `StatusBar`, `NavigationBarStyle`
- ✖ **Focus system**, keyboard navigation, `Modifier.focusable`, `requestFocus`, hardware-key handling
- ✖ **Accessibility** semantics, `ContentDescription`, roles, `LiveRegion`, `Traversal`, contrast helpers, screen-reader hints
- ✖ **Form / validation** (`Field`, `FormState`, error/success), `Autocomplete`
- ✖ **Rich text** `AnnotatedString`, links, spans, `Markdown`, selection/copy, `TextSelection`, `Clipboard`, `SpellCheck`
- ✖ **Platform embeds**: `WebView`, `Video`, `Audio`, `Camera`, `MapView`, `PdfView`, `MediaPicker`
- ✖ **Lists perf**: `itemKey`, `contentType`, `stickyHeader`, `reverseLayout`, `overscan`, scroll-state restoration (partial `LazyListState`)
- ✖ **Pull refresh**, `SwipeToDismiss`, `Dismissible`, `NestedScroll`
- ✖ **`Modifier` extras**: `shadow`, `border` variants, `clip`, `background`, `align`, `offset`, `onVisibilityChanged`, `scrollable`, `clickable` variants, `semantics`
- ✖ **Style-key completeness**: `DefaultStyleKeys` lacks keys for missing widgets; `Modifier` vs `Style` parity
- ✖ **App-level**: `rememberSaveable`, state restoration, `SideEffect`, `Snapshot`, `derivedStateOf` re-export (some via Compose runtime), window/multi-window, `CompositionLocal` conventions doc

### Honest scope notes (this implementation)
- Compose `Dialog` maps outside-click to `OutsideClick` via a manual scrim; Compose `dismissOnClickOutside` is disabled to avoid double-firing.
- Web uses native `<dialog>` + `popover`; degrades gracefully on older browsers (`open` + z-index).
- GTK4 currently renders overlays as custom containers (native `GtkWindow`/`GtkPopover`/`GtkRevealer` bindings are explicit follow-ups); they are excluded from flow.
- raylib is immediate-mode; overlays are a second draw pass with software scrim (not OS-native windows).
- iOS does not yet override `dialog()`/`bottomSheet()`/`popup()`; the `WidgetFactory` defaults throw unless a renderer opts in. Native `UIViewController.present` / `UISheetPresentationController` / `UIAlertController` / `.popover` binding is a follow-up (iOS couldn't be compiled/verified on this host).
- Bottom-sheet drag/gesture and popup anchoring are not yet exposed uniformly across backends.

### Minimal readiness bar (suggested order)
1. **TextField** (+ placeholder, value/clear, keyboard, error) & **SecureField**
2. **Image/AsyncImage** + **Icon**
3. **Progress** + **Spinner** + **Snackbar/Toast**
4. **Tabs/SegmentedControl** + **Slider** + **Switch** (have) + **Checkbox** (have) + **RadioButton** (have)
5. **Menu/Dropdown/Select**
6. **Divider/Card/ListItem** + **PullToRefresh** + **LazyGrid** + **StickyHeader**
7. **Navigation/Scaffold/TopAppBar/BottomAppBar/NavigationBar/NavigationRail/Drawer**
8. **Focus + Accessibility semantics** + **SafeArea/WindowInsets/keyboard**
9. **Form validation** + **Date/Time/Color/File pickers**
10. **Rich text + selection + Clipboard**
11. **Platform embeds** (`WebView`, `Video`, `Camera`, `Map`) + **Drag&Drop** + **animated transitions**
12. **iOS/GTK/raylib native overlay parity** (see scope notes)
