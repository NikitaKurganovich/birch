@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package dev.babananick.birch.samples.interop.gtk

import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.gtk.BirchGtk
import dev.babananick.birch.gtk.BirchGtkHost
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.samples.interop.UserProfileDto
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.interpretCPointer
import kotlinx.cinterop.invoke
import kotlinx.cinterop.pointed
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName

public typealias GtkVoidCallback = CPointer<CFunction<(COpaquePointer?) -> Unit>>
public typealias GtkBoolCallback = CPointer<CFunction<(COpaquePointer?, Int) -> Unit>>

private class GtkExportedUserArea(
    val host: BirchGtkHost<UserAreaProps>,
    val onDestroyUserData: GtkVoidCallback?,
    val userData: COpaquePointer?,
)

private fun buildProps(
    displayName: CPointer<ByteVar>?,
    email: CPointer<ByteVar>?,
    planName: CPointer<ByteVar>?,
    isDark: Int,
    isSaving: Int,
    nativeClicks: Int,
): UserAreaProps = UserAreaProps(
    profile = UserProfileDto(
        id = "u-gtk-1",
        displayName = displayName?.toKString() ?: "Ada Lovelace",
        email = email?.toKString() ?: "ada@analytical.org",
        planName = planName?.toKString() ?: "Pro",
        isDark = isDark != 0,
    ),
    isSaving = isSaving != 0,
    nativeClicks = nativeClicks,
)

@CName("birch_interop_gtk_mount")
public fun birchInteropGtkMount(
    displayName: CPointer<ByteVar>?,
    email: CPointer<ByteVar>?,
    planName: CPointer<ByteVar>?,
    isDark: Int,
    isSaving: Int,
    nativeClicks: Int,
    onEditProfile: GtkVoidCallback?,
    onOpenBilling: GtkVoidCallback?,
    onToggleTheme: GtkBoolCallback?,
    onLogout: GtkVoidCallback?,
    onDestroyUserData: GtkVoidCallback?,
    userData: COpaquePointer?,
    outWidget: CPointer<COpaquePointerVar>?,
): COpaquePointer {
    val events = object : UserAreaEvents {
        override fun onEditProfileClick() {
            onEditProfile?.invoke(userData)
        }

        override fun onOpenBilling() {
            onOpenBilling?.invoke(userData)
        }

        override fun onToggleTheme(dark: Boolean) {
            onToggleTheme?.invoke(userData, if (dark) 1 else 0)
        }

        override fun onLogout() {
            onLogout?.invoke(userData)
        }
    }
    val host = BirchGtk.mountWidget(
        screen = dev.babananick.birch.samples.interop.UserAreaScreen,
        initialProps = buildProps(displayName, email, planName, isDark, isSaving, nativeClicks),
        events = events,
        deviceTheme = if (isDark != 0) DeviceTheme.Dark else DeviceTheme.Light,
    )
    if (outWidget != null) {
        outWidget.pointed.value = host.widget
    }
    val exported = GtkExportedUserArea(host, onDestroyUserData, userData)
    return StableRef.create(exported).asCPointer()
}

@CName("birch_interop_gtk_update")
public fun birchInteropGtkUpdate(
    handle: COpaquePointer?,
    displayName: CPointer<ByteVar>?,
    email: CPointer<ByteVar>?,
    planName: CPointer<ByteVar>?,
    isDark: Int,
    isSaving: Int,
    nativeClicks: Int,
) {
    val exported = handle?.asStableRef<GtkExportedUserArea>()?.get() ?: return
    exported.host.update(buildProps(displayName, email, planName, isDark, isSaving, nativeClicks))
}

@CName("birch_interop_gtk_set_device_theme")
public fun birchInteropGtkSetDeviceTheme(
    handle: COpaquePointer?,
    mode: Int,
) {
    val exported = handle?.asStableRef<GtkExportedUserArea>()?.get() ?: return
    val theme = when (mode) {
        1 -> DeviceTheme.Light
        2 -> DeviceTheme.Dark
        else -> null
    }
    exported.host.setDeviceTheme(theme)
}

@CName("birch_interop_gtk_set_slot")
public fun birchInteropGtkSetSlot(
    handle: COpaquePointer?,
    slotName: CPointer<ByteVar>?,
    widgetPtr: COpaquePointer?,
) {
    val exported = handle?.asStableRef<GtkExportedUserArea>()?.get() ?: return
    val name = slotName?.toKString() ?: return
    val gtkWidget = widgetPtr?.let { interpretCPointer<GtkWidget>(it.rawValue) }
    exported.host.setSlot(name, gtkWidget)
}

@CName("birch_interop_gtk_dispatch_back")
public fun birchInteropGtkDispatchBack(handle: COpaquePointer?): Int {
    val exported = handle?.asStableRef<GtkExportedUserArea>()?.get() ?: return 0
    return if (exported.host.dispatchBack()) 1 else 0
}

@CName("birch_interop_gtk_dispose")
public fun birchInteropGtkDispose(handle: COpaquePointer?) {
    if (handle == null) return
    val ref = handle.asStableRef<GtkExportedUserArea>()
    val exported = ref.get()
    try {
        exported.host.dispose()
        exported.onDestroyUserData?.invoke(exported.userData)
    } finally {
        ref.dispose()
    }
}
