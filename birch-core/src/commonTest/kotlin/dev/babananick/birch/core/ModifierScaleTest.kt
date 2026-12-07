package dev.babananick.birch.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Modifier.scale chain semantics: skip-at-identity, stored as ScaleElement. */
class ModifierScaleTest {

    @Test
    fun identityScaleProducesNoElement() {
        assertTrue(Modifier.scale(1f).isEmpty)
        assertTrue(Modifier.scale(1f, 1f).isEmpty)
        // Non-positive values are ignored rather than stored.
        assertTrue(Modifier.scale(0f).isEmpty)
        assertTrue(Modifier.scale(-2f).isEmpty)
    }

    @Test
    fun uniformScaleStoresOneElement() {
        val elements = Modifier.scale(2f).elements()
        assertEquals(listOf(ScaleElement(2f, 2f)), elements)
    }

    @Test
    fun asymmetricScaleKeepsAxes() {
        val elements = Modifier.scale(1.5f, 0.75f).elements()
        assertEquals(listOf(ScaleElement(1.5f, 0.75f)), elements)
    }

    @Test
    fun scaleComposesWithOtherElements() {
        val modifier = Modifier.size(100.dp, 60.dp).scale(2f)
        assertEquals(
            listOf(SizeElement(100.dp, 60.dp), ScaleElement(2f, 2f)),
            modifier.elements(),
        )
    }
}
