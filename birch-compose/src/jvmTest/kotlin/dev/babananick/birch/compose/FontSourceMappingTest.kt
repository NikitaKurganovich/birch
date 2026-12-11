@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.babananick.birch.compose

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.Image as BirchImage
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FontSourceMappingTest {

    @Test
    fun fontSourceMappingAndDeviceLocale() = runComposeUiTest {
        var namedFamily: androidx.compose.ui.text.font.FontFamily? = null
        var systemFamily: androidx.compose.ui.text.font.FontFamily? = null
        var handleFamily: androidx.compose.ui.text.font.FontFamily? = null
        var locale: DeviceLocale? = null

        setContent {
            BirchView {
                locale = LocalDeviceLocale.current
                namedFamily = TextStyle(fontSize = 16.dp, fontSource = FontSource.Named("Serif")).toComposeTextStyle().fontFamily
                systemFamily = TextStyle(fontSize = 16.dp, fontSource = FontSource.System(FontFamily.Serif)).toComposeTextStyle().fontFamily
                handleFamily = TextStyle(fontSize = 16.dp, fontSource = FontSource.PlatformHandle("ignored")).toComposeTextStyle().fontFamily
                BirchImage(
                    source = ImageSource.PlatformHandle(ImageBitmap(2, 2)),
                    contentDescription = "handle-image",
                )
            }
        }

        assertNotNull(namedFamily)
        assertNotNull(systemFamily)
        assertNotNull(handleFamily)
        assertNotEquals(namedFamily, systemFamily)
        assertEqualsLocale(locale)
        onNodeWithContentDescription("handle-image").assertExists()
    }

    private fun assertEqualsLocale(locale: DeviceLocale?) {
        assertNotNull(locale)
        assertTrue(locale.preferredTags.isNotEmpty(), "host locale tags must not be empty")
        assertTrue(
            locale.preferredTags.first() == Locale.getDefault().toLanguageTag() ||
                locale.preferredTags.first().startsWith(Locale.getDefault().language),
            "expected JVM default locale tag, got ${locale.preferredTags}",
        )
    }
}
