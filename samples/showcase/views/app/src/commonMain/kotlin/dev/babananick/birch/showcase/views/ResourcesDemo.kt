package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.style.LocalDeviceLocale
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
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.FlowRow
import dev.babananick.birch.core.widgets.Image
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.resources.bestLocaleMatch
import dev.babananick.birch.resources.rememberMergedResourceCatalog
import dev.babananick.birch.resources.resourceCatalogKey
import dev.babananick.birch.resources.colorResource
import dev.babananick.birch.resources.currentResourceEnvironment
import dev.babananick.birch.resources.fileBytesResource
import dev.babananick.birch.resources.imageResource
import dev.babananick.birch.resources.pluralCategory
import dev.babananick.birch.resources.pluralStringResource
import dev.babananick.birch.resources.stringArrayResource
import dev.babananick.birch.showcase.views.resources.ViewsRes

private data class SampleUser(
    val name: String,
    val buildNumber: Long,
    val frameMs: Double,
)

private val SAMPLE_USERS = listOf(
    SampleUser(name = "Ada", buildNumber = 51L, frameMs = 4.2),
    SampleUser(name = "Linus", buildNumber = 108L, frameMs = 2.8),
    SampleUser(name = "Grace", buildNumber = 204L, frameMs = 1.6),
)

/**
 * Interactive Birch Resources showcase demonstrating localized strings with typed placeholders,
 * CLDR 49 plurals, string arrays, light/dark color tokens, plugin-backed drawables, and
 * packaged raw file loading across all Birch platforms.
 */
@Composable
public fun ResourcesDemo(
    selectedLocale: String?,
    onOpenImages: () -> Unit,
) {
    var sampleIndex by remember { mutableStateOf(0) }
    var fileCount by remember { mutableStateOf(1) }

    val environment = currentResourceEnvironment()
    val mergedCatalog = rememberMergedResourceCatalog()
    val deviceLocaleTags = LocalDeviceLocale.current.preferredTags
    val activeLocale = environment.localeTags.firstOrNull() ?: "en"
    val pluralKey = ViewsRes.plural.downloaded_files
    val availablePluralLocales = (
        mergedCatalog.plurals[resourceCatalogKey(pluralKey.moduleAnchor, pluralKey.key)]
            ?: mergedCatalog.plurals[pluralKey.key]
        )?.keys
        .orEmpty()
    val matchedPluralLocale = bestLocaleMatch(
        preferredTags = environment.localeTags,
        availableTags = availablePluralLocales.toList(),
        fallbackTag = mergedCatalog.fallbackLocaleFor(pluralKey.moduleAnchor),
    ) ?: "en"
    val resolvedCategory = pluralCategory(matchedPluralLocale, fileCount)

    val brandAccent = colorResource(ViewsRes.color.brand_accent)
    val cardSurface = colorResource(ViewsRes.color.card_surface)
    val cardBorder = colorResource(ViewsRes.color.card_border)
    val textPrimary = colorResource(ViewsRes.color.text_primary)
    val textSecondary = colorResource(ViewsRes.color.text_secondary)
    val chipSurface = colorResource(ViewsRes.color.chip_surface)
    val chipText = colorResource(ViewsRes.color.chip_text)

    val cardStyle = style {
        background = SolidColor(cardSurface)
        borderWidth = 1.dp
        borderColor = cardBorder
        cornerRadius = 10.dp
    }
    val user = SAMPLE_USERS[sampleIndex % SAMPLE_USERS.size]
    val modeLabel = if (environment.darkMode) ViewsRes.strings.themeDark() else ViewsRes.strings.themeLight()
    val deviceSummary = deviceLocaleTags.ifEmpty { listOf("en") }.joinToString(", ")
    val activeSummary = if (selectedLocale != null) {
        selectedLocale
    } else {
        "${ViewsRes.strings.localeAuto()} ($activeLocale)"
    }
    val aboutBytes = fileBytesResource(ViewsRes.file.about_resources_txt)
    val aboutText = remember(aboutBytes) { aboutBytes?.decodeToString() }

    ScrollableColumn(
        modifier = Modifier.grow(1f).padding(4.dp),
        arrangement = Arrangement.spacedBy(10.dp),
    ) {
        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesTitle(),
                textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.Bold, color = textPrimary),
            )
            Text(
                ViewsRes.strings.resourcesSubtitle(),
                textStyle = TextStyle(fontSize = 12.dp, color = textSecondary),
            )
            Text(
                ViewsRes.strings.resourcesEnvStatus(activeSummary, deviceSummary, modeLabel),
                textStyle = TextStyle(fontSize = 12.dp, fontWeight = FontWeight.Medium, color = brandAccent),
            )
            Text(
                ViewsRes.strings.resourcesRegionNote(),
                textStyle = TextStyle(fontSize = 12.dp, color = textSecondary),
            )
        }

        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesSectionFormatted(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Text(
                ViewsRes.strings.resourcesWelcomeFormatted(user.name, user.buildNumber, user.frameMs),
                textStyle = TextStyle(fontSize = 14.dp, color = textPrimary),
            )
            Row(arrangement = Arrangement.spacedBy(8.dp), alignment = Alignment.Center) {
                Button(onClick = { sampleIndex = (sampleIndex + 1) % SAMPLE_USERS.size }) {
                    Text(ViewsRes.strings.resourcesNextSampleBtn())
                }
            }
        }

        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesSectionPlurals(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Text(
                pluralStringResource(ViewsRes.plural.downloaded_files, fileCount, fileCount),
                textStyle = TextStyle(fontSize = 16.dp, fontWeight = FontWeight.Bold, color = brandAccent),
            )
            Text(
                ViewsRes.strings.resourcesPluralCategoryFmt(resolvedCategory.name.lowercase(), fileCount.toLong()),
                textStyle = TextStyle(fontSize = 12.dp, color = textSecondary),
            )
            FlowRow(arrangement = Arrangement.spacedBy(6.dp), crossAxisSpacing = 6.dp) {
                Button(onClick = { fileCount = (fileCount - 1).coerceAtLeast(0) }) {
                    Text("-")
                }
                Button(onClick = { fileCount += 1 }) {
                    Text("+")
                }
                for (preset in listOf(0, 1, 2, 5, 21)) {
                    Button(onClick = { fileCount = preset }) {
                        Text("$preset")
                    }
                }
            }
        }

        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesSectionArray(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            FlowRow(arrangement = Arrangement.spacedBy(6.dp), crossAxisSpacing = 6.dp) {
                for (item in stringArrayResource(ViewsRes.stringArray.supported_platforms)) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = style {
                            background = SolidColor(chipSurface)
                            cornerRadius = 12.dp
                        },
                    ) {
                        Text(item, textStyle = TextStyle(fontSize = 12.dp, fontWeight = FontWeight.Medium, color = chipText))
                    }
                }
            }
        }

        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesSectionColors(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Row(arrangement = Arrangement.spacedBy(10.dp), alignment = Alignment.Center) {
                ColorSwatch(ViewsRes.strings.resourcesColorAccent(), brandAccent, textSecondary)
                ColorSwatch(ViewsRes.strings.resourcesColorSurface(), cardSurface, textSecondary, borderColor = cardBorder)
                ColorSwatch(ViewsRes.strings.resourcesColorChip(), chipSurface, textSecondary)
            }
        }

        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesSectionMedia(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Row(arrangement = Arrangement.spacedBy(12.dp), alignment = Alignment.Center) {
                Image(
                    source = imageResource(ViewsRes.image.theme_badge),
                    modifier = Modifier.size(64.dp, 64.dp),
                    contentScale = ContentScale.Fit,
                    contentDescription = ViewsRes.strings.imageDescThemeBadge(),
                )
                Image(
                    source = imageResource(ViewsRes.image.sample_artwork),
                    modifier = Modifier.size(144.dp, 81.dp),
                    contentScale = ContentScale.Crop,
                    contentDescription = ViewsRes.strings.imageDescHero(),
                )
            }
            Button(onClick = onOpenImages) {
                Text(ViewsRes.strings.resourcesOpenImagesBtn())
            }
        }

        ResourceCard(cardStyle) {
            Text(
                ViewsRes.strings.resourcesSectionFile(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Text(
                aboutText ?: ViewsRes.strings.resourcesFileLoading(),
                textStyle = TextStyle(fontSize = 12.dp, color = textSecondary),
            )
        }
    }
}

@Composable
private fun ResourceCard(cardStyle: StyleSpec, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.padding(12.dp),
        arrangement = Arrangement.spacedBy(6.dp),
        style = cardStyle,
    ) {
        content()
    }
}

@Composable
private fun ColorSwatch(
    label: String,
    color: Color,
    labelColor: Color,
    borderColor: Color? = null,
) {
    Column(arrangement = Arrangement.spacedBy(4.dp), alignment = Alignment.Center) {
        Box(
            modifier = Modifier.size(36.dp, 24.dp),
            style = style {
                background = SolidColor(color)
                cornerRadius = 6.dp
                if (borderColor != null) {
                    borderWidth = 1.dp
                    this.borderColor = borderColor
                }
            },
        ) {}
        Text(label, textStyle = TextStyle(fontSize = 11.dp, color = labelColor))
    }
}
