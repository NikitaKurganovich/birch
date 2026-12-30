package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Immutable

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

/**
 * Callbacks for platform IME actions. [onSubmit] handles actions without a dedicated callback,
 * including [ImeAction.Default]. [ImeAction.None] leaves the platform behavior in place.
 */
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

internal fun KeyboardActions.dispatch(action: ImeAction): Boolean {
    val handler = when (action) {
        ImeAction.Default -> null
        ImeAction.None -> return false
        ImeAction.Go -> onGo
        ImeAction.Search -> onSearch
        ImeAction.Send -> onSend
        ImeAction.Previous -> onPrevious
        ImeAction.Next -> onNext
        ImeAction.Done -> onDone
    } ?: onSubmit
    handler?.invoke()
    return handler != null
}
