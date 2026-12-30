package dev.babananick.birch.showcase.views

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchContainerNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.BirchImageNode
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.resources.ResourceEnvironment
import dev.babananick.birch.resources.pluralTranslations
import dev.babananick.birch.resources.resolvePlural
import dev.babananick.birch.resources.resolveString
import dev.babananick.birch.resources.resolveStringArray
import dev.babananick.birch.resources.stringArrayTranslations
import dev.babananick.birch.resources.stringTranslations
import dev.babananick.birch.showcase.views.resources.ViewsRes
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ViewsResourcesDemoTest {

    @Test
    fun catalogResolvesAllLocalesBcp47FallbackAndCldrPlurals() {
        val welcome = assertNotNull(
            ViewsRes.catalog.stringTranslations(ViewsRes.string.resources_welcome_formatted),
        )
        assertEquals(
            "Welcome, Ada! Build #51 (4.2 ms frame)",
            resolveString(welcome, ResourceEnvironment(listOf("en")), listOf("Ada", 51L, 4.2)),
        )
        assertEquals(
            "Allô, Ada ! Version #51 (4.2 ms)",
            resolveString(welcome, ResourceEnvironment(listOf("fr-CA")), listOf("Ada", 51L, 4.2)),
        )
        assertEquals(
            "Bienvenue, Ada ! Build #51 (4.2 ms)",
            resolveString(welcome, ResourceEnvironment(listOf("fr-FR")), listOf("Ada", 51L, 4.2)),
        )
        assertEquals(
            "#51 ビルド (4.2 ms) へようこそ、Ada さん！",
            resolveString(welcome, ResourceEnvironment(listOf("ja")), listOf("Ada", 51L, 4.2)),
        )

        // fr-CA inherits un-overridden keys from fr.
        val tabImages = assertNotNull(ViewsRes.catalog.stringTranslations(ViewsRes.string.tab_images))
        assertEquals("Images", resolveString(tabImages, ResourceEnvironment(listOf("fr-CA"))))
        val openBtn = assertNotNull(ViewsRes.catalog.stringTranslations(ViewsRes.string.resources_open_images_btn))
        assertEquals("Ouvrir Démo Images", resolveString(openBtn, ResourceEnvironment(listOf("fr-CA"))))

        // Russian CLDR plural categories: one(1, 21), few(2), many(0, 5).
        val plurals = assertNotNull(
            ViewsRes.catalog.pluralTranslations(ViewsRes.plural.downloaded_files),
        )
        assertEquals("0 файлов упаковано", resolvePlural(plurals, 0, ResourceEnvironment(listOf("ru")), listOf(0)))
        assertEquals("1 файл упакован", resolvePlural(plurals, 1, ResourceEnvironment(listOf("ru")), listOf(1)))
        assertEquals("2 файла упакованы", resolvePlural(plurals, 2, ResourceEnvironment(listOf("ru")), listOf(2)))
        assertEquals("5 файлов упаковано", resolvePlural(plurals, 5, ResourceEnvironment(listOf("ru")), listOf(5)))
        assertEquals("21 файл упакован", resolvePlural(plurals, 21, ResourceEnvironment(listOf("ru")), listOf(21)))

        val platforms = assertNotNull(
            ViewsRes.catalog.stringArrayTranslations(ViewsRes.stringArray.supported_platforms),
        )
        assertEquals(
            listOf("Android", "iOS", "Web (JS/Wasm)", "Escritorio (GTK4)"),
            resolveStringArray(platforms, ResourceEnvironment(listOf("es"))),
        )
    }

    @Test
    fun mediaCatalogShipsExpectedColorsAndDrawables() {
        val media = ViewsRes.mediaCatalog
        val accent = media.colorFor(ViewsRes.color.brand_accent)
        assertNotNull(accent)
        assertEquals(Color(0xFF3D5AFEu), accent.light)
        assertEquals(Color(0xFF82B1FFu), accent.dark)

        val artwork = media.imageFor(ViewsRes.image.sample_artwork)
        assertNotNull(artwork)
        val badge = media.imageFor(ViewsRes.image.theme_badge)
        assertNotNull(badge)
        assertNotNull(badge.dark, "theme_badge must ship distinct light and dark variants")
        assertNotEquals(badge.light, badge.dark)
    }

    @Test
    fun viewsShowcaseRecomposesLocaleThemePluralsAndTabsWithoutStaleClosures() = runTest {
        val deviceLocale = mutableStateOf(DeviceLocale(listOf("en")))
        withViewsShowcase(deviceLocale) { root, pump ->
            // Initial render starts on Resources tab in English / Light mode.
            assertTrue(collectTexts(root).any { it == "Birch Resources & Localization" })
            assertTrue(collectTexts(root).any { it == "1 file packaged" })
            val initialImages = collectImages(root).map { it.source }
            assertTrue(initialImages.isNotEmpty(), "ResourcesDemo must render plugin drawables")

            // Switch to Russian via the UI button and verify plural & UI labels recompose.
            clickButtonLabeled(root, "RU")
            pump()
            assertTrue(collectTexts(root).any { it == "Ресурсы и Локализация Birch" })
            assertTrue(collectTexts(root).any { it == "1 файл упакован" })

            // Click plural preset buttons (+ and presets) to verify fresh closures after recomposition.
            clickButtonLabeled(root, "2")
            pump()
            assertTrue(collectTexts(root).any { it == "2 файла упакованы" })
            clickButtonLabeled(root, "5")
            pump()
            assertTrue(collectTexts(root).any { it == "5 файлов упаковано" })

            // Switch to FR-CA and verify partial override + fr fallback.
            clickButtonLabeled(root, "FR-CA")
            pump()
            assertTrue(
                collectTexts(root).any { it.contains("Variante canadienne-française") },
                "Expected fr-CA regional note",
            )
            assertTrue(collectTexts(root).any { it == "Ouvrir Démo Images" })

            // Switch to Dark mode and verify theme_badge drawable updates in ImageDemo.
            clickButtonLabeled(root, "Ouvrir Démo Images")
            pump()
            assertTrue(collectTexts(root).any { it.contains("Plugin Birch Resources") })
            val lightTabImages = collectImages(root).map { it.source }
            assertTrue(lightTabImages.size >= 6, "Expected artwork variants, badge, bytes, and remote images")

            clickButtonLabeled(root, "Sombre")
            pump()
            assertTrue(collectTexts(root).any { it.contains("drawable-night/theme_badge.png") })
            val darkTabImages = collectImages(root).map { it.source }
            assertNotEquals(lightTabImages, darkTabImages, "Adaptive drawable must swap on dark mode toggle")

            // Switch back to Auto locale and jump tabs repeatedly without orphan nodes or leaks.
            clickButtonLabeled(root, "Auto")
            pump()
            deviceLocale.value = DeviceLocale(listOf("ja"))
            pump()
            assertTrue(collectTexts(root).any { it.contains("画像 — Birch Resources") })

            clickButtonLabeled(root, "リスト")
            pump()
            assertTrue(collectTexts(root).any { it.startsWith("Lazy demo") })

            clickButtonLabeled(root, "リソース")
            pump()
            assertTrue(collectTexts(root).any { it == "Birch リソース & ローカライズ" })
        }
    }

    @Test
    fun viewsShowcaseTextFieldsEditTransformAndDisposeOnTabChange() = runTest {
        withViewsShowcase(mutableStateOf(DeviceLocale(listOf("ja")))) { root, pump ->
            clickButtonLabeled(root, "テキストフィールド")
            pump()
            val fields = collectTextFields(root)
            assertEquals(6, fields.size)
            val editors = fields.associateBy { it.contentDescription }
            val name = editors.getValue("Display name")
            val email = editors.getValue("Email address")
            val password = editors.getValue("Password")
            val phone = editors.getValue("US phone number")
            val amount = editors.getValue("Amount in US dollars")
            val notes = editors.getValue("Delivery notes")
            assertEquals("Ada Lovelace", name.value)
            assertEquals("4155550132", phone.value)
            assertEquals("(415) 555-0132", phone.displayedText)
            assertEquals("1250.50", amount.value)
            assertEquals("1,250.50", amount.displayedText)
            assertTrue("$" in collectTexts(root))

            phone.edit("+1 (234) 567-8901 ext")
            amount.edit("-$98x765.4.321")
            pump()
            assertEquals("1234567890", phone.value)
            assertEquals("(123) 456-7890", phone.displayedText)
            assertEquals("98765.43", amount.value)
            assertEquals("98,765.43", amount.displayedText)
            amount.edit("1234567890123.45")
            pump()
            assertEquals("123456789012", amount.value)
            assertEquals("123,456,789,012", amount.displayedText)

            val emailError = "Enter an email address such as ada@example.com."
            val emailSuccess = "Email format looks good."
            assertTrue(email.isError)
            assertTrue(emailError in collectTexts(root))
            email.edit("ada@example.com")
            pump()
            assertEquals("ada@example.com", email.value)
            assertFalse(email.isError)
            assertTrue(emailSuccess in collectTexts(root))
            assertFalse(emailError in collectTexts(root))
            email.edit("ada@example")
            pump()
            assertTrue(email.isError)
            assertTrue(emailError in collectTexts(root))
            assertFalse(emailSuccess in collectTexts(root))

            val passwordSelection = TextRange(2, 5)
            password.edit("new-secret", passwordSelection)
            pump()
            val maskedPassword = "•".repeat("new-secret".length)
            assertEquals(maskedPassword, password.displayedText)
            clickButtonLabeled(root, "Show password")
            pump()
            assertSame(password, collectTextFields(root).single { it.contentDescription == "Password" })
            assertEquals("new-secret", password.value)
            assertEquals("new-secret", password.displayedText)
            assertEquals(passwordSelection, password.selection)
            clickButtonLabeled(root, "Hide password")
            pump()
            assertSame(password, collectTextFields(root).single { it.contentDescription == "Password" })
            assertEquals("new-secret", password.value)
            assertEquals(maskedPassword, password.displayedText)
            assertEquals(passwordSelection, password.selection)

            assertFalse(notes.singleLine)
            assertEquals(2, notes.minLines)
            assertEquals(4, notes.maxLines)
            val deliveryInstructions = "Ring the bell.\nLeave the package at the front desk."
            notes.edit(deliveryInstructions)
            pump()
            assertEquals(deliveryInstructions, notes.value)

            clickButtonLabeled(root, "リソース")
            pump()
            assertTrue("Birch リソース & ローカライズ" in collectTexts(root))
            assertTrue(collectTextFields(root).isEmpty())
            assertTrue(fields.all { it.disposal.disposed })
        }
    }

    private fun TestScope.withViewsShowcase(
        deviceLocale: State<DeviceLocale>,
        test: (BirchNode, () -> Unit) -> Unit,
    ) {
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val clock = TestPulseClock()
        val runtime = BirchRuntime(
            // Confine composition and snapshot notifications to TestScope's StandardTestDispatcher
            // so background Dispatchers.IO reads (e.g. fileBytesResource) cannot resume Recomposer off-thread.
            mainDispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher,
            frameClock = clock,
            deviceLocale = deviceLocale,
            deviceTheme = deviceTheme,
        )
        val factory = RecordingWidgetFactory()
        val mount = runtime.mount(factory) {
            ViewsShowcaseApp()
        }
        val root = factory.rootNode
        fun pump() {
            Snapshot.sendApplyNotifications()
            testScheduler.runCurrent()
            clock.pumpFrames(maxFrames = 16) {
                Snapshot.sendApplyNotifications()
                testScheduler.runCurrent()
            }
        }
        try {
            pump()
            test(root, ::pump)
        } finally {
            mount.dispose()
        }
        assertTrue(factory.createdNodes.all { it.disposed }, "All created nodes must be disposed on unmount")
    }
}

private fun clickButtonLabeled(root: BirchNode, label: String) {
    val buttons = collectButtons(root)
    val match = buttons.firstOrNull { btn ->
        collectTexts(btn).any { it == label }
    } ?: error("Button with label '$label' not found; texts=${collectTexts(root)}")
    val click = match.onClick
    click()
}

private fun collectButtons(node: BirchNode): List<BirchButtonNode> = buildList {
    if (node is BirchButtonNode) add(node)
    if (node is BirchContainerNode) {
        for (child in node.children) addAll(collectButtons(child))
    }
}

private fun collectTexts(node: BirchNode): List<String> = buildList {
    if (node is BirchTextNode) add(node.text)
    if (node is BirchContainerNode) {
        for (child in node.children) addAll(collectTexts(child))
    }
}

private fun collectImages(node: BirchNode): List<BirchImageNode> = buildList {
    if (node is BirchImageNode) add(node)
    if (node is BirchContainerNode) {
        for (child in node.children) addAll(collectImages(child))
    }
}

private fun collectTextFields(node: BirchNode): List<RecordingTextField> = buildList {
    if (node is RecordingTextField) add(node)
    if (node is BirchContainerNode) {
        for (child in node.children) addAll(collectTextFields(child))
    }
}

private class RecordingTextField(val disposal: RecordingWidgetFactory.TrackedDisposals) : BirchTextFieldNode() {
    val displayedText: String
        get() = visualTransformation.filter(value).text

    fun edit(proposedText: String, proposedSelection: TextRange = TextRange(proposedText.length)) {
        val previousSelection = selection ?: TextRange(value.length)
        val (acceptedText, acceptedSelection) = TextFieldBuffer.prepareUserEdit(
            value, previousSelection, proposedText, proposedSelection, inputTransformation, singleLine,
        )
        if (acceptedText != value) onValueChange(acceptedText)
        if (acceptedSelection != previousSelection) onSelectionChange?.invoke(acceptedSelection)
    }

    override fun onRemoved() {
        disposal.disposed = true
        super.onRemoved()
    }
}

private class TestPulseClock : FramePulseClock() {
    private var nowNanos: Long = 0L

    fun pumpFrames(maxFrames: Int = 16, stepNanos: Long = 16_000_000L, drain: () -> Unit = {}): Int {
        var count = 0
        while (hasWaiters) {
            if (count >= maxFrames) {
                throw AssertionError("Recomposition exceeded frame budget of $maxFrames frames")
            }
            nowNanos += stepNanos
            pulse(nowNanos)
            drain()
            count++
        }
        return count
    }
}

private class RecordingWidgetFactory : WidgetFactory {
    class TrackedDisposals {
        var disposed: Boolean = false
    }

    val createdNodes = mutableListOf<TrackedDisposals>()
    lateinit var rootNode: BirchRootNode
        private set

    override fun root(): BirchRootNode = object : BirchRootNode() {}.also { rootNode = it }
    override fun box(): BirchBoxNode = trackedBox()
    override fun column(): BirchColumnNode = trackedColumn()
    override fun row(): BirchRowNode = trackedRow()
    override fun flowRow(): BirchFlowRowNode = trackedFlowRow()
    override fun flowColumn(): BirchFlowColumnNode = trackedFlowColumn()
    override fun layout(): BirchLayoutNode = trackedLayout()
    override fun scrollColumn(): BirchScrollNode = trackedScroll()
    override fun lazyList(): BirchLazyListNode = trackedLazy()
    override fun text(): BirchTextNode = trackedText()
    override fun textField(): BirchTextFieldNode =
        RecordingTextField(TrackedDisposals().also { createdNodes += it })
    override fun button(): BirchButtonNode = trackedButton()
    override fun switch(): BirchSwitchNode = trackedSwitch()
    override fun checkbox(): BirchCheckboxNode = trackedCheckbox()
    override fun radioButton(): BirchRadioButtonNode = trackedRadio()
    override fun spacer(): BirchSpacerNode = trackedSpacer()
    override fun image(): BirchImageNode = trackedImage()

    private fun trackedBox(): BirchBoxNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchBoxNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedColumn(): BirchColumnNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchColumnNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedRow(): BirchRowNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchRowNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedFlowRow(): BirchFlowRowNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchFlowRowNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedFlowColumn(): BirchFlowColumnNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchFlowColumnNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedLayout(): BirchLayoutNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchLayoutNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedScroll(): BirchScrollNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchScrollNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedLazy(): BirchLazyListNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchLazyListNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedText(): BirchTextNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchTextNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedButton(): BirchButtonNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchButtonNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedSwitch(): BirchSwitchNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchSwitchNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedCheckbox(): BirchCheckboxNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchCheckboxNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedRadio(): BirchRadioButtonNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchRadioButtonNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedSpacer(): BirchSpacerNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchSpacerNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }

    private fun trackedImage(): BirchImageNode {
        val state = TrackedDisposals().also { createdNodes += it }
        return object : BirchImageNode() {
            override fun onRemoved() {
                state.disposed = true
                super.onRemoved()
            }
        }
    }
}
