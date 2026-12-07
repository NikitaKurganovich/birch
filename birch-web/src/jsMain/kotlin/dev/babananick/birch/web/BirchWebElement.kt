package dev.babananick.birch.web

import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.interop.BirchScreen
import org.w3c.dom.HTMLElement

private val registerCustomElementJs: (
    tagName: String,
    onConnected: (HTMLElement) -> Unit,
    onDisconnected: (HTMLElement) -> Unit,
    onPropsChanged: (HTMLElement, dynamic) -> Unit,
    onDeviceThemeChanged: (HTMLElement, String?) -> Unit,
    onThemeChanged: (HTMLElement, dynamic) -> Unit,
    onSetSlot: (HTMLElement, String, HTMLElement?) -> Unit,
    onDispatchBack: (HTMLElement) -> Boolean,
) -> Unit = js(
    """function(
        tagName,
        onConnected,
        onDisconnected,
        onPropsChanged,
        onDeviceThemeChanged,
        onThemeChanged,
        onSetSlot,
        onDispatchBack
    ) {
        if (typeof customElements === 'undefined') return;
        if (customElements.get(tagName)) return;

        class BirchElement extends HTMLElement {
            static get observedAttributes() {
                return ['device-theme'];
            }
            constructor() {
                super();
                this.__birchProps = undefined;
                this.__birchDeviceTheme = undefined;
                this.__birchTheme = undefined;
                this.__birchPendingSlots = Object.create(null);
            }
            connectedCallback() {
                onConnected(this);
            }
            disconnectedCallback() {
                onDisconnected(this);
            }
            attributeChangedCallback(name, oldValue, newValue) {
                if (name === 'device-theme' && oldValue !== newValue) {
                    this.__birchDeviceTheme = newValue;
                    onDeviceThemeChanged(this, newValue);
                }
            }
            get props() {
                return this.__birchProps;
            }
            set props(value) {
                this.__birchProps = value;
                onPropsChanged(this, value);
            }
            get deviceTheme() {
                return this.__birchDeviceTheme;
            }
            set deviceTheme(value) {
                this.__birchDeviceTheme = value;
                onDeviceThemeChanged(this, value == null ? null : String(value));
            }
            get theme() {
                return this.__birchTheme;
            }
            set theme(value) {
                this.__birchTheme = value;
                onThemeChanged(this, value);
            }
            setSlot(name, element) {
                if (element == null) {
                    delete this.__birchPendingSlots[name];
                } else {
                    this.__birchPendingSlots[name] = element;
                }
                onSetSlot(this, name, element == null ? null : element);
            }
            dispatchBack() {
                return !!onDispatchBack(this);
            }
        }
        customElements.define(tagName, BirchElement);
    }"""
)

private val dispatchBirchCustomEventJs: (HTMLElement, String, dynamic) -> Unit = js(
    """function(element, eventName, detail) {
        if (!element || typeof CustomEvent === 'undefined') return;
        element.dispatchEvent(new CustomEvent('birch-' + eventName, {
            detail: detail === undefined ? null : detail,
            bubbles: true,
            composed: true
        }));
    }"""
)

private class ElementInstanceState<Props : Any>(
    var handle: BirchWebScreenHandle<Props>? = null,
    var connected: Boolean = false,
    var latestProps: Props? = null,
    var latestDeviceTheme: DeviceTheme? = null,
    var latestTheme: BirchTheme? = null,
    val pendingSlots: MutableMap<String, HTMLElement?> = linkedMapOf(),
)

private fun parseDeviceTheme(raw: String?): DeviceTheme? = when (raw?.trim()?.lowercase()) {
    "dark" -> DeviceTheme.Dark
    "light" -> DeviceTheme.Light
    else -> null
}

/**
 * Registers a standard Web Component (`<tagName>`) wrapping [screen] with Shadow DOM
 * `<slot>` projection and reactive `props` / `deviceTheme` / `CustomEvent("birch-*")` wiring.
 */
public fun <Props : Any, Events : Any> defineBirchElement(
    tagName: String,
    screen: BirchScreen<Props, Events>,
    createEvents: (dispatchEvent: (eventName: String, detail: Any?) -> Unit) -> Events,
    options: BirchWebMountOptions = BirchWebMountOptions(),
    initialProps: (() -> Props)? = null,
    decodeProps: (dynamic) -> Props? = {
        @Suppress("UNCHECKED_CAST")
        (it as? Props)
    },
) {
    // Store per-element state on the DOM element itself so detached elements can be GC'd.
    fun stateFor(el: HTMLElement): ElementInstanceState<Props> {
        val dyn = el.asDynamic()
        val existing = dyn.__birchState as? ElementInstanceState<Props>
        if (existing != null) return existing
        val created = ElementInstanceState(
            latestProps = initialProps?.invoke(),
            latestDeviceTheme = options.deviceTheme,
            latestTheme = options.theme,
        )
        dyn.__birchState = created
        return created
    }

    fun existingState(el: HTMLElement): ElementInstanceState<Props>? =
        el.asDynamic().__birchState as? ElementInstanceState<Props>

    fun tryMount(el: HTMLElement, state: ElementInstanceState<Props>) {
        if (!state.connected || state.handle != null) return
        val props = state.latestProps ?: return
        val events = createEvents { eventName, detail ->
            dispatchBirchCustomEventJs(el, eventName, detail)
        }
        val effectiveOptions = options.copy(
            deviceTheme = state.latestDeviceTheme ?: options.deviceTheme,
            theme = state.latestTheme ?: options.theme,
        )
        val mounted = screen.mountWeb(
            container = el,
            initialProps = props,
            events = events,
            options = effectiveOptions,
        )
        state.handle = mounted
        for ((slotName, slotEl) in state.pendingSlots) {
            mounted.setSlot(slotName, slotEl)
        }
    }

    registerCustomElementJs(
        tagName,
        { el ->
            val state = stateFor(el)
            state.connected = true
            val dyn = el.asDynamic()
            if (dyn.__birchProps != null) {
                state.latestProps = decodeProps(dyn.__birchProps)
            }
            val attrTheme = el.getAttribute("device-theme")
            if (attrTheme != null) {
                state.latestDeviceTheme = parseDeviceTheme(attrTheme)
            } else if (dyn.__birchDeviceTheme != null) {
                state.latestDeviceTheme = parseDeviceTheme(dyn.__birchDeviceTheme as? String)
            }
            if (dyn.__birchTheme != null) {
                state.latestTheme = dyn.__birchTheme as? BirchTheme
            }
            tryMount(el, state)
        },
        { el ->
            val state = existingState(el) ?: return@registerCustomElementJs
            state.connected = false
            state.handle?.dispose()
            state.handle = null
        },
        { el, rawProps ->
            val state = stateFor(el)
            val typed = decodeProps(rawProps) ?: return@registerCustomElementJs
            state.latestProps = typed
            val handle = state.handle
            if (handle != null) {
                handle.update(typed)
            } else {
                tryMount(el, state)
            }
        },
        { el, rawDeviceTheme ->
            val state = stateFor(el)
            val parsed = parseDeviceTheme(rawDeviceTheme)
            state.latestDeviceTheme = parsed
            state.handle?.setDeviceTheme(parsed)
        },
        { el, rawTheme ->
            val state = stateFor(el)
            val typed = rawTheme as? BirchTheme
            state.latestTheme = typed
            state.handle?.setTheme(typed)
        },
        { el, slotName, slotEl ->
            val state = stateFor(el)
            if (slotEl == null) {
                state.pendingSlots.remove(slotName)
            } else {
                state.pendingSlots[slotName] = slotEl
            }
            state.handle?.setSlot(slotName, slotEl)
        },
        { el ->
            existingState(el)?.handle?.dispatchBack() ?: false
        },
    )
}
