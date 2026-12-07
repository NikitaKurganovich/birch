@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package dev.babananick.birch.samples.interop

import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.web.BirchSizing
import dev.babananick.birch.web.BirchStyleIsolation
import dev.babananick.birch.web.BirchWebMountOptions
import dev.babananick.birch.web.BirchWebScreenHandle
import dev.babananick.birch.web.defineBirchElement
import dev.babananick.birch.web.mountWeb
import org.w3c.dom.HTMLElement
import kotlin.js.JsExport

@JsExport
public class JsUserProfile(
    public val id: String,
    public val displayName: String,
    public val email: String,
    public val planName: String,
    public val isDark: Boolean,
)

@JsExport
public class JsUserAreaProps(
    public val profile: JsUserProfile,
    public val isSaving: Boolean = false,
    public val nativeClicks: Int = 0,
)

@JsExport
public class JsUserAreaCallbacks(
    public val onEditProfileClick: () -> Unit,
    public val onOpenBilling: () -> Unit,
    public val onToggleTheme: (Boolean) -> Unit,
    public val onLogout: () -> Unit,
)

@JsExport
public class JsUserAreaHandle internal constructor(
    private val delegate: BirchWebScreenHandle<UserAreaProps>,
) {
    public val rootElement: HTMLElement get() = delegate.rootElement

    public fun update(props: dynamic) {
        delegate.update(dynamicToProps(props))
    }

    public fun setDeviceTheme(mode: String?) {
        delegate.setDeviceTheme(parseDeviceTheme(mode))
    }

    public fun setThemeToken(name: String, value: String?) {
        delegate.setThemeToken(name, value)
    }

    public fun setSlot(name: String, element: HTMLElement?) {
        delegate.setSlot(name, element)
    }

    public fun dispatchBack(): Boolean = delegate.dispatchBack()

    public fun dispose() {
        delegate.dispose()
    }
}

private fun dynamicToProps(raw: dynamic): UserAreaProps {
    if (raw is JsUserAreaProps) {
        return UserAreaProps(
            profile = UserProfileDto(
                id = raw.profile.id,
                displayName = raw.profile.displayName,
                email = raw.profile.email,
                planName = raw.profile.planName,
                isDark = raw.profile.isDark,
            ),
            isSaving = raw.isSaving,
            nativeClicks = raw.nativeClicks,
        )
    }
    val p = raw.profile
    return UserAreaProps(
        profile = UserProfileDto(
            id = (p?.id as? String) ?: "u-1",
            displayName = (p?.displayName as? String) ?: "User",
            email = (p?.email as? String) ?: "",
            planName = (p?.planName as? String) ?: "Free",
            isDark = (p?.isDark as? Boolean) ?: false,
        ),
        isSaving = (raw?.isSaving as? Boolean) ?: false,
        nativeClicks = (raw?.nativeClicks as? Int) ?: 0,
    )
}

private fun dynamicToEvents(raw: dynamic): UserAreaEvents = object : UserAreaEvents {
    override fun onEditProfileClick() {
        raw?.onEditProfileClick?.invoke()
    }

    override fun onOpenBilling() {
        raw?.onOpenBilling?.invoke()
    }

    override fun onToggleTheme(dark: Boolean) {
        raw?.onToggleTheme?.invoke(dark)
    }

    override fun onLogout() {
        raw?.onLogout?.invoke()
    }
}

private fun parseIsolation(raw: String): BirchStyleIsolation = when (raw.lowercase()) {
    "scoped-light-dom", "light" -> BirchStyleIsolation.ScopedLightDom
    "none" -> BirchStyleIsolation.None
    else -> BirchStyleIsolation.ShadowDom
}

private fun parseSizing(raw: String): BirchSizing = when (raw.lowercase()) {
    "intrinsic" -> BirchSizing.Intrinsic
    "viewport" -> BirchSizing.Viewport
    else -> BirchSizing.FillContainer
}

private fun parseDeviceTheme(raw: String?): DeviceTheme? = when (raw?.trim()?.lowercase()) {
    "dark" -> DeviceTheme.Dark
    "light" -> DeviceTheme.Light
    else -> null
}

@JsExport
public fun mountUserArea(
    container: HTMLElement,
    props: dynamic,
    events: dynamic,
    styleIsolation: String = "shadow-dom",
    sizing: String = "fill-container",
    deviceTheme: String? = null,
): JsUserAreaHandle {
    val handle = UserAreaScreen.mountWeb(
        container = container,
        initialProps = dynamicToProps(props),
        events = dynamicToEvents(events),
        options = BirchWebMountOptions(
            styleIsolation = parseIsolation(styleIsolation),
            sizing = parseSizing(sizing),
            deviceTheme = parseDeviceTheme(deviceTheme),
        ),
    )
    return JsUserAreaHandle(handle)
}

@JsExport
public fun registerUserAreaElement(
    tagName: String = "birch-user-area",
    styleIsolation: String = "shadow-dom",
    sizing: String = "fill-container",
) {
    defineBirchElement(
        tagName = tagName,
        screen = UserAreaScreen,
        createEvents = { dispatch ->
            object : UserAreaEvents {
                override fun onEditProfileClick() = dispatch("edit-profile-click", null)
                override fun onOpenBilling() = dispatch("open-billing", null)
                override fun onToggleTheme(dark: Boolean) = dispatch("toggle-theme", dark)
                override fun onLogout() = dispatch("logout", null)
            }
        },
        options = BirchWebMountOptions(
            styleIsolation = parseIsolation(styleIsolation),
            sizing = parseSizing(sizing),
        ),
        decodeProps = { raw -> if (raw == null) null else dynamicToProps(raw) },
    )
}
