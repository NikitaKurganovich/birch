package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ResourcesTest {
    @Test
    fun derivesLocaleDarkModeDensityFromBirch() = runTest {
        val deviceLocale = mutableStateOf(DeviceLocale(listOf("fr-CA", "en-US")))
        val deviceTheme = mutableStateOf(DeviceTheme.Dark)
        val runtime = testRuntime(deviceLocale = deviceLocale, deviceTheme = deviceTheme)
        var observed: ResourceEnvironment? = null
        val mount = runtime.mount(NoOpWidgetFactory) {
            observed = currentResourceEnvironment()
        }
        assertEquals(ResourceEnvironment(listOf("fr-CA", "en-US"), darkMode = true), observed)

        val rest = runtime.mount(NoOpWidgetFactory) { /* no-op */ }
        rest.dispose()
        mount.dispose()
    }

    @Test
    fun explicitLocalResourceEnvironmentWinsAndDensityLocalAppliesWhenDerived() = runTest {
        val runtime = testRuntime()
        var explicit: ResourceEnvironment? = null
        var derivedDensity: ResourceEnvironment? = null
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(LocalResourceDensityScale provides 3f) {
                derivedDensity = currentResourceEnvironment()
                CompositionLocalProvider(
                    LocalResourceEnvironment provides ResourceEnvironment(
                        localeTags = listOf("de-DE"),
                        darkMode = true,
                        densityScale = 2f,
                    ),
                ) {
                    explicit = currentResourceEnvironment()
                }
            }
        }
        assertEquals(3f, derivedDensity?.densityScale)
        assertEquals(ResourceEnvironment(listOf("de-DE"), darkMode = true, densityScale = 2f), explicit)
        mount.dispose()
    }

    @Test
    fun stringResourceUsesCatalogLocaleArgsAndRecomposesWhenEnvironmentChanges() = runTest {
        val runtime = testRuntime()
        val provided = mutableStateOf<ResourceEnvironment?>(ResourceEnvironment(localeTags = listOf("en")))
        val catalog = ResourceCatalog(
            strings = mapOf(
                "welcome" to mapOf(
                    "en" to "Hello, %1\$s! (%2\$d pts)",
                    "fr" to "%2\$d pts pour %1\$s",
                    "fr-CA" to "%2\$d pts pour %1\$s, eh",
                ),
            ),
        )
        var rendered = ""
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides catalog,
                LocalResourceEnvironment provides provided.value,
            ) {
                rendered = stringResource(StringResource("welcome"), "Alice", 42)
            }
        }
        assertEquals("Hello, Alice! (42 pts)", rendered)

        provided.value = ResourceEnvironment(localeTags = listOf("fr-CA"))
        kotlinx.coroutines.yield()
        assertEquals("42 pts pour Alice, eh", rendered)

        provided.value = ResourceEnvironment(localeTags = listOf("fr-FR"))
        kotlinx.coroutines.yield()
        assertEquals("42 pts pour Alice", rendered)
        mount.dispose()
    }

    @Test
    fun deviceLocaleAndThemeSwapsRecomposeStringAndColorResources() = runTest {
        val deviceLocale = mutableStateOf(DeviceLocale(listOf("en")))
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val runtime = testRuntime(deviceLocale = deviceLocale, deviceTheme = deviceTheme)
        val catalog = ResourceCatalog(
            strings = mapOf(
                "greeting" to mapOf("en" to "Hello", "fr" to "Bonjour"),
            ),
        )
        val media = ResourceMediaCatalog(
            colors = mapOf(
                "brand" to LightDarkResource(light = Color.Black, dark = Color.White),
            ),
        )
        var text = ""
        var color: Color? = null
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides catalog,
                LocalResourceMediaCatalog provides media,
            ) {
                text = stringResource(StringResource("greeting"))
                color = colorResource(ColorResource("brand"))
            }
        }
        assertEquals("Hello", text)
        assertEquals(Color.Black, color)

        deviceLocale.value = DeviceLocale(listOf("fr"))
        kotlinx.coroutines.yield()
        assertEquals("Bonjour", text)

        deviceTheme.value = DeviceTheme.Dark
        kotlinx.coroutines.yield()
        assertEquals(Color.White, color)
        mount.dispose()
    }

    @Test
    fun pluralStringResourceAndStringArrayResource() = runTest {
        val runtime = testRuntime()
        val catalog = ResourceCatalog(
            plurals = mapOf(
                "apples" to mapOf(
                    "en" to mapOf(PluralCategory.One to "%1\$d apple", PluralCategory.Other to "%1\$d apples"),
                    "fr" to mapOf(PluralCategory.One to "%1\$d pomme", PluralCategory.Other to "%1\$d pommes"),
                ),
            ),
            stringArrays = mapOf("colors" to mapOf("en" to listOf("Red"), "fr" to listOf("Rouge", "Bleu"))),
        )
        var one = ""
        var many = ""
        var colors: List<String> = emptyList()
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides catalog,
                LocalResourceEnvironment provides ResourceEnvironment(localeTags = listOf("fr-CA")),
            ) {
                one = pluralStringResource(PluralResource("apples"), quantity = 1, args = arrayOf<Any?>(1))
                many = pluralStringResource(PluralResource("apples"), quantity = 2, args = arrayOf<Any?>(2))
                colors = stringArrayResource(StringArrayResource("colors"))
            }
        }
        assertEquals("1 pomme", one)
        assertEquals("2 pommes", many)
        assertEquals(listOf("Rouge", "Bleu"), colors)
        mount.dispose()
    }

    @Test
    fun colorImageFontAndFileResources() = runTest {
        val runtime = testRuntime()
        val lightImage = ImageSource.LocalFile("light.png")
        val darkImage = ImageSource.LocalFile("dark.png")
        val font = FontSource.Named("Inter SemiBold")
        val originalBytes = byteArrayOf(1, 2, 3)
        val media = ResourceMediaCatalog(
            colors = mapOf(
                "brand" to LightDarkResource(light = Color.Black, dark = Color.White),
            ),
            images = mapOf("logo" to LightDarkResource(light = lightImage, dark = darkImage)),
            fonts = mapOf("body" to font),
            files = mapOf("onboarding" to originalBytes),
        )
        var lightColor: Color? = null
        var darkColor: Color? = null
        var lightLogo: ImageSource? = null
        var darkLogo: ImageSource? = null
        var bodyFont: FontSource? = null
        var fileBytes: ByteArray? = null
        var missingFile = false
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceMediaCatalog provides media,
                LocalResourceEnvironment provides ResourceEnvironment(darkMode = false),
            ) {
                lightColor = colorResource(ColorResource("brand"))
                lightLogo = imageResource(DrawableResource("logo"))
                bodyFont = fontResource(FontResource("body"))
                fileBytes = fileBytesResource(FileResource("onboarding"))
                missingFile = false
                CompositionLocalProvider(LocalResourceEnvironment provides ResourceEnvironment(darkMode = true)) {
                    darkColor = colorResource(ColorResource("brand"))
                    darkLogo = imageResource(DrawableResource("logo"))
                }
                missingFile = fileBytesResource(FileResource("missing")) == null
            }
        }
        assertEquals(Color.Black, lightColor)
        assertEquals(Color.White, darkColor)
        assertEquals(lightImage, lightLogo)
        assertEquals(darkImage, darkLogo)
        assertEquals(font, bodyFont)
        assertEquals(listOf(1.toByte(), 2.toByte(), 3.toByte()), fileBytes?.toList())
        assertTrue(missingFile)
        originalBytes[0] = 99
        mount.dispose()
    }

    @Test
    fun imageResourceSelectsDensityAndDarkVariants() = runTest {
        val runtime = testRuntime()
        val mdpi = ImageSource.LocalFile("logo-mdpi.png")
        val xhdpi = ImageSource.LocalFile("logo-xhdpi.png")
        val darkXhdpi = ImageSource.LocalFile("logo-xhdpi-dark.png")
        val media = ResourceMediaCatalog(
            densityImages = mapOf(
                "logo" to LightDarkResource(
                    light = mapOf(1f to mdpi, 2f to xhdpi),
                    dark = mapOf(1f to mdpi, 2f to darkXhdpi),
                ),
            ),
        )
        var light: ImageSource? = null
        var dark: ImageSource? = null
        var highDensity: ImageSource? = null
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceMediaCatalog provides media,
                LocalResourceEnvironment provides ResourceEnvironment(densityScale = 1.5f),
            ) {
                light = imageResource(DrawableResource("logo"))
                CompositionLocalProvider(
                    LocalResourceEnvironment provides ResourceEnvironment(
                        darkMode = true,
                        densityScale = 2f,
                    ),
                ) {
                    dark = imageResource(DrawableResource("logo"))
                }
                CompositionLocalProvider(
                    LocalResourceEnvironment provides ResourceEnvironment(densityScale = 3f),
                ) {
                    highDensity = imageResource(DrawableResource("logo"))
                }
            }
        }
        assertEquals(xhdpi, light)
        assertEquals(darkXhdpi, dark)
        assertEquals(xhdpi, highDensity)
        mount.dispose()
    }

    @Test
    fun missingMediaResourcesFailClearly() = runTest {
        val runtime = testRuntime()
        assertFailsWith<IllegalStateException> {
            runtime.mount(NoOpWidgetFactory) { colorResource(ColorResource("nope")) }.dispose()
        }
    }

    @Test
    fun missingResourcesAndMissingLocalesFailClearly() = runTest {
        val runtime = testRuntime()
        assertFailsWith<IllegalStateException> {
            runtime.mount(NoOpWidgetFactory) { renderStringMissing() }.dispose()
        }
    }

    @Test
    fun lenientPolicyRendersTheKeyInsteadOfThrowing() = runTest {
        val runtime = testRuntime()
        val rendered = mutableListOf<String>()
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(LocalResourceMissingPolicy provides ResourceMissingPolicy.Lenient) {
                rendered += stringResource(StringResource("nope"))
            }
        }
        mount.dispose()
        assertEquals(listOf("nope"), rendered)
    }

    @Composable
    private fun renderStringMissing() {
        stringResource(StringResource("nope"))
    }
}

private fun testRuntime(
    deviceLocale: androidx.compose.runtime.MutableState<DeviceLocale> = mutableStateOf(DeviceLocale(listOf("en"))),
    deviceTheme: androidx.compose.runtime.MutableState<DeviceTheme> = mutableStateOf(DeviceTheme.Light),
): BirchRuntime = BirchRuntime(
    mainDispatcher = Dispatchers.Unconfined,
    frameClock = NoOpFrameClock,
    deviceLocale = deviceLocale,
    deviceTheme = deviceTheme,
)

private object NoOpFrameClock : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
}

private object NoOpWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = object : BirchRootNode() {}
    override fun box(): BirchBoxNode = object : BirchBoxNode() {}
    override fun column(): BirchColumnNode = object : BirchColumnNode() {}
    override fun row(): BirchRowNode = object : BirchRowNode() {}
    override fun scrollColumn(): BirchScrollNode = object : BirchScrollNode() {}
    override fun lazyList(): BirchLazyListNode = object : BirchLazyListNode() {}
    override fun text(): BirchTextNode = object : BirchTextNode() {}
    override fun button(): BirchButtonNode = object : BirchButtonNode() {}
    override fun switch(): BirchSwitchNode = object : BirchSwitchNode() {}
    override fun checkbox(): BirchCheckboxNode = object : BirchCheckboxNode() {}
    override fun radioButton(): BirchRadioButtonNode = object : BirchRadioButtonNode() {}
    override fun spacer(): BirchSpacerNode = object : BirchSpacerNode() {}
}
