package dev.babananick.birch.showcase.interop.web

import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import org.w3c.dom.HTMLElement

internal interface PrimaryWebHostHandle {
    fun update(props: UserAreaProps)
    fun setDeviceTheme(theme: DeviceTheme?)
    fun dispatchBack(): Boolean
    fun dispose()
}

internal expect val primaryNativeWebPanelHeading: String

internal expect fun mountPrimaryNativeWebHost(
    container: HTMLElement,
    initialProps: UserAreaProps,
    events: UserAreaEvents,
): PrimaryWebHostHandle