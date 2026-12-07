package dev.babananick.birch.web

import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals

/** Flow placement on DOM: flex-wrap + CSS gap split + can't exceed container. */
class FlowDomTest {

    private fun el(): HTMLElement = document.createElement("div") as HTMLElement

    @Test
    fun flowRowSetsWrapAndMaxWidth() {
        val e = el()
        DomPeer(e).applyFlowPlacement(
            vertical = false,
            arrangement = Arrangement.spacedBy(Dp(8f)),
            alignment = Alignment.Start,
            crossAxisSpacing = Dp(4f),
        )
        assertEquals("wrap", e.style.getPropertyValue("flex-wrap"))
        assertEquals("100%", e.style.getPropertyValue("max-width"))
        assertEquals("0px", e.style.getPropertyValue("min-width"))
        // CSS gap: <row-gap> <column-gap>; FlowRow main=column
        assertEquals("4px 8px", e.style.getPropertyValue("gap"))
        assertEquals("flex-start", e.style.getPropertyValue("justify-content"))
    }

    @Test
    fun flowColumnSetsWrapAndMaxHeight() {
        val e = el()
        DomPeer(e).applyFlowPlacement(
            vertical = true,
            arrangement = Arrangement.spacedBy(Dp(8f)),
            alignment = Alignment.Start,
            crossAxisSpacing = Dp(4f),
        )
        assertEquals("wrap", e.style.getPropertyValue("flex-wrap"))
        assertEquals("100%", e.style.getPropertyValue("max-height"))
        // CSS gap: <row-gap> <column-gap>; FlowColumn main=row
        assertEquals("8px 4px", e.style.getPropertyValue("gap"))
    }
}
