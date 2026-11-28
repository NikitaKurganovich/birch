package birch.interop

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchRuntime
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.lazy.BirchLazyListNode
import birch.core.style.BirchPresetThemes
import birch.core.style.DeviceTheme
import birch.core.style.LocalBirchTheme
import birch.core.style.LocalDeviceTheme
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.padding
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class InteropManualFrameClock : MonotonicFrameClock {
    private val channel = Channel<Long>(Channel.UNLIMITED)
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(channel.receive())
    suspend fun sendFrame(nanos: Long = 0L) {
        channel.send(nanos)
    }
}

private class TestRoot : BirchRootNode()
private class TestBox : BirchBoxNode()
private class TestCol : BirchColumnNode()
private class TestRow : BirchRowNode()
private class TestScroll : BirchScrollNode()
private class TestLazy : BirchLazyListNode()
private class TestText : BirchTextNode()
private class TestBtn : BirchButtonNode()
private class TestSwitch : BirchSwitchNode()
private class TestCheckbox : BirchCheckboxNode()
private class TestRadioButton : BirchRadioButtonNode()
private class TestSpacer : BirchSpacerNode()
private class TestHost : BirchHostNode()

private class InteropTestWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = TestRoot()
    override fun box(): BirchBoxNode = TestBox()
    override fun column(): BirchColumnNode = TestCol()
    override fun row(): BirchRowNode = TestRow()
    override fun scrollColumn(): BirchScrollNode = TestScroll()
    override fun lazyList(): BirchLazyListNode = TestLazy()
    override fun text(): BirchTextNode = TestText()
    override fun button(): BirchButtonNode = TestBtn()
    override fun switch(): BirchSwitchNode = TestSwitch()
    override fun checkbox(): BirchCheckboxNode = TestCheckbox()
    override fun radioButton(): BirchRadioButtonNode = TestRadioButton()
    override fun spacer(): BirchSpacerNode = TestSpacer()
    override fun host(): BirchHostNode = TestHost()
}

private data class SampleProps(
    val title: String,
    val slotName: String,
    val confirmOpen: Boolean,
    val innerBackEnabled: Boolean = true,
)

private interface SampleEvents {
    fun onAction()
}

class BirchScreenTest {

    @Test
    fun propUpdatesPreserveRememberStateAndEmitNativeSlot() = runTest {
        val clock = InteropManualFrameClock()
        val hostDeviceTheme = mutableStateOf(DeviceTheme.Light)
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            deviceTheme = hostDeviceTheme,
        )

        val screen = BirchScreen<SampleProps, SampleEvents>("sample") { props, _ ->
            var localClicks by remember { mutableStateOf(0) }
            val currentTheme = LocalBirchTheme.current
            val currentDevice = LocalDeviceTheme.current

            Column {
                Text("${props.title}:$localClicks:$currentDevice:${currentTheme === BirchPresetThemes.Dark}")
                Button(onClick = { localClicks++ }) {
                    Text("inc")
                }
                NativeSlot(props.slotName, modifier = Modifier.padding(8.dp))
            }
        }

        val mounted = runtime.mountScreen(
            screen = screen,
            widgetFactory = InteropTestWidgetFactory(),
            initialProps = SampleProps(title = "Hello", slotName = "billing", confirmOpen = false),
            events = object : SampleEvents {
                override fun onAction() {}
            },
        )

        val col = mounted.mount.rootNode.childAt(0) as TestCol
        val textNode = col.childAt(0) as TestText
        val btnNode = col.childAt(1) as TestBtn
        val hostNode = col.childAt(2) as TestHost

        assertEquals("Hello:0:Light:false", textNode.text)
        assertEquals(BirchNativeSlotSpec("billing"), hostNode.spec)

        // Mutate internal remember state
        btnNode.onClick()
        clock.sendFrame()
        assertEquals("Hello:1:Light:false", textNode.text)

        // Update props, theme, and device theme via handle
        mounted.handle.update(SampleProps(title = "World", slotName = "promo", confirmOpen = false))
        mounted.handle.setTheme(BirchPresetThemes.Dark)
        mounted.handle.setDeviceTheme(DeviceTheme.Dark)
        clock.sendFrame()

        assertEquals("World:1:Dark:true", textNode.text)
        assertEquals(BirchNativeSlotSpec("promo"), hostNode.spec)

        // Clearing overrides restores host device theme and clears theme override
        mounted.handle.setTheme(null)
        mounted.handle.setDeviceTheme(null)
        clock.sendFrame()
        assertEquals("World:1:Light:false", textNode.text)

        mounted.handle.dispose()
        assertFalse(mounted.handle.dispatchBack())
        // Post-dispose calls are safe no-ops
        mounted.handle.update(SampleProps(title = "Ignored", slotName = "x", confirmOpen = false))
        mounted.handle.setTheme(BirchPresetThemes.Light)
        mounted.handle.setDeviceTheme(DeviceTheme.Dark)
        mounted.handle.dispose()
    }

    @Test
    fun backHandlerDispatchesLifoAndRespectsEnabledAndRemoval() = runTest {
        val clock = InteropManualFrameClock()
        val runtime = BirchRuntime(Dispatchers.Unconfined, clock)
        val log = mutableListOf<String>()

        val screen = BirchScreen<SampleProps, SampleEvents>("back-test") { props, _ ->
            BackHandler(enabled = true) {
                log += "outer"
            }
            if (props.confirmOpen) {
                BackHandler(enabled = props.innerBackEnabled) {
                    log += "inner"
                }
            }
            Text("screen")
        }

        val mounted = runtime.mountScreen(
            screen = screen,
            widgetFactory = InteropTestWidgetFactory(),
            initialProps = SampleProps(title = "t", slotName = "s", confirmOpen = true, innerBackEnabled = true),
            events = object : SampleEvents {
                override fun onAction() {}
            },
        )

        assertTrue(mounted.handle.dispatchBack())
        assertEquals(listOf("inner"), log)

        // Disable inner handler: outer handles back
        mounted.handle.update(SampleProps(title = "t", slotName = "s", confirmOpen = true, innerBackEnabled = false))
        clock.sendFrame()
        assertTrue(mounted.handle.dispatchBack())
        assertEquals(listOf("inner", "outer"), log)

        // Re-enable inner, then remove it completely
        mounted.handle.update(SampleProps(title = "t", slotName = "s", confirmOpen = true, innerBackEnabled = true))
        clock.sendFrame()
        mounted.handle.update(SampleProps(title = "t", slotName = "s", confirmOpen = false, innerBackEnabled = true))
        clock.sendFrame()
        assertTrue(mounted.handle.dispatchBack())
        assertEquals(listOf("inner", "outer", "outer"), log)

        mounted.handle.dispose()
        assertFalse(mounted.handle.dispatchBack())
    }
}
