package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.BasicTextField
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.BoxScope
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Host
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformation
import dev.babananick.birch.core.widgets.requestTextFieldFocusOnTap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class RecordingHostNode : BirchHostNode() {
    var updatedCount = 0
    override fun onUpdated() {
        updatedCount++
    }
}

private open class RecordingDirectRenderer : BirchDirectRenderer {
    val calls = mutableListOf<String>()
    val renderedTexts = mutableListOf<String>()
    val hostSpecs = mutableListOf<Any?>()
    val containerModifiers = mutableListOf<Modifier>()

    @Composable
    @BirchComposable
    override fun Box(
        modifier: Modifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    ) {
        calls += "Box"
        containerModifiers += modifier
        BoxScope.Instance.content()
    }

    @Composable
    @BirchComposable
    override fun Column(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "Column"
        containerModifiers += modifier
        content()
    }

    @Composable
    @BirchComposable
    override fun Row(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "Row"
        content()
    }

    @Composable
    @BirchComposable
    override fun ScrollableColumn(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "ScrollableColumn"
        content()
    }

    @Composable
    @BirchComposable
    override fun LazyList(
        orientation: Orientation,
        modifier: Modifier,
        state: LazyListState,
        arrangement: Arrangement,
        alignment: Alignment,
        overscan: Int,
        estimatedItemSize: Dp,
        style: StyleSpec,
        itemProvider: LazyItemProvider,
    ) {
        calls += "LazyList:$orientation:${itemProvider.itemCount}"
        for (i in 0 until itemProvider.itemCount) {
            itemProvider.ItemContent(i)
        }
    }

    @Composable
    @BirchComposable
    override fun Text(
        text: String,
        modifier: Modifier,
        textStyle: TextStyle,
        style: StyleSpec,
    ) {
        calls += "Text"
        renderedTexts += text
    }

    @Composable
    @BirchComposable
    override fun Button(
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "Button"
        content()
    }

    @Composable
    @BirchComposable
    override fun Switch(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        calls += "Switch"
    }

    @Composable
    @BirchComposable
    override fun Checkbox(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        calls += "Checkbox"
    }

    @Composable
    @BirchComposable
    override fun RadioButton(
        selected: Boolean,
        onClick: (() -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        calls += "RadioButton"
    }

    @Composable
    @BirchComposable
    override fun Spacer(modifier: Modifier) {
        calls += "Spacer"
    }

    @Composable
    @BirchComposable
    override fun Host(
        modifier: Modifier,
        style: StyleSpec,
        spec: Any?,
    ) {
        calls += "Host"
        hostSpecs += spec
    }
}

class DirectRendererAndHostTest {

    private val clock = ManualFrameClock()
    private val factory = TestWidgetFactory()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val root = factory.root()
    private val composition = Composition(BirchApplier(root), recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
    }

    @AfterTest
    fun tearDown() {
        notifications.dispose()
        composition.dispose()
        recomposer.cancel()
        scope.cancel()
    }

    @Test
    fun widgetFactoryHostThrowsUnsupportedByDefault() {
        assertFailsWith<UnsupportedOperationException> {
            factory.host()
        }
    }


    @Test
    fun fieldSpisThrowUntilRendererOptsIn() {
        assertFailsWith<UnsupportedOperationException> { factory.textField() }
        val harness = RecompositionBudgetHarness(provideLocals = false)
        try {
            val direct = RecordingDirectRenderer()
            assertFailsWith<UnsupportedOperationException> {
                harness.setContent {
                    CompositionLocalProvider(LocalBirchDirectRenderer provides direct) {
                        BasicTextField("", {})
                    }
                }
            }
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun directFieldSharesEditingFocusAndDecorationContract() = runTest {
        verifyDirectField(FieldVariant.Basic)
    }

    @Test
    fun directFilledFieldUsesTheSameEditingPrimitiveAndForwardsContainerTaps() = runTest {
        verifyDirectField(FieldVariant.Filled)
    }

    @Test
    fun directOutlinedFieldUsesTheSameEditingPrimitiveAndForwardsContainerTaps() = runTest {
        verifyDirectField(FieldVariant.Outlined)
    }

    private enum class FieldVariant { Basic, Filled, Outlined }

    private fun verifyDirectField(variant: FieldVariant) {
        var modelValue by mutableStateOf("11")
        var transforms = 0
        val focusReports = mutableListOf<Boolean>()
        val harness = RecompositionBudgetHarness(provideLocals = false)
        lateinit var reportEdit: (String, TextRange) -> Unit
        lateinit var reportFocus: (Boolean) -> Unit
        var renderedValue = ""
        var renderedSelection = TextRange.Zero
        var foreground: Color? = null
        var focusRequests = 0
        val direct = object : RecordingDirectRenderer() {
            @Composable
            @BirchComposable
            override fun TextField(
                value: String,
                onValueChange: (String) -> Unit,
                modifier: Modifier,
                style: StyleSpec,
                enabled: Boolean,
                readOnly: Boolean,
                isError: Boolean,
                singleLine: Boolean,
                minLines: Int,
                maxLines: Int,
                textStyle: TextStyle,
                keyboardOptions: KeyboardOptions,
                onImeAction: (ImeAction) -> Boolean,
                inputTransformation: InputTransformation?,
                visualTransformation: VisualTransformation,
                placeholder: String?,
                placeholderColor: Color?,
                cursorColor: Color?,
                selectionColor: Color?,
                contentDescription: String?,
                selection: TextRange?,
                onSelectionChange: ((TextRange) -> Unit)?,
                onFocusChanged: (Boolean) -> Unit,
                requestFocusVersion: Int,
                clearFocusVersion: Int,
            ) {
                calls += "TextField"
                if (renderedValue != value) {
                    renderedValue = value
                    renderedSelection = TextRange(value.length)
                }
                foreground = style.foreground
                reportEdit = { proposedText, proposedSelection ->
                    if (enabled && !readOnly) {
                        val previousText = renderedValue
                        val previousSelection = renderedSelection
                        val (acceptedText, acceptedSelection) = TextFieldBuffer.prepareUserEdit(
                            previousText,
                            previousSelection,
                            proposedText,
                            proposedSelection,
                            inputTransformation,
                            singleLine,
                        )
                        renderedValue = acceptedText
                        renderedSelection = acceptedSelection
                        if (acceptedText != previousText) onValueChange(acceptedText)
                        if (acceptedSelection != previousSelection) onSelectionChange?.invoke(acceptedSelection)
                    }
                }
                reportFocus = onFocusChanged
                focusRequests = requestFocusVersion
                assertEquals(1, maxLines)
                assertEquals(foreground, textStyle.color)
            }
        }
        try {
            harness.setContent {
                CompositionLocalProvider(LocalBirchDirectRenderer provides direct) {
                    val changed: (String) -> Unit = {
                        assertEquals(it, renderedValue)
                        assertEquals(if (it == "11") TextRange(2) else TextRange(2, 1), renderedSelection)
                        modelValue = it
                    }
                    val focusChanged: (Boolean) -> Unit = { focusReports += it }
                    val transformation = InputTransformation {
                        transforms++
                        if (asCharSequence().toString() != "11") append("!")
                    }
                    val style = StyleSpec(foreground = Color.White)
                    when (variant) {
                        FieldVariant.Basic -> BasicTextField(
                            modelValue, changed, onFocusChanged = focusChanged, singleLine = true,
                            inputTransformation = transformation, style = style,
                            decorationBox = { inner -> Column { inner() } },
                        )
                        FieldVariant.Filled -> TextField(
                            modelValue, changed, onFocusChanged = focusChanged, singleLine = true,
                            inputTransformation = transformation, style = style,
                            label = { Text("Filled label") },
                        )
                        FieldVariant.Outlined -> OutlinedTextField(
                            modelValue, changed, onFocusChanged = focusChanged, singleLine = true,
                            inputTransformation = transformation, style = style,
                            label = { Text("Outlined label") },
                        )
                    }
                }
            }
            assertEquals(0, harness.root.childCount)
            assertEquals(1, direct.calls.count { it == "TextField" })
            when (variant) {
                FieldVariant.Basic -> assertEquals(listOf("Column", "TextField"), direct.calls)
                FieldVariant.Filled -> assertEquals(listOf("Filled label"), direct.renderedTexts)
                FieldVariant.Outlined -> assertEquals(listOf("Outlined label"), direct.renderedTexts)
            }
            assertEquals(Color.White, foreground)
            if (variant != FieldVariant.Basic) {
                assertEquals(0, focusRequests)
                assertTrue(direct.containerModifiers.any { it.requestTextFieldFocusOnTap() })
                harness.pumpFrames()
                assertEquals(1, focusRequests)
            }
            assertEquals("11", renderedValue)
            reportEdit("12\n3", TextRange(3, 1))
            assertEquals("123!", modelValue)
            assertEquals(1, transforms)
            reportEdit("11", TextRange(2))
            assertEquals("11", modelValue)
            assertEquals(2, transforms)
            reportEdit("12\n3", TextRange(3, 1))
            harness.pumpFrames()
            assertEquals("123!", renderedValue)
            assertEquals(TextRange(2, 1), renderedSelection)
            assertEquals(3, transforms)
            reportFocus(true)
            assertEquals(listOf(true), focusReports)
        } finally {
            harness.dispose()
        }
        assertEquals(listOf(true, false), focusReports)
    }

    @Test
    fun localBirchRootDefaultsToNullWithoutRootProvider() {
        val harness = RecompositionBudgetHarness(provideLocals = false)
        try {
            var observed: Any? = "unset"
            harness.setContent {
                observed = LocalBirchRoot.current
            }
            assertNull(observed, "LocalBirchRoot must default to null outside a root provider")
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun birchHostNodeTracksSpecWritesWithEqualityGuard() {
        val node = RecordingHostNode()
        assertNull(node.spec)
        assertEquals(0, node.updatedCount)

        node.spec = "payload-1"
        assertEquals("payload-1", node.spec)
        assertEquals(1, node.updatedCount)
        assertEquals(1, node.propertyUpdates)

        node.spec = "payload-1"
        assertEquals(1, node.updatedCount)

        node.spec = "payload-2"
        assertEquals(2, node.updatedCount)
        assertEquals(2, node.propertyUpdates)
    }

    @Test
    fun hostComposableEmitsBirchHostNodeWhenWidgetFactorySupportsHost() = runTest {
        val hostFactory = object : WidgetFactory by factory {
            override fun host(): BirchHostNode = RecordingHostNode()
        }
        var payload by mutableStateOf("first")
        composition.setContent {
            CompositionLocalProvider(LocalWidgetFactory provides hostFactory) {
                Host(spec = payload)
            }
        }
        val hostNode = root.childAt(0) as RecordingHostNode
        assertEquals("first", hostNode.spec)

        payload = "second"
        clock.sendFrame()
        assertEquals("second", hostNode.spec)
    }

    @Test
    fun directRendererInterceptsEveryWidgetWithoutWidgetFactory() {
        val direct = RecordingDirectRenderer()
        // The harness is created with provideLocals = false, so LocalWidgetFactory and
        // LocalBirchRoot are intentionally NOT provided: proves zero BirchNode allocation
        // or factory lookup occurs in direct mode.
        val harness = RecompositionBudgetHarness(provideLocals = false)
        try {
            harness.setContent {
                CompositionLocalProvider(LocalBirchDirectRenderer provides direct) {
                    Column {
                        Row {
                            Box {
                                Text("in-box")
                            }
                            Spacer(Modifier.size(8.dp, 8.dp))
                        }
                        ScrollableColumn {
                            Button(onClick = {}) {
                                Text("click")
                            }
                        }
                        LazyColumn {
                            items(2) { idx -> Text("v-$idx") }
                        }
                        LazyRow {
                            items(1) { idx -> Text("h-$idx") }
                        }
                        Host(spec = "native-island")
                        DevOverlay(visible = true)
                    }
                }
            }

            assertEquals(0, harness.root.childCount)
            assertTrue("Column" in direct.calls)
            assertTrue("Row" in direct.calls)
            assertTrue("Box" in direct.calls)
            assertTrue("Spacer" in direct.calls)
            assertTrue("ScrollableColumn" in direct.calls)
            assertTrue("Button" in direct.calls)
            assertTrue("LazyList:Vertical:2" in direct.calls)
            assertTrue("LazyList:Horizontal:1" in direct.calls)
            assertTrue("Host" in direct.calls)
            assertEquals(listOf<Any?>("native-island"), direct.hostSpecs)
            assertTrue("in-box" in direct.renderedTexts)
            assertTrue("v-1" in direct.renderedTexts)
            assertTrue("h-0" in direct.renderedTexts)
            assertTrue("Birch DevTools" in direct.renderedTexts)
        } finally {
            harness.dispose()
        }
    }
}
