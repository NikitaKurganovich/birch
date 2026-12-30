@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.babananick.birch.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height as composeHeight
import androidx.compose.foundation.layout.width as composeWidth
import androidx.compose.foundation.lazy.LazyColumn as ComposeLazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight as ComposeFontWeight
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp as composeDp
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchContent
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.rememberLazyListState
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.AlignElement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color as BirchColor
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.resolve
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.ui.width
import dev.babananick.birch.core.widgets.Box as BirchBox
import dev.babananick.birch.core.widgets.Button as BirchButton
import dev.babananick.birch.core.widgets.Column as BirchColumn
import dev.babananick.birch.core.widgets.Image as BirchImage
import dev.babananick.birch.core.widgets.Layout as BirchLayout
import dev.babananick.birch.core.widgets.Row as BirchRow
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text as BirchText
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.layout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val LocalCustomTag = compositionLocalOf { "default-tag" }

private class DummyRootNode : BirchRootNode()
private class DummyBoxNode : BirchBoxNode()
private class DummyColumnNode : BirchColumnNode()
private class DummyRowNode : BirchRowNode()
private class DummyScrollNode : BirchScrollNode()
private class DummyLazyListNode : BirchLazyListNode()
private class DummyTextNode : BirchTextNode()
private class DummyButtonNode : BirchButtonNode()
private class DummySwitchNode : BirchSwitchNode()
private class DummyCheckboxNode : BirchCheckboxNode()
private class DummyRadioButtonNode : BirchRadioButtonNode()
private class DummySpacerNode : BirchSpacerNode()

private class DummyWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = DummyRootNode()
    override fun box(): BirchBoxNode = DummyBoxNode()
    override fun column(): BirchColumnNode = DummyColumnNode()
    override fun row(): BirchRowNode = DummyRowNode()
    override fun scrollColumn(): BirchScrollNode = DummyScrollNode()
    override fun lazyList(): BirchLazyListNode = DummyLazyListNode()
    override fun text(): BirchTextNode = DummyTextNode()
    override fun button(): BirchButtonNode = DummyButtonNode()
    override fun switch(): BirchSwitchNode = DummySwitchNode()
    override fun checkbox(): BirchCheckboxNode = DummyCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = DummyRadioButtonNode()
    override fun spacer(): BirchSpacerNode = DummySpacerNode()
}

class BirchComposeInteropTest {

    @Test
    fun bidirectionalRecursiveNestingSharesReactiveState() = runComposeUiTest {
        var count by mutableStateOf(0)

        setContent {
            MaterialTheme {
                ComposeColumn {
                    MaterialText("Outer CMP count=$count")
                    BirchView(modifier = ComposeModifier.fillMaxWidth()) {
                        BirchColumn(
                            modifier = BirchModifier.padding(8.dp),
                            arrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BirchText("Birch L1 count=$count")
                            BirchButton(onClick = { count += 1 }) {
                                BirchText("Birch +1")
                            }
                            ComposeView {
                                ComposeColumn {
                                    MaterialText("Inner CMP L2 count=$count")
                                    BirchView(modifier = ComposeModifier.fillMaxWidth()) {
                                        BirchRow(arrangement = Arrangement.spacedBy(8.dp)) {
                                            BirchText("Birch L3 count=$count")
                                            BirchButton(onClick = { count += 10 }) {
                                                BirchText("Birch +10")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        onNodeWithText("Outer CMP count=0").assertIsDisplayed()
        onNodeWithText("Birch L1 count=0").assertIsDisplayed()
        onNodeWithText("Inner CMP L2 count=0").assertIsDisplayed()
        onNodeWithText("Birch L3 count=0").assertIsDisplayed()

        onNodeWithText("Birch +1").performClick()
        waitForIdle()
        onNodeWithText("Outer CMP count=1").assertIsDisplayed()
        onNodeWithText("Birch L3 count=1").assertIsDisplayed()

        onNodeWithText("Birch +10").performClick()
        waitForIdle()
        onNodeWithText("Outer CMP count=11").assertIsDisplayed()
        onNodeWithText("Inner CMP L2 count=11").assertIsDisplayed()
    }

    @Test
    fun subcomposeLayoutsInsideRowWithAlignmentFillDoNotCrash() = runComposeUiTest {
        setContent {
            MaterialTheme {
                BirchView(modifier = ComposeModifier.fillMaxWidth().composeHeight(240.composeDp)) {
                    BirchRow(
                        modifier = BirchModifier.grow(1f),
                        arrangement = Arrangement.spacedBy(8.dp),
                        alignment = Alignment.Fill,
                    ) {
                        BirchColumn(
                            modifier = BirchModifier.width(100.dp),
                            style = style { background = SolidColor(BirchColor(0xFFEEEEEEu)) },
                        ) {
                            BirchText("Sidebar")
                        }
                        ComposeView(modifier = BirchModifier.grow(1f).height(200.dp)) {
                            BoxWithConstraints(ComposeModifier.fillMaxSize()) {
                                ComposeLazyColumn(ComposeModifier.fillMaxSize()) {
                                    items(3) { idx ->
                                        MaterialText("Subcompose row $idx")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        onNodeWithText("Sidebar").assertIsDisplayed()
        onNodeWithText("Subcompose row 0").assertIsDisplayed()
        onNodeWithText("Subcompose row 2").assertIsDisplayed()
    }

    @Test
    fun birchViewInsideCmpLazyColumnWithGrowRootDoesNotCrash() = runComposeUiTest {
        setContent {
            MaterialTheme {
                ComposeLazyColumn(ComposeModifier.composeWidth(320.composeDp).composeHeight(300.composeDp)) {
                    items(5) { idx ->
                        BirchView(modifier = ComposeModifier.fillMaxWidth()) {
                            BirchColumn(
                                modifier = BirchModifier.padding(8.dp).grow(1f),
                                arrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                BirchText("Lazy Birch Card #$idx")
                            }
                        }
                    }
                }
            }
        }

        onNodeWithText("Lazy Birch Card #0").assertIsDisplayed()
        onNodeWithText("Lazy Birch Card #2").assertIsDisplayed()
    }

    @Test
    fun borderBoxSizingMatchesExplicitOuterDimensions() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Box(ComposeModifier.fillMaxSize()) {
                    BirchView(modifier = ComposeModifier.testTag("birch-box-target")) {
                        BirchBox(
                            modifier = BirchModifier.padding(16.dp).size(100.dp, 50.dp),
                            alignment = Alignment2D.Center,
                            style = style { background = SolidColor(BirchColor(0xFF3D5AFEu)) },
                        ) {
                            BirchText("Box")
                        }
                    }
                }
            }
        }

        onNodeWithTag("birch-box-target")
            .assertWidthIsEqualTo(100.composeDp)
            .assertHeightIsEqualTo(50.composeDp)
    }

    @Test
    fun directListSeedsPositionAndKeepsPublishingScrollAfterStateReplacement() = runComposeUiTest {
        val first = LazyListState(3, 2f)
        val second = LazyListState(8, 1f)
        var state by mutableStateOf(first)
        var mounted by mutableStateOf(true)
        setContent {
            MaterialTheme {
                if (mounted) {
                    BirchView(modifier = ComposeModifier.composeWidth(320.composeDp).composeHeight(180.composeDp)) {
                        LazyColumn(modifier = BirchModifier.grow(1f), state = state) {
                            items(100, key = { "row-$it" }) { index ->
                                BirchText("row $index", modifier = BirchModifier.height(40.dp))
                            }
                        }
                    }
                }
            }
        }
        onNodeWithText("row 3").assertIsDisplayed()
        runOnIdle {
            assertEquals(3, first.firstVisibleItemIndex)
            assertEquals(2f, first.firstVisibleItemScrollOffset)
            first.currentDriver()!!.scrollToItem(15, 4f)
        }
        runOnIdle {
            assertEquals(15, first.firstVisibleItemIndex)
            assertEquals(4f, first.firstVisibleItemScrollOffset)
            state = second
        }
        onNodeWithText("row 8").assertIsDisplayed()
        runOnIdle {
            assertNull(first.currentDriver())
            assertEquals(8, second.firstVisibleItemIndex)
            assertEquals(1f, second.firstVisibleItemScrollOffset)
            mounted = false
        }
        runOnIdle { assertNull(second.currentDriver()) }
    }

    @Test
    fun directRowRestoresSavedScrollAndReportsDpAfterDensityChanges() = runComposeUiTest {
        var state by mutableStateOf(LazyListState())
        runBlocking { state.scrollToItem(5, 4f) }
        var mounted by mutableStateOf(true)
        var density by mutableStateOf(1f)
        setContent {
            val holder = rememberSaveableStateHolder()
            if (mounted) holder.SaveableStateProvider("row") {
                CompositionLocalProvider(LocalDensity provides Density(density)) {
                    BirchView(modifier = ComposeModifier.testTag("row").composeWidth(240.composeDp).composeHeight(50.composeDp)) {
                        LazyRow(modifier = BirchModifier.height(50.dp), state = state) {
                            items(100) { index -> BirchText("item $index", modifier = BirchModifier.width(60.dp)) }
                        }
                    }
                }
            }
        }
        onNodeWithText("item 5").assertIsDisplayed()
        runOnIdle {
            assertEquals(5, state.firstVisibleItemIndex)
            assertEquals(4f, state.firstVisibleItemScrollOffset)
        }
        onNodeWithTag("row").performTouchInput { swipeLeft() }
        val scrolledTo = runOnIdle {
            assertTrue(state.firstVisibleItemIndex > 5)
            mounted = false
            state.firstVisibleItemIndex
        }
        runOnIdle {
            state = LazyListState()
            mounted = true
        }
        runOnIdle {
            assertEquals(scrolledTo, state.firstVisibleItemIndex)
            density = 2f
        }
        runOnIdle { state.currentDriver()!!.scrollToItem(20, 3f) }
        runOnIdle {
            assertEquals(20, state.firstVisibleItemIndex)
            assertEquals(3f, state.firstVisibleItemScrollOffset)
            assertEquals(60f, state.layoutInfo.visibleItemsInfo.first().size)
        }
    }

    @Test
    fun lazyColumnAndLazyRowDirectModeRenderAndScroll() = runComposeUiTest {
        setContent {
            MaterialTheme {
                BirchView(modifier = ComposeModifier.composeWidth(320.composeDp).composeHeight(320.composeDp)) {
                    val vState = rememberLazyListState()
                    BirchColumn(modifier = BirchModifier.grow(1f)) {
                        LazyRow(modifier = BirchModifier.height(44.dp)) {
                            items(5, key = { "chip-$it" }) { idx ->
                                BirchText("Chip-$idx")
                            }
                        }
                        LazyColumn(
                            modifier = BirchModifier.grow(1f),
                            state = vState,
                            estimatedItemSize = 32.dp,
                        ) {
                            items(50, key = { "v-$it" }) { idx ->
                                BirchText("VItem-$idx")
                            }
                        }
                    }
                }
            }
        }

        onNodeWithText("Chip-0").assertIsDisplayed()
        onNodeWithText("VItem-0").assertIsDisplayed()
    }

    @Test
    fun compositionLocalsBridgePreservesPlatformLocalsAndForwardsCustomLocals() = runComposeUiTest {
        var observedDensity: Density? = null
        var observedLayoutDirection: LayoutDirection? = null
        var observedTag: String? = null
        var observedThemeAccent: BirchColor? = null

        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2.5f, 1.25f),
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                BirchView(theme = BirchPresetThemes.Dark) {
                    ComposeView(locals = arrayOf(LocalCustomTag provides "bridged-ok")) {
                        observedDensity = LocalDensity.current
                        observedLayoutDirection = LocalLayoutDirection.current
                        observedTag = LocalCustomTag.current
                        observedThemeAccent = LocalBirchTheme.current[BirchPresetThemes.Accent]
                        MaterialText("Bridged")
                    }
                }
            }
        }

        onNodeWithText("Bridged").assertIsDisplayed()
        assertEquals(2.5f, observedDensity?.density)
        assertEquals(LayoutDirection.Rtl, observedLayoutDirection)
        assertEquals("bridged-ok", observedTag)
        assertEquals(BirchPresetThemes.Dark[BirchPresetThemes.Accent], observedThemeAccent)
    }

    @Test
    fun themeAndUnitBridgesRoundTripCorrectly() {
        val birchColor = BirchColor(0xFF3D5AFEu)
        val roundTrippedColor = birchColor.toComposeColor().toBirchColor()
        assertEquals(birchColor, roundTrippedColor)

        assertEquals(16.composeDp, 16.dp.toComposeDp())
        assertEquals(16.dp, 16.composeDp.toBirchDp())

        val materialScheme = BirchPresetThemes.Light.toMaterialColorScheme(isDark = false)
        assertEquals(BirchPresetThemes.Light[BirchPresetThemes.Accent].toComposeColor(), materialScheme.primary)
        assertEquals(BirchPresetThemes.Light[BirchPresetThemes.Surface].toComposeColor(), materialScheme.surface)

        val customScheme = darkColorScheme(
            primary = ComposeColor(0xFF123456),
            onPrimary = ComposeColor.White,
            surface = ComposeColor(0xFF111111),
            onSurface = ComposeColor(0xFFEEEEEE),
        )
        val derivedTheme = customScheme.toBirchTheme(radius = 10.composeDp)
        assertEquals(ComposeColor(0xFF123456).toBirchColor(), derivedTheme[BirchPresetThemes.Accent])
        assertEquals(10.dp, derivedTheme[BirchPresetThemes.Radius])
        assertEquals(
            ComposeColor(0xFF123456).toBirchColor(),
            (derivedTheme.style(DefaultStyleKeys.Button)?.background as? dev.babananick.birch.core.style.Paint.Solid)?.color,
        )
    }

    @Test
    fun linkedBirchCompositionDisposesCleanlyOnForget() = runComposeUiTest {
        var mounted by mutableStateOf(true)
        var textLabel by mutableStateOf("hello")
        var createdLinked: LinkedBirchComposition? = null

        setContent {
            val ctx = rememberCompositionContext()
            if (mounted) {
                val activeContent: @dev.babananick.birch.core.BirchComposable @androidx.compose.runtime.Composable () -> Unit = {
                    BirchColumn {
                        BirchText(textLabel)
                        Spacer(BirchModifier.size(10.dp, 10.dp))
                    }
                }
                val holder = androidx.compose.runtime.remember {
                    LinkedBirchComposition(
                        factory = DummyWidgetFactory(),
                        parentContext = ctx,
                        initialContent = activeContent,
                        initialDeviceTheme = DeviceTheme.Dark,
                    ).also {
                        createdLinked = it
                    }
                }
                SideEffect {
                    holder.update(activeContent, themeOverride = null, deviceTheme = DeviceTheme.Dark)
                }
            }
        }

        waitForIdle()
        val rootNode = createdLinked!!.rootNode
        assertEquals(1, rootNode.childCount)
        val col = rootNode.childAt(0) as BirchColumnNode
        assertEquals("hello", (col.childAt(0) as BirchTextNode).text)

        textLabel = "updated"
        waitForIdle()
        assertEquals("updated", (col.childAt(0) as BirchTextNode).text)

        mounted = false
        waitForIdle()
        assertEquals(0, rootNode.childCount)
        assertFalse(rootNode.children.isNotEmpty())
    }

    @Test
    fun devOverlayRendersDirectModeIndicatorsWhenLocalBirchRootIsNull() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            MaterialTheme {
                BirchView(modifier = ComposeModifier.composeWidth(320.composeDp).composeHeight(300.composeDp)) {
                    BirchColumn {
                        BirchText("Host UI")
                        DevOverlay(visible = true, pollMillis = 50L)
                    }
                }
            }
        }

        mainClock.advanceTimeBy(200)
        waitForIdle()

        onNodeWithText("Birch DevTools").assertIsDisplayed()
        onNodeWithText("prop/s     N/A (direct)").assertIsDisplayed()
        onNodeWithText("nodes      N/A (direct)").assertIsDisplayed()
    }

    @Test
    fun birchContentTypealiasRendersInsideBirchViewAndUpdatesReactively() = runComposeUiTest {
        var count by mutableStateOf(0)
        val slot: BirchContent = {
            BirchColumn {
                BirchText("Slot count=$count")
                BirchButton(onClick = { count++ }) {
                    BirchText("Bump")
                }
            }
        }

        setContent {
            MaterialTheme {
                BirchView(
                    modifier = ComposeModifier.fillMaxWidth(),
                    content = slot,
                )
            }
        }

        onNodeWithText("Slot count=0").assertIsDisplayed()
        onNodeWithText("Bump").performClick()
        waitForIdle()
        onNodeWithText("Slot count=1").assertIsDisplayed()
    }

    @Test
    fun birchViewDynamicMutationsStaleClosuresAndExtremeProps(): Unit = runComposeUiTest {
        var items by mutableStateOf(listOf("A", "B", "C", "D"))
        var showBranch by mutableStateOf(true)
        var counter by mutableStateOf(0)
        var observedClick = -1
        val hugeString = "C".repeat(10_500)

        setContent {
            MaterialTheme {
                BirchView(modifier = ComposeModifier.fillMaxWidth()) {
                    BirchColumn(
                        modifier = BirchModifier.padding((-8).dp),
                        arrangement = Arrangement.spacedBy(Dp(Float.NaN)),
                    ) {
                        for (item in items) {
                            key(item) {
                                BirchText(item)
                            }
                        }
                        BirchButton(onClick = { observedClick = counter }) {
                            BirchText("Action $counter")
                        }
                        if (showBranch) {
                            BirchText("Branch A")
                        } else {
                            BirchRow {
                                BirchText("Branch B")
                            }
                        }
                        BirchText(hugeString, modifier = BirchModifier.size(200.dp, 24.dp))
                    }
                }
            }
        }

        items = listOf("D", "B", "A", "C")
        waitForIdle()
        onNodeWithText("D").assertIsDisplayed()

        items = listOf("D", "B", "X", "A", "C")
        waitForIdle()
        onNodeWithText("X").assertIsDisplayed()

        items = listOf("B", "A")
        waitForIdle()
        onNodeWithText("B").assertIsDisplayed()
        onNodeWithText("A").assertIsDisplayed()

        repeat(6) {
            showBranch = !showBranch
            waitForIdle()
        }
        onNodeWithText("Branch A").assertIsDisplayed()

        counter = 1
        waitForIdle()
        counter = 2
        waitForIdle()
        onNodeWithText("Action 2").performClick()
        waitForIdle()
        assertEquals(2, observedClick)
    }

    @Test
    fun linkedBirchCompositionDisposesSubtreesBottomUpAndIsIdempotent(): Unit = runComposeUiTest {
        val disposalOrder = mutableListOf<String>()
        val disposeCounts = mutableMapOf<String, Int>()
        fun recordDispose(tag: String) {
            disposalOrder += tag
            disposeCounts[tag] = (disposeCounts[tag] ?: 0) + 1
        }

        val trackingFactory = object : WidgetFactory {
            override fun root(): BirchRootNode = DummyRootNode()
            override fun box(): BirchBoxNode = DummyBoxNode()
            override fun column(): BirchColumnNode = object : BirchColumnNode() {
                override fun onRemoved() {
                    recordDispose("column")
                    super.onRemoved()
                }
            }
            override fun row(): BirchRowNode = object : BirchRowNode() {
                override fun onRemoved() {
                    recordDispose("row")
                    super.onRemoved()
                }
            }
            override fun scrollColumn(): BirchScrollNode = DummyScrollNode()
            override fun lazyList(): BirchLazyListNode = DummyLazyListNode()
            override fun text(): BirchTextNode = object : BirchTextNode() {
                override fun onRemoved() {
                    recordDispose("text")
                    super.onRemoved()
                }
            }
            override fun button(): BirchButtonNode = object : BirchButtonNode() {
                override fun onRemoved() {
                    recordDispose("button")
                    super.onRemoved()
                }
            }
            override fun switch(): BirchSwitchNode = DummySwitchNode()
            override fun checkbox(): BirchCheckboxNode = DummyCheckboxNode()
            override fun radioButton(): BirchRadioButtonNode = DummyRadioButtonNode()
            override fun spacer(): BirchSpacerNode = DummySpacerNode()
        }

        var linkedRef: LinkedBirchComposition? = null
        var count by mutableStateOf(0)
        var clicked = -1

        setContent {
            val parentContext = rememberCompositionContext()
            val activeContent: @dev.babananick.birch.core.BirchComposable @androidx.compose.runtime.Composable () -> Unit = {
                BirchColumn {
                    BirchRow {
                        BirchButton(onClick = { clicked = count }) {
                            BirchText("Linked $count")
                        }
                    }
                }
            }
            val linked = androidx.compose.runtime.remember {
                LinkedBirchComposition(
                    factory = trackingFactory,
                    parentContext = parentContext,
                    initialContent = activeContent,
                )
            }
            SideEffect {
                linked.update(activeContent, themeOverride = null, deviceTheme = DeviceTheme.Light)
            }
            androidx.compose.runtime.DisposableEffect(linked) {
                linked.ensureStarted()
                linkedRef = linked
                onDispose { linked.dispose() }
            }
        }

        waitForIdle()
        count = 1
        waitForIdle()
        count = 2
        waitForIdle()

        val linked = linkedRef!!
        val col = linked.rootNode.childAt(0)
        val row = col.childAt(0)
        val btn = row.childAt(0) as BirchButtonNode
        btn.onClick()
        assertEquals(2, clicked)

        linked.dispose()
        // Double dispose must stay idempotent and leave rootNode empty.
        linked.dispose()

        assertEquals(listOf("text", "button", "row", "column"), disposalOrder)
        assertEquals(1, disposeCounts["text"])
        assertEquals(1, disposeCounts["button"])
        assertEquals(1, disposeCounts["row"])
        assertEquals(1, disposeCounts["column"])
        assertEquals(0, linked.rootNode.childCount)
    }

    @Test
    fun childLayoutDataUsesLastGrowAndAlignment() {
        val data = BirchModifier
            .grow(1f)
            .grow(3f)
            .then(AlignElement(Alignment2D.TopStart))
            .then(AlignElement(Alignment2D.BottomEnd))
            .resolve().toChildLayoutData()

        assertEquals(3f, data.growWeight)
        assertEquals(Alignment2D.BottomEnd, data.boxAlign)
    }

    @Test
    fun contentPaddingResolvesLogicalAndPhysicalEdgesInBothDirections() {
        val logicalModifier = BirchModifier.padding(start = 2.dp, top = 3.dp, end = 5.dp, bottom = 7.dp)
        val logical = assertNotNull(logicalModifier.resolve().contentPaddingOrNull())
        val physical = assertNotNull(
            BirchModifier.absolutePadding(left = 11.dp, top = 13.dp, right = 17.dp, bottom = 19.dp)
                .resolve().contentPaddingOrNull(),
        )
        val combined = assertNotNull(
            logicalModifier.absolutePadding(left = 11.dp, top = 13.dp, right = 17.dp, bottom = 19.dp)
                .resolve().contentPaddingOrNull(),
        )

        assertEquals(2.composeDp, logical.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(5.composeDp, logical.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(5.composeDp, logical.calculateLeftPadding(LayoutDirection.Rtl))
        assertEquals(2.composeDp, logical.calculateRightPadding(LayoutDirection.Rtl))

        for (direction in LayoutDirection.entries) {
            assertEquals(11.composeDp, physical.calculateLeftPadding(direction))
            assertEquals(17.composeDp, physical.calculateRightPadding(direction))
        }

        assertEquals(13.composeDp, combined.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(22.composeDp, combined.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(16.composeDp, combined.calculateLeftPadding(LayoutDirection.Rtl))
        assertEquals(19.composeDp, combined.calculateRightPadding(LayoutDirection.Rtl))
        assertEquals(16.composeDp, combined.calculateTopPadding())
        assertEquals(26.composeDp, combined.calculateBottomPadding())
    }

    @Test
    fun extremeSpacedByAndLargePaddingDoNotOverflowLayout(): Unit = runComposeUiTest {
        val padded = BirchModifier
            .padding(Float.MAX_VALUE.dp)
            .padding(Float.MAX_VALUE.dp)
            .absolutePadding(
                left = Float.MAX_VALUE.dp,
                top = Float.MAX_VALUE.dp,
                right = Float.MAX_VALUE.dp,
                bottom = Float.MAX_VALUE.dp,
            )
            .resolve().contentPaddingOrNull()!!
        assertEquals(Float.MAX_VALUE.composeDp, padded.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(Float.MAX_VALUE.composeDp, padded.calculateTopPadding())
        assertEquals(Float.MAX_VALUE.composeDp, padded.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(Float.MAX_VALUE.composeDp, padded.calculateBottomPadding())

        setContent {
            MaterialTheme {
                BirchView(
                    modifier = ComposeModifier
                        .composeWidth(200.composeDp)
                        .composeHeight(120.composeDp)
                        .testTag("extreme-spaced-col"),
                ) {
                    BirchColumn(arrangement = Arrangement.spacedBy(Int.MAX_VALUE.dp)) {
                        BirchText("First")
                        BirchText("Second")
                        BirchText("Third")
                    }
                }
            }
        }

        // SpacedBy(Int.MAX_VALUE.dp) across 3 items overflows 32-bit Int if multiplied/subtracted
        // directly (wrapping negative to -2 and leaving bogus space); saturating Long math leaves
        // 0 remaining main space while preserving the container's bounded dimensions without crashing.
        onNodeWithText("First").assertExists()
        onNodeWithTag("extreme-spaced-col")
            .assertWidthIsEqualTo(200.composeDp)
            .assertHeightIsEqualTo(120.composeDp)
    }

    @Test
    fun linkedBirchCompositionOnAbandonedDisposesRootEvenWhenNeverStarted() = runComposeUiTest {
        var rootRemovedCalls = 0
        val trackingFactory = object : WidgetFactory {
            private val delegate = DummyWidgetFactory()
            override fun root(): BirchRootNode = object : BirchRootNode() {
                override fun onRemoved() {
                    rootRemovedCalls++
                    super.onRemoved()
                }
            }
            override fun box() = delegate.box()
            override fun column() = delegate.column()
            override fun row() = delegate.row()
            override fun scrollColumn() = delegate.scrollColumn()
            override fun lazyList() = delegate.lazyList()
            override fun text() = delegate.text()
            override fun button() = delegate.button()
            override fun switch() = delegate.switch()
            override fun checkbox() = delegate.checkbox()
            override fun radioButton() = delegate.radioButton()
            override fun spacer() = delegate.spacer()
        }

        lateinit var linked: LinkedBirchComposition
        setContent {
            val parentContext = rememberCompositionContext()
            linked = LinkedBirchComposition(trackingFactory, parentContext)
        }
        waitForIdle()
        linked.onAbandoned()
        linked.dispose()
        assertEquals(1, rootRemovedCalls)
    }

    @Test
    fun customLayoutUnderNonUnitDensityUsesDpDoesNotDoublePadAndHandlesExtremeConstraints() = runComposeUiTest {
        var observedMaxWidthDp = -1f
        var observedMaxHeightDp = -1f
        val policy = LayoutPolicy { measurables, constraints ->
            observedMaxWidthDp = constraints.maxWidth
            observedMaxHeightDp = constraints.maxHeight
            // Calling measure() twice on the same measurable must not crash Compose.
            val ps = measurables.map { m ->
                m.measure(constraints)
                m.measure(constraints)
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                ps.forEach { it.place(0f, 0f) }
            }
        }

        setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f)) {
                BirchView(
                    modifier = ComposeModifier
                        .composeWidth(100.composeDp)
                        .composeHeight(100.composeDp),
                ) {
                    BirchLayout(
                        modifier = BirchModifier.size(100.dp, 100.dp).padding(10.dp),
                        measurePolicy = policy,
                    ) {
                        BirchBox(modifier = BirchModifier.size(20.dp, 20.dp)) {
                            BirchText("Cell")
                        }
                    }
                }
            }
        }

        waitForIdle()
        // 100.dp with 10.dp padding applied ONCE -> 80f dp content box (not 240px and not double-padded 60f).
        assertEquals(80f, observedMaxWidthDp)
        assertEquals(80f, observedMaxHeightDp)
        onNodeWithText("Cell").assertLeftPositionInRootIsEqualTo(10.composeDp)
        onNodeWithText("Cell").assertTopPositionInRootIsEqualTo(10.composeDp)

        // Extreme / NaN / min>max LayoutConstraints conversion must not throw.
        val density3 = Density(3f)
        val huge = LayoutConstraints(minWidth = 50f, maxWidth = Float.MAX_VALUE, minHeight = 0f, maxHeight = Float.POSITIVE_INFINITY)
        val cHuge: Constraints = huge.toCompose(density3)
        assertTrue(cHuge.maxWidth > 0)
        assertEquals(Constraints.Infinity, cHuge.maxHeight)

        val nan = LayoutConstraints(minWidth = Float.NaN, maxWidth = Float.NaN, minHeight = -5f, maxHeight = -1f)
        val cNan = nan.toCompose(density3)
        assertEquals(0, cNan.minWidth)
        assertEquals(0, cNan.maxWidth)
    }

    @Test
    fun composeDirectImageRethrowsCancellationException() = runComposeUiTest {
        var show by mutableStateOf(true)
        var cancelledInEngine = false
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val engine = ImageNetworkEngine { _, _ ->
            try {
                started.complete(Unit)
                kotlinx.coroutines.awaitCancellation()
            } catch (ce: CancellationException) {
                cancelledInEngine = true
                throw ce
            }
        }
        setContent {
            BirchView {
                if (show) {
                    BirchImage(
                        source = ImageSource.Remote("https://example.com/a.png"),
                        modifier = BirchModifier.size(40.dp, 40.dp),
                        networkEngine = engine,
                    )
                }
            }
        }
        waitForIdle()
        assertTrue(started.isCompleted)
        show = false
        waitForIdle()
        assertTrue(cancelledInEngine)
    }

    @Test
    fun birchViewPreservesOuterLocalDeviceLocale() = runComposeUiTest {
        val customLocale = dev.babananick.birch.core.style.DeviceLocale(listOf("fr-FR"))
        var observedLocale: dev.babananick.birch.core.style.DeviceLocale? = null
        setContent {
            CompositionLocalProvider(dev.babananick.birch.core.style.LocalDeviceLocale provides customLocale) {
                BirchView {
                    observedLocale = dev.babananick.birch.core.style.LocalDeviceLocale.current
                }
            }
        }
        waitForIdle()
        assertEquals(customLocale, observedLocale)
    }

    @Test
    fun composeDirectRendererMergesStyleTextStyle() = runComposeUiTest {
        val smallTheme = dev.babananick.birch.core.style.birchTheme {
            style(dev.babananick.birch.core.style.DefaultStyleKeys.Text) {
                textStyle = dev.babananick.birch.core.ui.TextStyle(fontSize = 10.dp)
            }
        }
        val largeTheme = dev.babananick.birch.core.style.birchTheme {
            style(dev.babananick.birch.core.style.DefaultStyleKeys.Text) {
                textStyle = dev.babananick.birch.core.ui.TextStyle(fontSize = 40.dp)
            }
        }
        setContent {
            androidx.compose.foundation.layout.Column {
                BirchView(theme = smallTheme) {
                    BirchText(text = "SmallText")
                }
                BirchView(theme = largeTheme) {
                    BirchText(text = "LargeText")
                }
            }
        }
        waitForIdle()
        val smallHeight = onNodeWithText("SmallText").getUnclippedBoundsInRoot().run { bottom - top }
        val largeHeight = onNodeWithText("LargeText").getUnclippedBoundsInRoot().run { bottom - top }
        assertTrue(
            largeHeight > smallHeight * 2f,
            "Expected style.textStyle fontSize=40dp ($largeHeight) to render significantly taller than 10dp ($smallHeight)",
        )
    }

    @Test
    fun composeDirectButtonPreservesExplicitForegroundMatchingThemeTextColor() = runComposeUiTest {
        val theme = dev.babananick.birch.core.style.birchTheme {
            style(DefaultStyleKeys.Surface) { foreground = BirchColor(0xFF222222u) }
            style(DefaultStyleKeys.Text) { foreground = BirchColor.Black }
            style(DefaultStyleKeys.Button) { foreground = BirchColor.White }
        }
        setContent {
            BirchView(theme = theme) {
                BirchButton(onClick = {}) {
                    BirchText("Explicit", style = style { foreground = BirchColor.Black })
                    BirchText(
                        "TextStyleWins",
                        textStyle = TextStyle(color = BirchColor(0xFFFF0000u)),
                        style = style { foreground = BirchColor.Black },
                    )
                    BirchColumn {
                        BirchText("DefaultSurfaceChild")
                    }
                    BirchColumn(style = style { foreground = BirchColor(0xFF00AA00u) }) {
                        BirchText("ExplicitColumnChild")
                    }
                }
            }
        }
        fun colorOf(text: String): ComposeColor {
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            return layouts.single().layoutInput.style.color
        }
        assertEquals(ComposeColor.Black, colorOf("Explicit"))
        assertEquals(ComposeColor.Red, colorOf("TextStyleWins"))
        assertEquals(ComposeColor.White, colorOf("DefaultSurfaceChild"))
        assertEquals(ComposeColor(0xFF00AA00), colorOf("ExplicitColumnChild"))
    }

    @Test
    fun composeDirectLazyListPropagatesContainerTextStyleToItems() = runComposeUiTest {
        setContent {
            BirchView {
                LazyColumn(
                    modifier = BirchModifier.size(200.dp, 100.dp),
                    style = style {
                        foreground = BirchColor(0xFF0000FFu)
                        textStyle = TextStyle(fontWeight = FontWeight.Bold)
                    },
                ) {
                    items(1) { BirchText("LazyColItem") }
                }
                LazyRow(
                    modifier = BirchModifier.size(200.dp, 100.dp),
                    style = style {
                        foreground = BirchColor(0xFF00AA00u)
                        textStyle = TextStyle(fontWeight = FontWeight.Bold)
                    },
                ) {
                    items(1) { BirchText("LazyRowItem") }
                }
            }
        }
        fun styleOf(text: String): androidx.compose.ui.text.TextStyle {
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            return layouts.single().layoutInput.style
        }
        val colStyle = styleOf("LazyColItem")
        assertEquals(ComposeFontWeight.Bold, colStyle.fontWeight)
        assertEquals(ComposeColor.Blue, colStyle.color)
        val rowStyle = styleOf("LazyRowItem")
        assertEquals(ComposeFontWeight.Bold, rowStyle.fontWeight)
        assertEquals(ComposeColor(0xFF00AA00), rowStyle.color)
    }

    @Test
    fun composeDirectRendererAppliesButtonTextStyleToDescendantText() = runComposeUiTest {
        setContent {
            BirchView {
                BirchButton(
                    onClick = {},
                    style = style { textStyle = TextStyle(fontWeight = FontWeight.Bold) },
                ) {
                    BirchText("Styled")
                }
            }
        }

        val textLayouts = mutableListOf<TextLayoutResult>()
        onNodeWithText("Styled", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getTextLayoutResult ->
                assertTrue(getTextLayoutResult(textLayouts))
            }
        assertEquals(ComposeFontWeight.Bold, textLayouts.single().layoutInput.style.fontWeight)
    }
}
