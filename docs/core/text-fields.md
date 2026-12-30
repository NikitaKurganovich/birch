# Text Fields

Birch provides three widgets for editable text. Each uses the renderer's native editor.

| Widget | Use |
|---|---|
| `BasicTextField` | Bare editor with a string placeholder and optional `decorationBox` for custom chrome |
| `TextField` | Filled container with a bottom indicator and composable slots |
| `OutlinedTextField` | Bordered container with the same slots and a label on or above the outline |

Try the **Text fields** tab in the [Views showcase](../getting-started/running-samples.md#pure-birch-views-showcase-samplesshowcaseviews). Pass `--tab text_fields` to the GTK showcase executable to open it directly.

The snippets below go inside Birch composables. Import the text-field APIs and other widgets from `dev.babananick.birch.core.widgets`, styling types from `dev.babananick.birch.core.style` and `dev.babananick.birch.core.ui`, and `remember`, `mutableStateOf`, `getValue`, and `setValue` from `androidx.compose.runtime` where used.

## Controlled values and validation

Use `value` and `onValueChange` when the caller owns the string. Update `value` promptly to accept a user edit. Use `isError` and `supportingText` to surface validation feedback.

```kotlin
var email by remember { mutableStateOf("") }
val invalid = email.isNotEmpty() && '@' !in email

OutlinedTextField(
    value = email,
    onValueChange = { email = it },
    singleLine = true,
    label = { Text("Email") },
    contentDescription = "Email",
    placeholder = { Text("name@example.com") },
    isError = invalid,
    supportingText = { if (invalid) Text("Include an @ sign") },
    keyboardOptions = KeyboardOptions(
        keyboardType = KeyboardType.Email,
        contentType = TextContentType.EmailAddress,
        autoCorrect = false,
        spellCheck = false,
        imeAction = ImeAction.Done,
    ),
)
```

Keyboard options request a keyboard type, capitalization, correction, spell checking, autofill, and a return-key label where the platform supports them. The email example uses a content type as an autofill hint. Check the actual value when submitting a form. `readOnly = true` blocks user edits while keeping the field enabled. Use `enabled = false` for a disabled field.

## State, selection, and focus

Use `rememberTextFieldState()` to keep text, selection, and focus together. The initial text and selection apply when the state is created. Subsequent programmatic changes go through `state.edit { … }`, which updates text and selection together and bypasses input transformations. Helpers include `clearText()`, `selectAll()`, `requestFocus()`, and `clearFocus()`.

```kotlin
val search = rememberTextFieldState("Birch")

BasicTextField(
    state = search,
    singleLine = true,
    placeholder = "Search",
    contentDescription = "Search",
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { search.clearFocus() }),
)
Button(onClick = {
    search.edit { selection = TextRange(0, length) }
    search.requestFocus()
}) {
    Text("Select search text")
}
```

`TextRange` uses UTF-16 offsets into the stored text. Equal endpoints place the caret, and a range with `start > end` describes a backward selection. `state.isFocused` reports native focus. For controlled fields, pass a remembered `TextFieldFocusRequester()` and observe focus through `onFocusChanged`.

Attach submit behavior with `KeyboardActions`, for example `onSearch` or `onDone`. `onSubmit` is the fallback when a delivered action has no dedicated callback. `ImeAction.None` leaves return-key behavior to the platform.

## Styling and slots

Filled and outlined fields accept `label`, `placeholder`, `leadingIcon`, `trailingIcon`, `prefix`, `suffix`, and `supportingText` composables. The placeholder appears when the value is empty. Use `contentDescription` to name the editor for assistive technology. For a fully custom `BasicTextField`, call the supplied inner editor once in your `decorationBox`.

Use `textStyle` for the editor typography and `style` for paint and border overrides. For interaction-dependent colors, copy a palette from `TextFieldDefaults.colors()` or `TextFieldDefaults.outlinedColors()`. Set app-wide defaults with `DefaultStyleKeys.BasicTextField`, `DefaultStyleKeys.TextField`, and `DefaultStyleKeys.OutlinedTextField` in your [theme](../styling/themes-and-tokens.md).

## Phone numbers and amounts

An `InputTransformation` filters user edits before Birch commits them. Chain filters with `then`. A `VisualTransformation` formats the display while keeping stored text unchanged. Custom visual transformations supply an `OffsetMapping` to translate between display and stored selection offsets.

```kotlin
val phone = rememberTextFieldState()
TextField(
    state = phone,
    label = { Text("Phone") },
    contentDescription = "Phone",
    singleLine = true,
    keyboardOptions = KeyboardOptions(
        keyboardType = KeyboardType.Phone,
        contentType = TextContentType.PhoneNumber,
    ),
    inputTransformation = InputTransformations.digitsOnly() then InputTransformations.maxLength(10),
    visualTransformation = VisualTransformations.Mask("(###) ###-####"),
)

val amount = rememberTextFieldState()
OutlinedTextField(
    state = amount,
    label = { Text("Amount") },
    contentDescription = "Amount in US dollars",
    prefix = { Text("USD") },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    inputTransformation = InputTransformations.decimal(maxFractionDigits = 2),
    visualTransformation = VisualTransformations.NumberFormat(),
)
```

For example, `phone.text` holds `4155550123` while the field displays `(415) 555-0123`. The amount field displays `1,234.50` for a stored `1234.50`. For another decimal convention, configure the same decimal separator in both transformations and choose the grouping separator explicitly.

## Password visibility

Keep one state and toggle between `VisualTransformations.Password()` and `VisualTransformations.None`. Use `TextContentType.Password` to keep the autofill hint in both modes. Web, GTK, UIKit, and SwiftUI also enable secure mode for `KeyboardType.Password` or `KeyboardType.NumberPassword`, so leave the keyboard type at its default for this toggle.

```kotlin
val password = rememberTextFieldState()
var visible by remember { mutableStateOf(false) }

OutlinedTextField(
    state = password,
    label = { Text("Password") },
    contentDescription = "Password",
    singleLine = true,
    keyboardOptions = KeyboardOptions(
        contentType = TextContentType.Password,
        autoCorrect = false,
        spellCheck = false,
    ),
    visualTransformation = if (visible) {
        VisualTransformations.None
    } else {
        VisualTransformations.Password()
    },
    trailingIcon = {
        Button(onClick = { visible = !visible }) {
            Text(if (visible) "Hide" else "Show")
        }
    },
)
```

## Multiline fields

Fields are multiline by default. Use `singleLine = true` for single-line input. In multiline mode, `minLines` and `maxLines` size the visible editor. For a limit on stored text length, use an input transformation.

```kotlin
val notes = rememberTextFieldState()

OutlinedTextField(
    state = notes,
    label = { Text("Notes") },
    contentDescription = "Notes",
    labelPosition = TextFieldLabelPosition.Above,
    placeholder = { Text("Add a note") },
    minLines = 3,
    maxLines = 6,
    textStyle = TextStyle(fontSize = 16.dp),
    style = style { cornerRadius = 12.dp },
)
```

The default outlined label position (`Floating`) places a solid label chip over the outline. Use `Above` to keep the label separate from the border on transparent, gradient, or glass backgrounds.

## Renderer details

- **Web** uses an `<input>` or `<textarea>`. The browser's email input has no selection API, so programmatic selection and caret tracking are limited there.
- **Android** uses Compose Foundation. Compose and SwiftUI each use one correction setting and fall back to `spellCheck` when `autoCorrect` is unspecified. Compose disables correction for masked passwords.
- **GTK4** uses `GtkEntry` and a scrollable `GtkTextView`. Keyboard and spelling options are toolkit input hints.
- **UIKit** uses `UITextField` and `UITextView`. UIKit and SwiftUI share one tint for caret and selection, with cursor color taking precedence.
- **SwiftUI** uses `TextField`, `SecureField`, and a multiline `TextEditor` fallback on iOS 15. Direct selection binding requires a nonsecure field on iOS 18 or newer and Swift 6 or later.
- **Secure input** uses a single-line editor on Web, GTK, UIKit, and SwiftUI. The platform chooses the mask glyph on those renderers. Caret restoration on a visibility toggle depends on the editor's selection support.

See the [renderer comparison](../renderers/overview.md#feature-support-matrix) for the backend mapping.
