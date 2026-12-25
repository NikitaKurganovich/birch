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
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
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
        testScheduler.runCurrent()
        assertEquals("42 pts pour Alice, eh", rendered)

        provided.value = ResourceEnvironment(localeTags = listOf("fr-FR"))
        testScheduler.runCurrent()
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
        testScheduler.runCurrent()
        assertEquals("Bonjour", text)

        deviceTheme.value = DeviceTheme.Dark
        testScheduler.runCurrent()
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
        assertEquals(1.toByte(), fileBytes!![0])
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

    private var stringRecompositionCount = 0
    private var colorRecompositionCount = 0

    @Composable
    private fun renderStringMissing() {
        stringResource(StringResource("nope"))
    }

    @Test
    fun themeChangeDoesNotRecomposeStringScopeAndLocaleChangeDoesNotRecomposeColorScope() = runTest {
        val deviceLocale = mutableStateOf(DeviceLocale(listOf("en")))
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val runtime = testRuntime(deviceLocale = deviceLocale, deviceTheme = deviceTheme)
        val catalog = ResourceCatalog(strings = mapOf("hello" to mapOf("en" to "Hello", "fr" to "Bonjour")))
        val media = ResourceMediaCatalog(
            colors = mapOf("brand" to LightDarkResource(light = Color.Black, dark = Color.White)),
        )
        val incString = { stringRecompositionCount += 1 }
        val incColor = { colorRecompositionCount += 1 }
        stringRecompositionCount = 0
        colorRecompositionCount = 0
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides catalog,
                LocalResourceMediaCatalog provides media,
            ) {
                IsolatedStringScope(incString)
                IsolatedColorScope(incColor)
            }
        }
        try {
            assertEquals(1, stringRecompositionCount)
            assertEquals(1, colorRecompositionCount)

            deviceTheme.value = DeviceTheme.Dark
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            testScheduler.runCurrent()
            assertEquals(1, stringRecompositionCount, "theme change must not recompose stringResource scope")
            assertEquals(2, colorRecompositionCount, "theme change must recompose colorResource scope")

            deviceLocale.value = DeviceLocale(listOf("fr"))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            testScheduler.runCurrent()
            assertEquals(2, stringRecompositionCount, "locale change must recompose stringResource scope")
            assertEquals(2, colorRecompositionCount, "locale change must not recompose colorResource scope")
        } finally {
            mount.dispose()
        }
    }

    @Test
    fun resourceMediaCatalogEqualsAndHashCodeCompareFileBytesByContent() {
        val first = ResourceMediaCatalog(files = mapOf("a" to byteArrayOf(1, 2, 3)))
        val second = ResourceMediaCatalog(files = mapOf("a" to byteArrayOf(1, 2, 3)))
        val different = ResourceMediaCatalog(files = mapOf("a" to byteArrayOf(1, 2, 4)))
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertTrue(first != different)
    }

    @Test
    fun moduleAnchoredMediaResourcesResolveIndependently() = runTest {
        val runtime = testRuntime()
        val fontA = FontSource.System(dev.babananick.birch.core.ui.FontFamily.Default)
        val fontB = FontSource.System(dev.babananick.birch.core.ui.FontFamily.Serif)
        val imgA = ImageSource.LocalFile("a.png")
        val imgB = ImageSource.LocalFile("b.png")
        val dImgA = ImageSource.LocalFile("da.png")
        val dImgB = ImageSource.LocalFile("db.png")
        val media = ResourceMediaCatalog(
            colors = mapOf(
                resourceCatalogKey("com.a", "brand") to LightDarkResource(Color.Black),
                resourceCatalogKey("com.b", "brand") to LightDarkResource(Color.White),
            ),
            images = mapOf(
                resourceCatalogKey("com.a", "icon") to LightDarkResource(imgA),
                resourceCatalogKey("com.b", "icon") to LightDarkResource(imgB),
            ),
            densityImages = mapOf(
                resourceCatalogKey("com.a", "badge") to LightDarkResource(mapOf(1f to dImgA)),
                resourceCatalogKey("com.b", "badge") to LightDarkResource(mapOf(1f to dImgB)),
            ),
            fonts = mapOf(
                resourceCatalogKey("com.a", "body") to fontA,
                resourceCatalogKey("com.b", "body") to fontB,
            ),
            files = mapOf(
                resourceCatalogKey("com.a", "cfg") to byteArrayOf(10),
                resourceCatalogKey("com.b", "cfg") to byteArrayOf(20),
            ),
        )
        var colorA: Color? = null
        var colorB: Color? = null
        var imageA: ImageSource? = null
        var imageB: ImageSource? = null
        var dImageA: ImageSource? = null
        var dImageB: ImageSource? = null
        var resolvedFontA: FontSource? = null
        var resolvedFontB: FontSource? = null
        var fileA: ByteArray? = null
        var fileB: ByteArray? = null
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(LocalResourceMediaCatalog provides media) {
                colorA = colorResource(ColorResource("brand", moduleAnchor = "com.a"))
                colorB = colorResource(ColorResource("brand", moduleAnchor = "com.b"))
                imageA = imageResource(DrawableResource("icon", moduleAnchor = "com.a"))
                imageB = imageResource(DrawableResource("icon", moduleAnchor = "com.b"))
                dImageA = imageResource(DrawableResource("badge", moduleAnchor = "com.a"))
                dImageB = imageResource(DrawableResource("badge", moduleAnchor = "com.b"))
                resolvedFontA = fontResource(FontResource("body", moduleAnchor = "com.a"))
                resolvedFontB = fontResource(FontResource("body", moduleAnchor = "com.b"))
                fileA = fileBytesResource(FileResource("cfg", moduleAnchor = "com.a"))
                fileB = fileBytesResource(FileResource("cfg", moduleAnchor = "com.b"))
            }
        }
        assertEquals(Color.Black, colorA)
        assertEquals(Color.White, colorB)
        assertEquals(imgA, imageA)
        assertEquals(imgB, imageB)
        assertEquals(dImgA, dImageA)
        assertEquals(dImgB, dImageB)
        assertEquals(fontA, resolvedFontA)
        assertEquals(fontB, resolvedFontB)
        assertEquals(listOf(10.toByte()), fileA?.toList())
        assertEquals(listOf(20.toByte()), fileB?.toList())
        mount.dispose()
    }

    @Test
    fun imageResourceIgnoresInvalidDensityKeys() = runTest {
        val runtime = testRuntime()
        val valid = ImageSource.LocalFile("valid.png")
        val invalid = ImageSource.LocalFile("invalid.png")
        val media = ResourceMediaCatalog(
            densityImages = mapOf(
                "logo" to LightDarkResource(
                    mapOf(
                        Float.NaN to invalid,
                        0f to invalid,
                        -2f to invalid,
                        2f to valid,
                    ),
                ),
            ),
        )
        var resolved: ImageSource? = null
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceMediaCatalog provides media,
                LocalResourceEnvironment provides ResourceEnvironment(densityScale = 1f),
            ) {
                resolved = imageResource(DrawableResource("logo"))
            }
        }
        assertEquals(valid, resolved)
        mount.dispose()
    }

    @Test
    fun fileBytesResourceReturnsStableReferenceAcrossUnrelatedRecompositions() = runTest {
        val runtime = testRuntime()
        val media = ResourceMediaCatalog(files = mapOf("cfg" to byteArrayOf(1, 2, 3)))
        val tick = mutableStateOf(0)
        val observed = mutableListOf<ByteArray?>()
        val mount = runtime.mount(NoOpWidgetFactory) {
            CompositionLocalProvider(LocalResourceMediaCatalog provides media) {
                @Suppress("UNUSED_VARIABLE")
                val currentTick = tick.value
                observed += fileBytesResource(FileResource("cfg"))
            }
        }
        tick.value = 1
        testScheduler.runCurrent()
        assertEquals(2, observed.size)
        assertTrue(observed[0] === observed[1], "fileBytesResource must return a stable reference across recompositions")
        mount.dispose()
    }
}

@Composable
private fun IsolatedStringScope(onRecompose: () -> Unit) {
    onRecompose()
    stringResource(StringResource("hello"))
}

@Composable
private fun IsolatedColorScope(onRecompose: () -> Unit) {
    onRecompose()
    colorResource(ColorResource("brand"))
}

private fun TestScope.testRuntime(
    deviceLocale: androidx.compose.runtime.MutableState<DeviceLocale> = mutableStateOf(DeviceLocale(listOf("en"))),
    deviceTheme: androidx.compose.runtime.MutableState<DeviceTheme> = mutableStateOf(DeviceTheme.Light),
): BirchRuntime = BirchRuntime(
    // Confine composition and snapshot notifications to TestScope's StandardTestDispatcher
    // so background Dispatchers.IO reads (e.g. fileBytesResource) cannot resume Recomposer off-thread.
    mainDispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher,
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
