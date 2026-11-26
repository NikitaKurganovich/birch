package birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.BirchComposable
import birch.core.devtools.DevOverlay
import birch.core.style.BirchPresetThemes
import birch.core.style.DefaultStyleKeys
import birch.core.style.LocalBirchTheme
import birch.core.style.Paint
import birch.core.style.SolidColor
import birch.core.style.birchTheme
import birch.core.style.style
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.FontWeight
import birch.core.ui.Modifier
import birch.core.ui.TextStyle
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.height
import birch.core.ui.padding
import birch.core.ui.scale
import birch.core.ui.size
import birch.core.widgets.Box
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Row
import birch.core.widgets.ScrollableColumn
import birch.core.widgets.Text

private enum class ShowcaseThemePreset {
    INDIGO,
    EMERALD,
    AMBER_DARK,
}

/**
 * Showcases Birch-specific view and styling primitives: typed `birchTheme`
 * tokens, [Paint.Solid], [Paint.Gradient], [Paint.Glass], `Modifier.scale`,
 * 2D [Box] anchors, and live [DevOverlay].
 */
@Composable
@BirchComposable
public fun BirchViewsDemo() {
    var preset by remember { mutableStateOf(ShowcaseThemePreset.INDIGO) }
    var zoomedBadge by remember { mutableStateOf(false) }
    var showDevOverlay by remember { mutableStateOf(true) }

    val activeTheme = remember(preset) {
        when (preset) {
            ShowcaseThemePreset.INDIGO -> BirchPresetThemes.Light
            ShowcaseThemePreset.EMERALD -> birchTheme {
                token(BirchPresetThemes.Accent, Color(0xFF00897Bu))
                token(BirchPresetThemes.Surface, Color(0xFFF3FAF8u))
                token(BirchPresetThemes.OnSurface, Color(0xFF0F2924u))
                token(BirchPresetThemes.Radius, 12.dp)
                style(DefaultStyleKeys.Surface) {
                    background = SolidColor(token(BirchPresetThemes.Surface))
                    foreground = token(BirchPresetThemes.OnSurface)
                }
                style(DefaultStyleKeys.Button) {
                    background = SolidColor(token(BirchPresetThemes.Accent))
                    foreground = Color.White
                    cornerRadius = token(BirchPresetThemes.Radius)
                }
                style(DefaultStyleKeys.Text) {
                    foreground = token(BirchPresetThemes.OnSurface)
                }
            }
            ShowcaseThemePreset.AMBER_DARK -> birchTheme {
                token(BirchPresetThemes.Accent, Color(0xFFFFB300u))
                token(BirchPresetThemes.Surface, Color(0xFF1A1D24u))
                token(BirchPresetThemes.OnSurface, Color(0xFFF3F4F6u))
                token(BirchPresetThemes.Radius, 12.dp)
                style(DefaultStyleKeys.Surface) {
                    background = SolidColor(token(BirchPresetThemes.Surface))
                    foreground = token(BirchPresetThemes.OnSurface)
                }
                style(DefaultStyleKeys.Button) {
                    background = SolidColor(token(BirchPresetThemes.Accent))
                    foreground = Color(0xFF1A1D24u)
                    cornerRadius = token(BirchPresetThemes.Radius)
                }
                style(DefaultStyleKeys.Text) {
                    foreground = token(BirchPresetThemes.OnSurface)
                }
            }
        }
    }

    CompositionLocalProvider(LocalBirchTheme provides activeTheme) {
        Column(
            modifier = Modifier.padding(12.dp).grow(1f),
            arrangement = Arrangement.spacedBy(10.dp),
            style = style {
                background = SolidColor(activeTheme[BirchPresetThemes.Surface])
                cornerRadius = 10.dp
            },
        ) {
            Text(
                "Birch-Specific Views & Paints",
                textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold),
            )

            Row(arrangement = Arrangement.spacedBy(6.dp), alignment = Alignment.Center) {
                Button(onClick = { preset = ShowcaseThemePreset.INDIGO }) {
                    Text("Indigo")
                }
                Button(onClick = { preset = ShowcaseThemePreset.EMERALD }) {
                    Text("Emerald")
                }
                Button(onClick = { preset = ShowcaseThemePreset.AMBER_DARK }) {
                    Text("Amber")
                }
                Button(onClick = { showDevOverlay = !showDevOverlay }) {
                    Text(if (showDevOverlay) "Hide Dev" else "Show Dev")
                }
            }

            ScrollableColumn(
                modifier = Modifier.grow(1f),
                arrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    arrangement = Arrangement.spacedBy(4.dp),
                    style = style {
                        background = Paint.Gradient(
                            colors = listOf(Color(0xFF3D5AFEu), Color(0xFF00ACC1u)),
                            angleDegrees = 135f,
                        )
                        cornerRadius = 12.dp
                    },
                ) {
                    Text(
                        "Paint.Gradient Surface (135°)",
                        textStyle = TextStyle(fontSize = 15.dp, fontWeight = FontWeight.Bold, color = Color.White),
                    )
                    Text(
                        "Multi-stop directional gradient mapped to CSS, Compose Brush, GTK CSS, CoreGraphics, and raylib.",
                        textStyle = TextStyle(fontSize = 12.dp, color = Color.White),
                    )
                }

                Box(
                    modifier = Modifier.height(110.dp).padding(10.dp),
                    alignment = Alignment2D.Center,
                    style = style {
                        background = Paint.Gradient(
                            colors = listOf(Color(0xFF8E24AAu), Color(0xFFFF7043u)),
                            angleDegrees = 90f,
                        )
                        cornerRadius = 12.dp
                    },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        style = style {
                            background = Paint.Glass
                            borderWidth = 1.dp
                            borderColor = Color(0x88FFFFFFu)
                            cornerRadius = 10.dp
                        },
                    ) {
                        Text(
                            "Paint.Glass Scrim Overlay",
                            textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = Color.White),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment2D.TopEnd)
                            .scale(if (zoomedBadge) 1.2f else 1f)
                            .size(84.dp, 26.dp),
                        alignment = Alignment2D.Center,
                        style = style {
                            background = SolidColor(Color(0xFF1B1B1Fu))
                            cornerRadius = 8.dp
                        },
                    ) {
                        Text("Badge x${if (zoomedBadge) "1.2" else "1.0"}", textStyle = TextStyle(fontSize = 11.dp, color = Color.White))
                    }
                }

                Row(arrangement = Arrangement.spacedBy(8.dp), alignment = Alignment.Center) {
                    Button(onClick = { zoomedBadge = !zoomedBadge }) {
                        Text(if (zoomedBadge) "Reset Scale" else "Scale Badge 1.2x")
                    }
                    Text(
                        "Center-pivoted Modifier.scale keeps sibling bounds stable",
                        textStyle = TextStyle(fontSize = 12.dp),
                    )
                }

                DevOverlay(visible = showDevOverlay)
            }
        }
    }
}
