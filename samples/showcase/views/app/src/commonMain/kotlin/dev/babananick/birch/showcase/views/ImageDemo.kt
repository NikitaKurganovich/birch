package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Image
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.resources.colorResource
import dev.babananick.birch.resources.currentResourceEnvironment
import dev.babananick.birch.resources.imageResource
import dev.babananick.birch.showcase.views.resources.ViewsRes

/** Compact 16x16 PNG red/blue checker (113 bytes) demonstrating [ImageSource.Bytes]. */
private const val EMBEDDED_CHECKER_PNG_B64 =
    "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAOElEQVR42mN87+LynwEJ+NhtQuYybDnkx4BPnomBQjDwBjBaN337T4qf0eWHQxiMpoPRdMDAwAAA3kwcbeLYE5MAAAAASUVORK5CYII="

@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
private val EMBEDDED_CHECKER_PNG: ByteArray = kotlin.io.encoding.Base64.Default.decode(EMBEDDED_CHECKER_PNG_B64)

/**
 * Image support showcase: Birch resources plugin (`imageResource` with light/dark
 * adaptation), embedded byte arrays (`ImageSource.Bytes`), remote links (`ImageSource.Remote`),
 * `ContentScale`, and localized accessibility descriptions.
 */
@Composable
public fun ImageDemo() {
    val cardSurface = colorResource(ViewsRes.color.card_surface)
    val cardBorder = colorResource(ViewsRes.color.card_border)
    val textPrimary = colorResource(ViewsRes.color.text_primary)
    val textSecondary = colorResource(ViewsRes.color.text_secondary)
    val darkMode = currentResourceEnvironment().darkMode

    val cardStyle = style {
        background = SolidColor(cardSurface)
        borderWidth = 1.dp
        borderColor = cardBorder
        cornerRadius = 10.dp
    }

    ScrollableColumn(
        modifier = Modifier.grow(1f).padding(4.dp),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            ViewsRes.strings.imageDemoTitle(),
            textStyle = TextStyle(fontSize = 17.dp, fontWeight = FontWeight.Bold, color = textPrimary),
        )

        Column(
            modifier = Modifier.padding(12.dp),
            arrangement = Arrangement.spacedBy(8.dp),
            style = cardStyle,
        ) {
            Text(
                ViewsRes.strings.imageSectionPlugin(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Image(
                source = imageResource(ViewsRes.image.sample_artwork),
                modifier = Modifier.size(240.dp, 135.dp),
                contentScale = ContentScale.Crop,
                contentDescription = ViewsRes.strings.imageDescHero(),
            )
            Row(arrangement = Arrangement.spacedBy(10.dp), alignment = Alignment.Center) {
                ScaledImageSample(
                    label = ViewsRes.strings.imageScaleFit(),
                    source = imageResource(ViewsRes.image.sample_artwork),
                    widthDp = 128,
                    heightDp = 72,
                    scale = ContentScale.Fit,
                    description = ViewsRes.strings.imageDescFit(),
                    labelColor = textSecondary,
                )
                ScaledImageSample(
                    label = ViewsRes.strings.imageScaleCrop(),
                    source = imageResource(ViewsRes.image.sample_artwork),
                    widthDp = 96,
                    heightDp = 72,
                    scale = ContentScale.Crop,
                    description = ViewsRes.strings.imageDescCrop(),
                    labelColor = textSecondary,
                )
                ScaledImageSample(
                    label = ViewsRes.strings.imageScaleFill(),
                    source = imageResource(ViewsRes.image.sample_artwork),
                    widthDp = 96,
                    heightDp = 72,
                    scale = ContentScale.FillBounds,
                    description = ViewsRes.strings.imageDescFill(),
                    labelColor = textSecondary,
                )
            }
        }

        Column(
            modifier = Modifier.padding(12.dp),
            arrangement = Arrangement.spacedBy(8.dp),
            style = cardStyle,
        ) {
            Text(
                ViewsRes.strings.imageSectionThemeDrawable(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Row(arrangement = Arrangement.spacedBy(12.dp), alignment = Alignment.Center) {
                Image(
                    source = imageResource(ViewsRes.image.theme_badge),
                    modifier = Modifier.size(96.dp, 96.dp),
                    contentScale = ContentScale.Fit,
                    contentDescription = ViewsRes.strings.imageDescThemeBadge(),
                )
                Text(
                    if (darkMode) {
                        ViewsRes.strings.imageThemeBadgeCaptionDark()
                    } else {
                        ViewsRes.strings.imageThemeBadgeCaptionLight()
                    },
                    textStyle = TextStyle(fontSize = 12.dp, color = textSecondary),
                )
            }
        }

        Column(
            modifier = Modifier.padding(12.dp),
            arrangement = Arrangement.spacedBy(8.dp),
            style = cardStyle,
        ) {
            Text(
                ViewsRes.strings.imageSectionBytes(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Row(arrangement = Arrangement.spacedBy(12.dp), alignment = Alignment.Center) {
                Image(
                    source = ImageSource.Bytes(EMBEDDED_CHECKER_PNG),
                    modifier = Modifier.size(64.dp, 64.dp),
                    contentScale = ContentScale.Fit,
                    contentDescription = ViewsRes.strings.imageDescBytes(),
                )
                Image(
                    source = ImageSource.Bytes(EMBEDDED_CHECKER_PNG),
                    modifier = Modifier.size(96.dp, 48.dp),
                    contentScale = ContentScale.FillBounds,
                    contentDescription = ViewsRes.strings.imageDescBytes(),
                )
            }
        }

        Column(
            modifier = Modifier.padding(12.dp),
            arrangement = Arrangement.spacedBy(8.dp),
            style = cardStyle,
        ) {
            Text(
                ViewsRes.strings.imageSectionRemote(),
                textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold, color = textPrimary),
            )
            Image(
                source = ImageSource.Remote(
                    url = "https://t4.ftcdn.net/jpg/08/03/03/03/360_F_803030310_pc6jM9cLb97XQX1JeIo2c8AKIgFFat9u.webp",
                    headers = emptyMap(),
                ),
                modifier = Modifier.size(120.dp, 120.dp),
                contentScale = ContentScale.Crop,
                contentDescription = ViewsRes.strings.imageDescRemote(),
            )
        }

        Spacer(Modifier.size(1.dp, 1.dp))
    }
}

@Composable
private fun ScaledImageSample(
    label: String,
    source: ImageSource,
    widthDp: Int,
    heightDp: Int,
    scale: ContentScale,
    description: String,
    labelColor: dev.babananick.birch.core.ui.Color,
) {
    Column(arrangement = Arrangement.spacedBy(4.dp), alignment = Alignment.Center) {
        Image(
            source = source,
            modifier = Modifier.size(widthDp.dp, heightDp.dp),
            contentScale = scale,
            contentDescription = description,
        )
        Text(label, textStyle = TextStyle(fontSize = 11.dp, color = labelColor))
    }
}
