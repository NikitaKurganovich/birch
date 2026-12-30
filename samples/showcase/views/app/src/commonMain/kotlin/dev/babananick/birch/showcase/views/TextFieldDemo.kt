package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.rememberPresetTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.BasicTextField
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformations
import dev.babananick.birch.core.widgets.KeyboardCapitalization
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextContentType
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.VisualTransformations
import dev.babananick.birch.core.widgets.rememberTextFieldState
import dev.babananick.birch.core.widgets.then

private val emailPattern = Regex("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+")
private val phoneInput = InputTransformations.digitsOnly() then InputTransformations.maxLength(10)
private val amountInput = InputTransformations.decimal(maxFractionDigits = 2) then
    InputTransformations.maxLength(12)

@Composable
internal fun TextFieldDemo() {
    val displayName = rememberTextFieldState("Ada Lovelace")
    var email by remember { mutableStateOf("ada@example") }
    val password = rememberTextFieldState("sample-pass")
    var showPassword by remember { mutableStateOf(false) }
    val phone = rememberTextFieldState("4155550132")
    val amount = rememberTextFieldState("1250.50")
    val notes = rememberTextFieldState("Leave the package at the front desk.")
    val emailHasError = !emailPattern.matches(email)

    ScrollableColumn(
        modifier = Modifier.grow(1f).padding(horizontal = 12.dp, vertical = 8.dp),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            arrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Display name", textStyle = TextStyle(fontSize = 13.dp, fontWeight = FontWeight.SemiBold))
            BasicTextField(
                state = displayName,
                singleLine = true,
                placeholder = "Enter your name",
                contentDescription = "Display name",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    contentType = TextContentType.Name,
                    imeAction = ImeAction.Next,
                ),
            )
        }

        TextField(
            value = email,
            onValueChange = { email = it },
            singleLine = true,
            label = { Text("Email address") },
            contentDescription = "Email address",
            isError = emailHasError,
            supportingText = {
                Text(
                    if (emailHasError) "Enter an email address such as ada@example.com."
                    else "Email format looks good.",
                )
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                contentType = TextContentType.EmailAddress,
                imeAction = ImeAction.Next,
            ),
        )

        OutlinedTextField(
            state = password,
            singleLine = true,
            label = { Text("Password") },
            contentDescription = "Password",
            visualTransformation = if (showPassword) VisualTransformations.None else VisualTransformations.Password(),
            trailingIcon = {
                val buttonColor = LocalBirchTheme.current.style(DefaultStyleKeys.Button)?.foreground
                    ?: rememberPresetTheme().style(DefaultStyleKeys.Button)?.foreground
                Button(onClick = { showPassword = !showPassword }) {
                    Text(
                        if (showPassword) "Hide password" else "Show password",
                        textStyle = TextStyle(fontSize = 12.dp, fontWeight = FontWeight.SemiBold, color = buttonColor),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                autoCorrect = false,
                spellCheck = false,
                contentType = TextContentType.Password,
                imeAction = ImeAction.Next,
            ),
        )

        OutlinedTextField(
            state = phone,
            singleLine = true,
            label = { Text("US phone number") },
            contentDescription = "US phone number",
            placeholder = { Text("(415) 555-0132") },
            inputTransformation = phoneInput,
            visualTransformation = VisualTransformations.Mask("(###) ###-####"),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                contentType = TextContentType.PhoneNumber,
                imeAction = ImeAction.Next,
            ),
        )

        OutlinedTextField(
            state = amount,
            singleLine = true,
            label = { Text("Amount (USD)") },
            contentDescription = "Amount in US dollars",
            prefix = { Text("$") },
            inputTransformation = amountInput,
            visualTransformation = VisualTransformations.NumberFormat(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Next,
            ),
        )

        TextField(
            state = notes,
            label = { Text("Delivery notes") },
            contentDescription = "Delivery notes",
            placeholder = { Text("Add delivery instructions") },
            minLines = 2,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}
