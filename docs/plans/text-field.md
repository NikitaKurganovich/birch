# TextField Widget Plan (`BasicTextField`, `TextField` & `OutlinedTextField`)

> **Status: Planned** (design proposal; highest-priority unshipped core interactive widget in `:birch-core` across all five native UI renderers).
> **Priority: P2.5 — Next Active Feature** | **Complexity: High (IME, controlled-text sync, 5 native backends)** | **Late-Change Risk: Medium (core node & input/focus contracts)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

Text input is the single largest gap remaining in Birch's core widget surface (called out in [Overlays & App Readiness Checklist](../core/overlays.md)). Today apps can fall back to `ComposeView` escape hatches on CMP targets, which leaves pure Birch screens on Web, GTK4, and native iOS without an ergonomic text-entry widget.

This plan specifies a **native-first, three-tier text-field system** in `:birch-core` backed by real platform text widgets across all **five** native UI renderers (`ComposeDirect` / Android, Web DOM, GTK4, iOS UIKit, and iOS SwiftUI):

1. **`BasicTextField`** — bare, unstyled native text-editing primitive (`BirchTextFieldNode`) with optional `decorationBox` and zero forced visual chrome.
2. **`TextField`** — regular/filled material-ergonomic field built purely on top of `BasicTextField` via `decorationBox`.
3. **`OutlinedTextField`** — outlined perimeter-border field built purely on top of `BasicTextField` via `decorationBox` with identical editing/slot parameters.

---

## Architecture Overview & Three-Tier Layering

Birch already uses the **bare primitive + styled/slotted wrapper** pattern for overlays (`BasicDialog`/`AlertDialog`, `BasicBottomSheet`/`BottomSheet`, `BasicPopup`/`Popup` in `birch-core/src/commonMain/kotlin/birch/core/widgets/Overlays.kt`). Applying the exact same layering to text fields avoids duplicating labels, icons, supporting text, error messages, and borders across five platform backends:

```text
  ┌────────────────────────────────────────────────────────────────────────────┐
  │  Tier 3: OutlinedTextField  &  Tier 2: TextField (@BirchComposable, core)  │
  │  • Pure Birch composition (Column, Row, Box, Text, StyleSpec, Colors)      │
  │  • Slots: label, placeholder, leadingIcon, trailingIcon, prefix, suffix,   │
  │           supportingText                                                   │
  │  • States: unfocused / focused / disabled / isError                        │
  │  • Wraps BasicTextField(decorationBox = ...) — ZERO per-renderer chrome!   │
  └──────────────────────────────────┬─────────────────────────────────────────┘
                                     │ delegates editing core
                                     ▼
  ┌────────────────────────────────────────────────────────────────────────────┐
  │  Tier 1: BasicTextField (@BirchComposable, :birch-core)                    │
  │  • Controlled (value, onValueChange) + state-holder (TextFieldState)       │
  │  • Bare unstyled native text peer — zero forced borders/backgrounds/margins │
  │  • InputTransformation, VisualTransformation, KeyboardOptions, Actions     │
  │  • Emits BirchTextFieldNode (BirchApplier) or BirchDirectRenderer.TextField │
  └──────────────────────────────────┬─────────────────────────────────────────┘
                                     │ implemented per native backend
       ┌──────────────┬──────────────┼──────────────┬──────────────┐
       ▼              ▼              ▼              ▼              ▼
  ComposeDirect   birch-web      birch-gtk      birch-ios    birch-swiftui
  Foundation      <input> /      GtkEntry /     UITextField  TextField /
  BasicTextField  <textarea>     GtkTextView    / UITextView SecureField
```

### Design Invariants

1. **Native widget under the hood on every supported backend:**
   - **Android / CMP (`ComposeDirectRenderer`):** `androidx.compose.foundation.text.BasicTextField` (on Android, resolves to `androidx.compose.*` and native Android `InputMethodManager` IME with zero Skiko dependency).
   - **Web (`birch-web`):** `<input>` (`HTMLInputElement`) for single-line and `<textarea>` (`HTMLTextAreaElement`) for multi-line, preserving native browser autofill, spellcheck, mobile virtual keyboards, selection handles, and accessibility.
   - **Desktop GTK4 (`birch-gtk`):** `GtkEntry` for single-line (`gtk_entry_set_visibility(false)` for passwords) and `GtkScrolledWindow` + `GtkTextView` for multi-line, preserving Wayland/X11 IME (`GtkIMContext`), Pango font rendering, and AT-SPI accessibility.
   - **iOS UIKit (`birch-ios`):** `UITextField` for single-line and `UITextView` for multi-line, preserving UIKit keyboard types, autocorrect, `UITextContentType` autofill, and VoiceOver.
   - **iOS SwiftUI (`birch-swiftui`):** SwiftUI `TextField` / `SecureField`, preserving native SwiftUI focus (`@FocusState`) and dynamic type.
2. **Out of Scope (`birch-raylib`):**
   - `birch-raylib` is scheduled for removal ahead of interactive form widgets (see [Raylib Removal Plan](raylib-removal.md), `P1.5a`), so **no raylib text-field peer or custom immediate-mode text editor will be built**. If Phase T0 runs prior to removal, `RaylibWidgetFactory` simply inherits `WidgetFactory.textField()`'s default `UnsupportedOperationException`.
3. **Tier 1 stays bare:** `BasicTextField` strips native default borders, shadows, inner margins, and focus rings so `decorationBox` (including `TextField`, `OutlinedTextField`, and custom designs like search pills or inline editable titles) owns 100% of container chrome.
4. **Plain-field `BirchTextFieldNode` (post-PR #42 model):** Matches `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` and `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` — equality-guarded plain fields notifying `BirchApplier` (`insertBottomUp` + `onEndChanges()` batched sync), with **zero** `NodeProp` / `SnapshotState` overhead.
5. **Fail-fast SPI:** Both `WidgetFactory.textField()` and `BirchDirectRenderer.TextField(...)` default to throwing `UnsupportedOperationException` so unimplemented test or custom renderers fail loudly rather than silently dropping user inputs.

---

## Core API Contracts (`:birch-core`)

### 1. Tier 1: `BasicTextField`

Two primary overloads in `birch.core.widgets`:

```kotlin
// 1. Controlled string value + callback (idiomatic for simple forms & existing state)
@Composable
@BirchComposable
public fun BasicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    inputTransformation: InputTransformation? = null,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    cursorColor: Color? = null,
    selectionColor: Color? = null,
    placeholder: String? = null,
    placeholderColor: Color? = null,
    contentDescription: String? = null,
    isError: Boolean = false,
    focusRequester: TextFieldFocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    decorationBox: (@Composable @BirchComposable (innerTextField: @Composable @BirchComposable () -> Unit) -> Unit)? = null,
)

// 2. State-holder overload (imperative edit/selection/focus control & zero-lag IME)
@Composable
@BirchComposable
public fun BasicTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    inputTransformation: InputTransformation? = null,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    cursorColor: Color? = null,
    selectionColor: Color? = null,
    placeholder: String? = null,
    placeholderColor: Color? = null,
    contentDescription: String? = null,
    isError: Boolean = false,
    style: StyleSpec? = null,
    decorationBox: (@Composable @BirchComposable (innerTextField: @Composable @BirchComposable () -> Unit) -> Unit)? = null,
)
```

**Notes on `BasicTextField` parameters:**
- `decorationBox` defaults to `null`. When `null`, `BasicTextField` emits the bare native text-field node directly (`DefaultStyleKeys.BasicTextField` merged with inline `style`). When non-null, `BasicTextField` invokes `decorationBox { innerTextField() }` so wrappers (`TextField`, `OutlinedTextField`, or custom user decorations) compose outer chrome around the native editing leaf without creating an extra node when unused.
- `style`: allows setting inline `background`, `foreground`, `cornerRadius`, `borderWidth`, `borderColor`, `textStyle`, and `opacity` on the bare text field itself (consistent with [Modifier vs. Style](../styling/modifier-vs-style.md)).
- `textStyle` inherits foreground color using the same resolution rule as `Text` (`style.foreground > textStyle.color > DefaultStyleKeys.BasicTextField > LocalContentForeground > theme default`).
- `singleLine = true` enforces `maxLines = 1` and suppresses newline insertion on user edits/pastes.
- `minLines` and `maxLines` require `1 <= minLines <= maxLines` (`require(...)` guard).

### 2. Tier 2 & Tier 3: `TextField` and `OutlinedTextField`

Both `TextField` (regular/filled) and `OutlinedTextField` share identical editing, state, formatting, and slot parameter signatures so switching variants is a one-word rename:

```kotlin
@Composable
@BirchComposable
public fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    label: (@Composable @BirchComposable () -> Unit)? = null,
    placeholder: (@Composable @BirchComposable () -> Unit)? = null,
    leadingIcon: (@Composable @BirchComposable () -> Unit)? = null,
    trailingIcon: (@Composable @BirchComposable () -> Unit)? = null,
    prefix: (@Composable @BirchComposable () -> Unit)? = null,
    suffix: (@Composable @BirchComposable () -> Unit)? = null,
    supportingText: (@Composable @BirchComposable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    colors: TextFieldColors? = null,
    contentDescription: String? = null,
    focusRequester: TextFieldFocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
)

@Composable
@BirchComposable
public fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    label: (@Composable @BirchComposable () -> Unit)? = null,
    placeholder: (@Composable @BirchComposable () -> Unit)? = null,
    leadingIcon: (@Composable @BirchComposable () -> Unit)? = null,
    trailingIcon: (@Composable @BirchComposable () -> Unit)? = null,
    prefix: (@Composable @BirchComposable () -> Unit)? = null,
    suffix: (@Composable @BirchComposable () -> Unit)? = null,
    supportingText: (@Composable @BirchComposable () -> Unit)? = null,
    isError: Boolean = false,
    labelPosition: TextFieldLabelPosition = TextFieldLabelPosition.Floating,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    colors: TextFieldColors? = null,
    contentDescription: String? = null,
    focusRequester: TextFieldFocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
)
```

*(Both `TextField` and `OutlinedTextField` also ship matching `state: TextFieldState` overloads.)*

**Visual & behavioral anatomy of the layered fields:**

- **Pure Birch `decorationBox` composition:** Both `TextField` and `OutlinedTextField` wrap `BasicTextField` using standard Birch `Column`, `Row`, `Box`, `Spacer`, `LocalContentForeground`, `StyleSpec`, and `componentStyle(...)`:
  - **`TextField` (regular/filled):**
    - Outer `Column(modifier = containerModifier)`:
      - Filled surface `Box` (`DefaultStyleKeys.TextField`, default subtle tinted surface fill, top-rounded corners `10.dp`, internal `12.dp`/`16.dp` padding, `minWidth = 200.dp`).
      - Optional `label` rendered above the input row inside the filled container with focus/error foreground color.
      - Input `Row(alignment = Alignment.Center)`: optional `leadingIcon`, optional `prefix`, weighted `Box(modifier = Modifier.grow(1f))` stacking `placeholder` (only composed when `value.isEmpty()` and `placeholder != null`) beneath `innerTextField()`, optional `suffix`, optional `trailingIcon`.
      - Bottom active indicator bar (`Spacer` / `Box` with `height(1.dp)` unfocused, `height(2.dp)` when focused or `isError`).
      - Optional `supportingText` row beneath the container (`padding(top = 4.dp, horizontal = 12.dp)`), styled with muted foreground or error color.
  - **`OutlinedTextField`:**
    - Outer `Column(modifier = containerModifier)`:
      - Perimeter-bordered `Box` (`DefaultStyleKeys.OutlinedTextField`, `borderWidth = 1.dp` unfocused or `2.dp` when focused / `isError`, `cornerRadius = 10.dp`, transparent/surface fill).
      - `TextFieldLabelPosition`:
        - `Floating` *(default)*: places `label` straddling the top border edge inside a `Box` chip painted with the resolved surface background so the top border line cleanly breaks behind the label text using pure Birch layout (no Skia path-clipping required across Web/GTK4/UIKit/SwiftUI).
        - `Above`: places `label` cleanly above the outlined box (recommended when an outlined field sits on a gradient, photo, or `Paint.Glass` background where an opaque surface notch chip would be visible).
      - Identical input `Row` (`leadingIcon`, `prefix`, `placeholder` + `innerTextField`, `suffix`, `trailingIcon`) and `supportingText` below.
- **Click-to-focus on container chrome:** Tapping padding, icons (unless the icon itself handles clicks), or label inside `TextField`/`OutlinedTextField` forwards focus into the inner `BasicTextField` via `TextFieldFocusRequester`.

### 3. State, Selection & Focus (`TextFieldState`, `TextRange`, `TextFieldFocusRequester`)

```kotlin
@Immutable
public data class TextRange(
    public val start: Int,
    public val end: Int = start,
) {
    public val min: Int get() = minOf(start, end)
    public val max: Int get() = maxOf(start, end)
    public val length: Int get() = max - min
    public val collapsed: Boolean get() = start == end
    public val reversed: Boolean get() = start > end

    public fun coercedIn(minimumValue: Int, maximumValue: Int): TextRange =
        TextRange(
            start = start.coerceIn(minimumValue, maximumValue),
            end = end.coerceIn(minimumValue, maximumValue),
        )

    public companion object {
        public val Zero: TextRange = TextRange(0, 0)
    }
}

@Stable
public class TextFieldState(
    initialText: String = "",
    initialSelection: TextRange = TextRange(initialText.length),
) {
    public var text: String by mutableStateOf(initialText)
        internal set
    public var selection: TextRange by mutableStateOf(initialSelection.coercedIn(0, initialText.length))
        internal set
    public var isFocused: Boolean by mutableStateOf(false)
        internal set

    internal val focusRequester: TextFieldFocusRequester = TextFieldFocusRequester()

    public fun edit(block: TextFieldBuffer.() -> Unit)
    public fun clearText()
    public fun selectAll()
    public fun requestFocus()
    public fun clearFocus()
}

@Composable
public fun rememberTextFieldState(
    initialText: String = "",
    initialSelection: TextRange = TextRange(initialText.length),
): TextFieldState = remember { TextFieldState(initialText, initialSelection) }
```

**`TextFieldBuffer` & `TextFieldFocusRequester`:**
- `TextFieldBuffer`: mutable editing buffer exposing `val length: Int`, `val originalText: String`, `var selection: TextRange`, `fun asCharSequence(): CharSequence`, `fun replace(start: Int, end: Int, text: CharSequence)`, `fun append(text: CharSequence)`, `fun delete(start: Int, end: Int)`, `fun placeCursorAtEnd()`, `fun selectAll()`, and `fun revertAllChanges()`.
- `TextFieldFocusRequester`: lightweight `@Stable` handle (`requestFocus()`, `clearFocus()`) that increments a version counter observed by the attached `BirchTextFieldNode` (or `androidx.compose.ui.focus.FocusRequester` on `ComposeDirectRenderer`). When Wave 2's `Modifier.focusable` lands on `BirchNode`, `TextFieldFocusRequester` converges cleanly onto the unified `FocusRequester` API.

### 4. Input Formatting, Filtering & Visual Transformation

Birch explicitly separates **input-time formatting/filtering** (`InputTransformation` — mutates what gets stored in `value` / `state.text`) from **display-time formatting** (`VisualTransformation` — transforms what is displayed on screen while keeping raw unformatted text in `value` / `state.text`):

```kotlin
@Immutable
public fun interface InputTransformation {
    public fun TextFieldBuffer.transformInput()
}

public infix fun InputTransformation.then(other: InputTransformation): InputTransformation =
    InputTransformation {
        with(this@then) { transformInput() }
        with(other) { transformInput() }
    }

public object InputTransformations {
    public fun maxLength(maxChars: Int): InputTransformation
    public fun digitsOnly(): InputTransformation
    public fun decimal(
        maxFractionDigits: Int = 2,
        allowNegative: Boolean = false,
        decimalSeparator: Char = '.',
    ): InputTransformation
    public fun filter(predicate: (Char) -> Boolean): InputTransformation
    public fun regex(pattern: Regex): InputTransformation
    public fun allCaps(): InputTransformation
    public fun lowercase(): InputTransformation
    public fun trimWhitespace(): InputTransformation
    public fun singleLine(): InputTransformation
}
```

And display-time transformation:

```kotlin
public interface OffsetMapping {
    public fun originalToTransformed(offset: Int): Int
    public fun transformedToOriginal(offset: Int): Int

    public companion object {
        public val Identity: OffsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset
            override fun transformedToOriginal(offset: Int): Int = offset
        }
    }
}

@Immutable
public data class TransformedText(
    public val text: String,
    public val offsetMapping: OffsetMapping,
)

@Immutable
public fun interface VisualTransformation {
    public fun filter(text: String): TransformedText
}

public object VisualTransformations {
    public val None: VisualTransformation

    /**
     * Native password masking. Every backend recognizes `Password` specifically
     * to enable native OS secure input (e.g., `<input type="password">`,
     * `GtkEntry` visibility=false, `UITextField.secureTextEntry`, SwiftUI `SecureField`).
     */
    public data class Password(public val mask: Char = '\u2022') : VisualTransformation

    /** Static slot mask such as `"(###) ###-####"` or `"#### #### #### ####"`. */
    public data class Mask(
        public val pattern: String,
        public val slotChar: Char = '#',
        public val placeholderChar: Char? = null,
    ) : VisualTransformation

    public data class Prefix(public val prefix: String) : VisualTransformation
    public data class Suffix(public val suffix: String) : VisualTransformation
    public data class NumberFormat(
        public val thousandsSeparator: Char = ',',
        public val decimalSeparator: Char = '.',
    ) : VisualTransformation
}
```

**Honest Native `VisualTransformation` Contract:**
- **`VisualTransformations.Password`:** Treated as a first-class native capability on every platform so OS password managers, autofill, screen-capture protection, and screen-reader privacy work natively rather than storing bullets in plaintext DOM/GTK/UIKit buffers.
- **Custom / `Mask` / `NumberFormat` transformations:**
  - On `ComposeDirectRenderer`, maps 1:1 to Compose Foundation's `VisualTransformation` + `OffsetMapping`.
  - On single-buffer native peers (Web `<input>`/`<textarea>`, GTK4 `GtkEntry`/`GtkTextView`, UIKit `UITextField`/`UITextView`, SwiftUI `TextField`), the native control displays `transformed.text`, while user insert/delete/selection events map deltas back through `offsetMapping` into the raw `value` string (and recompute the displayed string if needed). When callers want persisted formatting (e.g., uppercase codes, clamped decimals, stored hyphens), document clearly that `InputTransformation` is preferred.

### 5. Keyboard, IME & Autofill Options

```kotlin
public enum class KeyboardType {
    Text,
    Ascii,
    Number,
    Decimal,
    Phone,
    Uri,
    Email,
    Password,
    NumberPassword,
    Search,
}

public enum class KeyboardCapitalization {
    None,
    Characters,
    Words,
    Sentences,
}

public enum class ImeAction {
    Default,
    None,
    Go,
    Search,
    Send,
    Previous,
    Next,
    Done,
}

public enum class TextContentType {
    None,
    Username,
    Password,
    NewPassword,
    EmailAddress,
    PhoneNumber,
    OneTimeCode,
    Name,
    StreetAddress,
    PostalCode,
    CreditCardNumber,
}

@Immutable
public data class KeyboardOptions(
    public val keyboardType: KeyboardType = KeyboardType.Text,
    public val capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    public val autoCorrect: Boolean? = null,
    public val imeAction: ImeAction = ImeAction.Default,
    public val contentType: TextContentType? = null,
    public val spellCheck: Boolean? = null,
) {
    public companion object {
        public val Default: KeyboardOptions = KeyboardOptions()
    }
}

@Immutable
public data class KeyboardActions(
    public val onDone: (() -> Unit)? = null,
    public val onGo: (() -> Unit)? = null,
    public val onNext: (() -> Unit)? = null,
    public val onPrevious: (() -> Unit)? = null,
    public val onSearch: (() -> Unit)? = null,
    public val onSend: (() -> Unit)? = null,
    public val onSubmit: (() -> Unit)? = null,
) {
    public companion object {
        public val Default: KeyboardActions = KeyboardActions()
    }
}
```

### 6. Styling, Typography, Colors & Theme Integration

1. **Typography addition (`birch-core/src/commonMain/kotlin/birch/core/ui/Units.kt`):**
   Add optional `public val letterSpacing: Dp = Dp.Unspecified` (with default value at the end of `TextStyle` constructor) and merge it in `TextStyle.merge(...)` so existing `TextStyle(...)` callers stay 100% source-compatible while text fields and labels gain tracking control.
2. **Colors & Defaults (`TextFieldColors`, `TextFieldDefaults`):**
   Mirror `OverlayDefaults` in `birch-core/src/commonMain/kotlin/birch/core/widgets/Overlays.kt` so text fields look coherent out of the box in both `DeviceTheme.Light` and `DeviceTheme.Dark`:
   ```kotlin
   @Immutable
   public data class TextFieldColors(
       public val focusedTextColor: Color,
       public val unfocusedTextColor: Color,
       public val disabledTextColor: Color,
       public val errorTextColor: Color,
       public val focusedContainerColor: Color,
       public val unfocusedContainerColor: Color,
       public val disabledContainerColor: Color,
       public val errorContainerColor: Color,
       public val cursorColor: Color,
       public val errorCursorColor: Color,
       public val selectionBackgroundColor: Color,
       public val focusedIndicatorColor: Color,
       public val unfocusedIndicatorColor: Color,
       public val disabledIndicatorColor: Color,
       public val errorIndicatorColor: Color,
       public val focusedLabelColor: Color,
       public val unfocusedLabelColor: Color,
       public val disabledLabelColor: Color,
       public val errorLabelColor: Color,
       public val focusedPlaceholderColor: Color,
       public val unfocusedPlaceholderColor: Color,
       public val disabledPlaceholderColor: Color,
       public val errorPlaceholderColor: Color,
       public val focusedLeadingIconColor: Color,
       public val unfocusedLeadingIconColor: Color,
       public val disabledLeadingIconColor: Color,
       public val errorLeadingIconColor: Color,
       public val focusedTrailingIconColor: Color,
       public val unfocusedTrailingIconColor: Color,
       public val disabledTrailingIconColor: Color,
       public val errorTrailingIconColor: Color,
       public val focusedPrefixColor: Color,
       public val unfocusedPrefixColor: Color,
       public val disabledPrefixColor: Color,
       public val errorPrefixColor: Color,
       public val focusedSuffixColor: Color,
       public val unfocusedSuffixColor: Color,
       public val disabledSuffixColor: Color,
       public val errorSuffixColor: Color,
       public val focusedSupportingTextColor: Color,
       public val unfocusedSupportingTextColor: Color,
       public val disabledSupportingTextColor: Color,
       public val errorSupportingTextColor: Color,
   )
   ```
   `TextFieldDefaults` provides:
   - `colors(...)` (filled defaults derived from `BirchTheme` + `LocalDeviceTheme.current`) and `outlinedColors(...)` (transparent container defaults, visible border defaults)
   - `MinWidth = 200.dp`, `MinHeight = 48.dp`, `CornerRadius = 10.dp`
   - `IndicatorUnfocusedWidth = 1.dp`, `IndicatorFocusedWidth = 2.dp`
   - `ContentPadding = Padding(left = 12.dp, top = 8.dp, right = 12.dp, bottom = 8.dp)`
3. **Theme Keys (`birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt`):**
   - Add to `DefaultStyleKeys`:
     - `BasicTextField = StyleKey("birch.basicTextField")`
     - `TextField = StyleKey("birch.textField")`
     - `OutlinedTextField = StyleKey("birch.outlinedTextField")`
   - Add `BirchPresetThemes.Error: TokenKey<Color> = tokenKey("error")` (`0xFFB3261Eu` Light, `0xFFF2B8B5u` Dark) and default `StyleSpec` entries for `BasicTextField`, `TextField`, and `OutlinedTextField` in `BirchPresetThemes.Light` and `BirchPresetThemes.Dark`.
   - Precedence stays identical to all other Birch widgets: `inline style / explicit TextFieldColors` > `BirchTheme.style(DefaultStyleKeys.*)` > `TextFieldDefaults(deviceTheme)` > renderer fallback.

### 7. Node Contract, Factory & Layout (`:birch-core` / `:birch-layout-flex`)

`BirchTextFieldNode` lives in `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` (package `birch.core`) and follows the post-PR #42 plain equality-guarded field pattern:

```kotlin
public abstract class BirchTextFieldNode : BirchNode() {
    public open var value: String = ""
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var onValueChange: (String) -> Unit = {}
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var enabled: Boolean = true
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var readOnly: Boolean = false
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var isError: Boolean = false
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var singleLine: Boolean = false
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var minLines: Int = 1
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var maxLines: Int = Int.MAX_VALUE
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var textStyle: TextStyle = TextStyle()
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var keyboardOptions: KeyboardOptions = KeyboardOptions.Default
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var onImeAction: ((ImeAction) -> Boolean)? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var inputTransformation: InputTransformation? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var visualTransformation: VisualTransformation = VisualTransformations.None
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var placeholder: String? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var placeholderColor: Color? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var cursorColor: Color? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var selectionColor: Color? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var contentDescription: String? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var selection: TextRange? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var onSelectionChange: ((TextRange) -> Unit)? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var onFocusChanged: ((Boolean) -> Unit)? = null
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    /** Monotonic request counters triggered by TextFieldFocusRequester. */
    public open var requestFocusVersion: Int = 0
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }

    public open var clearFocusVersion: Int = 0
        set(value) { if (field != value) { field = value; notifyPropertyChanged() } }
}
```

- **`birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt`:**
  ```kotlin
  public fun textField(): BirchTextFieldNode =
      throw UnsupportedOperationException(
          "${this::class.simpleName ?: "WidgetFactory"} does not support BirchTextFieldNode.",
      )
  ```
- **`birch-core/src/commonMain/kotlin/birch/core/BirchDirectRenderer.kt`:**
  Add `@Composable @BirchComposable public fun TextField(...)` with default throwing `UnsupportedOperationException` (matching `Layout` rather than silent `{}`).
- **Layout sizing (`FlexLiteLayoutEngine` — see [Flex-Lite Layout Extraction](flex-layout-extraction.md), `P1.5b`):**
  `FlexLiteLayoutEngine` (in `birch-core`, planned to move into desktop/JVM-only `:birch-layout-flex` under `birch.layout.flex`) handles `BirchTextFieldNode` measurement via:
  - `measurer.measureNativeOuter(node, ...)` first on `:birch-gtk` so GTK4 measures native `GtkEntry` / `GtkTextView` metrics directly;
  - a minimal fallback intrinsic size (explicit `Modifier.width` or `200dp`, and `lineHeight * minLines` clamped by `maxLines` plus vertical padding) solely for unit tests and future headless JVM [Preview Tooling](previews.md).

---

## Controlled-Input & IME Synchronization Protocol

Naively calling `nativeWidget.text = node.value` inside `onUpdated()` breaks typing on every native toolkit: caret position resets to index `0` or end, active CJK/dead-key IME composition cancels mid-word, and `InputTransformation` triggers extra recomposition frames. Every native peer (`DomTextFieldNode`, `GtkTextFieldNode`, `UIKitTextFieldNode`, `SwiftUITextFieldPeer`) must implement this 4-rule synchronization protocol:

1. **Re-entrancy guard (`isApplyingFromKotlin`):**
   Set `isApplyingFromKotlin = true` around programmatic writes (`setText`, `setSelection`, `setActive(false)`) during `onInserted()`, `onReuse()`, and `onUpdated()`. Native change listeners must immediately return when `isApplyingFromKotlin` is `true`.
2. **IME composing guard:**
   - **Web:** Track `isComposing` via `compositionstart` / `compositionend` and `InputEvent.isComposing`.
   - **GTK4:** Handle `GtkTextBuffer` / `GtkEditable` updates carefully; avoid writing `setText` while preedit is active.
   - **UIKit:** Check `textField.markedTextRange != null` / `textView.markedTextRange != null` before mutating text from Kotlin or rejecting characters mid-composition.
   - **SwiftUI / ComposeDirect:** Handled by platform `TextField` / Foundation `BasicTextField` when `TextFieldState` or echo-guarded state is used.
   - Never overwrite a native widget's text buffer while IME composition is active; emit the final committed text on `compositionend` / unmarking.
3. **Echo suppression & caret preservation:**
   Record `lastDispatchedValue: String` whenever the peer invokes `onValueChange(newValue)`. During `onUpdated()`, compute the desired display string (`resolvedDisplayText`). If `nativeControl.currentText == resolvedDisplayText` (the normal round-trip after a user keystroke), **skip** writing the native text property entirely — preserving the user's exact caret, selection, scroll offset, and native undo/redo stack.
4. **Synchronous `InputTransformation` reconciliation:**
   When a user edit produces `rawCandidate`:
   - Apply `inputTransformation` (plus `singleLine` newline stripping if enabled) via `TextFieldBuffer` -> `transformedCandidate`.
   - If `transformedCandidate != rawCandidate` (for example `digitsOnly()` stripped `'a'`, or `maxLength(10)` truncated a paste), immediately reconcile the native control's text and clamp the caret under `isApplyingFromKotlin = true` before invoking `onValueChange(transformedCandidate)`.

---

## Per-Backend Native Implementation Details (All 5 Renderers)

### Backend Comparison Matrix

| Aspect | Android & CMP (`:birch-compose`) | Web DOM (`:birch-web`) | Desktop GTK4 (`:birch-gtk`) | iOS UIKit (`:birch-ios`) | iOS SwiftUI (`:birch-swiftui`) |
|---|---|---|---|---|---|
| **Single-line peer** | Foundation `BasicTextField` | `<input>` (`HTMLInputElement`) | `GtkEntry` | `BirchUITextField` (`UITextField`) | `TextField` / `SecureField` (`.textFieldStyle(.plain)`) |
| **Multi-line peer** | Foundation `BasicTextField` | `<textarea>` (`HTMLTextAreaElement`) | `GtkScrolledWindow` + `GtkTextView` | `BirchUITextView` (`UITextView` + placeholder `UILabel`) | `TextField(..., axis: .vertical)` + `.lineLimit(min...max)` |
| **Native password mode** | `PasswordVisualTransformation` + `KeyboardType.Password` | `<input type="password">` | `gtk_entry_set_visibility(false)` | `secureTextEntry = true` | `SecureField` |
| **Native IME / autofill** | Android `InputMethodManager` / CMP IME | `inputMode`, `enterKeyHint`, `autoComplete`, `composition*` | `GtkIMContext` + `GTK_INPUT_PURPOSE_*` + hints | `UIKeyboardType`, `UIReturnKeyType`, `UITextContentType`, `markedTextRange` | `.keyboardType`, `.submitLabel`, `.textContentType` |
| **Accessibility** | `semantics { contentDescription; error }` | `aria-label`, `aria-invalid`, `disabled`, `readonly` | AT-SPI (`gtk_accessible_update_property`) | `accessibilityLabel`, `isAccessibilityElement`, `accessibilityValue` | `.accessibilityLabel`, `.accessibilityValue` |
| **Focus management** | `FocusRequester` + `Modifier.onFocusChanged` | `el.focus()`/`blur()` + `focus`/`blur` events | `gtk_widget_grab_focus` + `GtkEventControllerFocus` | `becomeFirstResponder` / `resignFirstResponder` | `@FocusState` + bridge request counter |

### 1. Android & Compose Multiplatform (`:birch-compose` & `:birch-android`)

- **Files:** `birch-compose/src/commonMain/kotlin/birch/compose/ComposeDirectRenderer.kt`, `birch-compose/src/commonMain/kotlin/birch/compose/Mapping.kt`, `birch-compose/src/commonMain/kotlin/birch/compose/ThemeBridge.kt`.
- **Implementation:**
  - Implement `ComposeDirectRenderer.TextField(...)` delegating directly to `androidx.compose.foundation.text.BasicTextField` (and `BasicSecureTextField` / `PasswordVisualTransformation` when `VisualTransformations.Password` is used).
  - Map `letterSpacing` inside `TextStyle.toComposeTextStyle()` in `Mapping.kt`.
  - Map `KeyboardType`, `KeyboardCapitalization`, `ImeAction`, `autoCorrect` to Compose `KeyboardOptions`, and `KeyboardActions` callbacks cleanly (remembering updated lambdas via `rememberUpdatedState` so closures never go stale).
  - Wrap `LocalTextSelectionColors` when `selectionColor != null` and pass `cursorBrush = SolidColor(cursorColor)`.
  - Wire `FocusRequester` + `Modifier.focusRequester(...)` + `Modifier.onFocusChanged { ... }` + `Modifier.semantics { contentDescription?.let { ... }; if (isError) error("") }`.
  - Extend `ThemeBridge.kt` (`toMaterialColorScheme` / `applyColorSchemeDefaults`) to propagate `BirchPresetThemes.Error` and `DefaultStyleKeys.TextField` / `OutlinedTextField` / `BasicTextField` styles cleanly between Birch and Material 3.

### 2. Web DOM (`:birch-web` — unified `js(IR)` & `wasmJs`)

- **Files:** `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt`, `birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt`, `birch-web/src/commonMain/kotlin/birch/web/WebDomPlatform.kt` (+ `.js.kt` / `.wasmJs.kt`).
- **Implementation (`DomTextFieldNode : BirchTextFieldNode()`):**
  - Manages `HTMLInputElement` when `singleLine = true` and `HTMLTextAreaElement` when `singleLine = false`, swapping cleanly inside its parent slot on dynamic `singleLine` toggles.
  - Applies `.birch-textfield-basic` CSS class by default to strip browser chrome (`appearance: none; border: none; outline: none; background: transparent; padding: 0; margin: 0; resize: none; font: inherit; color: inherit; width: 100%; min-width: 0;`), while forwarding `style` (`background`, `cornerRadius`, `border`, `caret-color`, `letter-spacing`, `opacity`, `TextStyle`) via `DomPeer`.
  - Maps `KeyboardOptions`:
    - `type`: `"password"` (when `VisualTransformations.Password` or `KeyboardType.Password`/`NumberPassword`), `"email"`, `"tel"`, `"url"`, `"search"`, `"text"` (use `type="text"` + `inputMode="decimal"`/`"numeric"` for `Number`/`Decimal` so browsers don't inject spinner arrows or break selection APIs).
    - `inputmode`: `"numeric"`, `"decimal"`, `"tel"`, `"url"`, `"email"`, `"search"`, `"text"`.
    - `enterkeyhint`: `"done"`, `"go"`, `"next"`, `"previous"`, `"search"`, `"send"`, `"enter"`.
    - `autocapitalize`, `autocomplete` (`username`, `current-password`, `new-password`, `email`, `tel`, `one-time-code`, `name`, `street-address`, `postal-code`, `cc-number`), `spellcheck`.
  - Maps `placeholder`, `disabled`, `readOnly`, `aria-invalid`, `aria-label`, `rows = minLines`.
  - Event listeners (`input`, `compositionstart`, `compositionend`, `keydown` for `Enter` → `onImeAction`, `focus`, `blur`, `select`): tracked in a helper and **detached in `onDeactivate()`**, **re-attached in `onReuse()`**, and **removed in `disposePeer()`** (`onRelease()`/`onRemoved()`).
  - Base stylesheet rules in `BirchWeb.kt`: `.birch-textfield-basic`, `caret-color`, `::placeholder` color variable, `::selection` highlight, `:disabled` state.

### 3. Desktop GTK4 (`:birch-gtk` & C bridge)

- **Files:** `birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge.h`, `birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge_impl.h`, `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt`, `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkCss.kt`.
- **C Bridge Additions (`birch_gtk_bridge.h` / `birch_gtk_bridge_impl.h`):**
  - Entry (`GtkEntry`): `birch_gtk_entry_new()`, `birch_gtk_entry_set_text`, `birch_gtk_entry_get_text`, `birch_gtk_entry_set_placeholder`, `birch_gtk_entry_set_visibility`, `birch_gtk_entry_set_editable`, `birch_gtk_entry_set_alignment`, `birch_gtk_entry_set_input_purpose`, `birch_gtk_entry_set_input_hints`, `birch_gtk_entry_set_position`, `birch_gtk_entry_select_region`, `birch_gtk_entry_on_changed`, `birch_gtk_entry_on_activate`.
  - Multi-line (`GtkTextView` inside `GtkScrolledWindow`): `birch_gtk_text_view_new()`, `birch_gtk_text_view_set_text`, `birch_gtk_text_view_get_text`, `birch_gtk_text_view_set_editable`, `birch_gtk_text_view_set_wrap_mode`, `birch_gtk_text_view_set_input_purpose`, `birch_gtk_text_view_set_input_hints`, `birch_gtk_text_view_on_changed`.
  - Focus & accessibility: `birch_gtk_widget_add_focus_controller` (`GtkEventControllerFocus` `enter`/`leave` signals) and `birch_gtk_widget_set_accessible_label`.
- **Kotlin Peer (`GtkTextFieldNode : BirchTextFieldNode()`):**
  - Uses `GtkEntry` when `singleLine = true` and `GtkScrolledWindow` wrapping `GtkTextView` when `singleLine = false` (toggling cleanly on `singleLine` changes while unref'ing the swapped widget).
  - Password toggle uses `gtk_entry_set_visibility(false)` in place — preserving focus, caret, and GObject identity.
  - Maps `KeyboardType` -> `GtkInputPurpose` (`GTK_INPUT_PURPOSE_NUMBER`, `DIGITS`, `PHONE`, `URL`, `EMAIL`, `PASSWORD`, `PIN`, `FREE_FORM`) and `KeyboardCapitalization` / `autoCorrect` / `spellCheck` -> `GtkInputHints` (`GTK_INPUT_HINT_UPPERCASE_CHARS`, `UPPERCASE_WORDS`, `UPPERCASE_SENTENCES`, `SPELLCHECK`, `NO_SPELLCHECK`).
  - CSS in `GtkCss.kt`: `.birch-textfield-basic` clears Adwaita's default `background`, `border`, `box-shadow`, `min-height`, and `outline` so `BasicTextField`, `TextField`, and `OutlinedTextField` look crisp and unstyled unless themed; `GtkStyleSheetManager` applies `caret-color`, `color`, `letter-spacing`, and `placeholder` color.
  - Lifecycle: disconnect GLib signals, remove `GtkEventControllerFocus`, dispose all `StableRef`s, and unref sunk widget handles idempotently in `disposePeer()` (`onRemoved()` / `onRelease()`), and suspend active focus/signals cleanly in `onDeactivate()`.

### 4. Apple iOS UIKit (`:birch-ios`)

- **Files:** `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt`.
- **Implementation (`UIKitTextFieldNode : BirchTextFieldNode(), UIKitPeer`):**
  - Single-line (`singleLine = true`): `BirchUITextField : UITextField` overriding `textRectForBounds`/`editingRectForBounds` to honor `PaddingElement` insets and setting `borderStyle = UITextBorderStyleNone`, `backgroundColor = UIColor.clearColor`.
  - Multi-line (`singleLine = false`): `BirchUITextView : UITextView` with internal placeholder `UILabel` (auto-hidden when `text.isNotEmpty()`), dynamic `scrollEnabled` toggled once rendered lines exceed `maxLines`, and `textContainerInset` synced to padding.
  - Maps `KeyboardType` -> `UIKeyboardType`, `ImeAction` -> `UIReturnKeyType`, `KeyboardCapitalization` -> `UITextAutocapitalizationType`, `autoCorrect` -> `UITextAutocorrectionType`, `spellCheck` -> `UITextSpellCheckingType`, `TextContentType` -> `UITextContentType`, `VisualTransformations.Password` -> `secureTextEntry = true` (updating font safely so UIKit doesn't drop custom fonts on toggle), `tintColor` (cursor & selection), `attributedPlaceholder`, `accessibilityLabel`.
  - **Memory-safe ObjC delegate:** A private `NSObject` delegate (`UITextFieldDelegateProtocol` & `UITextViewDelegateProtocol`) holds **`WeakReference<UIKitTextFieldNode>`** (never a strong back-reference) so Kotlin/Native GC reclaims unmounted nodes in 1 cycle. Checks `markedTextRange == null` before syncing edits/transforms, handles `UIControlEventEditingChanged` / `textViewDidChange`, and in `disposePeer()` / `onDeactivate()` sets `delegate = null`, removes target/actions, and calls `resignFirstResponder()` if active.

### 5. Apple iOS SwiftUI (`:birch-ios` & `birch-swiftui`)

- **Files:** `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUINode.kt`, `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIKitRenderer.kt`, `birch-swiftui/Sources/BirchSwiftUI.swift`.
- **Implementation:**
  - Add `SwiftUINode.KIND_TEXT_FIELD = 19` (`BirchKind.textField = 19` in Swift).
  - Add text-field properties to `SwiftUINode` & `BirchNodeModel`: `value`, `placeholder`, `placeholderArgb`, `cursorArgb`, `singleLine`, `minLines`, `maxLines`, `readOnly`, `isSecure`, `isError`, `keyboardType`, `capitalization`, `imeAction`, `autoCorrect`, `contentType`, `contentDescription`, `requestFocusVersion`, `clearFocusVersion`, plus Kotlin callbacks `textChangeHandler`, `focusChangeHandler`, `imeActionHandler` (`performTextChange`, `performFocusChange`, `performImeAction`).
  - `BirchTextFieldView` in `BirchSwiftUI.swift`:
    - Uses `SecureField(placeholder, text: binding)` when `model.isSecure && model.singleLine`, and `TextField(placeholder, text: binding, axis: model.singleLine ? .horizontal : .vertical)` (iOS 16+) otherwise.
    - Applies `.textFieldStyle(.plain)`, `.lineLimit(min...max)`, `.font(model.font)`, `.foregroundStyle(...)`, `.tint(...)`, `.multilineTextAlignment(...)`, `.keyboardType(...)`, `.submitLabel(...)`, `.textInputAutocapitalization(...)`, `.autocorrectionDisabled(...)`, `.textContentType(...)`, `.disabled(!model.enabled)`, `@FocusState`, `.onSubmit`, and `.accessibilityLabel`.
    - `readOnly` intercepts `Binding` writes (preventing user edits while keeping selection/copy active).
  - Cleanup: `SwiftUITextFieldPeer.disposePeer()` nulls all handlers and calls `bridge.didDispose(swift)` so `BirchSwiftUIBridge.models` never leaks pooled/unmounted fields.

---

## Phased Implementation & Verification Plan (`T0`–`T5`)

| Phase | Scope | Key Verification |
|---|---|---|
| **T0 — Core Contracts & `BasicTextField`** | Add `TextRange`, `TextFieldState`, `rememberTextFieldState`, `TextFieldBuffer`, `TextFieldFocusRequester`, `InputTransformation` / `InputTransformations`, `VisualTransformation` / `VisualTransformations`, `OffsetMapping`, `KeyboardOptions`, `KeyboardActions`, `TextContentType`, `TextFieldColors`, `TextFieldDefaults`, `TextStyle.letterSpacing`, `DefaultStyleKeys`, `BirchPresetThemes.Error` + defaults, `BirchTextFieldNode`, `WidgetFactory.textField()`, `BirchDirectRenderer.TextField`, `BasicTextField`, and `FlexLiteLayoutEngine` (or `:birch-layout-flex`) intrinsic measurement. | `:birch-core:jvmTest`, `:birch-core:linuxX64Test`, `:birch-core:jsBrowserTest`, `:birch-core:wasmJsBrowserTest`; update `RecordingWidgetFactory` in `birch-test/src/commonMain/kotlin/birch/test/RendererContractTest.kt` and add `TextFieldContractTest` (state sync, transformations, offset mapping, `InputTransformation` chaining, `minLines > maxLines` guards, `BirchTextFieldNode` dirty-batching). |
| **T1 — Layered `TextField` & `OutlinedTextField`** | Implement `TextField`, `OutlinedTextField` (both controlled and `TextFieldState` overloads), `TextFieldLabelPosition` (`Floating` / `Above`), all 7 slot compositions, click-to-focus forwarding, and error/disabled/focused color transitions cleanly over `BasicTextField`. | `:birch-core:jvmTest` verifying zero per-renderer duplication, slot presence/absence toggling (`label`, `placeholder`, `leadingIcon`, `trailingIcon`, `prefix`, `suffix`, `supportingText`), `isError` / `enabled` style resolution, and `LazyColumn` slot deactivation/reuse/eviction stability. |
| **T2 — `:birch-compose` & `:birch-web` Backends** | Implement `ComposeDirectRenderer.TextField` + `ThemeBridge` / `Mapping.kt` updates (`:birch-compose`, `:birch-android`); implement `DomTextFieldNode` + base `.birch-textfield*` CSS + IME/composition guards (`:birch-web` js & wasmJs). | `:birch-compose:jvmTest` (Compose UI focus, typing, `InputTransformation`, `VisualTransformation`, `TextField` & `OutlinedTextField` inside `BirchView` & nested `ComposeView`); `:birch-web:jsBrowserTest` & `:birch-web:wasmJsBrowserTest` (input echo suppression, `compositionstart`/`compositionend`, `singleLine` swap, `onDeactivate`/`onRemoved` listener cleanup). |
| **T3 — `:birch-gtk` Desktop Backend** | Add `GtkEntry` / `GtkTextView` / focus / accessible C bridge (`birch_gtk_bridge*.h`), `GtkTextFieldNode`, and `.birch-textfield-basic` CSS (`:birch-gtk`). | Run GTK4 headless tests under `xvfb-run` (`:birch-gtk:linuxX64Test`): GObject refcounts + `WeakReference` + `GC.collect()`, zero leaked `StableRef`s, focus/IME/password-visibility toggles, and `GtkEntry` <-> `GtkTextView` `singleLine` swaps. |
| **T4 — `:birch-ios` UIKit & `birch-swiftui` Backends** | Implement `UIKitTextFieldNode` (`UITextField`/`UITextView`, `WeakReference` delegate, `markedTextRange` IME guard) and `SwiftUINode.KIND_TEXT_FIELD` + `SwiftUITextFieldPeer` + `BirchTextFieldView` (`birch-swiftui/Sources/BirchSwiftUI.swift`). | On macOS host: `:birch-ios:iosSimulatorArm64Test` + `swift test` verifying UIKit delegate weak-ref GC collection, `secureTextEntry` toggles, `BirchSwiftUIBridge.models` cleanup on release, and `TextField`/`OutlinedTextField` snapshot sync. |
| **T5 — Samples, Screenshots & User Docs** | Add `TextFieldDemo` to `:samples:showcase:views` (bare `BasicTextField`, filled `TextField`, `OutlinedTextField`, password toggle, phone/currency formatting, validation errors, multiline notes); verify offscreen GTK4 screenshots, Android APKs, and Web JS/Wasm bundles; write user docs (`docs/core/text-fields.md`) and update [Built-in Widgets](../core/widgets.md) & [Renderers Overview](../renderers/overview.md). | Full CI test sweep (`jvmTest`, `linuxX64Test`, `jsBrowserTest`, `wasmJsBrowserTest`, macOS `iosSimulatorArm64Test`), sample builds + offscreen GTK4 screenshot inspection per `.agents/skills/pr-creation/SKILL.md`. |

---

## Verification & Leak-Prevention Strategy

Per `.agents/skills/compose-applier-native-testing/SKILL.md`, tests across `:birch-core`, `:birch-compose`, `:birch-web`, `:birch-gtk`, and `:birch-ios` must enforce all five mandatory invariants:

1. **Minimal Tree Mutation & Index Integrity (`commonTest`):**
   - Toggle `singleLine` repeatedly (`true` <-> `false`, 5+ cycles) on `DomTextFieldNode`, `GtkTextFieldNode`, and `UIKitTextFieldNode` while verifying child/parent invariants never drift.
   - Reorder `[A, B, C]` of `TextField` / `OutlinedTextField` rows in a `Column` and `LazyColumn` (with `key`) and assert native node order matches state without losing unaffected sibling peers.
   - Toggle `placeholder`, `leadingIcon`, `trailingIcon`, and `supportingText` dynamically in `TextField` / `OutlinedTextField` and verify child counts stay exact.
2. **Stale Lambda / Event Closure Prevention (`commonTest`):**
   - Capture changing state (`prefix = "v1"` -> `"v2"`) inside `onValueChange`, `onFocusChanged`, `KeyboardActions.onDone`, and `InputTransformation`. Recompose without recreating the node, trigger native events, and assert `"v2"` is observed every time.
3. **Extreme Input & Layout Boundary Fuzzing (`commonTest` + `linuxX64Test`):**
   - Fuzz `TextFieldState`, `InputTransformation`, `VisualTransformation.Mask`, and `FlexLiteLayoutEngine` against `""`, 50,000-character strings, emoji surrogate pairs / RTL / combining diacritics, `minLines = 1, maxLines = 1`, `0` / `Int.MAX_VALUE` constraints, and capped recomposition frame budgets (`ContractTestFrameClock(maxFrames = 16)`) — zero `IndexOutOfBoundsException`, `ArithmeticException`, or echo-loop frame exhaustion.
4. **Deterministic Disposal & `LazyColumn` Pool Lifecycle (`commonTest` + backend tests):**
   - Verify `BasicTextField`, `TextField`, and `OutlinedTextField` mounted inside `LazyColumn` slots detach focus, clear active listeners/signals in `onDeactivate()`, re-arm cleanly in `onReuse()`, and dispose idempotently in `onRelease()` / `onRemoved()` (`dispose()` called twice must never double-free).
5. **Kotlin/Native Memory, Refcount & GC Checks (`linuxX64Test` + `iosSimulatorArm64Test`):**
   - **GTK4:** Assert `g_object_ref_count` returns to `0` after unmounting `GtkTextFieldNode` (`GtkEntry` and `GtkScrolledWindow` + `GtkTextView`), `StableRef` active counter drops to `0`, and `WeakReference` + `GC.collect()` reclaims unmounted Kotlin peers.
   - **UIKit & SwiftUI:** Assert `WeakReference` + `GC.collect()` reclaims `UIKitTextFieldNode` even after delegate/event interaction, and `BirchSwiftUIBridge.models` count drops to `0` on release.

---

## Technical Risks & Open Decisions Before Phase T0

1. **Controlled `value`/`onValueChange` vs Async IME Latency:** Native toolkits fire edit events imperatively; if a host app updates `value` asynchronously or rejects an edit, immediate `isApplyingFromKotlin` echo suppression + `InputTransformation` synchronous filtering prevents flicker while keeping state authoritative.
2. **`VisualTransformation` on Single-Buffer Native Widgets:** Web `<input>`, GTK `GtkEntry`, UIKit `UITextField`, and SwiftUI `TextField` have only one native text buffer. Document whether custom `VisualTransformation` maps displayed text via `OffsetMapping` in `T0`/`T2` or whether `Mask`/`NumberFormat` initially targets `ComposeDirect` first and native single-buffer peers in a follow-up (while `Password` ships on all 5 renderers immediately).
3. **`OutlinedTextField` Notched Label on Non-Solid Surfaces:** Using a `Box` chip matching the surface fill for `TextFieldLabelPosition.Floating` works identically across all 5 backends with zero Skia clipping paths, while `TextFieldLabelPosition.Above` serves transparent/gradient/glass surfaces cleanly.
4. **Container Click-to-Focus (`TextField` / `OutlinedTextField`) Sequencing:** Full `Modifier.clickable` / `Modifier.focusable` (tracked in [Core Hardening Wave 2](roadmap.md#core-hardening--base-contracts-wave-2)) has not yet landed. Either implement `Modifier.Element` unsealing + `clickable`/`focusable`/`semantics` right before `T1`, or expose a narrow internal container tap-focus hook that migrates cleanly onto `Modifier.clickable` when Wave 2 lands.
5. **Password Visibility Toggle Across `SingleLine` & Caret Retention:** On SwiftUI (`SecureField` <-> `TextField`), swapping view types can drop focus/caret unless state is preserved in `BirchNodeModel` + `@FocusState` re-applied on toggle; on GTK4 (`gtk_entry_set_visibility`), Web (`input.type`), and UIKit (`secureTextEntry`), toggling visibility mutates the existing peer in-place without losing focus.

---

## Key Files & Symbols

- [Roadmap & Design Decisions](roadmap.md) — Roadmap prioritization (`P2.5`), `P1.5a` Raylib Removal, `P1.5b` Flex-Lite Layout Extraction, and Core Hardening Wave 2 (`Modifier.clickable` / `focusable` / `semantics`)
- [Raylib Removal Plan](raylib-removal.md) — Rationale and checklist explaining why `birch-raylib` is out of scope for `TextField`
- [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md) — Planned `:birch-layout-flex` move for `FlexLiteLayoutEngine`
- [Overlays & App Readiness](../core/overlays.md) — Precedent `Basic*` + slotted wrapper architecture (`Overlays.kt`) and app-readiness checklist
- `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` — Plain equality-guarded `BirchNode` + `ComposeNodeLifecycleCallback` (`onDeactivate` / `onReuse` / `onRelease`)
- `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` — Target for `BirchTextFieldNode`
- `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt` — Target for `WidgetFactory.textField()`
- `birch-core/src/commonMain/kotlin/birch/core/BirchDirectRenderer.kt` — Target for `BirchDirectRenderer.TextField(...)`
- `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` — Built-in widget composables & `componentStyle`
- `birch-core/src/commonMain/kotlin/birch/core/ui/Units.kt` — Target for `TextStyle.letterSpacing`
- `birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt` — Target for `DefaultStyleKeys` & `BirchPresetThemes.Error`
- `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` — `FlexLiteLayoutEngine` intrinsic sizing & `LayoutMeasurer.measureNativeOuter` (targeted for `:birch-layout-flex`)
- `birch-compose/src/commonMain/kotlin/birch/compose/ComposeDirectRenderer.kt` — Compose Foundation `BasicTextField` target
- `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` & `birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt` — Web `<input>`/`<textarea>` peer & `.birch-textfield*` CSS
- `birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge.h` & `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` — GTK4 `GtkEntry` / `GtkTextView` C bridge & Kotlin peer
- `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` — UIKit `UITextField` / `UITextView` peer & weak-ref delegate
- `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUINode.kt` & `birch-swiftui/Sources/BirchSwiftUI.swift` — SwiftUI `KIND_TEXT_FIELD` & `BirchTextFieldView`
- `birch-test/src/commonMain/kotlin/birch/test/RendererContractTest.kt` — Shared renderer contract verification suite
