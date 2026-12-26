package dev.babananick.birch.core.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.RecompositionBudgetHarness
import dev.babananick.birch.core.TestColumnNode
import dev.babananick.birch.core.alignOf
import dev.babananick.birch.core.growWeight
import dev.babananick.birch.core.layout.scaleElement
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.widgets.AlertDialog
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.Text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ModifierContractTest {
    private data class Tag(val name: String) : Modifier.Element

    @Test
    fun modifierChainsTraverseInBothDirectionsAndSupportCustomImplementations() {
        val first = Tag("first")
        val last = Tag("last")
        val scroll = ScrollableElement()
        val chain = Modifier then first then scroll then last
        val equivalent = first then scroll then Tag("last")
        assertEquals(equivalent, chain)
        assertEquals(equivalent.hashCode(), chain.hashCode())
        assertEquals("[$first, $scroll, $last]", chain.toString())
        assertEquals("Modifier", Modifier.toString())
        assertSame(first, Modifier then first)
        assertSame(chain, chain then Modifier)
        val ordered = listOf(first, scroll, last)
        assertEquals(ordered, chain.elements())
        assertEquals(ordered, chain.foldIn(emptyList<Modifier.Element>()) { acc, element -> acc + element })
        assertEquals(ordered.reversed(), chain.foldOut(emptyList<Modifier.Element>()) { element, acc -> acc + element })
        assertEquals(ordered, buildList { chain.forEachElement { add(it) } })
        assertTrue(chain.any { it is Tag })
        assertFalse(chain.all { it is Tag })
        assertTrue(Modifier.all { false })
        assertFalse(Modifier.any { true })
        assertSame(last, chain.findLast<Tag>())
        assertEquals(listOf(first, last), chain.withoutScrollableElements().elements())
        assertTrue(Modifier.isEmpty)
        assertFalse(chain.isEmpty)
        val custom = object : Modifier by chain {}
        assertEquals(ordered, custom.elements())
        assertSame(last, custom.findLast<Tag>())
        assertEquals(Orientation.Vertical, custom.resolve().scrollable)
        assertTrue((object : Modifier by Modifier {}).isEmpty)
    }

    @Test
    fun canonicalResolutionCombinesInsetsAndUsesLastValidOverrides() {
        val modifier = Modifier
            .padding(start = 2.dp, end = 8.dp)
            .padding(1.dp)
            .absolutePadding(left = 4.dp, top = 6.dp, right = 12.dp, bottom = 9.dp)
            .absolutePadding(right = 1.dp)
            .size(20.dp, 30.dp).width(0.dp).height(40.dp)
            .grow(2f).grow(3f)
            .then(AlignElement(Alignment2D.Center)).then(AlignElement(Alignment2D.BottomEnd))
            .scale(2f).scale(4f, 3f)
            .scrollable().scrollable(Orientation.Horizontal)
            .safeArea(top = true, bottom = false, start = false, end = true)
            .safeArea(top = false, bottom = true, start = false, end = false)

        val resolved = modifier.resolve()
        assertTrue(resolved.hasPadding && resolved.hasAbsolutePadding && resolved.hasAnyPadding)
        assertEquals(7f, resolved.resolvedLeft())
        assertEquals(22f, resolved.resolvedRight())
        assertEquals(13f, resolved.resolvedLeft(isRtl = true))
        assertEquals(16f, resolved.resolvedRight(isRtl = true))
        assertEquals(7f, resolved.resolvedTop)
        assertEquals(10f, resolved.resolvedBottom)
        assertTrue(resolved.hasExplicitWidth && resolved.hasExplicitHeight)
        assertEquals(0.dp, resolved.width)
        assertEquals(40.dp, resolved.height)
        assertEquals(3f, resolved.growWeight)
        assertEquals(Alignment2D.BottomEnd, resolved.alignment)
        assertEquals(ScaleElement(4f, 3f), resolved.scale)
        assertEquals(Orientation.Horizontal, resolved.scrollable)
        assertEquals(ResolvedSafeArea(top = true, bottom = true, end = true), resolved.safeArea)
        assertTrue(resolved.safeArea.isAny)
        assertSame(ResolvedModifier.Empty, Modifier.resolve())
        assertTrue(Modifier.scale(1f).isEmpty)
        assertNull(Modifier.scale(2f).scale(1f).resolve().scale)
        assertNull(Modifier.scale(2f).then(ScaleElement(1f, 1f)).resolve().scale)

        val max = Float.MAX_VALUE.dp
        val saturated = Modifier.padding(max).padding(max)
            .absolutePadding(left = max).absolutePadding(left = max).resolve()
        assertEquals(Padding(max, max, max, max), saturated.padding)
        assertEquals(max, saturated.absolutePadding.left)
        assertEquals(Float.MAX_VALUE, saturated.resolvedLeft())
    }

    @Test
    fun invalidValuesAreSanitizedInFactoriesAndDirectElements() {
        for (invalid in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f)) {
            val dp = invalid.dp
            assertEquals(Padding.Zero, Modifier.padding(dp).findLast<PaddingElement>()?.padding)
            assertEquals(Padding.Zero, Modifier.padding(dp, dp).findLast<PaddingElement>()?.padding)
            assertEquals(Padding.Zero, Modifier.padding(dp, dp, dp, dp).findLast<PaddingElement>()?.padding)
            assertEquals(AbsolutePadding.Zero, Modifier.absolutePadding(dp, dp, dp, dp)
                .findLast<AbsolutePaddingElement>()?.padding)
            assertTrue(Modifier.size(dp, dp).width(dp).height(dp).grow(invalid)
                .scale(invalid).scale(1f, invalid).isEmpty)
            assertEquals(5.dp, Modifier.size(dp, 5.dp).resolve().height)

            val direct = Modifier
                .then(PaddingElement(Padding(dp, dp, dp, dp)))
                .then(AbsolutePaddingElement(AbsolutePadding(dp, dp, dp, dp)))
                .size(2.dp, 3.dp).then(SizeElement(dp, dp))
                .grow(4f).then(GrowElement(invalid))
                .scale(2f).then(ScaleElement(invalid, 1f)).then(ScaleElement(1f, invalid))
                .then(Tag("ignored")).resolve()
            assertTrue(direct.hasPadding && direct.hasAbsolutePadding)
            assertEquals(Padding.Zero, direct.padding)
            assertEquals(AbsolutePadding.Zero, direct.absolutePadding)
            assertEquals(2.dp, direct.width)
            assertEquals(3.dp, direct.height)
            assertEquals(4f, direct.growWeight)
            assertEquals(ScaleElement(2f, 2f), direct.scale)
        }
        assertTrue(Modifier.grow(0f).scale(0f).isEmpty)
        assertEquals(1f, Modifier.grow().then(GrowElement(0f)).resolve().growWeight)
        assertEquals(ScaleElement(2f, 2f), Modifier.scale(2f).then(ScaleElement(1f, 0f)).resolve().scale)
    }

    @Test
    fun directlyConstructedResolvedModifierSanitizesBothPaddingAddends() {
        val negative = (-1).dp
        val nan = Float.NaN.dp
        val infinity = Float.POSITIVE_INFINITY.dp
        val resolved = ResolvedModifier(
            padding = Padding(start = negative, top = nan, end = infinity, bottom = negative),
            absolutePadding = AbsolutePadding(left = nan, top = negative, right = negative, bottom = infinity),
        )

        assertEquals(0f, resolved.resolvedLeft())
        assertEquals(0f, resolved.resolvedRight())
        assertEquals(0f, resolved.resolvedLeft(isRtl = true))
        assertEquals(0f, resolved.resolvedRight(isRtl = true))
        assertEquals(0f, resolved.resolvedTop)
        assertEquals(0f, resolved.resolvedBottom)
    }

    @Test
    fun nodeCachesTheResolvedModifierAcrossRecomposition() {
        val harness = RecompositionBudgetHarness()
        try {
            var modifier by mutableStateOf(Modifier.grow(2f).grow(3f)
                .then(AlignElement(Alignment2D.TopStart)).then(AlignElement(Alignment2D.Center))
                .scale(2f).scale(3f))
            harness.setContent { Text("child", modifier) }
            harness.pumpFrames()
            val node = harness.root.childAt(0)
            val initial = node.resolvedModifier
            assertSame(initial, node.resolvedModifier)
            assertEquals(Alignment2D.Center, node.alignOf())
            assertEquals(3f, node.growWeight())
            assertEquals(ScaleElement(3f, 3f), node.scaleElement())

            modifier = Modifier.grow(6f).then(AlignElement(Alignment2D.BottomEnd)).scale(2f).scale(1f)
            harness.pumpFrames()
            assertSame(node, harness.root.childAt(0))
            assertEquals(modifier.resolve(), node.resolvedModifier)
            assertEquals(Alignment2D.BottomEnd, node.alignOf())
            assertEquals(6f, node.growWeight())
            assertNull(node.scaleElement())
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun releasingParentDisposesRemainingDescendantsLastChildFirst() {
        val removed = mutableListOf<String>()
        val column = object : BirchColumnNode() {
            override fun onRemoved() {
                assertEquals(0, childCount)
                removed += "column"
            }
        }
        fun child(name: String) = object : BirchTextNode() {
            override fun onRemoved() {
                assertNull(parent)
                assertFalse(isAttached)
                assertNull(applier)
                removed += name
            }
        }
        val a = child("a")
        val b = child("b")
        column.insertChildAt(0, a)
        column.insertChildAt(1, b)
        column.onRelease()
        b.onRelease()
        column.onRelease()
        assertEquals(listOf("b", "a", "column"), removed)
        assertEquals(listOf(1, 1, 1), listOf(a.removals, b.removals, column.removals))
    }

    @Test
    fun colorsRoundAndKeepTheirChannelsAcrossCopies() {
        assertEquals(0x80000000u, Color(0.5f, 0f, 0f, 0f).argb)
        assertEquals(0x00FF0080u, Color(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.5f).argb)
        for (channel in 0u..255u) {
            val color = Color(channel * 0x01010101u)
            assertEquals(color, color.copy().copy().copy())
        }
    }

    @Test
    fun layoutAlignmentAndGradientFallbackUseSharedRules() {
        val arrangement = Arrangement.spacedBy(4.dp, Alignment.End)
        assertEquals(Alignment.End, arrangement.effectiveAlignment(Alignment.Center))
        assertEquals(Alignment.Center, Arrangement.spacedBy(4.dp).effectiveAlignment(Alignment.Center))
        val column = TestColumnNode().apply { alignment = Alignment.Center }
        assertEquals(Alignment.Center, column.effectiveAlignment)
        column.arrangement = arrangement
        assertEquals(Alignment.End, column.effectiveAlignment)

        assertNull(Paint.Gradient(emptyList()).fallbackColor())
        assertEquals(Color.Black, Paint.Gradient(listOf(Color.Black)).fallbackColor())
        assertEquals(Color(0x80808080u),
            Paint.Gradient(listOf(Color.Transparent, Color.Black, Color.White)).fallbackColor())
    }

    @Test
    fun textResolvesColorPrecedenceAndUpdatesInheritedTypography() {
        val harness = RecompositionBudgetHarness()
        try {
            val themeForeground = Color(0xFF121212u)
            val themeTextColor = Color(0xFF222222u)
            val buttonForeground = Color(0xFF333333u)
            val inlineTextColor = Color(0xFF444444u)
            val argumentColor = Color(0xFF555555u)
            val inlineForeground = Color(0xFF666666u)
            val dialogForeground = Color(0xFF777777u)
            var inheritedColor by mutableStateOf(Color(0xFF888888u))
            var inheritedSize by mutableStateOf(18.dp)
            val theme = birchTheme {
                style(DefaultStyleKeys.Text) {
                    foreground = themeForeground
                    textStyle = TextStyle(color = themeTextColor, textAlign = TextAlign.End)
                }
            }
            val colorOnlyTheme = birchTheme {
                style(DefaultStyleKeys.Text) { textStyle = TextStyle(color = themeTextColor) }
            }
            harness.setContent {
                CompositionLocalProvider(LocalBirchTheme provides theme) {
                    Text("theme")
                    Column(style = StyleSpec(textStyle = TextStyle(
                        fontSize = inheritedSize, color = inheritedColor,
                    ))) {
                        Box(style = StyleSpec(textStyle = TextStyle(fontWeight = FontWeight.Bold))) {
                            Text("box")
                            Button(onClick = {}, style = StyleSpec(
                                foreground = buttonForeground,
                                textStyle = TextStyle(lineHeight = 26.dp),
                            )) {
                                Text("button")
                                val inlineStyle = StyleSpec(textStyle = TextStyle(color = inlineTextColor))
                                Text("inline style", style = inlineStyle)
                                Text("argument", textStyle = TextStyle(color = argumentColor), style = inlineStyle)
                                Text("inline foreground", textStyle = TextStyle(color = argumentColor),
                                    style = inlineStyle.copy(foreground = inlineForeground))
                            }
                            AlertDialog(
                                visible = true,
                                onDismissRequest = {},
                                confirmButton = {},
                                text = { Text("dialog") },
                                animation = OverlayAnimation.None,
                                style = StyleSpec(foreground = dialogForeground,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace)),
                            )
                        }
                    }
                }
                CompositionLocalProvider(LocalBirchTheme provides colorOnlyTheme) {
                    Text("theme text color")
                }
            }

            fun textNamed(name: String): BirchTextNode =
                checkNotNull(harness.root.findText(name))
            harness.pumpFrames()
            assertEquals(themeForeground, textNamed("theme").style.foreground)
            assertEquals(themeTextColor, textNamed("theme text color").style.foreground)
            assertEquals(inheritedColor, textNamed("box").style.foreground)
            assertEquals(buttonForeground, textNamed("button").style.foreground)
            assertEquals(inlineTextColor, textNamed("inline style").style.foreground)
            assertEquals(argumentColor, textNamed("argument").style.foreground)
            assertEquals(argumentColor, textNamed("inline foreground").style.foreground)
            assertEquals(dialogForeground, textNamed("dialog").style.foreground)
            assertEquals(26.dp, textNamed("button").style.textStyle?.lineHeight)
            assertEquals(FontFamily.Monospace, textNamed("dialog").style.textStyle?.fontFamily)
            for (name in listOf("box", "button", "dialog")) {
                val textStyle = textNamed(name).style.textStyle
                assertEquals(18.dp, textStyle?.fontSize)
                assertEquals(FontWeight.Bold, textStyle?.fontWeight)
                assertEquals(TextAlign.End, textStyle?.textAlign)
            }

            inheritedColor = Color.Black
            inheritedSize = 24.dp
            harness.pumpFrames()
            assertEquals(Color.Black, textNamed("box").style.foreground)
            for (name in listOf("box", "button", "dialog")) {
                assertEquals(24.dp, textNamed(name).style.textStyle?.fontSize)
            }
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun surfaceContainerDoesNotShadowButtonForegroundWhileExplicitForegroundPropagates() {
        val harness = RecompositionBudgetHarness()
        try {
            val themeSurfaceFg = Color(0xFF101010u)
            val buttonFg = Color(0xFFFFFFFFu)
            val explicitColFg = Color(0xFF00AA00u)
            val theme = birchTheme {
                style(DefaultStyleKeys.Surface) { foreground = themeSurfaceFg }
                style(DefaultStyleKeys.Button) { foreground = buttonFg }
            }
            harness.setContent {
                CompositionLocalProvider(LocalBirchTheme provides theme) {
                    Button(onClick = {}) {
                        Column {
                            Text("inherited button")
                        }
                        Column(style = StyleSpec(foreground = explicitColFg)) {
                            Text("explicit column")
                        }
                    }
                }
            }
            harness.pumpFrames()
            assertEquals(buttonFg, checkNotNull(harness.root.findText("inherited button")).style.foreground)
            assertEquals(explicitColFg, checkNotNull(harness.root.findText("explicit column")).style.foreground)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun lazyListSubcompositionPropagatesContainerTextStyleAndExplicitForeground() {
        val harness = RecompositionBudgetHarness()
        try {
            var weight by mutableStateOf(FontWeight.Bold)
            var explicitFg by mutableStateOf(Color(0xFFAA0000u))
            val themeSurfaceFg = Color(0xFF111111u)
            val buttonFg = Color(0xFFFFFFFFu)
            val theme = birchTheme {
                style(DefaultStyleKeys.Surface) { foreground = themeSurfaceFg }
                style(DefaultStyleKeys.Button) { foreground = buttonFg }
            }
            harness.setContent {
                CompositionLocalProvider(LocalBirchTheme provides theme) {
                    LazyColumn(
                        modifier = Modifier.size(200.dp, 100.dp),
                        style = StyleSpec(
                            foreground = explicitFg,
                            textStyle = TextStyle(fontWeight = weight),
                        ),
                    ) {
                        items(1) { Text("lazy col") }
                    }
                    LazyRow(
                        modifier = Modifier.size(200.dp, 100.dp),
                        style = StyleSpec(
                            foreground = explicitFg,
                            textStyle = TextStyle(fontWeight = weight),
                        ),
                    ) {
                        items(1) { Text("lazy row") }
                    }
                    Button(onClick = {}) {
                        LazyColumn(modifier = Modifier.size(200.dp, 100.dp)) {
                            items(1) { Text("lazy button") }
                        }
                    }
                }
            }
            harness.pumpFrames()

            val lazyCol = harness.root.childAt(0) as BirchLazyListNode
            val lazyRow = harness.root.childAt(1) as BirchLazyListNode
            val lazyInButton = harness.root.childAt(2).childAt(0) as BirchLazyListNode
            lazyCol.bindWindow(0..0)
            lazyRow.bindWindow(0..0)
            lazyInButton.bindWindow(0..0)

            fun slotText(list: BirchLazyListNode, name: String): BirchTextNode =
                checkNotNull(list.activeSlotsInOrder().first().root.findText(name))

            assertEquals(FontWeight.Bold, slotText(lazyCol, "lazy col").style.textStyle?.fontWeight)
            assertEquals(Color(0xFFAA0000u), slotText(lazyCol, "lazy col").style.foreground)
            assertEquals(FontWeight.Bold, slotText(lazyRow, "lazy row").style.textStyle?.fontWeight)
            assertEquals(Color(0xFFAA0000u), slotText(lazyRow, "lazy row").style.foreground)
            assertEquals(buttonFg, slotText(lazyInButton, "lazy button").style.foreground)

            weight = FontWeight.Black
            explicitFg = Color(0xFF00BB00u)
            harness.pumpFrames()
            lazyCol.bindWindow(0..0)
            lazyRow.bindWindow(0..0)

            assertEquals(FontWeight.Black, slotText(lazyCol, "lazy col").style.textStyle?.fontWeight)
            assertEquals(Color(0xFF00BB00u), slotText(lazyCol, "lazy col").style.foreground)
            assertEquals(FontWeight.Black, slotText(lazyRow, "lazy row").style.textStyle?.fontWeight)
            assertEquals(Color(0xFF00BB00u), slotText(lazyRow, "lazy row").style.foreground)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun togglingContainerStylesPreservesRememberedStateAndChildNodes() {
        val harness = RecompositionBudgetHarness()
        try {
            var style by mutableStateOf(StyleSpec())
            var columnState: Any? = null
            var buttonState: Any? = null
            harness.setContent {
                Column(style = style) {
                    columnState = remember { Any() }
                    Text("column child")
                }
                Button(onClick = {}, style = style) {
                    buttonState = remember { Any() }
                    Text("button child")
                }
            }

            harness.pumpFrames()
            val initialColumnState = checkNotNull(columnState)
            val initialButtonState = checkNotNull(buttonState)
            val columnChild = checkNotNull(harness.root.findText("column child"))
            val buttonChild = checkNotNull(harness.root.findText("button child"))
            val textStyle = TextStyle(fontSize = 24.dp)
            for (nextStyle in listOf(
                StyleSpec(textStyle = textStyle),
                StyleSpec(textStyle = textStyle, foreground = Color.Black),
                StyleSpec(foreground = Color.Black),
                StyleSpec(),
            )) {
                style = nextStyle
                harness.pumpFrames()
                assertSame(initialColumnState, columnState)
                assertSame(initialButtonState, buttonState)
                assertSame(columnChild, harness.root.findText("column child"))
                assertSame(buttonChild, harness.root.findText("button child"))
            }
        } finally {
            harness.dispose()
        }
    }

    private fun BirchNode.findText(name: String): BirchTextNode? {
        if (this is BirchTextNode && text == name) return this
        return children.firstNotNullOfOrNull { it.findText(name) }
    }
}
