package birch.showcase.interop.web

import birch.core.style.DeviceTheme
import birch.samples.interop.UserAreaEvents
import birch.samples.interop.UserAreaProps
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