@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.gtk

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.gtk.cinterop.birch_gtk_source_remove
import dev.babananick.birch.gtk.cinterop.birch_gtk_timeout_add
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import platform.posix.getenv
import platform.posix.setlocale

private val localeChangeDisposeCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val localePollCallback = staticCFunction { ptr: COpaquePointer? ->
    val observer = ptr?.asStableRef<GtkDeviceLocaleObserver>()?.get()
    if (observer == null || observer.isDisposed) 0 else {
        observer.refresh()
        1
    }
}

/** Polls GLib/POSIX locale variables; POSIX does not publish a portable locale-change signal. */
internal class GtkDeviceLocaleObserver {
    private val mutableState = mutableStateOf(readDesktopDeviceLocale())
    private var sourceId: UInt = 0u
    private var selfRef: StableRef<GtkDeviceLocaleObserver>? = null
    private val listeners = mutableListOf<(DeviceLocale) -> Unit>()

    val state: State<DeviceLocale> get() = mutableState
    val isDisposed: Boolean get() = sourceId == 0u

    init {
        val ref = StableRef.create(this)
        selfRef = ref
        sourceId = birch_gtk_timeout_add(1000u, localePollCallback, ref.asCPointer(), localeChangeDisposeCallback)
        if (sourceId == 0u) {
            selfRef = null
            ref.dispose()
        }
    }

    /** Subscribes [listener]; returns an unsubscribe handle. */
    fun addListener(listener: (DeviceLocale) -> Unit): () -> Unit {
        listeners += listener
        return { listeners.remove(listener) }
    }

    fun refresh() {
        val next = readDesktopDeviceLocale()
        if (mutableState.value != next) {
            mutableState.value = next
            for (listener in listeners.toList()) listener(next)
        }
    }

    fun dispose() {
        val id = sourceId
        if (id == 0u) return
        sourceId = 0u
        selfRef = null
        birch_gtk_source_remove(id)
    }
}

/**
 * Process-wide shared locale observer: exactly one GLib poll regardless of how
 * many windows or embedded mounts are alive (env-var locales cannot change
 * unless the process itself calls `setlocale`/`setenv`).
 */
internal object GtkDeviceLocaleObserverShared {
    private var observer: GtkDeviceLocaleObserver? = null
    private var refCount = 0

    fun acquire(): GtkDeviceLocaleObserver {
        val existing = observer
        if (existing != null) {
            refCount++
            return existing
        }
        val created = GtkDeviceLocaleObserver()
        observer = created
        refCount = 1
        return created
    }

    fun release(observer: GtkDeviceLocaleObserver) {
        if (observer !== this.observer) {
            observer.dispose()
            return
        }
        refCount--
        if (refCount <= 0) {
            this.observer = null
            observer.dispose()
        }
    }
}

internal fun readDesktopDeviceLocale(): DeviceLocale {
    val languageList = getenv("LANGUAGE")?.toKString().orEmpty()
    val preferred = languageList.split(':').mapNotNull(::normalizeDesktopLocaleTag)
    if (preferred.isNotEmpty()) return DeviceLocale(preferred)

    val current = sequenceOf(
        getenv("LC_ALL")?.toKString(),
        getenv("LC_MESSAGES")?.toKString(),
        getenv("LANG")?.toKString(),
        setlocale(0, null)?.toKString(), // LC_ALL is zero on supported C libraries.
    ).mapNotNull { it?.let(::normalizeDesktopLocaleTag) }.firstOrNull()
    return current?.let { DeviceLocale(listOf(it)) } ?: DeviceLocale.Default
}

internal fun normalizeDesktopLocaleTag(raw: String): String? {
    val locale = raw.trim().substringBefore('.').substringBefore('@')
    if (locale.isBlank() || locale == "C" || locale == "POSIX") return null
    val parts = locale.replace('_', '-').split('-').filter { it.isNotBlank() }
    if (parts.isEmpty()) return null
    return buildString {
        append(parts.first().lowercase())
        for (part in parts.drop(1)) {
            append('-')
            append(
                when (part.length) {
                    2 -> part.uppercase()
                    4 -> part.lowercase().replaceFirstChar(Char::uppercase)
                    else -> part
                },
            )
        }
    }
}
