@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_init_check
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class Pr51BlockersTest {

    @Test
    fun cssQuotedStringStripsNulAndEscapesFormFeed() {
        assertEquals("'abc'", cssQuotedString("a\u0000b\rc"))
        assertEquals("'a\\c b'", cssQuotedString("a\u000cb"))
        assertEquals("'a\\A b\\\\c\\'d'", cssQuotedString("a\nb\\c'd"))
    }

    @Test
    fun parsePosixLocaleStringExtractsLcMessages() {
        assertEquals("fr_FR.UTF-8", parsePosixLocaleString("LC_CTYPE=en_US.UTF-8;LC_MESSAGES=fr_FR.UTF-8;LC_TIME=C"))
        assertEquals("de_DE", parsePosixLocaleString("de_DE"))
        assertNull(parsePosixLocaleString("LC_CTYPE=en_US.UTF-8;LC_TIME=C"))
        assertNull(parsePosixLocaleString("   "))
    }

    @Test
    fun normalizeDesktopLocaleTagPreservesExtensionsAndHandlesModifiers() {
        assertEquals("en-u-ca-gregory", normalizeDesktopLocaleTag("en-u-ca-gregory"))
        assertEquals("en-t-ja-h0-hybrid", normalizeDesktopLocaleTag("en_t_ja_h0_hybrid"))
        assertEquals("sr-Latn-RS", normalizeDesktopLocaleTag("sr_RS.UTF-8@latin"))
        assertEquals("sr-Cyrl", normalizeDesktopLocaleTag("sr@cyrillic"))
        assertNull(normalizeDesktopLocaleTag("C.UTF-8"))
        assertNull(normalizeDesktopLocaleTag("POSIX"))
    }

    @Test
    fun readDesktopDeviceLocaleRespectsPosixCOverLanguage() {
        val cEnv = mapOf("LC_ALL" to "C", "LANGUAGE" to "fr_FR:de_DE")
        assertEquals(DeviceLocale.Default, readDesktopDeviceLocale(cEnv::get) { null })

        val posixEnv = mapOf("LC_ALL" to "POSIX", "LANGUAGE" to "fr_FR:de_DE")
        assertEquals(DeviceLocale.Default, readDesktopDeviceLocale(posixEnv::get) { null })

        val langEnv = mapOf("LC_MESSAGES" to "en_US.UTF-8", "LANGUAGE" to "fr_FR:de_DE")
        assertEquals(
            DeviceLocale(listOf("fr-FR", "de-DE")),
            readDesktopDeviceLocale(langEnv::get) { null },
        )

        assertEquals(
            DeviceLocale(listOf("ja-JP")),
            readDesktopDeviceLocale({ null }) { "LC_CTYPE=en_US.UTF-8;LC_MESSAGES=ja_JP.UTF-8" },
        )
    }

    private fun acquireAndReleaseObserver(): WeakReference<GtkDeviceLocaleObserver> {
        val lease1 = GtkDeviceLocaleObserverShared.acquire()
        val lease2 = GtkDeviceLocaleObserverShared.acquire()
        assertSame(lease1.observer, lease2.observer)

        // Duplicate release on lease1 must not decrement refCount twice or tear down lease2.
        GtkDeviceLocaleObserverShared.release(lease1)
        GtkDeviceLocaleObserverShared.release(lease1)
        assertEquals(false, lease2.observer.isDisposed)

        val weakRef = WeakReference(lease2.observer)
        GtkDeviceLocaleObserverShared.release(lease2)
        assertEquals(true, lease2.observer.isDisposed)
        return weakRef
    }

    @Test
    fun sharedLocaleObserverDuplicateReleaseIsSafeAndDoesNotLeak() {
        val weakRef = acquireAndReleaseObserver()
        GC.collect()
        // If GtkDeviceLocaleObserver leaked a StableRef, it would remain reachable.
        assertNull(weakRef.get())
    }

    @Test
    fun resourceStyleRemoveIsIdempotent() {
        if (birch_gtk_init_check() == 0) return
        val display = birch_gtk_display_get_default() ?: return
        val provider = birch_gtk_css_provider_new() ?: return
        birch_gtk_object_ref(display)
        val style = BirchGtkResourceStyle(display, provider)
        style.remove()
        style.remove()
    }
}
