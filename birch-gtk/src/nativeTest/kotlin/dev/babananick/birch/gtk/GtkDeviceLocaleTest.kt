package dev.babananick.birch.gtk

import dev.babananick.birch.core.style.DeviceLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class GtkDeviceLocaleTest {

    @Test
    fun normalizesPosixLocalesToBcp47() {
        assertEquals("fr-CA", normalizeDesktopLocaleTag("fr_CA.UTF-8"))
        assertEquals("en-US", normalizeDesktopLocaleTag("en_US"))
        assertEquals("zh-Hant-TW", normalizeDesktopLocaleTag("zh_Hant_TW"))
        assertEquals("de-DE", normalizeDesktopLocaleTag("de_DE@euro"))
        assertEquals("en", normalizeDesktopLocaleTag("en"))
    }

    @Test
    fun rejectsBlankAndPosixLocales() {
        assertEquals(null, normalizeDesktopLocaleTag(""))
        assertEquals(null, normalizeDesktopLocaleTag("C"))
        assertEquals(null, normalizeDesktopLocaleTag("POSIX"))
        assertEquals(null, normalizeDesktopLocaleTag("C.UTF-8"))
    }

    @Test
    fun readsCurrentLocaleWithDefaultFallback() {
        val locale = readDesktopDeviceLocale()
        assertNotNull(locale)
        assertEquals(DeviceLocale.Default.preferredTags.isNotEmpty(), locale.preferredTags.isNotEmpty())
    }

    @Test
    fun observerDisposesIdempotently() {
        val observer = GtkDeviceLocaleObserver()
        observer.dispose()
        observer.dispose()
    }
}
