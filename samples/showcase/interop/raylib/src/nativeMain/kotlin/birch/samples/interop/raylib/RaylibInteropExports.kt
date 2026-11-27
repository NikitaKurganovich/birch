@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package birch.samples.interop.raylib

import birch.core.layout.LayoutSize
import birch.core.style.DeviceTheme
import birch.raylib.BirchRaylib
import birch.raylib.BirchRaylibSurface
import birch.raylib.Frame
import birch.raylib.RaylibNativeSlot
import birch.samples.interop.UserAreaEvents
import birch.samples.interop.UserAreaProps
import birch.samples.interop.UserAreaScreen
import birch.samples.interop.UserProfileDto
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.alloc
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName

public typealias RaylibVoidCallback = CPointer<CFunction<(COpaquePointer?) -> Unit>>
public typealias RaylibBoolCallback = CPointer<CFunction<(COpaquePointer?, Int) -> Unit>>
public typealias RaylibSlotMeasureCallback = CPointer<CFunction<(COpaquePointer?, CPointer<FloatVar>?, CPointer<FloatVar>?) -> Unit>>
public typealias RaylibSlotDrawCallback = CPointer<CFunction<(COpaquePointer?, Float, Float, Float, Float) -> Unit>>
public typealias RaylibSlotInputCallback = CPointer<CFunction<(COpaquePointer?, Float, Float, Float, Float, Float, Float, Int, Float, Float) -> Int>>

private class CSlotWrapper(
    private val slotUserData: COpaquePointer?,
    private val measureCb: RaylibSlotMeasureCallback,
    private val drawCb: RaylibSlotDrawCallback,
    private val inputCb: RaylibSlotInputCallback?,
    private val destroyCb: RaylibVoidCallback?,
) : RaylibNativeSlot {
    override fun measure(): LayoutSize = memScoped {
        val w = alloc<FloatVar>()
        val h = alloc<FloatVar>()
        measureCb.invoke(slotUserData, w.ptr, h.ptr)
        LayoutSize(w.value, h.value)
    }

    override fun draw(bounds: Frame) {
        drawCb.invoke(slotUserData, bounds.x, bounds.y, bounds.width, bounds.height)
    }

    override fun handleInput(
        bounds: Frame,
        mouseX: Float,
        mouseY: Float,
        leftClicked: Boolean,
        wheelX: Float,
        wheelY: Float,
    ): Boolean {
        val cb = inputCb ?: return false
        return cb.invoke(
            slotUserData,
            bounds.x,
            bounds.y,
            bounds.width,
            bounds.height,
            mouseX,
            mouseY,
            if (leftClicked) 1 else 0,
            wheelX,
            wheelY,
        ) != 0
    }

    fun release() {
        destroyCb?.invoke(slotUserData)
    }
}

private class RaylibExportedSurface(
    val surface: BirchRaylibSurface<UserAreaProps>,
    val onDestroyUserData: RaylibVoidCallback?,
    val userData: COpaquePointer?,
    val slots: MutableMap<String, CSlotWrapper> = mutableMapOf(),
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
        id = "u-raylib-1",
        displayName = displayName?.toKString() ?: "Ada Lovelace",
        email = email?.toKString() ?: "ada@analytical.org",
        planName = planName?.toKString() ?: "Pro",
        isDark = isDark != 0,
    ),
    isSaving = isSaving != 0,
    nativeClicks = nativeClicks,
)

@CName("birch_interop_raylib_mount")
public fun birchInteropRaylibMount(
    displayName: CPointer<ByteVar>?,
    email: CPointer<ByteVar>?,
    planName: CPointer<ByteVar>?,
    isDark: Int,
    isSaving: Int,
    nativeClicks: Int,
    onEditProfile: RaylibVoidCallback?,
    onOpenBilling: RaylibVoidCallback?,
    onToggleTheme: RaylibBoolCallback?,
    onLogout: RaylibVoidCallback?,
    onDestroyUserData: RaylibVoidCallback?,
    userData: COpaquePointer?,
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
    val surface = BirchRaylib.createSurface(
        screen = UserAreaScreen,
        initialProps = buildProps(displayName, email, planName, isDark, isSaving, nativeClicks),
        events = events,
        deviceTheme = if (isDark != 0) DeviceTheme.Dark else DeviceTheme.Light,
    )
    return StableRef.create(RaylibExportedSurface(surface, onDestroyUserData, userData)).asCPointer()
}

@CName("birch_interop_raylib_update")
public fun birchInteropRaylibUpdate(
    handle: COpaquePointer?,
    displayName: CPointer<ByteVar>?,
    email: CPointer<ByteVar>?,
    planName: CPointer<ByteVar>?,
    isDark: Int,
    isSaving: Int,
    nativeClicks: Int,
) {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return
    exported.surface.update(buildProps(displayName, email, planName, isDark, isSaving, nativeClicks))
}

@CName("birch_interop_raylib_set_device_theme")
public fun birchInteropRaylibSetDeviceTheme(handle: COpaquePointer?, isDark: Int) {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return
    exported.surface.setDeviceTheme(if (isDark != 0) DeviceTheme.Dark else DeviceTheme.Light)
}

@CName("birch_interop_raylib_set_slot")
public fun birchInteropRaylibSetSlot(
    handle: COpaquePointer?,
    slotName: CPointer<ByteVar>?,
    slotUserData: COpaquePointer?,
    measureCb: RaylibSlotMeasureCallback?,
    drawCb: RaylibSlotDrawCallback?,
    inputCb: RaylibSlotInputCallback?,
    destroyCb: RaylibVoidCallback?,
) {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return
    val name = slotName?.toKString() ?: return
    exported.slots.remove(name)?.release()
    if (measureCb != null && drawCb != null) {
        val wrapper = CSlotWrapper(slotUserData, measureCb, drawCb, inputCb, destroyCb)
        exported.slots[name] = wrapper
        exported.surface.setSlot(name, wrapper)
    } else {
        destroyCb?.invoke(slotUserData)
        exported.surface.setSlot(name, null)
    }
}

@CName("birch_interop_raylib_tick")
public fun birchInteropRaylibTick(handle: COpaquePointer?, nowNanos: Long) {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return
    exported.surface.tick(nowNanos)
}

@CName("birch_interop_raylib_handle_input")
public fun birchInteropRaylibHandleInput(
    handle: COpaquePointer?,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
): Int {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return 0
    return if (exported.surface.handleInput(Frame(x, y, w, h))) 1 else 0
}

@CName("birch_interop_raylib_layout")
public fun birchInteropRaylibLayout(
    handle: COpaquePointer?,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return
    exported.surface.layout(Frame(x, y, w, h))
}

@CName("birch_interop_raylib_draw")
public fun birchInteropRaylibDraw(
    handle: COpaquePointer?,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return
    exported.surface.draw(Frame(x, y, w, h))
}

@CName("birch_interop_raylib_dispatch_back")
public fun birchInteropRaylibDispatchBack(handle: COpaquePointer?): Int {
    val exported = handle?.asStableRef<RaylibExportedSurface>()?.get() ?: return 0
    return if (exported.surface.dispatchBack()) 1 else 0
}

@CName("birch_interop_raylib_dispose")
public fun birchInteropRaylibDispose(handle: COpaquePointer?) {
    if (handle == null) return
    val ref = handle.asStableRef<RaylibExportedSurface>()
    val exported = ref.get()
    try {
        for ((_, slot) in exported.slots) {
            slot.release()
        }
        exported.slots.clear()
        exported.surface.dispose()
        exported.onDestroyUserData?.invoke(exported.userData)
    } finally {
        ref.dispose()
    }
}
