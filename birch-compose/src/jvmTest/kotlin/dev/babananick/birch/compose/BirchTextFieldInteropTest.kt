@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.babananick.birch.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange as ComposeTextRange
import androidx.compose.ui.unit.sp
import dev.babananick.birch.core.BirchContent
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformations
import dev.babananick.birch.core.widgets.KeyboardActions
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldState
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BirchTextFieldInteropTest {
    @Test
    fun filledFieldInBirchView() = exerciseStateField(outlined = false, nested = false)

    @Test
    fun outlinedFieldInBirchView() = exerciseStateField(outlined = true, nested = false)

    @Test
    fun filledFieldInNestedBirchView() = exerciseStateField(outlined = false, nested = true)

    @Test
    fun outlinedFieldInNestedBirchView() = exerciseStateField(outlined = true, nested = true)

    @Test
    fun rebindingFieldDoesNotReplayFocusCommands() = runComposeUiTest {
        var firstState by mutableStateOf(TextFieldState())
        val secondState = TextFieldState()
        setContent {
            MaterialTheme {
                BirchView {
                    Column {
                        TextField(state = firstState, contentDescription = "First editor")
                        TextField(state = secondState, contentDescription = "Second editor")
                    }
                }
            }
        }

        val first = onNodeWithContentDescription("First editor", useUnmergedTree = true)
        val second = onNodeWithContentDescription("Second editor", useUnmergedTree = true)
        runOnIdle { firstState.requestFocus() }
        first.assertIsFocused()
        runOnIdle { secondState.requestFocus() }
        second.assertIsFocused()

        runOnIdle { firstState = TextFieldState() }
        second.assertIsFocused()

        runOnIdle {
            firstState.requestFocus()
            firstState.clearFocus()
        }
        second.assertIsFocused()

        runOnIdle { firstState.requestFocus() }
        first.assertIsFocused()
        runOnIdle { firstState = TextFieldState() }
        first.assertIsFocused()
    }

    private fun exerciseStateField(outlined: Boolean, nested: Boolean) = runComposeUiTest {
        val state = TextFieldState()
        var showSlots by mutableStateOf(true)
        var mounted by mutableStateOf(true)
        var invalid by mutableStateOf(false)
        var iconClicks = 0
        val field: BirchContent = {
            if (mounted) {
                val label: BirchContent = { Text("Account number") }
                val icon: BirchContent = { Button(onClick = { iconClicks++ }) { Text("Info") } }
                val input = InputTransformations.digitsOnly()
                val visual = VisualTransformations.Prefix("#")
                if (outlined) {
                    OutlinedTextField(
                        state = state,
                        label = label.takeIf { showSlots },
                        trailingIcon = icon.takeIf { showSlots },
                        textStyle = TextStyle(letterSpacing = 2.dp),
                        singleLine = true,
                        inputTransformation = input,
                        visualTransformation = visual,
                        isError = invalid,
                        contentDescription = "Account editor",
                    )
                } else {
                    TextField(
                        state = state,
                        label = label.takeIf { showSlots },
                        trailingIcon = icon.takeIf { showSlots },
                        textStyle = TextStyle(letterSpacing = 2.dp),
                        singleLine = true,
                        inputTransformation = input,
                        visualTransformation = visual,
                        isError = invalid,
                        contentDescription = "Account editor",
                    )
                }
            }
        }

        setContent {
            MaterialTheme {
                BirchView(modifier = Modifier.fillMaxWidth()) {
                    if (nested) {
                        ComposeView {
                            BirchView(modifier = Modifier.fillMaxWidth(), content = field)
                        }
                    } else {
                        field()
                    }
                }
            }
        }

        val editor = onNodeWithContentDescription("Account editor", useUnmergedTree = true)
        val editors = onAllNodes(hasSetTextAction(), useUnmergedTree = true)
        editors.assertCountEquals(1)
        editor.assertIsNotFocused()
        editor.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))

        onNodeWithText("Info").performTouchInput { click() }
        runOnIdle { assertEquals(1, iconClicks) }
        editor.assertIsNotFocused()

        onNodeWithText("Account number").performTouchInput { click() }
        editor.assertIsFocused()
        runOnIdle { assertTrue(state.isFocused) }
        editor.performTextInput("1x23")
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("#123")))
        runOnIdle { assertEquals("123", state.text) }
        val layouts = mutableListOf<TextLayoutResult>()
        editor.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(2.sp, layouts.single().layoutInput.style.letterSpacing)

        editor.performTextInputSelection(ComposeTextRange(2, 3), relativeToOriginalText = false)
        runOnIdle { assertEquals(TextRange(1, 2), state.selection) }
        editor.performTextInput("4")
        runOnIdle { assertEquals("143", state.text) }

        runOnIdle {
            state.edit {
                replace(0, length, "975")
                selection = TextRange(1, 2)
            }
            invalid = true
        }
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("#975")))
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, ComposeTextRange(1, 2)))
        editor.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))

        repeat(5) {
            runOnIdle { showSlots = !showSlots }
            editors.assertCountEquals(1)
            editor.assertIsFocused()
        }

        runOnIdle { state.clearFocus() }
        editor.assertIsNotFocused()
        runOnIdle { assertFalse(state.isFocused) }

        runOnIdle { state.requestFocus() }
        editor.assertIsFocused()
        runOnIdle { mounted = false }
        editors.assertCountEquals(0)
        editor.assertDoesNotExist()
        runOnIdle { assertFalse(state.isFocused) }
    }

    @Test
    fun passwordEditorRejectsUnacceptedValueAndDispatchesLatestImeCallback() = runComposeUiTest {
        var acceptEdits by mutableStateOf(false)
        var value by mutableStateOf("abc")
        var generation by mutableStateOf(0)
        val proposals = mutableListOf<Pair<Int, String>>()
        val submissions = mutableListOf<Int>()

        setContent {
            BirchView(modifier = Modifier.fillMaxWidth()) {
                val currentGeneration = generation
                val accept = acceptEdits
                TextField(
                    value = value,
                    onValueChange = {
                        proposals += currentGeneration to it
                        if (accept) value = it
                    },
                    singleLine = true,
                    visualTransformation = VisualTransformations.Password('*'),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submissions += currentGeneration }),
                    contentDescription = "Password editor",
                )
            }
        }

        val editor = onNodeWithContentDescription("Password editor", useUnmergedTree = true)
        editor.performTouchInput { click() }
        editor.assertIsFocused()
        editor.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("***")))
        editor.performTextInputSelection(ComposeTextRange(3))
        editor.performTextInput("x")
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("***")))
        runOnIdle {
            assertEquals(listOf(0 to "abcx"), proposals)
            assertEquals("abc", value)
            generation = 1
            acceptEdits = true
        }

        editor.performTextInput("y")
        editor.performImeAction()
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("****")))
        runOnIdle {
            assertEquals("abcy", value)
            assertEquals(listOf(0 to "abcx", 1 to "abcy"), proposals)
            assertEquals(listOf(1), submissions)
        }
    }

    @Test
    fun materialFieldStylesAndErrorColorBridgeToBirch() {
        val error = Color(0xFFAA2643)
        val surface = Color(0xFFE1E2E3)
        val outline = Color(0xFF345678)
        val theme = lightColorScheme(error = error, surfaceVariant = surface, outline = outline).toBirchTheme()

        assertEquals(error.toBirchColor(), theme[BirchPresetThemes.Error])
        assertEquals(error, theme.toMaterialColorScheme(isDark = false).error)
        assertEquals(SolidColor(surface.toBirchColor()), theme.style(DefaultStyleKeys.TextField)?.background)
        assertEquals(outline.toBirchColor(), theme.style(DefaultStyleKeys.OutlinedTextField)?.borderColor)
    }
}
