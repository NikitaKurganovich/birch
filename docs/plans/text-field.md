# TextField Widget Plan (`BasicTextField`, `TextField` & `OutlinedTextField`)

> **T0–T5 implementation is in place.** The text field renderers cover ComposeDirect (including Android), Web DOM, GTK4, UIKit, and SwiftUI. T5 adds the Views showcase gallery, regression coverage, and the [Text Fields guide](../core/text-fields.md). Apple runtime and Xcode verification, including XCTest execution, are pending.
> **Priority P2** | **High complexity (IME and controlled-text synchronization across five backends)** | **Medium late-change risk (core node, input, and focus contracts)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

This plan specifies a **native-first, three-tier text-field system** in `:birch-core` backed by real platform text widgets across all **five** native UI renderers (`ComposeDirect` / Android, Web DOM, GTK4, iOS UIKit, and iOS SwiftUI):

1. **`BasicTextField`** — bare, unstyled native text-editing primitive (`BirchTextFieldNode`) with optional `decorationBox` and zero forced visual chrome.
2. **`TextField`** — regular/filled material-ergonomic field built purely on top of `BasicTextField` via `decorationBox`.
3. **`OutlinedTextField`** — outlined perimeter-border field built purely on top of `BasicTextField` via `decorationBox` with identical editing/slot parameters.

---

## Architecture Overview & Three-Tier Layering

Birch already uses the **bare primitive + styled/slotted wrapper** pattern for overlays (`BasicDialog`/`AlertDialog`, `BasicBottomSheet`/`BottomSheet`, `BasicPopup`/`Popup` in `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/Overlays.kt`). Applying the exact same layering to text fields avoids duplicating labels, icons, supporting text, error messages, and borders across five platform backends:

```mermaid
flowchart TD
    Tier23["Tier 3: OutlinedTextField &amp; Tier 2: TextField (@BirchComposable, core)<br/>• Pure Birch composition (Column, Row, Box, Text, StyleSpec, Colors)<br/>• Slots: label, placeholder, leadingIcon, trailingIcon, prefix, suffix, supportingText<br/>• States: unfocused / focused / disabled / isError<br/>• Wraps BasicTextField(decorationBox = ...) — ZERO per-renderer chrome!"]
    Tier1["Tier 1: BasicTextField (@BirchComposable, :birch-core)<br/>• Controlled (value, onValueChange) + state-holder (TextFieldState)<br/>• Bare unstyled native text peer — zero forced borders/backgrounds/margins<br/>• InputTransformation, VisualTransformation, KeyboardOptions, Actions<br/>• Emits BirchTextFieldNode (BirchApplier) or BirchDirectRenderer.TextField"]

    Tier23 -->|"delegates editing core"| Tier1
    Tier1 -->|"implemented per native backend"| BCompose["ComposeDirect<br/>Foundation BasicTextField"]
    Tier1 -->|"implemented per native backend"| BWeb["birch-web<br/>&lt;input&gt; / &lt;textarea&gt;"]
    Tier1 -->|"implemented per native backend"| BGtk["birch-gtk<br/>GtkEntry / GtkTextView"]
    Tier1 -->|"implemented per native backend"| BIos["birch-ios<br/>UITextField / UITextView"]
    Tier1 -->|"implemented per native backend"| BSwift["birch-swiftui<br/>TextField / SecureField"]
```

### Design Invariants

1. **Native widget under the hood on every supported backend:**
   - **Android / CMP (`ComposeDirectRenderer`):** `androidx.compose.foundation.text.BasicTextField` (on Android, resolves to `androidx.compose.*` and native Android `InputMethodManager` IME with zero Skiko dependency).
   - **Web (`birch-web`):** `<input>` (`HTMLInputElement`) for single-line or password fields and `<textarea>` (`HTMLTextAreaElement`) for multi-line, preserving native browser autofill, spellcheck, mobile virtual keyboards, selection handles, and accessibility.
   - **Desktop GTK4 (`birch-gtk`):** `GtkEntry` for single-line and password input, and `GtkScrolledWindow` + `GtkTextView` for multiline input. Both use the native GTK editor for IME and accessibility.
   - **iOS UIKit (`birch-ios`):** `UITextField` for single-line and `UITextView` for multi-line, preserving UIKit keyboard types, autocorrect, `UITextContentType` autofill, and VoiceOver.
   - **iOS SwiftUI (`birch-swiftui`):** SwiftUI `TextField` / `SecureField` with a `TextEditor` fallback for multiline input on iOS 15, preserving native SwiftUI focus (`@FocusState`) and dynamic type.
2. **Tier 1 stays bare:** `BasicTextField` strips native default borders, shadows, inner margins, and focus rings so `decorationBox` (including `TextField`, `OutlinedTextField`, and custom designs like search pills or inline editable titles) owns 100% of container chrome.
3. **Plain-field `BirchTextFieldNode` (post-PR #42 model):** Matches `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/Nodes.kt` and `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchNode.kt` — equality-guarded plain fields notifying `BirchApplier` (`insertBottomUp` + `onEndChanges()` batched sync), with **zero** `NodeProp` / `SnapshotState` overhead.
4. **Fail-fast SPI:** Both `WidgetFactory.textField()` and `BirchDirectRenderer.TextField(...)` default to throwing `UnsupportedOperationException` so unimplemented test or custom renderers fail loudly rather than silently dropping user inputs.

---

## Core API Contracts (`:birch-core`)

### 1. Tier 1: `BasicTextField`

Two primary overloads in `dev.babananick.birch.core.widgets`:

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
- **Click-to-focus on container chrome:** Renderers call `Modifier.requestTextFieldFocusOnTap()` on the decorated field container after its children have had the chance to consume the tap. The hook forwards unconsumed taps on padding, icons, and labels to the inner `BasicTextField` via `TextFieldFocusRequester`.
- **Current layout:** `StyleSpec` supports a uniform `10.dp` corner radius, so the filled field also rounds its bottom corners for now. `Floating` reserves `24.dp` for a single-line label. Use `Above` for taller labels.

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
- **`VisualTransformations.Password`** uses the native editor’s password capability on supported renderers. On UIKit and SwiftUI, native secure fields are always single-line, including when enabled by the `Password` or `NumberPassword` keyboard type.
- **Custom / `Mask` / `NumberFormat` transformations:**
  - On `ComposeDirectRenderer`, maps 1:1 to Compose Foundation's `VisualTransformation` + `OffsetMapping`.
  - On Web DOM, the control displays `transformed.text` and maps edit deltas and available selections back to the raw value through UTF-16 `OffsetMapping`. The browser provides no selection-range API for `<input type="email">`. Password fields use `<input type="password">` even when `singleLine` is omitted.
  - On GTK4, the editor displays transformed text and maps edits and selections back to the raw value through UTF-16 `OffsetMapping`. The peer converts GTK code-point offsets at the editor boundary. Password transformation and the `Password` and `NumberPassword` keyboard types always use a masked, single-line `GtkEntry`.
  - UIKit and SwiftUI share `AppleTextFieldEditor`, which maps displayed edits and available selections through UTF-16 `OffsetMapping`. SwiftUI uses a direct selection binding only for nonsecure fields on iOS 18+ with Swift 6 or later. Use `InputTransformation` for persisted formatting (e.g., uppercase codes, clamped decimals, stored hyphens).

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

1. **Typography addition (`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Units.kt`):**
   Add optional `public val letterSpacing: Dp = Dp.Unspecified` (with default value at the end of `TextStyle` constructor) and merge it in `TextStyle.merge(...)` so existing `TextStyle(...)` callers stay 100% source-compatible while text fields and labels gain tracking control.
2. **Colors & Defaults (`TextFieldColors`, `TextFieldDefaults`):**
   Mirror `OverlayDefaults` in `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/Overlays.kt` so text fields look coherent out of the box in both `DeviceTheme.Light` and `DeviceTheme.Dark`:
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
   - `ContentPadding = Padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)`
3. **Theme Keys (`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/style/Theme.kt`):**
   - Add to `DefaultStyleKeys`:
     - `BasicTextField = StyleKey("birch.basicTextField")`
     - `TextField = StyleKey("birch.textField")`
     - `OutlinedTextField = StyleKey("birch.outlinedTextField")`
   - Add `BirchPresetThemes.Error: TokenKey<Color> = tokenKey("error")` (`0xFFB3261Eu` Light, `0xFFF2B8B5u` Dark) and default `StyleSpec` entries for `BasicTextField`, `TextField`, and `OutlinedTextField` in `BirchPresetThemes.Light` and `BirchPresetThemes.Dark`.
   - Precedence stays identical to all other Birch widgets: `inline style / explicit TextFieldColors` > `BirchTheme.style(DefaultStyleKeys.*)` > `TextFieldDefaults(deviceTheme)` > renderer fallback.

### 7. Node Contract, Factory & Layout (`:birch-core` / `:birch-layout-flex`)

`BirchTextFieldNode` lives in `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/Nodes.kt` (package `dev.babananick.birch.core`) and follows the post-PR #42 plain equality-guarded field pattern:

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

- **`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt`:**
  ```kotlin
  public fun textField(): BirchTextFieldNode =
      throw UnsupportedOperationException(
          "${this::class.simpleName ?: "WidgetFactory"} does not support BirchTextFieldNode.",
      )
  ```
- **`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchDirectRenderer.kt`:**
  Add `@Composable @BirchComposable public fun TextField(...)` with default throwing `UnsupportedOperationException` (matching `Layout` rather than silent `{}`).
- **Layout sizing (`FlexLiteLayoutEngine` — see [Flex-Lite Layout Extraction](flex-layout-extraction.md), `P1.5`):**
  `dev.babananick.birch.layout.flex.FlexLiteLayoutEngine` in `:birch-layout-flex` will handle `BirchTextFieldNode` measurement via:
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

- **Files:** `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeDirectRenderer.kt`, `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/Mapping.kt`, `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ThemeBridge.kt`.
- **Implementation:**
  - Implement `ComposeDirectRenderer.TextField(...)` delegating directly to `androidx.compose.foundation.text.BasicTextField` (and `BasicSecureTextField` / `PasswordVisualTransformation` when `VisualTransformations.Password` is used).
  - Map `letterSpacing` inside `TextStyle.toComposeTextStyle()` in `Mapping.kt`.
  - Map `KeyboardType`, `KeyboardCapitalization`, `ImeAction`, `autoCorrect` to Compose `KeyboardOptions`, and `KeyboardActions` callbacks cleanly (remembering updated lambdas via `rememberUpdatedState` so closures never go stale).
  - Wrap `LocalTextSelectionColors` when `selectionColor != null` and pass `cursorBrush = SolidColor(cursorColor)`.
  - Wire `FocusRequester` + `Modifier.focusRequester(...)` + `Modifier.onFocusChanged { ... }` + `Modifier.semantics { contentDescription?.let { ... }; if (isError) error("") }`.
  - Extend `ThemeBridge.kt` (`toMaterialColorScheme` / `applyColorSchemeDefaults`) to propagate `BirchPresetThemes.Error` and `DefaultStyleKeys.TextField` / `OutlinedTextField` / `BasicTextField` styles cleanly between Birch and Material 3.

### 2. Web DOM (`:birch-web` — unified `js(IR)` & `wasmJs`)

- **Files:** `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomRenderer.kt`, `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/BirchWeb.kt`, `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/WebDomPlatform.kt` (+ `.js.kt` / `.wasmJs.kt`).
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

- The C bridge in `birch_gtk_bridge.h` and `birch_gtk_bridge_impl.h` provides native text, placeholder, editability, input purpose and hints, and accessibility label and invalid-state bindings. `birch_gtk_editor_get_selection` and `birch_gtk_editor_select_region` share selection handling across both editors.
- `birch_gtk_editor_connect` groups text changes, selection, activation, focus, preedit, and map callbacks in a signal bundle. `birch_gtk_editor_disconnect` releases the bundle, its focus controller, and the callback's `StableRef`. The peer disconnects on deactivation, reconnects on reuse, and releases native widgets on disposal.
- `GtkTextFieldNode.kt` uses `GtkEntry` for single-line and password fields, and `GtkScrolledWindow` with a `GtkTextView` for other multiline fields. It preserves native sibling order when switching editors and changes password visibility in place when the existing editor is a `GtkEntry`. The peer converts GTK code-point offsets to and from Birch UTF-16 offsets and defers reconciliation during preedit.
- `GtkCss.kt` resets native field chrome with `.birch-textfield-basic` and `.birch-textfield-editor`. Per-node CSS applies text, caret, selection, and placeholder styling. Multiline measurement uses Pango to count wrapped lines at the available content width and clamps that count to `minLines` and `maxLines`.
- `GtkNodes.kt` forwards taps on noninteractive parts of decorated fields to the editor through `requestTextFieldFocusOnTap()`. Interactive slots retain their own tap handling.

### 4. Apple iOS UIKit (`:birch-ios`)

- `UIKitTextFieldNode.kt` keeps a stable container around a borderless `BirchUITextField` for single-line and secure fields or a `BirchUITextView` for other multiline fields. The multiline peer provides a placeholder label, honors padding and line limits, and scrolls when content exceeds the available height.
- The peer maps keyboard options, return actions, autofill, and accessibility attributes to UIKit. Cursor and selection share `tintColor`, with cursor color taking precedence.
- The delegate holds a weak reference to the node. The peer defers text reconciliation while UIKit has marked text, disconnects callbacks and resigns first responder on deactivation or disposal, and reconnects on reuse. Pending focus requests can apply when the container enters a window.
- `AppleTextFieldEditor.kt` handles controlled-value reconciliation, input filtering, visual transformations, and UTF-16 selection mapping for both Apple peers. Secure mode leaves masking to the native widget and strips line breaks from edits.

### 5. Apple iOS SwiftUI (`:birch-ios` & `birch-swiftui`)

- `SwiftUITextFieldPeer` in `SwiftUIKitRenderer.kt` publishes editor snapshots and edit, selection, focus, and submit handlers through `SwiftUINode.KIND_TEXT_FIELD = 19`. Deactivation clears the handlers, reuse restores them, and disposal removes the bridge model.
- `BirchTextFieldView` in `birch-swiftui/Sources/BirchSwiftUI.swift` uses single-line `SecureField` for secure mode, axis-based `TextField` for nonsecure fields on iOS 16+, and a `TextEditor` with a line-limited measuring view for multiline input on iOS 15. Direct selection binding is available for nonsecure fields on iOS 18+ with Swift 6 or later.
- The companion applies keyboard, autofill, styling, and accessibility settings and guards binding writes for read-only and disabled fields. Cursor and selection share a tint with cursor color taking precedence. Autocorrection and spell checking share one flag, with explicit autocorrection taking precedence.
- `@FocusState` responds to focus requests and transfers focus when the editor changes. Decorated containers on both Apple renderers forward unconsumed taps to the field.

---

## Phased Implementation & Verification Plan (`T0`–`T5`)

| Phase | Scope | Key Verification |
|---|---|---|
| **T0 — Core Contracts & `BasicTextField` (implemented)** | Added `TextRange`, `TextFieldState`, `rememberTextFieldState`, `TextFieldBuffer`, `TextFieldFocusRequester`, `InputTransformation` / `InputTransformations`, `VisualTransformation` / `VisualTransformations`, `OffsetMapping`, `KeyboardOptions`, `KeyboardActions`, `TextContentType`, `TextFieldColors`, `TextFieldDefaults`, `TextStyle.letterSpacing`, `DefaultStyleKeys`, `BirchPresetThemes.Error` + defaults, `BirchTextFieldNode`, `WidgetFactory.textField()`, `BirchDirectRenderer.TextField`, `BasicTextField`, and intrinsic measurement in `:birch-layout-flex` for native desktop and JVM. | `:birch-core:jvmTest`, `:birch-core:linuxX64Test`, `:birch-core:jsBrowserTest`, `:birch-core:wasmJsBrowserTest`; `:birch-layout-flex:jvmTest` for solver sizing. `RecordingWidgetFactory` in `birch-core/src/commonTest/kotlin/dev/babananick/birch/core/TestSupport.kt` supports `TextFieldContractTest` (state sync, transformations, offset mapping, `InputTransformation` chaining, `minLines > maxLines` guards, `BirchTextFieldNode` dirty-batching) and `LazyTextFieldTest` (slot deactivation, reuse, and eviction). |
| **T1 — Layered `TextField` & `OutlinedTextField` (implemented)** | Added `TextField`, `OutlinedTextField` (both controlled and `TextFieldState` overloads), `TextFieldLabelPosition` (`Floating` / `Above`), all 7 slot compositions, the container tap-to-focus hook, and error/disabled/focused color transitions over `BasicTextField`. | `:birch-core:jvmTest` covers the shared direct renderer primitive, slot presence/absence toggling (`label`, `placeholder`, `leadingIcon`, `trailingIcon`, `prefix`, `suffix`, `supportingText`), `isError` / `enabled` style resolution, and `LazyColumn` slot deactivation/reuse/eviction. `LayeredTextFieldLayoutTest` in `:birch-layout-flex:jvmTest` covers minimum dimensions, indicator placement, and label and placeholder geometry in multiline fields. |
| **T2 — `:birch-compose` & `:birch-web` Backends (implemented)** | Added `ComposeDirectRenderer.TextField` via `ComposeTextField.kt`, plus `ThemeBridge` and `Mapping.kt` updates. Android shares the Compose renderer. Added `DomTextFieldNode`, `WebDomPlatform` bindings, and `.birch-textfield*` CSS. Both renderers support tap-to-focus on decorated fields. Controlled `BasicTextField` reconciles edits on the next apply. | `:birch-compose:jvmTest` for Compose UI focus, typing, transformations, and `BirchView` / `ComposeView` interop. `:birch-compose:compileAndroidMain` and `:birch-android:compileDebugKotlin` for Android compilation. `:birch-web:jsBrowserTest` and `:birch-web:wasmJsBrowserTest` for controlled reconciliation, composition, transformed edits, selection, focus, and listener lifecycle. |
| **T3 — `:birch-gtk` Desktop Backend (implemented)** | Added `GtkTextFieldNode`, native editor bindings and a grouped signal lifecycle, field CSS, Pango multiline measurement, and tap-to-focus for decorated fields. | `:birch-gtk:linuxX64Test` under `xvfb-run` covers controlled edits, simulated preedit, password visibility, Unicode selection, multiline sizing, editor swaps, native ownership, tap forwarding, and lazy reuse. |
| **T4 — `:birch-ios` UIKit & `birch-swiftui` Backends (implemented)** | Added UIKit and SwiftUI peers, their shared editor synchronization, and tap-to-focus for decorated fields. | Apple runtime and Xcode verification are pending. CI runs `:birch-ios:iosSimulatorArm64Test` and uses `:birch-ios:linkDebugFrameworkIosSimulatorArm64` before type-checking the Swift companion against `BirchKit`. Include `birch-swiftui/Tests/BirchTextFieldTests.swift` alongside `BirchSwiftUI.swift` in an iOS XCTest target linked to `BirchKit`. XCTest execution is pending and requires that Xcode target. |
| **T5 — Samples, Screenshots & User Docs (implemented)** | The Views showcase adds a localized Text fields tab with a bare `BasicTextField`, filled and outlined fields, email validation, a password visibility toggle, US phone masking, USD formatting, and multiline notes. GTK4 supports direct launch with `--tab text_fields`. See the [Text Fields guide](../core/text-fields.md), [Built-in Widgets](../core/widgets.md), and [Renderers Overview](../renderers/overview.md). | `ViewsResourcesDemoTest.viewsShowcaseTextFieldsEditTransformAndDisposeOnTabChange` exercises Japanese tab navigation, edits, validation and formatting, password toggle selection, multiline notes, and disposal. Run the JVM, Linux, JS, Wasm, and macOS iOS Simulator CI test jobs, plus the showcase tests, sample builds, and screenshot capture below. |

---

## Verification & Leak-Prevention Strategy

Run the Views showcase regression suite and build the Web JS/Wasm distributions, Android debug APK, and GTK4 executable.

```bash
./gradlew :samples:showcase:views:app:linuxX64Test \
  :samples:showcase:views:app:jsBrowserTest :samples:showcase:views:app:wasmJsBrowserTest
./gradlew :samples:showcase:views:app:jsBrowserDistribution \
  :samples:showcase:views:app:wasmJsBrowserDistribution \
  :samples:showcase:views:android:assembleDebug \
  :samples:showcase:views:gtk:linkDebugExecutableLinuxX64
```

The default Views screenshot opens Resources. To capture the Text fields tab offscreen on Linux, launch the GTK4 executable under Xvfb with the tab argument. This capture uses `xdotool` to find the window and ImageMagick to save it.

```bash
mkdir -p build/screenshots
GDK_BACKEND=x11 GSK_RENDERER=cairo xvfb-run -a -s "-screen 0 1280x900x24" bash -eu -c '
  samples/showcase/views/gtk/build/bin/linuxX64/debugExecutable/gtk.kexe --tab text_fields &
  showcase_pid=$!
  trap "kill $showcase_pid 2>/dev/null || true" EXIT
  window=$(timeout 15s xdotool search --sync --onlyvisible --name "^Birch Views Showcase")
  sleep 1
  import -window "$window" build/screenshots/views-gtk-text-fields.png
'
```

Inspect the captured gallery and run the renderer tests listed in T0–T4.

Run the GTK suite with `BIRCH_REQUIRE_GTK_DISPLAY=1 GDK_BACKEND=x11 GSK_RENDERER=cairo xvfb-run -a ./gradlew :birch-gtk:linuxX64Test`. Linux GTK tests default to `GTK_IM_MODULE=simple` when the caller leaves it unset. GTK’s built-in input method context prevents ambient plugins such as Fcitx5 from retaining extra `GtkTextView` references during exact ownership checks. The suite simulates IME composition by sending preedit through the GTK bridge.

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
   - **GTK4.** Verify retired editors and wrappers retain only the test guard reference, the active `StableRef` count returns to its baseline, and `WeakReference` and `GC.collect()` confirm that unmounted Kotlin peers are reclaimed.
   - **UIKit & SwiftUI.** Verify that `WeakReference` and `GC.collect()` confirm collection after UIKit delegate interaction. Check SwiftUI handler removal and bridge disposal in the Kotlin tests, and model deallocation in XCTest.

---

## Technical Risks & Open Decisions

1. **Controlled `value`/`onValueChange` vs Async IME Latency:** Native toolkits fire edit events imperatively; if a host app updates `value` asynchronously or rejects an edit, immediate `isApplyingFromKotlin` echo suppression + `InputTransformation` synchronous filtering prevents flicker while keeping state authoritative.
2. **`VisualTransformation` on Single-Buffer Native Widgets.** All five renderers support custom transformations, including `Mask` and `NumberFormat`. Apple peers use a shared editor to map displayed edits and available selections back to raw text.
3. **`OutlinedTextField` Notched Label on Non-Solid Surfaces:** Using a `Box` chip matching the surface fill for `TextFieldLabelPosition.Floating` works identically across all 5 backends with zero Skia clipping paths, while `TextFieldLabelPosition.Above` serves transparent/gradient/glass surfaces cleanly.
4. **Container Click-to-Focus (`TextField` / `OutlinedTextField`) Sequencing.** T1 exposes the field-specific `Modifier.requestTextFieldFocusOnTap()` hook. All five renderers handle it. General `Modifier.clickable`, `Modifier.focusable`, and `Modifier.semantics` are tracked in [Core Hardening Wave 2](roadmap.md#core-hardening-and-base-contracts-wave-2), the [Accessibility & Automated Testing Plan](accessibility-and-testing.md), and issues `#3`, `#5`, `#9`, and `#15`.
5. **Password Visibility Toggle Across `singleLine` & Caret Retention.** SwiftUI transfers focus through `@FocusState` when switching editors. Direct caret restoration is limited to nonsecure fields with selection binding. GTK4 updates an existing `GtkEntry` in place and switches editor types if the toggle changes whether the field needs a single-line peer. Web updates `input.type` in place for single-line fields. UIKit sets `secureTextEntry` on `UITextField` and swaps editors when multiline mode requires `UITextView`.

---

## Key Files & Symbols

- [Roadmap & Design Decisions](roadmap.md) — Roadmap prioritization (`P2`), `P1.5` Flex-Lite Layout Extraction, and Core Hardening Wave 2 (`Modifier.clickable` / `focusable` / `semantics`)
- [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md) — Implemented move of `FlexLiteLayoutEngine` to `:birch-layout-flex`
- [Overlays & App Readiness](../core/overlays.md) — Precedent `Basic*` + slotted wrapper architecture (`Overlays.kt`) and app-readiness checklist
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchNode.kt` — Plain equality-guarded `BirchNode` + `ComposeNodeLifecycleCallback` (`onDeactivate` / `onReuse` / `onRelease`)
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/Nodes.kt` — `BirchTextFieldNode`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt` — `WidgetFactory.textField()`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchDirectRenderer.kt` — `BirchDirectRenderer.TextField(...)`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/BasicTextField.kt` & `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/TextField.kt` — Native editing primitive and layered field composables
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Units.kt` — `TextStyle.letterSpacing`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/style/Theme.kt` — `DefaultStyleKeys` & `BirchPresetThemes.Error`
- `birch-layout-flex/src/commonMain/kotlin/dev/babananick/birch/layout/flex/FlexLiteLayout.kt` — `FlexLiteLayoutEngine` intrinsic sizing & `LayoutMeasurer.measureNativeOuter`
- `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeTextField.kt` — Compose Foundation `BasicTextField` adapter
- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomTextFieldNode.kt` & `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/BirchWeb.kt` — Web `<input>`/`<textarea>` peer & `.birch-textfield*` CSS
- `birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge.h` & `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkTextFieldNode.kt` — GTK4 `GtkEntry` / `GtkTextView` C bridge & Kotlin peer
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/UIKitTextFieldNode.kt` — UIKit `UITextField` / `UITextView` peer and weak-reference delegate
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/AppleTextFieldEditor.kt` — Shared Apple edit reconciliation and selection mapping
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUINode.kt` & `birch-swiftui/Sources/BirchSwiftUI.swift` — SwiftUI `KIND_TEXT_FIELD` & `BirchTextFieldView`
- `birch-core/src/commonTest/kotlin/dev/babananick/birch/core/TextFieldContractTest.kt` — Shared text field contract tests
