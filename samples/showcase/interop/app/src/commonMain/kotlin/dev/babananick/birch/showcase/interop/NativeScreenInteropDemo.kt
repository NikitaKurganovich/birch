package dev.babananick.birch.showcase.interop

import androidx.compose.foundation.layout.Arrangement as ComposeArrangement
import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.Row as ComposeRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding as composePadding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment as ComposeAlignment
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.unit.dp as composeDp
import dev.babananick.birch.compose.BirchScreenView
import dev.babananick.birch.compose.BirchView
import dev.babananick.birch.compose.ComposeView
import dev.babananick.birch.compose.rememberBirchThemeFromMaterial
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.widgets.Text as BirchText
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.samples.interop.UserAreaScreen
import dev.babananick.birch.samples.interop.UserProfileDto

/**
 * Hosts the shared [UserAreaScreen] (`birch-interop`) inside a Compose Multiplatform
 * host with live typed props, `BackHandler` dispatch, Material theme bridging, and
 * a reverse Material 3 + nested `BirchView` slot (`Compose -> Birch -> Compose -> Birch`).
 */
@Composable
public fun NativeScreenInteropDemo() {
    var isDark by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var nativeClicks by remember { mutableIntStateOf(0) }
    var sliderValue by remember { mutableFloatStateOf(0.5f) }
    var lastEvent by remember { mutableStateOf("Ready") }
    var backDispatcher by remember { mutableStateOf<(() -> Boolean)?>(null) }

    val props = UserAreaProps(
        profile = UserProfileDto(
            id = "u-cmp-1",
            displayName = "Ada Lovelace",
            email = "ada@analytical.org",
            planName = "Pro",
            isDark = isDark,
        ),
        isSaving = isSaving,
        nativeClicks = nativeClicks,
    )

    val events = remember {
        object : UserAreaEvents {
            override fun onEditProfileClick() {
                lastEvent = "onEditProfileClick()"
            }

            override fun onOpenBilling() {
                lastEvent = "onOpenBilling()"
            }

            override fun onToggleTheme(dark: Boolean) {
                isDark = dark
                lastEvent = "onToggleTheme($dark)"
            }

            override fun onLogout() {
                lastEvent = "onLogout()"
            }
        }
    }

    ComposeView(modifier = BirchModifier.grow(1f)) {
        MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
            val birchTheme = rememberBirchThemeFromMaterial()
            Surface(modifier = ComposeModifier.fillMaxSize()) {
                ComposeColumn(
                    modifier = ComposeModifier.fillMaxSize().composePadding(10.composeDp),
                    verticalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                ) {
                    ComposeRow(
                        modifier = ComposeModifier.fillMaxWidth(),
                        horizontalArrangement = ComposeArrangement.SpaceBetween,
                        verticalAlignment = ComposeAlignment.CenterVertically,
                    ) {
                        ComposeRow(
                            horizontalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                            verticalAlignment = ComposeAlignment.CenterVertically,
                        ) {
                            MaterialText("Dark", style = MaterialTheme.typography.labelMedium)
                            Switch(checked = isDark, onCheckedChange = { isDark = it })
                            FilterChip(
                                selected = isSaving,
                                onClick = { isSaving = !isSaving },
                                label = { MaterialText(if (isSaving) "Saving" else "Idle") },
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val consumed = backDispatcher?.invoke() == true
                                lastEvent = "dispatchBack() -> $consumed"
                            },
                        ) {
                            MaterialText("Back")
                        }
                    }

                    MaterialText(
                        text = "Host status: $lastEvent",
                        style = MaterialTheme.typography.bodySmall,
                    )

                    BirchScreenView(
                        screen = UserAreaScreen,
                        props = props,
                        events = events,
                        modifier = ComposeModifier.fillMaxWidth().weight(1f),
                        theme = birchTheme,
                        deviceTheme = if (isDark) DeviceTheme.Dark else DeviceTheme.Light,
                        onBackDispatcherReady = { backDispatcher = it },
                        slots = mapOf(
                            "native-widget" to {
                                Card(modifier = ComposeModifier.fillMaxWidth()) {
                                    ComposeColumn(
                                        modifier = ComposeModifier.composePadding(12.composeDp),
                                        verticalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                                    ) {
                                        MaterialText(
                                            "Native CMP Slot inside BirchScreen",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                        Slider(
                                            value = sliderValue,
                                            onValueChange = { sliderValue = it },
                                        )
                                        ComposeRow(
                                            horizontalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                                            verticalAlignment = ComposeAlignment.CenterVertically,
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    nativeClicks++
                                                    lastEvent = "CMP slot +1 ($nativeClicks)"
                                                },
                                            ) {
                                                MaterialText("Native Slot +1")
                                            }
                                            BirchView(theme = birchTheme) {
                                                BirchText("Nested Birch: ${(sliderValue * 100).toInt()}%")
                                            }
                                        }
                                    }
                                }
                            },
                        ),
                    )
                }
            }
        }
    }
}