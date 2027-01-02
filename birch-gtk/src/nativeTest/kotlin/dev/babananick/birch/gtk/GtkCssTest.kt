package dev.babananick.birch.gtk

import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.style.tokenKey
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.resolve
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GtkCssTest {

    @Test
    fun formatsColorsAndPaints() {
        assertEquals("rgba(61, 90, 254, 1.0)", gtkColor(Color(0xFF3D5AFEu)))
        assertEquals("rgba(255, 255, 255, 0.502)", gtkColor(Color.White.copy(alpha = 0.5f)))

        assertEquals(
            listOf("background-image: none;", "background-color: rgba(255, 0, 0, 1.0);"),
            gtkPaintCss(SolidColor(Color(0xFFFF0000u))),
        )
        assertEquals(
            listOf("background-image: none;", "background-color: transparent;"),
            gtkPaintCss(Paint.Gradient(emptyList())),
        )
        assertEquals(
            listOf("background-image: none;", "background-color: rgba(0, 255, 0, 1.0);"),
            gtkPaintCss(Paint.Gradient(listOf(Color(0xFF00FF00u)))),
        )
        assertEquals(
            listOf(
                "background-color: transparent;",
                "background-image: linear-gradient(45.0deg, rgba(255, 0, 0, 1.0), rgba(0, 0, 255, 1.0));",
            ),
            gtkPaintCss(Paint.Gradient(listOf(Color(0xFFFF0000u), Color(0xFF0000FFu)), angleDegrees = 45f)),
        )
        assertEquals(
            listOf("background-image: none;", "background-color: rgba(255, 255, 255, 0.22);"),
            gtkPaintCss(Paint.Glass),
        )
    }

    @Test
    fun normalizesTokenNamesAndSkipsDpTokensInDefineColor() {
        assertEquals("accent", gtkTokenName("accent"))
        assertEquals("on_surface", gtkTokenName("onSurface"))
        assertEquals("on_surface", gtkTokenName("on-surface"))
        assertEquals("brand_primary", gtkTokenName("Brand--Primary!"))

        val custom = birchTheme {
            token(tokenKey("on-surface"), Color(0xFF101010u))
            token(tokenKey("radius"), 12.dp)
        }
        val customCss = buildThemeTokensCss(custom)
        assertContains(customCss, "@define-color birch_on_surface rgba(16, 16, 16, 1.0);")
        assertFalse(customCss.contains("radius"))

        val presetCss = buildThemeTokensCss(BirchPresetThemes.Dark)
        assertContains(presetCss, "@define-color birch_accent")
        assertContains(presetCss, "@define-color birch_surface")
        assertContains(presetCss, "@define-color birch_on_surface")
    }

    @Test
    fun baseStylesheetAdaptsToLightAndDarkThemes() {
        val lightCss = buildBaseStylesheet(DeviceTheme.Light)
        val darkCss = buildBaseStylesheet(DeviceTheme.Dark)
        assertContains(lightCss, "@define-color birch_surface #ffffff;")
        assertContains(darkCss, "@define-color birch_surface #1b1d22;")
        assertContains(lightCss, "button.birch-button")
        assertContains(lightCss, ".birch-root")
    }

    @Test
    fun nodeRuleMergesTypographyRespectsForegroundPrecedenceAndOmitsOpacity() {
        val emptyRule = buildNodeRuleCss(
            nodeId = 1L,
            style = style { opacity = 0.5f },
            resolvedModifier = Modifier.padding(10.dp).resolve(),
            emitModifierPadding = false,
        )
        assertNull(emptyRule)

        val textRule = buildNodeRuleCss(
            nodeId = 7L,
            style = style {
                background(Color(0xFF112233u))
                foreground = Color(0xFFFFFFFFu)
                cornerRadius = 8.dp
                borderWidth = 2.dp
                borderColor = Color(0xFF445566u)
                textStyle = TextStyle(
                    fontSize = 14.dp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = FontFamily.Serif,
                    color = Color(0xFF000000u),
                )
            },
            nodeTextStyle = TextStyle(
                fontSize = 20.dp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFFF0000u),
                lineHeight = 26.dp,
            ),
            resolvedModifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 8.dp).resolve(),
            emitModifierPadding = true,
        )
        requireNotNull(textRule)
        assertTrue(textRule.startsWith("#birch-n7 {"))
        assertContains(textRule, "background-color: rgba(17, 34, 51, 1.0);")
        assertContains(textRule, "color: rgba(255, 0, 0, 1.0);")
        assertFalse(textRule.contains("color: rgba(255, 255, 255, 1.0);"))
        assertContains(textRule, "border-radius: 8.0px;")
        assertContains(textRule, "border-style: solid;")
        assertContains(textRule, "border-width: 2.0px;")
        assertContains(textRule, "border-color: rgba(68, 85, 102, 1.0);")
        assertContains(textRule, "font-size: 20.0px;")
        assertContains(textRule, "font-weight: 600;")
        assertContains(textRule, "font-family: monospace;")
        assertContains(textRule, "line-height: 26.0px;")
        assertContains(textRule, "padding: 8.0px 4.0px 8.0px 4.0px;")
        assertFalse(textRule.contains("opacity"))
    }

    @Test
    fun modifierPaddingCombinesLogicalAndAbsoluteEdges() {
        val rule = buildNodeRuleCss(
            nodeId = 12L,
            style = style {},
            nodeTextStyle = null,
            resolvedModifier = Modifier
                .padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 6.dp)
                .absolutePadding(left = 5.dp, top = 4.dp, right = 2.dp, bottom = 8.dp).resolve(),
            emitModifierPadding = true,
        )
        requireNotNull(rule)
        assertContains(rule, "#birch-n12 { padding: 12.0px 6.0px 14.0px 17.0px; }")
        assertContains(rule, "#birch-n12:dir(rtl) { padding-left: 9.0px; padding-right: 14.0px; }")

        val selectionRule = buildSelectionControlRuleCss(
            nodeId = 13L,
            style = style {},
            resolvedModifier = Modifier.padding(start = 12.dp).absolutePadding(left = 5.dp).resolve(),
            indicatorSelector = "check",
        )
        requireNotNull(selectionRule)
        assertContains(selectionRule, "#birch-n13 { padding: 0.0px 0.0px 0.0px 17.0px; }")
        assertContains(selectionRule, "#birch-n13:dir(rtl) { padding-left: 5.0px; padding-right: 12.0px; }")
    }

    @Test
    fun fontSourceWinsOverFontFamily() {
        val namedRule = buildNodeRuleCss(
            nodeId = 11L,
            style = style {
                textStyle = TextStyle(
                    fontSize = 16.dp,
                    fontFamily = FontFamily.Monospace,
                    fontSource = FontSource.Named("Inter SemiBold"),
                )
            },
            nodeTextStyle = null,
            emitModifierPadding = false,
        )
        requireNotNull(namedRule)
        assertContains(namedRule, "font-family: 'Inter SemiBold';")
        assertFalse(namedRule.contains("monospace"))

        val systemRule = buildNodeRuleCss(
            nodeId = 12L,
            style = style {
                textStyle = TextStyle(
                    fontSize = 16.dp,
                    fontFamily = FontFamily.Default,
                    fontSource = FontSource.System(FontFamily.Serif),
                )
            },
            nodeTextStyle = null,
            emitModifierPadding = false,
        )
        requireNotNull(systemRule)
        // Generic keywords are emitted unquoted: 'serif' would be a named family.
        assertContains(systemRule, "font-family: serif;")
        assertFalse(systemRule.contains("'serif'"))

        val handleRule = buildNodeRuleCss(
            nodeId = 13L,
            style = style {
                textStyle = TextStyle(fontSource = FontSource.PlatformHandle("Fira Code"))
            },
            nodeTextStyle = null,
            emitModifierPadding = false,
        )
        requireNotNull(handleRule)
        assertContains(handleRule, "font-family: 'Fira Code';")

        // System(Default) wins over a conflicting fontFamily: platform default.
        val systemDefaultRule = buildNodeRuleCss(
            nodeId = 14L,
            style = style {
                textStyle = TextStyle(
                    fontSize = 16.dp,
                    fontFamily = FontFamily.Monospace,
                    fontSource = FontSource.System(FontFamily.Default),
                )
            },
            nodeTextStyle = null,
            emitModifierPadding = false,
        )
        requireNotNull(systemDefaultRule)
        assertFalse(systemDefaultRule.contains("monospace"))
        assertFalse(systemDefaultRule.contains("font-family"))

        // An unresolved handle must not silently fall back to fontFamily.
        val unresolvedRule = buildNodeRuleCss(
            nodeId = 15L,
            style = style {
                textStyle = TextStyle(
                    fontSize = 16.dp,
                    fontFamily = FontFamily.Serif,
                    fontSource = FontSource.PlatformHandle(""),
                )
            },
            nodeTextStyle = null,
            emitModifierPadding = false,
        )
        requireNotNull(unresolvedRule)
        assertFalse(unresolvedRule.contains("font-family"))
    }

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    @Test
    fun pooledRuleTemplatesShareClassesAvoidRedundantFlushesAndCompactUnusedRules() {
        val manager = GtkStyleSheetManager(
            display = null,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
        )
        val templateA = buildNodeRuleTemplate(
            style = style { background(Color(0xFF112233u)); cornerRadius = 8.dp },
            nodeTextStyle = null,
            resolvedModifier = Modifier.padding(4.dp).resolve(),
            emitModifierPadding = true,
        )
        val templateB = buildNodeRuleTemplate(
            style = style { background(Color(0xFF445566u)); cornerRadius = 4.dp },
            nodeTextStyle = null,
            resolvedModifier = Modifier.resolve(),
            emitModifierPadding = false,
        )
        requireNotNull(templateA)
        requireNotNull(templateB)
        assertEquals(templateA, buildNodeRuleTemplate(
            style = style { background(Color(0xFF112233u)); cornerRadius = 8.dp },
            nodeTextStyle = null,
            resolvedModifier = Modifier.padding(4.dp).resolve(),
            emitModifierPadding = true,
        ))
        assertTrue(templateA.render(".birch-r1").startsWith(".birch-r1 {"))
        assertFalse(manager.flush())
        manager.dispose()
    }
}
