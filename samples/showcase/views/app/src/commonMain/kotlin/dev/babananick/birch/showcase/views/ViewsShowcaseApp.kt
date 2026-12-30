package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.safeArea
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.FlowRow
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.resources.LocalResourceCatalog
import dev.babananick.birch.resources.LocalResourceDensityScale
import dev.babananick.birch.resources.LocalResourceEnvironment
import dev.babananick.birch.resources.LocalResourceMediaCatalog
import dev.babananick.birch.resources.ResourceEnvironment
import dev.babananick.birch.resources.colorResource
import dev.babananick.birch.showcase.views.resources.ViewsRes

public enum class ViewsTab {
    RESOURCES,
    IMAGES,
    LAZY,
    GRIDS,
    BIRCH_VIEWS,
    OVERLAYS,
    FLOW,
    CUSTOM_LAYOUT,
    TEXT_FIELDS,
}

private data class LocaleChoice(
    val tag: String?,
    val buttonLabel: String,
)

private val LOCALE_CHOICES = listOf(
    LocaleChoice(tag = "en", buttonLabel = "EN"),
    LocaleChoice(tag = "es", buttonLabel = "ES"),
    LocaleChoice(tag = "fr", buttonLabel = "FR"),
    LocaleChoice(tag = "fr-CA", buttonLabel = "FR-CA"),
    LocaleChoice(tag = "ru", buttonLabel = "RU"),
    LocaleChoice(tag = "ja", buttonLabel = "JA"),
)

/**
 * Pure-Birch showcase for Birch-specific view, resource localization, and virtualization
 * capabilities (`birch-resources`, `Image`, `LazyColumn`/`LazyRow`, virtualized multi-column
 * grids, `Paint` surfaces, typed `birchTheme` tokens, 2D `Box` overlays, and `DevOverlay`).
 */
@Composable
public fun ViewsShowcaseApp(initialTab: ViewsTab = ViewsTab.RESOURCES) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var selectedLocale by remember { mutableStateOf<String?>(null) }
    var darkModeOverride by remember { mutableStateOf<Boolean?>(null) }

    val deviceTags = LocalDeviceLocale.current.preferredTags
    val deviceDarkMode = LocalDeviceTheme.current == DeviceTheme.Dark
    val densityScale = LocalResourceDensityScale.current
    val effectiveEnvironment = remember(selectedLocale, darkModeOverride, deviceTags, deviceDarkMode, densityScale) {
        val localeTags = if (selectedLocale != null) {
            listOf(selectedLocale!!)
        } else {
            deviceTags.ifEmpty { listOf("en") }
        }
        ResourceEnvironment(
            localeTags = localeTags,
            darkMode = darkModeOverride ?: deviceDarkMode,
            densityScale = densityScale,
        )
    }

    CompositionLocalProvider(
        LocalResourceCatalog provides ViewsRes.catalog,
        LocalResourceMediaCatalog provides ViewsRes.mediaCatalog,
        LocalResourceEnvironment provides effectiveEnvironment,
    ) {
        val accent = colorResource(ViewsRes.color.brand_accent)
        val activeBtnStyle = style {
            background = SolidColor(accent)
            cornerRadius = 8.dp
        }
        val activeBtnTextColor = if (effectiveEnvironment.darkMode) Color(0xFF0F172Au) else Color.White

        Column(
            modifier = Modifier.safeArea().padding(8.dp).grow(1f),
            arrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(arrangement = Arrangement.spacedBy(6.dp), crossAxisSpacing = 6.dp) {
                TabButton(
                    label = ViewsRes.strings.tabResources(),
                    selected = activeTab == ViewsTab.RESOURCES,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.RESOURCES },
                )
                TabButton(
                    label = ViewsRes.strings.tabImages(),
                    selected = activeTab == ViewsTab.IMAGES,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.IMAGES },
                )
                TabButton(
                    label = ViewsRes.strings.tabLazy(),
                    selected = activeTab == ViewsTab.LAZY,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.LAZY },
                )
                TabButton(
                    label = ViewsRes.strings.tabGrids(),
                    selected = activeTab == ViewsTab.GRIDS,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.GRIDS },
                )
                TabButton(
                    label = ViewsRes.strings.tabBirchViews(),
                    selected = activeTab == ViewsTab.BIRCH_VIEWS,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.BIRCH_VIEWS },
                )
                TabButton(
                    label = ViewsRes.strings.tabOverlays(),
                    selected = activeTab == ViewsTab.OVERLAYS,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.OVERLAYS },
                )
                TabButton(
                    label = ViewsRes.strings.tabFlow(),
                    selected = activeTab == ViewsTab.FLOW,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.FLOW },
                )
                TabButton(
                    label = ViewsRes.strings.tabCustomLayout(),
                    selected = activeTab == ViewsTab.CUSTOM_LAYOUT,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.CUSTOM_LAYOUT },
                )
                TabButton(
                    label = ViewsRes.strings.tabTextFields(),
                    selected = activeTab == ViewsTab.TEXT_FIELDS,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { activeTab = ViewsTab.TEXT_FIELDS },
                )
            }

            FlowRow(
                arrangement = Arrangement.spacedBy(6.dp),
                crossAxisSpacing = 6.dp,
                alignment = Alignment.Center,
            ) {
                Text(
                    ViewsRes.strings.localeBarLabel(),
                    textStyle = TextStyle(fontSize = 12.dp, fontWeight = FontWeight.SemiBold),
                )
                TabButton(
                    label = ViewsRes.strings.localeAuto(),
                    selected = selectedLocale == null,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { selectedLocale = null },
                )
                for (choice in LOCALE_CHOICES) {
                    TabButton(
                        label = choice.buttonLabel,
                        selected = selectedLocale == choice.tag,
                        activeStyle = activeBtnStyle,
                        activeTextColor = activeBtnTextColor,
                        onClick = { selectedLocale = choice.tag },
                    )
                }
                Text(
                    ViewsRes.strings.themeLabel(),
                    textStyle = TextStyle(fontSize = 12.dp, fontWeight = FontWeight.SemiBold),
                )
                TabButton(
                    label = ViewsRes.strings.themeSystem(),
                    selected = darkModeOverride == null,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { darkModeOverride = null },
                )
                TabButton(
                    label = ViewsRes.strings.themeLight(),
                    selected = darkModeOverride == false,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { darkModeOverride = false },
                )
                TabButton(
                    label = ViewsRes.strings.themeDark(),
                    selected = darkModeOverride == true,
                    activeStyle = activeBtnStyle,
                    activeTextColor = activeBtnTextColor,
                    onClick = { darkModeOverride = true },
                )
            }

            when (activeTab) {
                ViewsTab.RESOURCES -> ResourcesDemo(
                    selectedLocale = selectedLocale,
                    onOpenImages = { activeTab = ViewsTab.IMAGES },
                )
                ViewsTab.IMAGES -> ImageDemo()
                ViewsTab.LAZY -> LazyDemo()
                ViewsTab.GRIDS -> GridDemo()
                ViewsTab.BIRCH_VIEWS -> BirchViewsDemo()
                ViewsTab.OVERLAYS -> OverlaysDemo()
                ViewsTab.FLOW -> FlowDemo()
                ViewsTab.CUSTOM_LAYOUT -> CustomLayoutDemo()
                ViewsTab.TEXT_FIELDS -> TextFieldDemo()
            }
        }
    }
}

@Composable
private fun TabButton(
    label: String,
    selected: Boolean,
    activeStyle: StyleSpec,
    activeTextColor: Color,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        style = if (selected) activeStyle else null,
    ) {
        Text(
            label,
            textStyle = if (selected) {
                TextStyle(fontSize = 12.dp, fontWeight = FontWeight.SemiBold, color = activeTextColor)
            } else {
                TextStyle(fontSize = 12.dp)
            },
        )
    }
}
