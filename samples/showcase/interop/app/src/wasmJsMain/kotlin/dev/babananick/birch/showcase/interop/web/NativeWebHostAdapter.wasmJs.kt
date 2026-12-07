package dev.babananick.birch.showcase.interop.web

import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.samples.interop.UserAreaScreen
import dev.babananick.birch.web.BirchSizing
import dev.babananick.birch.web.BirchStyleIsolation
import dev.babananick.birch.web.BirchWebMountOptions
import dev.babananick.birch.web.mountWeb
import org.w3c.dom.HTMLElement

internal actual val primaryNativeWebPanelHeading: String =
    "1. Shadow DOM Embed (Light DOM <slot> on WasmJS)"

internal actual fun mountPrimaryNativeWebHost(
    container: HTMLElement,
    initialProps: UserAreaProps,
    events: UserAreaEvents,
): PrimaryWebHostHandle {
    val handle = UserAreaScreen.mountWeb(
        container = container,
        initialProps = initialProps,
        events = events,
        options = BirchWebMountOptions(
            styleIsolation = BirchStyleIsolation.ShadowDom,
            sizing = BirchSizing.FillContainer,
        ),
    )

    return object : PrimaryWebHostHandle {
        override fun update(props: UserAreaProps) = handle.update(props)
        override fun setDeviceTheme(theme: DeviceTheme?) = handle.setDeviceTheme(theme)
        override fun dispatchBack(): Boolean = handle.dispatchBack()
        override fun dispose() = handle.dispose()
    }
}