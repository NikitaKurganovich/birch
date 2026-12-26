package dev.babananick.birch.web

import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.interop.mountScreen
import kotlinx.browser.document
import org.w3c.dom.HTMLElement

/**
 * Controls how CSS styles are isolated when mounting a Birch screen into an
 * existing Web host page.
 */
public enum class BirchStyleIsolation {
    /**
     * Mounts inside an open `ShadowRoot` with a shared constructable `CSSStyleSheet`
     * via `adoptedStyleSheets`. Host CSS cannot corrupt Birch layout, Birch styles
     * cannot leak out, `--birch-*` custom properties inherit across the boundary,
     * and `<slot name="...">` projects host Light DOM elements natively.
     */
    ShadowDom,

    /**
     * Mounts directly into the container with `.birch-root`-scoped styles (no
     * `body` or `:root` mutations).
     */
    ScopedLightDom,

    /**
     * Injects no base stylesheet; the host controls CSS via `.birch-*` classes.
     */
    None,
}

/**
 * Controls how an embedded Birch Web root sizes itself inside its host container.
 */
public enum class BirchSizing {
    /** `width: 100%; height: 100%` — fits inside a host layout / router outlet. */
    FillContainer,

    /** `width: 100%; height: auto` — grows to intrinsic content height. */
    Intrinsic,

    /** `width: 100%; height: 100vh` — standalone full-viewport sizing. */
    Viewport,
}

/**
 * Configuration options for [BirchScreen.mountWeb] and `defineBirchElement`.
 */
public data class BirchWebMountOptions(
    val styleIsolation: BirchStyleIsolation = BirchStyleIsolation.ShadowDom,
    val sizing: BirchSizing = BirchSizing.FillContainer,
    val deviceTheme: DeviceTheme? = null,
    val theme: BirchTheme? = null,
    val themeTokens: Map<String, String> = emptyMap(),
    val slots: Map<String, () -> HTMLElement> = emptyMap(),
)

/**
 * Web-specific [BirchScreenHandle] exposing the mounted `.birch-root` host
 * element plus imperative slot and CSS token helpers.
 */
public interface BirchWebScreenHandle<Props : Any> : BirchScreenHandle<Props> {
    public val rootElement: HTMLElement
    public fun setSlot(name: String, element: HTMLElement?)
    public fun setThemeToken(name: String, value: String?)
}

private fun BirchSizing.cssClass(): String = when (this) {
    BirchSizing.FillContainer -> "birch-sizing-fill"
    BirchSizing.Intrinsic -> "birch-sizing-intrinsic"
    BirchSizing.Viewport -> "birch-sizing-viewport"
}

private fun collectAndDetachLightDomSlots(container: HTMLElement): Map<String, HTMLElement> {
    val collected = linkedMapOf<String, HTMLElement>()
    val children = (0 until container.children.length).mapNotNull { container.children.item(it) as? HTMLElement }
    for (child in children) {
        val slotName = child.getAttribute("slot")?.takeIf { it.isNotBlank() } ?: continue
        container.removeChild(child)
        collected[slotName] = child
    }
    return collected
}

/**
 * Mounts this [BirchScreen] into [container] using the shared [BirchWebRuntime],
 * host-scoped `--birch-*` CSS variables, and optional Shadow DOM isolation.
 */
public fun <Props : Any, Events : Any> BirchScreen<Props, Events>.mountWeb(
    container: HTMLElement,
    initialProps: Props,
    events: Events,
    options: BirchWebMountOptions = BirchWebMountOptions(),
): BirchWebScreenHandle<Props> {
    val sizingClass = options.sizing.cssClass()
    val isShadowDom = options.styleIsolation == BirchStyleIsolation.ShadowDom
    val capturedLightDom = if (isShadowDom) {
        emptyMap()
    } else {
        collectAndDetachLightDomSlots(container)
    }
    val projectedShadowSlots = mutableMapOf<String, HTMLElement>()
    fun setProjectedShadowSlot(name: String, element: HTMLElement?) {
        projectedShadowSlots.remove(name)?.let { prev ->
            if (prev.parentNode === container) {
                container.removeChild(prev)
            }
        }
        if (element != null) {
            element.setAttribute("slot", name)
            container.appendChild(element)
            projectedShadowSlots[name] = element
        }
    }

    val hostElement: HTMLElement = when (options.styleIsolation) {
        BirchStyleIsolation.ShadowDom -> attachShadowRootHost(
            container = container,
            cssText = buildBirchWebBaseCss(forShadowDom = true),
            sizingClass = sizingClass,
        )
        BirchStyleIsolation.ScopedLightDom -> {
            ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
            (document.createElement("div") as HTMLElement).also { el ->
                el.classList.add("birch-root", "birch-embedded", sizingClass)
                container.appendChild(el)
            }
        }
        BirchStyleIsolation.None -> {
            (document.createElement("div") as HTMLElement).also { el ->
                el.classList.add("birch-root", "birch-embedded", sizingClass)
                container.appendChild(el)
            }
        }
    }

    val appliedStaticTokens = mutableSetOf<String>()
    fun applyStaticToken(name: String, value: String?) {
        val cssName = "--birch-${cssTokenName(name)}"
        if (value == null) {
            hostElement.style.removeProperty(cssName)
            appliedStaticTokens.remove(cssName)
        } else {
            hostElement.style.setProperty(cssName, value)
            appliedStaticTokens.add(cssName)
        }
    }

    for ((tokenName, tokenValue) in options.themeTokens) {
        applyStaticToken(tokenName, tokenValue)
    }

    val slotRegistry = if (isShadowDom) {
        for ((slotName, factoryFn) in options.slots) {
            setProjectedShadowSlot(slotName, factoryFn())
        }
        WebSlotRegistry()
    } else {
        WebSlotRegistry(
            initialFactories = options.slots,
            capturedLightDom = capturedLightDom,
        )
    }
    val factory = DomWidgetFactory(
        embedded = true,
        sizingClass = sizingClass,
        slotRegistry = slotRegistry,
        useShadowSlotProjection = isShadowDom,
    ).apply {
        this.host = hostElement
    }

    val shouldSyncThemeCss = options.styleIsolation != BirchStyleIsolation.None || options.theme != null
    var disposed = false
    val mounted = BirchWebRuntime.runtime.mountScreen(
        screen = this,
        widgetFactory = factory,
        initialProps = initialProps,
        events = events,
        initialTheme = options.theme,
        initialDeviceTheme = options.deviceTheme,
        onDispose = {
            disposed = true
            for (cssName in appliedStaticTokens) {
                hostElement.style.removeProperty(cssName)
            }
            appliedStaticTokens.clear()
            slotRegistry.clear()
            if (isShadowDom) {
                for ((_, slotEl) in projectedShadowSlots) {
                    if (slotEl.parentNode === container) {
                        container.removeChild(slotEl)
                    }
                }
                projectedShadowSlots.clear()
            }
            hostElement.parentNode?.removeChild(hostElement)
            if (capturedLightDom.isNotEmpty()) {
                for ((_, slotEl) in capturedLightDom) {
                    if (slotEl.parentNode == null) {
                        container.appendChild(slotEl)
                    }
                }
            }
        },
        wrapContent = if (shouldSyncThemeCss) {
            { body ->
                ThemeCssSync(targetElement = hostElement) {
                    body()
                }
            }
        } else {
            null
        },
    )

    return object : BirchWebScreenHandle<Props>, BirchScreenHandle<Props> by mounted.handle {
        override val rootElement: HTMLElement get() = hostElement

        override fun setSlot(name: String, element: HTMLElement?) {
            if (disposed) return
            if (isShadowDom) {
                setProjectedShadowSlot(name, element)
            } else {
                slotRegistry.setSlotElement(name, element)
            }
        }

        override fun setThemeToken(name: String, value: String?) {
            if (disposed) return
            applyStaticToken(name, value)
        }

        override fun dispose() {
            if (disposed) return
            disposed = true
            mounted.handle.dispose()
        }
    }
}
