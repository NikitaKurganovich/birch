package dev.babananick.birch.core

import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class StyleMergeTest {
    @Test
    fun mergePreservesUnsetFieldsAndRecursivelyMergesTextStyle() {
        val background: Paint = SolidColor(Color.White)
        val base = StyleSpec(
            background = background,
            foreground = Color.Black,
            opacity = 0.5f,
            textStyle = TextStyle(
                fontSize = 18.dp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                color = Color(0xFFFF0000u),
                textAlign = TextAlign.Center,
                lineHeight = 24.dp,
            ),
        )
        val over = StyleSpec(
            foreground = Color.White,
            textStyle = TextStyle(fontWeight = FontWeight.Medium),
        )

        val merged = base.merge(over)

        assertEquals(background, merged.background)
        assertEquals(Color.White, merged.foreground)
        assertEquals(0.5f, merged.opacity)
        assertEquals(Dp(18f), merged.textStyle?.fontSize)
        assertEquals(FontWeight.Medium, merged.textStyle?.fontWeight)
        assertEquals(FontFamily.Serif, merged.textStyle?.fontFamily)
        assertEquals(Color(0xFFFF0000u), merged.textStyle?.color)
        assertEquals(TextAlign.Center, merged.textStyle?.textAlign)
        assertEquals(Dp(24f), merged.textStyle?.lineHeight)
    }

    @Test
    fun textStyleUnspecifiedFieldsInherit() {
        val base = TextStyle(fontSize = 18.dp, lineHeight = 24.dp, fontWeight = FontWeight.Bold)
        val merged = base.merge(TextStyle(lineHeight = Dp.Unspecified, fontWeight = FontWeight.Medium))

        assertEquals(Dp(18f), merged.fontSize)
        assertEquals(Dp(24f), merged.lineHeight)
        assertEquals(FontWeight.Medium, merged.fontWeight)
    }
}
