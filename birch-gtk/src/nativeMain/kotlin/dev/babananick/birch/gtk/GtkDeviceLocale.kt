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
import platform.posix.LC_ALL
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
    private val listeners = mutableListOf<(DeviceLocale) -> Unit>()

    val state: State<DeviceLocale> get() = mutableState
    val isDisposed: Boolean get() = sourceId == 0u

    init {
        val ref = StableRef.create(this)
        sourceId = birch_gtk_timeout_add(1000u, localePollCallback, ref.asCPointer(), localeChangeDisposeCallback)
        if (sourceId == 0u) {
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
        birch_gtk_source_remove(id)
    }
}

internal class GtkDeviceLocaleLease internal constructor(
    internal val observer: GtkDeviceLocaleObserver,
) {
    private var released = false

    val state: State<DeviceLocale> get() = observer.state

    fun addListener(listener: (DeviceLocale) -> Unit): () -> Unit = observer.addListener(listener)

    internal fun markReleased(): Boolean {
        if (released) return false
        released = true
        return true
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

    fun acquire(): GtkDeviceLocaleLease {
        val existing = observer
        if (existing != null) {
            refCount++
            return GtkDeviceLocaleLease(existing)
        }
        val created = GtkDeviceLocaleObserver()
        observer = created
        refCount = 1
        return GtkDeviceLocaleLease(created)
    }

    fun release(lease: GtkDeviceLocaleLease) {
        if (!lease.markReleased()) return
        val obs = lease.observer
        if (obs !== this.observer) {
            obs.dispose()
            return
        }
        refCount--
        if (refCount <= 0) {
            this.observer = null
            refCount = 0
            obs.dispose()
        }
    }
}

internal fun parsePosixLocaleString(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (';' !in trimmed) return trimmed
    for (entry in trimmed.split(';')) {
        val idx = entry.indexOf('=')
        if (idx > 0 && entry.substring(0, idx).trim() == "LC_MESSAGES") {
            return entry.substring(idx + 1).trim().takeIf { it.isNotEmpty() }
        }
    }
    return null
}

internal fun readDesktopDeviceLocale(): DeviceLocale = readDesktopDeviceLocale(
    envLookup = { name -> getenv(name)?.toKString() },
    localeLookup = { setlocale(LC_ALL, null)?.toKString() },
)

internal fun readDesktopDeviceLocale(
    envLookup: (String) -> String?,
    localeLookup: () -> String?,
): DeviceLocale {
    val effectivePosix = sequenceOf(
        envLookup("LC_ALL"),
        envLookup("LC_MESSAGES"),
        envLookup("LANG"),
        localeLookup()?.let(::parsePosixLocaleString),
    ).mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.firstOrNull()

    val posixBase = effectivePosix?.substringBefore('.')?.substringBefore('@')
    if (posixBase == "C" || posixBase == "POSIX") {
        return DeviceLocale.Default
    }

    val languageList = envLookup("LANGUAGE").orEmpty()
    val preferred = languageList.split(':').mapNotNull(::normalizeDesktopLocaleTag)
    if (preferred.isNotEmpty()) return DeviceLocale(preferred)

    val current = effectivePosix?.let(::normalizeDesktopLocaleTag)
    return current?.let { DeviceLocale(listOf(it)) } ?: DeviceLocale.Default
}

internal fun normalizeDesktopLocaleTag(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val atIdx = trimmed.indexOf('@')
    val modifier = if (atIdx >= 0) trimmed.substring(atIdx + 1).lowercase() else null
    val withoutModifier = if (atIdx >= 0) trimmed.substring(0, atIdx) else trimmed
    val locale = withoutModifier.substringBefore('.')
    if (locale.isBlank() || locale == "C" || locale == "POSIX") return null
    val parts = locale.replace('_', '-').split('-').filter { it.isNotBlank() }
    if (parts.isEmpty()) return null

    val modifierScript = when (modifier) {
        "latin" -> "Latn"
        "cyrillic" -> "Cyrl"
        else -> null
    }

    return buildString {
        append(parts.first().lowercase())
        var inExtension = false
        var insertedScript = false
        for (part in parts.drop(1)) {
            if (part.length == 1) {
                inExtension = true
                append('-').append(part.lowercase())
                continue
            }
            if (inExtension) {
                append('-').append(part)
                continue
            }
            if (modifierScript != null && !insertedScript && part.length != 4) {
                append('-').append(modifierScript)
                insertedScript = true
            }
            append('-')
            append(
                when (part.length) {
                    2 -> part.uppercase()
                    4 -> {
                        insertedScript = true
                        part.lowercase().replaceFirstChar(Char::uppercase)
                    }
                    else -> part
                },
            )
        }
        if (modifierScript != null && !insertedScript) {
            append('-').append(modifierScript)
        }
    }
}
