package dev.babananick.birch.core.style

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceLocaleTest {
    @Test
    fun defaultIsPlainEnglish() {
        assertEquals(DeviceLocale(listOf("en")), DeviceLocale.Default)
    }
}
