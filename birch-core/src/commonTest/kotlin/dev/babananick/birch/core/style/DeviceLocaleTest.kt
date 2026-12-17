package dev.babananick.birch.core.style

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceLocaleTest {
    @Test
    fun preferredTagsCarriedInOsPriorityOrder() {
        val locale = DeviceLocale(listOf("fr-CA", "en-US"))
        assertEquals(listOf("fr-CA", "en-US"), locale.preferredTags)
    }

    @Test
    fun defaultIsPlainEnglish() {
        assertEquals(DeviceLocale(listOf("en")), DeviceLocale.Default)
    }
}
