package dev.babananick.birch.samples.interop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.rememberPresetTheme
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.interop.BirchEvents
import dev.babananick.birch.interop.BirchExport
import dev.babananick.birch.interop.BirchModel
import dev.babananick.birch.interop.BirchScreen

@BirchModel
public data class UserProfileDto(
    val id: String,
    val displayName: String,
    val email: String,
    val planName: String,
    val isDark: Boolean,
)

@BirchModel
public data class UserAreaProps(
    val profile: UserProfileDto,
    val isSaving: Boolean = false,
    val nativeClicks: Int = 0,
)

@BirchEvents
public interface UserAreaEvents {
    public fun onEditProfileClick()
    public fun onOpenBilling()
    public fun onToggleTheme(dark: Boolean)
    public fun onLogout()
}

/**
 * Shared brownfield Birch screen (`UserAreaScreen`) used across all platforms.
 * Demonstrates:
 * - Typed props-in (`UserAreaProps`) + callbacks-out (`UserAreaEvents`)
 * - Internal Birch `remember` state preserved across host prop updates
 * - In-screen `BackHandler` for logout confirmation
 * - Reverse interop `NativeSlot("native-widget")` embedding host-native UI
 */
@BirchExport("user-area")
public val UserAreaScreen: BirchScreen<UserAreaProps, UserAreaEvents> = BirchScreen("user-area") { props, events ->
    var birchClicks by remember { mutableStateOf(0) }
    var showConfirmLogout by remember { mutableStateOf(false) }

    BackHandler(enabled = showConfirmLogout) {
        showConfirmLogout = false
    }

    val presetFallback = rememberPresetTheme()
    val activeTheme = if (LocalBirchTheme.current === BirchTheme.Empty) presetFallback else LocalBirchTheme.current
    val surfaceColor = activeTheme.getOrNull(BirchPresetThemes.Surface) ?: Color.White
    val onSurfaceColor = activeTheme.getOrNull(BirchPresetThemes.OnSurface) ?: Color(0xFF1B1B1Fu)
    val accentColor = activeTheme.getOrNull(BirchPresetThemes.Accent) ?: Color(0xFF3D5AFEu)
    val cardBg = if (props.profile.isDark) Color(0xFF262A33u) else Color(0xFFF3F5FAu)
    val slotBg = if (props.profile.isDark) Color(0xFF1E222Au) else Color(0xFFEAEFF8u)

    ScrollableColumn(
        modifier = Modifier.padding(16.dp),
        arrangement = Arrangement.spacedBy(12.dp),
        style = style {
            background = SolidColor(surfaceColor)
            foreground = onSurfaceColor
        },
    ) {
        Text(
            text = "Shared Birch User Area",
            textStyle = TextStyle(fontSize = 20.dp, fontWeight = FontWeight.SemiBold, color = onSurfaceColor),
        )

        Column(
            modifier = Modifier.padding(12.dp),
            arrangement = Arrangement.spacedBy(4.dp),
            style = style {
                background = SolidColor(cardBg)
                cornerRadius = 12.dp
                borderWidth = 1.dp
                borderColor = accentColor.copy(alpha = 0.25f)
            },
        ) {
            Text(
                text = props.profile.displayName,
                textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold, color = onSurfaceColor),
            )
            Text(
                text = props.profile.email,
                textStyle = TextStyle(fontSize = 14.dp, color = onSurfaceColor.copy(alpha = 0.8f)),
            )
            Text(
                text = "Plan: ${props.profile.planName} | Saving: ${props.isSaving}",
                textStyle = TextStyle(fontSize = 13.dp, color = accentColor),
            )
            Text(
                text = "Birch state counter: $birchClicks | Host clicks: ${props.nativeClicks}",
                textStyle = TextStyle(fontSize = 13.dp, color = onSurfaceColor),
            )
        }

        Column(
            modifier = Modifier.padding(10.dp),
            arrangement = Arrangement.spacedBy(6.dp),
            style = style {
                background = SolidColor(slotBg)
                cornerRadius = 10.dp
                borderWidth = 1.dp
                borderColor = accentColor.copy(alpha = 0.35f)
            },
        ) {
            Text(
                text = "Native Slot (native -> birch -> native)",
                textStyle = TextStyle(fontSize = 13.dp, fontWeight = FontWeight.SemiBold, color = onSurfaceColor),
            )
            NativeSlot(
                name = "native-widget",
                modifier = Modifier.padding(4.dp),
            )
        }

        Row(arrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { birchClicks++ },
            ) {
                Text("Birch +1")
            }
            Button(
                onClick = { events.onEditProfileClick() },
                enabled = !props.isSaving,
            ) {
                Text(if (props.isSaving) "Saving..." else "Edit Profile")
            }
        }

        Row(arrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { events.onOpenBilling() }) {
                Text("Billing")
            }
            Button(onClick = { events.onToggleTheme(!props.profile.isDark) }) {
                Text(if (props.profile.isDark) "Light Mode" else "Dark Mode")
            }
        }

        if (showConfirmLogout) {
            Row(arrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Confirm sign out?",
                    textStyle = TextStyle(fontSize = 14.dp, color = onSurfaceColor),
                )
                Button(onClick = {
                    showConfirmLogout = false
                    events.onLogout()
                }) {
                    Text("Confirm")
                }
                Button(onClick = { showConfirmLogout = false }) {
                    Text("Cancel")
                }
            }
        } else {
            Button(onClick = { showConfirmLogout = true }) {
                Text("Sign Out")
            }
        }
    }
}
