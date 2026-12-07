package dev.babananick.birch.sample.interop

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.widget.Button as AndroidButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.babananick.birch.android.BirchAndroidView
import dev.babananick.birch.android.BirchView
import dev.babananick.birch.android.rememberBirchThemeFromMaterial
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.widgets.Text as BirchText
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.samples.interop.UserAreaBirchView
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.samples.interop.UserProfileDto
import dev.babananick.birch.samples.interop.mountUserArea
import dev.babananick.birch.showcase.interop.BidirectionalInteropDemo
import dev.babananick.birch.showcase.interop.CmpHostingBirchDemo
import dev.babananick.birch.showcase.interop.EscapeHatchWidgetsDemo

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            UnifiedInteropShowcaseAndroidApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedInteropShowcaseAndroidApp() {
    val tabTitles = listOf("Native Compose", "Legacy View", "Bidirectional", "CMP Host", "M3 Escape")
    var selectedTab by remember { mutableIntStateOf(0) }
    var isDark by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var nativeClicks by remember { mutableIntStateOf(0) }
    var lastEvent by remember { mutableStateOf("Ready") }
    var sliderValue by remember { mutableFloatStateOf(0.5f) }
    var legacyViewHandle by remember { mutableStateOf<BirchScreenHandle<UserAreaProps>?>(null) }

    val props = UserAreaProps(
        profile = UserProfileDto(
            id = "u-1",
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

    MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Birch Interop Showcase") },
                    actions = {
                        if (selectedTab == 1) {
                            OutlinedButton(
                                onClick = {
                                    val consumed = legacyViewHandle?.dispatchBack() == true
                                    lastEvent = "dispatchBack() -> $consumed"
                                },
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                Text("Back")
                            }
                        }
                        if (selectedTab <= 1) {
                            OutlinedButton(
                                onClick = { isSaving = !isSaving },
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                Text(if (isSaving) "Saving" else "Idle")
                            }
                        }
                        OutlinedButton(onClick = { isDark = !isDark }) {
                            Text(if (isDark) "Dark" else "Light")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
            ) {
                SecondaryScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    edgePadding = 8.dp,
                ) {
                    tabTitles.forEachIndexed { index, label ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(label) },
                        )
                    }
                }

                if (selectedTab <= 1) {
                    Text(
                        text = "Host status: $lastEvent",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                when (selectedTab) {
                    0 -> {
                        val birchTheme = rememberBirchThemeFromMaterial()
                        UserAreaBirchView(
                            props = props,
                            events = events,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            theme = birchTheme,
                            deviceTheme = if (isDark) DeviceTheme.Dark else DeviceTheme.Light,
                            slots = mapOf(
                                "native-widget" to {
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                "Native Jetpack Compose Slot inside Birch",
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                            Slider(
                                                value = sliderValue,
                                                onValueChange = { sliderValue = it },
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                FilledTonalButton(onClick = {
                                                    nativeClicks++
                                                    lastEvent = "Compose slot +1 ($nativeClicks)"
                                                }) {
                                                    Text("Native Slot +1")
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
                    1 -> {
                        LegacyAndroidViewHostTab(
                            props = props,
                            events = events,
                            isDark = isDark,
                            onHandleReady = { legacyViewHandle = it },
                            onNativeSlotClick = {
                                nativeClicks++
                                lastEvent = "Android SeekBar slot +1 ($nativeClicks)"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                    2 -> {
                        BirchView(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            BidirectionalInteropDemo()
                        }
                    }
                    3 -> {
                        BirchView(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            CmpHostingBirchDemo()
                        }
                    }
                    else -> {
                        BirchView(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            EscapeHatchWidgetsDemo()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegacyAndroidViewHostTab(
    props: UserAreaProps,
    events: UserAreaEvents,
    isDark: Boolean,
    onHandleReady: (BirchScreenHandle<UserAreaProps>?) -> Unit,
    onNativeSlotClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var handle by remember { mutableStateOf<BirchScreenHandle<UserAreaProps>?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            handle?.dispose()
            handle = null
            onHandleReady(null)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
            val header = TextView(ctx).apply {
                text = "Legacy Android ViewGroup hosting BirchAndroidView"
                setPadding(32, 24, 32, 16)
            }
            val birchView = BirchAndroidView(ctx)
            val mounted = birchView.mountUserArea(
                initialProps = props,
                events = events,
                deviceTheme = if (isDark) DeviceTheme.Dark else DeviceTheme.Light,
                viewSlots = mapOf(
                    "native-widget" to { slotCtx: Context ->
                        LinearLayout(slotCtx).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(16, 12, 16, 12)
                            val label = TextView(slotCtx).apply {
                                text = "Native Android SeekBar & Button inside Birch"
                            }
                            val seek = SeekBar(slotCtx).apply {
                                max = 100
                                progress = 40
                            }
                            val btn = AndroidButton(slotCtx).apply {
                                text = "Native View +1"
                                setOnClickListener { onNativeSlotClick() }
                            }
                            addView(label)
                            addView(seek)
                            addView(btn)
                        }
                    },
                ),
            )
            handle = mounted
            onHandleReady(mounted)
            container.addView(header)
            container.addView(
                birchView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
            container
        },
        update = {
            handle?.update(props)
            handle?.setDeviceTheme(if (isDark) DeviceTheme.Dark else DeviceTheme.Light)
        },
    )
}