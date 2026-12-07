package dev.babananick.birch.showcase.interop.web

import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.samples.interop.UserAreaScreen
import dev.babananick.birch.web.BirchSizing
import dev.babananick.birch.web.BirchStyleIsolation
import dev.babananick.birch.web.BirchWebMountOptions
import dev.babananick.birch.web.defineBirchElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

internal actual val primaryNativeWebPanelHeading: String =
    "1. Web Component (<birch-user-area> Shadow DOM + Light DOM <slot>)"

internal actual fun mountPrimaryNativeWebHost(
    container: HTMLElement,
    initialProps: UserAreaProps,
    events: UserAreaEvents,
): PrimaryWebHostHandle {
    defineBirchElement(
        tagName = "birch-user-area",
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
            styleIsolation = BirchStyleIsolation.ShadowDom,
            sizing = BirchSizing.FillContainer,
        ),
        decodeProps = { raw -> raw as? UserAreaProps },
    )

    val onEdit: (Event) -> Unit = { events.onEditProfileClick() }
    val onBilling: (Event) -> Unit = { events.onOpenBilling() }
    val onToggleTheme: (Event) -> Unit = { ev ->
        val dark = (ev.asDynamic().detail as? Boolean) ?: false
        events.onToggleTheme(dark)
    }
    val onLogout: (Event) -> Unit = { events.onLogout() }

    container.addEventListener("birch-edit-profile-click", onEdit)
    container.addEventListener("birch-open-billing", onBilling)
    container.addEventListener("birch-toggle-theme", onToggleTheme)
    container.addEventListener("birch-logout", onLogout)
    container.asDynamic().props = initialProps

    return object : PrimaryWebHostHandle {
        override fun update(props: UserAreaProps) {
            container.asDynamic().props = props
        }

        override fun setDeviceTheme(theme: DeviceTheme?) {
            container.asDynamic().deviceTheme = when (theme) {
                DeviceTheme.Dark -> "dark"
                DeviceTheme.Light -> "light"
                null -> null
            }
        }

        override fun dispatchBack(): Boolean =
            (container.asDynamic().dispatchBack() as? Boolean) ?: false

        override fun dispose() {
            container.removeEventListener("birch-edit-profile-click", onEdit)
            container.removeEventListener("birch-open-billing", onBilling)
            container.removeEventListener("birch-toggle-theme", onToggleTheme)
            container.removeEventListener("birch-logout", onLogout)
        }
    }
}