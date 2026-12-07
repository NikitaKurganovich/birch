@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.babananick.birch.compose

import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color as BirchColor
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button as BirchButton
import dev.babananick.birch.core.widgets.Column as BirchColumn
import dev.babananick.birch.core.widgets.Text as BirchText
import dev.babananick.birch.interop.BirchScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private data class ScreenTestProps(
    val title: String,
    val showConfirm: Boolean = false,
)

private interface ScreenTestEvents {
    fun onAction()
}

class BirchScreenComposeTest {

    @Test
    fun birchScreenViewPreservesStateRendersNativeSlotAndBridgesBack() = runComposeUiTest {
        var props by mutableStateOf(ScreenTestProps(title = "Initial", showConfirm = true))
        var actionCount = 0
        var nativeClicks by mutableStateOf(0)
        var backDispatch: (() -> Boolean)? = null

        val screen = BirchScreen<ScreenTestProps, ScreenTestEvents>("profile") { p, events ->
            var birchCounter by remember { mutableStateOf(0) }
            val activeDevice = LocalDeviceTheme.current

            BackHandler(enabled = p.showConfirm) {
                birchCounter += 10
            }

            BirchColumn(
                modifier = BirchModifier.padding(12.dp),
                arrangement = Arrangement.spacedBy(8.dp),
            ) {
                BirchText("${p.title}:$birchCounter:$activeDevice")
                BirchButton(onClick = {
                    birchCounter += 1
                    events.onAction()
                }) {
                    BirchText("Birch Action")
                }
                NativeSlot(name = "native-panel")
            }
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = ComposeColor(0xFF88AAFF))) {
                val theme = rememberBirchThemeFromMaterial()
                ComposeColumn(ComposeModifier.fillMaxWidth()) {
                    MaterialText("Outer Native Host:$nativeClicks")
                    BirchScreenView(
                        screen = screen,
                        props = props,
                        events = object : ScreenTestEvents {
                            override fun onAction() { actionCount++ }
                        },
                        theme = theme,
                        deviceTheme = DeviceTheme.Dark,
                        slots = mapOf(
                            "native-panel" to {
                                // Native -> Birch -> Native -> Birch roundtrip!
                                ComposeColumn {
                                    MaterialButton(onClick = { nativeClicks++ }) {
                                        MaterialText("Native Slot Click:$nativeClicks")
                                    }
                                    BirchView {
                                        val nestedAccent = LocalBirchTheme.current[BirchPresetThemes.Accent]
                                        BirchText("Nested Birch Accent=${nestedAccent.argb}")
                                    }
                                }
                            },
                        ),
                        onBackDispatcherReady = { backDispatch = it },
                    )
                }
            }
        }

        onNodeWithText("Outer Native Host:0").assertIsDisplayed()
        onNodeWithText("Initial:0:Dark").assertIsDisplayed()
        onNodeWithText("Native Slot Click:0").assertIsDisplayed()

        // Mutate Birch remember state + outer event callback
        onNodeWithText("Birch Action").performClick()
        waitForIdle()
        assertEquals(1, actionCount)
        onNodeWithText("Initial:1:Dark").assertIsDisplayed()

        // Mutate Native slot state inside Birch
        onNodeWithText("Native Slot Click:0").performClick()
        waitForIdle()
        onNodeWithText("Outer Native Host:1").assertIsDisplayed()
        onNodeWithText("Native Slot Click:1").assertIsDisplayed()

        // Update screen props: Birch remember state (= 1) must be preserved
        props = ScreenTestProps(title = "Updated", showConfirm = true)
        waitForIdle()
        onNodeWithText("Updated:1:Dark").assertIsDisplayed()

        // Trigger BackHandler
        assertTrue(backDispatch?.invoke() == true)
        waitForIdle()
        onNodeWithText("Updated:11:Dark").assertIsDisplayed()

        // Disable BackHandler via props
        props = ScreenTestProps(title = "Updated", showConfirm = false)
        waitForIdle()
        assertFalse(backDispatch?.invoke() == true)
    }

    @Test
    fun rememberBirchThemeFromMaterialAppliesCustomization() = runComposeUiTest {
        var observedAccent: BirchColor? = null
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = ComposeColor(0xFF123456))) {
                val theme = rememberBirchThemeFromMaterial {
                    token(BirchPresetThemes.Accent, BirchColor(0xFFABCDEFu))
                }
                BirchView(theme = theme) {
                    observedAccent = LocalBirchTheme.current[BirchPresetThemes.Accent]
                }
            }
        }
        assertEquals(BirchColor(0xFFABCDEFu), observedAccent)
    }
}
